// SPDX-License-Identifier: GPL-2.0-or-later
// Runs on any host. An in-memory file system replaces libretro-common's file streams:
//   clang++ -std=c++11 -Wall -Wextra -I core-saturn -I core-saturn/libretro-common/include \
//     core-saturn/tests/save_writer_test.cpp -o save_writer_test && ./save_writer_test
#include "save_writer.h"

#include <atomic>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <map>

#define CHECK(condition) do { if (!(condition)) { \
   std::fprintf(stderr, "%s:%d: %s\n", __FILE__, __LINE__, #condition); std::exit(1); } } while (0)

typedef std::vector<uint8_t> Bytes;

struct RFILE { std::string path; };

enum Fault { NONE, OPEN, SHORT_WRITE, FLUSH, CLOSE, RENAME };
static std::atomic<int> fault(NONE);
static std::atomic<int> renames(0);
static std::mutex disk_mutex;
static std::map<std::string, Bytes> disk;

RFILE* filestream_open(const char* path, unsigned, unsigned)
{
   if (fault == OPEN)
      return NULL;
   std::lock_guard<std::mutex> lock(disk_mutex);
   disk[path].clear();
   return new RFILE{path};
}
int64_t filestream_write(RFILE* file, const void* data, int64_t size)
{
   const uint8_t* bytes = static_cast<const uint8_t*>(data);
   if (fault == SHORT_WRITE)
      size /= 2;
   std::lock_guard<std::mutex> lock(disk_mutex);
   disk[file->path].assign(bytes, bytes + size);
   return size;
}
int filestream_flush(RFILE*) { return fault == FLUSH ? -1 : 0; }
int filestream_close(RFILE* file) { delete file; return fault == CLOSE ? -1 : 0; }
int filestream_delete(const char* path)
{
   std::lock_guard<std::mutex> lock(disk_mutex);
   return disk.erase(path) ? 0 : -1;
}
int filestream_rename(const char* from, const char* to)
{
   if (fault == RENAME)
      return -1;
   std::lock_guard<std::mutex> lock(disk_mutex);
   disk[to] = disk[from];
   disk.erase(from);
   renames++;
   return 0;
}

static bool WaitForFailure(SaveWriter& writer, SaveWriter::Slot slot)
{
   for (int i = 0; i < 2000; i++)
   {
      if (writer.TakeFailure(slot))
         return true;
      std::this_thread::sleep_for(std::chrono::milliseconds(1));
   }
   return false;
}

int main()
{
   const Bytes old_save(32768, 0x11), new_save(32768, 0x22);

   // Every failing step keeps the previous save, removes the staged file and is reported once.
   for (int f = OPEN; f <= RENAME; f++)
   {
      SaveWriter writer;
      disk.clear();
      disk["game.bkr"] = old_save;
      writer.SetStored(SaveWriter::INTERNAL_MEMORY, old_save);
      fault = f;
      writer.Post(SaveWriter::INTERNAL_MEMORY, "game.bkr", new_save);
      CHECK(WaitForFailure(writer, SaveWriter::INTERNAL_MEMORY));
      CHECK(!writer.TakeFailure(SaveWriter::INTERNAL_MEMORY));
      CHECK(disk.size() == 1 && disk["game.bkr"] == old_save);

      // The retry posts the same contents and must not be mistaken for an unchanged save.
      fault = NONE;
      writer.Post(SaveWriter::INTERNAL_MEMORY, "game.bkr", new_save);
      CHECK(writer.Finish());
      CHECK(disk.size() == 1 && disk["game.bkr"] == new_save);
   }

   // A failure during the final write is visible to the caller.
   {
      SaveWriter writer;
      fault = RENAME;
      writer.Post(SaveWriter::CLOCK, "game.smpc", Bytes(12, 1));
      CHECK(!writer.Finish());
      fault = NONE;
   }

   // Unchanged contents are not written again; slots are independent.
   {
      SaveWriter writer;
      disk.clear();
      renames = 0;
      writer.SetStored(SaveWriter::INTERNAL_MEMORY, old_save);
      writer.Post(SaveWriter::INTERNAL_MEMORY, "game.bkr", old_save);
      writer.Post(SaveWriter::CARTRIDGE, "game.bcr", Bytes(524288, 3));
      writer.Post(SaveWriter::CLOCK, "game.smpc", Bytes(12, 4));
      CHECK(writer.Finish());
      CHECK(renames == 2 && disk.size() == 2);
      CHECK(disk["game.bcr"] == Bytes(524288, 3) && disk["game.smpc"] == Bytes(12, 4));

      // The writer is reusable for the next disc and has forgotten the previous one.
      writer.Post(SaveWriter::INTERNAL_MEMORY, "other.bkr", old_save);
      CHECK(writer.Finish());
      CHECK(disk["other.bkr"] == old_save);
   }

   // Rapid posts always end with the newest contents on disk.
   {
      SaveWriter writer;
      for (int i = 0; i < 2000; i++)
         writer.Post(SaveWriter::INTERNAL_MEMORY, "game.bkr", Bytes(64, (uint8_t)i));
      CHECK(writer.Finish());
      CHECK(disk["game.bkr"] == Bytes(64, (uint8_t)1999));
   }

   std::puts("Saturn save writer: atomic replace, failure reports, retry and ordering passed");
}
