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
 * SCSPDSP.cpp
 * 
 * SCSP DSP emulation.
 */
 
#include "Supermodel.h"
#include "SCSPDSP.h"
//#include <assert.h>
#define assert(x)	;	// disable assert() for releases
//#include <memory.h>
//#include <stdio.h>
//#include <malloc.h>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include "SCSPDSPJit.h"

#pragma warning(disable:4311)

#define DYNBUF	0x10000

//this doesn't work at all
//#define USEFLOATPACK

//the PACK func in asm plus mov [esi],ax
unsigned char PackFunc[]={0x8B,0xD8,0xA9,0x00,0x00,0x80,0x00,0x75,0x02,0xF7,0xD3,0xF7,0xD3,0x0F,0xBD,0xCB,
						  0xF7,0xD9,0xC1,0xE0,0x08,0x83,0xC1,0x16,0xD3,0xE0,0xC1,0xF8,0x13,0xC1,0xE1,0x0B,
						  0x25,0xFF,0x87,0x00,0x00,0x0B,0xC1,0x66,0x89,0x06};
unsigned char UnpackFunc[]={0x8B,0xD8,0x8B,0xC8,0x81,0xE3,0x00,0x80,0x00,0x00,0x25,0xFF,0x07,
							0x00,0x00,0xC1,0xE9,0x0B,0xC1,0xE0,0x0B,0xC1,0xE3,0x08,0x83,0xE1,0x0F,0x0B,0xC3,
							0xD1,0xEB,0x81,0xF3,0x00,0x00,0x40,0x00,0x0B,0xC3,0x83,0xC1,0x08,0xC1,0xE0,0x08,
							0xD3,0xF8};
//#if 0
//unsigned short inline PACK(signed int val)
//{
///*	signed int v1=val;
//	int n=0;
//	while(((v1>>22)&1) == ((v1>>23)&1))
//	{
//		v1<<=1;
//		++n;
//	}
//	v1<<=8;
//	v1>>=11+8;
//	v1=(v1&(~0x7800))|(n<<11);
//	return v1;
//*/
//#ifdef USEFLOATPACK
//	unsigned short f;
//	__asm
//	{
//		mov eax,val
//		mov ebx,eax
//		test eax,0x00800000
//		jne negval
//		not ebx
//negval:	not ebx
//		bsr ecx,ebx
//		neg ecx
//		shl eax,8
//		add ecx,22
//		shl eax,cl
//		sar eax,8+11
//		shl ecx,11
//		and eax,~0x7800
//		or eax,ecx
//		mov f,ax
//	}
//	return f;
//#else
//
//	//cut to 16 bits
//	unsigned int f=((unsigned int ) val)>>8;
//	return f;
//#endif
//}
//
//signed int inline UNPACK(unsigned short val)
//{
///*	if(val)
//		int a=1;
//	unsigned int mant=val&0x7ff;
//	unsigned int exp=(val>>11)&0xf;
//	unsigned int sign=(val>>15)&1;
//	signed int r=0;
//	r|=mant<<11;
//	r|=sign<<23;
//	r|=(sign^1)<<22;
//
//	//signed int r=val<<8;
//	//if(r&0x00800000)
//	//	r|=0xFF000000;
//	r<<=8;
//	r>>=8+exp;
//	return r;
//*/
//#ifdef USEFLOATPACK
//	signed int r;
//	__asm
//	{
//		xor eax,eax
//		mov ax,val
//		mov ebx,eax
//		mov ecx,eax
//		and ebx,0x8000
//		and eax,0x07ff
//		shr ecx,11
//		shl eax,11
//		shl ebx,8
//		and ecx,0xF
//		or eax,ebx
//		shr ebx,1
//		xor ebx,0x00400000
//		or eax,ebx
//		add ecx,8
//		shl eax,8
//		sar eax,cl
//		mov r,eax
//	}
//#else
//	//unpack 16->24
//	signed int r=val<<8;
//	r<<=8;
//	r>>=8;
//#endif
//	return r;
//}
//#else

static inline UINT16 PACK(INT32 val)
{
	UINT32 temp;
	int sign, exponent;

	sign = (val >> 23) & 0x1;
	temp = (val ^ (val << 1)) & 0xFFFFFF;
	exponent = __builtin_clz(temp | 0x800u) - 8;
	if (exponent < 12)
		val = (val << exponent) & 0x3FFFFF;
	else
		val <<= 11;
	val >>= 11;
	val &= 0x7FF;
	val |= sign << 15;
	val |= exponent << 11;

	return (UINT16)val;
}

static inline INT32 UNPACK(UINT16 val)
{
	int sign, exponent, mantissa;
	INT32 uval;

	sign = (val >> 15) & 0x1;
	exponent = (val >> 11) & 0xF;
	mantissa = val & 0x7FF;
	uval = mantissa << 11;
	if (exponent > 11)
	{
		exponent = 11;
		uval |= sign << 22;
	}
	else
	{
		uval |= (sign ^ 1) << 22;
	}
	uval |= sign << 23;
	uval <<= 8;
	uval >>= 8;
	uval >>= exponent;

	return uval;
}
//#endif

void SCSPDSP_Init(_SCSPDSP *DSP)
{
	memset(DSP, 0, sizeof(_SCSPDSP));
	DSP->RBL = (8 * 1024); // Initial RBL is 0
	DSP->Stopped = 1;
	DSP->DecodedValid = false;
}

void SCSPDSP_Decode(_SCSPDSP *DSP)
{
	for (int step = 0; step < DSP->LastStep; ++step)
	{
		const UINT16 *IPtr = DSP->MPRO + step * 4;
		_SCSPDSPDecodedStep &ds = DSP->Decoded[step];
		ds.tra = (IPtr[0] >> 8) & 0x7F;
		ds.twa = (IPtr[0] >> 0) & 0x7F;
		ds.ysel = (IPtr[1] >> 13) & 0x03;
		ds.ira = (IPtr[1] >> 6) & 0x3F;
		ds.iwa = (IPtr[1] >> 0) & 0x1F;
		ds.ewa = (IPtr[2] >> 8) & 0x0F;
		ds.shift = (IPtr[2] >> 4) & 0x03;
		ds.coef = (IPtr[3] >> 9) & 0x3F;
		ds.masa = (IPtr[3] >> 2) & 0x1F;

		UINT16 flags = 0;
		if ((IPtr[0] >> 7) & 1) flags |= SCSPDSP_F_TWT;
		if ((IPtr[1] >> 15) & 1) flags |= SCSPDSP_F_XSEL;
		if ((IPtr[1] >> 5) & 1) flags |= SCSPDSP_F_IWT;
		if ((IPtr[2] >> 15) & 1) flags |= SCSPDSP_F_TABLE;
		if ((IPtr[2] >> 14) & 1) flags |= SCSPDSP_F_MWT;
		if ((IPtr[2] >> 13) & 1) flags |= SCSPDSP_F_MRD;
		if ((IPtr[2] >> 12) & 1) flags |= SCSPDSP_F_EWT;
		if ((IPtr[2] >> 7) & 1) flags |= SCSPDSP_F_ADRL;
		if ((IPtr[2] >> 6) & 1) flags |= SCSPDSP_F_FRCL;
		if ((IPtr[2] >> 3) & 1) flags |= SCSPDSP_F_YRL;
		if ((IPtr[2] >> 2) & 1) flags |= SCSPDSP_F_NEGB;
		if ((IPtr[2] >> 1) & 1) flags |= SCSPDSP_F_ZERO;
		if ((IPtr[2] >> 0) & 1) flags |= SCSPDSP_F_BSEL;
		if ((IPtr[3] >> 15) & 1) flags |= SCSPDSP_F_NOFL;
		if ((IPtr[3] >> 1) & 1) flags |= SCSPDSP_F_ADREB;
		if ((IPtr[3] >> 0) & 1) flags |= SCSPDSP_F_NXADR;
		ds.flags = flags;
	}
	DSP->DecodedValid = true;
#if defined(__aarch64__)
	dspjit::Invalidate(DSP);
#endif
}

//#ifndef DYNDSP
void SCSPDSP_Step(_SCSPDSP *DSP)
{
	INT32 ACC = 0;    //26 bit
	INT32 SHIFTED = 0;    //24 bit
	INT32 X = 0;  //24 bit
	INT32 Y = 0;  //13 bit
	INT32 B = 0;  //26 bit
	INT32 INPUTS = 0; //24 bit
	INT32 MEMVAL = 0;
	INT32 FRC_REG = 0;    //13 bit
	INT32 Y_REG = 0;      //24 bit
	UINT32 ADDR = 0;
	UINT32 ADRS_REG = 0;  //13 bit
	int step;

	if (DSP->Stopped)
		return;

	if (__builtin_expect(!DSP->DecodedValid, 0))
		SCSPDSP_Decode(DSP);

#if defined(__aarch64__)
	if (__builtin_expect(dspjit::Run(DSP), 1))
		return;
#endif

	memset(DSP->EFREG, 0, 2 * 16);
	for (step = 0; step </*128*/DSP->LastStep; ++step)
	{
		const _SCSPDSPDecodedStep &ds = DSP->Decoded[step];
		const UINT32 flags = ds.flags;
		const UINT32 IRA = ds.ira;
		const UINT32 SHIFT = ds.shift;

		INT64 v;

		//INPUTS RW
		if (IRA >= 0x32)
			return;
		if ((flags & (SCSPDSP_F_XSEL | SCSPDSP_F_YRL)) || ((flags & SCSPDSP_F_ADRL) && SHIFT != 3))
		{
			if (IRA <= 0x1f)
				INPUTS = DSP->MEMS[IRA];
			else if (IRA <= 0x2F)
				INPUTS = DSP->MIXS[IRA - 0x20] << 4;  //MIXS is 20 bit
			else
				INPUTS = DSP->EXTS[IRA - 0x30] << 8;  //EXTS is 16 bit

			INPUTS <<= 8;
			INPUTS >>= 8;
		}

		if (flags & SCSPDSP_F_IWT)
		{
			const UINT32 IWA = ds.iwa;
			DSP->MEMS[IWA] = MEMVAL;  //MEMVAL was selected in previous MRD
			if (IRA == IWA)
				INPUTS = MEMVAL;
		}

		//Operand sel
		//B
		if (!(flags & SCSPDSP_F_ZERO))
		{
			if (flags & SCSPDSP_F_BSEL)
				B = ACC;
			else
			{
				B = DSP->TEMP[(ds.tra + DSP->DEC) & 0x7F];
				B <<= 8;
				B >>= 8;
			}
			if (flags & SCSPDSP_F_NEGB)
				B = 0 - B;
		}
		else
			B = 0;

		//X
		if (flags & SCSPDSP_F_XSEL)
			X = INPUTS;
		else
		{
			X = DSP->TEMP[(ds.tra + DSP->DEC) & 0x7F];
			X <<= 8;
			X >>= 8;
		}

		//Y
		switch (ds.ysel)
		{
		case 0:
			Y = FRC_REG;
			break;
		case 1:
			Y = DSP->COEF[ds.coef] >> 3;   //COEF is 16 bits
			break;
		case 2:
			Y = (Y_REG >> 11) & 0x1FFF;
			break;
		default:
			Y = (Y_REG >> 4) & 0x0FFF;
			break;
		}

		if (flags & SCSPDSP_F_YRL)
			Y_REG = INPUTS;

		//Shifter
		if (SHIFT == 0)
		{
			SHIFTED = ACC;
			if (SHIFTED > 0x007FFFFF)
				SHIFTED = 0x007FFFFF;
			if (SHIFTED < (-0x00800000))
				SHIFTED = -0x00800000;
		}
		else if (SHIFT == 1)
		{
			SHIFTED = ACC * 2;
			if (SHIFTED > 0x007FFFFF)
				SHIFTED = 0x007FFFFF;
			if (SHIFTED < (-0x00800000))
				SHIFTED = -0x00800000;
		}
		else if (SHIFT == 2)
		{
			SHIFTED = ACC * 2;
			SHIFTED <<= 8;
			SHIFTED >>= 8;
		}
		else
		{
			SHIFTED = ACC;
			SHIFTED <<= 8;
			SHIFTED >>= 8;
		}

		//ACCUM
		Y <<= 19;
		Y >>= 19;

		v = (((INT64)X*(INT64)Y) >> 12);
		ACC = (int)v + B;

		if (flags & SCSPDSP_F_TWT)
			DSP->TEMP[(ds.twa + DSP->DEC) & 0x7F] = SHIFTED;

		if (flags & SCSPDSP_F_FRCL)
		{
			if (SHIFT == 3)
				FRC_REG = SHIFTED & 0x0FFF;
			else
				FRC_REG = (SHIFTED >> 11) & 0x1FFF;
		}

		if ((step & 1) && (flags & (SCSPDSP_F_MRD | SCSPDSP_F_MWT)))
		{
			ADDR = DSP->MADRS[ds.masa];
			if (!(flags & SCSPDSP_F_TABLE))
				ADDR += DSP->DEC;
			if (flags & SCSPDSP_F_ADREB)
				ADDR += ADRS_REG & 0x0FFF;
			if (flags & SCSPDSP_F_NXADR)
				ADDR++;
			if (!(flags & SCSPDSP_F_TABLE))
				ADDR &= DSP->RBL - 1;
			else
				ADDR &= 0xFFFF;
			ADDR += DSP->RBP << 12;
			if (ADDR > 0x7ffff) ADDR = 0;
			if (flags & SCSPDSP_F_MRD) //memory only allowed on odd? DoA inserts NOPs on even
			{
				if (flags & SCSPDSP_F_NOFL)
					MEMVAL = DSP->SCSPRAM[ADDR] << 8;
				else
					MEMVAL = UNPACK(DSP->SCSPRAM[ADDR]);
			}
			if (flags & SCSPDSP_F_MWT)
			{
				if (flags & SCSPDSP_F_NOFL)
					DSP->SCSPRAM[ADDR] = SHIFTED >> 8;
				else
					DSP->SCSPRAM[ADDR] = PACK(SHIFTED);
			}
		}

		if (flags & SCSPDSP_F_ADRL)
		{
			if (SHIFT == 3)
				ADRS_REG = (SHIFTED >> 12) & 0xFFF;
			else
				ADRS_REG = (INPUTS >> 16);
		}

		if (flags & SCSPDSP_F_EWT)
			DSP->EFREG[ds.ewa] += SHIFTED >> 8;

	}
	--DSP->DEC;
	memset(DSP->MIXS, 0, 4 * 16);
}

void SCSPDSP_SetSample(_SCSPDSP *DSP, INT32 sample, int SEL, int MXL)
{
	//DSP->MIXS[SEL]+=sample<<(MXL+1)/*7*/;
	DSP->MIXS[SEL] += sample;
	//	if(MXL)
	//		int a=1;
}

void SCSPDSP_Start(_SCSPDSP *DSP)
{
	int i;
	DSP->Stopped = 0;
	for (i = 127; i >= 0; --i)
	{
		UINT16 *IPtr = DSP->MPRO + i * 4;

		if (IPtr[0] != 0 || IPtr[1] != 0 || IPtr[2] != 0 || IPtr[3] != 0)
			break;
	}
	DSP->LastStep = i + 1;
	SCSPDSP_Decode(DSP);

#ifdef DYNDSP
	SCSPDSP_Recompile(DSP);
#endif
}