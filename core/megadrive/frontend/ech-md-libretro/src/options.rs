use super::*;
use ech_md_common::frontend::TimingMode;
use std::num::NonZeroU64;

const OPTIONS: &[(&CStr, &CStr)] = &[
    #[cfg(feature = "jit-runtime")]
    (c"ech_md_jit_backend", c"QA experimental CPU backend; interpreter|native"),
    (c"ech_md_sh2_predecode", c"32X SH-2 predecoded blocks; disabled|enabled"),
    (c"ech_md_sh2_jit", c"32X SH-2 JIT recompiler; enabled|disabled"),
    (c"ech_md_32x_sh2_clock", c"32X CPU speed; 100|67|33"),
    (c"ech_md_region", c"Region (restart); auto|americas|europe|japan"),
    (c"ech_md_timing", c"Timing (restart); auto|ntsc|pal"),
    (c"ech_md_remove_sprite_limit", c"Remove sprite limit; disabled|enabled"),
    (c"ech_md_genesis_lpf", c"Genesis low-pass filter; enabled|disabled"),
    (c"ech_md_sms_fm", c"Master System FM sound; enabled|disabled"),
    (c"ech_md_sms_crop_vertical_border", c"Master System crop vertical border; enabled|disabled"),
    (c"ech_md_gg_sms_resolution", c"Game Gear full SMS resolution; disabled|enabled"),
];

pub fn register(callback: retro_environment_t) {
    let mut variables: Vec<_> = OPTIONS
        .iter()
        .map(|(key, value)| retro_variable { key: key.as_ptr(), value: value.as_ptr() })
        .collect();
    variables.push(retro_variable { key: std::ptr::null(), value: std::ptr::null() });
    unsafe {
        callback(RETRO_ENVIRONMENT_SET_VARIABLES, variables.as_mut_ptr().cast());
    }
}

fn value(key: &CStr) -> Option<String> {
    let callback = lock(environment()).frontend?;
    let mut variable = retro_variable { key: key.as_ptr(), value: std::ptr::null() };
    if !unsafe {
        callback(RETRO_ENVIRONMENT_GET_VARIABLE, (&mut variable as *mut retro_variable).cast())
    } || variable.value.is_null()
    {
        return None;
    }
    Some(unsafe { CStr::from_ptr(variable.value) }.to_string_lossy().into_owned())
}

fn enabled(key: &CStr, default: bool) -> bool {
    value(key).map_or(default, |value| value == "enabled")
}

pub fn save_id() -> Option<String> {
    value(c"ech_md_save_id").filter(|value| valid_save_id(value))
}

fn valid_save_id(value: &str) -> bool {
    !value.is_empty()
        && value.len() <= 128
        && value.bytes().all(|byte| byte.is_ascii_alphanumeric() || byte == b'-' || byte == b'_')
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn save_id_cannot_escape_directory() {
        assert!(valid_save_id("megadrive_8fa-34"));
        for value in ["", "../save", "/save", "C:\\save", ".", "game.sav"] {
            assert!(!valid_save_id(value));
        }
        assert!(!valid_save_id(&"a".repeat(129)));
    }
}

pub fn changed() -> bool {
    let Some(callback) = lock(environment()).frontend else {
        return false;
    };
    let mut changed = false;
    unsafe {
        callback(RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE, (&mut changed as *mut bool).cast());
    }
    changed
}

pub fn sh2_predecode() -> bool {
    enabled(c"ech_md_sh2_predecode", false)
}

pub fn sh2_jit() -> bool {
    enabled(c"ech_md_sh2_jit", true)
}

pub fn genesis() -> GenesisEmulatorConfig {
    let mut config = GenesisEmulatorConfig::default();
    config.forced_region = match value(c"ech_md_region").as_deref() {
        Some("americas") => Some(GenesisRegion::Americas),
        Some("europe") => Some(GenesisRegion::Europe),
        Some("japan") => Some(GenesisRegion::Japan),
        _ => None,
    };
    config.forced_timing_mode = match value(c"ech_md_timing").as_deref() {
        Some("ntsc") => Some(TimingMode::Ntsc),
        Some("pal") => Some(TimingMode::Pal),
        _ => None,
    };
    config.remove_sprite_limits = enabled(c"ech_md_remove_sprite_limit", false);
    config.genesis_lpf_enabled = enabled(c"ech_md_genesis_lpf", true);
    // The SH-2s run at three times the 68000 clock; 2 and 1 underclock them for slow devices.
    config.sega_32x.sh2_clock_multiplier = match value(c"ech_md_32x_sh2_clock").as_deref() {
        Some("67") => NonZeroU64::new(2),
        Some("33") => NonZeroU64::new(1),
        _ => None,
    }
    .unwrap_or(config.sega_32x.sh2_clock_multiplier);
    config
}

pub fn smsgg(console: Console) -> SmsGgEmulatorConfig {
    let mut config = super::smsgg_config();
    config.sms_timing_mode = if value(c"ech_md_timing").as_deref() == Some("pal") {
        TimingMode::Pal
    } else {
        TimingMode::Ntsc
    };
    config.forced_region = match value(c"ech_md_region").as_deref() {
        Some("japan") => Some(smsgg_config::SmsGgRegion::Domestic),
        Some("americas" | "europe") => Some(smsgg_config::SmsGgRegion::International),
        _ => None,
    };
    config.remove_sprite_limit = enabled(c"ech_md_remove_sprite_limit", false);
    config.fm_sound_unit_enabled =
        console == Console::MasterSystem && enabled(c"ech_md_sms_fm", true);
    config.sms_crop_vertical_border = enabled(c"ech_md_sms_crop_vertical_border", true);
    config.gg_use_sms_resolution = enabled(c"ech_md_gg_sms_resolution", false);
    config
}

#[cfg(feature = "jit-runtime")]
pub fn jit_backend_native() -> bool {
    value(c"ech_md_jit_backend").as_deref() == Some("native")
}
