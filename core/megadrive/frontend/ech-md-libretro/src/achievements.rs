//! What the host needs to run RetroAchievements: the console, the bytes that identify the game, and its memory.

use super::*;
use cdrom::cdtime::CdTime;

/// Console ids of RetroAchievements.
fn console_id(console: Console) -> u32 {
    match console {
        Console::Genesis => 1,
        Console::SegaCd | Console::SegaCd32X => 9,
        Console::Sega32X => 10,
        Console::MasterSystem => 11,
        Console::GameGear => 15,
        Console::Sg1000 => 33,
    }
}

/// The volume header and the ROM header: the first 512 bytes of the first track.
pub fn disc_identity(disc: &mut CdRom) -> Vec<u8> {
    let mut sector = [0; cdrom::BYTES_PER_SECTOR as usize];
    if disc.read_sector(1, CdTime::SECTOR_0_START, &mut sector).is_err() {
        return Vec::new();
    }
    let start = if sector[15] == 2 { 24 } else { 16 };
    let identity = &sector[start..start + 512];
    if identity.starts_with(b"SEGADISCSYSTEM  ") { identity.to_vec() } else { Vec::new() }
}

impl Core {
    pub fn achievement_byte(&self, address: u32) -> Option<u8> {
        match &self.emulator {
            Emulator::Genesis(emulator) => emulator.achievement_byte(address),
            Emulator::SmsGg(emulator) => emulator.achievement_byte(address),
        }
    }
}

/// 0 without a game.
#[unsafe(no_mangle)]
pub extern "C" fn emucoreh_achievements_console() -> u32 {
    lock(core_slot()).as_ref().map_or(0, |core| console_id(core.console))
}

/// Gives the receiver the bytes whose MD5 identifies the running game: the whole ROM, taken out of its
/// archive, or the header of the disc it was started from.
#[unsafe(no_mangle)]
pub extern "C" fn emucoreh_achievements_identity(
    receiver: extern "C" fn(*const u8, usize, *mut c_void),
    context: *mut c_void,
) -> bool {
    let (path, disc_identity) = {
        let guard = lock(core_slot());
        let Some(core) = guard.as_ref() else { return false };
        (core.content_path.clone(), core.disc_identity.clone())
    };
    let bytes = if is_disc_path(&path) {
        disc_identity
    } else {
        match std::panic::catch_unwind(|| read_cartridge(&path)) {
            Ok(Ok((bytes, _))) => bytes,
            _ => return false,
        }
    };
    if bytes.is_empty() {
        return false;
    }
    receiver(bytes.as_ptr(), bytes.len(), context);
    true
}

/// Copies memory by the flat addresses of RetroAchievements. Returns how many bytes there were.
///
/// # Safety
/// `output` has room for `size` bytes.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn emucoreh_achievements_read(address: u32, output: *mut u8, size: u32) -> u32 {
    let guard = lock(core_slot());
    let Some(core) = guard.as_ref() else { return 0 };
    for index in 0..size {
        let Some(byte) = address.checked_add(index).and_then(|address| core.achievement_byte(address))
        else {
            return index;
        };
        unsafe { output.add(index as usize).write(byte) };
    }
    size
}

#[cfg(test)]
mod tests {
    use super::*;

    fn directory(name: &str) -> PathBuf {
        let directory =
            std::env::temp_dir().join(format!("ech-md-achievements-{name}-{}", std::process::id()));
        std::fs::create_dir_all(&directory).unwrap();
        directory
    }

    /// Runs a program that writes bytes to the 68000 bus and then waits.
    fn genesis(name: &str, writes: &[(u32, u8)], save_ram: bool) -> Core {
        let mut rom = vec![0; 32768];
        rom[..4].copy_from_slice(&0x00fffff0u32.to_be_bytes());
        rom[4..8].copy_from_slice(&0x00000200u32.to_be_bytes());
        rom[0x100..0x110].copy_from_slice(b"SEGA MEGA DRIVE ");
        if save_ram {
            rom[0x1b0..0x1b4].copy_from_slice(&[b'R', b'A', 0xf8, 0x20]);
            rom[0x1b4..0x1b8].copy_from_slice(&0x00200001u32.to_be_bytes());
            rom[0x1b8..0x1bc].copy_from_slice(&0x00203fffu32.to_be_bytes());
        }
        let mut program = Vec::new();
        for (address, value) in writes {
            program.extend_from_slice(&[0x13, 0xfc, 0, *value]); // MOVE.B #value, address
            program.extend_from_slice(&address.to_be_bytes());
        }
        program.extend_from_slice(&[0x60, 0xfe]); // BRA to itself
        rom[0x200..0x200 + program.len()].copy_from_slice(&program);
        let directory = directory(name);
        let mut writer = FsSaveWriter::new(directory.clone(), name.into());
        let emulator = GenesisEmulator::create(
            GenesisHardware::Standalone,
            Some(rom),
            None,
            None,
            options::genesis(),
            &mut writer,
        )
        .unwrap();
        let mut core =
            Core::new(Emulator::Genesis(emulator), writer, Console::Genesis, directory.join("game.md"));
        for _ in 0..2 {
            core.run_frame(Inputs::Genesis(GenesisInputs::default())).unwrap();
        }
        core
    }

    #[test]
    fn genesis_memory_has_the_layout_of_achievements() {
        let core = genesis("ram", &[(0xff0000, 0x12), (0xff0001, 0x34), (0xffffff, 0x56)], false);
        // The bytes of a word are swapped, as in the cores that achievements are made with.
        assert_eq!(core.achievement_byte(0), Some(0x34));
        assert_eq!(core.achievement_byte(1), Some(0x12));
        assert_eq!(core.achievement_byte(0xfffe), Some(0x56));
        assert_eq!(core.achievement_byte(0x10000), None, "no save memory in the cartridge");
        assert_eq!(core.achievement_byte(u32::MAX), None);
    }

    #[test]
    fn save_memory_is_read_by_its_address_on_the_bus() {
        let core = genesis("sram", &[(0x200001, 0x77), (0x200103, 0x88)], true);
        assert_eq!(core.achievement_byte(0x10001), Some(0x77));
        assert_eq!(core.achievement_byte(0x10103), Some(0x88));
        assert_eq!(core.achievement_byte(0x10000), Some(0xff), "the memory is only on odd addresses");
        assert_eq!(core.achievement_byte(0x20000), None);
    }

    fn eight_bit(name: &str, hardware: SmsGgHardware, console: Console) -> Core {
        let mut rom = vec![0; 32768];
        // DI; LD A,55h; LD (C012h),A; JR to itself
        rom[..8].copy_from_slice(&[0xf3, 0x3e, 0x55, 0x32, 0x12, 0xc0, 0x18, 0xfe]);
        rom[0x2005] = 0x66;
        let directory = directory(name);
        let mut writer = FsSaveWriter::new(directory.clone(), name.into());
        let emulator =
            SmsGgEmulator::create(Some(rom), None, hardware, options::smsgg(console), &mut writer);
        let mut core = Core::new(Emulator::SmsGg(emulator), writer, console, directory.join("game"));
        core.run_frame(Inputs::SmsGg(SmsGgInputs::default())).unwrap();
        core
    }

    #[test]
    fn eight_bit_memory_has_the_layout_of_achievements() {
        for (name, hardware, console) in [
            ("sms", SmsGgHardware::MasterSystem, Console::MasterSystem),
            ("gg", SmsGgHardware::GameGear, Console::GameGear),
        ] {
            let core = eight_bit(name, hardware, console);
            assert_eq!(core.achievement_byte(0x12), Some(0x55));
            assert_eq!(core.achievement_byte(0x2000), Some(0), "memory of the cartridge");
            assert_eq!(core.achievement_byte(0x9fff), Some(0));
            assert_eq!(core.achievement_byte(0xa000), None);
        }
        let core = eight_bit("sg", SmsGgHardware::Sg1000, Console::Sg1000);
        assert_eq!(core.achievement_byte(0x12), Some(0x55));
        assert_eq!(core.achievement_byte(0x412), Some(0x55), "1 KB is mirrored");
        assert_eq!(core.achievement_byte(0x2005), Some(0x66), "the bus at 2000h");
        assert_eq!(core.achievement_byte(0x6000), None);
    }

    #[test]
    fn a_disc_is_known_by_its_header() {
        let directory = directory("disc");
        let cue = directory.join("disc.cue");
        std::fs::write(&cue, "FILE \"disc.bin\" BINARY\n TRACK 01 MODE1/2048\n INDEX 01 00:00:00\n")
            .unwrap();
        let mut bytes = vec![0; 2048 * 16];
        bytes[600] = 9;
        std::fs::write(directory.join("disc.bin"), &bytes).unwrap();
        let read = || disc_identity(&mut CdRom::open(&cue, CdRomFileFormat::CueBin).unwrap());
        assert!(read().is_empty(), "not a disc of the Sega CD");
        bytes[..16].copy_from_slice(b"SEGADISCSYSTEM  ");
        bytes[511] = 7;
        std::fs::write(directory.join("disc.bin"), &bytes).unwrap();
        assert_eq!(read(), &bytes[..512]);
        std::fs::remove_dir_all(directory).unwrap();
    }

    #[test]
    fn every_console_has_its_id() {
        for (console, id) in [
            (Console::Genesis, 1),
            (Console::SegaCd, 9),
            (Console::SegaCd32X, 9),
            (Console::Sega32X, 10),
            (Console::MasterSystem, 11),
            (Console::GameGear, 15),
            (Console::Sg1000, 33),
        ] {
            assert_eq!(console_id(console), id);
        }
    }
}
