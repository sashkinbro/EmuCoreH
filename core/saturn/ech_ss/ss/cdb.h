/******************************************************************************/
/* Mednafen Sega Saturn Emulation Module                                      */
/******************************************************************************/
/* cdb.h:
**  Copyright (C) 2015-2017 Mednafen Team
**
** This program is free software; you can redistribute it and/or
** modify it under the terms of the GNU General Public License
** as published by the Free Software Foundation; either version 2
** of the License, or (at your option) any later version.
**
** This program is distributed in the hope that it will be useful,
** but WITHOUT ANY WARRANTY; without even the implied warranty of
** MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
** GNU General Public License for more details.
**
** You should have received a copy of the GNU General Public License
** along with this program; if not, write to the Free Software Foundation, Inc.,
** 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
*/

#ifndef __ECH_SS_CDB_H
#define __ECH_SS_CDB_H

class CDIF;


void CDB_Init(void) ECH_COLD;
void CDB_Kill(void) ECH_COLD;
void CDB_StateAction(StateMem* sm, const unsigned load, const bool data_only) ECH_COLD;

void CDB_SetDisc(bool tray_open, CDIF *cdif) ECH_COLD;

void CDB_Write_DBM(uint32 offset, uint16 DB, uint16 mask) ECH_HOT;
uint16 CDB_Read(uint32 offset) ECH_HOT;
const uint16* CDB_GetHIRQPointer(void);	// Only CDB_Update() and CDB_Write_DBM() change it, reading does nothing else.

void CDB_Reset(bool powering_up) ECH_COLD;

sscpu_timestamp_t CDB_Update(sscpu_timestamp_t timestamp);
void CDB_ResetTS(void);

void CDB_GetCDDA(uint16* outbuf);	// writes to outbuf[0] and outbuf[1]


void CDB_SetClockRatio(uint32 ratio);
void CDB_ResetCD(void);
void CDB_SetCDActive(bool active);

enum
{
 CDB_GSREG_HIRQ = 0,
 CDB_GSREG_HIRQ_MASK,

 CDB_GSREG_CDATA0,
 CDB_GSREG_CDATA1,
 CDB_GSREG_CDATA2,
 CDB_GSREG_CDATA3,

 CDB_GSREG_RESULT0,
 CDB_GSREG_RESULT1,
 CDB_GSREG_RESULT2,
 CDB_GSREG_RESULT3
};

uint32 CDB_GetRegister(const unsigned id, char* const special, const uint32 special_len) ECH_COLD;
void CDB_SetRegister(const unsigned id, const uint32 value) ECH_COLD;


#endif
