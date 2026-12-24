//! YM2612 FM synthesis sound chip, also known as the OPN2
//!
//! This implementation is mostly based on community research documented here:
//! <http://gendev.spritesmind.net/forum/viewtopic.php?f=24&t=386>

mod debug;
mod envelope;
mod lfo;
mod phase;
mod timer;

use crate::ym2612::envelope::EnvelopeGenerator;
use crate::ym2612::lfo::LowFrequencyOscillator;
use crate::ym2612::phase::PhaseGenerator;
use crate::ym2612::timer::{TimerA, TimerB, TimerControl, TimerTickEffect};
use bincode::{Decode, Encode};
use genesis_config::{GenesisEmulatorConfig, Opn2BusyBehavior};
use jgenesis_common::num::GetBit;
use std::{array, mem};

pub use debug::{
    Channel3FrequencyMode, ChannelRegisters, GlobalRegisters, LfoState, OperatorRegisters,
    TimerState, Ym2612DebugView,
};

const FM_SAMPLE_DIVIDER: u8 = 24;

// Operator output is signed 14-bit
const OPERATOR_OUTPUT_MIN: i16 = -0x2000;
const OPERATOR_OUTPUT_MAX: i16 = 0x1FFF;

// Group 1 is channels 1-3 (idx 0-2), group 2 is channels 4-6 (idx 3-5)
const GROUP_1_BASE_CHANNEL: usize = 0;
const GROUP_2_BASE_CHANNEL: usize = 3;

fn compute_key_code(f_number: u16, block: u8) -> u8 {
    // Bits 4-2: Block
    // Bit 1: F11
    // Bit 0: (F11 & (F10 | F9 | F8)) | (!F11 & F10 & F9 & F8)
    let f11 = f_number.bit(10);
    let f10 = f_number.bit(9);
    let f9 = f_number.bit(8);
    let f8 = f_number.bit(7);
    (block << 2)
        | (u8::from(f11) << 1)
        | u8::from((f11 && (f10 || f9 || f8)) || (!f11 && f10 && f9 && f8))
}

#[derive(Debug, Clone, Default, Encode, Decode)]
struct FmOperator {
    phase: PhaseGenerator,
    envelope: EnvelopeGenerator,
    am_enabled: bool,
    current_output: i16,
    last_output: i16,
    // Values used in output calculation that are copied here for convenience
    lfo_counter: u8,
    am_sensitivity: u8,
}

// Envelope attenuation (4.6 fixed point) from which attenuation_to_amplitude() is always 0
const SILENT_ATTENUATION: u16 = 13 << 6;

impl FmOperator {
    fn update_frequency(&mut self, f_number: u16, block: u8) {
        self.phase.f_number = f_number;
        self.phase.block = block;
        self.envelope.update_key_scale_rate(f_number, block);
    }

    fn update_key_scale(&mut self, key_scale: u8) {
        self.envelope.key_scale = key_scale;
        self.envelope.update_key_scale_rate(self.phase.f_number, self.phase.block);
    }

    fn key_on_or_off(&mut self, value: bool) {
        if value {
            if !self.envelope.is_key_on() {
                self.phase.reset();
                self.envelope.key_on();
            }
        } else {
            self.envelope.key_off();
        }
    }

    fn sample_clock(&mut self, modulation_input: i16) -> i16 {
        // Above this attenuation the amplitude shifts down to 0 whatever the phase is, and tremolo
        // only adds to it. Most operators are in this state most of the time.
        if self.envelope.current_attenuation() >= SILENT_ATTENUATION {
            self.last_output = self.current_output;
            self.current_output = 0;
            return 0;
        }

        let phase = self.phase.current_phase().wrapping_add_signed(modulation_input);

        // Phase is a 10-bit value that represents a number in the range 0 to 2*PI.
        // Actual hardware splits this into a sign bit and a half-phase value from 0 to PI, computes
        // the amplitude based on the half-phase, and then applies the sign bit at final output
        let sign = phase.bit(9);
        let sine_attenuation = phase_to_attenuation(phase);

        let envelope_attenuation = self.envelope.current_attenuation();
        let envelope_am_attenuation = if self.am_enabled {
            let am_attenuation = lfo::amplitude_modulation(self.lfo_counter, self.am_sensitivity);
            (envelope_attenuation + am_attenuation).clamp(0, envelope::MAX_ATTENUATION)
        } else {
            envelope_attenuation
        };

        // Add phase attenuation (4.8 fixed-point) and envelope/AM attenuation (4.6 fixed-point)
        let total_attenuation = sine_attenuation + (envelope_am_attenuation << 2);

        // Compute final output, adding the sign bit back in
        let amplitude = attenuation_to_amplitude(total_attenuation);
        let output = if sign { -(amplitude as i16) } else { amplitude as i16 };

        self.last_output = self.current_output;
        self.current_output = output;

        output
    }
}

// Logic based on http://gendev.spritesmind.net/forum/viewtopic.php?p=6114#p6114
const QUARTER_LOG_SINE_TABLE: [u16; 256] = [
    0x0859, 0x06c3, 0x0607, 0x058b, 0x052e, 0x04e4, 0x04a6, 0x0471, 0x0443, 0x041a, 0x03f5, 0x03d3,
    0x03b5, 0x0398, 0x037e, 0x0365, 0x034e, 0x0339, 0x0324, 0x0311, 0x02ff, 0x02ed, 0x02dc, 0x02cd,
    0x02bd, 0x02af, 0x02a0, 0x0293, 0x0286, 0x0279, 0x026d, 0x0261, 0x0256, 0x024b, 0x0240, 0x0236,
    0x022c, 0x0222, 0x0218, 0x020f, 0x0206, 0x01fd, 0x01f5, 0x01ec, 0x01e4, 0x01dc, 0x01d4, 0x01cd,
    0x01c5, 0x01be, 0x01b7, 0x01b0, 0x01a9, 0x01a2, 0x019b, 0x0195, 0x018f, 0x0188, 0x0182, 0x017c,
    0x0177, 0x0171, 0x016b, 0x0166, 0x0160, 0x015b, 0x0155, 0x0150, 0x014b, 0x0146, 0x0141, 0x013c,
    0x0137, 0x0133, 0x012e, 0x0129, 0x0125, 0x0121, 0x011c, 0x0118, 0x0114, 0x010f, 0x010b, 0x0107,
    0x0103, 0x00ff, 0x00fb, 0x00f8, 0x00f4, 0x00f0, 0x00ec, 0x00e9, 0x00e5, 0x00e2, 0x00de, 0x00db,
    0x00d7, 0x00d4, 0x00d1, 0x00cd, 0x00ca, 0x00c7, 0x00c4, 0x00c1, 0x00be, 0x00bb, 0x00b8, 0x00b5,
    0x00b2, 0x00af, 0x00ac, 0x00a9, 0x00a7, 0x00a4, 0x00a1, 0x009f, 0x009c, 0x0099, 0x0097, 0x0094,
    0x0092, 0x008f, 0x008d, 0x008a, 0x0088, 0x0086, 0x0083, 0x0081, 0x007f, 0x007d, 0x007a, 0x0078,
    0x0076, 0x0074, 0x0072, 0x0070, 0x006e, 0x006c, 0x006a, 0x0068, 0x0066, 0x0064, 0x0062, 0x0060,
    0x005e, 0x005c, 0x005b, 0x0059, 0x0057, 0x0055, 0x0053, 0x0052, 0x0050, 0x004e, 0x004d, 0x004b,
    0x004a, 0x0048, 0x0046, 0x0045, 0x0043, 0x0042, 0x0040, 0x003f, 0x003e, 0x003c, 0x003b, 0x0039,
    0x0038, 0x0037, 0x0035, 0x0034, 0x0033, 0x0031, 0x0030, 0x002f, 0x002e, 0x002d, 0x002b, 0x002a,
    0x0029, 0x0028, 0x0027, 0x0026, 0x0025, 0x0024, 0x0023, 0x0022, 0x0021, 0x0020, 0x001f, 0x001e,
    0x001d, 0x001c, 0x001b, 0x001a, 0x0019, 0x0018, 0x0017, 0x0017, 0x0016, 0x0015, 0x0014, 0x0014,
    0x0013, 0x0012, 0x0011, 0x0011, 0x0010, 0x000f, 0x000f, 0x000e, 0x000d, 0x000d, 0x000c, 0x000c,
    0x000b, 0x000a, 0x000a, 0x0009, 0x0009, 0x0008, 0x0008, 0x0007, 0x0007, 0x0007, 0x0006, 0x0006,
    0x0005, 0x0005, 0x0005, 0x0004, 0x0004, 0x0004, 0x0003, 0x0003, 0x0003, 0x0002, 0x0002, 0x0002,
    0x0002, 0x0001, 0x0001, 0x0001, 0x0001, 0x0001, 0x0001, 0x0001, 0x0000, 0x0000, 0x0000, 0x0000,
    0x0000, 0x0000, 0x0000, 0x0000,
];

const POW2_TABLE: [u16; 256] = [
    0x07fa, 0x07f5, 0x07ef, 0x07ea, 0x07e4, 0x07df, 0x07da, 0x07d4, 0x07cf, 0x07c9, 0x07c4, 0x07bf,
    0x07b9, 0x07b4, 0x07ae, 0x07a9, 0x07a4, 0x079f, 0x0799, 0x0794, 0x078f, 0x078a, 0x0784, 0x077f,
    0x077a, 0x0775, 0x0770, 0x076a, 0x0765, 0x0760, 0x075b, 0x0756, 0x0751, 0x074c, 0x0747, 0x0742,
    0x073d, 0x0738, 0x0733, 0x072e, 0x0729, 0x0724, 0x071f, 0x071a, 0x0715, 0x0710, 0x070b, 0x0706,
    0x0702, 0x06fd, 0x06f8, 0x06f3, 0x06ee, 0x06e9, 0x06e5, 0x06e0, 0x06db, 0x06d6, 0x06d2, 0x06cd,
    0x06c8, 0x06c4, 0x06bf, 0x06ba, 0x06b5, 0x06b1, 0x06ac, 0x06a8, 0x06a3, 0x069e, 0x069a, 0x0695,
    0x0691, 0x068c, 0x0688, 0x0683, 0x067f, 0x067a, 0x0676, 0x0671, 0x066d, 0x0668, 0x0664, 0x065f,
    0x065b, 0x0657, 0x0652, 0x064e, 0x0649, 0x0645, 0x0641, 0x063c, 0x0638, 0x0634, 0x0630, 0x062b,
    0x0627, 0x0623, 0x061e, 0x061a, 0x0616, 0x0612, 0x060e, 0x0609, 0x0605, 0x0601, 0x05fd, 0x05f9,
    0x05f5, 0x05f0, 0x05ec, 0x05e8, 0x05e4, 0x05e0, 0x05dc, 0x05d8, 0x05d4, 0x05d0, 0x05cc, 0x05c8,
    0x05c4, 0x05c0, 0x05bc, 0x05b8, 0x05b4, 0x05b0, 0x05ac, 0x05a8, 0x05a4, 0x05a0, 0x059c, 0x0599,
    0x0595, 0x0591, 0x058d, 0x0589, 0x0585, 0x0581, 0x057e, 0x057a, 0x0576, 0x0572, 0x056f, 0x056b,
    0x0567, 0x0563, 0x0560, 0x055c, 0x0558, 0x0554, 0x0551, 0x054d, 0x0549, 0x0546, 0x0542, 0x053e,
    0x053b, 0x0537, 0x0534, 0x0530, 0x052c, 0x0529, 0x0525, 0x0522, 0x051e, 0x051b, 0x0517, 0x0514,
    0x0510, 0x050c, 0x0509, 0x0506, 0x0502, 0x04ff, 0x04fb, 0x04f8, 0x04f4, 0x04f1, 0x04ed, 0x04ea,
    0x04e7, 0x04e3, 0x04e0, 0x04dc, 0x04d9, 0x04d6, 0x04d2, 0x04cf, 0x04cc, 0x04c8, 0x04c5, 0x04c2,
    0x04be, 0x04bb, 0x04b8, 0x04b5, 0x04b1, 0x04ae, 0x04ab, 0x04a8, 0x04a4, 0x04a1, 0x049e, 0x049b,
    0x0498, 0x0494, 0x0491, 0x048e, 0x048b, 0x0488, 0x0485, 0x0482, 0x047e, 0x047b, 0x0478, 0x0475,
    0x0472, 0x046f, 0x046c, 0x0469, 0x0466, 0x0463, 0x0460, 0x045d, 0x045a, 0x0457, 0x0454, 0x0451,
    0x044e, 0x044b, 0x0448, 0x0445, 0x0442, 0x043f, 0x043c, 0x0439, 0x0436, 0x0433, 0x0430, 0x042d,
    0x042a, 0x0428, 0x0425, 0x0422, 0x041f, 0x041c, 0x0419, 0x0416, 0x0414, 0x0411, 0x040e, 0x040b,
    0x0408, 0x0406, 0x0403, 0x0400,
];

#[inline]
fn phase_to_attenuation(phase: u16) -> u16 {
    // Actual hardware has a 256-entry quarter-sine table; mirror bit 8 for the second quarter-phase.
    let quarter = if phase.bit(8) { !phase } else { phase } & 0xFF;
    QUARTER_LOG_SINE_TABLE[quarter as usize]
}

// Logic based on http://gendev.spritesmind.net/forum/viewtopic.php?p=6114#p6114
#[inline]
fn attenuation_to_amplitude(attenuation: u16) -> u16 {
    // Attenuation is interpreted as a 5.8 fixed-point number on a log2 scale
    let int_part = (attenuation >> 8) & 0x1F;
    if int_part >= 13 {
        // Final result is guaranteed to shift down to 0
        // Int part is applied as a right shift to 13-bit values
        return 0;
    }

    let fract_part = attenuation & 0xFF;
    let fract_pow2 = POW2_TABLE[fract_part as usize];
    (fract_pow2 << 2) >> int_part
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, Encode, Decode)]
enum FrequencyMode {
    #[default]
    Single,
    Multiple,
}

#[derive(Debug, Clone, Encode, Decode)]
struct FmChannel {
    operators: [FmOperator; 4],
    mode: FrequencyMode,
    pending_ch_f_number_high: u8,
    channel_f_number: u16,
    pending_ch_block: u8,
    channel_block: u8,
    pending_op_f_numbers_high: [u8; 3],
    operator_f_numbers: [u16; 3],
    pending_op_blocks: [u8; 3],
    operator_blocks: [u8; 3],
    algorithm: u8,
    feedback_level: u8,
    am_sensitivity: u8,
    fm_sensitivity: u8,
    l_output: bool,
    r_output: bool,
    current_output: i16,
}

impl FmChannel {
    fn new() -> Self {
        Self {
            operators: array::from_fn(|_| FmOperator::default()),
            mode: FrequencyMode::Single,
            pending_ch_f_number_high: 0,
            channel_f_number: 0,
            pending_ch_block: 0,
            channel_block: 0,
            pending_op_f_numbers_high: [0; 3],
            operator_f_numbers: [0; 3],
            pending_op_blocks: [0; 3],
            operator_blocks: [0; 3],
            algorithm: 0,
            feedback_level: 0,
            am_sensitivity: 0,
            fm_sensitivity: 0,
            l_output: true,
            r_output: true,
            current_output: 0,
        }
    }

    #[inline]
    fn clock(&mut self, lfo_counter: u8, quantization_mask: i16) {
        for operator in &mut self.operators {
            operator.phase.clock(lfo_counter, self.fm_sensitivity);
            operator.envelope.clock(&mut operator.phase);

            operator.lfo_counter = lfo_counter;
            operator.am_sensitivity = self.am_sensitivity;
        }

        self.generate_sample(quantization_mask);
    }

    fn generate_sample(&mut self, out_mask: i16) {
        macro_rules! carrier_sum {
            ($($carrier:expr),*) => {
                {
                    let mut sum = 0;
                    $(sum += $carrier & out_mask;)*
                    sum.clamp(OPERATOR_OUTPUT_MIN & out_mask, OPERATOR_OUTPUT_MAX & out_mask)
                }
            }
        }

        let op1_feedback = match self.feedback_level {
            0 => 0,
            f => (self.operators[0].current_output + self.operators[0].last_output) >> (10 - f),
        };

        // Operator order is 1 -> 3 -> 2 -> 4, per http://gendev.spritesmind.net/forum/viewtopic.php?p=30063#p30063
        // Additionally, when two operators execute consecutively, if the first one modulates the
        // second one, it will use the operator output from the previous cycle instead of the current
        // cycle. This is due to how the chip pipelines operator evaluation internally.
        let sample = match self.algorithm {
            0 => {
                // O1 -> O2 -> O3 -> O4 -> Output
                let m1 = self.operators[0].sample_clock(op1_feedback);

                let m2_old = self.operators[1].current_output;
                self.operators[1].sample_clock(m1 >> 1);

                let m3 = self.operators[2].sample_clock(m2_old >> 1);
                let c4 = self.operators[3].sample_clock(m3 >> 1);

                c4 & out_mask
            }
            1 => {
                // O1 --|
                //      --> O3 -> O4 -> Output
                // O2 --|
                let m1_old = self.operators[0].current_output;
                self.operators[0].sample_clock(op1_feedback);

                let m2_old = self.operators[1].current_output;
                self.operators[1].sample_clock(0);

                let m3 = self.operators[2].sample_clock((m1_old + m2_old) >> 1);
                let c4 = self.operators[3].sample_clock(m3 >> 1);

                c4 & out_mask
            }
            2 => {
                //       O1 --|
                //            --> O4 -> Output
                // O2 -> O3 --|
                let m1 = self.operators[0].sample_clock(op1_feedback);

                let m2_old = self.operators[1].current_output;
                self.operators[1].sample_clock(0);

                let m3 = self.operators[2].sample_clock(m2_old >> 1);
                let c4 = self.operators[3].sample_clock((m1 + m3) >> 1);

                c4 & out_mask
            }
            3 => {
                // O1 -> O2 --|
                //            --> O4 -> Output
                //       O3 --|
                let m1 = self.operators[0].sample_clock(op1_feedback);

                let m2_old = self.operators[1].current_output;
                self.operators[1].sample_clock(m1 >> 1);

                let m3 = self.operators[2].sample_clock(0);
                let c4 = self.operators[3].sample_clock((m2_old + m3) >> 1);

                c4 & out_mask
            }
            4 => {
                // O1 -> O2 --|
                //            --> Output
                // O3 -> O4 --|
                let m1 = self.operators[0].sample_clock(op1_feedback);
                let c2 = self.operators[1].sample_clock(m1 >> 1);
                let m3 = self.operators[2].sample_clock(0);
                let c4 = self.operators[3].sample_clock(m3 >> 1);

                carrier_sum!(c2, c4)
            }
            5 => {
                //      --> O2 --|
                //      |        |
                // O1 --|-> O3 ----> Output
                //      |        |
                //      --> O4 --|
                let m1_old = self.operators[0].current_output;
                let m1 = self.operators[0].sample_clock(op1_feedback);
                let c2 = self.operators[1].sample_clock(m1 >> 1);
                let c3 = self.operators[2].sample_clock(m1_old >> 1);
                let c4 = self.operators[3].sample_clock(m1 >> 1);

                carrier_sum!(c2, c3, c4)
            }
            6 => {
                // O1 --> O2 --|
                //             |
                //        O3 ----> Output
                //             |
                //        O4 --|
                let m1 = self.operators[0].sample_clock(op1_feedback);
                let c2 = self.operators[1].sample_clock(m1 >> 1);
                let c3 = self.operators[2].sample_clock(0);
                let c4 = self.operators[3].sample_clock(0);

                carrier_sum!(c2, c3, c4)
            }
            7 => {
                // O1 --|
                //      |
                // O2 --|
                //      --> Output
                // O3 --|
                //      |
                // O4 --|
                let c1 = self.operators[0].sample_clock(op1_feedback);
                let c2 = self.operators[1].sample_clock(0);
                let c3 = self.operators[2].sample_clock(0);
                let c4 = self.operators[3].sample_clock(0);

                carrier_sum!(c1, c2, c3, c4)
            }
            _ => panic!("invalid algorithm: {}", self.algorithm),
        };

        self.current_output = sample;
    }

    // Update phase generator F-numbers & blocks after channel-level F-number, block, or frequency mode is updated
    fn update_phase_generators(&mut self) {
        match self.mode {
            FrequencyMode::Single => {
                let f_number = self.channel_f_number;
                let block = self.channel_block;
                for operator in &mut self.operators {
                    operator.update_frequency(f_number, block);
                }
            }
            FrequencyMode::Multiple => {
                for i in 0..3 {
                    let f_number = self.operator_f_numbers[i];
                    let block = self.operator_blocks[i];

                    self.operators[i].update_frequency(f_number, block);
                }

                let last_f_number = self.channel_f_number;
                let last_block = self.channel_block;

                self.operators[3].update_frequency(last_f_number, last_block);
            }
        }
    }
}

impl Default for FmChannel {
    fn default() -> Self {
        Self::new()
    }
}

// The YM2612 always raises the BUSY line for exactly 32 internal cycles after a register write
const WRITE_BUSY_CYCLES: u8 = 32;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, Encode, Decode)]
pub enum RegisterGroup {
    // Channel 1-3 and global registers
    #[default]
    One,
    // Channel 4-6 registers
    Two,
}

trait GenesisConfigExt {
    fn channels_muted(&self) -> [bool; 6];
}

impl GenesisConfigExt for GenesisEmulatorConfig {
    fn channels_muted(&self) -> [bool; 6] {
        self.ym2612_channels_enabled.map(|enabled| !enabled)
    }
}

#[derive(Debug, Clone, Encode, Decode)]
pub struct Ym2612 {
    channels: [FmChannel; 6],
    channels_muted: [bool; 6],
    dac_channel_enabled: bool,
    dac_channel_sample: u8,
    lfo: LowFrequencyOscillator,
    selected_register: u8,
    selected_register_group: RegisterGroup,
    sample_divider: u8,
    busy_cycles_remaining: u8,
    timer_a: TimerA,
    timer_b: TimerB,
    csm_enabled: bool,
    quantize_output: bool,
    emulate_ladder_effect: bool,
    busy_behavior: Opn2BusyBehavior,
    last_status_read: u8,
    status_decay_samples_remaining: u32,
    output_samples: Vec<(f64, f64)>,
}

impl Ym2612 {
    #[must_use]
    pub fn new(config: &GenesisEmulatorConfig) -> Self {
        Self::new_internal(
            config.channels_muted(),
            config.quantize_ym2612_output,
            config.emulate_ym2612_ladder_effect,
            config.opn2_busy_behavior,
            FM_SAMPLE_DIVIDER,
            Vec::with_capacity(500),
        )
    }

    fn new_internal(
        channels_muted: [bool; 6],
        quantize_output: bool,
        emulate_ladder_effect: bool,
        busy_behavior: Opn2BusyBehavior,
        sample_divider: u8,
        output_samples: Vec<(f64, f64)>,
    ) -> Self {
        Self {
            channels: array::from_fn(|_| FmChannel::default()),
            channels_muted,
            dac_channel_enabled: false,
            dac_channel_sample: 128,
            lfo: LowFrequencyOscillator::new(),
            selected_register: 0,
            selected_register_group: RegisterGroup::default(),
            sample_divider,
            busy_cycles_remaining: 0,
            timer_a: TimerA::new(),
            timer_b: TimerB::new(),
            csm_enabled: false,
            quantize_output,
            emulate_ladder_effect,
            busy_behavior,
            last_status_read: 0,
            status_decay_samples_remaining: 0,
            output_samples,
        }
    }

    pub fn reset(&mut self) {
        *self = Self::new_internal(
            self.channels_muted,
            self.quantize_output,
            self.emulate_ladder_effect,
            self.busy_behavior,
            self.sample_divider,
            mem::take(&mut self.output_samples),
        );
    }

    // Set the address register and set group to 1 (system registers + channels 1-3)
    pub fn write_address_1(&mut self, value: u8) {
        self.selected_register = value;
        self.selected_register_group = RegisterGroup::One;
    }

    // Set the address register and set group to 2 (channels 4-6)
    pub fn write_address_2(&mut self, value: u8) {
        self.selected_register = value;
        self.selected_register_group = RegisterGroup::Two;
    }

    // Write to the data port
    // Whether this is a group 1 or 2 write depends solely on which address register was last written
    pub fn write_data(&mut self, value: u8) {
        match self.selected_register_group {
            RegisterGroup::One => self.write_group_1_register(value),
            RegisterGroup::Two => self.write_group_2_register(value),
        }
    }

    // Write to the data port for group 1 (system registers + channels 1-3)
    fn write_group_1_register(&mut self, value: u8) {
        if self.selected_register != 0x2A {
            log::trace!("G1: Wrote {value:02X} to {:02X}", self.selected_register);
        }

        self.busy_cycles_remaining = WRITE_BUSY_CYCLES;

        let register = self.selected_register;
        match register {
            0x22 => {
                // LFO configuration register
                let lfo_enabled = value.bit(3);
                self.lfo.set_enabled(lfo_enabled);

                let lfo_frequency = value & 0x07;
                self.lfo.set_frequency(lfo_frequency);

                log::trace!("LFO enabled: {lfo_enabled}");
                log::trace!("LFO frequency: {lfo_frequency}");
            }
            0x24 => {
                // Timer A interval bits 9-2
                self.timer_a.write_interval_high(value);

                log::trace!("Timer A interval: {}", self.timer_a.interval());
            }
            0x25 => {
                // Timer A interval bits 1-0
                self.timer_a.write_interval_low(value);

                log::trace!("Timer A interval: {}", self.timer_a.interval());
            }
            0x26 => {
                // Timer B interval
                self.timer_b.interval = value;

                log::trace!("Timer B interval: {}", self.timer_b.interval);
            }
            0x27 => {
                // Channel 3 mode + timer control
                let mode =
                    if value & 0xC0 != 0 { FrequencyMode::Multiple } else { FrequencyMode::Single };
                self.csm_enabled = value & 0xC0 == 0x80;

                // Mode applies only to channel 3
                let channel = &mut self.channels[2];
                channel.mode = mode;
                channel.update_phase_generators();

                self.timer_a.write_control(TimerControl {
                    enabled: value.bit(0),
                    overflow_flag_enabled: value.bit(2),
                    clear_overflow_flag: value.bit(4),
                });

                self.timer_b.write_control(TimerControl {
                    enabled: value.bit(1),
                    overflow_flag_enabled: value.bit(3),
                    clear_overflow_flag: value.bit(5),
                });

                log::trace!("Channel 3 frequency mode: {mode:?}");
                log::trace!("CSM enabled: {}", self.csm_enabled);
                log::trace!("Timer A state: {:?}", self.timer_a);
                log::trace!("Timer B state: {:?}", self.timer_b);
            }
            0x28 => {
                let base_channel =
                    if value.bit(2) { GROUP_2_BASE_CHANNEL } else { GROUP_1_BASE_CHANNEL };
                let offset = value & 0x03;
                if offset < 3 {
                    let channel_idx = base_channel + (value & 0x03) as usize;
                    let channel = &mut self.channels[channel_idx];
                    channel.operators[0].key_on_or_off(value.bit(4));
                    channel.operators[1].key_on_or_off(value.bit(5));
                    channel.operators[2].key_on_or_off(value.bit(6));
                    channel.operators[3].key_on_or_off(value.bit(7));

                    log::trace!("Key on/off for channel {}: {:02X}", channel_idx + 1, value >> 4);
                }
            }
            0x2A => {
                self.dac_channel_sample = value;
            }
            0x2B => {
                self.dac_channel_enabled = value.bit(7);
                log::trace!("PCM enabled: {}", self.dac_channel_enabled);
            }
            0x30..=0x9F => {
                self.write_operator_level_register(register, value, GROUP_1_BASE_CHANNEL);
            }
            0xA0..=0xBF => {
                self.write_channel_level_register(register, value, GROUP_1_BASE_CHANNEL);
            }
            _ => {}
        }
    }

    // Write to the data port for group 2 (channels 4-6)
    fn write_group_2_register(&mut self, value: u8) {
        log::trace!("G2: Wrote {value:02X} to {:02X}", self.selected_register);

        self.busy_cycles_remaining = WRITE_BUSY_CYCLES;

        let register = self.selected_register;
        match register {
            0x30..=0x9F => {
                self.write_operator_level_register(register, value, GROUP_2_BASE_CHANNEL);
            }
            0xA0..=0xBF => {
                self.write_channel_level_register(register, value, GROUP_2_BASE_CHANNEL);
            }
            _ => {}
        }
    }

    #[allow(clippy::unused_self)]
    #[must_use]
    pub fn read_register(&mut self, address: u16) -> u8 {
        if self.busy_behavior == Opn2BusyBehavior::Ym2612 && address & 3 != 0 {
            // On YM2612, reads from $4001-$4003 return the last value read from $4000
            // Status value decays to 0 after a certain amount of time has passed
            return if self.status_decay_samples_remaining != 0 {
                self.last_status_read
            } else {
                0
            };
        }

        let busy_flag = match self.busy_behavior {
            Opn2BusyBehavior::AlwaysZero => false,
            Opn2BusyBehavior::Ym2612 | Opn2BusyBehavior::Ym3438 => self.busy_cycles_remaining != 0,
        };

        let status = (u8::from(busy_flag) << 7)
            | (u8::from(self.timer_b.overflow_flag()) << 1)
            | u8::from(self.timer_a.overflow_flag());

        // 12000 sample decay period produces a result similar to actual YM2612 hardware, though from
        // limited testing the decay period can vary even on a single console
        self.status_decay_samples_remaining = 12000;
        self.last_status_read = status;

        status
    }

    #[inline]
    pub fn tick(&mut self, ticks: u32) {
        // Ticks between output samples only count down the busy flag and the sample divider;
        // advance straight to the next sample boundary instead of looping per tick.
        let mut remaining = ticks;
        while remaining != 0 {
            // A divider of 0 (only reachable from a corrupt state) wraps like the per-tick loop did
            let ticks_until_sample = u32::from(self.sample_divider.wrapping_sub(1)) + 1;
            let step = remaining.min(ticks_until_sample);
            remaining -= step;
            self.busy_cycles_remaining =
                self.busy_cycles_remaining.saturating_sub(step.min(255) as u8);

            self.sample_divider = self.sample_divider.wrapping_sub(step as u8);
            if self.sample_divider == 0 {
                self.sample_divider = FM_SAMPLE_DIVIDER;

                self.status_decay_samples_remaining =
                    self.status_decay_samples_remaining.saturating_sub(1);

                self.lfo.tick();

                self.timer_b.tick();
                let timer_a_effect = self.timer_a.tick();

                if self.csm_enabled && timer_a_effect == TimerTickEffect::Overflowed {
                    // CSM: Whenever Timer A overflows, instantaneously key on & off all operators in
                    // channel 3 that are not already keyed on
                    for operator in &mut self.channels[2].operators {
                        if !operator.envelope.is_key_on() {
                            operator.key_on_or_off(true);
                            operator.key_on_or_off(false);
                        }
                    }
                }

                self.clock();
                self.output_samples.push(self.sample());
            }
        }
    }

    #[must_use]
    pub fn sample(&self) -> (f64, f64) {
        let mut sum_l = 0;
        let mut sum_r = 0;
        for (i, channel) in self.channels.iter().enumerate() {
            if self.channels_muted[i] {
                continue;
            }

            let sample = if i == 5 && self.dac_channel_enabled {
                // Channel 6 is in DAC mode; play PCM sample instead of FM output
                // Convert unsigned 8-bit sample to a signed 14-bit sample
                (i16::from(self.dac_channel_sample) - 128) << 6
            } else {
                channel.current_output
            };

            let sample_l = self.apply_panning(sample, channel.l_output);
            let sample_r = self.apply_panning(sample, channel.r_output);

            sum_l += i32::from(sample_l);
            sum_r += i32::from(sample_r);
        }

        // Each channel has a range of [-8192, 8191], so divide the sums by 6*8192 to convert to [-1.0, 1.0]
        (f64::from(sum_l) / 49152.0, f64::from(sum_r) / 49152.0)
    }

    pub fn drain_output_samples(&mut self) -> impl Iterator<Item = (f64, f64)> {
        self.output_samples.drain(..)
    }

    fn apply_panning(&self, sample: i16, pan_enabled: bool) -> i16 {
        let pan_enabled: i16 = pan_enabled.into();

        if !self.emulate_ladder_effect {
            return sample * pan_enabled;
        }

        // Ladder effect emulation
        // If channel is not muted through panning, add +4 to non-negative samples and -3 to negative
        // If muted, output a constant +4 for non-negative samples and -4 for negative
        // See https://gendev.spritesmind.net/forum/viewtopic.php?p=32605#p32605
        let adjustment = if sample >= 0 { 4 } else { -(4 - pan_enabled) };

        sample * pan_enabled + (adjustment << 5)
    }

    fn write_operator_level_register(&mut self, register: u8, value: u8, base_channel_idx: usize) {
        assert!((0x30..=0x9F).contains(&register));

        let channel_offset = register & 0x03;
        if channel_offset == 3 {
            // Invalid; only 3 channels per group
            return;
        }

        let channel_idx = base_channel_idx + channel_offset as usize;
        // Operator comes from bits 2 and 3 of register, except swapped (01=Operator 3, 10=Operator 2)
        let operator_idx = (((register & 0x08) >> 3) | ((register & 0x04) >> 1)) as usize;

        log::trace!(
            "Writing to operator-level register for channel {} / operator {}",
            channel_idx + 1,
            operator_idx + 1
        );

        let operator = &mut self.channels[channel_idx].operators[operator_idx];
        match register >> 4 {
            0x03 => {
                operator.phase.multiple = value & 0x0F;
                operator.phase.detune = (value >> 4) & 0x07;

                log::trace!(
                    "Multiple={}, detune={}",
                    operator.phase.multiple,
                    operator.phase.detune
                );
            }
            0x04 => {
                operator.envelope.total_level = value & 0x7F;

                log::trace!("Total level={:02X}", operator.envelope.total_level);
            }
            0x05 => {
                operator.envelope.attack_rate = value & 0x1F;
                operator.update_key_scale(value >> 6);

                log::trace!(
                    "Attack rate={}, key scale={}, Rks={}",
                    operator.envelope.attack_rate,
                    operator.envelope.key_scale,
                    operator.envelope.key_scale_rate
                );
            }
            0x06 => {
                operator.envelope.decay_rate = value & 0x1F;
                operator.am_enabled = value.bit(7);

                log::trace!(
                    "Decay rate={}, AM enabled={}",
                    operator.envelope.decay_rate,
                    operator.am_enabled
                );
            }
            0x07 => {
                operator.envelope.sustain_rate = value & 0x1F;

                log::trace!("Sustain rate={}", operator.envelope.sustain_rate);
            }
            0x08 => {
                operator.envelope.release_rate = value & 0x0F;
                operator.envelope.sustain_level = value >> 4;

                log::trace!(
                    "Release rate={}, sustain level={}",
                    operator.envelope.release_rate,
                    operator.envelope.sustain_level
                );
            }
            0x09 => {
                operator.envelope.write_ssg_register(value);
            }
            _ => unreachable!("register is in 0x30..=0x9F"),
        }
    }

    fn write_channel_level_register(&mut self, register: u8, value: u8, base_channel_idx: usize) {
        assert!((0xA0..=0xBF).contains(&register));

        match register {
            0xA0..=0xA2 => {
                // F-number low bits
                let channel_idx = base_channel_idx + (register & 0x03) as usize;
                let channel = &mut self.channels[channel_idx];

                channel.channel_f_number =
                    u16::from_le_bytes([value, channel.pending_ch_f_number_high]);
                channel.channel_block = channel.pending_ch_block;

                channel.update_phase_generators();

                log::trace!("Channel {}: F-num={:04X}", channel_idx + 1, channel.channel_f_number);
            }
            0xA4..=0xA6 => {
                // F-number high bits and block
                // Writes to this register do not take effect until low bits are written
                let channel_idx = base_channel_idx + (register & 0x03) as usize;
                let channel = &mut self.channels[channel_idx];
                channel.pending_ch_f_number_high = value & 7;
                channel.pending_ch_block = (value >> 3) & 7;

                log::trace!(
                    "Channel {}: F-num high bits {}, block {}",
                    channel_idx + 1,
                    channel.pending_ch_f_number_high,
                    channel.pending_ch_block,
                );
            }
            0xA8..=0xAA => {
                // Operator-level F-number low bits for channel 3
                let channel_idx = base_channel_idx + 2;
                let operator_idx = match register {
                    0xA8 => 2,
                    0xA9 => 0,
                    0xAA => 1,
                    _ => unreachable!("nested match expressions"),
                };
                let channel = &mut self.channels[channel_idx];

                let f_num_high = channel.pending_op_f_numbers_high[operator_idx];
                channel.operator_f_numbers[operator_idx] = u16::from_le_bytes([value, f_num_high]);
                channel.operator_blocks[operator_idx] = channel.pending_op_blocks[operator_idx];
                if channel.mode == FrequencyMode::Multiple {
                    channel.update_phase_generators();
                }

                log::trace!(
                    "Set operator-level frequency for channel {} / operator {}: F-num={:04X}",
                    channel_idx + 1,
                    operator_idx + 1,
                    channel.operator_f_numbers[operator_idx]
                );
            }
            0xAC..=0xAE => {
                // Operator-level F-number high bits and block for channel 3
                // Writes to this register do not take effect until low bits are written
                let channel_idx = base_channel_idx + 2;
                let operator_idx = match register {
                    0xAC => 2,
                    0xAD => 0,
                    0xAE => 1,
                    _ => unreachable!("nested match expressions"),
                };
                let channel = &mut self.channels[channel_idx];
                channel.pending_op_f_numbers_high[operator_idx] = value & 7;
                channel.pending_op_blocks[operator_idx] = (value >> 3) & 7;

                log::trace!(
                    "Set operator-level frequency / block for channel {} / operator {}: F-num high bits {}, block {}",
                    channel_idx + 1,
                    operator_idx + 1,
                    channel.pending_op_f_numbers_high[operator_idx],
                    channel.pending_op_blocks[operator_idx],
                );
            }
            0xB0..=0xB2 => {
                // Algorithm and operator 1 feedback level
                let channel_idx = base_channel_idx + (register & 0x03) as usize;
                let channel = &mut self.channels[channel_idx];
                channel.algorithm = value & 0x07;
                channel.feedback_level = (value >> 3) & 0x07;

                log::trace!(
                    "Channel {}: Algorithm={}, feedback level={}",
                    channel_idx + 1,
                    channel.algorithm,
                    channel.feedback_level
                );
            }
            0xB4..=0xB6 => {
                // Stereo control and LFO sensitivity
                let channel_idx = base_channel_idx + (register & 0x03) as usize;
                let channel = &mut self.channels[channel_idx];
                channel.l_output = value.bit(7);
                channel.r_output = value.bit(6);
                channel.am_sensitivity = (value >> 4) & 0x03;
                channel.fm_sensitivity = value & 0x07;

                log::trace!(
                    "Channel {}: L={}, R={}, AM sensitivity={}, FM sensitivity={}",
                    channel_idx + 1,
                    channel.l_output,
                    channel.r_output,
                    channel.am_sensitivity,
                    channel.fm_sensitivity
                );
            }
            _ => {}
        }
    }

    #[inline]
    fn clock(&mut self) {
        let lfo_counter = self.lfo.counter();
        let quantization_mask = if self.quantize_output {
            // Simulate a 9-bit DAC by masking out the lowest 5 bits of the 14-bit channel outputs
            !((1 << 5) - 1)
        } else {
            !0
        };

        for channel in &mut self.channels {
            channel.clock(lfo_counter, quantization_mask);
        }
    }

    pub fn reload_config(&mut self, config: &GenesisEmulatorConfig) {
        self.channels_muted = config.channels_muted();
        self.quantize_output = config.quantize_ym2612_output;
        self.emulate_ladder_effect = config.emulate_ym2612_ladder_effect;
        self.busy_behavior = config.opn2_busy_behavior;
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ladder_effect() {
        let ym2612 = Ym2612::new(&GenesisEmulatorConfig {
            emulate_ym2612_ladder_effect: true,
            ..GenesisEmulatorConfig::default()
        });

        // Zero; output +4
        assert_eq!(4 << 5, ym2612.apply_panning(0, false));
        assert_eq!(4 << 5, ym2612.apply_panning(0, true));

        // Positive; output +4 when muted, add +4 when enabled
        assert_eq!(4 << 5, ym2612.apply_panning(6 << 5, false));
        assert_eq!(10 << 5, ym2612.apply_panning(6 << 5, true));

        // Negative; output -4 when muted, add -3 when enabled
        assert_eq!(-(4 << 5), ym2612.apply_panning(-(6 << 5), false));
        assert_eq!(-(9 << 5), ym2612.apply_panning(-(6 << 5), true));
    }

    #[test]
    fn busy_flag_ym2612() {
        let mut ym2612 = Ym2612::new(&GenesisEmulatorConfig {
            opn2_busy_behavior: Opn2BusyBehavior::Ym2612,
            ..GenesisEmulatorConfig::default()
        });

        let check_4001_4003 = |ym2612: &mut Ym2612, value: u8| {
            for address in 0x4001..=0x4003 {
                assert_eq!(ym2612.read_register(address) & 0x80, value);
            }
        };

        // Write to a register
        ym2612.write_address_1(0x30);
        ym2612.write_data(0xFF);

        // $4001-$4003 should read 0
        check_4001_4003(&mut ym2612, 0);

        // Read from $4000 should have busy flag set
        assert_eq!(ym2612.read_register(0x4000) & 0x80, 0x80);

        // $4001-$4003 should now read with the busy flag set
        check_4001_4003(&mut ym2612, 0x80);

        // Tick for 40 internal cycles
        ym2612.tick(40);

        // Busy flag should be clear by now, but $4001-$4003 should still read the old value
        check_4001_4003(&mut ym2612, 0x80);

        // Read from $4000 should have busy flag clear
        assert_eq!(ym2612.read_register(0x4000) & 0x80, 0);

        // $4001-$4003 should now have busy flag clear
        check_4001_4003(&mut ym2612, 0);

        // Write to a register again
        ym2612.write_address_1(0x30);
        ym2612.write_data(0xFF);

        // $4000 should now have busy flag set again
        assert_eq!(ym2612.read_register(0x4000) & 0x80, 0x80);
        check_4001_4003(&mut ym2612, 0x80);

        // Tick for almost half a second's worth of cycles
        ym2612.tick(500000);

        // Status value should have decayed to 0 by now
        check_4001_4003(&mut ym2612, 0);
        assert_eq!(ym2612.read_register(0x4000) & 0x80, 0);
    }

    #[test]
    fn silent_attenuation_is_the_first_that_is_always_silent() {
        let amplitude =
            |envelope: u16, phase| attenuation_to_amplitude(phase_to_attenuation(phase) + (envelope << 2));
        for envelope in SILENT_ATTENUATION..=envelope::MAX_ATTENUATION {
            for phase in 0..1024 {
                assert_eq!(amplitude(envelope, phase), 0);
            }
        }
        assert!((0..1024).any(|phase| amplitude(SILENT_ATTENUATION - 1, phase) != 0));
    }

    #[test]
    fn log_sine_and_pow2_tables_match_reference() {
        use std::f64::consts::PI;

        for phase in 0..512u16 {
            let i = if phase.bit(8) { (!phase) & 0xFF } else { phase };
            let n = ((i << 1) | 1) as f64;
            let sine = (n / 512.0 * PI / 2.0).sin();
            let attenuation = -sine.log2();
            let expected = (attenuation * f64::from(1 << 8)).round() as u16;
            assert_eq!(phase_to_attenuation(phase), expected, "phase={phase}");
        }

        for i in 0..256u16 {
            let n = f64::from(i + 1) / 256.0;
            let expected = (2.0_f64.powf(-n) * f64::from(1 << 11)).round() as u16;
            assert_eq!(POW2_TABLE[i as usize], expected, "pow2 index={i}");
        }
    }
}
