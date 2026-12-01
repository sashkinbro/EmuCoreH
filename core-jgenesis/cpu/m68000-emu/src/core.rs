pub(crate) mod instructions;
#[cfg(feature = "native-arm64")]
mod native_bridge;

use crate::core::instructions::Instruction;
use crate::traits::BusInterface;
use jgenesis_common::num::GetBit;
use jgenesis_proc_macros::EnumAll;
use std::fmt::{Display, Formatter};

use crate::debug::{BusDebugExt, M68000Debugger};
pub use instructions::cycles_if_move_btst_cmp;

#[derive(Debug, Clone, Copy)]
#[cfg_attr(test, derive(PartialEq, Eq))]
#[cfg_attr(feature = "bincode", derive(bincode::Encode, bincode::Decode))]
struct ConditionCodes {
    carry: bool,
    overflow: bool,
    zero: bool,
    negative: bool,
    extend: bool,
}

impl From<u8> for ConditionCodes {
    fn from(value: u8) -> Self {
        Self {
            carry: value.bit(0),
            overflow: value.bit(1),
            zero: value.bit(2),
            negative: value.bit(3),
            extend: value.bit(4),
        }
    }
}

impl From<ConditionCodes> for u8 {
    fn from(value: ConditionCodes) -> Self {
        (u8::from(value.extend) << 4)
            | (u8::from(value.negative) << 3)
            | (u8::from(value.zero) << 2)
            | (u8::from(value.overflow) << 1)
            | u8::from(value.carry)
    }
}

#[derive(Debug, Clone)]
#[cfg_attr(test, derive(PartialEq, Eq))]
#[cfg_attr(feature = "bincode", derive(bincode::Encode, bincode::Decode))]
struct Registers {
    data: [u32; 8],
    address: [u32; 7],
    usp: u32,
    ssp: u32,
    pc: u32,
    prefetch: u16,
    ccr: ConditionCodes,
    interrupt_priority_mask: u8,
    pending_interrupt_level: Option<u8>,
    supervisor_mode: bool,
    trace_enabled: bool,
    address_error: bool,
    last_instruction_was_muldiv: bool,
    stopped: bool,
    frozen: bool,
}

const DEFAULT_INTERRUPT_MASK: u8 = 7;

impl Registers {
    pub fn new() -> Self {
        Self {
            data: [0; 8],
            address: [0; 7],
            usp: 0,
            ssp: 0,
            pc: 0,
            prefetch: 0,
            ccr: 0.into(),
            interrupt_priority_mask: DEFAULT_INTERRUPT_MASK,
            pending_interrupt_level: None,
            supervisor_mode: true,
            trace_enabled: false,
            address_error: false,
            last_instruction_was_muldiv: false,
            stopped: false,
            frozen: false,
        }
    }

    fn status_register(&self) -> u16 {
        let lsb: u8 = self.ccr.into();
        let msb = self.interrupt_priority_mask
            | (u8::from(self.supervisor_mode) << 5)
            | (u8::from(self.trace_enabled) << 7);

        u16::from_be_bytes([msb, lsb])
    }

    fn set_status_register(&mut self, value: u16) {
        let [msb, lsb] = value.to_be_bytes();

        self.interrupt_priority_mask = msb & 0x07;
        self.supervisor_mode = msb.bit(5);
        self.trace_enabled = msb.bit(7);

        self.ccr = lsb.into();
    }

    fn sp(&self) -> u32 {
        if self.supervisor_mode { self.ssp } else { self.usp }
    }

    fn set_sp(&mut self, sp: u32) {
        if self.supervisor_mode {
            self.ssp = sp;
        } else {
            self.usp = sp;
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct DataRegister(pub(crate) u8);

impl DataRegister {
    const ALL: [Self; 8] = [Self(0), Self(1), Self(2), Self(3), Self(4), Self(5), Self(6), Self(7)];

    fn read_from(self, registers: &Registers) -> u32 {
        registers.data[self.0 as usize]
    }

    fn write_byte_to(self, registers: &mut Registers, value: u8) {
        let existing_value = registers.data[self.0 as usize];
        registers.data[self.0 as usize] = (existing_value & 0xFFFF_FF00) | u32::from(value);
    }

    fn write_word_to(self, registers: &mut Registers, value: u16) {
        let existing_value = registers.data[self.0 as usize];
        registers.data[self.0 as usize] = (existing_value & 0xFFFF_0000) | u32::from(value);
    }

    fn write_long_word_to(self, registers: &mut Registers, value: u32) {
        registers.data[self.0 as usize] = value;
    }
}

impl From<u8> for DataRegister {
    fn from(value: u8) -> Self {
        Self(value)
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct AddressRegister(pub(crate) u8);

impl AddressRegister {
    const ALL: [Self; 8] = [Self(0), Self(1), Self(2), Self(3), Self(4), Self(5), Self(6), Self(7)];

    fn is_stack_pointer(self) -> bool {
        self.0 == 7
    }

    fn read_from(self, registers: &Registers) -> u32 {
        match (self.0, registers.supervisor_mode) {
            (7, false) => registers.usp,
            (7, true) => registers.ssp,
            (register, _) => registers.address[register as usize],
        }
    }

    #[allow(clippy::unused_self)]
    fn write_byte_to(self, _registers: &mut Registers, _value: u8) {
        panic!("Writing a byte to an address register is not supported");
    }

    fn write_word_to(self, registers: &mut Registers, value: u16) {
        // Address register writes are always sign extended to 32 bits
        self.write_long_word_to(registers, value as i16 as u32);
    }

    fn write_long_word_to(self, registers: &mut Registers, value: u32) {
        match (self.0, registers.supervisor_mode) {
            (7, false) => {
                registers.usp = value;
            }
            (7, true) => {
                registers.ssp = value;
            }
            (register, _) => {
                registers.address[register as usize] = value;
            }
        }
    }
}

impl From<u8> for AddressRegister {
    fn from(value: u8) -> Self {
        Self(value)
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, EnumAll)]
pub enum OpSize {
    Byte,
    Word,
    LongWord,
}

impl OpSize {
    fn increment_step_for(self, register: AddressRegister) -> u32 {
        match self {
            Self::Byte => {
                if register.is_stack_pointer() {
                    2
                } else {
                    1
                }
            }
            Self::Word => 2,
            Self::LongWord => 4,
        }
    }
}

impl Display for OpSize {
    fn fmt(&self, f: &mut Formatter<'_>) -> std::fmt::Result {
        match self {
            Self::Byte => write!(f, "b"),
            Self::Word => write!(f, "w"),
            Self::LongWord => write!(f, "l"),
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum IndexRegister {
    Data(DataRegister),
    Address(AddressRegister),
}

impl IndexRegister {
    fn read_from(self, registers: &Registers, size: IndexSize) -> u32 {
        let raw_value = match self {
            Self::Data(register) => register.read_from(registers),
            Self::Address(register) => register.read_from(registers),
        };

        match size {
            IndexSize::SignExtendedWord => raw_value as i16 as u32,
            IndexSize::LongWord => raw_value,
        }
    }
}

pub(crate) fn parse_index(extension: u16) -> (IndexRegister, IndexSize) {
    let register_number = ((extension >> 12) & 0x07) as u8;
    let register = if extension.bit(15) {
        IndexRegister::Address(register_number.into())
    } else {
        IndexRegister::Data(register_number.into())
    };

    let size = if extension.bit(11) { IndexSize::LongWord } else { IndexSize::SignExtendedWord };

    (register, size)
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum IndexSize {
    SignExtendedWord,
    LongWord,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum BusOpType {
    Read,
    Write,
    Jump,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Exception {
    AddressError(u32, BusOpType),
    PrivilegeViolation,
    IllegalInstruction(u16),
    DivisionByZero { cycles: u32 },
    Trap(u32),
    CheckRegister { cycles: u32 },
}

type ExecuteResult<T> = Result<T, Exception>;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum AddressingMode {
    DataDirect(DataRegister),
    AddressDirect(AddressRegister),
    AddressIndirect(AddressRegister),
    AddressIndirectPostincrement(AddressRegister),
    AddressIndirectPredecrement(AddressRegister),
    AddressIndirectDisplacement(AddressRegister),
    AddressIndirectIndexed(AddressRegister),
    PcRelativeDisplacement,
    PcRelativeIndexed,
    AbsoluteShort,
    AbsoluteLong,
    Immediate,
    Quick(u8),
}

impl AddressingMode {
    fn is_data_direct(self) -> bool {
        matches!(self, Self::DataDirect(..))
    }

    fn is_address_direct(self) -> bool {
        matches!(self, Self::AddressDirect(..))
    }

    fn is_memory(self) -> bool {
        matches!(
            self,
            Self::AddressIndirect(..)
                | Self::AddressIndirectPostincrement(..)
                | Self::AddressIndirectPredecrement(..)
                | Self::AddressIndirectDisplacement(..)
                | Self::AddressIndirectIndexed(..)
                | Self::PcRelativeDisplacement
                | Self::PcRelativeIndexed
                | Self::AbsoluteShort
                | Self::AbsoluteLong
        )
    }

    pub(crate) fn address_calculation_cycles(self, size: OpSize) -> u32 {
        use AddressingMode::{
            AbsoluteLong, AbsoluteShort, AddressDirect, AddressIndirect,
            AddressIndirectDisplacement, AddressIndirectIndexed, AddressIndirectPostincrement,
            AddressIndirectPredecrement, DataDirect, Immediate, PcRelativeDisplacement,
            PcRelativeIndexed, Quick,
        };
        use OpSize::{Byte, LongWord, Word};

        match (self, size) {
            (DataDirect(..) | AddressDirect(..) | Quick(..), _) => 0,
            (AddressIndirect(..) | AddressIndirectPostincrement(..) | Immediate, Byte | Word) => 4,
            (AddressIndirectPredecrement(..), Byte | Word) => 6,
            (
                AddressIndirectDisplacement(..) | PcRelativeDisplacement | AbsoluteShort,
                Byte | Word,
            )
            | (AddressIndirect(..) | AddressIndirectPostincrement(..) | Immediate, LongWord) => 8,
            (AddressIndirectIndexed(..) | PcRelativeIndexed, Byte | Word)
            | (AddressIndirectPredecrement(..), LongWord) => 10,
            (AbsoluteLong, Byte | Word)
            | (
                AddressIndirectDisplacement(..) | PcRelativeDisplacement | AbsoluteShort,
                LongWord,
            ) => 12,
            (AddressIndirectIndexed(..) | PcRelativeIndexed, LongWord) => 14,
            (AbsoluteLong, LongWord) => 16,
        }
    }
}

impl Display for AddressingMode {
    fn fmt(&self, f: &mut Formatter<'_>) -> std::fmt::Result {
        match self {
            Self::DataDirect(register) => write!(f, "D{}", register.0),
            Self::AddressDirect(register) => write!(f, "A{}", register.0),
            Self::AddressIndirect(register) => write!(f, "(A{})", register.0),
            Self::AddressIndirectPostincrement(register) => write!(f, "(A{})+", register.0),
            Self::AddressIndirectPredecrement(register) => write!(f, "-(A{})", register.0),
            Self::AddressIndirectDisplacement(register) => write!(f, "(d, A{})", register.0),
            Self::AddressIndirectIndexed(register) => write!(f, "(d, A{}, X)", register.0),
            Self::PcRelativeDisplacement => write!(f, "(d, PC)"),
            Self::PcRelativeIndexed => write!(f, "(d, PC, X)"),
            Self::AbsoluteShort => write!(f, "(xxx).w"),
            Self::AbsoluteLong => write!(f, "(xxx).l"),
            Self::Immediate => write!(f, "#<d>"),
            Self::Quick(n) => write!(f, "#<{n}>"),
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum ResolvedAddress {
    DataRegister(DataRegister),
    AddressRegister(AddressRegister),
    Memory(u32),
    MemoryPostincrement { address: u32, register: AddressRegister, increment: u32 },
    Immediate(u32),
}

impl ResolvedAddress {
    fn apply_post(self, registers: &mut Registers) {
        if let ResolvedAddress::MemoryPostincrement { address, register, increment } = self {
            register.write_long_word_to(registers, address.wrapping_add(increment));
        }
    }
}

impl Display for ResolvedAddress {
    fn fmt(&self, f: &mut Formatter<'_>) -> std::fmt::Result {
        match self {
            Self::DataRegister(register) => write!(f, "D{}", register.0),
            Self::AddressRegister(register) => write!(f, "A{}", register.0),
            Self::Memory(address) | Self::MemoryPostincrement { address, .. } => {
                write!(f, "(${address:06X})")
            }
            Self::Immediate(value) => write!(f, "#<${value:08X}>"),
        }
    }
}

#[derive(Debug)]
struct InstructionExecutor<'cpu, 'bus, B> {
    cpu: &'cpu mut M68000,
    bus: &'bus mut B,
    opcode: u16,
    instruction: Option<Instruction>,
    #[cfg(feature = "native-arm64")]
    native: Option<&'cpu mut crate::native::NativeExecutor>,
}

const ADDRESS_ERROR_VECTOR: u32 = 3;
const ILLEGAL_OPCODE_VECTOR: u32 = 4;
const DIVIDE_BY_ZERO_VECTOR: u32 = 5;
const CHECK_REGISTER_VECTOR: u32 = 6;
const PRIVILEGE_VIOLATION_VECTOR: u32 = 8;
const LINE_1010_VECTOR: u32 = 10;
const LINE_1111_VECTOR: u32 = 11;
const AUTO_VECTORED_INTERRUPT_BASE_ADDRESS: u32 = 0x60;

impl<'cpu, 'bus, B: BusInterface> InstructionExecutor<'cpu, 'bus, B> {
    fn new(cpu: &'cpu mut M68000, bus: &'bus mut B) -> Self {
        Self {
            cpu,
            bus,
            opcode: 0,
            instruction: None,
            #[cfg(feature = "native-arm64")]
            native: None,
        }
    }

    // Read a word from the bus; returns an address error if address is odd
    fn read_bus_word(&mut self, address: u32) -> ExecuteResult<u16> {
        if address & 1 != 0 {
            return Err(Exception::AddressError(address, BusOpType::Read));
        }

        Ok(self.bus.read_word_debug(address, self.cpu))
    }

    // Write a word to the bus; returns an address error if address is odd
    fn write_bus_word(&mut self, address: u32, value: u16) -> ExecuteResult<()> {
        if address & 1 != 0 {
            return Err(Exception::AddressError(address, BusOpType::Write));
        }

        self.bus.write_word_debug(address, value, self.cpu);

        Ok(())
    }

    // Read a long word from the bus; returns an address error if address is odd
    fn read_bus_long_word(&mut self, address: u32) -> ExecuteResult<u32> {
        if address & 1 != 0 {
            return Err(Exception::AddressError(address, BusOpType::Read));
        }

        Ok(self.bus.read_longword_debug(address, self.cpu))
    }

    // Write a long word to the bus; returns an address error if address is odd
    fn write_bus_long_word(&mut self, address: u32, value: u32) -> ExecuteResult<()> {
        if address & 1 != 0 {
            return Err(Exception::AddressError(address, BusOpType::Write));
        }

        self.bus.write_longword_debug(address, value, self.cpu);

        Ok(())
    }

    // Fetch a word from the current PC and increment PC; returns an address error if PC is odd
    fn fetch_operand(&mut self) -> ExecuteResult<u16> {
        let prefetch_addr = self.cpu.registers.pc.wrapping_add(2);
        if self.cpu.registers.pc & 1 != 0 {
            return Err(Exception::AddressError(prefetch_addr, BusOpType::Read));
        }

        let operand = self.cpu.registers.prefetch;
        self.cpu.registers.prefetch = self.bus.fast_fetch_word(prefetch_addr);
        self.cpu.registers.pc = prefetch_addr;

        Ok(operand)
    }

    // Resolve the given addressing mode to a concrete register, memory location, or immediate value,
    // which may require fetching extension words
    fn resolve_address(
        &mut self,
        addressing_mode: AddressingMode,
        size: OpSize,
    ) -> ExecuteResult<ResolvedAddress> {
        let resolved_address = match addressing_mode {
            AddressingMode::DataDirect(register) => ResolvedAddress::DataRegister(register),
            AddressingMode::AddressDirect(register) => ResolvedAddress::AddressRegister(register),
            AddressingMode::AddressIndirect(register) => {
                ResolvedAddress::Memory(register.read_from(&self.cpu.registers))
            }
            AddressingMode::AddressIndirectPredecrement(register) => {
                let increment = size.increment_step_for(register);
                let address = register.read_from(&self.cpu.registers).wrapping_sub(increment);
                register.write_long_word_to(&mut self.cpu.registers, address);
                ResolvedAddress::Memory(address)
            }
            AddressingMode::AddressIndirectPostincrement(register) => {
                let increment = size.increment_step_for(register);
                let address = register.read_from(&self.cpu.registers);
                ResolvedAddress::MemoryPostincrement { address, register, increment }
            }
            AddressingMode::AddressIndirectDisplacement(register) => {
                let extension = self.fetch_operand()?;
                let displacement = extension as i16;
                let address =
                    register.read_from(&self.cpu.registers).wrapping_add(displacement as u32);
                ResolvedAddress::Memory(address)
            }
            AddressingMode::AddressIndirectIndexed(register) => {
                let extension = self.fetch_operand()?;
                let (index_register, index_size) = parse_index(extension);
                let index = index_register.read_from(&self.cpu.registers, index_size);
                let displacement = extension as i8;

                let address = register
                    .read_from(&self.cpu.registers)
                    .wrapping_add(index)
                    .wrapping_add(displacement as u32);
                ResolvedAddress::Memory(address)
            }
            AddressingMode::PcRelativeDisplacement => {
                let pc = self.cpu.registers.pc;
                let extension = self.fetch_operand()?;
                let displacement = extension as i16;
                let address = pc.wrapping_add(displacement as u32);
                ResolvedAddress::Memory(address)
            }
            AddressingMode::PcRelativeIndexed => {
                let pc = self.cpu.registers.pc;
                let extension = self.fetch_operand()?;
                let (index_register, index_size) = parse_index(extension);
                let index = index_register.read_from(&self.cpu.registers, index_size);
                let displacement = extension as i8;

                let address = pc.wrapping_add(index).wrapping_add(displacement as u32);
                ResolvedAddress::Memory(address)
            }
            AddressingMode::AbsoluteShort => {
                let extension = self.fetch_operand()?;
                let address = extension as i16 as u32;
                ResolvedAddress::Memory(address)
            }
            AddressingMode::AbsoluteLong => {
                let extension_0 = self.fetch_operand()?;
                let extension_1 = self.fetch_operand()?;
                let address = (u32::from(extension_0) << 16) | u32::from(extension_1);
                ResolvedAddress::Memory(address)
            }
            AddressingMode::Immediate => {
                let extension_0 = self.fetch_operand()?;
                match size {
                    OpSize::Byte => ResolvedAddress::Immediate((extension_0 as u8).into()),
                    OpSize::Word => ResolvedAddress::Immediate(extension_0.into()),
                    OpSize::LongWord => {
                        let extension_1 = self.fetch_operand()?;
                        let value = (u32::from(extension_0) << 16) | u32::from(extension_1);
                        ResolvedAddress::Immediate(value)
                    }
                }
            }
            AddressingMode::Quick(value) => ResolvedAddress::Immediate(value.into()),
        };

        log::trace!("[{}] {addressing_mode} resolved to {resolved_address}", self.cpu.name);

        Ok(resolved_address)
    }

    // Resolve the given address and, if it is a postincrement address, apply the increment
    fn resolve_address_with_post(
        &mut self,
        addressing_mode: AddressingMode,
        size: OpSize,
    ) -> ExecuteResult<ResolvedAddress> {
        let resolved = self.resolve_address(addressing_mode, size)?;
        resolved.apply_post(&mut self.cpu.registers);
        Ok(resolved)
    }

    fn read_byte_resolved(&mut self, resolved_address: ResolvedAddress) -> u8 {
        match resolved_address {
            ResolvedAddress::DataRegister(register) => {
                register.read_from(&self.cpu.registers) as u8
            }
            ResolvedAddress::AddressRegister(register) => {
                register.read_from(&self.cpu.registers) as u8
            }
            ResolvedAddress::Memory(address)
            | ResolvedAddress::MemoryPostincrement { address, .. } => {
                self.bus.read_byte_debug(address, self.cpu)
            }
            ResolvedAddress::Immediate(value) => value as u8,
        }
    }

    // Exists for ease of use in macros
    #[allow(clippy::unnecessary_wraps)]
    #[inline]
    fn read_byte_resolved_as_result(
        &mut self,
        resolved_address: ResolvedAddress,
    ) -> ExecuteResult<u8> {
        Ok(self.read_byte_resolved(resolved_address))
    }

    // Read a word from the given location; will return an address error if the location is an odd memory address
    fn read_word_resolved(&mut self, resolved_address: ResolvedAddress) -> ExecuteResult<u16> {
        match resolved_address {
            ResolvedAddress::DataRegister(register) => {
                Ok(register.read_from(&self.cpu.registers) as u16)
            }
            ResolvedAddress::AddressRegister(register) => {
                Ok(register.read_from(&self.cpu.registers) as u16)
            }
            ResolvedAddress::Memory(address)
            | ResolvedAddress::MemoryPostincrement { address, .. } => self.read_bus_word(address),
            ResolvedAddress::Immediate(value) => Ok(value as u16),
        }
    }

    // Read a long word from the given location; will return an address error if the location is an odd memory address
    fn read_long_word_resolved(&mut self, resolved_address: ResolvedAddress) -> ExecuteResult<u32> {
        match resolved_address {
            ResolvedAddress::DataRegister(register) => Ok(register.read_from(&self.cpu.registers)),
            ResolvedAddress::AddressRegister(register) => {
                Ok(register.read_from(&self.cpu.registers))
            }
            ResolvedAddress::Memory(address)
            | ResolvedAddress::MemoryPostincrement { address, .. } => {
                self.read_bus_long_word(address)
            }
            ResolvedAddress::Immediate(value) => Ok(value),
        }
    }

    fn read_byte(&mut self, source: AddressingMode) -> ExecuteResult<u8> {
        let resolved_address = self.resolve_address_with_post(source, OpSize::Byte)?;
        let value = self.read_byte_resolved(resolved_address);
        Ok(value)
    }

    fn read_word(&mut self, source: AddressingMode) -> ExecuteResult<u16> {
        let resolved_address = self.resolve_address_with_post(source, OpSize::Word)?;
        let value = self.read_word_resolved(resolved_address)?;
        Ok(value)
    }

    fn read_long_word(&mut self, source: AddressingMode) -> ExecuteResult<u32> {
        let resolved_address = self.resolve_address_with_post(source, OpSize::LongWord)?;
        let value = self.read_long_word_resolved(resolved_address)?;
        Ok(value)
    }

    fn write_byte_resolved(&mut self, resolved_address: ResolvedAddress, value: u8) {
        match resolved_address {
            ResolvedAddress::DataRegister(register) => {
                register.write_byte_to(&mut self.cpu.registers, value);
            }
            ResolvedAddress::AddressRegister(register) => {
                register.write_byte_to(&mut self.cpu.registers, value);
            }
            ResolvedAddress::Memory(address)
            | ResolvedAddress::MemoryPostincrement { address, .. } => {
                self.bus.write_byte_debug(address, value, self.cpu);
            }
            ResolvedAddress::Immediate(..) => panic!("cannot write to immediate addressing mode"),
        }
    }

    // Exists for ease of use in macros
    #[allow(clippy::unnecessary_wraps)]
    #[inline]
    fn write_byte_resolved_as_result(
        &mut self,
        resolved_address: ResolvedAddress,
        value: u8,
    ) -> ExecuteResult<()> {
        self.write_byte_resolved(resolved_address, value);
        Ok(())
    }

    fn write_word_resolved(
        &mut self,
        resolved_address: ResolvedAddress,
        value: u16,
    ) -> ExecuteResult<()> {
        match resolved_address {
            ResolvedAddress::DataRegister(register) => {
                register.write_word_to(&mut self.cpu.registers, value);
            }
            ResolvedAddress::AddressRegister(register) => {
                register.write_word_to(&mut self.cpu.registers, value);
            }
            ResolvedAddress::Memory(address)
            | ResolvedAddress::MemoryPostincrement { address, .. } => {
                self.write_bus_word(address, value)?;
            }
            ResolvedAddress::Immediate(..) => panic!("cannot write to immediate addressing mode"),
        }

        Ok(())
    }

    fn write_long_word_resolved(
        &mut self,
        resolved_address: ResolvedAddress,
        value: u32,
    ) -> ExecuteResult<()> {
        match resolved_address {
            ResolvedAddress::DataRegister(register) => {
                register.write_long_word_to(&mut self.cpu.registers, value);
            }
            ResolvedAddress::AddressRegister(register) => {
                register.write_long_word_to(&mut self.cpu.registers, value);
            }
            ResolvedAddress::Memory(address)
            | ResolvedAddress::MemoryPostincrement { address, .. } => {
                self.write_bus_long_word(address, value)?;
            }
            ResolvedAddress::Immediate(..) => panic!("cannot write to immediate addressing mode"),
        }

        Ok(())
    }

    fn write_byte(&mut self, dest: AddressingMode, value: u8) -> ExecuteResult<()> {
        let resolved_address = self.resolve_address(dest, OpSize::Byte)?;
        self.write_byte_resolved(resolved_address, value);
        resolved_address.apply_post(&mut self.cpu.registers);

        Ok(())
    }

    fn write_word(&mut self, dest: AddressingMode, value: u16) -> ExecuteResult<()> {
        let resolved_address = self.resolve_address(dest, OpSize::Word)?;
        self.write_word_resolved(resolved_address, value)?;
        resolved_address.apply_post(&mut self.cpu.registers);

        Ok(())
    }

    fn write_long_word(&mut self, dest: AddressingMode, value: u32) -> ExecuteResult<()> {
        let resolved_address = self.resolve_address(dest, OpSize::LongWord)?;
        self.write_long_word_resolved(resolved_address, value)?;
        resolved_address.apply_post(&mut self.cpu.registers);

        Ok(())
    }

    fn push_stack_u16(&mut self, value: u16) -> ExecuteResult<()> {
        let sp = self.cpu.registers.sp().wrapping_sub(2);
        self.cpu.registers.set_sp(sp);

        self.write_bus_word(sp, value)?;

        Ok(())
    }

    fn push_stack_u32(&mut self, value: u32) -> ExecuteResult<()> {
        let high_word = (value >> 16) as u16;
        let low_word = value as u16;

        let sp = self.cpu.registers.sp().wrapping_sub(4);
        self.cpu.registers.set_sp(sp);

        self.write_bus_word(sp, high_word)?;
        self.write_bus_word(sp.wrapping_add(2), low_word)?;

        Ok(())
    }

    fn pop_stack_u16(&mut self) -> ExecuteResult<u16> {
        let sp = self.cpu.registers.sp();
        let value = self.read_bus_word(sp)?;

        self.cpu.registers.set_sp(sp.wrapping_add(2));

        Ok(value)
    }

    fn pop_stack_u32(&mut self) -> ExecuteResult<u32> {
        let sp = self.cpu.registers.sp();
        let value = self.read_bus_long_word(sp)?;

        self.cpu.registers.set_sp(sp.wrapping_add(4));

        Ok(value)
    }

    fn handle_address_error(&mut self, address: u32, op_type: BusOpType) -> ExecuteResult<()> {
        let sr = self.cpu.registers.status_register();
        let supervisor_mode = self.cpu.registers.supervisor_mode;

        self.cpu.registers.trace_enabled = false;
        self.cpu.registers.supervisor_mode = true;

        let instruction =
            self.instruction.or_else(|| Some(Instruction::decode_from(self.opcode)));
        let dest = instruction.and_then(Instruction::dest_addressing_mode);
        let source = instruction.and_then(Instruction::source_addressing_mode);

        let pc = match (op_type, dest, source) {
            (BusOpType::Write, Some(AddressingMode::AddressIndirectPredecrement(..)), Some(_)) => {
                self.cpu.registers.pc
            }
            (
                BusOpType::Write,
                Some(AddressingMode::AbsoluteLong),
                Some(
                    AddressingMode::AddressIndirect(..)
                    | AddressingMode::AddressIndirectPostincrement(..)
                    | AddressingMode::AddressIndirectPredecrement(..)
                    | AddressingMode::AddressIndirectDisplacement(..)
                    | AddressingMode::AddressIndirectIndexed(..)
                    | AddressingMode::PcRelativeDisplacement
                    | AddressingMode::PcRelativeIndexed
                    | AddressingMode::AbsoluteShort
                    | AddressingMode::AbsoluteLong,
                ),
            ) => self.cpu.registers.pc.wrapping_sub(4),
            _ => self.cpu.registers.pc.wrapping_sub(2),
        };

        log::trace!("Address error PC: {pc:08X}");
        self.push_stack_u32(pc)?;
        log::trace!("Address error SR: {sr:08X}");
        self.push_stack_u16(sr)?;
        log::trace!("Address error opcode: {:08X}", self.opcode);
        self.push_stack_u16(self.opcode)?;
        self.push_stack_u32(address)?;

        let rw_bit = (op_type == BusOpType::Read || op_type == BusOpType::Jump)
            ^ matches!(instruction, Some(Instruction::MoveFromSr(..)));
        let status_code = match op_type {
            BusOpType::Jump => {
                if supervisor_mode {
                    0x0E
                } else {
                    0x0A
                }
            }
            _ => 0x05,
        };
        let status_word = (self.opcode & 0xFFE0) | (u16::from(rw_bit) << 4) | status_code;
        log::trace!("Pushing status word: {status_word:08X}");
        self.push_stack_u16(status_word)?;

        let vector = self.bus.read_long_word(ADDRESS_ERROR_VECTOR * 4);
        self.jump_to_address(vector)?;

        Ok(())
    }

    fn handle_trap(&mut self, vector: u32, pc: u32) -> ExecuteResult<()> {
        let sr = self.cpu.registers.status_register();
        self.cpu.registers.trace_enabled = false;
        self.cpu.registers.supervisor_mode = true;

        self.push_stack_u32(pc)?;
        self.push_stack_u16(sr)?;

        let new_pc = self.bus.read_long_word(vector * 4);
        self.jump_to_address(new_pc)?;

        Ok(())
    }

    fn handle_auto_vectored_interrupt(&mut self, interrupt_level: u8) -> ExecuteResult<u32> {
        let sr = self.cpu.registers.status_register();
        self.cpu.registers.trace_enabled = false;
        self.cpu.registers.supervisor_mode = true;
        self.cpu.registers.interrupt_priority_mask = interrupt_level;

        self.push_stack_u32(self.cpu.registers.pc)?;
        self.push_stack_u16(sr)?;

        let vector_addr = AUTO_VECTORED_INTERRUPT_BASE_ADDRESS + 4 * u32::from(interrupt_level);
        let new_pc = self.bus.read_long_word(vector_addr);
        self.jump_to_address(new_pc)?;

        // Auto-vectored interrupt handling takes 49-59 cycles instead of 44:
        //   https://gendev.spritesmind.net/forum/viewtopic.php?t=2202
        // For simplicity, use a constant 54 instead of tracking and synchronizing with E clock.
        // Return 44 here because 10 cycles have already elapsed prior to the interrupt acknowledge
        Ok(44)
    }

    fn jump_to_address(&mut self, address: u32) -> ExecuteResult<()> {
        self.cpu.registers.pc = address.wrapping_sub(2);

        if address & 1 != 0 {
            return Err(Exception::AddressError(address, BusOpType::Jump));
        }

        let _ = self.fetch_operand();

        Ok(())
    }

    pub(super) fn begin_execute(&mut self) -> Option<u32> {
        self.cpu.registers.address_error = false;
        self.cpu.registers.last_instruction_was_muldiv = false;

        if let Some(interrupt_level) = self.cpu.registers.pending_interrupt_level {
            self.cpu.registers.pending_interrupt_level = None;
            self.bus.acknowledge_interrupt(interrupt_level);
            self.cpu.registers.stopped = false;

            return Some(match self.handle_auto_vectored_interrupt(interrupt_level) {
                Ok(cycles) => cycles,
                Err(exception) => self.handle_exception(exception),
            });
        }

        // TODO properly handle non-maskable level 7 interrupts?
        let interrupt_level = self.bus.interrupt_level() & 0x07;
        if interrupt_level > self.cpu.registers.interrupt_priority_mask {
            log::trace!("[{}] Handling interrupt of level {interrupt_level}", self.cpu.name);
            self.cpu.registers.pending_interrupt_level = Some(interrupt_level);

            if let Some(mut debug_view) = self.bus.debug_view() {
                debug_view.check_interrupt(interrupt_level, self.cpu);
            }

            // The 68000 takes about 10 cycles before it begins to acknowledge a received interrupt:
            //   https://gendev.spritesmind.net/forum/viewtopic.php?t=2202
            // mcd-verificator IRQ tests depend on this 10-cycle delay
            return Some(10);
        }

        if self.cpu.registers.stopped {
            return Some(4);
        }

        None
    }
    fn execute(mut self) -> u32 {
        if let Some(cycles) = self.begin_execute() {
            return cycles;
        }
        match self.do_execute() {
            Ok(cycles) => cycles,
            Err(exception) => self.handle_exception(exception),
        }
    }

    fn handle_exception(&mut self, exception: Exception) -> u32 {
        match exception {
            Exception::AddressError(address, op_type) => {
                log::error!(
                    "[{}] Encountered 68000 address error; address={address:08X}, op_type={op_type:?}",
                    self.cpu.name
                );

                self.cpu.registers.address_error = true;
                if let Err(Exception::AddressError(address, _)) =
                    self.handle_address_error(address, op_type)
                {
                    // An address error while handling address error halts the CPU until reset
                    log::error!(
                        "address error triggered while handling address error; CPU is now frozen (address={address:06X})"
                    );
                    self.cpu.registers.frozen = true;
                }

                // Not completely accurate but close enough; this shouldn't occur in real software
                50
            }
            Exception::PrivilegeViolation => {
                if let Err(Exception::AddressError(address, op_type)) = self
                    .handle_trap(PRIVILEGE_VIOLATION_VECTOR, self.cpu.registers.pc.wrapping_sub(2))
                {
                    log::error!(
                        "address error triggered while handling privilege violation exception (address={address:06X})"
                    );
                    return self.handle_exception(Exception::AddressError(address, op_type));
                }

                // TODO what should this actually be?
                34
            }
            Exception::IllegalInstruction(opcode) => {
                // If the highest 4 bits of the opcode are 1010 or 1111, the CPU uses different
                // exception vectors. Zaxxon's Motherbase 2000 (32X) depends on this
                let vector = match opcode >> 12 {
                    0b1010 => LINE_1010_VECTOR,
                    0b1111 => LINE_1111_VECTOR,
                    _ => {
                        log::error!(
                            "[{}] Illegal opcode executed: {opcode:04X} / {opcode:016b}",
                            self.cpu.name
                        );
                        ILLEGAL_OPCODE_VECTOR
                    }
                };

                if let Err(Exception::AddressError(address, op_type)) =
                    self.handle_trap(vector, self.cpu.registers.pc.wrapping_sub(2))
                {
                    log::error!(
                        "address error triggered while handling illegal opcode exception (opcode={opcode:04X}, address={address:06X})"
                    );
                    return self.handle_exception(Exception::AddressError(address, op_type));
                }

                34
            }
            Exception::DivisionByZero { cycles } => {
                log::warn!("[{}] Encountered 68000 divide by zero exception", self.cpu.name);

                if let Err(Exception::AddressError(address, op_type)) =
                    self.handle_trap(DIVIDE_BY_ZERO_VECTOR, self.cpu.registers.pc)
                {
                    log::error!(
                        "address error triggered while handling divide by zero exception (address={address:06X})"
                    );
                    return self.handle_exception(Exception::AddressError(address, op_type));
                }

                38 + cycles
            }
            Exception::Trap(vector) => {
                if let Err(Exception::AddressError(address, op_type)) =
                    self.handle_trap(vector, self.cpu.registers.pc)
                {
                    log::error!(
                        "address error triggered while executing TRAP instruction (address={address:06X})"
                    );
                    return self.handle_exception(Exception::AddressError(address, op_type));
                }

                34
            }
            Exception::CheckRegister { cycles } => {
                if let Err(Exception::AddressError(address, op_type)) =
                    self.handle_trap(CHECK_REGISTER_VECTOR, self.cpu.registers.pc)
                {
                    log::error!(
                        "address error triggered while executing CHK instruction (address={address:06X})"
                    );
                    return self.handle_exception(Exception::AddressError(address, op_type));
                }

                30 + cycles
            }
        }
    }
}

#[derive(Debug, Clone)]
pub struct M68000Builder {
    allow_tas_writes: bool,
    name: Option<String>,
}

impl Default for M68000Builder {
    fn default() -> Self {
        Self { allow_tas_writes: true, name: None }
    }
}

impl M68000Builder {
    #[must_use]
    pub fn new() -> Self {
        Self::default()
    }

    #[must_use]
    pub fn allow_tas_writes(mut self, allow_tas_writes: bool) -> Self {
        self.allow_tas_writes = allow_tas_writes;
        self
    }

    #[must_use]
    pub fn name(mut self, name: String) -> Self {
        self.name = Some(name);
        self
    }

    #[must_use]
    pub fn build(self) -> M68000 {
        M68000 {
            registers: Registers::new(),
            halted: false,
            allow_tas_writes: self.allow_tas_writes,
            name: self.name.unwrap_or_default(),
        }
    }
}

const RESET_CYCLES: u32 = 132;

#[derive(Debug, Clone)]
#[cfg_attr(feature = "bincode", derive(bincode::Encode, bincode::Decode))]
pub struct M68000 {
    registers: Registers,
    halted: bool,
    allow_tas_writes: bool,
    // Used only for trace logging
    name: String,
}

impl Default for M68000 {
    fn default() -> Self {
        M68000Builder::default().build()
    }
}

impl M68000 {
    #[must_use]
    pub fn builder() -> M68000Builder {
        M68000Builder::default()
    }

    fn reset(&mut self, bus: &mut impl BusInterface) {
        // Reset the upper word of the status register
        self.registers.supervisor_mode = true;
        self.registers.trace_enabled = false;
        self.registers.interrupt_priority_mask = DEFAULT_INTERRUPT_MASK;

        self.registers.stopped = false;
        self.registers.frozen = false;

        // Read SSP from $000000 and PC from $000004
        self.registers.ssp = bus.read_long_word(0);
        self.registers.pc = bus.read_long_word(4);

        log::trace!("RESET vector: {:04X}", self.registers.pc);

        self.populate_prefetch(bus);
    }

    fn populate_prefetch(&mut self, bus: &mut impl BusInterface) {
        let mut executor = InstructionExecutor::new(self, bus);
        if let Err(exception) = executor.jump_to_address(executor.cpu.registers.pc) {
            executor.handle_exception(exception);
        }
    }

    #[must_use]
    pub fn data_registers(&self) -> [u32; 8] {
        self.registers.data
    }

    pub fn set_data_registers(&mut self, registers: [u32; 8]) {
        self.registers.data = registers;
    }

    #[must_use]
    pub fn address_registers(&self) -> [u32; 7] {
        self.registers.address
    }

    #[must_use]
    pub fn user_stack_pointer(&self) -> u32 {
        self.registers.usp
    }

    #[must_use]
    pub fn supervisor_stack_pointer(&self) -> u32 {
        self.registers.ssp
    }

    #[must_use]
    pub fn stack_pointer(&self) -> u32 {
        if self.registers.supervisor_mode { self.registers.ssp } else { self.registers.usp }
    }

    pub fn set_supervisor_stack_pointer(&mut self, ssp: u32) {
        self.registers.ssp = ssp;
    }

    pub fn set_address_registers(&mut self, registers: [u32; 7], usp: u32, ssp: u32) {
        self.registers.address = registers;
        self.registers.usp = usp;
        self.registers.ssp = ssp;
    }

    #[must_use]
    pub fn status_register(&self) -> u16 {
        self.registers.status_register()
    }

    pub fn set_status_register(&mut self, status_register: u16) {
        self.registers.set_status_register(status_register);
    }

    #[must_use]
    pub fn pc(&self) -> u32 {
        self.registers.pc
    }

    pub fn set_pc(&mut self, pc: u32, bus: &mut impl BusInterface) {
        self.registers.pc = pc;
        self.populate_prefetch(bus);
    }

    #[must_use]
    pub fn address_error(&self) -> bool {
        self.registers.address_error
    }

    /// True if the most recently executed instruction was MULU, MULS, DIVU, or DIVS
    #[inline]
    #[must_use]
    pub fn last_instruction_was_mul_or_div(&self) -> bool {
        self.registers.last_instruction_was_muldiv
    }

    #[inline]
    #[must_use]
    pub fn next_opcode(&self) -> u16 {
        self.registers.prefetch
    }

    #[inline]
    pub fn execute_instruction<B: BusInterface>(&mut self, bus: &mut B) -> u32 {
        #[cfg(not(feature = "jit-runtime"))]
        {
            self.execute_instruction_interpreter(bus)
        }
        #[cfg(feature = "jit-runtime")]
        {
            if !jgenesis_common::jit::enabled() {
                return self.execute_instruction_interpreter(bus);
            }
            let cpu = if self.name == "Sub" {
                jgenesis_common::jit::Cpu::SubM68k
            } else {
                jgenesis_common::jit::Cpu::MainM68k
            };
            jgenesis_common::jit::with_cpu(cpu, || {
                self.with_preview_executor(|cpu, native| {
                    cpu.execute_instruction_with_native(bus, native)
                })
            })
        }
    }

    #[inline(always)]
    pub fn execute_instruction_fast<B: BusInterface>(&mut self, bus: &mut B) -> u32 {
        self.execute_instruction_interpreter(bus)
    }

    #[cfg(feature = "jit-runtime")]
    fn with_preview_executor<T>(
        &mut self,
        body: impl FnOnce(&mut Self, &mut crate::native::NativeExecutor) -> T,
    ) -> T {
        let key = std::ptr::from_mut(self) as usize;
        let epoch = jgenesis_common::jit::epoch();
        let mut executor = PREVIEW_EXECUTORS.with_borrow_mut(|(generation, map)| {
            if *generation != epoch {
                map.clear();
                *generation = epoch;
            }
            map.remove(&key).unwrap_or_default()
        });
        let result = body(self, &mut executor);
        PREVIEW_EXECUTORS.with_borrow_mut(|(generation, map)| {
            if *generation == epoch {
                if map.len() >= 8 {
                    map.clear();
                }
                map.insert(key, executor);
            }
        });
        result
    }
    /// QA batch path: learned blocks inline native instruction bodies, invoking
    /// `after` after every instruction/event so external device timing stays exact.
    #[cfg(feature = "jit-runtime")]
    pub fn execute_native_batch<B, Before, After>(
        &mut self,
        bus: &mut B,
        mut before: Before,
        mut after: After,
    ) -> u32
    where
        B: BusInterface,
        Before: FnMut(&mut Self, &mut B),
        After: FnMut(&mut Self, &mut B, u32, u32) -> bool,
    {
        let cpu = if self.name == "Sub" {
            jgenesis_common::jit::Cpu::SubM68k
        } else {
            jgenesis_common::jit::Cpu::MainM68k
        };
        jgenesis_common::jit::with_cpu(cpu, || {
            if !jgenesis_common::jit::enabled() {
                before(self, bus);
                let pc = self.pc();
                let cycles = self.execute_instruction_interpreter(bus);
                after(self, bus, pc, cycles);
                return 1;
            }
            self.with_preview_executor(|cpu, native| {
                let steps = native_bridge::block::run(cpu, bus, native, &mut before, &mut after);
                if steps != 0 {
                    return steps;
                }
                before(cpu, bus);
                let pc = cpu.pc();
                let cycles = cpu.execute_instruction_with_native(bus, native);
                after(cpu, bus, pc, cycles);
                1
            })
        })
    }
    /// QA-only explicit block entry for full-state differential tests. Returns
    /// zero when no learned block can execute at the current PC/opcode.
    #[cfg(feature = "jit-runtime")]
    pub fn execute_block_with_native<B, Before, After>(
        &mut self,
        bus: &mut B,
        native: &mut crate::native::NativeExecutor,
        mut before: Before,
        mut after: After,
    ) -> u32
    where
        B: BusInterface,
        Before: FnMut(&mut Self, &mut B),
        After: FnMut(&mut Self, &mut B, u32, u32) -> bool,
    {
        let cpu = if self.name == "Sub" {
            jgenesis_common::jit::Cpu::SubM68k
        } else {
            jgenesis_common::jit::Cpu::MainM68k
        };
        jgenesis_common::jit::with_cpu(cpu, || {
            native_bridge::block::run(self, bus, native, &mut before, &mut after)
        })
    }

    /// Execute through the experimental ARM64 register translator when supported.
    /// The executor owns host code independently of CPU clones and savestates.
    /// All bus, prefetch, interrupt and exception handling uses the interpreter pipeline.
    #[cfg(feature = "native-arm64")]
    pub fn execute_instruction_with_native<B: BusInterface>(
        &mut self,
        bus: &mut B,
        native: &mut crate::native::NativeExecutor,
    ) -> u32 {
        if bus.reset() {
            self.reset(bus);
            return RESET_CYCLES;
        }
        if bus.halt() || self.registers.frozen {
            return 1;
        }
        let mut executor = InstructionExecutor::new(self, bus);
        executor.native = Some(native);
        executor.execute()
    }

    #[inline]
    fn execute_instruction_interpreter<B: BusInterface>(&mut self, bus: &mut B) -> u32 {
        if bus.reset() {
            self.reset(bus);
            return RESET_CYCLES;
        }

        if bus.halt() || self.registers.frozen {
            return 1;
        }

        InstructionExecutor::new(self, bus).execute()
    }
}

// QA host code belongs to the runtime, never to serialized or cloned guest state.
#[cfg(feature = "jit-runtime")]
thread_local! {
    static PREVIEW_EXECUTORS: std::cell::RefCell<(u64, std::collections::HashMap<usize, crate::native::NativeExecutor>)> =
        std::cell::RefCell::new((u64::MAX, std::collections::HashMap::new()));
}

#[cfg(test)]
mod fast_dispatch_tests {
    use super::*;
    use crate::debug::DummyM68000Debugger;

    #[derive(Clone)]
    struct TraceBus {
        mem: Vec<u8>,
        trace: Vec<(u8, u32, u16)>,
    }

    impl TraceBus {
        fn new(sp_target: u32) -> Self {
            let mut mem = vec![0xAA; 64 * 1024];
            // Write return PC for RTS at SSP=0x2000
            let sp = 0x2000usize;
            mem[sp..sp + 4].copy_from_slice(&sp_target.to_be_bytes());
            // Put displacement word at 0x1004 for DBcc (0xFFFC => even, 0xFFFD => odd)
            mem[0x1002..0x1004].copy_from_slice(&0x1234_u16.to_be_bytes());
            mem[0x1004..0x1006].copy_from_slice(&0xFFFC_u16.to_be_bytes());
            mem[0x1006..0x1008].copy_from_slice(&0x5678_u16.to_be_bytes());
            Self { mem, trace: Vec::new() }
        }
    }

    impl BusInterface for TraceBus {
        type DebugView<'a> = DummyM68000Debugger where Self: 'a;

        fn read_byte(&mut self, address: u32) -> u8 {
            let addr = (address as usize) & 0xFFFF;
            let val = self.mem[addr];
            self.trace.push((0, address, u16::from(val)));
            val
        }

        fn read_word(&mut self, address: u32) -> u16 {
            let addr = (address as usize) & 0xFFFE;
            let val = u16::from_be_bytes([self.mem[addr], self.mem[addr + 1]]);
            self.trace.push((1, address, val));
            val
        }

        fn write_byte(&mut self, address: u32, value: u8) {
            let addr = (address as usize) & 0xFFFF;
            self.mem[addr] = value;
            self.trace.push((2, address, u16::from(value)));
        }

        fn write_word(&mut self, address: u32, value: u16) {
            let addr = (address as usize) & 0xFFFE;
            let [msb, lsb] = value.to_be_bytes();
            self.mem[addr] = msb;
            self.mem[addr + 1] = lsb;
            self.trace.push((3, address, value));
        }

        fn interrupt_level(&self) -> u8 {
            0
        }

        fn acknowledge_interrupt(&mut self, _interrupt_level: u8) {}

        fn halt(&self) -> bool {
            false
        }

        fn reset(&self) -> bool {
            false
        }
    }

    fn run_pair(opcode: u16, ccr_bits: u8, dn_val: u32, sp_target: u32, db_disp: i16) {
        let mut bus_ref = TraceBus::new(sp_target);
        bus_ref.mem[0x1004..0x1006].copy_from_slice(&(db_disp as u16).to_be_bytes());
        let mut bus_fast = bus_ref.clone();

        let mut cpu_ref = M68000::builder().name("Main".into()).build();
        cpu_ref.registers.pc = 0x1002;
        cpu_ref.registers.prefetch = opcode;
        cpu_ref.registers.ssp = 0x2000;
        cpu_ref.registers.supervisor_mode = true;
        cpu_ref.registers.ccr = ccr_bits.into();
        for i in 0..8 {
            cpu_ref.registers.data[i] = dn_val.wrapping_add(i as u32 * 0x1111_0001);
        }
        for i in 0..7 {
            cpu_ref.registers.address[i] = 0x0000_3000_u32.wrapping_add(i as u32 * 0x100);
        }
        let mut cpu_fast = cpu_ref.clone();

        let res_ref = {
            let mut ex = InstructionExecutor::new(&mut cpu_ref, &mut bus_ref);
            let (pc, op, inst) = ex.prepare_decoded().unwrap();
            ex.execute_decoded(pc, op, inst)
        };
        let res_fast = InstructionExecutor::new(&mut cpu_fast, &mut bus_fast).do_execute();

        assert_eq!(format!("{res_fast:?}"), format!("{res_ref:?}"), "opcode={opcode:04X} ccr={ccr_bits:02X}");
        assert_eq!(cpu_fast.registers, cpu_ref.registers, "registers mismatch opcode={opcode:04X} ccr={ccr_bits:02X}");
        assert_eq!(bus_fast.trace, bus_ref.trace, "bus trace mismatch opcode={opcode:04X} ccr={ccr_bits:02X}");
    }

    #[test]
    fn fast_dispatch_matches_reference_decoder_and_executor() {
        // 1. NOP and RTS (valid & odd PC)
        for opcode in [0x4E71_u16, 0x4E75_u16] {
            for sp_target in [0x0000_1200_u32, 0x0000_1201_u32] {
                run_pair(opcode, 0x1F, 0x1234_5678, sp_target, 0);
            }
        }

        // 2. All MOVEQ opcodes
        for reg in 0..8_u16 {
            for imm in [0_u16, 1, 0x7F, 0x80, 0xFF] {
                run_pair(0x7000 | (reg << 9) | imm, 0x1F, 0, 0x1200, 0);
                run_pair(0x7000 | (reg << 9) | imm, 0x00, 0, 0x1200, 0);
            }
        }

        // 3. Bcc.s / BRA.s across all conditions, displacements (incl odd), and CCR combinations
        for cond in 0..16_u16 {
            for disp in [2_u16, 0xFE, 0x7F, 0x01, 0x00] {
                let opcode = 0x6000 | (cond << 8) | disp;
                for ccr in [0x00_u8, 0x01, 0x02, 0x04, 0x08, 0x0A, 0x1F] {
                    run_pair(opcode, ccr, 0, 0x1200, 0);
                }
            }
        }

        // 4. DBcc across all conditions, registers, Dn values, CCRs, and even/odd displacements
        for cond in 0..16_u16 {
            for reg in 0..8_u16 {
                let opcode = 0x50C8 | (cond << 8) | reg;
                for ccr in [0x00_u8, 0x04, 0x0F] {
                    for dn in [0_u32, 1, 0x0001_0000] {
                        run_pair(opcode, ccr, dn, 0x1200, -4);
                        run_pair(opcode, ccr, dn, 0x1200, -3);
                    }
                }
            }
        }

        // 5. All ADDQ / SUBQ to Dn and An (including illegal ADDQ.B/SUBQ.B An)
        for is_sub in [0_u16, 1] {
            for q in 0..8_u16 {
                for size in 0..3_u16 {
                    for is_addr in [0_u16, 1] {
                        for reg in 0..8_u16 {
                            let opcode = 0x5000 | (q << 9) | (is_sub << 8) | (size << 6) | (is_addr << 3) | reg;
                            for dn in [0_u32, 1, 0xFF, 0x7FFF_FFFF, 0xFFFF_FFFF] {
                                run_pair(opcode, 0x10, dn, 0x1200, 0);
                            }
                        }
                    }
                }
            }
        }
    }
}
