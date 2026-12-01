/**
 ** Supermodel
 ** A Sega Model 3 Arcade Emulator.
 ** Copyright 2011 Bart Trzynadlowski, Nik Henson
 **
 ** This file is part of Supermodel.
 **
 ** Supermodel is free software: you can redistribute it and/or modify it under
 ** the terms of the GNU General Public License as published by the Free 
 ** Software Foundation, either version 3 of the License, or (at your option)
 ** any later version.
 **
 ** Supermodel is distributed in the hope that it will be useful, but WITHOUT
 ** ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 ** FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for
 ** more details.
 **
 ** You should have received a copy of the GNU General Public License along
 ** with Supermodel.  If not, see <http://www.gnu.org/licenses/>.
 **/

/*
 * ppc603.c
 *
 * PowerPC 603e functions. Included from ppc.cpp; do not compile separately.
 */

void ppc603_exception(int exception)
{
#ifdef SUPERMODEL_DEBUGGER
		if (PPCDebug != NULL)
			PPCDebug->CPUException(exception);
#endif

	switch( exception )
	{
		case EXCEPTION_IRQ:		/* External Interrupt */
			if( ppc_get_msr() & MSR_EE ) {
				UINT32 msr = ppc_get_msr();

				SRR0 = ppc.npc;
				SRR1 = msr & 0xff73;

				msr &= ~(MSR_POW | MSR_EE | MSR_PR | MSR_FP | MSR_FE0 | MSR_SE | MSR_BE | MSR_FE1 | MSR_IR | MSR_DR | MSR_RI);
				if( msr & MSR_ILE )
					msr |= MSR_LE;
				else
					msr &= ~MSR_LE;
				ppc_set_msr(msr);

				if( msr & MSR_IP )
					ppc.npc = 0xfff00000 | 0x0500;
				else
					ppc.npc = 0x00000000 | 0x0500;

				//MAME has this: ppc.interrupt_pending &= ~0x1;
				ppc_change_pc(ppc.npc);
			}
			break;

		case EXCEPTION_DECREMENTER:		/* Decrementer overflow exception */
			if( ppc_get_msr() & MSR_EE ) {
				UINT32 msr = ppc_get_msr();

				SRR0 = ppc.npc;
				SRR1 = msr & 0xff73;

				msr &= ~(MSR_POW | MSR_EE | MSR_PR | MSR_FP | MSR_FE0 | MSR_SE | MSR_BE | MSR_FE1 | MSR_IR | MSR_DR | MSR_RI);
				if( msr & MSR_ILE )
					msr |= MSR_LE;
				else
					msr &= ~MSR_LE;
				ppc_set_msr(msr);

				if( msr & MSR_IP )
					ppc.npc = 0xfff00000 | 0x0900;
				else
					ppc.npc = 0x00000000 | 0x0900;

				ppc.interrupt_pending &= ~0x2;
				ppc_change_pc(ppc.npc);
			}
			break;

		case EXCEPTION_TRAP:			/* Program exception / Trap */
			{
				UINT32 msr = ppc_get_msr();

				SRR0 = ppc.pc;
				SRR1 = (msr & 0xff73) | 0x20000;	/* 0x20000 = TRAP bit */

				msr &= ~(MSR_POW | MSR_EE | MSR_PR | MSR_FP | MSR_FE0 | MSR_SE | MSR_BE | MSR_FE1 | MSR_IR | MSR_DR | MSR_RI);
				if( msr & MSR_ILE )
					msr |= MSR_LE;
				else
					msr &= ~MSR_LE;
				ppc_set_msr(msr);

				if( msr & MSR_IP )
					ppc.npc = 0xfff00000 | 0x0700;
				else
					ppc.npc = 0x00000000 | 0x0700;
				ppc_change_pc(ppc.npc);
			}
			break;

		case EXCEPTION_SYSTEM_CALL:		/* System call */
			{
				UINT32 msr = ppc_get_msr();

				SRR0 = ppc.npc;
				SRR1 = (msr & 0xff73);

				msr &= ~(MSR_POW | MSR_EE | MSR_PR | MSR_FP | MSR_FE0 | MSR_SE | MSR_BE | MSR_FE1 | MSR_IR | MSR_DR | MSR_RI);
				if( msr & MSR_ILE )
					msr |= MSR_LE;
				else
					msr &= ~MSR_LE;
				ppc_set_msr(msr);

				if( msr & MSR_IP )
					ppc.npc = 0xfff00000 | 0x0c00;
				else
					ppc.npc = 0x00000000 | 0x0c00;
				ppc_change_pc(ppc.npc);
			}
			break;

		case EXCEPTION_SMI:
			if( ppc_get_msr() & MSR_EE ) {
				UINT32 msr = ppc_get_msr();

				SRR0 = ppc.npc;
				SRR1 = msr & 0xff73;

				msr &= ~(MSR_POW | MSR_EE | MSR_PR | MSR_FP | MSR_FE0 | MSR_SE | MSR_BE | MSR_FE1 | MSR_IR | MSR_DR | MSR_RI);
				if( msr & MSR_ILE )
					msr |= MSR_LE;
				else
					msr &= ~MSR_LE;
				ppc_set_msr(msr);

				if( msr & MSR_IP )
					ppc.npc = 0xfff00000 | 0x1400;
				else
					ppc.npc = 0x00000000 | 0x1400;

				ppc.interrupt_pending &= ~0x4;
				ppc_change_pc(ppc.npc);
			}
			break;

		case EXCEPTION_DSI:
			{
				UINT32 msr = ppc_get_msr();

				SRR0 = ppc.npc;
				SRR1 = msr & 0xff73;

				msr &= ~(MSR_POW | MSR_EE | MSR_PR | MSR_FP | MSR_FE0 | MSR_SE | MSR_BE | MSR_FE1 | MSR_IR | MSR_DR | MSR_RI);
				if( msr & MSR_ILE )
					msr |= MSR_LE;
				else
					msr &= ~MSR_LE;
				ppc_set_msr(msr);

				if( msr & MSR_IP )
					ppc.npc = 0xfff00000 | 0x0300;
				else
					ppc.npc = 0x00000000 | 0x0300;

				ppc.interrupt_pending &= ~0x4;
				ppc_change_pc(ppc.npc);
			}
			break;

		case EXCEPTION_ISI:
			{
				UINT32 msr = ppc_get_msr();

				SRR0 = ppc.npc;
				SRR1 = msr & 0xff73;

				msr &= ~(MSR_POW | MSR_EE | MSR_PR | MSR_FP | MSR_FE0 | MSR_SE | MSR_BE | MSR_FE1 | MSR_IR | MSR_DR | MSR_RI);
				if( msr & MSR_ILE )
					msr |= MSR_LE;
				else
					msr &= ~MSR_LE;
				ppc_set_msr(msr);

				if( msr & MSR_IP )
					ppc.npc = 0xfff00000 | 0x0400;
				else
					ppc.npc = 0x00000000 | 0x0400;

				ppc.interrupt_pending &= ~0x4;
				ppc_change_pc(ppc.npc);
			}
			break;

		default:
			ErrorLog("PowerPC triggered an unknown exception. Emulation halted until reset.");
			DebugLog("PowerPC triggered an unknown exception (%d).\n", exception);
			ppc.fatalError = true;
			break;
	}
}

static void ppc603_set_smi_line(int state)
{
	if( state ) {
		ppc.interrupt_pending |= 0x4;
	}
}

static void ppc603_check_interrupts(void)
{
	if (MSR & MSR_EE)
	{
		if (ppc.interrupt_pending != 0)
		{
			if (ppc.interrupt_pending & 0x1)
			{
				ppc603_exception(EXCEPTION_IRQ);
			}
			else if (ppc.interrupt_pending & 0x2)
			{
				ppc603_exception(EXCEPTION_DECREMENTER);
			}
			else if (ppc.interrupt_pending & 0x4)
			{
				ppc603_exception(EXCEPTION_SMI);
			}
		}
	}
}

void ppc_reset(void)
{
	ppc.fatalError = false;	// reset the fatal error flag
	
	ppc.pc = ppc.npc = 0xfff00100;

	ppc_set_msr(0x40);
	ppc_change_pc(ppc.pc);

	ppc.hid0 = 1;

	ppc.interrupt_pending = 0;

	ppc.tb = 0;
	ppc.timer_frac = 0;
	DEC = 0xffffffff;
	ppc.total_cycles = 0;
	ppc.cur_cycles = 0;
	ppc.icount = 0;
}

int ppc_execute(int cycles)
{
	UINT32 opcode;

	ppc.cur_cycles = cycles;
	ppc.icount = cycles;
	ppc.tb_base_icount = cycles + ppc.timer_frac;
	ppc.dec_base_icount = cycles + ppc.timer_frac;

	// Check if decrementer exception occurs during execution (exception occurs after decrementer
	// has passed through zero)
	if ((UINT32)(ppc.dec_base_icount / ppc.timer_ratio) > DEC)
		ppc.dec_trigger_cycle = ppc.dec_base_icount - ((1 + DEC) * ppc.timer_ratio);
	else
		ppc.dec_trigger_cycle = 0x7fffffff;

	ppc_change_pc(ppc.npc);

	/*{
		char string1[200];
		char string2[200];
		opcode = BSWAP32(*ppc.op);
		DisassemblePowerPC(opcode, ppc.npc, string1, string2, true);
		printf("%08X: %s %s\n", ppc.npc, string1, string2);
	}*/

	ppc603_check_interrupts();

#ifdef SUPERMODEL_DEBUGGER
	if (PPCDebug != NULL)
		PPCDebug->CPUActive();
#endif // SUPERMODEL_DEBUGGER

	while( ppc.icount > 0 && __builtin_expect(!ppc.fatalError, 1))
	{
		ppc.pc = ppc.npc;
		
		// Debug breakpoints
		/*
		if (ppc.pc == 0x9d40)
		{
			printf("%X R3=%08X R4=%08X\n", ppc.pc, REG(3), REG(4));			
			
		}
		*/
			
		opcode = *ppc.op++;	// Supermodel byte reverses each aligned word (converting them to little endian) so they can be fetched directly
		ppc.npc = ppc.pc + 4;

#ifdef SUPERMODEL_DEBUGGER
		if (PPCDebug != NULL)
		{
			while (PPCDebug->CPUExecute(ppc.pc, opcode, (PPCDebug->instrCount > 0 ? 1 : 0)))
				opcode = *ppc.op++;
		}
#endif // SUPERMODEL_DEBUGGER

		switch(opcode >> 26)
		{
			case 7:		ppc_mulli(opcode); break;
			case 8:		ppc_subfic(opcode); break;
			case 10:	ppc_cmpli(opcode); break;
			case 11:	ppc_cmpi(opcode); break;
			case 12:	ppc_addic(opcode); break;
			case 13:	ppc_addic_rc(opcode); break;
			case 14:	ppc_addi(opcode); break;
			case 15:	ppc_addis(opcode); break;
			case 16:	ppc_bcx(opcode); break;
			case 18:	ppc_bx(opcode); break;
			case 19:
			{
				const UINT32 subop = (opcode >> 1) & 0x3ff;
				switch (subop)
				{
					case 16:	ppc_bclrx(opcode); break;
					case 528:	ppc_bcctrx(opcode); break;
					default:	optable19[subop](opcode); break;
				}
				break;
			}
			case 20:	ppc_rlwimix(opcode); break;
			case 21:	ppc_rlwinmx(opcode); break;
			case 23:	ppc_rlwnmx(opcode); break;
			case 24:	ppc_ori(opcode); break;
			case 25:	ppc_oris(opcode); break;
			case 26:	ppc_xori(opcode); break;
			case 27:	ppc_xoris(opcode); break;
			case 28:	ppc_andi_rc(opcode); break;
			case 29:	ppc_andis_rc(opcode); break;
			case 31:
			{
				const UINT32 subop = (opcode >> 1) & 0x3ff;
				switch (subop)
				{
					case 0:		ppc_cmp(opcode); break;
					case 10:
					case 522:	ppc_addcx(opcode); break;
					case 23:	ppc_lwzx(opcode); break;
					case 24:	ppc_slwx(opcode); break;
					case 28:
					case 540:	ppc_andx(opcode); break;
					case 32:	ppc_cmpl(opcode); break;
					case 40:
					case 552:	ppc_subfx(opcode); break;
					case 55:	ppc_lwzux(opcode); break;
					case 87:	ppc_lbzx(opcode); break;
					case 151:	ppc_stwx(opcode); break;
					case 215:	ppc_stbx(opcode); break;
					case 266:
					case 778:	ppc_addx(opcode); break;
					case 279:	ppc_lhzx(opcode); break;
					case 339:	ppc_mfspr(opcode); break;
					case 407:	ppc_sthx(opcode); break;
					case 444:	ppc_orx(opcode); break;
					case 467:	ppc_mtspr(opcode); break;
					case 476:	ppc_nandx(opcode); break;
					case 536:	ppc_srwx(opcode); break;
					case 792:	ppc_srawx(opcode); break;
					case 824:	ppc_srawix(opcode); break;
					case 922:	ppc_extshx(opcode); break;
					case 954:	ppc_extsbx(opcode); break;
					default:	optable31[subop](opcode); break;
				}
				break;
			}
			case 32:	ppc_lwz(opcode); break;
			case 33:	ppc_lwzu(opcode); break;
			case 34:	ppc_lbz(opcode); break;
			case 35:	ppc_lbzu(opcode); break;
			case 36:	ppc_stw(opcode); break;
			case 37:	ppc_stwu(opcode); break;
			case 38:	ppc_stb(opcode); break;
			case 39:	ppc_stbu(opcode); break;
			case 40:	ppc_lhz(opcode); break;
			case 41:	ppc_lhzu(opcode); break;
			case 42:	ppc_lha(opcode); break;
			case 44:	ppc_sth(opcode); break;
			case 45:	ppc_sthu(opcode); break;
			case 48:	ppc_lfs(opcode); break;
			case 50:	ppc_lfd(opcode); break;
			case 52:	ppc_stfs(opcode); break;
			case 54:	ppc_stfd(opcode); break;
			case 59:
			{
				const UINT32 subop = (opcode >> 1) & 0x3ff;
				switch (subop & 0x1F)
				{
					case 25:	ppc_fmulsx(opcode); break;
					case 28:	ppc_fmsubsx(opcode); break;
					case 29:	ppc_fmaddsx(opcode); break;
					case 30:	ppc_fnmsubsx(opcode); break;
					case 31:	ppc_fnmaddsx(opcode); break;
					default:
						switch (subop)
						{
							case 18:	ppc_fdivsx(opcode); break;
							case 20:	ppc_fsubsx(opcode); break;
							case 21:	ppc_faddsx(opcode); break;
							case 22:	ppc_fsqrtsx(opcode); break;
							case 24:	ppc_fresx(opcode); break;
							default:	optable59[subop](opcode); break;
						}
						break;
				}
				break;
			}
			case 63:
			{
				const UINT32 subop = (opcode >> 1) & 0x3ff;
				switch (subop & 0x1F)
				{
					case 23:	ppc_fselx(opcode); break;
					case 25:	ppc_fmulx(opcode); break;
					case 28:	ppc_fmsubx(opcode); break;
					case 29:	ppc_fmaddx(opcode); break;
					case 30:	ppc_fnmsubx(opcode); break;
					case 31:	ppc_fnmaddx(opcode); break;
					default:
						switch (subop)
						{
							case 0:		ppc_fcmpu(opcode); break;
							case 12:	ppc_frspx(opcode); break;
							case 14:	ppc_fctiwx(opcode); break;
							case 15:	ppc_fctiwzx(opcode); break;
							case 18:	ppc_fdivx(opcode); break;
							case 20:	ppc_fsubx(opcode); break;
							case 21:	ppc_faddx(opcode); break;
							case 22:	ppc_fsqrtx(opcode); break;
							case 26:	ppc_frsqrtex(opcode); break;
							case 32:	ppc_fcmpo(opcode); break;
							case 40:	ppc_fnegx(opcode); break;
							case 72:	ppc_fmrx(opcode); break;
							case 136:	ppc_fnabsx(opcode); break;
							case 264:	ppc_fabsx(opcode); break;
							default:	optable63[subop](opcode); break;
						}
						break;
				}
				break;
			}
			default:	optable[opcode >> 26](opcode); break;
		}

		ppc.icount--;
		
		if (__builtin_expect(ppc.icount == ppc.dec_trigger_cycle, 0))
		{
			ppc.interrupt_pending |= 0x2;
			ppc603_check_interrupts();
		}

		//ppc603_check_interrupts();
	}

#ifdef SUPERMODEL_DEBUGGER
	if (PPCDebug != NULL)
		PPCDebug->CPUInactive();
#endif // SUPERMODEL_DEBUGGER

	// Update timebase and decrementer.  Both are updated at same rate as specified by timer_ratio.
	ppc.timer_frac = ((ppc.tb_base_icount - ppc.icount) % ppc.timer_ratio);
	ppc.tb += ((ppc.tb_base_icount - ppc.icount) / ppc.timer_ratio);
	DEC -= ((ppc.dec_base_icount - ppc.icount) / ppc.timer_ratio);
	
	/*
	{
		char string1[200];
		char string2[200];
		opcode = BSWAP32(*ppc.op);
		DisassemblePowerPC(opcode, ppc.npc, string1, string2, true);
		printf("%08X: %s %s\n", ppc.npc, string1, string2);
	}
	*/

	int executed = cycles - ppc.icount;
	ppc.total_cycles += executed;
	ppc.cur_cycles = 0;
	ppc.icount = 0;
	ppc.tb_base_icount = 0;
    ppc.dec_base_icount = 0;
	return executed;
}
