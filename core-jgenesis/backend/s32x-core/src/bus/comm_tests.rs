use super::*;
use std::cell::Cell;

thread_local! { pub(super) static TABLE_DISPATCHES: Cell<usize> = const { Cell::new(0) }; }

fn fixture() -> Sega32XBus {
    let mut master = [0; 2048];
    let mut slave = [0; 1024];
    for bytes in [&mut master[..], &mut slave[..]] {
        bytes[..4].copy_from_slice(&0x26000000u32.to_be_bytes());
        bytes[4..8].copy_from_slice(&0x26010000u32.to_be_bytes());
    }
    let mut bus = Sega32XBus::new(
        TimingMode::Ntsc,
        None,
        &Sega32XEmulatorConfig::default(),
        BootRoms::new([0; 256], master, slave),
    );
    bus.registers.communication_ports = [0x1234, 0x5678, 0x9abc, 0xdef0, 1, 2, 3, 4];
    // The peer loads GBR=$4020 and writes $55 to communication port0 before
    // looping. A synchronized read must observe that write, not its prior value.
    bus.sdram[..10].copy_from_slice(&[
        0xD103, 0x411E, 0xE055, 0xC100, 0xAFFE, 0x0009, 0x0009, 0x0009, 0x0000, 0x4020,
    ]);
    bus
}

fn original_system_read<const SIZE: u8>(bus: &mut Sh2Bus, address: u32, ctx: AccessContext) -> u32 {
    if !(0x4000..=0x402F).contains(&address) {
        return bus.read_00::<SIZE>(address, ctx);
    }
    // Exact old system-register branch, independent from the extracted helper.
    bus.cycle_counter += if SIZE == OpSize::LONGWORD { 2 } else { 1 };
    bus.maybe_sync_other_cpu(address);
    let which = bus.which;
    sh2_read_register::<SIZE>(address, |address| {
        let bus = bus.s32x_bus();
        bus.registers.sh2_read(address, which, &bus.vdp)
    })
}

fn run<const SIZE: u8>(
    initial: &Sega32XBus,
    address: u32,
    counter: u64,
    limit: u64,
    peer_counter: u64,
    with_peer: bool,
    reference: bool,
) -> (u32, u64, Vec<u8>) {
    let mut source = initial.clone();
    let mut peer = Sh2::new("Slave".into());
    let mut peer_cycles = peer_counter;
    let (value, cycles) = {
        let peer = with_peer.then_some((&mut peer, &mut peer_cycles));
        let mut bus = Sh2Bus::create(&mut source, WhichCpu::Master, counter, limit, peer);
        let ctx = AccessContext::Data { pc: 0x06000100, opcode: 0xC517 };
        let value = if reference {
            original_system_read::<SIZE>(&mut bus, address, ctx)
        } else {
            bus.read::<SIZE>(address, ctx)
        };
        (value, bus.cycle_counter)
    };
    let state =
        bincode::encode_to_vec((&source, &peer, peer_cycles), bincode::config::standard()).unwrap();
    (value, cycles, state)
}

#[test]
fn communication_word_reads_avoid_the_indirect_bus_table() {
    TABLE_DISPATCHES.set(0);
    let (value, cycles, _) = run::<{ OpSize::WORD }>(&fixture(), 0x4020, 0, 0, 0, false, false);
    assert_eq!(value, 0x1234);
    assert_eq!(cycles, 1);
    assert_eq!(TABLE_DISPATCHES.get(), 0);
}

fn compare_sizes<const SIZE: u8>() {
    let initial = fixture();
    for address in 0x401E..=0x4031 {
        for (counter, limit, peer_cycles, peer) in [
            (0, 0, 0, false),
            (100, 100, 0, true),
            (40, 80, 0, true),
            (100, 100, 120, true),
            (100, 20, 0, true),
        ] {
            let expected = run::<SIZE>(&initial, address, counter, limit, peer_cycles, peer, true);
            let actual = run::<SIZE>(&initial, address, counter, limit, peer_cycles, peer, false);
            assert_eq!(
                actual, expected,
                "size={SIZE} address={address:08x} cycles={counter}/{limit} peer={peer_cycles}"
            );
        }
    }
}

#[test]
fn communication_route_preserves_values_peer_cpu_full_bus_and_cycles() {
    compare_sizes::<{ OpSize::BYTE }>();
    compare_sizes::<{ OpSize::WORD }>();
    compare_sizes::<{ OpSize::LONGWORD }>();
    let (value, _, _) = run::<{ OpSize::WORD }>(&fixture(), 0x4020, 100, 100, 0, true, false);
    assert_eq!(value, 0x55, "the peer write must occur before the communication read");
}

/// The slave polls two ports and logs what it sees when they differ; the master changes them one
/// after the other at varying moments.
fn run_polling(slice: u64) -> (Vec<u8>, usize) {
    const LOG: usize = 0x1000 / 2;

    let mut master = [0; 2048];
    let mut slave = [0; 1024];
    master[..8].copy_from_slice(&[0x26, 0, 0x02, 0, 0x26, 0x01, 0, 0]);
    slave[..8].copy_from_slice(&[0x26, 0, 0, 0, 0x26, 0x01, 0x80, 0]);
    let mut source = Sega32XBus::new(
        TimingMode::Ntsc,
        None,
        &Sega32XEmulatorConfig::default(),
        BootRoms::new([0; 256], master, slave),
    );
    for (start, target) in [(0, 0x0040), (0x200, 0x0240)] {
        // Enable the cache, GBR=the uncached ports, R6=log, continue at the cached address of `target`
        source.sdram[start / 2..][..20].copy_from_slice(&[
            0xD105, 0xE011, 0x2100, 0xD105, 0x411E, 0xD605, 0xD105, 0x412B, 0x0009, 0x0009, 0x0009,
            0x0009, 0xFFFF, 0xFE92, 0x2000, 0x4020, 0x0600, 0x1000, 0x0600, target,
        ]);
    }
    source.sdram[0x40 / 2..][..10].copy_from_slice(&[
        0xC40D, 0x6103, 0xC40C, 0x3100, 0x89FA, 0x7501, 0x2602, 0x7604, 0xAFF6, 0x0009,
    ]);
    source.sdram[0x240 / 2..][..18].copy_from_slice(&[
        0x7203, 0x6023, 0xC91F, 0x7001, 0x4010, 0x8BFD, 0x7401, 0x6043, 0xC00D, 0x6023, 0xC907,
        0x7001, 0x4010, 0x8BFD, 0x6043, 0xC00C, 0xAFEE, 0x0009,
    ]);

    let mut cpus = [Sh2::new("Master".into()), Sh2::new("Slave".into())];
    let mut cycles = [0, 0];
    for tick in 1..=300 {
        let limit = tick * 1001;
        for which in [WhichCpu::Slave, WhichCpu::Master] {
            let [master, slave] = &mut cpus;
            let [master_cycles, slave_cycles] = &mut cycles;
            let (cpu, own_cycles, other, slice) = match which {
                WhichCpu::Slave => (slave, slave_cycles, (master, master_cycles), slice),
                WhichCpu::Master => (master, master_cycles, (slave, slave_cycles), 256),
            };
            let mut bus = Sh2Bus::create(&mut source, which, *own_cycles, limit, Some(other));
            while bus.cycle_counter < bus.cycle_limit {
                cpu.execute(slice, &mut *bus);
            }
            let end = bus.cycle_counter;
            drop(bus);
            *own_cycles = end;
        }
    }

    let logged = source.sdram[LOG..].iter().filter(|&&word| word != 0).count();
    let state =
        bincode::encode_to_vec((&source, &cpus[0], &cpus[1], cycles), bincode::config::standard());
    (state.unwrap(), logged)
}

#[test]
fn polling_a_busy_cpu_ends_in_the_same_state_with_and_without_skipping() {
    // The interpreter executes every iteration
    crate::set_sh2_jit(false);
    let (expected, logged) = run_polling(256);
    assert!(logged > 500, "the ports changed only {logged} times");
    crate::set_sh2_jit(true);
    let states = [1, 7, 64, 256].map(|slice| (slice, run_polling(slice).0));
    crate::set_sh2_jit(false);
    for (slice, state) in states {
        assert!(state == expected, "slice {slice}");
    }
}
