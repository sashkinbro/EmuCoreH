// SPDX-License-Identifier: GPL-2.0-or-later
// Background writer for the console's battery-backed files.
//
// The emulation thread hands over a complete copy of the memory. The worker writes it to
// "<path>.tmp", syncs it and renames it over the previous file, so a killed process leaves
// either the previous save or the new one, never a truncated file. Every step is checked, and
// a failure is reported back so the caller can retry.
#ifndef EMUCOREH_SATURN_SAVE_WRITER_H
#define EMUCOREH_SATURN_SAVE_WRITER_H

#include <streams/file_stream.h>

#include <stdint.h>
#include <condition_variable>
#include <mutex>
#include <string>
#include <thread>
#include <utility>
#include <vector>

inline bool ReplaceSaveFile(const std::string& path, const std::vector<uint8_t>& data)
{
   const std::string staged = path + ".tmp";
   RFILE* file = filestream_open(staged.c_str(), RETRO_VFS_FILE_ACCESS_WRITE, RETRO_VFS_FILE_ACCESS_HINT_NONE);

   if (!file)
      return false;

   const int64_t size = (int64_t)data.size();
   bool written = filestream_write(file, data.data(), size) == size && filestream_flush(file) == 0;

   written = filestream_close(file) == 0 && written;
   if (written && filestream_rename(staged.c_str(), path.c_str()) == 0)
      return true;

   filestream_delete(staged.c_str());
   return false;
}

class SaveWriter
{
   public:
      enum Slot { INTERNAL_MEMORY, CARTRIDGE, CLOCK, SLOT_COUNT };

      ~SaveWriter() { Finish(); }

      // The contents already on disk; posting the same bytes again writes nothing.
      void SetStored(Slot slot, std::vector<uint8_t> data)
      {
         std::lock_guard<std::mutex> lock(mutex);
         slots[slot].stored = std::move(data);
      }

      void Post(Slot slot, const std::string& path, std::vector<uint8_t> data)
      {
         std::lock_guard<std::mutex> lock(mutex);
         State& state = slots[slot];

         if (data == state.stored)
            return;

         state.path = path;
         state.stored = std::move(data);
         state.pending = true;
         if (!worker.joinable())
         {
            stopping = false;
            worker = std::thread(&SaveWriter::Run, this);
         }
         wake.notify_one();
      }

      // True once for every failed write.
      bool TakeFailure(Slot slot)
      {
         std::lock_guard<std::mutex> lock(mutex);
         const bool failed = slots[slot].failed;

         slots[slot].failed = false;
         return failed;
      }

      // Writes everything posted so far and forgets the stored contents.
      // Returns false when a write failed and was not reported yet.
      bool Finish()
      {
         {
            std::lock_guard<std::mutex> lock(mutex);
            stopping = true;
            wake.notify_one();
         }
         if (worker.joinable())
            worker.join();

         bool complete = true;
         for (int i = 0; i < SLOT_COUNT; i++)
         {
            complete = complete && !slots[i].failed;
            slots[i] = State();
         }
         return complete;
      }

   private:
      struct State
      {
         std::string path;
         std::vector<uint8_t> stored;
         bool pending = false;
         bool failed = false;
      };

      void Run()
      {
         std::unique_lock<std::mutex> lock(mutex);

         for (;;)
         {
            int next = 0;
            while (next < SLOT_COUNT && !slots[next].pending)
               next++;

            if (next == SLOT_COUNT)
            {
               if (stopping)
                  return;
               wake.wait(lock);
               continue;
            }

            State& state = slots[next];
            const std::string path = state.path;
            const std::vector<uint8_t> data = state.stored;
            state.pending = false;

            lock.unlock();
            const bool written = ReplaceSaveFile(path, data);
            lock.lock();

            // Newer contents posted meanwhile are written by the next pass.
            if (written)
               state.failed = false;
            else if (!state.pending)
            {
               state.failed = true;
               state.stored.clear();
            }
         }
      }

      std::mutex mutex;
      std::condition_variable wake;
      std::thread worker;
      bool stopping = false;
      State slots[SLOT_COUNT];
};

#endif
