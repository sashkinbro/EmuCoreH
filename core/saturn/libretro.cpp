#include <stdarg.h>
#include "ech_ss/git.h"
#include "ech_ss/mempatcher.h"
#include "ech_ss/git.h"
#include "ech_ss/general.h"
#include <compat/msvc.h>
#ifdef NEED_DEINTERLACER
#include "ech_ss/video/Deinterlacer.h"
#endif
#include "libretro.h"
#include <rthreads/rthreads.h>
#include <string/stdstring.h>
#include "libretro_cbs.h"
#include "libretro_core_options.h"
#include "libretro_settings.h"
#include "input.h"
#include "disc.h"
#include "save_writer.h"

#include "ech_ss/settings.h"
#include "ech_ss/cdrom/cdromif.h"
#include "ech_ss/FileStream.h"
#include "ech_ss/MemoryStream.h"
#include "ech_ss/hash/sha256.h"
#include "ech_ss/hash/md5.h"
#include "ech_ss/ss/ss.h"

/* Forward declarations */
void ECH_LoadGameCheats(void *override_ptr);
void ECH_FlushGameCheats(int nosave);

static INLINE bool DBG_NeedCPUHooks(void) { return false; } // <-- replaces debug.inc

#include <ctype.h>
#include <time.h>

#include <algorithm>
#include <bitset>
#include <string>
#include <vector>

struct retro_perf_callback perf_cb;
retro_get_cpu_features_t perf_get_cpu_features_cb = NULL;
retro_log_printf_t log_cb;
static retro_audio_sample_t audio_cb;
static retro_audio_sample_batch_t audio_batch_cb;
static retro_input_poll_t input_poll_cb;
static retro_input_state_t input_state_cb;
static retro_environment_t environ_cb;


void ECH_DispMessage(const char *format, ...)
{
   va_list ap;
   struct retro_message msg;
   const char *strc = NULL;
   char *str        = (char*)malloc(4096 * sizeof(char));

   va_start(ap,format);

   vsnprintf(str, 4096, format, ap);
   va_end(ap);
   strc       = str;

   msg.frames = 180;
   msg.msg    = strc;

   environ_cb(RETRO_ENVIRONMENT_SET_MESSAGE, &msg);
   free(str);
}

#define ECH_SS_CORE_NAME                   "ECH-SS"
#define ECH_SS_CORE_VERSION                "v1.22.2"
#define ECH_SS_CORE_VERSION_NUMERIC        0x00102202
#define ECH_SS_CORE_EXTENSIONS             "cue|ccd|chd|toc|m3u"
#define ECH_SS_CORE_TIMING_FPS             59.82
#define ECH_SS_CORE_GEOMETRY_BASE_W        320
#define ECH_SS_CORE_GEOMETRY_BASE_H        240
#define ECH_SS_CORE_GEOMETRY_MAX_W         704
#define ECH_SS_CORE_GEOMETRY_MAX_H         576
#define ECH_SS_CORE_GEOMETRY_ASPECT_RATIO  (4.0 / 3.0)
#define FB_WIDTH                             ECH_SS_CORE_GEOMETRY_MAX_W

static unsigned frame_count = 0;
static unsigned internal_frame_count = 0;
static bool failed_init = false;
static size_t serialize_size = 0;
static char boot_error_message[512];

static void SetBootError(const char* message)
{
   snprintf(boot_error_message, sizeof(boot_error_message), "%s", message ? message : "");
}

extern "C" RETRO_API const char* saturn_boot_error(void)
{
   return boot_error_message;
}
static unsigned image_offset = 0;
static unsigned image_crop = 0;

static unsigned h_mask = 0;
static unsigned first_sl = 0;
static unsigned last_sl = 239;
static unsigned first_sl_pal = 0;
static unsigned last_sl_pal = 287;
static bool is_pal = false;

// Sets how often (in number of output frames/retro_run invocations)
// the internal framerace counter should be updated if
// display_internal_framerate is true.
#define INTERNAL_FPS_SAMPLE_PERIOD 32

static char retro_cd_base_directory[4096];
static char retro_cd_path[4096];
extern "C" char retro_cd_base_name[4096];
extern "C" char retro_save_directory[4096];
extern "C" char retro_base_directory[4096];
#ifdef _WIN32
static char retro_slash = '\\';
#else
static char retro_slash = '/';
#endif

static bool libretro_supports_option_categories = false;
static bool libretro_supports_bitmasks = false;

extern ECHGI EmulatedSS;
ECHGI *ECHGameInfo = NULL;

#include "../MemoryStream.h"

#include "ech_ss/ss/ss.h"
#include "ech_ss/ss/sound.h"
#include "ech_ss/ss/scsp.h"
#include "ech_ss/ss/smpc.h"
#include "ech_ss/ss/cdb.h"
#include "ech_ss/ss/vdp1.h"
#include "ech_ss/ss/vdp2.h"
#include "ech_ss/ss/scu.h"
#include "ech_ss/ss/cart.h"
#include "ech_ss/ss/db.h"


static sscpu_timestamp_t MidSync(const sscpu_timestamp_t timestamp);

static bool NeedEmuICache;
static const uint8 BRAM_Init_Data[0x10] = { 0x42, 0x61, 0x63, 0x6b, 0x55, 0x70, 0x52, 0x61, 0x6d, 0x20, 0x46, 0x6f, 0x72, 0x6d, 0x61, 0x74 };

static void SaveBackupRAM(void);
static void LoadBackupRAM(void);
static void SaveCartNV(void);
static void LoadCartNV(void);
static void SaveRTC(void);
static void LoadRTC(void);

static ECH_COLD void BackupBackupRAM(void);
static ECH_COLD void BackupCartNV(void);


#include "ech_ss/ss/sh7095.h"

static uint8 SCU_MSH2VectorFetch(void);
static uint8 SCU_SSH2VectorFetch(void);

static void CheckEventsByMemTS(void);

SH7095 CPU[2]{ {"SH2-M", SS_EVENT_SH2_M_DMA, SCU_MSH2VectorFetch}, {"SH2-S", SS_EVENT_SH2_S_DMA, SCU_SSH2VectorFetch}};
static uint16 BIOSROM[524288 / sizeof(uint16)];
#define WORKRAM_BANK_SIZE_BYTES (1024*1024)
static uint8 WorkRAM[2*WORKRAM_BANK_SIZE_BYTES]; // unified 2MB work ram for linear access.
// Effectively 32-bit in reality, but 16-bit here because of CPU interpreter design(regarding fastmap).
static uint16* WorkRAML = (uint16*)(WorkRAM + (WORKRAM_BANK_SIZE_BYTES*0));
static uint16* WorkRAMH = (uint16*)(WorkRAM + (WORKRAM_BANK_SIZE_BYTES*1));

// High work RAM byte range holding the instructions of a virtualized SH-2 idle loop (see SH7095::IdleRecord()).
class SH7095;
static SH7095* IdleWatchOwner = NULL;
static uint32 IdleWatch[2] = { ~0U, 0 };		// in one place for the recompiled code
#define IdleWatchLo IdleWatch[0]
#define IdleWatchLen IdleWatch[1]
static void IdleWatchHit(void);
// Which 16 bytes of the low and the high work RAM the recompiler has made code from. Whoever writes there has to tell it.
static uint8 CodeMark[2][WORKRAM_BANK_SIZE_BYTES >> 4];
static void SH2_CodeWritten(void);
static bool MemoryReplaced = true;	// by a saved state, or by the start of a game
static void SH2_CodeWritten(unsigned bank, uint32 offs);
#define CODE_WRITTEN(bank, offs) { if(ECH_UNLIKELY(CodeMark[bank][(offs) >> 4])) SH2_CodeWritten(bank, offs); }
#define IDLE_WATCH_WRAMH(offs) { CODE_WRITTEN(1, offs) if(ECH_UNLIKELY((uint32)((offs) - IdleWatchLo + 4) < IdleWatchLen + 4)) IdleWatchHit(); }
static uint8 BackupRAM[32768];
static bool BackupRAM_Dirty;
static int64 BackupRAM_SaveDelay;
static int64 CartNV_SaveDelay;
static SaveWriter save_writer;

#define SH7095_EXT_MAP_GRAN_BITS 16
static uintptr_t SH7095_FastMap[1U << (32 - SH7095_EXT_MAP_GRAN_BITS)];

int32 SH7095_mem_timestamp;
uint32 SH7095_BusLock;
static uint32 SH7095_DB;

#include "ech_ss/ss/scu.inc"

static sha256_digest BIOS_SHA256;   // SHA-256 hash of the currently-loaded BIOS; used for save state sanity checks.
static std::bitset<1U << (27 - SH7095_EXT_MAP_GRAN_BITS)> FMIsWriteable;

template<typename T>
static void INLINE SH7095_BusWrite(uint32 A, T V, const bool BurstHax, int32* SH2DMAHax);

template<typename T>
static T INLINE SH7095_BusRead(uint32 A, const bool BurstHax, int32* SH2DMAHax);

/*
 SH-2 external bus address map:
  CS0: 0x00000000...0x01FFFFFF (16-bit)
   0x00000000...0x000FFFFF: BIOS ROM (R)
   0x00100000...0x0017FFFF: SMPC (R/W; 8-bit mapped as 16-bit)
   0x00180000...0x001FFFFF: Backup RAM(32KiB) (R/W; 8-bit mapped as 16-bit)
   0x00200000...0x003FFFFF: Low RAM(1MiB) (R/W)
   0x01000000...0x017FFFFF: Slave FRT Input Capture Trigger (W)
   0x01800000...0x01FFFFFF: Master FRT Input Capture Trigger (W)

  CS1: 0x02000000...0x03FFFFFF (SCU managed)
   0x02000000...0x03FFFFFF: A-bus CS0 (R/W)

  CS2: 0x04000000...0x05FFFFFF (SCU managed)
   0x04000000...0x04FFFFFF: A-bus CS1 (R/W)
   0x05000000...0x057FFFFF: A-bus Dummy
   0x05800000...0x058FFFFF: A-bus CS2 (R/W)
   0x05A00000...0x05AFFFFF: SCSP RAM (R/W)
   0x05B00000...0x05BFFFFF: SCSP Registers (R/W)
   0x05C00000...0x05C7FFFF: VDP1 VRAM (R/W)
   0x05C80000...0x05CFFFFF: VDP1 FB RAM (R/W; swappable between two framebuffers, but may be temporarily unreadable at swap time)
   0x05D00000...0x05D7FFFF: VDP1 Registers (R/W)
   0x05E00000...0x05EFFFFF: VDP2 VRAM (R/W)
   0x05F00000...0x05F7FFFF: VDP2 CRAM (R/W; 8-bit writes are illegal)
   0x05F80000...0x05FBFFFF: VDP2 Registers (R/W; 8-bit writes are illegal)
   0x05FE0000...0x05FEFFFF: SCU Registers (R/W)
   0x05FF0000...0x05FFFFFF: SCU Debug/Test Registers (R/W)

  CS3: 0x06000000...0x07FFFFFF
   0x06000000...0x07FFFFFF: High RAM/SDRAM(1MiB) (R/W)
*/
//
// Never add anything to SH7095_mem_timestamp when DMAHax is true.
//
// When BurstHax is true and we're accessing high work RAM, don't add anything.
//
template<typename T, bool IsWrite>
static INLINE void BusRW_DB_CS0(const uint32 A, uint32& DB, const bool BurstHax, int32* SH2DMAHax)
{
 //
 // Low(and kinda slow) work RAM
 //
 if(A >= 0x00200000 && A <= 0x003FFFFF)
 {
  if(IsWrite)
   CODE_WRITTEN(0, A & 0xFFFFF);

  if(IsWrite)
   ne16_wbo_be<T>(WorkRAML, A & 0xFFFFF, DB >> (((A & 1) ^ (2 - sizeof(T))) << 3));
  else
   DB = (DB & 0xFFFF0000) | ne16_rbo_be<uint16>(WorkRAML, A & 0xFFFFE);

  if(!SH2DMAHax)
   SH7095_mem_timestamp += 7;
  else
   *SH2DMAHax -= 7;

  return;
 }

 //
 // BIOS ROM
 //
 if(A >= 0x00000000 && A <= 0x000FFFFF)
 {
  if(!SH2DMAHax)
   SH7095_mem_timestamp += 8;
  else
   *SH2DMAHax -= 8;

  if(!IsWrite)
   DB = (DB & 0xFFFF0000) | ne16_rbo_be<uint16>(BIOSROM, A & 0x7FFFE);

  return;
 }

 //
 // SMPC
 //
 if(A >= 0x00100000 && A <= 0x0017FFFF)
 {
  const uint32 SMPC_A = (A & 0x7F) >> 1;

  if(!SH2DMAHax)
  {
   // SH7095_mem_timestamp += 2;
   CheckEventsByMemTS();
  }

  if(IsWrite)
  {
   if(sizeof(T) == 2 || (A & 1))
    SMPC_Write(SH7095_mem_timestamp, SMPC_A, DB);
  }
  else
   DB = (DB & 0xFFFF0000) | 0xFF00 | SMPC_Read(SH7095_mem_timestamp, SMPC_A);

  return;
 }

 //
 // Backup RAM
 //
 if(A >= 0x00180000 && A <= 0x001FFFFF)
 {
  if(!SH2DMAHax)
   SH7095_mem_timestamp += 8;
  else
   *SH2DMAHax -= 8;

  if(IsWrite)
  {
   if(sizeof(T) != 1 || (A & 1))
   {
    BackupRAM[(A >> 1) & 0x7FFF] = DB;
    BackupRAM_Dirty = true;
   }
  }
  else
   DB = (DB & 0xFFFF0000) | 0xFF00 | BackupRAM[(A >> 1) & 0x7FFF];

  return;
 }

 //
 // FRT trigger region
 //
 if(A >= 0x01000000 && A <= 0x01FFFFFF)
 {
  if(!SH2DMAHax)
   SH7095_mem_timestamp += 8;
  else
   *SH2DMAHax -= 8;

  if(IsWrite)
  {
   if(sizeof(T) != 1)
   {
    const unsigned c = ((A >> 23) & 1) ^ 1;

    if(!c || SMPC_IsSlaveOn())
    {
     CPU[c].SetFTI(true);
     CPU[c].SetFTI(false);
    }
   }
  }
  return;
 }

 //
 //
 //
 if(!SH2DMAHax)
  SH7095_mem_timestamp += 4;
 else
  *SH2DMAHax -= 4;

 if(IsWrite)
  SS_DBG(SS_DBG_WARNING, "[SH2 BUS] Unknown %zu-byte write of 0x%08x to 0x%08x\n", sizeof(T), DB >> (((A & 1) ^ (2 - sizeof(T))) << 3), A);
 else
  SS_DBG(SS_DBG_WARNING, "[SH2 BUS] Unknown %zu-byte read from 0x%08x\n", sizeof(T), A);
}

template<typename T, bool IsWrite>
static INLINE void BusRW_DB_CS123(const uint32 A, uint32& DB, const bool BurstHax, int32* SH2DMAHax)
{
 //
 // CS3: High work RAM/SDRAM, 0x06000000 ... 0x07FFFFFF
 //
 if(A >= 0x06000000)
 {
  if(IsWrite)
   IDLE_WATCH_WRAMH(A & 0xFFFFF);

  if(!IsWrite || sizeof(T) == 4)
   ne16_rwbo_be<uint32, IsWrite>(WorkRAMH, A & 0xFFFFC, &DB);
  else
   ne16_wbo_be<T>(WorkRAMH, A & 0xFFFFF, DB >> (((A & 3) ^ (4 - sizeof(T))) << 3));

  if(!BurstHax)
  {
   if(!SH2DMAHax)
   {
    if(IsWrite)
    {
     SH7095_mem_timestamp = (SH7095_mem_timestamp + 4) &~ 3;
    }
    else
    {
     SH7095_mem_timestamp += 7;
    }
   }
   else
    *SH2DMAHax -= IsWrite ? 3 : 6;
  }
  return;
 }

 //
 // CS1 and CS2: SCU
 //
 if(!IsWrite)
  DB = 0;

 SCU_FromSH2_BusRW_DB<T, IsWrite>(A, &DB, SH2DMAHax);
}

template<typename T>
static void INLINE SH7095_BusWrite(uint32 A, T V, const bool BurstHax, int32* SH2DMAHax)
{
 uint32 DB = SH7095_DB;

 if(A < 0x02000000)  // CS0, configured as 16-bit
 {
  if(sizeof(T) == 4)
  {
   // TODO/FIXME: Don't allow DMA transfers to occur between the two 16-bit accesses.
   //if(!SH2DMAHax)
   // SH7095_BusLock++;

   DB = (DB & 0xFFFF0000) | (V >> 16);
   BusRW_DB_CS0<uint16, true>(A, DB, BurstHax, SH2DMAHax);

   DB = (DB & 0xFFFF0000) | (uint16)V;
   BusRW_DB_CS0<uint16, true>(A | 2, DB, BurstHax, SH2DMAHax);

   //if(!SH2DMAHax)
   // SH7095_BusLock--;
  }
  else
  {
   const uint32 shift = ((A & 1) ^ (2 - sizeof(T))) << 3;
   const uint32 mask = (0xFFFF >> ((2 - sizeof(T)) * 8)) << shift;

   DB = (DB & ~mask) | (V << shift);
   BusRW_DB_CS0<T, true>(A, DB, BurstHax, SH2DMAHax);
  }
 }
 else // CS1, CS2, CS3; 32-bit
 {
  const uint32 shift = ((A & 3) ^ (4 - sizeof(T))) << 3;
  const uint32 mask = (0xFFFFFFFF >> ((4 - sizeof(T)) * 8)) << shift;

  DB = (DB & ~mask) | (V << shift); // //ne32_wbo_be<T>(&DB, A & 0x3, V);
  BusRW_DB_CS123<T, true>(A, DB, BurstHax, SH2DMAHax);
 }

 SH7095_DB = DB;
}

template<typename T>
static T INLINE SH7095_BusRead(uint32 A, const bool BurstHax, int32* SH2DMAHax)
{
 uint32 DB = SH7095_DB;
 T ret;

 if(A < 0x02000000)  // CS0, configured as 16-bit
 {
  if(sizeof(T) == 4)
  {
   // TODO/FIXME: Don't allow DMA transfers to occur between the two 16-bit accesses.
   //if(!SH2DMAHax)
   // SH7095_BusLock++;

   BusRW_DB_CS0<uint16, false>(A, DB, BurstHax, SH2DMAHax);
   ret = DB << 16;

   BusRW_DB_CS0<uint16, false>(A | 2, DB, BurstHax, SH2DMAHax);
   ret |= (uint16)DB;

   //if(!SH2DMAHax)
   // SH7095_BusLock--;
  }
  else
  {
   BusRW_DB_CS0<T, false>(A, DB, BurstHax, SH2DMAHax);
   ret = DB >> (((A & 1) ^ (2 - sizeof(T))) << 3);
  }
 }
 else // CS1, CS2, CS3; 32-bit
 {
  BusRW_DB_CS123<T, false>(A, DB, BurstHax, SH2DMAHax);
  ret = DB >> (((A & 3) ^ (4 - sizeof(T))) << 3);

  // SDRAM leaves data bus in a weird state after read...
  //if(A >= 0x06000000)
  // DB = 0;
 }

 SH7095_DB = DB;
 return ret;
}

//
//
//
static ECH_COLD uint8 CheatMemRead(uint32 A)
{
 A &= (1U << 27) - 1;

 return ne16_rbo_be<uint8>(SH7095_FastMap[A >> SH7095_EXT_MAP_GRAN_BITS], A);
}

static ECH_COLD void CheatMemWrite(uint32 A, uint8 V)
{
 A &= (1U << 27) - 1;

 if(FMIsWriteable[A >> SH7095_EXT_MAP_GRAN_BITS])
 {
  ne16_wbo_be<uint8>(SH7095_FastMap[A >> SH7095_EXT_MAP_GRAN_BITS], A, V);

  SH2_CodeWritten();
  if(IdleWatchOwner)
   IdleWatchHit();

  for(unsigned c = 0; c < 2; c++)
  {
   if(CPU[c].CCR & SH7095::CCR_CE)
   {
    for(uint32 Abase = 0x00000000; Abase < 0x20000000; Abase += 0x08000000)
    {
     CPU[c].Write_UpdateCache<uint8>(Abase + A, V);
    }
   }
  }
 }
}
//
//
//
static void SetFastMemMap(uint32 Astart, uint32 Aend, uint16* ptr, uint32 length, bool is_writeable)
{
 const uint64 Abound = (uint64)Aend + 1;
 assert((Astart & ((1U << SH7095_EXT_MAP_GRAN_BITS) - 1)) == 0);
 assert((Abound & ((1U << SH7095_EXT_MAP_GRAN_BITS) - 1)) == 0);
 assert((length & ((1U << SH7095_EXT_MAP_GRAN_BITS) - 1)) == 0);
 assert(length > 0);
 assert(length <= (Abound - Astart));

 for(uint64 A = Astart; A < Abound; A += (1U << SH7095_EXT_MAP_GRAN_BITS))
 {
  uintptr_t tmp = (uintptr_t)ptr + ((A - Astart) % length);

  if(A < (1U << 27))
   FMIsWriteable[A >> SH7095_EXT_MAP_GRAN_BITS] = is_writeable;

  SH7095_FastMap[A >> SH7095_EXT_MAP_GRAN_BITS] = tmp - A;
 }
}

static uint16 fmap_dummy[(1U << SH7095_EXT_MAP_GRAN_BITS) / sizeof(uint16)];

static ECH_COLD void InitFastMemMap(void)
{
 for(unsigned i = 0; i < sizeof(fmap_dummy) / sizeof(fmap_dummy[0]); i++)
 {
  fmap_dummy[i] = 0;
 }

 FMIsWriteable.reset();
 ECHMP_Init(1ULL << SH7095_EXT_MAP_GRAN_BITS, (1ULL << 27) / (1ULL << SH7095_EXT_MAP_GRAN_BITS));

 for(uint64 A = 0; A < 1ULL << 32; A += (1U << SH7095_EXT_MAP_GRAN_BITS))
 {
  SH7095_FastMap[A >> SH7095_EXT_MAP_GRAN_BITS] = (uintptr_t)fmap_dummy - A;
 }
}

static void SH2_ForgetCode(void);

void SS_SetPhysMemMap(uint32 Astart, uint32 Aend, uint16* ptr, uint32 length, bool is_writeable)
{
 SH2_ForgetCode();

 assert(Astart < 0x20000000);
 assert(Aend < 0x20000000);

 if(!ptr)
 {
  ptr = fmap_dummy;
  length = sizeof(fmap_dummy);
 }

 for(uint32 Abase = 0; Abase < 0x40000000; Abase += 0x20000000)
  SetFastMemMap(Astart + Abase, Aend + Abase, ptr, length, is_writeable);
}

static sscpu_timestamp_t next_event_ts;
static sscpu_timestamp_t IdleHorizon(void);
static void IdleRunPoll(void);
static bool RunEmptyPolls(sscpu_timestamp_t timestamp);
static bool RunEvents(sscpu_timestamp_t timestamp);
// The checks for transfers, as the recompiled code makes them while they would find nothing to do.
struct QuietPolls
{
 int32 at[4];		// when they come next: main processor, second processor, SCU, and the sound while it may wait
 int32 hard;		// the next event of another kind; nothing may be done from there on. INT32_MIN: they are not quiet.
 int32 until, counter;	// SCU_DMA_RunUntil and SCU_DMA_TimeCounter
 int32 some;		// Was there any? Then the real ones know nothing of it yet.
 int32 second;		// If those of the two processors come at the same time: is the one of the second first?
};
static void QuietBegin(QuietPolls& q);
static void QuietEnd(QuietPolls& q);
static INLINE int32 QuietNext(const QuietPolls& q) { return std::min<int32>(std::min<int32>(q.at[0], q.at[1]), std::min<int32>(q.at[2], q.at[3])); }
// All that are due, at the time c, which is before "hard"
static INLINE void QuietPoll(QuietPolls& q, const int32 c)
{
 q.second = (q.at[0] < q.at[1]) ? 0 : (q.at[0] > q.at[1]) ? 1 : q.second;
 q.second ^= (std::max<int32>(q.at[0], q.at[1]) == c);
 for(unsigned i = 0; i < 2; i++)
  q.at[i] = (c >= q.at[i]) ? c + 128 : q.at[i];
 if(c >= q.at[2])
 {
  q.counter = std::min<int32>(q.until, c);
  q.until = q.at[2] = c + DMA_UpdateTimingGran;
 }
 if(c >= q.at[3])
  q.at[3] += ((c - q.at[3]) & ~127) + 128;
 q.some = 1;
}
// RunEvents() has handled them, but the master has to go on as after RunLoop() has done it.
static bool EventsAgain;
static sscpu_timestamp_t EventsAgainTS;
static bool IdleRunEvents(sscpu_timestamp_t timestamp);
#include "ech_ss/ss/sh7095.inc"

// The recompiled code holds addresses of the memory.
static void SH2_ForgetCode(void)
{
 #if SH2_JIT_ON
 SH2_JIT::Reset();
 #endif
}

static void SH2_CodeWritten(void)
{
 #if SH2_JIT_ON
 SH2_JIT::AllWritten();
 #endif
}

// The place is no longer marked: blocks from there mark it again when they are used the next time and are still the same.
static void SH2_CodeWritten(unsigned bank, uint32 offs)
{
 CodeMark[bank][offs >> 4] = 0;
 #if SH2_JIT_ON
 SH2_JIT::Written(bank, offs >> 4);
 if(bank)
  SH2_JIT::MarkWatched();
 #endif
}

static bool Running;
event_list_entry events[SS_EVENT__COUNT];


template<unsigned c>
static sscpu_timestamp_t SH_DMA_EventHandler(sscpu_timestamp_t et)
{
 if(et < SH7095_mem_timestamp)
  return SH7095_mem_timestamp;

 // Must come after the (et < SH7095_mem_timestamp) check.
 if(ECH_UNLIKELY(SH7095_BusLock))
  return et + 1;

 return CPU[c].DMA_Update(et);
}

//
//
//

static ECH_COLD void InitEvents(void)
{
 for(unsigned i = 0; i < SS_EVENT__COUNT; i++)
 {
  if(i == SS_EVENT__SYNFIRST)
   events[i].event_time = 0;
  else if(i == SS_EVENT__SYNLAST)
   events[i].event_time = 0x7FFFFFFF;
  else
   events[i].event_time = 0; //SS_EVENT_DISABLED_TS;

  events[i].prev = (i > 0) ? &events[i - 1] : NULL;
  events[i].next = (i < (SS_EVENT__COUNT - 1)) ? &events[i + 1] : NULL;
 }

 events[SS_EVENT_SH2_M_DMA].event_handler = &SH_DMA_EventHandler<0>;
 events[SS_EVENT_SH2_S_DMA].event_handler = &SH_DMA_EventHandler<1>;

 events[SS_EVENT_SCU_DMA].event_handler = SCU_UpdateDMA;
 events[SS_EVENT_SCU_DSP].event_handler = SCU_UpdateDSP;

 events[SS_EVENT_SMPC].event_handler = SMPC_Update;

 events[SS_EVENT_VDP1].event_handler = VDP1::Update;
 events[SS_EVENT_VDP2].event_handler = VDP2::Update;

 events[SS_EVENT_CDB].event_handler = CDB_Update;

 events[SS_EVENT_SOUND].event_handler = SOUND_Event;

 events[SS_EVENT_CART].event_handler = CART_GetEventHandler();

 events[SS_EVENT_MIDSYNC].event_handler = MidSync;
 events[SS_EVENT_MIDSYNC].event_time = SS_EVENT_DISABLED_TS;
}

static void RebaseTS(const sscpu_timestamp_t timestamp)
{
 for(unsigned i = 0; i < SS_EVENT__COUNT; i++)
 {
  if(i == SS_EVENT__SYNFIRST || i == SS_EVENT__SYNLAST)
   continue;

  assert(events[i].event_time > timestamp);

  if(events[i].event_time != SS_EVENT_DISABLED_TS)
   events[i].event_time -= timestamp;
 }

 next_event_ts = events[SS_EVENT__SYNFIRST].next->event_time;
}

void SS_SetEventNT(event_list_entry* e, const sscpu_timestamp_t next_timestamp)
{
 QuietNow();

 if(next_timestamp < e->event_time)
 {
  event_list_entry *fe = e;

  do
  {
   fe = fe->prev;
  } while(next_timestamp < fe->event_time);

  // Remove this event from the list, temporarily of course.
  e->prev->next = e->next;
  e->next->prev = e->prev;

  // Insert into the list, just after "fe".
  e->prev = fe;
  e->next = fe->next;
  fe->next->prev = e;
  fe->next = e;

  e->event_time = next_timestamp;
 }
 else if(next_timestamp > e->event_time)
 {
  event_list_entry *fe = e;

  do
  {
   fe = fe->next;
  } while(next_timestamp > fe->event_time);

  // Remove this event from the list, temporarily of course
  e->prev->next = e->next;
  e->next->prev = e->prev;

  // Insert into the list, just BEFORE "fe".
  e->prev = fe->prev;
  e->next = fe;
  fe->prev->next = e;
  fe->prev = e;

  e->event_time = next_timestamp;
 }

 next_event_ts = (Running ? events[SS_EVENT__SYNFIRST].next->event_time : 0);
}

// Called from debug.cpp too.
void ForceEventUpdates(const sscpu_timestamp_t timestamp)
{
 SOUND_CatchUp();
 CPU[0].ForceInternalEventUpdates();

 if(SMPC_IsSlaveOn())
  CPU[1].ForceInternalEventUpdates();

 for(unsigned evnum = SS_EVENT__SYNFIRST + 1; evnum < SS_EVENT__SYNLAST; evnum++)
 {
  if(events[evnum].event_time != SS_EVENT_DISABLED_TS)
   SS_SetEventNT(&events[evnum], (evnum == SS_EVENT_SOUND) ? SOUND_Update(timestamp) : events[evnum].event_handler(timestamp));
 }

 next_event_ts = (Running ? events[SS_EVENT__SYNFIRST].next->event_time : 0);
}

static INLINE bool EventHandler(const sscpu_timestamp_t timestamp)
{
 event_list_entry *e = NULL;

 while(timestamp >= (e = events[SS_EVENT__SYNFIRST].next)->event_time)  // If Running = 0, EventHandler() may be called even if there isn't an event per-se, so while() instead of do { ... } while
 {
  sscpu_timestamp_t nt;
  nt = e->event_handler(e->event_time);

  SS_SetEventNT(e, nt);
 }

 return(Running);
}

static void CheckEventsByMemTS_Sub(void)
{
 QuietNow();
 EventHandler(SH7095_mem_timestamp);
}

static void CheckEventsByMemTS(void)
{
 if(ECH_UNLIKELY(SH7095_mem_timestamp >= next_event_ts))
  CheckEventsByMemTS_Sub();
}


// For SH7095::IdleSkip(): the time of the first event that is more than an empty check for transfers.
static sscpu_timestamp_t IdleHorizon(void)
{
 if(next_event_ts == 0 || SH7095_BusLock)
  return next_event_ts;

 const sscpu_timestamp_t sound = SOUND_WaitEnd(events[SS_EVENT_SOUND].event_time);

 for(event_list_entry* e = events[SS_EVENT__SYNFIRST].next; ; e = e->next)
 {
  if(!((e == &events[SS_EVENT_SOUND] && e->event_time < sound) ||
       (e == &events[SS_EVENT_SH2_M_DMA] && CPU[0].IdlePollEmpty()) ||
       (e == &events[SS_EVENT_SH2_S_DMA] && CPU[1].IdlePollEmpty()) ||
       (e == &events[SS_EVENT_SCU_DMA] && SCU_DMAIdle())))
   return std::min<sscpu_timestamp_t>(e->event_time, std::max<sscpu_timestamp_t>(sound, events[SS_EVENT_SOUND].event_time));
 }
}

static void IdleRunPoll(void)
{
 event_list_entry* const e = events[SS_EVENT__SYNFIRST].next;

 SS_SetEventNT(e, e->event_handler(e->event_time));
}

static bool IdleRunEvents(const sscpu_timestamp_t timestamp)
{
 return EventHandler(timestamp);
}

//
// Does the work of EventHandler() between two instructions of the master, as long as all that is due are
// checks for transfers that find nothing to do, or the sound. A check that is late is made at the present time of the
// bus; that only equals putting it back into the list, as its handler does, if no other event is due
// before that time. False: something is left for EventHandler().
//
static bool NO_INLINE RunEmptyPolls(const sscpu_timestamp_t timestamp)
{
 if(next_event_ts == 0 || SH7095_BusLock)
  return false;

 do
 {
  event_list_entry* const e = events[SS_EVENT__SYNFIRST].next;

  // The sound goes on by itself. If it interrupts somebody, that is seen before the next instruction.
  if(e == &events[SS_EVENT_SOUND] && next_event_ts)
  {
   SS_SetEventNT(e, e->event_handler(e->event_time));
   continue;
  }
  const sscpu_timestamp_t et = std::max<sscpu_timestamp_t>(e->event_time, SH7095_mem_timestamp);

  if(et > timestamp || e->next->event_time < et)
   return false;

  if(e == &events[SS_EVENT_SH2_M_DMA] && CPU[0].IdlePollEmpty())
   SS_SetEventNT(e, CPU[0].DMA_Update(et));
  else if(e == &events[SS_EVENT_SH2_S_DMA] && CPU[1].IdlePollEmpty())
   SS_SetEventNT(e, CPU[1].DMA_Update(et));
  else if(e == &events[SS_EVENT_SCU_DMA] && SCU_DMAIdle())
   SS_SetEventNT(e, SCU_UpdateDMA(et));
  else
   return false;
 } while(timestamp >= next_event_ts);

 CPU[0].IdleArm();

 return true;
}

static const unsigned QuietEvents[3] = { SS_EVENT_SH2_M_DMA, SS_EVENT_SH2_S_DMA, SS_EVENT_SCU_DMA };

static void QuietBegin(QuietPolls& q)
{
 q.some = 0;
 q.hard = INT32_MIN;

 if(next_event_ts == 0 || SH7095_BusLock || !SCU_DMAIdle() || !CPU[0].DMAQuiet() || !CPU[1].DMAQuiet())
  return;

 for(unsigned i = 0; i < 3; i++)
  q.at[i] = events[QuietEvents[i]].event_time;
 q.until = SCU_DMA_RunUntil;
 q.counter = SCU_DMA_TimeCounter;

 const event_list_entry* e = events[SS_EVENT__SYNFIRST].next;
 const sscpu_timestamp_t sound = events[SS_EVENT_SOUND].event_time, sound_end = SOUND_WaitEnd(sound);

 q.at[3] = (sound < sound_end) ? sound : INT32_MAX;
 while(e == &events[SS_EVENT_SH2_M_DMA] || e == &events[SS_EVENT_SH2_S_DMA] || e == &events[SS_EVENT_SCU_DMA] || (e == &events[SS_EVENT_SOUND] && sound < sound_end))
  e = e->next;
 q.hard = std::min<sscpu_timestamp_t>(e->event_time, std::max<sscpu_timestamp_t>(sound, sound_end));

 if(q.at[0] == q.at[1])
 {
  for(e = events[SS_EVENT_SH2_M_DMA].next; e->event_time == q.at[0] && e != &events[SS_EVENT_SH2_S_DMA] && e != &events[SS_EVENT__SYNLAST]; e = e->next) { }
  q.second = (e != &events[SS_EVENT_SH2_S_DMA]);
 }
}

// What the handlers would have left behind. Only the last time of each counts, as the counters are held at their limits.
static void QuietEnd(QuietPolls& q)
{
 if(!q.some)
  return;

 q.some = 0;
 for(unsigned n = 0; n < 3; n++)
 {
  // What is put into the list goes in front of what has the same time.
  const unsigned i = (n < 2 && !q.second) ? n ^ 1 : n;
  event_list_entry* const e = &events[QuietEvents[i]];

  if(q.at[i] == e->event_time)
   continue;
  if(i < 2)
   CPU[i].DMAPassed(q.at[i] - 128);
  else
  {
   SCU_DMA_TimeCounter = std::max<int32>(SCU_DMA_TimeCounter, q.counter);
   SCU_DMA_RunUntil = q.until;
  }
  SS_SetEventNT(e, q.at[i]);
 }

 event_list_entry* const sound = &events[SS_EVENT_SOUND];

 if(q.at[3] != sound->event_time && q.at[3] != INT32_MAX)
 {
  SOUND_Passed(sound->event_time, q.at[3] - 128);
  SS_SetEventNT(sound, q.at[3]);
 }
}

bool QuietOpen;
void QuietClose(void)
{
 QuietOpen = false;
 #if SH2_JIT_ON
 QuietEnd(SH2_JIT::Shared.quiet);
 #endif
}

// For the recompiled code: what is due, between two instructions of the master, as RunLoop() would do it. False: nothing has
// been done about the next one, or EventsAgain is set. The end of a frame is always left to RunLoop().
static bool NO_INLINE RunEvents(const sscpu_timestamp_t timestamp)
{
 if(RunEmptyPolls(timestamp))
  return true;

 if(next_event_ts == 0)
  return false;

 for(event_list_entry* e = events[SS_EVENT__SYNFIRST].next; e->event_time <= timestamp; e = e->next)
 {
  if(e == &events[SS_EVENT_CART] || e == &events[SS_EVENT_MIDSYNC] || e == &events[SS_EVENT__SYNLAST])
   return false;
 }

 CPU[0].IdleArm();
 EventHandler(timestamp);
 if(SH7095_mem_timestamp != timestamp)
  CPU[0].IdleTaint = true;

 if(Running && CPU[0].StepFirst<0>() != STEP_LEAVE)
  return true;

 EventsAgain = true;
 EventsAgainTS = timestamp;

 return false;
}

void SS_RequestMLExit(void)
{
 Running = 0;
 next_event_ts = 0;
}

#pragma GCC push_options
#if !defined(__clang__) && defined(__GNUC__) && __GNUC__ < 5
 // gcc 5.3.0 and 6.1.0 produce some braindead code for the big switch() statement at -Os.
 #pragma GCC optimize("Os,no-unroll-loops,no-peel-loops,no-crossjumping")
#else
 #pragma GCC optimize("O2,no-unroll-loops,no-peel-loops,no-crossjumping")
#endif
template<bool EmulateICache, bool DebugMode>
static int32 NO_INLINE RunLoop(EmulateSpecStruct* espec)
{
 sscpu_timestamp_t eff_ts = 0;
 bool go_on;

 if(ECH_UNLIKELY(MemoryReplaced))
 {
  MemoryReplaced = false;
  SH2_CodeWritten();
 }

 do
 {
  do
  {

   EventsDone:;
   if(!EmulateICache && !DebugMode && ECH_UNLIKELY(EventsAgain))
   {
    EventsAgain = false;
    if(!Running)
     return EventsAgainTS;
   }
   CPU[0].Step<0, EmulateICache, DebugMode>();	// Without instruction cache emulation: as many instructions as StepNext() allows.
   if(!EmulateICache && !DebugMode && ECH_UNLIKELY(EventsAgain))
    goto EventsDone;
   CPU[0].DMA_BusTimingKludge();
   CPU[1].IdleSyncTS = CPU[0].timestamp;

   // Slave idle-loop virtualization (see SH7095::IdleHit()); not used with instruction cache emulation.
   if(!EmulateICache && !DebugMode && ECH_UNLIKELY(CPU[1].IdleVirtual))
    CPU[1].IdleVirtualSync(CPU[0].timestamp);

   if(EmulateICache || DebugMode || ECH_LIKELY(!CPU[1].IdleVirtual))
   {
    while(ECH_LIKELY(CPU[0].timestamp > CPU[1].timestamp))
    {
     CPU[1].Step<1, EmulateICache, DebugMode>();
     if(!EmulateICache && !DebugMode && ECH_UNLIKELY(EventsAgain))
      goto EventsDone;

     if(!EmulateICache && !DebugMode && ECH_UNLIKELY((CPU[1].PC == CPU[1].IdlePC) | CPU[1].IdleRecording))
     {
      if(!CPU[1].IdleRecording)
       CPU[1].IdleHit();
      else
      {
       CPU[1].IdleRecord();

       if(CPU[1].IdleVirtual)
       {
        CPU[1].IdleVirtualSync(CPU[0].timestamp);

        if(CPU[1].IdleVirtual)
         break;
       }
      }
     }
    }

    if(!EmulateICache && !DebugMode)
     CPU[1].IdleTick();
   }

   eff_ts = CPU[0].timestamp;
   if(SH7095_mem_timestamp > eff_ts)
    eff_ts = SH7095_mem_timestamp;
   else
    SH7095_mem_timestamp = eff_ts;

   if(!EmulateICache && !DebugMode && ECH_UNLIKELY((CPU[0].PC == CPU[0].IdlePC) | CPU[0].IdleRecording))
    eff_ts = CPU[0].IdleSkip(eff_ts);
  } while(ECH_LIKELY(eff_ts < next_event_ts));

  if(!EmulateICache && !DebugMode)
   CPU[0].IdleArm();

  go_on = EventHandler(eff_ts);

  // An event that moved the time of the bus also moved the step boundaries that are being recorded.
  if(SH7095_mem_timestamp != eff_ts)
   CPU[0].IdleTaint = true;
 } while(ECH_LIKELY(go_on));

 return eff_ts;
}
#pragma GCC pop_options

// Must not be called within an event or read/write handler.
void SS_Reset(bool powering_up)
{
 SH7095_BusLock = 0;

 if(powering_up)
 {
   MemoryReplaced = true;
   memset(WorkRAM, 0x00, sizeof(WorkRAM));   // TODO: Check real hardware
 }

 if(powering_up)
 {
  CPU[0].TruePowerOn();
  CPU[1].TruePowerOn();
 }

 SCU_Reset(powering_up);
 CPU[0].Reset(powering_up);

 SMPC_Reset(powering_up);

 VDP1::Reset(powering_up);
 VDP2::Reset(powering_up);

 CDB_Reset(powering_up);

 SOUND_Reset(powering_up);

 CART_Reset(powering_up);
}

static EmulateSpecStruct* espec;
static bool AllowMidSync;
static int32 cur_clock_div;

static int64 UpdateInputLastBigTS;
static INLINE void UpdateSMPCInput(const sscpu_timestamp_t timestamp)
{
 SMPC_TransformInput();
	
 int32 elapsed_time = (((int64)timestamp * cur_clock_div * 1000 * 1000) - UpdateInputLastBigTS) / (EmulatedSS.MasterClock / ECH_MASTERCLOCK_FIXED(1));

 UpdateInputLastBigTS += (int64)elapsed_time * (EmulatedSS.MasterClock / ECH_MASTERCLOCK_FIXED(1));

 SMPC_UpdateInput(elapsed_time);
}

static sscpu_timestamp_t MidSync(const sscpu_timestamp_t timestamp)
{
 if(AllowMidSync)
 {
    //
    // Don't call SOUND_Update() here, it's not necessary and will subtly alter emulation behavior from the perspective of the emulated program
    // (which is not a problem in and of itself, but it's preferable to keep settings from altering emulation behavior when they don't need to).
    //
    //printf("MidSync: %d\n", VDP2::PeekLine());
    //{
//       espec->SoundBufSize += SOUND_FlushOutput();
//       espec->MasterCycles = timestamp * cur_clock_div;
    //}
    //printf("%d\n", espec->SoundBufSize);

    SMPC_UpdateOutput();

    input_poll_cb();

    input_update(libretro_supports_bitmasks, input_state_cb );

    UpdateSMPCInput(timestamp);

    AllowMidSync = false;
 }

 return SS_EVENT_DISABLED_TS;
}

static int64 SaveDelayCycles(const unsigned seconds)
{
 return (int64)seconds * (EmulatedSS.MasterClock / ECH_MASTERCLOCK_FIXED(1));
}

// The background writer reports a failed write here; try again in 60 seconds.
static void RetryFailedSave(const SaveWriter::Slot slot, int64& delay)
{
 if(!save_writer.TakeFailure(slot))
  return;

 ECH_DispMessage("Unable to write the Saturn save memory; retrying in 60 seconds");
 if(delay <= 0)
  delay = SaveDelayCycles(60);
}

static void Emulate(EmulateSpecStruct* espec_arg)
{
 int32 end_ts;

 espec = espec_arg;
 AllowMidSync = setting_midsync;

 cur_clock_div = SMPC_StartFrame(espec);
 UpdateSMPCInput(0);
 VDP2::StartFrame(espec, cur_clock_div == 61);
 CART_SetCPUClock(EmulatedSS.MasterClock / ECH_MASTERCLOCK_FIXED(1), cur_clock_div);
 espec->SoundBufSize = 0;
 espec->MasterCycles = 0;
 espec->soundmultiplier = 1;
 //
 //
 //
 Running = true;  // Set before ForceEventUpdates()
 ForceEventUpdates(0);

 #define RLTDAT false
 static int32 (*const rltab[2][2])(EmulateSpecStruct*) =
 {
  //     DebugMode=false        DebugMode=true
  { RunLoop<false, false>, RunLoop<false, RLTDAT> },  // EmulateICache=false
  { RunLoop<true,  false>, RunLoop<true,  RLTDAT> },  // EmulateICache=true
 };
#undef RLTDAT
 end_ts = rltab[NeedEmuICache][DBG_NeedCPUHooks()](espec);

 ForceEventUpdates(end_ts);
 //
 SMPC_EndFrame(espec, end_ts);
 //
 //
 //
 RebaseTS(end_ts);

 CDB_ResetTS();
 SOUND_ResetTS();
 VDP1::AdjustTS(-end_ts);
 VDP2::AdjustTS(-end_ts);
 SMPC_ResetTS();
 SCU_AdjustTS(-end_ts);
 CART_AdjustTS(-end_ts);

 UpdateInputLastBigTS -= (int64)end_ts * cur_clock_div * 1000 * 1000;

 if(!(SH7095_mem_timestamp & 0x40000000)) // or maybe >= 0 instead?
  SH7095_mem_timestamp -= end_ts;

 CPU[0].AdjustTS(-end_ts);

 if(SMPC_IsSlaveOn())
  CPU[1].AdjustTS(-end_ts);
 //
 //
 //
 espec->MasterCycles = end_ts * cur_clock_div;
 espec->SoundBufSize += SOUND_FlushOutput();
 espec->NeedSoundReverse = false;

 SMPC_UpdateOutput();
 //
 //
 //
 if(BackupRAM_Dirty)
 {
  BackupRAM_SaveDelay = SaveDelayCycles(3);
  BackupRAM_Dirty = false;
 }
 else if(BackupRAM_SaveDelay > 0)
 {
  BackupRAM_SaveDelay -= espec->MasterCycles;

  if(BackupRAM_SaveDelay <= 0)
   SaveBackupRAM();
 }

 if(CART_GetClearNVDirty())
  CartNV_SaveDelay = SaveDelayCycles(3);
 else if(CartNV_SaveDelay > 0)
 {
  CartNV_SaveDelay -= espec->MasterCycles;

  if(CartNV_SaveDelay <= 0)
   SaveCartNV();
 }

 RetryFailedSave(SaveWriter::INTERNAL_MEMORY, BackupRAM_SaveDelay);
 RetryFailedSave(SaveWriter::CARTRIDGE, CartNV_SaveDelay);
}

//
//
//

static ECH_COLD void Cleanup(void)
{
 CART_Kill();

 VDP1::Kill();
 VDP2::Kill();
 SOUND_Kill();
 CDB_Kill();

   disc_cleanup();
}

typedef struct
{
   const unsigned type;
   const char *name;
} CartName;

uint32 ss_horrible_hacks;

static bool InitCommon(const unsigned cpucache_emumode, const unsigned cart_type, const unsigned smpc_area, const uint32 horrible_hacks )
{
 //

   unsigned i;
 //
 {
  const struct
  {
   unsigned mode;
   const char* name;
  } CPUCacheEmuModes[] =
  {
   { CPUCACHE_EMUMODE_DATA_CB,   "Data only, with high-level bypass" },
   { CPUCACHE_EMUMODE_DATA,   "Data only" },
   { CPUCACHE_EMUMODE_FULL,   "Full" },
  };
  const char* cem = "Unknown";

  for(auto const& ceme : CPUCacheEmuModes)
  {
   if(ceme.mode == cpucache_emumode)
   {
    cem = ceme.name;
    break;
   }
  }
  log_cb(RETRO_LOG_INFO, "[ECH-SS]: CPU Cache Emulation Mode: %s\n", cem);
 }
 //
   {
      log_cb(RETRO_LOG_INFO, "[ECH-SS]: Region: 0x%01x.\n", smpc_area);
      const CartName CartNames[] =
      {
         { CART_NONE, "None" },
         { CART_BACKUP_MEM, "Backup Memory" },
         { CART_EXTRAM_1M, "1MiB Extended RAM" },
         { CART_EXTRAM_4M, "4MiB Extended RAM" },
         { CART_KOF95, "King of Fighters '95 ROM" },
         { CART_ULTRAMAN, "Ultraman ROM" },
         { CART_CS1RAM_16M, "16MiB CS1 RAM" },
         { CART_NLMODEM, "Netlink Modem" },
         { CART_ECH_DEBUG, "ECH-SS Debug" }
      };
      const char* cn = nullptr;

      for(i = 0; i < ARRAY_SIZE(CartNames); i++)
      {
         CartName cne = CartNames[i];
         if(cne.type != cart_type)
            continue;
         cn = cne.name;
         break;
      }
      if ( cn ) {
         log_cb(RETRO_LOG_INFO, "[ECH-SS]: Cart: %s.\n", cn);
     } else {
         log_cb(RETRO_LOG_INFO, "[ECH-SS]: Cart: Unknown (%d).\n", cart_type );
     }
   }
   //

   NeedEmuICache = (cpucache_emumode == CPUCACHE_EMUMODE_FULL);
   for(i = 0; i < 2; i++)
   {
      CPU[i].Init(cpucache_emumode == CPUCACHE_EMUMODE_DATA_CB);
      CPU[i].SetMD5((bool)i);
   }

   ss_horrible_hacks = horrible_hacks;

   //
   // Initialize backup memory.
   //
   memset(BackupRAM, 0x00, sizeof(BackupRAM));
   for(i = 0; i < 0x40; i++)
      BackupRAM[i] = BRAM_Init_Data[i & 0x0F];

   // Call InitFastMemMap() before functions like SOUND_Init()
   InitFastMemMap();
   SS_SetPhysMemMap(0x00000000, 0x000FFFFF, BIOSROM, sizeof(BIOSROM), false);
   SS_SetPhysMemMap(0x00200000, 0x003FFFFF, WorkRAML, WORKRAM_BANK_SIZE_BYTES, true);
   SS_SetPhysMemMap(0x06000000, 0x07FFFFFF, WorkRAMH, WORKRAM_BANK_SIZE_BYTES, true);
   ECHMP_RegSearchable(0x00200000, WORKRAM_BANK_SIZE_BYTES);
   ECHMP_RegSearchable(0x06000000, WORKRAM_BANK_SIZE_BYTES);

   CART_Init(cart_type);

   //
   //
   //
   const bool PAL = (smpc_area & SMPC_AREA__PAL_MASK);
   is_pal = PAL;
   const int32 MasterClock = PAL ? 1734687500 : 1746818182; // NTSC: 1746818181.8181818181, PAL: 1734687500-ish
   const char* bios_filename;
   int sls = ECH_GetSettingI(PAL ? "ss.slstartp" : "ss.slstart");
   int sle = ECH_GetSettingI(PAL ? "ss.slendp" : "ss.slend");

   if(sls > sle)
      std::swap(sls, sle);

   if(smpc_area == SMPC_AREA_JP || smpc_area == SMPC_AREA_ASIA_NTSC)
      bios_filename = "sega_101.bin"; // Japan
   else
      bios_filename = "mpr-17933.bin"; // North America and Europe

   {
      char bios_path[4096];
      const char* bios_candidates[2] = { bios_filename, "saturn_bios.bin" };
      RFILE *BIOSFile = NULL;

      for (unsigned candidate = 0; candidate < 2 && BIOSFile == NULL; candidate++)
      {
         snprintf(bios_path, sizeof(bios_path), "%s%c%s", retro_base_directory, retro_slash, bios_candidates[candidate]);
         BIOSFile = filestream_open(bios_path,
               RETRO_VFS_FILE_ACCESS_READ,
               RETRO_VFS_FILE_ACCESS_HINT_NONE);
         if (!BIOSFile)
            continue;
         if (filestream_get_size(BIOSFile) != 524288)
         {
            char message[512];
            snprintf(message, sizeof(message), "Saturn BIOS file \"%s\" is of an incorrect size; expected 512 KiB.", bios_path);
            SetBootError(message);
            log_cb(RETRO_LOG_ERROR, "%s\n", message);
            filestream_close(BIOSFile);
            BIOSFile = NULL;
         }
      }

      if(!BIOSFile)
      {
         char message[512];
         snprintf(message, sizeof(message), "Cannot open the Saturn BIOS. Place sega_101.bin, mpr-17933.bin or saturn_bios.bin (512 KiB) in the Saturn system directory.");
         SetBootError(message);
         log_cb(RETRO_LOG_ERROR, "%s\n", message);
         return false;
      }

      filestream_read(BIOSFile, BIOSROM, 512 * 1024);
      filestream_close(BIOSFile);
      BIOS_SHA256 = sha256(BIOSROM, 512 * 1024);

      // swap endian-ness
      for(unsigned i = 0; i < 262144; i++)
         BIOSROM[i] = ECH_de16msb((const uint8_t*)&BIOSROM[i]);
   }

   EmulatedSS.MasterClock = ECH_MASTERCLOCK_FIXED(MasterClock);

   SCU_Init();
   SMPC_Init(smpc_area, MasterClock);
   VDP1::Init();
   VDP2::Init(PAL);
   VDP2::SetGetVideoParams(&EmulatedSS, true, sls, sle, true, DoHBlend);
   CDB_Init();
   SOUND_Init();

   InitEvents();
   UpdateInputLastBigTS = 0;

   // Apply multi-tap state to SMPC
   SMPC_SetMultitap( 0, setting_multitap_port1 );
   SMPC_SetMultitap( 1, setting_multitap_port2 );


   /*for(unsigned vp = 0; vp < 12; vp++)
   {
      char buf[64];
      uint32 sv;

      snprintf(buf, sizeof(buf), "ss.input.port%u.gun_chairs", vp + 1);
      sv = ECH_GetSettingUI(buf);
      SMPC_SetCrosshairsColor(vp, sv);
   }*/
   //
   //
   //

   LoadRTC();
   LoadBackupRAM();
   LoadCartNV();

   BackupBackupRAM();
   BackupCartNV();

   BackupRAM_Dirty = false;
   BackupRAM_SaveDelay = 0;

   CART_GetClearNVDirty();
   CartNV_SaveDelay = 0;
   //
   if(ECH_GetSettingB("ss.smpc.autortc"))
   {
      time_t ut;
      struct tm* ht;

      if((ut = time(NULL)) == (time_t)-1)
      {
         log_cb(RETRO_LOG_ERROR,
               "AutoRTC error #1\n");
         return false;
      }

      if((ht = localtime(&ut)) == NULL)
      {
         log_cb(RETRO_LOG_ERROR,
               "AutoRTC error #2\n");
         return false;
      }

      SMPC_SetRTC(ht, ECH_GetSettingUI("ss.smpc.autortc.lang"));
   }
   //
   SS_Reset(true);

   return true;
}

static ECH_COLD void CloseGame(void)
{
 // Unchanged memory is skipped; the rest must be on disk before the disc is gone.
 SaveBackupRAM();
 SaveCartNV();
 SaveRTC();
 if(!save_writer.Finish())
  log_cb(RETRO_LOG_ERROR, "Unable to write the Saturn save memory\n");

 Cleanup();
}

void ECH_BackupSavFile(const uint8 max_backup_count, const char* sav_ext)
{
   // stub for libretro port
}

static ECH_COLD std::vector<uint8_t> ReadSaveFile(const std::string& path)
{
 std::vector<uint8_t> data;
 RFILE* file = filestream_open(path.c_str(), RETRO_VFS_FILE_ACCESS_READ, RETRO_VFS_FILE_ACCESS_HINT_NONE);

 if(!file)
  return data;

 const int64_t size = filestream_get_size(file);

 if(size > 0 && size <= 0x100000)
 {
  data.resize(size);

  const int64_t got = filestream_read(file, data.data(), size);

  data.resize(got > 0 ? got : 0);
 }
 filestream_close(file);

 return data;
}

static ECH_COLD void SaveBackupRAM(void)
{
 save_writer.Post(SaveWriter::INTERNAL_MEMORY, ECH_MakeFName(ECHMKF_SAV, 0, "bkr"),
  std::vector<uint8_t>(BackupRAM, BackupRAM + sizeof(BackupRAM)));
}

static ECH_COLD void LoadBackupRAM(void)
{
 std::vector<uint8_t> data = ReadSaveFile(ECH_MakeFName(ECHMKF_SAV, 0, "bkr"));

 memcpy(BackupRAM, data.data(), std::min<size_t>(data.size(), sizeof(BackupRAM)));
 save_writer.SetStored(SaveWriter::INTERNAL_MEMORY, std::move(data));
}

static ECH_COLD void BackupBackupRAM(void)
{
 ECH_BackupSavFile(10, "bkr");
}

static ECH_COLD void BackupCartNV(void)
{
 const char* ext = nullptr;
 void* nv_ptr = nullptr;
 bool nv16 = false;
 uint64 nv_size = 0;

 CART_GetNVInfo(&ext, &nv_ptr, &nv16, &nv_size);

 if(ext)
  ECH_BackupSavFile(10, ext);
}

static ECH_COLD void LoadCartNV(void)
{
   const char* ext = nullptr;
   void* nv_ptr    = nullptr;
   bool nv16       = false;
   uint64 nv_size  = 0;

   CART_GetNVInfo(&ext, &nv_ptr, &nv16, &nv_size);

   if (!ext)
      return;

   std::vector<uint8_t> data = ReadSaveFile(ECH_MakeFName(ECHMKF_CART, 0, ext));

   const bool loaded = !data.empty();

   memcpy(nv_ptr, data.data(), std::min<size_t>(data.size(), nv_size));
   save_writer.SetStored(SaveWriter::CARTRIDGE, std::move(data));

   if (!loaded || !nv16)
      return;

   for(uint64 i = 0; i < nv_size; i += 2)
   {
      void* p = (uint8*)nv_ptr + i;

      ECH_ennsb<uint16>(p, ECH_de16msb(p));
   }
}

static ECH_COLD void SaveCartNV(void)
{
   const char* ext = nullptr;
   void* nv_ptr = nullptr;
   bool nv16 = false;
   uint64 nv_size = 0;

   CART_GetNVInfo(&ext, &nv_ptr, &nv16, &nv_size);

   if (!ext)
      return;

   std::vector<uint8_t> data((uint8*)nv_ptr, (uint8*)nv_ptr + nv_size);

   if (nv16)
   {
      for(uint64 i = 0; i < nv_size; i += 2)
         ECH_en16msb(&data[i], ECH_densb<uint16>((uint8*)nv_ptr + i));
   }

   save_writer.Post(SaveWriter::CARTRIDGE, ECH_MakeFName(ECHMKF_CART, 0, ext), std::move(data));
}

static ECH_COLD void SaveRTC(void)
{
   MemoryStream clock;

   SMPC_SaveNV(&clock);
   save_writer.Post(SaveWriter::CLOCK, ECH_MakeFName(ECHMKF_SAV, 0, "smpc"),
      std::vector<uint8_t>(clock.map(), clock.map() + clock.size()));
}

static ECH_COLD void LoadRTC(void)
{
   FileStream sds(ECH_MakeFName(ECHMKF_SAV, 0, "smpc"), MODE_READ);

   SMPC_LoadNV(&sds);
}

// Called by the host while emulation is paused, because Android may end a background
// process without closing the game. Hands pending save memory to the writer right away.
extern "C" RETRO_API void emucoreh_flush_saves(void)
{
   if (!ECHGameInfo)
      return;

   if (BackupRAM_Dirty || BackupRAM_SaveDelay > 0)
   {
      BackupRAM_Dirty = false;
      BackupRAM_SaveDelay = 0;
      SaveBackupRAM();
   }

   if (CART_GetClearNVDirty() || CartNV_SaveDelay > 0)
   {
      CartNV_SaveDelay = 0;
      SaveCartNV();
   }
}

struct EventsPacker
{
 enum : size_t { eventcopy_first = SS_EVENT__SYNFIRST + 1 };
 enum : size_t { eventcopy_bound = SS_EVENT__SYNLAST };

 bool Restore(void);
 void Save(void);

 int32 event_times[eventcopy_bound - eventcopy_first];
 uint8 event_order[eventcopy_bound - eventcopy_first];
};

INLINE void EventsPacker::Save(void)
{
 event_list_entry* evt = events[SS_EVENT__SYNFIRST].next;

 for(size_t i = eventcopy_first; i < eventcopy_bound; i++)
 {
  event_times[i - eventcopy_first] = events[i].event_time;
  event_order[i - eventcopy_first] = evt - events;
  assert(event_order[i - eventcopy_first] >= eventcopy_first && event_order[i - eventcopy_first] < eventcopy_bound);
  evt = evt->next;
 }
}

INLINE bool EventsPacker::Restore(void)
{
 bool used[SS_EVENT__COUNT] = { 0 };
 event_list_entry* evt = &events[SS_EVENT__SYNFIRST];
 for(size_t i = eventcopy_first; i < eventcopy_bound; i++)
 {
  int32 et = event_times[i - eventcopy_first];
  uint8 eo = event_order[i - eventcopy_first];

  if(eo < eventcopy_first || eo >= eventcopy_bound)
   return false;

  if(used[eo])
   return false;

  used[eo] = true;

  if(et < events[SS_EVENT__SYNFIRST].event_time)
   return false;

  events[i].event_time = et;

  evt->next = &events[eo];
  evt->next->prev = evt;
  evt = evt->next;
 }
 evt->next = &events[SS_EVENT__SYNLAST];
 evt->next->prev = evt;

 for(size_t i = 0; i < SS_EVENT__COUNT; i++)
 {
  if(i == SS_EVENT__SYNLAST)
  {
   if(events[i].next != NULL)
    return false;
  }
  else
  {
   if(events[i].next->prev != &events[i])
    return false;

   if(events[i].next->event_time < events[i].event_time)
    return false;
  }

  if(i == SS_EVENT__SYNFIRST)
  {
   if(events[i].prev != NULL)
    return false;
  }
  else
  {
   if(events[i].prev->next != &events[i])
    return false;

   if(events[i].prev->event_time > events[i].event_time)
    return false;
  }
 }

 return true;
}

ECH_COLD int LibRetro_StateAction( StateMem* sm, const unsigned load, const bool data_only )
{
   if(load)
      MemoryReplaced = true;

   int success;

   if ( data_only == false )
   {
      sha256_digest sr_dig = BIOS_SHA256;

      SFORMAT SRDStateRegs[] =
      {
         SFPTR8( sr_dig.data(), sr_dig.size() ),
         SFEND
      };

      success = ECHSS_StateAction( sm, load, data_only, SRDStateRegs, "BIOS_HASH", true );
      if ( success == 0 ) {
         return 0;
      }

      if ( load && sr_dig != BIOS_SHA256 ) {
         log_cb( RETRO_LOG_WARN, "BIOS hash mismatch(save state created under a different BIOS)!\n" );
         return 0;
      }
   }

 EventsPacker ep;
 ep.Save();

 SFORMAT StateRegs[] =
 {
  // cur_clock_div
  SFVAR(UpdateInputLastBigTS),

  SFVAR(next_event_ts),
  SFPTR32N(ep.event_times, sizeof(ep.event_times) / sizeof(ep.event_times[0]), "event_times"),
  SFPTR8N(ep.event_order, sizeof(ep.event_order) / sizeof(ep.event_order[0]), "event_order"),

  SFVAR(SH7095_mem_timestamp),
  SFVAR(SH7095_BusLock),
  SFVAR(SH7095_DB),

  SFPTR16(WorkRAML, WORKRAM_BANK_SIZE_BYTES / sizeof(uint16_t)),
  SFPTR16(WorkRAMH, WORKRAM_BANK_SIZE_BYTES / sizeof(uint16_t)),
  SFPTR8(BackupRAM, sizeof(BackupRAM) / sizeof(BackupRAM[0])),

  SFEND
 };

 CPU[0].StateAction(sm, load, data_only, "SH2-M");
 CPU[1].StateAction(sm, load, data_only, "SH2-S");
 SCU_StateAction(sm, load, data_only);
 SMPC_StateAction(sm, load, data_only);

 CDB_StateAction(sm, load, data_only);
 VDP1::StateAction(sm, load, data_only);
 VDP2::StateAction(sm, load, data_only);

 SOUND_StateAction(sm, load, data_only);
 CART_StateAction(sm, load, data_only);
 //
   success = ECHSS_StateAction(sm, load, data_only, StateRegs, "MAIN", false);
   if ( success == 0 ) {
      log_cb( RETRO_LOG_ERROR, "Failed to load MAIN state objects.\n" );
      return 0;
   }

   success = input_StateAction( sm, load, data_only );
   if ( success == 0 ) {
      log_cb( RETRO_LOG_WARN, "Input state failed.\n" );
   }

   if ( load )
   {
      BackupRAM_Dirty = true;

      if ( !ep.Restore() )
      {
         log_cb( RETRO_LOG_WARN, "Bad state events data.\n" );
         InitEvents();
      }
   }

   // Success!
   return 1;
}

static const CheatInfoStruct CheatInfo =
{
 NULL,
 NULL,

 CheatMemRead,
 CheatMemWrite,

 CheatFormatInfo_Empty,

 true
};

ECHGI EmulatedSS =
{
   0,
   0,

   true, // Multires possible?

   //
   // Note: Following video settings will be overwritten during game load.
   //
   320,  // lcm_width
   240,  // lcm_height
   NULL,  // Dummy

   320,   // Nominal width
   240,   // Nominal height

   0,   // Framebuffer width
   0,   // Framebuffer height
   //
   //
   //

   2,     // Number of output sound channels
};

//forward decls
static bool overscan;
static double last_sound_rate;


#ifdef NEED_DEINTERLACER
static bool PrevInterlaced;
static Deinterlacer deint;
#endif

static ECH_Surface *surf = NULL;

static void alloc_surface() {
  ECH_PixelFormat pix_fmt(ECH_COLORSPACE_RGB, 16, 8, 0, 24);
  uint32_t width  = ECH_SS_CORE_GEOMETRY_MAX_W;
  uint32_t height = ECH_SS_CORE_GEOMETRY_MAX_H;

  if (surf != NULL)
    delete surf;

  surf = new ECH_Surface(NULL, width, height, width, pix_fmt);
}

static void check_system_specs(void)
{
   // Hints that we need a fairly powerful system to run this.
   unsigned level = 15;
   environ_cb(RETRO_ENVIRONMENT_SET_PERFORMANCE_LEVEL, &level);
}

static void fallback_log(enum retro_log_level level, const char *fmt, ...)
{
   // stub
}

/* LED interface */
extern uint8 GetDriveStatus(void);
static retro_set_led_state_t led_state_cb = NULL;
static unsigned int retro_led_state[2] = {0};
static void retro_led_interface(void)
{
   /* 0: Power
    * 1: CD */

   unsigned int led_state[2] = {0};
   unsigned int l            = 0;

   unsigned int drive_status = GetDriveStatus();
   /* Active values:
    * STATUS_BUSY	 = 0x00,
    * STATUS_PLAY	 = 0x03,
    * STATUS_SEEK	 = 0x04,
    * STATUS_SCAN	 = 0x05, */

   led_state[0] = (!Running) ? 1 : 0;
   led_state[1] = (drive_status == 0 || drive_status == 3 || drive_status == 4 || drive_status == 5) ? 1 : 0;

   for (l = 0; l < sizeof(led_state)/sizeof(led_state[0]); l++)
   {
      if (retro_led_state[l] != led_state[l])
      {
         retro_led_state[l] = led_state[l];
         led_state_cb(l, led_state[l]);
      }
   }
}

void retro_init(void)
{
   struct retro_log_callback log;

   SetBootError("");

   if (environ_cb(RETRO_ENVIRONMENT_GET_LOG_INTERFACE, &log))
      log_cb = log.log;
   else
      log_cb = fallback_log;

   CDUtility_Init();

   const char *dir = NULL;

   if (environ_cb(RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY, &dir) && dir)
      strlcpy(retro_base_directory, dir, sizeof(retro_base_directory));
   else
   {
      /* TODO: Add proper fallback */
      log_cb(RETRO_LOG_WARN, "System directory is not defined. Fallback on using same dir as ROM for system directory later ...\n");
      SetBootError("The Saturn system directory is unavailable, so the BIOS cannot be loaded.");
      failed_init = true;
   }

   if (environ_cb(RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY, &dir) && dir)
   {
      // If save directory is defined use it, otherwise use system directory
      if (dir)
         strlcpy(retro_save_directory, dir, sizeof(retro_save_directory));
      else
         strlcpy(retro_save_directory, retro_base_directory, sizeof(retro_save_directory));
   }
   else
   {
      /* TODO: Add proper fallback */
      log_cb(RETRO_LOG_WARN, "Save directory is not defined. Fallback on using SYSTEM directory ...\n");
      strlcpy(retro_save_directory, retro_base_directory, sizeof(retro_save_directory));
   }

   disc_init( environ_cb );

   if (environ_cb(RETRO_ENVIRONMENT_GET_PERF_INTERFACE, &perf_cb))
      perf_get_cpu_features_cb = perf_cb.get_cpu_features;
   else
      perf_get_cpu_features_cb = NULL;

   setting_region = 0; // auto
   setting_smpc_autortc = true;
   setting_smpc_autortc_lang = 0;
   setting_initial_scanline = 0;
   setting_last_scanline = 239;
   setting_initial_scanline_pal = 0;
   setting_last_scanline_pal = 287;

   if (environ_cb(RETRO_ENVIRONMENT_GET_INPUT_BITMASKS, NULL))
      libretro_supports_bitmasks = true;

   check_system_specs();
}

void retro_reset(void)
{
   SS_Reset( true );
}

bool retro_load_game_special(unsigned, const struct retro_game_info *, size_t)
{
   return false;
}

static bool cdimagecache = false;

static bool boot = true;

// shared internal memory support
bool shared_intmemory = false;
bool shared_intmemory_toggle = false;


// shared backup memory support
bool shared_backup = false;
bool shared_backup_toggle = false;



static void check_variables(bool startup)
{
   struct retro_variable var = {0};

   if (startup)
   {
      var.key = "ech_ss_cdimagecache";
      cdimagecache = false;

      if (environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &var) && var.value)
         if (!strcmp(var.value, "enabled"))
            cdimagecache = true;

      var.key = "ech_ss_shared_int";

      if (environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &var) && var.value)
      {
         if (!strcmp(var.value, "enabled"))
            shared_intmemory_toggle = true;
         else if (!strcmp(var.value, "disabled"))
            shared_intmemory_toggle = false;
      }

      var.key = "ech_ss_shared_ext";

      if (environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &var) && var.value)
      {
         if (!strcmp(var.value, "enabled"))
            shared_backup_toggle = true;
         else if (!strcmp(var.value, "disabled"))
            shared_backup_toggle = false;
      }
   }

   var.key = "ech_ss_region";

   if (environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &var) && var.value)
   {
      if (!strcmp(var.value, "Auto Detect") || !strcmp(var.value, "auto"))
         setting_region = 0;
      else if (!strcmp(var.value, "Japan") || !strcmp(var.value, "jp"))
         setting_region = SMPC_AREA_JP;
      else if (!strcmp(var.value, "North America") || !strcmp(var.value, "na"))
         setting_region = SMPC_AREA_NA;
      else if (!strcmp(var.value, "Europe") || !strcmp(var.value, "eu"))
         setting_region = SMPC_AREA_EU_PAL;
      else if (!strcmp(var.value, "South Korea") || !strcmp(var.value, "kr"))
         setting_region = SMPC_AREA_KR;
      else if (!strcmp(var.value, "Asia (NTSC)") || !strcmp(var.value, "tw"))
         setting_region = SMPC_AREA_ASIA_NTSC;
      else if (!strcmp(var.value, "Asia (PAL)") || !strcmp(var.value, "as"))
         setting_region = SMPC_AREA_ASIA_PAL;
      else if (!strcmp(var.value, "Brazil") || !strcmp(var.value, "br"))
         setting_region = SMPC_AREA_CSA_NTSC;
      else if (!strcmp(var.value, "Latin America") || !strcmp(var.value, "la"))
         setting_region = SMPC_AREA_CSA_PAL;
   }

   var.key = "ech_ss_cart";

   if (environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &var) && var.value)
   {
      if (!strcmp(var.value, "Auto Detect") || !strcmp(var.value, "auto"))
         setting_cart = CART__RESERVED;
      else if (!strcmp(var.value, "None") || !strcmp(var.value, "none"))
         setting_cart = CART_NONE;
      else if (!strcmp(var.value, "Backup Memory") || !strcmp(var.value, "backup"))
         setting_cart = CART_BACKUP_MEM;
      else if (!strcmp(var.value, "Extended RAM (1MB)") || !strcmp(var.value, "extram1"))
         setting_cart = CART_EXTRAM_1M;
      else if (!strcmp(var.value, "Extended RAM (4MB)") || !strcmp(var.value, "extram4"))
         setting_cart = CART_EXTRAM_4M;
      else if (!strcmp(var.value, "The King of Fighters '95") || !strcmp(var.value, "kof95"))
         setting_cart = CART_KOF95;
      else if (!strcmp(var.value, "Ultraman: Hikari no Kyojin Densetsu") || !strcmp(var.value, "ultraman"))
         setting_cart = CART_ULTRAMAN;
   }

   var.key = "ech_ss_multitap_port1";

   if (environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &var) && var.value)
   {
      bool connected = false;
      if (!strcmp(var.value, "enabled"))
         connected = true;
      else if (!strcmp(var.value, "disabled"))
         connected = false;

      input_multitap( 1, connected );
   }


   var.key = "ech_ss_multitap_port2";

   if (environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &var) && var.value)
   {
      bool connected = false;
      if (!strcmp(var.value, "enabled"))
         connected = true;
      else if (!strcmp(var.value, "disabled"))
         connected = false;

      input_multitap( 2, connected );
   }

   var.key = "ech_ss_opposite_directions";

   if (environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &var) && var.value)
   {
      if (!strcmp(var.value, "enabled"))
         opposite_directions = true;
      else if (!strcmp(var.value, "disabled"))
         opposite_directions = false;
   }
   
   var.key = "ech_ss_midsync";

   if (environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &var) && var.value)
   {
      if (!strcmp(var.value, "enabled"))
         setting_midsync = true;
      else if (!strcmp(var.value, "disabled"))
         setting_midsync = false;
   }

   var.key = "ech_ss_autortc";

   if (environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &var) && var.value)
   {
      if (!strcmp(var.value, "enabled"))
         setting_smpc_autortc = 1;
      else if (!strcmp(var.value, "disabled"))
         setting_smpc_autortc = 0;
   }

   var.key = "ech_ss_autortc_lang";

   if (environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &var) && var.value)
   {
       if (!strcmp(var.value, "english"))
          setting_smpc_autortc_lang = 0;
       else if (!strcmp(var.value, "german"))
          setting_smpc_autortc_lang = 1;
       else if (!strcmp(var.value, "french"))
          setting_smpc_autortc_lang = 2;
       else if (!strcmp(var.value, "spanish"))
          setting_smpc_autortc_lang = 3;
       else if (!strcmp(var.value, "italian"))
          setting_smpc_autortc_lang = 4;
       else if (!strcmp(var.value, "japanese"))
          setting_smpc_autortc_lang = 5;
   }

   var.key = "ech_ss_horizontal_overscan";

   if (environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &var) && var.value)
   {
      h_mask = atoi(var.value);
   }

   var.key = "ech_ss_initial_scanline";

   if (environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &var) && var.value)
   {
      first_sl = atoi(var.value);
   }

   var.key = "ech_ss_last_scanline";

   if (environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &var) && var.value)
   {
      last_sl = atoi(var.value);
   }

   var.key = "ech_ss_initial_scanline_pal";

   if (environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &var) && var.value)
   {
      first_sl_pal = atoi(var.value);
   }

   var.key = "ech_ss_last_scanline_pal";

   if (environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &var) && var.value)
   {
      last_sl_pal = atoi(var.value);
   }

   var.key = "ech_ss_horizontal_blend";

   if (environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &var) && var.value)
   {
      bool newval = (!strcmp(var.value, "enabled"));
      DoHBlend = newval;
   }

   var.key = "ech_ss_analog_stick_deadzone";
   var.value = NULL;

   if ( environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &var) && var.value )
      input_set_deadzone_stick( atoi( var.value ) );

   var.key = "ech_ss_trigger_deadzone";
   var.value = NULL;

   if ( environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &var) && var.value )
      input_set_deadzone_trigger( atoi( var.value ) );

   var.key = "ech_ss_mouse_sensitivity";
   var.value = NULL;

   if ( environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &var) && var.value )
      input_set_mouse_sensitivity( atoi( var.value ) );

   var.key = "ech_ss_virtuagun_crosshair";
   var.value = NULL;

   if ( environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &var) && var.value )
   {
      if ( !strcmp(var.value, "Off") ) {
         setting_gun_crosshair = SETTING_GUN_CROSSHAIR_OFF;
      } else if ( !strcmp(var.value, "Cross") ) {
         setting_gun_crosshair = SETTING_GUN_CROSSHAIR_CROSS;
      } else if ( !strcmp(var.value, "Dot") ) {
         setting_gun_crosshair = SETTING_GUN_CROSSHAIR_DOT;
      }
   }

   var.key = "ech_ss_virtuagun_input";
   var.value = NULL;

   if ( environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &var) && var.value )
   {
      if ( !strcmp(var.value, "Touchscreen") ) {
         setting_gun_input = SETTING_GUN_INPUT_POINTER;
      } else {
         setting_gun_input = SETTING_GUN_INPUT_LIGHTGUN;
      }
   }

}

static bool ECHI_LoadGame( const char *name )
{
   unsigned cpucache_emumode;
   int cart_type;
   unsigned region;
   uint32 horrible_hacks = 0;

   // .. safe defaults
   region = SMPC_AREA_NA;
   cart_type = CART_BACKUP_MEM;
   cpucache_emumode = CPUCACHE_EMUMODE_DATA;

   // always set this.
   ECHGameInfo = &EmulatedSS;

   size_t name_len = strlen( name );

   // check for a valid file extension
   if ( name_len > 4 )
   {
      const char *ext = name + name_len - 4;

      // supported extension?
      if ((!strcasecmp( ext, ".ccd" )) ||
          (!strcasecmp( ext, ".chd" )) ||
          (!strcasecmp( ext, ".cue" )) ||
          (!strcasecmp( ext, ".toc" )) ||
          (!strcasecmp( ext, ".m3u" )) )
      {
         uint8 fd_id[16];
         char sgid[16 + 1] = { 0 };

         if ( disc_load_content( ECHGameInfo, name, fd_id, sgid, cdimagecache ) )
         {
            log_cb(RETRO_LOG_INFO, "Game ID is: %s\n", sgid );

            // test discs?
            bool discs_ok;
            if ( setting_disc_test ) {
               discs_ok = disc_test();
            } else {
               discs_ok = true; // OK!
            }

            if ( discs_ok )
            {
               disc_detect_region( &region );

               DB_Lookup(nullptr, sgid, fd_id, &region, &cart_type, &cpucache_emumode, &horrible_hacks );

               // forced region setting?
               if ( setting_region != 0 ) {
                  region = setting_region;
               }

               // forced cartridge setting?
               if ( setting_cart != CART__RESERVED ) {
                  cart_type = setting_cart;
               }

               // GO!
               if ( InitCommon( cpucache_emumode, cart_type, region, horrible_hacks ) )
               {
                  ECH_LoadGameCheats(NULL);
                  ECHMP_InstallReadPatches();

                  return true;
               }
               else
               {
                  // OK it's really bad. Probably don't have a BIOS if InitCommon
                  // fails. We can't continue as an emulator and will show a blank
                  // screen.

                  disc_cleanup();
                  ECHGameInfo = NULL;

                  return false;
               }

            }; // discs okay?

         }
         else
         {
            // Not the BIOS screen with an empty drive: the player asked for a game.
            SetBootError("Failed to open the Saturn disc image. The file is damaged or not supported.");
            disc_cleanup();
            ECHGameInfo = NULL;
            return false;
         }

      }; // supported extension?

   }; // valid name?

   //
   // Drop to BIOS

   disc_cleanup();

   // forced region setting?
   if ( setting_region != 0 ) {
      region = setting_region;
   }

   // forced cartridge setting?
   if ( setting_cart != CART__RESERVED ) {
      cart_type = setting_cart;
   }

   // Initialise with safe parameters
   if (!InitCommon( cpucache_emumode, cart_type, region, horrible_hacks ))
   {
      if (!boot_error_message[0])
         SetBootError("Failed to boot the Saturn disc. Check the BIOS and disc image.");
      ECHGameInfo = NULL;
      return false;
   }

   ECH_LoadGameCheats(NULL);
   ECHMP_InstallReadPatches();

   return true;
}

bool retro_load_game(const struct retro_game_info *info)
{
   char tocbasepath[4096];
   bool ret = false;

   SetBootError("");
   serialize_size = 0;

   if (!info || failed_init)
      return false;

   input_init_env( environ_cb );

   enum retro_pixel_format fmt = RETRO_PIXEL_FORMAT_XRGB8888;
   if (!environ_cb(RETRO_ENVIRONMENT_SET_PIXEL_FORMAT, &fmt))
      return false;

   extract_basename(retro_cd_base_name,       info->path, sizeof(retro_cd_base_name));
   extract_directory(retro_cd_base_directory, info->path, sizeof(retro_cd_base_directory));

   snprintf(tocbasepath, sizeof(tocbasepath), "%s%c%s.toc", retro_cd_base_directory, retro_slash, retro_cd_base_name);

   if (!strstr(tocbasepath, "cdrom://") && filestream_exists(tocbasepath))
      strlcpy(retro_cd_path, tocbasepath, sizeof(retro_cd_path));
   else
      strlcpy(retro_cd_path, info->path, sizeof(retro_cd_path));

   check_variables(true);
   //make sure shared memory cards and save states are enabled only at startup
   shared_intmemory = shared_intmemory_toggle;
   shared_backup = shared_backup_toggle;
   
   // Let's try to load the game. If this fails then things are very wrong.
   if (ECHI_LoadGame(retro_cd_path) == false)
   {
      if (!boot_error_message[0])
         SetBootError("Failed to boot the Saturn disc. Check the BIOS and disc image.");
      ECHGameInfo = NULL;
      return false;
   }

   ECH_LoadGameCheats(NULL);
   ECHMP_InstallReadPatches();

   alloc_surface();

#ifdef NEED_DEINTERLACER
   PrevInterlaced = false;
   deint.ClearState();
#endif

   input_init();

   boot = false;

   disc_select(disk_get_image_index());

   frame_count = 0;
   internal_frame_count = 0;

   struct retro_core_option_display option_display;
   option_display.visible = false;
   if (is_pal)
   {
      option_display.key = "ech_ss_initial_scanline";
      environ_cb(RETRO_ENVIRONMENT_SET_CORE_OPTIONS_DISPLAY, &option_display);
      option_display.key = "ech_ss_last_scanline";
      environ_cb(RETRO_ENVIRONMENT_SET_CORE_OPTIONS_DISPLAY, &option_display);
   }
   else
   {
      option_display.key = "ech_ss_initial_scanline_pal";
      environ_cb(RETRO_ENVIRONMENT_SET_CORE_OPTIONS_DISPLAY, &option_display);
      option_display.key = "ech_ss_last_scanline_pal";
      environ_cb(RETRO_ENVIRONMENT_SET_CORE_OPTIONS_DISPLAY, &option_display);
   }

   return true;
}

#ifdef EMUCORE_PGO_GENERATE
extern "C" void emucore_pgo_flush(void);
#endif

void retro_unload_game(void)
{
#ifdef EMUCORE_PGO_GENERATE
   emucore_pgo_flush();
#endif
   if(!ECHGameInfo)
      return;

   ECH_FlushGameCheats(0);

   CloseGame();

   if (ECHGameInfo->RMD)
   {
      delete ECHGameInfo->RMD;
      ECHGameInfo->RMD = NULL;
   }

   ECHMP_Kill();

   ECHGameInfo = NULL;

   disc_cleanup();

   retro_cd_base_directory[0] = '\0';
   retro_cd_path[0]           = '\0';
   retro_cd_base_name[0]      = '\0';
}

static uint64_t video_frames, audio_frames;
#define SOUND_CHANNELS 2

void retro_run(void)
{
   bool updated = false;
   bool hires_h_mode;
   unsigned overscan_mask;
   unsigned linevisfirst, linevislast;
   static unsigned width, height;
   static unsigned game_width, game_height;

   if (environ_cb(RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE, &updated) && updated)
      check_variables(false);

   linevisfirst   =  is_pal ? first_sl_pal : first_sl;
   linevislast    =  is_pal ? last_sl_pal : last_sl;

   // Keep the counters at 0 so that they don't display a bogus
   // value if this option is enabled later on
   frame_count = 0;
   internal_frame_count = 0;

   input_poll_cb();

   input_update(libretro_supports_bitmasks, input_state_cb );

   static int32 rects[ECH_SS_CORE_GEOMETRY_MAX_H];
   rects[0] = ~0;

   EmulateSpecStruct spec = {0};
   spec.surface = surf;
   spec.SoundRate = 44100;
   spec.LineWidths = rects;
   spec.SoundVolume = 1.0;
   spec.soundmultiplier = 1.0;
   spec.SoundBufSize = 0;
   spec.VideoFormatChanged = false;
   spec.SoundFormatChanged = false;

   EmulateSpecStruct *espec = (EmulateSpecStruct*)&spec;

   if (spec.SoundRate != last_sound_rate)
   {
      spec.SoundFormatChanged = true;
      last_sound_rate = spec.SoundRate;
   }

   Emulate(espec);

#ifdef NEED_DEINTERLACER
   if (spec.InterlaceOn)
   {
      if (!PrevInterlaced)
         deint.ClearState();

      deint.Process(spec.surface, spec.DisplayRect, spec.LineWidths, spec.InterlaceField);

      PrevInterlaced = true;

      spec.InterlaceOn = false;
      spec.InterlaceField = 0;
   }
   else
      PrevInterlaced = false;

#endif
   const void *fb      = NULL;
   const uint32_t *pix = surf->pixels;
   size_t pitch        = FB_WIDTH * sizeof(uint32_t);

   // An interlaced frame need not set the lines above the first visible one. A line that this field
   // does not set keeps its width of the last frame.
   const int32 line_width = rects[linevisfirst << PrevInterlaced];

   hires_h_mode   =  (line_width == 704) ? true : false;
   overscan_mask  =  (h_mask >> 1) << hires_h_mode;
   width          =  (line_width > 0) ? line_width - (h_mask << hires_h_mode) : game_width;
   height         =  (linevislast + 1 - linevisfirst) << PrevInterlaced;

   if (width != game_width || height != game_height)
   {
      struct retro_system_av_info av_info;

      // Change frontend resolution using  base width/height (+ overscan adjustments).
      // This avoids inconsistent frame scales when game switches between interlaced and non-interlaced modes.
      av_info.geometry.base_width   = 352 - h_mask;
      av_info.geometry.base_height  = linevislast + 1 - linevisfirst;
      av_info.geometry.max_width    = ECH_SS_CORE_GEOMETRY_MAX_W;
      av_info.geometry.max_height   = ECH_SS_CORE_GEOMETRY_MAX_H;
      av_info.geometry.aspect_ratio = ECH_SS_CORE_GEOMETRY_ASPECT_RATIO;
      environ_cb(RETRO_ENVIRONMENT_SET_GEOMETRY, &av_info);

      log_cb(RETRO_LOG_INFO, "Target framebuffer size : %dx%d\n", width, height);

      game_width  = width;
      game_height = height;

      input_set_geometry( width, height );
   }

   /* LED interface */
   if (led_state_cb)
      retro_led_interface();

   pix += surf->pitchinpix * (linevisfirst << PrevInterlaced) + overscan_mask;

   fb = pix;

   video_cb(fb, game_width, game_height, pitch);

   video_frames++;
   audio_frames += spec.SoundBufSize;

   int16_t *interbuf = (int16_t*)&IBuffer;

   audio_batch_cb(interbuf, spec.SoundBufSize);
}

void retro_get_system_info(struct retro_system_info *info)
{
#ifndef GIT_VERSION
#define GIT_VERSION ""
#endif
   memset(info, 0, sizeof(*info));
   info->library_name     = ECH_SS_CORE_NAME;
   info->library_version  = ECH_SS_CORE_VERSION GIT_VERSION;
   info->need_fullpath    = true;
   info->valid_extensions = ECH_SS_CORE_EXTENSIONS;
   info->block_extract    = false;
}

void retro_get_system_av_info(struct retro_system_av_info *info)
{
   memset(info, 0, sizeof(*info));
   info->timing.sample_rate    = 44100;
   info->geometry.base_width   = ECH_SS_CORE_GEOMETRY_BASE_W;
   info->geometry.base_height  = ECH_SS_CORE_GEOMETRY_BASE_H;
   info->geometry.max_width    = ECH_SS_CORE_GEOMETRY_MAX_W;
   info->geometry.max_height   = ECH_SS_CORE_GEOMETRY_MAX_H;
   info->geometry.aspect_ratio = ECH_SS_CORE_GEOMETRY_ASPECT_RATIO;

   if (retro_get_region() == RETRO_REGION_PAL)
      info->timing.fps            = 49.92012779552716; // master clock / (divider * line clocks * 313 lines)
   else
      info->timing.fps            = 59.82650314089141; // the same with 263 lines
}

void retro_deinit(void)
{
   delete surf;
   surf = NULL;
   serialize_size = 0;

   log_cb(RETRO_LOG_INFO, "[%s]: Samples / Frame: %.5f\n",
         ECH_SS_CORE_NAME, (double)audio_frames / video_frames);
   log_cb(RETRO_LOG_INFO, "[%s]: Estimated FPS: %.5f\n",
         ECH_SS_CORE_NAME, (double)video_frames * 44100 / audio_frames);

   libretro_supports_option_categories = false;
   libretro_supports_bitmasks = false;
}

unsigned retro_get_region(void)
{
   if (is_pal)
       return RETRO_REGION_PAL;  //Ben Swith PAL
   return RETRO_REGION_NTSC;
}

unsigned retro_api_version(void)
{
   return RETRO_API_VERSION;
}

void retro_set_environment(retro_environment_t cb)
{
   struct retro_vfs_interface_info vfs_iface_info;
   struct retro_led_interface led_interface = {0};
   environ_cb = cb;

   libretro_supports_option_categories = false;
   libretro_set_core_options(environ_cb,
           &libretro_supports_option_categories);

   vfs_iface_info.required_interface_version = 1;
   vfs_iface_info.iface                      = NULL;
   if (environ_cb(RETRO_ENVIRONMENT_GET_VFS_INTERFACE, &vfs_iface_info))
      filestream_vfs_init(&vfs_iface_info);

   environ_cb(RETRO_ENVIRONMENT_GET_LED_INTERFACE, &led_interface);
   if (led_interface.set_led_state && !led_state_cb)
      led_state_cb = led_interface.set_led_state;

   input_set_env(cb);
}

void retro_set_audio_sample(retro_audio_sample_t cb)
{
   audio_cb = cb;
}

void retro_set_audio_sample_batch(retro_audio_sample_batch_t cb)
{
   audio_batch_cb = cb;
}

void retro_set_input_poll(retro_input_poll_t cb)
{
   input_poll_cb = cb;
}

void retro_set_input_state(retro_input_state_t cb)
{
   input_state_cb = cb;
}

void retro_set_video_refresh(retro_video_refresh_t cb)
{
   video_cb = cb;
}

size_t retro_serialize_size(void)
{
   if (!ECHGameInfo)
      return 0;

   // Don't know yet?
   if ( serialize_size == 0 )
   {
      // Do a fake save to see.
      StateMem st;

      st.data           = NULL;
      st.loc            = 0;
      st.len            = 0;
      st.malloced       = 0;
      st.initial_malloc = 0;

      if ( ECHSS_SaveSM( &st, ECH_SS_CORE_VERSION_NUMERIC, NULL, NULL, NULL ) )
      {
         // Cache and tidy up.
         serialize_size = st.len;
         if (st.data)
            free(st.data);
      }
   }

   // Return cached value.
   return serialize_size;
}

bool retro_serialize(void *data, size_t size)
{
   if (!ECHGameInfo || !data || size == 0)
      return false;

   /* it seems that ECH-SS can realloc pointers sent to it?
      since we don't know the disposition of void* data (is it safe to realloc?) we have to manage a new buffer here */
   StateMem st;
   bool ret          = false;
   uint8_t *_dat     = (uint8_t*)malloc(size);
   if (!_dat)
      return false;

   st.data           = _dat;
   st.loc            = 0;
   st.len            = 0;
   st.malloced       = size;
   st.initial_malloc = 0;

   ret               = ECHSS_SaveSM(&st, ECH_SS_CORE_VERSION_NUMERIC, NULL, NULL, NULL);

   /* EmuCoreH: never hand the frontend uninitialised heap bytes or a truncated
      state. SaveSM may grow (realloc) the buffer or fail part way through. */
   if (!ret || !st.data || st.len > size)
   {
      free(st.data);
      return false;
   }
   memcpy(data, st.data, st.len);
   if (st.len < size)
      memset((uint8_t*)data + st.len, 0, size - st.len);
   free(st.data);
   return ret;
}

bool retro_unserialize(const void *data, size_t size)
{
   if (!ECHGameInfo || !data || size < 32)
      return false;

   StateMem st;

   st.data           = (uint8_t*)data;
   st.loc            = 0;
   st.len            = size;
   st.malloced       = 0;
   st.initial_malloc = 0;

   return ECHSS_LoadSM(&st, ECH_SS_CORE_VERSION_NUMERIC);
}

void *retro_get_memory_data(unsigned type)
{
   switch ( type & RETRO_MEMORY_MASK )
   {

   case RETRO_MEMORY_SYSTEM_RAM:
      return WorkRAM;

   }

   // not supported
   return NULL;
}

size_t retro_get_memory_size(unsigned type)
{
   switch ( type & RETRO_MEMORY_MASK )
   {

   case RETRO_MEMORY_SYSTEM_RAM:
      return sizeof(WorkRAM);

   }

   // not supported
   return 0;
}

void retro_cheat_reset(void)
{}

void retro_cheat_set(unsigned, bool, const char *)
{}

// Use a simpler approach to make sure that things go right for libretro.
const char *ECH_MakeFName(MakeFName_Type type, int id1, const char *cd1)
{
   static char fullpath[4096];

   fullpath[0] = '\0';

   switch (type)
   {
      case ECHMKF_SAV:
         snprintf(fullpath, sizeof(fullpath), "%s%c%s.%s",
               retro_save_directory,
               retro_slash,
               (!shared_intmemory) ? retro_cd_base_name : "ech_ss_saturn_libretro_shared",
               cd1);
         break;
      case ECHMKF_CART:
         snprintf(fullpath, sizeof(fullpath), "%s%c%s.%s",
               retro_save_directory,
               retro_slash,
               (!shared_backup) ? retro_cd_base_name : "ech_ss_saturn_libretro_shared",
               cd1);
         break;
      default:
         break;
      case ECHMKF_FIRMWARE:
         snprintf(fullpath, sizeof(fullpath), "%s%c%s", retro_base_directory,
               retro_slash, cd1);
         break;
   }

   return fullpath;
}

void ECHD_DispMessage(unsigned char *str)
{
   const char *strc = (const char*)str;
   struct retro_message msg =
   {
      strc,
      180
   };

   environ_cb(RETRO_ENVIRONMENT_SET_MESSAGE, &msg);
}

