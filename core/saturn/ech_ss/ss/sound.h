/******************************************************************************/
/* Mednafen Sega Saturn Emulation Module                                      */
/******************************************************************************/
/* sound.h:
**  Copyright (C) 2015-2016 Mednafen Team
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

#ifndef __ECH_SS_SOUND_H
#define __ECH_SS_SOUND_H

#include <stdint.h>

#include "../state.h"
#include "ss.h"
#include "scu.h"

extern int16_t IBuffer[1024][2];

void SOUND_Init(void) ECH_COLD;
void SOUND_Reset(bool powering_up) ECH_COLD;
void SOUND_Kill(void) ECH_COLD;

void SOUND_Set68KActive(bool active);
void SOUND_Reset68K(void);

void SOUND_SetClockRatio(uint32 ratio); // Ratio between SH-2 clock and 68K clock (sound clock / 2)
sscpu_timestamp_t SOUND_Update(sscpu_timestamp_t timestamp);

// The sound does not have to be made every 128 cycles as long as nobody can tell the difference: it waits, and everything that
// looks at it, changes it or gives it something calls SOUND_CatchUp() first.
enum : sscpu_timestamp_t { SOUND_WAIT = 32 * 128 };
struct SoundWait
{
 sscpu_timestamp_t from, to;	// the first and the last time SOUND_Update() has not been called
 bool some;
};
extern SoundWait SOUND_Waiting;

sscpu_timestamp_t SOUND_Event(sscpu_timestamp_t timestamp);

static INLINE void SOUND_CatchUp(void)
{
 QuietNow();
 if(ECH_UNLIKELY(SOUND_Waiting.some))
 {
  SOUND_Waiting.some = false;
  SOUND_Update(SOUND_Waiting.to);
 }
}

// From this time on, it may not wait any longer. next: when it is due
static INLINE sscpu_timestamp_t SOUND_WaitEnd(const sscpu_timestamp_t next)
{
 return SCU_SoundUnheard() ? (SOUND_Waiting.some ? SOUND_Waiting.from : next) + SOUND_WAIT : next;
}

static INLINE void SOUND_Passed(const sscpu_timestamp_t first, const sscpu_timestamp_t last)
{
 if(!SOUND_Waiting.some)
  SOUND_Waiting.from = first;
 SOUND_Waiting.some = true;
 SOUND_Waiting.to = last;
}
void SOUND_ResetTS(void);
int32 SOUND_FlushOutput(void);
void SOUND_StateAction(StateMem *sm, const unsigned load, const bool data_only);

uint16 SOUND_Read16(uint32 A);
void SOUND_Write8(uint32 A, uint8 V);
void SOUND_Write16(uint32 A, uint16 V);

uint8 SOUND_PeekRAM(uint32 A);
void SOUND_PokeRAM(uint32 A, uint8 V);

uint32 SOUND_GetSCSPRegister(const unsigned id, char* const special, const uint32 special_len) ECH_COLD;
void SOUND_SetSCSPRegister(const unsigned id, const uint32 value) ECH_COLD;

#endif
