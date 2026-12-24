//! 32X memory mapping for the 68000 and SH-2s

pub mod debug;
#[cfg(test)]
mod comm_tests;

use crate::pwm::PwmChip;
use crate::registers::{Access, SystemRegisters};
use crate::vdp::Vdp;
use crate::{BootRoms, WhichCpu};
use bincode::{Decode, Encode};
use genesis_components::cartridge::Cartridge;
use genesis_config::Sega32XEmulatorConfig;
use jgenesis_common::boxedarray::BoxedWordArray;
use jgenesis_common::frontend::TimingMode;
use jgenesis_common::num::{GetBit, U16Ext};
use jgenesis_proc_macros::PartialClone;
use sh2_emu::Sh2;
use sh2_emu::bus::{AccessContext, BusInterface, OpSize};
use sh2_emu::debug::DummySh2Debugger;
use std::marker::PhantomData;
use std::ops::{Deref, DerefMut};
use std::ptr::NonNull;
use std::{array, cmp};

const SDRAM_LEN_WORDS: usize = 256 * 1024 / 2;
const SDRAM_MASK: u32 = 0x3FFFF;

#[derive(Debug, Clone, Default, Encode, Decode)]
pub struct SerialInterface {
    pub master_to_slave: Option<u8>,
    pub slave_to_master: Option<u8>,
}

#[derive(Debug, Clone, Encode, Decode, PartialClone)]
pub struct Sega32XBus {
    #[partial_clone(partial)]
    pub cartridge: Option<Cartridge>,
    #[partial_clone(default)]
    pub boot_roms: BootRoms,
    pub vdp: Vdp,
    pub pwm: PwmChip,
    pub registers: SystemRegisters,
    pub sdram: BoxedWordArray<SDRAM_LEN_WORDS>,
    pub serial: SerialInterface,
    pub stalled_on_cartridge_access: bool,
}

impl Sega32XBus {
    pub fn new(
        timing_mode: TimingMode,
        cartridge: Option<Cartridge>,
        config: &Sega32XEmulatorConfig,
        boot_roms: BootRoms,
    ) -> Self {
        let cartridge_present = cartridge.is_some();

        Self {
            cartridge,
            boot_roms,
            vdp: Vdp::new(timing_mode, config),
            pwm: PwmChip::new(timing_mode),
            registers: SystemRegisters::new(cartridge_present),
            sdram: BoxedWordArray::new(),
            serial: SerialInterface::default(),
            stalled_on_cartridge_access: false,
        }
    }
}

pub struct OtherCpu {
    cpu: NonNull<Sh2>,
    cycle_counter: NonNull<u64>,
}

// SH-2 memory map
pub struct Sh2Bus {
    s32x_bus: NonNull<Sega32XBus>,
    other_sh2: Option<OtherCpu>,
    sdram_ptr: *mut u16,
    rom_ptr: *const u16,
    rom_len: u32,
    pub which: WhichCpu,
    pub cycle_counter: u64,
    pub cycle_limit: u64,
    // Cycle count at the start of the current instruction, kept for instructions that access the bus
    instruction_start: u64,
    port_watch: Option<PortWatch>,
    // Set when the other processor ran past a port change that this one has not reached yet: reads
    // up to this cycle count still see the ports as they were
    old_ports_until: u64,
    old_ports: [u16; 8],
}

/// Ends the run of a processor when it changes a communication port that the other one polls
#[derive(Clone, Copy)]
struct PortWatch {
    first: u32,
    last: u32,
    changed_at: u64,
    ports_before: [u16; 8],
}

pub struct Sh2BusGuard<'bus, 'cartridge, 'other> {
    bus: Sh2Bus,
    _bus_marker: PhantomData<&'bus ()>,
    _cartridge_marker: PhantomData<&'cartridge ()>,
    _other_marker: PhantomData<&'other ()>,
}

impl Deref for Sh2BusGuard<'_, '_, '_> {
    type Target = Sh2Bus;

    fn deref(&self) -> &Self::Target {
        &self.bus
    }
}

impl DerefMut for Sh2BusGuard<'_, '_, '_> {
    fn deref_mut(&mut self) -> &mut Self::Target {
        &mut self.bus
    }
}

// All values are minus one because every access takes at least 1 cycle
const SH2_CARTRIDGE_CYCLES: u64 = 7;
const SH2_FRAME_BUFFER_READ_CYCLES: u64 = 4;
const SH2_VDP_CYCLES: u64 = 4;
// SDRAM burst reads take between 10 and 12 cycles; assume always 10 for simplicity
const SH2_SDRAM_READ_CYCLES: u64 = 9;
// SDRAM writes take between 1 and 3 cycles; assume always 1 for simplicity
const SH2_SDRAM_WRITE_CYCLES: u64 = 0;

macro_rules! invalid_size {
    ($size:expr) => {
        panic!("invalid size {}", $size)
    };
}

fn sh2_read_register<const SIZE: u8>(address: u32, mut read_word: impl FnMut(u32) -> u16) -> u32 {
    match SIZE {
        OpSize::BYTE => {
            let word = read_word(address & !1);
            if !address.bit(0) { word.msb().into() } else { word.lsb().into() }
        }
        OpSize::WORD => read_word(address).into(),
        OpSize::LONGWORD => {
            let high: u32 = read_word(address).into();
            let low: u32 = read_word(address | 2).into();
            low | (high << 16)
        }
        _ => invalid_size!(SIZE),
    }
}

fn sh2_write_register<const SIZE: u8>(
    bus: &mut Sega32XBus,
    address: u32,
    value: u32,
    read_word: impl Fn(&mut Sega32XBus, u32) -> u16,
    write_word: impl Fn(&mut Sega32XBus, u32, u16),
) {
    match SIZE {
        OpSize::BYTE => {
            let mut word = read_word(bus, address & !1);
            if !address.bit(0) {
                word.set_msb(value as u8);
            } else {
                word.set_lsb(value as u8);
            }
            write_word(bus, address & !1, word);
        }
        OpSize::WORD => {
            write_word(bus, address, value as u16);
        }
        OpSize::LONGWORD => {
            write_word(bus, address, (value >> 16) as u16);
            write_word(bus, address | 2, value as u16);
        }
        _ => invalid_size!(SIZE),
    }
}

fn sh2_read_memory<const SIZE: u8, const N: usize>(memory: &[u8; N], address: u32) -> u32 {
    match SIZE {
        OpSize::BYTE => read_u8(memory, address).into(),
        OpSize::WORD => read_u16(memory, address).into(),
        OpSize::LONGWORD => read_u32(memory, address),
        _ => invalid_size!(SIZE),
    }
}

fn sh2_read_memory_u16<const SIZE: u8, const N: usize>(memory: &[u16; N], address: u32) -> u32 {
    match SIZE {
        OpSize::BYTE => {
            let memory_addr = ((address >> 1) as usize) & (N - 1);
            let word = memory[memory_addr];
            if !address.bit(0) { word.msb().into() } else { word.lsb().into() }
        }
        OpSize::WORD => {
            let memory_addr = ((address >> 1) as usize) & (N - 1);
            memory[memory_addr].into()
        }
        OpSize::LONGWORD => {
            let memory_addr = ((address >> 1) as usize) & (N - 1) & !1;
            let high: u32 = memory[memory_addr].into();
            let low: u32 = memory[memory_addr + 1].into();
            low | (high << 16)
        }
        _ => invalid_size!(SIZE),
    }
}

fn sh2_write_memory_u16<const SIZE: u8, const N: usize>(
    memory: &mut [u16; N],
    address: u32,
    value: u32,
) {
    match SIZE {
        OpSize::BYTE => {
            let memory_addr = ((address >> 1) as usize) & (N - 1);
            if !address.bit(0) {
                memory[memory_addr].set_msb(value as u8);
            } else {
                memory[memory_addr].set_lsb(value as u8);
            }
        }
        OpSize::WORD => {
            let memory_addr = ((address >> 1) as usize) & (N - 1);
            memory[memory_addr] = value as u16;
        }
        OpSize::LONGWORD => {
            let memory_addr = ((address >> 1) as usize) & (N - 1) & !1;
            memory[memory_addr] = (value >> 16) as u16;
            memory[memory_addr + 1] = value as u16;
        }
        _ => invalid_size!(SIZE),
    }
}

fn sh2_vdp_cycles<const SIZE: u8>() -> u64 {
    match SIZE {
        OpSize::BYTE | OpSize::WORD => SH2_VDP_CYCLES,
        OpSize::LONGWORD => 2 * SH2_VDP_CYCLES,
        _ => invalid_size!(SIZE),
    }
}

impl Sh2Bus {
    #[inline]
    pub fn create<'bus, 'cartridge, 'other>(
        s32x_bus: &'bus mut Sega32XBus,
        which: WhichCpu,
        cycle_counter: u64,
        cycle_limit: u64,
        other_sh2: Option<(&'other mut Sh2, &'other mut u64)>,
    ) -> Sh2BusGuard<'bus, 'cartridge, 'other> {
        let (sdram_ptr, rom_ptr, rom_len) = Self::native_ptrs(s32x_bus);
        Self::create_with_ptrs(s32x_bus, which, cycle_counter, cycle_limit, other_sh2, sdram_ptr, rom_ptr, rom_len)
    }

    #[inline]
    pub fn native_ptrs(s32x_bus: &mut Sega32XBus) -> (*mut u16, *const u16, u32) {
        let sdram_ptr = s32x_bus.sdram.as_mut_ptr();
        let (rom_ptr, rom_len) = if s32x_bus.registers.dma.rom_to_vram {
            (std::ptr::null(), 0)
        } else if let Some(words) = s32x_bus.cartridge.as_ref().and_then(|c| c.native_flat_rom()) {
            (words.as_ptr(), (words.len().saturating_mul(2)).min(0x40_0000) as u32)
        } else {
            (std::ptr::null(), 0)
        };
        (sdram_ptr, rom_ptr, rom_len)
    }

    #[inline]
    pub fn create_with_ptrs<'bus, 'cartridge, 'other>(
        s32x_bus: &'bus mut Sega32XBus,
        which: WhichCpu,
        cycle_counter: u64,
        cycle_limit: u64,
        other_sh2: Option<(&'other mut Sh2, &'other mut u64)>,
        sdram_ptr: *mut u16,
        rom_ptr: *const u16,
        rom_len: u32,
    ) -> Sh2BusGuard<'bus, 'cartridge, 'other> {
        // SAFETY: Sh2Bus contains raw pointers that are created from mutable references here. The
        // returned bus is only accessible through a guard so that the caller cannot reborrow or
        // move the underlying values until after dropping the guard.
        let other_sh2 = other_sh2.map(|(other_cpu, other_cycles)| OtherCpu {
            cpu: other_cpu.into(),
            cycle_counter: other_cycles.into(),
        });

        Sh2BusGuard {
            bus: Sh2Bus {
                s32x_bus: s32x_bus.into(),
                other_sh2,
                sdram_ptr,
                rom_ptr,
                rom_len,
                which,
                cycle_counter,
                cycle_limit,
                instruction_start: cycle_counter,
                port_watch: None,
                old_ports_until: 0,
                old_ports: [0; 8],
            },
            _bus_marker: PhantomData,
            _cartridge_marker: PhantomData,
            _other_marker: PhantomData,
        }
    }

    fn s32x_bus(&mut self) -> &mut Sega32XBus {
        // SAFETY: Mutable reference created from a raw pointer that was originally created from a
        // mutable reference.
        // This method mutably borrows the Sh2Bus so only one mutable reference can be created this
        // way at a time. Other code should not create mutable references directly, and must not
        // touch the pointer while a mutable reference is alive.
        unsafe { self.s32x_bus.as_mut() }
    }

    fn s32x_bus_shared(&self) -> &Sega32XBus {
        // SAFETY: Same as above but returns a shared reference from a shared Sh2Bus borrow
        unsafe { self.s32x_bus.as_ref() }
    }

    // Brutal Unleashed: Above the Claw requires fairly close synchronization to prevent
    // the game from freezing due to the master SH-2 missing a communication port write from
    // the slave SH-2. After the slave SH-2 sees a specific value from the master SH-2, it
    // writes to the communication port twice in quick succession, and the master SH-2 must
    // read the first value before it's overwritten
    #[inline(always)]
    fn need_to_sync_other(&self, address: u32) -> bool {
        (0x4020..0x4030).contains(&address) && self.other_sh2.is_some()
    }

    #[inline(always)]
    fn maybe_sync_other_cpu(&mut self, address: u32) {
        if !self.need_to_sync_other(address) {
            return;
        }
        if let Some(other) = &self.other_sh2 {
            let limit = cmp::min(self.cycle_limit, self.cycle_counter);
            // SAFETY: other.cycle_counter points to the peer SH-2's live cycle counter.
            if unsafe { other.cycle_counter.read() } >= limit {
                return;
            }
        }

        self.sync_other_cpu();
    }

    #[inline(always)]
    pub(super) fn fork_other(&self, cycle_counter: u64, cycle_limit: u64) -> Self {
        Self {
            s32x_bus: self.s32x_bus,
            sdram_ptr: self.sdram_ptr,
            rom_ptr: self.rom_ptr,
            rom_len: self.rom_len,
            which: self.which.other(),
            cycle_counter,
            cycle_limit,
            instruction_start: cycle_counter,
            port_watch: None,
            old_ports_until: 0,
            old_ports: [0; 8],
            other_sh2: None,
        }
    }

    #[inline(always)]
    fn sees_old_ports(&self) -> bool {
        self.cycle_counter < self.old_ports_until
    }

    /// After a write to $4000-$402F: ends the run if a watched port changed, or if the write may
    /// have changed the interrupts, which are sampled when the next run starts.
    #[cold]
    fn check_port_watch(&mut self, address: u32, before: &[u16; 8]) {
        let Some(watch) = self.port_watch else { return };
        let after = &self.s32x_bus_shared().registers.communication_ports;
        let watched = (watch.first - 0x4020) as usize / 2..=(watch.last - 0x4020) as usize / 2;
        if address < 0x4020 || before[watched.clone()] != after[watched] {
            if watch.changed_at == u64::MAX {
                self.port_watch = Some(PortWatch {
                    changed_at: self.instruction_start,
                    ports_before: *before,
                    ..watch
                });
            }
            self.cycle_limit = self.cycle_limit.min(self.cycle_counter);
        }
    }

    #[inline(never)]
    fn sync_other_cpu(&mut self) {
        let Some(OtherCpu { cpu: mut other_cpu, cycle_counter: other_cycle_counter }) =
            self.other_sh2
        else {
            return;
        };

        // SAFETY: All raw pointers used here were created from mutable references and are
        // guaranteed non-null.
        // The original Sh2Bus instance is not used while the other CPU is executing against the
        // bus copy.
        unsafe {
            let limit = cmp::min(self.cycle_limit, self.cycle_counter);
            let mut bus = self.fork_other(other_cycle_counter.read(), limit);

            while bus.cycle_counter < bus.cycle_limit {
                other_cpu.as_mut().execute(crate::api::SH2_EXECUTION_SLICE_LEN, &mut bus);
            }
            other_cycle_counter.write(bus.cycle_counter);
        }
    }

    #[inline(always)]
    fn read_system_register<const SIZE: u8>(&mut self, address: u32) -> u32 {
        self.cycle_counter += if SIZE == OpSize::LONGWORD { 2 } else { 1 };
        log::trace!("SH-2 {:?} read {} {address:08X}", self.which, OpSize::display::<SIZE>());
        self.maybe_sync_other_cpu(address);
        if self.cycle_counter <= self.old_ports_until && address >= 0x4020 {
            let ports = &self.old_ports;
            return sh2_read_register::<SIZE>(address, |address| {
                ports[((address - 0x4020) >> 1) as usize]
            });
        }
        let which = self.which;
        sh2_read_register::<SIZE>(address, |address| {
            let bus = self.s32x_bus();
            bus.registers.sh2_read(address, which, &bus.vdp)
        })
    }

    // $00000000-$01FFFFFF: Boot ROM, 32X registers, 32X CRAM
    fn read_00<const SIZE: u8>(&mut self, address: u32, ctx: AccessContext) -> u32 {
        if (0x4000..=0x402F).contains(&address) {
            return self.read_system_register::<SIZE>(address);
        }
        self.cycle_counter += if SIZE == OpSize::LONGWORD { 2 } else { 1 };

        match address {
            0x4030..=0x403F => {
                // 32X PWM registers
                log::trace!(
                    "SH-2 {:?} PWM register {} read {address:08X}",
                    self.which,
                    OpSize::display::<SIZE>()
                );

                sh2_read_register::<SIZE>(address, |address| {
                    self.s32x_bus().pwm.read_register(address)
                })
            }
            0x4100..=0x41FF => {
                // 32X VDP registers
                self.cycle_counter += sh2_vdp_cycles::<SIZE>();

                if self.s32x_bus().registers.vdp_access == Access::Sh2 {
                    sh2_read_register::<SIZE>(address, |address| {
                        self.s32x_bus().vdp.read_register(address)
                    })
                } else {
                    log::warn!(
                        "VDP register {} read with FM=0: {address:08X}",
                        OpSize::display::<SIZE>()
                    );
                    // TODO open bus?
                    OpSize::mask::<SIZE>()
                }
            }
            0x4200..=0x43FF => {
                // 32X CRAM
                self.cycle_counter += sh2_vdp_cycles::<SIZE>();

                if self.s32x_bus().registers.vdp_access == Access::Sh2 {
                    sh2_read_register::<SIZE>(address, |address| {
                        self.s32x_bus().vdp.read_cram(address)
                    })
                } else {
                    log::warn!("CRAM {} read with FM=0: {address:08X}", OpSize::display::<SIZE>());
                    // TODO open bus?
                    OpSize::mask::<SIZE>()
                }
            }
            0x0000..=0x3FFF => {
                // Boot ROM
                match self.which {
                    WhichCpu::Master => sh2_read_memory::<SIZE, _>(
                        self.s32x_bus_shared().boot_roms.master(),
                        address,
                    ),
                    WhichCpu::Slave => sh2_read_memory::<SIZE, _>(
                        self.s32x_bus_shared().boot_roms.slave(),
                        address,
                    ),
                }
            }
            _ => {
                log::debug!(
                    "SH-2 {:?} invalid address {} read {address:08X}, ctx: {ctx}",
                    self.which,
                    OpSize::display::<SIZE>()
                );

                // TODO open bus?
                0
            }
        }
    }

    // $02000000-$03FFFFFF: Cartridge
    fn read_02<const SIZE: u8>(&mut self, address: u32) -> u32 {
        // SH-2s stall if they access the cartridge while RV=1
        self.s32x_bus().stalled_on_cartridge_access |= self.s32x_bus().registers.dma.rom_to_vram;

        if self.s32x_bus().registers.dma.rom_to_vram {
            log::debug!("SH-2 {:?} accessed ROM {address:08X} while RV=1", self.which);
        }

        self.cycle_counter += if SIZE == OpSize::LONGWORD {
            2 * (1 + SH2_CARTRIDGE_CYCLES)
        } else {
            1 + SH2_CARTRIDGE_CYCLES
        };

        let Some(cartridge) = &mut self.s32x_bus().cartridge else {
            // TODO open bus?
            return !0;
        };

        // Only A21-A0 are connected to the cartridge on the SH-2 side
        let cartridge_addr = address & 0x3FFFFF;

        match SIZE {
            OpSize::BYTE => cartridge.read_byte(cartridge_addr, !0).into(),
            OpSize::WORD => cartridge.read_word(cartridge_addr, !0).into(),
            OpSize::LONGWORD => {
                let high: u32 = cartridge.read_word(cartridge_addr, !0).into();
                let low: u32 = cartridge.read_word(cartridge_addr | 2, !0).into();
                low | (high << 16)
            }
            _ => invalid_size!(SIZE),
        }
    }

    // $04000000-$05FFFFFF: Frame buffer
    fn read_04<const SIZE: u8>(&mut self, address: u32, ctx: AccessContext) -> u32 {
        self.cycle_counter += if SIZE == OpSize::LONGWORD {
            2 * (1 + SH2_FRAME_BUFFER_READ_CYCLES)
        } else {
            1 + SH2_FRAME_BUFFER_READ_CYCLES
        };

        if self.s32x_bus().registers.vdp_access == Access::Sh2 {
            sh2_read_register::<SIZE>(address, |address| {
                self.s32x_bus().vdp.read_frame_buffer(address)
            })
        } else {
            log::warn!(
                "SH-2 {:?} frame buffer {} read with FM=0: {address:08X}, ctx: {ctx}",
                self.which,
                OpSize::display::<SIZE>()
            );

            // TODO open bus?
            OpSize::mask::<SIZE>()
        }
    }

    // $06000000-$07FFFFFF: SDRAM
    fn read_06<const SIZE: u8>(&mut self, address: u32, ctx: AccessContext) -> u32 {
        if address >= 0x06040000 {
            log::debug!(
                "SH-2 {:?} invalid {} read {address:08X}, ctx: {ctx}",
                self.which,
                OpSize::display::<SIZE>()
            );
            return 0;
        }

        // SDRAM access times are not doubled for longword reads
        self.cycle_counter += 1 + SH2_SDRAM_READ_CYCLES;

        sh2_read_memory_u16::<SIZE, _>(&self.s32x_bus().sdram, address)
    }

    // $00000000-$01FFFFFF: Boot ROM, 32X registers, 32X CRAM
    fn write_00<const SIZE: u8>(&mut self, address: u32, value: u32, ctx: AccessContext) {
        self.cycle_counter += if SIZE == OpSize::LONGWORD { 2 } else { 1 };

        match address {
            0x4000..=0x402F => {
                // 32X system registers
                log::trace!(
                    "SH-2 {:?} {} write {address:08X} {value:08X}",
                    self.which,
                    OpSize::display::<SIZE>()
                );

                self.maybe_sync_other_cpu(address);

                let ports = self.port_watch.map(|_| self.s32x_bus().registers.communication_ports);
                let which = self.which;
                sh2_write_register::<SIZE>(
                    self.s32x_bus(),
                    address,
                    value,
                    |bus, address| bus.registers.sh2_read(address, which, &bus.vdp),
                    |bus, address, word| {
                        bus.registers.sh2_write(address, word, which, &mut bus.vdp);
                    },
                );
                if let Some(ports) = ports {
                    self.check_port_watch(address, &ports);
                }
            }
            0x4030..=0x403F => {
                // 32X PWM registers
                log::trace!(
                    "SH-2 {:?} PWM register {} write {address:08X} {value:08X}",
                    self.which,
                    OpSize::display::<SIZE>()
                );

                sh2_write_register::<SIZE>(
                    self.s32x_bus(),
                    address,
                    value,
                    |bus, address| bus.pwm.read_register(address),
                    |bus, address, word| bus.pwm.sh2_write_register(address, word),
                );
            }
            0x4100..=0x41FF => {
                // 32X VDP registers
                self.cycle_counter += sh2_vdp_cycles::<SIZE>();

                if self.s32x_bus().registers.vdp_access == Access::Sh2 {
                    sh2_write_register::<SIZE>(
                        self.s32x_bus(),
                        address,
                        value,
                        |bus, address| bus.vdp.read_register(address),
                        |bus, address, word| bus.vdp.write_register(address, word),
                    );
                } else {
                    log::warn!(
                        "VDP register {} write with FM=0: {address:08X} {value:08X}",
                        OpSize::display::<SIZE>()
                    );
                }
            }
            0x4200..=0x43FF => {
                // 32X CRAM
                self.cycle_counter += sh2_vdp_cycles::<SIZE>();

                if self.s32x_bus().registers.vdp_access == Access::Sh2 {
                    sh2_write_register::<SIZE>(
                        self.s32x_bus(),
                        address,
                        value,
                        |bus, address| bus.vdp.read_cram(address),
                        |bus, address, word| bus.vdp.write_cram(address, word),
                    );
                } else {
                    log::warn!(
                        "CRAM {} write with FM=0: {address:08X} {value:08X}",
                        OpSize::display::<SIZE>()
                    );
                }
            }
            _ => {
                log::debug!(
                    "SH-2 {:?} invalid address {} write: {address:08X} {value:08X}, ctx: {ctx}",
                    self.which,
                    OpSize::display::<SIZE>()
                );
            }
        }
    }

    // $04000000-$05FFFFFF: Frame buffer
    #[inline]
    fn write_04<const SIZE: u8>(&mut self, address: u32, value: u32, ctx: AccessContext) {
        if self.s32x_bus().registers.vdp_access != Access::Sh2 {
            self.warn_fb_fm0_write::<SIZE>(address, value, ctx);
            return;
        }

        let mut cycle_counter = self.cycle_counter;
        let s32x_bus = self.s32x_bus();
        let wait1 = s32x_bus.vdp.frame_buffer_write_latency(cycle_counter);
        cycle_counter += wait1;
        if SIZE == OpSize::LONGWORD {
            let wait2 = s32x_bus.vdp.frame_buffer_write_latency(cycle_counter);
            cycle_counter += wait2;
        }

        match SIZE {
            OpSize::BYTE => {
                // Treat normal mapping and overwrite image identically because 0 bytes are never
                // written in either case
                s32x_bus.vdp.write_frame_buffer_byte(address, value as u8);
            }
            OpSize::WORD => {
                if address & 0x20000 == 0 {
                    s32x_bus.vdp.write_frame_buffer_word(address, value as u16);
                } else {
                    s32x_bus.vdp.frame_buffer_overwrite_word(address, value as u16);
                }
            }
            OpSize::LONGWORD => {
                let hi = (value >> 16) as u16;
                let lo = value as u16;
                if address & 0x20000 == 0 {
                    s32x_bus.vdp.write_frame_buffer_word(address, hi);
                    s32x_bus.vdp.write_frame_buffer_word(address | 2, lo);
                } else {
                    s32x_bus.vdp.frame_buffer_overwrite_word(address, hi);
                    s32x_bus.vdp.frame_buffer_overwrite_word(address | 2, lo);
                }
            }
            _ => invalid_size!(SIZE),
        }

        self.cycle_counter = cycle_counter;
    }

    #[cold]
    #[inline(never)]
    fn warn_fb_fm0_write<const SIZE: u8>(&self, address: u32, value: u32, ctx: AccessContext) {
        log::warn!(
            "SH-2 {:?} frame buffer {} write with FM=0: {address:08X} {value:08X}, ctx: {ctx}",
            self.which,
            OpSize::display::<SIZE>()
        );
    }

    // $06000000-$07FFFFFF: SDRAM
    fn write_06<const SIZE: u8>(&mut self, address: u32, value: u32, ctx: AccessContext) {
        if address >= 0x06040000 {
            log::debug!(
                "SH-2 {:?} invalid {} write {address:08X} {value:08X}, ctx: {ctx}",
                self.which,
                OpSize::display::<SIZE>()
            );
            return;
        }

        // No latency difference between 16-bit SDRAM writes and 32-bit SDRAM writes
        self.cycle_counter += 1 + SH2_SDRAM_WRITE_CYCLES;

        sh2_write_memory_u16::<SIZE, _>(&mut self.s32x_bus().sdram, address, value);
    }
}

impl BusInterface for Sh2Bus {
    type DebugView<'a>
        = DummySh2Debugger
    where
        Self: 'a;

    #[inline]
    fn read<const SIZE: u8>(&mut self, address: u32, ctx: AccessContext) -> u32 {
        // Communication polling keeps its normal cycle charge and peer sync;
        // the typed path avoids only the generic region function-pointer call.
        if SIZE <= OpSize::LONGWORD && (0x4020..0x4030).contains(&address) {
            return self.read_system_register::<SIZE>(address);
        }
        #[cfg(test)]
        comm_tests::TABLE_DISPATCHES.set(comm_tests::TABLE_DISPATCHES.get() + 1);
        // Direct calls instead of a function-pointer table: the region functions can inline
        // and the branch predictor sees ordinary conditional branches.
        if SIZE > OpSize::LONGWORD {
            invalid_size!(SIZE);
        }
        match (address >> 25) & 3 {
            0 => self.read_00::<SIZE>(address, ctx),
            1 => self.read_02::<SIZE>(address),
            2 => self.read_04::<SIZE>(address, ctx),
            _ => self.read_06::<SIZE>(address, ctx),
        }
    }

    #[inline]
    fn read_cache_line(&mut self, address: u32, ctx: AccessContext) -> [u16; 8] {
        if (0x06000000..0x06040000).contains(&address) {
            // The SH-2s can read a full 16-byte cache line in 12 cycles
            self.cycle_counter += SH2_SDRAM_READ_CYCLES + 1;

            let base_addr = ((address & SDRAM_MASK & !0xF) >> 1) as usize;
            let sdram = &self.s32x_bus().sdram;
            return array::from_fn(|i| sdram[base_addr + i]);
        }

        array::from_fn(|i| self.read_word(address | ((i as u32) << 1), ctx))
    }

    #[inline]
    fn write<const SIZE: u8>(&mut self, address: u32, value: u32, ctx: AccessContext) {
        if SIZE > OpSize::LONGWORD {
            invalid_size!(SIZE);
        }
        match (address >> 25) & 3 {
            2 => self.write_04::<SIZE>(address, value, ctx),
            0 => self.write_00::<SIZE>(address, value, ctx),
            3 => self.write_06::<SIZE>(address, value, ctx),
            // SH-2s cannot write to the cartridge
            _ => {}
        }
    }

    #[inline]
    fn reset(&self) -> bool {
        self.s32x_bus_shared().registers.reset_sh2
    }

    #[inline]
    fn interrupt_level(&self) -> u8 {
        match self.which {
            WhichCpu::Master => {
                self.s32x_bus_shared().registers.master_interrupts.current_interrupt_level
            }
            WhichCpu::Slave => {
                self.s32x_bus_shared().registers.slave_interrupts.current_interrupt_level
            }
        }
    }

    #[inline]
    fn dma_request_0(&self) -> bool {
        !self.s32x_bus_shared().registers.dma.fifo.sh2_is_empty()
    }

    #[inline]
    fn dma_request_1(&self) -> bool {
        self.s32x_bus_shared().pwm.dma_request_1()
    }

    #[inline]
    fn acknowledge_dreq_1(&mut self) {
        self.s32x_bus().pwm.acknowledge_dreq_1();
    }

    #[inline]
    fn serial_rx(&mut self) -> Option<u8> {
        match self.which {
            WhichCpu::Master => self.s32x_bus().serial.slave_to_master.take(),
            WhichCpu::Slave => self.s32x_bus().serial.master_to_slave.take(),
        }
    }

    #[inline]
    fn serial_tx(&mut self, value: u8) {
        match self.which {
            WhichCpu::Master => self.s32x_bus().serial.master_to_slave = Some(value),
            WhichCpu::Slave => self.s32x_bus().serial.slave_to_master = Some(value),
        }
    }

    #[inline]
    fn increment_cycle_counter(&mut self, cycles: u64) {
        self.cycle_counter += cycles;
    }

    #[inline]
    fn should_stop_execution(&self) -> bool {
        self.cycle_counter >= self.cycle_limit
    }

    #[inline(always)]
    fn prefers_native_single_step(&self) -> bool {
        self.cycle_limit.saturating_sub(self.cycle_counter) <= 1
    }

    unsafe fn native_bus_view(&mut self) -> Option<sh2_emu::bus::NativeBusView> {
        // SDRAM reads only add ten cycles and read this fixed allocation. MMIO,
        // cartridge and framebuffer regions never enter this descriptor. The other
        // SH2 may synchronously modify RAM/counters; native code reloads every value.
        let words = self.s32x_bus().sdram.as_ptr();
        Some(sh2_emu::bus::NativeBusView {
            cycle_counter: &mut self.cycle_counter,
            cycle_limit: &self.cycle_limit,
            fetch_start: 0x26000000,
            fetch_end: 0x26040000,
            fetch_words: words,
            fetch_cycles: 1 + SH2_SDRAM_READ_CYCLES,
        })
    }

    unsafe fn native_sdram_ptr(&mut self) -> *mut u16 {
        self.s32x_bus().sdram.as_mut_ptr()
    }

    unsafe fn native_rom_slice(&mut self) -> (*const u16, u32) {
        let s32x = self.s32x_bus_shared();
        if s32x.registers.dma.rom_to_vram {
            return (std::ptr::null(), 0);
        }
        let Some(cartridge) = s32x.cartridge.as_ref() else {
            return (std::ptr::null(), 0);
        };
        let Some(words) = cartridge.native_flat_rom() else {
            return (std::ptr::null(), 0);
        };
        let bytes = (words.len().saturating_mul(2)).min(0x40_0000) as u32;
        (words.as_ptr(), bytes)
    }

    #[inline(always)]
    unsafe fn native_memory_ptrs(&mut self) -> (*mut u16, *const u16, u32) {
        (self.sdram_ptr, self.rom_ptr, self.rom_len)
    }

    sh2_emu::impl_sh2_opcode_table!(Sh2Bus);

    const IDLE_LOOPS: bool = true;

    #[inline(always)]
    fn idle_cycle_counter(&self) -> u64 {
        self.cycle_counter
    }

    #[inline(always)]
    fn idle_cycle_limit(&self) -> u64 {
        self.cycle_limit
    }

    fn idle_read_deadline(&self, address: u32, size: u8) -> Option<u64> {
        if !self.need_to_sync_other(address) {
            return Some(u64::MAX);
        }

        // Reading a communication port first runs the other SH-2 up to the cycle count after the
        // read's charge; that is a no-op only while the other SH-2 is already at or past it
        let other = self.other_sh2.as_ref()?;
        // SAFETY: Same pointer `sync_other_cpu` reads; valid for the lifetime of the bus
        let other_counter = unsafe { other.cycle_counter.read() };
        let charge = if size == OpSize::LONGWORD { 2 } else { 1 };
        if self.sees_old_ports() {
            // Reads after that see other values
            return cmp::min(other_counter, self.old_ports_until).checked_sub(charge);
        }
        other_counter.checked_sub(charge)
    }

    fn idle_read_supported(&self, address: u32, size: u8) -> bool {
        idle_pure_read(address, size)
    }

    fn idle_write_supported(&self, address: u32, size: u8) -> bool {
        idle_sdram(address, size)
    }

    fn idle_replay_read(&mut self, address: u32, size: u8, counter: u64) -> Option<u32> {
        if !idle_pure_read(address, size) {
            return None;
        }

        // Reads from these regions only charge fixed cycles; `idle_read_deadline` has already
        // made sure communication port reads do not synchronize the other SH-2. Run the real path
        let saved = self.cycle_counter;
        self.cycle_counter = counter;
        let value = match size {
            OpSize::BYTE => self.read::<{ OpSize::BYTE }>(address, AccessContext::Fetch),
            OpSize::WORD => self.read::<{ OpSize::WORD }>(address, AccessContext::Fetch),
            _ => self.read::<{ OpSize::LONGWORD }>(address, AccessContext::Fetch),
        };
        self.cycle_counter = saved;
        Some(value)
    }

    fn idle_other_quiescent(&mut self) -> bool {
        let Some(OtherCpu { cpu: mut other_cpu, cycle_counter: other_cycle_counter }) =
            self.other_sh2
        else {
            return false;
        };
        if self.sees_old_ports() {
            return false;
        }

        // SAFETY: Same pointers and bus copy as `sync_other_cpu`
        unsafe {
            let counter = other_cycle_counter.read();
            let mut bus = self.fork_other(counter, counter);
            other_cpu.as_mut().idle_quiescent(&mut bus, counter)
        }
    }

    fn idle_advance_other(&mut self, address: u32, size: u8, read_counter: u64) {
        let saved = self.cycle_counter;
        self.cycle_counter = read_counter + if size == OpSize::LONGWORD { 2 } else { 1 };
        self.maybe_sync_other_cpu(address);
        self.cycle_counter = saved;
    }

    fn idle_sync_counter(&self, size: u8, read_counter: u64) -> u64 {
        read_counter + if size == OpSize::LONGWORD { 2 } else { 1 }
    }

    fn idle_peek(&mut self, address: u32, size: u8) -> Option<u32> {
        if self.sees_old_ports() || !(0x4020..=0x4030 - idle_len(size)).contains(&address) {
            return None;
        }
        let ports = &self.s32x_bus_shared().registers.communication_ports;
        let word = |address: u32| u32::from(ports[((address - 0x4020) >> 1) as usize]);
        Some(match size {
            OpSize::BYTE => (word(address) >> if address.bit(0) { 0 } else { 8 }) & 0xFF,
            OpSize::WORD => word(address),
            _ => (word(address) << 16) | word(address + 2),
        })
    }

    fn idle_run_other(&mut self, first: u32, last: u32, limit: u64) -> Option<u64> {
        let Some(OtherCpu { cpu: mut other_cpu, cycle_counter: other_cycle_counter }) =
            self.other_sh2
        else {
            return None;
        };

        // SAFETY: Same pointers and bus copy as `sync_other_cpu`
        unsafe {
            let mut bus =
                self.fork_other(other_cycle_counter.read(), cmp::min(self.cycle_limit, limit));
            if !other_cpu.as_ref().idle_can_run_through(&bus) {
                return None;
            }
            bus.port_watch =
                Some(PortWatch { first, last, changed_at: u64::MAX, ports_before: [0; 8] });
            while bus.cycle_counter < bus.cycle_limit {
                other_cpu.as_mut().execute(crate::api::SH2_EXECUTION_SLICE_LEN, &mut bus);
            }
            other_cycle_counter.write(bus.cycle_counter);
            let watch = bus.port_watch?;
            if watch.changed_at != u64::MAX {
                self.old_ports_until = watch.changed_at;
                self.old_ports = watch.ports_before;
            }
            Some(watch.changed_at)
        }
    }

    #[inline(always)]
    fn note_instruction_start(&mut self) {
        self.instruction_start = self.cycle_counter;
    }

    fn idle_write_is_noop(&mut self, address: u32, size: u8, value: u32) -> bool {
        // SDRAM writes charge a fixed cycle and only store the value
        idle_sdram(address, size)
            && match size {
                OpSize::BYTE => {
                    sh2_read_memory_u16::<{ OpSize::BYTE }, _>(&self.s32x_bus().sdram, address)
                        == value
                }
                OpSize::WORD => {
                    sh2_read_memory_u16::<{ OpSize::WORD }, _>(&self.s32x_bus().sdram, address)
                        == value
                }
                _ => {
                    sh2_read_memory_u16::<{ OpSize::LONGWORD }, _>(
                        &self.s32x_bus().sdram,
                        address,
                    ) == value
                }
            }
    }
}

fn idle_len(size: u8) -> u32 {
    match size {
        OpSize::BYTE => 1,
        OpSize::WORD => 2,
        _ => 4,
    }
}

// SDRAM: fixed-cost reads and writes with no side effects beyond storing a written value
fn idle_sdram(address: u32, size: u8) -> bool {
    let end = address + idle_len(size) - 1;
    (0x06000000..0x06040000).contains(&address) && end < 0x06040000
}

// Regions whose reads have no side effects other than a fixed cycle charge (communication ports
// additionally synchronize the other SH-2, which `idle_replay_read` performs exactly)
fn idle_pure_read(address: u32, size: u8) -> bool {
    let end = address + idle_len(size) - 1;
    let within = |start: u32, last: u32| address >= start && end <= last;
    let overlaps_fifo = address <= 0x4013 && end >= 0x4012;
    idle_sdram(address, size)
        // Boot ROM
        || within(0x0000, 0x3FFF)
        // System registers and communication ports, excluding the DREQ FIFO (reads pop it)
        || (within(0x4000, 0x402F) && !overlaps_fifo)
        // PWM registers
        || within(0x4030, 0x403F)
        // VDP registers and CRAM
        || within(0x4100, 0x43FF)
}

#[inline]
fn read_u8<const LEN: usize>(slice: &[u8; LEN], address: u32) -> u8 {
    slice[(address as usize) & (LEN - 1)]
}

#[inline]
fn read_u16<const LEN: usize>(slice: &[u8; LEN], address: u32) -> u16 {
    let address = (address as usize) & (LEN - 1) & !1;
    u16::from_be_bytes([slice[address], slice[address + 1]])
}

#[inline]
fn read_u32<const LEN: usize>(slice: &[u8; LEN], address: u32) -> u32 {
    let address = (address as usize) & (LEN - 1) & !3;
    u32::from_be_bytes(slice[address..address + 4].try_into().unwrap())
}
