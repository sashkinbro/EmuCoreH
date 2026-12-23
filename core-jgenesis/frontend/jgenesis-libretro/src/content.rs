use cdrom::cdtime::CdTime;
use cdrom::reader::CdRom;
use genesis_config::GenesisRegion;
use std::ffi::OsStr;
use std::fs::{self, File};
use std::io::Read;
use std::path::{Path, PathBuf};
use zip::ZipArchive;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Console {
    Genesis,
    SegaCd,
    Sega32X,
    SegaCd32X,
    MasterSystem,
    GameGear,
    Sg1000,
}

impl Console {
    #[cfg(debug_assertions)]
    pub fn label(self) -> &'static str {
        match self {
            Self::Genesis => "Genesis",
            Self::SegaCd => "Sega CD",
            Self::Sega32X => "32X",
            Self::SegaCd32X => "Sega CD 32X",
            Self::MasterSystem => "Master System",
            Self::GameGear => "Game Gear",
            Self::Sg1000 => "SG-1000",
        }
    }

    pub fn default_geometry(self) -> (u32, u32, u32, u32, f32) {
        match self {
            Self::Genesis | Self::SegaCd => (320, 224, 320, 480, 4.0 / 3.0),
            // The 32X draws 1280 pixels per line when the Genesis VDP is in its 256 pixel mode.
            Self::Sega32X | Self::SegaCd32X => (320, 224, 1280, 480, 4.0 / 3.0),
            Self::MasterSystem | Self::Sg1000 => (256, 192, 256, 240, 4.0 / 3.0),
            Self::GameGear => (160, 144, 256, 240, 10.0 / 9.0),
        }
    }
}

fn extension_of(path: &Path) -> String {
    path.extension()
        .and_then(OsStr::to_str)
        .map(|value| value.to_ascii_lowercase())
        .unwrap_or_default()
}

fn supported_archive_extension(extension: &str) -> bool {
    matches!(extension, "md" | "gen" | "bin" | "smd" | "32x" | "sms" | "gg" | "sg")
}

fn has_s32x_security_program(bytes: &[u8]) -> bool {
    s32x_core::has_security_program(bytes)
}

fn validate_cartridge(bytes: &[u8]) -> Result<(), String> {
    // This exact Nintendo DS Collection image replaces normal 68000 branch
    // instructions with emulator hooks. On Genesis hardware they enter the
    // game's LINE1010 exception handler, leaving its display disabled.
    // Never rewrite the image or infer incompatibility from its file name.
    const HOOKS: &[(usize, u16)] = &[
        (0x107e, 0xa6f6),
        (0x12ec, 0xa6f8),
        (0x131a, 0xa6f8),
        (0x29a8, 0xa6fa),
        (0x71b62, 0xa6f6),
        (0x72738, 0xa6f4),
        (0x72750, 0xa6f4),
    ];
    if bytes.len() == 524288
        && &bytes[0x180..0x18e] == b"GM 00004049-01"
        && HOOKS.iter().all(|(offset, opcode)| bytes[*offset..*offset + 2] == opcode.to_be_bytes())
        && crc::Crc::<u32>::new(&crc::CRC_32_ISO_HDLC).checksum(bytes) == 0x27e22795
    {
        return Err("UNSUPPORTED_DS_COLLECTION_ROM: This Sonic Classic Collection ROM contains Nintendo DS emulator hooks. Use an original Genesis/Mega Drive ROM release.".into());
    }
    // The protected Switch Aleste Collection dump has a normal Sega mapper, but
    // intentionally altered code that requires its collection emulator. This exact
    // CRC/size is documented by the original extractor and reverse engineers:
    // https://www.smspower.org/forums/18250-GGAleste3
    // Keep compatible dumps accepted; never identify this from a title or file name.
    if bytes.len() == 1048576
        && bytes[..16]
            == [
                0xf3, 0xed, 0x56, 0xc3, 0xd7, 0x01, 0x00, 0x00, 0x7b, 0xd3, 0xbf, 0x7a, 0xd3, 0xbf,
                0xc9, 0x00,
            ]
        && bytes[0x1d7..0x1e0] == [0x31, 0xef, 0xdf, 0x3a, 0x00, 0xc0, 0x32, 0x80, 0xdf]
        && bytes[0x7ff0..0x8000]
            == [
                0x54, 0x4d, 0x52, 0x20, 0x53, 0x45, 0x47, 0x41, 0x00, 0x00, 0x00, 0x00, 0x39, 0x23,
                0xf0, 0x50,
            ]
        && crc::Crc::<u32>::new(&crc::CRC_32_ISO_HDLC).checksum(bytes) == 0x5ae64731
    {
        return Err("UNSUPPORTED_ALESTE_COLLECTION_ROM: This protected GG Aleste 3 Collection image requires the original collection emulator. Select a compatible Game Gear ROM.".into());
    }
    Ok(())
}

pub fn is_disc_path(path: &Path) -> bool {
    matches!(extension_of(path).as_str(), "cue" | "chd")
}

pub fn detect_cartridge_console(extension: &str, bytes: &[u8]) -> Console {
    match extension {
        "sms" => return Console::MasterSystem,
        "gg" => return Console::GameGear,
        "sg" => return Console::Sg1000,
        "32x" => return Console::Sega32X,
        _ => {}
    }

    for address in [0x1ff0, 0x3ff0, 0x7ff0] {
        if bytes.get(address..address + 8) == Some(b"TMR SEGA") {
            let region = bytes.get(address + 15).copied().unwrap_or(0) >> 4;
            return if (5..=7).contains(&region) {
                Console::GameGear
            } else {
                Console::MasterSystem
            };
        }
    }

    if has_s32x_security_program(bytes) { Console::Sega32X } else { Console::Genesis }
}

/// Reads a cartridge ROM from a plain file or the first supported entry of a ZIP.
///
/// Returns the bytes and the extension used for console detection.
pub fn read_cartridge(path: &Path) -> Result<(Vec<u8>, String), String> {
    const MAX_ROM_BYTES: u64 = 64 * 1024 * 1024;
    let extension = extension_of(path);

    if extension == "zip" {
        let file = File::open(path)
            .map_err(|error| format!("Unable to open archive {}: {error}", path.display()))?;
        let mut archive = ZipArchive::new(file)
            .map_err(|error| format!("Unable to read ZIP {}: {error}", path.display()))?;

        let mut candidate = None;
        for index in 0..archive.len() {
            let mut entry = archive.by_index(index).map_err(|error| {
                format!("Unable to read ZIP entry in {}: {error}", path.display())
            })?;
            if entry.is_dir() || entry.name().starts_with("__MACOSX/") {
                continue;
            }
            let name = entry.name().to_ascii_lowercase();
            let entry_extension = Path::new(&name)
                .extension()
                .and_then(OsStr::to_str)
                .unwrap_or_default()
                .to_ascii_lowercase();
            if matches!(entry_extension.as_str(), "cue" | "chd") {
                return Err(
                    "Disc images in ZIP must be extracted with all tracks before launch".into()
                );
            }
            if !supported_archive_extension(&entry_extension) {
                continue;
            }
            if candidate.is_some() {
                return Err(
                    "ZIP contains multiple Sega ROMs; extract the intended game first".into()
                );
            }
            if entry.size() == 0 || entry.size() > MAX_ROM_BYTES {
                return Err("ZIP ROM is empty or exceeds the 64 MiB cartridge limit".into());
            }
            let mut bytes = Vec::with_capacity(entry.size() as usize);
            entry
                .read_to_end(&mut bytes)
                .map_err(|error| format!("Unable to extract {}: {error}", entry.name()))?;
            candidate = Some((bytes, entry_extension));
        }

        if let Some(candidate) = candidate {
            validate_cartridge(&candidate.0)?;
            return Ok(candidate);
        }

        return Err(format!("No supported Sega ROM found inside {}", path.display()));
    }

    let size = fs::metadata(path).map_err(|error| format!("Unable to inspect ROM: {error}"))?.len();
    if size == 0 || size > MAX_ROM_BYTES {
        return Err("ROM is empty or exceeds the 64 MiB cartridge limit".into());
    }
    let bytes = fs::read(path)
        .map_err(|error| format!("Unable to read ROM {}: {error}", path.display()))?;
    validate_cartridge(&bytes)?;
    Ok((bytes, extension))
}

fn contains_word(haystack: &str, needle: &str) -> bool {
    let bytes = haystack.as_bytes();
    haystack.match_indices(needle).any(|(start, _)| {
        let before_ok = start == 0 || !bytes[start - 1].is_ascii_alphanumeric();
        let end = start + needle.len();
        let after_ok = end == bytes.len() || !bytes[end].is_ascii_alphanumeric();
        before_ok && after_ok
    })
}

fn contains_boot_rom(title: &str) -> bool {
    let bytes = title.as_bytes();
    title.match_indices("BOOT").any(|(start, _)| {
        let mut idx = start + 4;
        while idx < bytes.len() && bytes[idx].is_ascii_whitespace() {
            idx += 1;
        }
        bytes[idx..].starts_with(b"ROM")
    })
}

fn contains_cd_hardware_marker(title: &str) -> bool {
    const MARKERS: &[&str] = &[
        "MEGA-CD",
        "MEGA CD",
        "MEGACD",
        "SEGA-CD",
        "SEGA CD",
        "SEGACD",
        "MULTI-MEGA",
        "MULTI MEGA",
        "MULTIMEGA",
        "WONDER-MEGA",
        "WONDER MEGA",
        "WONDERMEGA",
        "X'EYE",
        "XEYE",
        "LASERACTIVE",
        "MEGA-LD",
        "CDX",
    ];
    MARKERS.iter().any(|marker| title.contains(marker))
        || ["CD", "CD1", "CD2"].iter().any(|word| contains_word(title, word))
}

fn parse_sega_cd_region_bytes(region_bytes: &[u8]) -> Vec<GenesisRegion> {
    let mut regions = Vec::new();
    let push_unique = |regions: &mut Vec<GenesisRegion>, region: GenesisRegion| {
        if !regions.contains(&region) {
            regions.push(region);
        }
    };

    for &byte in region_bytes {
        match byte {
            b'U' => push_unique(&mut regions, GenesisRegion::Americas),
            b'E' => push_unique(&mut regions, GenesisRegion::Europe),
            b'J' => push_unique(&mut regions, GenesisRegion::Japan),
            _ => {}
        }
    }
    if !regions.is_empty() {
        return regions;
    }

    if let Some((&first, tail)) = region_bytes.split_first()
        && tail.iter().all(|&b| b == 0 || b == b' ')
        && let Some(mask) = (first as char).to_digit(16)
        && mask != 0
    {
        if mask & 0x04 != 0 {
            push_unique(&mut regions, GenesisRegion::Americas);
        }
        if mask & 0x01 != 0 {
            push_unique(&mut regions, GenesisRegion::Japan);
        }
        if mask & 0x08 != 0 {
            push_unique(&mut regions, GenesisRegion::Europe);
        }
    }
    regions
}

fn sega_cd_bios_regions(bytes: &[u8]) -> Vec<GenesisRegion> {
    if bytes.len() != 128 * 1024 || &bytes[0x100..0x104] != b"SEGA" {
        return Vec::new();
    }
    // Map each byte to printable uppercase ASCII (replacing non-ASCII/Shift-JIS bytes with space)
    // so domestic BIOS titles do not fail UTF-8 decoding.
    let title: String = bytes[0x120..0x180]
        .iter()
        .map(|&b| if (0x20..=0x7E).contains(&b) { b.to_ascii_uppercase() as char } else { ' ' })
        .collect();
    if !contains_boot_rom(&title) || !contains_cd_hardware_marker(&title) {
        return Vec::new();
    }
    parse_sega_cd_region_bytes(&bytes[0x1f0..0x200])
}

pub fn disc_supported_regions(disc: &mut CdRom) -> Vec<GenesisRegion> {
    let mut sector = vec![0; cdrom::BYTES_PER_SECTOR as usize];
    if disc.read_sector(1, CdTime::SECTOR_0_START, &mut sector).is_err() {
        return Vec::new();
    }
    let mut regions = parse_sega_cd_region_bytes(&sector[0x200..0x210]);
    if regions.is_empty() && &sector[0x110..0x120] == b"SEGA GENESIS    " {
        regions.push(GenesisRegion::Americas);
    }
    regions
}

pub fn read_bios_file(path: &Path, region: GenesisRegion) -> Result<Vec<u8>, String> {
    let mut bytes = fs::read(path)
        .map_err(|error| format!("Unable to read BIOS {}: {error}", path.display()))?;
    if sega_cd_bios_regions(&bytes).contains(&region) {
        return Ok(bytes);
    }
    if bytes.len() == 128 * 1024 {
        for word in bytes.chunks_exact_mut(2) {
            word.swap(0, 1);
        }
        if sega_cd_bios_regions(&bytes).contains(&region) {
            return Ok(bytes);
        }
    }
    Err(format!("Sega CD BIOS {} has invalid content or the wrong region", path.display()))
}

pub fn sega_cd_bios_path(system_dir: &Path, region: GenesisRegion) -> Option<PathBuf> {
    let canonical_name = match region {
        GenesisRegion::Americas => "bios_CD_U.bin",
        GenesisRegion::Europe => "bios_CD_E.bin",
        GenesisRegion::Japan => "bios_CD_J.bin",
    };
    let canonical_path = system_dir.join(canonical_name);
    if canonical_path.is_file() && read_bios_file(&canonical_path, region).is_ok() {
        return Some(canonical_path);
    }

    // Revalidate all 128 KiB files in system_dir: handles user-named dumps and multi-region BIOSes.
    let mut candidates: Vec<_> = fs::read_dir(system_dir)
        .ok()?
        .flatten()
        .map(|entry| entry.path())
        .filter(|path| {
            path != &canonical_path
                && path.is_file()
                && path.metadata().ok().map(|meta| meta.len()) == Some(128 * 1024)
        })
        .collect();
    candidates.sort();
    candidates.into_iter().find(|path| read_bios_file(path, region).is_ok())
}

pub fn base_name_for_saves(path: &Path) -> String {
    let name = path.file_stem().and_then(OsStr::to_str).unwrap_or("game").to_ascii_lowercase();
    let name = strip_disc_marker(&name);
    let sanitized: String = name
        .chars()
        .map(|character| {
            if character.is_ascii_alphanumeric() || matches!(character, '-' | '_' | ' ') {
                character
            } else {
                '_'
            }
        })
        .collect();
    let sanitized = sanitized.trim().trim_matches('.').to_string();
    if sanitized.is_empty() { "game".to_string() } else { sanitized }
}

fn strip_disc_marker(name: &str) -> String {
    let mut value = name.to_string();
    for marker in
        [" (disc ", " [disc ", " (disk ", " [disk ", "-disc-", "_disc_", "[disc-", "(disc-"]
    {
        if let Some(index) = value.find(marker) {
            value.truncate(index);
            break;
        }
    }
    value
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn protected_aleste_collection_image_fails_with_actionable_error() {
        // Authored zero-filled fixture with only identification signatures. The final
        // four bytes match the protected image's CRC without bundling its game data.
        let mut bytes = vec![0; 1048576];
        bytes[..16].copy_from_slice(&[
            0xf3, 0xed, 0x56, 0xc3, 0xd7, 0x01, 0x00, 0x00, 0x7b, 0xd3, 0xbf, 0x7a, 0xd3, 0xbf,
            0xc9, 0x00,
        ]);
        bytes[0x1d7..0x1e0]
            .copy_from_slice(&[0x31, 0xef, 0xdf, 0x3a, 0x00, 0xc0, 0x32, 0x80, 0xdf]);
        bytes[0x7ff0..0x8000].copy_from_slice(&[
            0x54, 0x4d, 0x52, 0x20, 0x53, 0x45, 0x47, 0x41, 0x00, 0x00, 0x00, 0x00, 0x39, 0x23,
            0xf0, 0x50,
        ]);
        bytes[1048572..].copy_from_slice(&[0xc4, 0xda, 0x2c, 0xa4]);
        assert_eq!(crc::Crc::<u32>::new(&crc::CRC_32_ISO_HDLC).checksum(&bytes), 0x5ae64731);
        let path = std::env::temp_dir()
            .join(format!("jgenesis-protected-collection-{}.bin", std::process::id()));
        fs::write(&path, &bytes).unwrap();
        let error = read_cartridge(&path).err().expect("Protected Collection image must fail");
        assert!(error.starts_with("UNSUPPORTED_ALESTE_COLLECTION_ROM:"));
        assert!(error.contains("compatible Game Gear ROM"));
        let archive_path = path.with_extension("zip");
        let mut archive = zip::ZipWriter::new(File::create(&archive_path).unwrap());
        archive.start_file("game.gg", zip::write::SimpleFileOptions::default()).unwrap();
        std::io::Write::write_all(&mut archive, &bytes).unwrap();
        archive.finish().unwrap();
        assert!(
            read_cartridge(&archive_path)
                .err()
                .unwrap()
                .starts_with("UNSUPPORTED_ALESTE_COLLECTION_ROM:")
        );
        fs::remove_file(archive_path).unwrap();
        // Another dump with the same header/signatures must not be classified by name.
        bytes[1048575] ^= 1;
        fs::write(&path, &bytes).unwrap();
        assert_eq!(read_cartridge(&path).unwrap().0, bytes);
        fs::remove_file(path).unwrap();
    }

    #[test]
    fn collection_emulator_hooks_fail_with_actionable_error() {
        // Original synthetic bytes, not a bundled retail ROM. The final four bytes make
        // its CRC match the known image so this exercises the entire identification guard.
        let mut bytes = vec![0; 524288];
        bytes[0x100..0x104].copy_from_slice(b"SEGA");
        bytes[0x180..0x18e].copy_from_slice(b"GM 00004049-01");
        bytes[0x18e..0x190].copy_from_slice(&[0x39, 0x4d]);
        for (offset, opcode) in [
            (0x107e, 0xa6f6u16),
            (0x12ec, 0xa6f8),
            (0x131a, 0xa6f8),
            (0x29a8, 0xa6fa),
            (0x71b62, 0xa6f6),
            (0x72738, 0xa6f4),
            (0x72750, 0xa6f4),
        ] {
            bytes[offset..offset + 2].copy_from_slice(&opcode.to_be_bytes());
        }
        bytes[524284..].copy_from_slice(&[0x89, 0x6b, 0x28, 0x62]);
        let path =
            std::env::temp_dir().join(format!("jgenesis-unsupported-{}.md", std::process::id()));
        fs::write(&path, &bytes).unwrap();
        let error = read_cartridge(&path).err().expect("Collection CPU hooks must be rejected");
        assert!(error.starts_with("UNSUPPORTED_DS_COLLECTION_ROM:"));
        assert!(error.contains("original Genesis/Mega Drive"));
        let archive_path = path.with_extension("zip");
        let mut archive = zip::ZipWriter::new(File::create(&archive_path).unwrap());
        archive.start_file("game.md", zip::write::SimpleFileOptions::default()).unwrap();
        std::io::Write::write_all(&mut archive, &bytes).unwrap();
        archive.finish().unwrap();
        assert!(
            read_cartridge(&archive_path)
                .err()
                .unwrap()
                .starts_with("UNSUPPORTED_DS_COLLECTION_ROM:")
        );
        fs::remove_file(archive_path).unwrap();
        // A different full-ROM checksum or restored normal branch must never be rejected.
        bytes[524287] ^= 1;
        fs::write(&path, &bytes).unwrap();
        assert_eq!(read_cartridge(&path).unwrap().0, bytes);
        fs::remove_file(path).unwrap();
    }

    #[test]
    fn genesis_family_geometry_covers_interlaced_output() {
        for console in [Console::Genesis, Console::SegaCd, Console::Sega32X, Console::SegaCd32X] {
            let (base_width, base_height, max_width, max_height, _) = console.default_geometry();
            assert_eq!((base_width, base_height), (320, 224));
            // Horizontal borders stay disabled; NTSC/PAL VDP interlace doubles 224/240 lines.
            for (width, height) in [(256, 224), (320, 240), (256, 448), (320, 480)] {
                assert!(
                    width <= max_width && height <= max_height,
                    "{console:?} cannot present {width}x{height} within {max_width}x{max_height}"
                );
            }
        }
    }

    #[test]
    fn eight_bit_geometry_covers_exposed_resolution_and_border_options() {
        for console in [Console::MasterSystem, Console::GameGear, Console::Sg1000] {
            let (base_width, base_height, max_width, max_height, _) = console.default_geometry();
            if console == Console::GameGear {
                assert_eq!((base_width, base_height), (160, 144));
            }
            // Upstream viewport/buffer width is 256, including its left border. PAL is at most 240 lines.
            for (width, height) in [(160, 144), (256, 192), (256, 224), (256, 240)] {
                assert!(
                    width <= max_width && height <= max_height,
                    "{console:?} cannot present {width}x{height} within {max_width}x{max_height}"
                );
            }
        }
    }

    #[test]
    fn strips_disc_markers() {
        assert_eq!(base_name_for_saves(Path::new("Sonic CD (Disc 2).cue")), "sonic cd");
        assert_eq!(base_name_for_saves(Path::new("Game-[Disc-1].chd")), "game-");
    }

    #[test]
    fn detects_cartridge_console_from_extension() {
        assert_eq!(detect_cartridge_console("sms", &[]), Console::MasterSystem);
        assert_eq!(detect_cartridge_console("gg", &[]), Console::GameGear);
        assert_eq!(detect_cartridge_console("sg", &[]), Console::Sg1000);
        assert_eq!(detect_cartridge_console("32x", &[]), Console::Sega32X);
        assert_eq!(detect_cartridge_console("md", &[]), Console::Genesis);
    }

    #[test]
    fn bin_cartridges_use_smsgg_header() {
        let mut bytes = vec![0; 0x8000];
        bytes[0x7ff0..0x7ff8].copy_from_slice(b"TMR SEGA");
        bytes[0x7fff] = 0x40;
        assert_eq!(detect_cartridge_console("bin", &bytes), Console::MasterSystem);
        bytes[0x7fff] = 0x60;
        assert_eq!(detect_cartridge_console("bin", &bytes), Console::GameGear);
    }

    #[test]
    fn rejects_ambiguous_zip_and_reads_single_rom() {
        use std::io::Write;
        let path =
            std::env::temp_dir().join(format!("jgenesis-archive-{}.zip", std::process::id()));
        let mut archive = zip::ZipWriter::new(File::create(&path).unwrap());
        let options = zip::write::SimpleFileOptions::default();
        archive.start_file("game.gg", options).unwrap();
        archive.write_all(&[1, 2, 3]).unwrap();
        archive.finish().unwrap();
        assert_eq!(read_cartridge(&path).unwrap(), (vec![1, 2, 3], "gg".into()));
        let mut archive =
            zip::ZipWriter::new_append(File::options().read(true).write(true).open(&path).unwrap())
                .unwrap();
        archive.start_file("other.sms", options).unwrap();
        archive.write_all(&[4, 5, 6]).unwrap();
        archive.finish().unwrap();
        assert!(read_cartridge(&path).unwrap_err().contains("multiple"));
        fs::remove_file(path).unwrap();
    }

    #[test]
    fn bios_lookup_requires_requested_region_and_correct_size() {
        let directory = std::env::temp_dir().join(format!("jgenesis-bios-{}", std::process::id()));
        fs::create_dir_all(&directory).unwrap();
        let mut japan = vec![0; 128 * 1024];
        japan[0x100..0x104].copy_from_slice(b"SEGA");
        japan[0x120..0x12d].copy_from_slice(b"CD2 BOOT ROM ");
        japan[0x1f0] = b'J';
        fs::write(directory.join("bios_CD_J.bin"), &japan).unwrap();
        assert!(sega_cd_bios_path(&directory, GenesisRegion::Americas).is_none());
        assert!(sega_cd_bios_path(&directory, GenesisRegion::Japan).is_some());
        // The misleading US label must not change a Japanese ROM's region.
        fs::write(directory.join("bios_CD_U.bin"), &japan).unwrap();
        assert!(sega_cd_bios_path(&directory, GenesisRegion::Americas).is_none());
        fs::remove_file(directory.join("bios_CD_J.bin")).unwrap();
        assert!(sega_cd_bios_path(&directory, GenesisRegion::Japan).is_some());
        fs::write(directory.join("bios_CD_U.bin"), vec![0; 128 * 1024]).unwrap();
        assert!(sega_cd_bios_path(&directory, GenesisRegion::Americas).is_none());
        fs::write(directory.join("bios_CD_U.bin"), vec![0; 1024]).unwrap();
        assert!(sega_cd_bios_path(&directory, GenesisRegion::Americas).is_none());

        // Real hardware variants: MEGA-CD, Shift-JIS domestic title, word-swapped, and JUE region-free.
        let mut mega_cd = vec![0; 128 * 1024];
        mega_cd[0x100..0x110].copy_from_slice(b"SEGA MEGA DRIVE ");
        mega_cd[0x120..0x130].copy_from_slice(b"MEGA-CD BOOT ROM");
        mega_cd[0x150..0x152].copy_from_slice(&[0x83, 0x5A]);
        mega_cd[0x1f0] = b'E';
        fs::write(directory.join("eu_model1.bin"), &mega_cd).unwrap();
        assert!(sega_cd_bios_path(&directory, GenesisRegion::Europe).is_some());

        let mut swapped = mega_cd.clone();
        for pair in swapped.chunks_exact_mut(2) {
            pair.swap(0, 1);
        }
        fs::remove_file(directory.join("eu_model1.bin")).unwrap();
        fs::write(directory.join("eu_swapped.bin"), &swapped).unwrap();
        assert!(sega_cd_bios_path(&directory, GenesisRegion::Europe).is_some());

        let mut region_free = vec![0; 128 * 1024];
        region_free[0x100..0x110].copy_from_slice(b"SEGA MEGA DRIVE ");
        region_free[0x120..0x12c].copy_from_slice(b"CDX BOOT ROM");
        region_free[0x1f0..0x1f3].copy_from_slice(b"JUE");
        fs::write(directory.join("free_bios.bin"), &region_free).unwrap();
        assert!(sega_cd_bios_path(&directory, GenesisRegion::Americas).is_some());
        assert!(sega_cd_bios_path(&directory, GenesisRegion::Japan).is_some());
        assert!(sega_cd_bios_path(&directory, GenesisRegion::Europe).is_some());

        fs::remove_dir_all(directory).unwrap();
    }
}
