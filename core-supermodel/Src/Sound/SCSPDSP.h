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
 * SCSPDSP.h
 * 
 * Header file for SCSP DSP emulation. Used only by SCSP.cpp; do not use
 * externally.
 */

#ifndef INCLUDED_SCSPDSP_H
#define INCLUDED_SCSPDSP_H

#include "Types.h"

//#define DYNDSP
#define DYNOPT	1		//set to 1 to enable optimization of recompiler

enum
{
	SCSPDSP_F_TWT   = 1u << 0,
	SCSPDSP_F_XSEL  = 1u << 1,
	SCSPDSP_F_IWT   = 1u << 2,
	SCSPDSP_F_TABLE = 1u << 3,
	SCSPDSP_F_MWT   = 1u << 4,
	SCSPDSP_F_MRD   = 1u << 5,
	SCSPDSP_F_EWT   = 1u << 6,
	SCSPDSP_F_ADRL  = 1u << 7,
	SCSPDSP_F_FRCL  = 1u << 8,
	SCSPDSP_F_YRL   = 1u << 9,
	SCSPDSP_F_NEGB  = 1u << 10,
	SCSPDSP_F_ZERO  = 1u << 11,
	SCSPDSP_F_BSEL  = 1u << 12,
	SCSPDSP_F_NOFL  = 1u << 13,
	SCSPDSP_F_ADREB = 1u << 14,
	SCSPDSP_F_NXADR = 1u << 15
};

struct _SCSPDSPDecodedStep
{
	UINT16 flags;
	UINT8 tra;
	UINT8 twa;
	UINT8 ysel;
	UINT8 ira;
	UINT8 iwa;
	UINT8 ewa;
	UINT8 shift;
	UINT8 coef;
	UINT8 masa;
};

//the DSP Context
struct _SCSPDSP
{
//Config
	UINT16 *SCSPRAM;
	UINT32 SCSPRAM_LENGTH;
	unsigned int RBP;	//Ring buf pointer
	unsigned int RBL;	//Delay ram (Ring buffer) size in words

//context	
	
	INT16 COEF[64];		//16 bit signed
	UINT16 MADRS[32];	//offsets (in words), 16 bit
	UINT16 MPRO[128*4];	//128 steps 64 bit
	INT32 TEMP[128];	//TEMP regs,24 bit signed
	INT32 MEMS[32];	//MEMS regs,24 bit signed
	unsigned int DEC;

//input
	INT32 MIXS[16];	//MIXS, 24 bit signed
	INT16 EXTS[2];	//External inputs (CDDA)	16 bit signed

//output
	INT16 EFREG[16];	//EFREG, 16 bit signed
	
	bool Stopped;
	int LastStep;
#ifdef DYNDSP
	INT32 ACC;	//26 bit
	INT32 SHIFTED;	//24 bit
	INT32 X;	//24 bit
	INT32 Y;	//13 bit
	INT32 B;	//26 bit
	INT32 INPUTS;	//24 bit
	INT32 MEMVAL;
	INT32 FRC_REG;	//13 bit
	INT32 Y_REG;		//24 bit
	UINT32 ADDR;
	UINT32 ADRS_REG;	//13 bit

	void (*DoSteps)();
#endif

	// Host-only pre-decoded MPRO microcode (not serialized in save states)
	_SCSPDSPDecodedStep Decoded[128];
	bool DecodedValid;
};

void SCSPDSP_Init(_SCSPDSP *DSP);
void SCSPDSP_Decode(_SCSPDSP *DSP);
void SCSPDSP_SetSample(_SCSPDSP *DSP,INT32 sample,int SEL,int MXL);
void SCSPDSP_Step(_SCSPDSP *DSP);
void SCSPDSP_Start(_SCSPDSP *DSP);




#endif	// INCLUDED_SCSPDSP_H