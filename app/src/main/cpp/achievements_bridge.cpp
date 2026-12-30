// SPDX-FileCopyrightText: 2026 SBRO
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
//
// RetroAchievements bridge for the Android frontend.
//
// rcheevos' rc_client is driven from the emulation thread: one do_frame per
// emulated frame. A worker thread executes the HTTP requests and handles their
// responses, all calls into the client under one mutex. Kotlin polls the JSON
// state and event queue and owns the account token persistence.

#include <jni.h>
#include "storage_vfs.h"

#include <android/log.h>

#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstdio>
#include <cctype>
#include <cstring>
#include <deque>
#include <mutex>
#include <string>
#include <thread>

#include <libretro.h>

extern "C" void* EmuCoreHGetMemoryData(unsigned id);
extern "C" size_t EmuCoreHGetMemorySize(unsigned id);
extern "C" void* EmuCoreHEchDcSymbol(const char* name);
extern "C" void* EmuCoreHRunningCoreSymbol(const char* name);
extern "C" int EmuCoreHRunningCoreId();

#include "achievement_overlay.h"
#include "rc_api_request.h"
#include "rc_client.h"
#include "rc_consoles.h"
#include "rc_error.h"
#include "rc_hash.h"
#include "rc_libretro.h"

#define RA_TAG "EmuCoreH-RA"
#include "release_logging.h"
#define RALOGI(...) EMUCOREH_LOG_INFO(RA_TAG, __VA_ARGS__)
#define RALOGW(...) EMUCOREH_LOG_WARN(RA_TAG, __VA_ARGS__)
#define RALOGE(...) EMUCOREH_LOG_ERROR(RA_TAG, __VA_ARGS__)

namespace {

// ---------------------------------------------------------------------------
// Java HTTP bridge
// ---------------------------------------------------------------------------
JavaVM* g_vm = nullptr;
jclass g_http_class = nullptr;
jclass g_http_response_class = nullptr;
jmethodID g_http_request_method = nullptr;
jfieldID g_http_status_field = nullptr;
jfieldID g_http_body_field = nullptr;

struct PendingHttpRequest
{
  std::string url;
  std::string post_data;
  std::string content_type;
  rc_client_server_callback_t callback = nullptr;
  void* callback_data = nullptr;
};

struct HttpResponse
{
  std::string body;
  int status = RC_API_SERVER_RESPONSE_CLIENT_ERROR;
};

// ---------------------------------------------------------------------------
// Client state
// ---------------------------------------------------------------------------
struct AchievementsState
{
  std::recursive_mutex mutex;
  rc_client_t* client = nullptr;
  rc_libretro_memory_regions_t memory_regions{};
  bool memory_initialized = false;
  // A core whose memory is not one plain block reads it itself.
  uint32_t (*read_core_memory)(uint32_t address, uint8_t* buffer, uint32_t size) = nullptr;
  bool enabled = false;
  bool hardcore = false;
  // A state or a cheat was used since the start of the game: this session is not hardcore any more.
  bool session_helped = false;
  // The session is started again at the same moment of the game, for another renderer.
  bool session_restarts = false;
  // A game runs in the core. Without one its memory must not be touched.
  bool session_running = false;
  bool unofficial = false;
  bool encore = false;
  std::string last_error;
  bool unsupported_image = false;
  std::deque<std::string> events;
  std::atomic<bool> has_game{false};
  std::atomic<int64_t> last_frame{0};
  bool login_pending = false;
  int login_result = RC_OK;
  int load_result = RC_OK;
  // From the start of a load until its result: there is nothing to evaluate yet,
  // and the mutex may be held for long while the definitions are being parsed.
  std::atomic<bool> loading{false};
  uintptr_t load_generation = 0;

  // What is shown during play: the switches and the indicators as they stand.
  bool leaderboard_popups = true;
  bool indicators = true;
  bool trackers = true;
  bool sound_effects = true;
  ra_overlay::Table overlay;

  // HTTP worker.
  std::thread http_thread;
  std::mutex http_mutex;
  std::condition_variable http_cv;
  std::deque<PendingHttpRequest> http_queue;
  bool http_stopping = false;
  bool http_started = false;
};

AchievementsState g_state;

std::string JsonEscape(const char* value)
{
  if (value == nullptr)
    return {};

  std::string out;
  out.reserve(std::strlen(value));
  for (const char* p = value; *p != '\0'; ++p)
  {
    const unsigned char ch = static_cast<unsigned char>(*p);
    switch (ch)
    {
      case '"': out += "\\\""; break;
      case '\\': out += "\\\\"; break;
      case '\n': out += "\\n"; break;
      case '\r': out += "\\r"; break;
      case '\t': out += "\\t"; break;
      default:
        if (ch < 0x20)
        {
          char buffer[8];
          std::snprintf(buffer, sizeof(buffer), "\\u%04x", ch);
          out += buffer;
        }
        else
        {
          out += static_cast<char>(ch);
        }
        break;
    }
  }
  return out;
}

void AppendJsonString(std::string* out, const char* value)
{
  *out += '"';
  *out += JsonEscape(value);
  *out += '"';
}

void PushEvent(const std::string& event)
{
  constexpr size_t MAX_EVENTS = 64;
  if (g_state.events.size() >= MAX_EVENTS)
    g_state.events.pop_front();
  g_state.events.push_back(event);
}

void PushSimpleEvent(const char* type)
{
  std::string event = "{\"type\":\"";
  event += type;
  event += "\"}";
  PushEvent(event);
}

// ---------------------------------------------------------------------------
// Memory access
// ---------------------------------------------------------------------------
void GetCoreMemoryInfo(uint32_t id, rc_libretro_core_memory_info_t* info)
{
  info->data = static_cast<uint8_t*>(EmuCoreHGetMemoryData(id));
  info->size = (info->data != nullptr) ? EmuCoreHGetMemorySize(id) : 0;
}

uint32_t ReadMemory(uint32_t address, uint8_t* buffer, uint32_t num_bytes, rc_client_t*)
{
  // Every call into rc_client is made with g_state.mutex held.
  if (g_state.read_core_memory != nullptr)
    return g_state.read_core_memory(address, buffer, num_bytes);
  if (!g_state.memory_initialized)
    return 0;

  return rc_libretro_memory_read(&g_state.memory_regions, address, buffer, num_bytes);
}

// ---------------------------------------------------------------------------
// HTTP worker
// ---------------------------------------------------------------------------
void PerformJavaRequest(JNIEnv* env, const PendingHttpRequest& request, HttpResponse* response)
{
  if (env == nullptr || g_http_class == nullptr || g_http_response_class == nullptr ||
      g_http_request_method == nullptr)
    return;

  jstring url = env->NewStringUTF(request.url.c_str());
  jstring post_data = request.post_data.empty() ? nullptr : env->NewStringUTF(request.post_data.c_str());
  jstring content_type = request.content_type.empty() ? nullptr : env->NewStringUTF(request.content_type.c_str());

  jobject result = env->CallStaticObjectMethod(g_http_class, g_http_request_method, url, post_data,
                                               content_type);
  if (env->ExceptionCheck())
  {
    env->ExceptionDescribe();
    env->ExceptionClear();
    result = nullptr;
  }

  if (result != nullptr)
  {
    response->status = env->GetIntField(result, g_http_status_field);
    auto body = static_cast<jbyteArray>(env->GetObjectField(result, g_http_body_field));
    if (body != nullptr)
    {
      const jsize length = env->GetArrayLength(body);
      response->body.resize(static_cast<size_t>(length));
      if (length > 0)
        env->GetByteArrayRegion(body, 0, length, reinterpret_cast<jbyte*>(response->body.data()));
      env->DeleteLocalRef(body);
    }
    env->DeleteLocalRef(result);
  }

  if (url != nullptr)
    env->DeleteLocalRef(url);
  if (post_data != nullptr)
    env->DeleteLocalRef(post_data);
  if (content_type != nullptr)
    env->DeleteLocalRef(content_type);
}

int64_t NowMs()
{
  return std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();
}

// rcheevos sends an unlock that didn't get through again after up to two minutes, but only when it is called. No frames
// call it while the game is paused or closed.
void IdleWithoutFrames()
{
  if (g_state.has_game.load(std::memory_order_relaxed) &&
      NowMs() - g_state.last_frame.load(std::memory_order_relaxed) < 1000)
    return;

  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  if (g_state.client != nullptr && g_state.enabled)
    rc_client_idle(g_state.client);
}

void HttpWorkerMain()
{
  static constexpr int64_t TIME_FOR_RETRIES_MS = 180000;
  int64_t retries_until = 0;

  JNIEnv* env = nullptr;
  if (g_vm != nullptr && g_vm->AttachCurrentThread(&env, nullptr) != JNI_OK)
    env = nullptr;

  for (;;)
  {
    PendingHttpRequest request;
    {
      std::unique_lock<std::mutex> lock(g_state.http_mutex);
      const auto has_work = [] { return g_state.http_stopping || !g_state.http_queue.empty(); };
      if (NowMs() >= retries_until)
        g_state.http_cv.wait(lock, has_work);
      else
        g_state.http_cv.wait_for(lock, std::chrono::seconds(1), has_work);
      if (g_state.http_stopping && g_state.http_queue.empty())
        break;
      if (!g_state.http_queue.empty())
      {
        request = std::move(g_state.http_queue.front());
        g_state.http_queue.pop_front();
      }
    }
    if (request.callback == nullptr)
    {
      IdleWithoutFrames();
      continue;
    }

    HttpResponse response;
    PerformJavaRequest(env, request, &response);
    if (response.status < 0 || response.status == 429 || response.status >= 500)
      retries_until = NowMs() + TIME_FOR_RETRIES_MS;

    // Answers are handled here and not in the frame of the game: parsing the
    // definitions of a large set takes longer than a frame.
    std::lock_guard<std::recursive_mutex> state_lock(g_state.mutex);
    {
      std::lock_guard<std::mutex> lock(g_state.http_mutex);
      if (g_state.http_stopping)
        break;
    }
    rc_api_server_response_t server_response{};
    server_response.body = response.body.c_str();
    server_response.body_length = response.body.size();
    server_response.http_status_code = response.status;
    request.callback(&server_response, request.callback_data);
  }

  if (env != nullptr && g_vm != nullptr)
    g_vm->DetachCurrentThread();
}

void StartHttpWorkerLocked()
{
  if (g_state.http_started)
    return;
  g_state.http_started = true;
  g_state.http_stopping = false;
  g_state.http_thread = std::thread(HttpWorkerMain);
}

// Without g_state.mutex: the worker may be waiting for it to handle an answer.
void StopHttpWorker()
{
  std::thread worker;
  {
    std::lock_guard<std::recursive_mutex> state_lock(g_state.mutex);
    if (!g_state.http_started)
      return;
    std::lock_guard<std::mutex> lock(g_state.http_mutex);
    g_state.http_stopping = true;
    g_state.http_queue.clear();
    worker = std::move(g_state.http_thread);
  }
  g_state.http_cv.notify_all();
  if (worker.joinable())
    worker.join();
  std::lock_guard<std::recursive_mutex> state_lock(g_state.mutex);
  std::lock_guard<std::mutex> lock(g_state.http_mutex);
  g_state.http_queue.clear();
  g_state.http_started = false;
}

void ServerCall(const rc_api_request_t* request, rc_client_server_callback_t callback, void* callback_data,
                rc_client_t*)
{
  if (request == nullptr || request->url == nullptr || callback == nullptr)
    return;

  PendingHttpRequest pending;
  pending.url = request->url;
  if (request->post_data != nullptr)
    pending.post_data = request->post_data;
  if (request->content_type != nullptr)
    pending.content_type = request->content_type;
  pending.callback = callback;
  pending.callback_data = callback_data;

  StartHttpWorkerLocked();
  {
    std::lock_guard<std::mutex> lock(g_state.http_mutex);
    g_state.http_queue.push_back(std::move(pending));
  }
  g_state.http_cv.notify_one();
}

// ---------------------------------------------------------------------------
// Events
// ---------------------------------------------------------------------------
const char* AchievementBucketName(uint8_t bucket)
{
  switch (bucket)
  {
    case RC_CLIENT_ACHIEVEMENT_BUCKET_LOCKED: return "locked";
    case RC_CLIENT_ACHIEVEMENT_BUCKET_UNLOCKED: return "unlocked";
    case RC_CLIENT_ACHIEVEMENT_BUCKET_UNSUPPORTED: return "unsupported";
    case RC_CLIENT_ACHIEVEMENT_BUCKET_UNOFFICIAL: return "unofficial";
    case RC_CLIENT_ACHIEVEMENT_BUCKET_RECENTLY_UNLOCKED: return "recently_unlocked";
    case RC_CLIENT_ACHIEVEMENT_BUCKET_ACTIVE_CHALLENGE: return "active_challenge";
    case RC_CLIENT_ACHIEVEMENT_BUCKET_ALMOST_THERE: return "almost_there";
    case RC_CLIENT_ACHIEVEMENT_BUCKET_UNSYNCED: return "unsynced";
    default: return "unknown";
  }
}

// RetroAchievements injects a zero-point "Warning: Unknown Emulator" entry into
// the core list for clients it does not trust. It must never appear in the UI.
bool IsUnsupportedEmulatorWarning(const rc_client_achievement_t* achievement)
{
  if (achievement == nullptr)
    return false;
  if (achievement->id == 101000001)
    return true;
  if (achievement->title != nullptr && strcmp(achievement->title, "Warning: Unknown Emulator") == 0)
    return true;
  return achievement->description != nullptr &&
         strstr(achievement->description, "Hardcore unlocks cannot be earned") != nullptr;
}

void ShowAchievementIndicator(int kind, const rc_client_achievement_t* achievement)
{
  if (achievement == nullptr || IsUnsupportedEmulatorWarning(achievement))
    return;

  char badge[256] = "";
  rc_client_achievement_get_image_url(achievement, RC_CLIENT_ACHIEVEMENT_STATE_UNLOCKED, badge, sizeof(badge));
  g_state.overlay.Show(kind, achievement->id, achievement->title,
                       kind == ra_overlay::PROGRESS ? achievement->measured_progress : "", badge);
}

void PushLeaderboardEvent(const char* type, const rc_client_leaderboard_t* leaderboard, const std::string& more = {})
{
  std::string json = "{\"type\":\"";
  json += type;
  json += "\",\"id\":" + std::to_string(leaderboard->id);
  json += ",\"title\":";
  AppendJsonString(&json, leaderboard->title);
  json += more;
  json += "}";
  PushEvent(json);
}

std::string IndicatorJson(const ra_overlay::Item& item)
{
  static const char* const KINDS[ra_overlay::KIND_COUNT] = {"challenge", "progress", "tracker"};
  std::string json = "{\"type\":\"indicator\",\"kind\":\"";
  json += KINDS[item.kind];
  json += "\",\"id\":" + std::to_string(item.id);
  json += ",\"active\":";
  json += item.active ? "true" : "false";
  json += ",\"title\":";
  AppendJsonString(&json, item.title.c_str());
  json += ",\"text\":";
  AppendJsonString(&json, item.text.c_str());
  json += ",\"badgeUrl\":";
  AppendJsonString(&json, item.badge.c_str());
  json += "}";
  return json;
}

void EventHandler(const rc_client_event_t* event, rc_client_t* client)
{
  if (event == nullptr)
    return;

  switch (event->type)
  {
    case RC_CLIENT_EVENT_ACHIEVEMENT_TRIGGERED:
    {
      const rc_client_achievement_t* achievement = event->achievement;
      if (achievement == nullptr || IsUnsupportedEmulatorWarning(achievement))
        break;

      char badge[256] = "";
      rc_client_achievement_get_image_url(achievement, RC_CLIENT_ACHIEVEMENT_STATE_UNLOCKED, badge, sizeof(badge));

      std::string json = "{\"type\":\"achievement_triggered\",\"id\":";
      json += std::to_string(achievement->id);
      json += ",\"title\":";
      AppendJsonString(&json, achievement->title);
      json += ",\"description\":";
      AppendJsonString(&json, achievement->description);
      json += ",\"points\":" + std::to_string(achievement->points);
      json += ",\"badgeUrl\":";
      AppendJsonString(&json, badge);
      json += "}";
      PushEvent(json);
      break;
    }

    case RC_CLIENT_EVENT_GAME_COMPLETED:
    {
      const rc_client_game_t* game = rc_client_get_game_info(client);
      std::string json = "{\"type\":\"game_completed\",\"title\":";
      AppendJsonString(&json, game != nullptr ? game->title : "");
      json += ",\"hardcore\":";
      json += rc_client_get_hardcore_enabled(client) ? "true" : "false";
      json += "}";
      PushEvent(json);
      break;
    }

    case RC_CLIENT_EVENT_SERVER_ERROR:
    {
      const rc_client_server_error_t* error = event->server_error;
      const std::string message = (error != nullptr && error->error_message != nullptr) ? error->error_message : "";
      g_state.last_error = message;
      std::string json = "{\"type\":\"server_error\",\"message\":";
      AppendJsonString(&json, message.c_str());
      json += "}";
      PushEvent(json);
      break;
    }

    case RC_CLIENT_EVENT_DISCONNECTED:
      PushSimpleEvent("disconnected");
      break;

    case RC_CLIENT_EVENT_RECONNECTED:
      PushSimpleEvent("reconnected");
      break;

    case RC_CLIENT_EVENT_RESET:
      // Enabling hardcore mode mid-game invalidates the current session.
      rc_client_reset(client);
      g_state.overlay.Clear();
      PushSimpleEvent("hardcore_reset");
      break;

    case RC_CLIENT_EVENT_ACHIEVEMENT_CHALLENGE_INDICATOR_SHOW:
      ShowAchievementIndicator(ra_overlay::CHALLENGE, event->achievement);
      break;

    case RC_CLIENT_EVENT_ACHIEVEMENT_CHALLENGE_INDICATOR_HIDE:
      if (event->achievement != nullptr)
        g_state.overlay.Hide(ra_overlay::CHALLENGE, event->achievement->id);
      break;

    case RC_CLIENT_EVENT_ACHIEVEMENT_PROGRESS_INDICATOR_SHOW:
    case RC_CLIENT_EVENT_ACHIEVEMENT_PROGRESS_INDICATOR_UPDATE:
      ShowAchievementIndicator(ra_overlay::PROGRESS, event->achievement);
      break;

    case RC_CLIENT_EVENT_ACHIEVEMENT_PROGRESS_INDICATOR_HIDE:
      g_state.overlay.Hide(ra_overlay::PROGRESS, 0);
      break;

    // A tracker changes with every frame: only its newest text is kept until it is asked for.
    case RC_CLIENT_EVENT_LEADERBOARD_TRACKER_SHOW:
    case RC_CLIENT_EVENT_LEADERBOARD_TRACKER_UPDATE:
      if (event->leaderboard_tracker != nullptr)
      {
        g_state.overlay.Show(ra_overlay::TRACKER, event->leaderboard_tracker->id, "",
                             event->leaderboard_tracker->display, "");
      }
      break;

    case RC_CLIENT_EVENT_LEADERBOARD_TRACKER_HIDE:
      if (event->leaderboard_tracker != nullptr)
        g_state.overlay.Hide(ra_overlay::TRACKER, event->leaderboard_tracker->id);
      break;

    case RC_CLIENT_EVENT_LEADERBOARD_STARTED:
      if (g_state.leaderboard_popups && event->leaderboard != nullptr)
        PushLeaderboardEvent("leaderboard_started", event->leaderboard);
      break;

    case RC_CLIENT_EVENT_LEADERBOARD_FAILED:
      if (g_state.leaderboard_popups && event->leaderboard != nullptr)
        PushLeaderboardEvent("leaderboard_failed", event->leaderboard);
      break;

    case RC_CLIENT_EVENT_LEADERBOARD_SUBMITTED:
      // Its sound plays without the popup.
      if ((g_state.leaderboard_popups || g_state.sound_effects) && event->leaderboard != nullptr)
      {
        std::string more = ",\"score\":";
        AppendJsonString(&more, event->leaderboard->tracker_value);
        PushLeaderboardEvent("leaderboard_submitted", event->leaderboard, more);
      }
      break;

    case RC_CLIENT_EVENT_LEADERBOARD_SCOREBOARD:
      if (g_state.leaderboard_popups && event->leaderboard != nullptr && event->leaderboard_scoreboard != nullptr)
      {
        std::string more = ",\"score\":";
        AppendJsonString(&more, event->leaderboard_scoreboard->submitted_score);
        more += ",\"rank\":" + std::to_string(event->leaderboard_scoreboard->new_rank);
        more += ",\"entries\":" + std::to_string(event->leaderboard_scoreboard->num_entries);
        PushLeaderboardEvent("leaderboard_scoreboard", event->leaderboard, more);
      }
      break;

    default:
      break;
  }
}

void LoginCallback(int result, const char* error_message, rc_client_t* client, void*)
{
  g_state.login_pending = false;
  g_state.login_result = result;
  if (result == RC_OK)
  {
    g_state.last_error.clear();
    const rc_client_user_t* user = rc_client_get_user_info(client);
    std::string json = "{\"type\":\"login_success\",\"username\":";
    AppendJsonString(&json, user != nullptr ? user->username : "");
    json += "}";
    PushEvent(json);
  }
  else
  {
    g_state.last_error = error_message != nullptr ? error_message : "Login failed";
    std::string json = "{\"type\":\"login_failed\",\"message\":";
    AppendJsonString(&json, g_state.last_error.c_str());
    json += "}";
    PushEvent(json);
  }
}

void LoadGameCallback(int result, const char* error_message, rc_client_t* client, void* generation)
{
  // The end of a load that another one has replaced says nothing about the new one.
  if (reinterpret_cast<uintptr_t>(generation) != g_state.load_generation)
    return;
  g_state.loading.store(false, std::memory_order_relaxed);
  g_state.load_result = result;
  g_state.unsupported_image = result == RC_NO_GAME_LOADED;
  if (result == RC_OK)
  {
    g_state.last_error.clear();
    const rc_client_game_t* game = rc_client_get_game_info(client);
    char badge[512] = "";
    if (game != nullptr)
      rc_client_game_get_image_url(game, badge, sizeof(badge));
    std::string json = "{\"type\":\"game_loaded\",\"id\":";
    json += std::to_string(game != nullptr ? game->id : 0);
    json += ",\"title\":";
    AppendJsonString(&json, game != nullptr ? game->title : "");
    json += ",\"badgeUrl\":";
    AppendJsonString(&json, badge);
    json += ",\"hardcoreEnded\":";
    json += g_state.hardcore && g_state.session_helped && rc_client_has_achievements(client) ? "true" : "false";
    json += "}";
    PushEvent(json);
  }
  else
  {
    g_state.last_error = error_message != nullptr ? error_message : "Game load failed";
    std::string json = "{\"type\":\"game_load_failed\",\"message\":";
    AppendJsonString(&json, g_state.last_error.c_str());
    json += "}";
    PushEvent(json);
  }
}

// ---------------------------------------------------------------------------
// Client lifecycle
// ---------------------------------------------------------------------------
void EnsureHashSupportLocked()
{
  static bool hash_support_initialized = false;
  if (hash_support_initialized)
    return;

  hash_support_initialized = true;
  // Use the same direct SAF descriptors as the core, including PBP hashing.
  static retro_vfs_interface_info vfs{3, nullptr};
  GetStorageVfs(&vfs);
  rc_hash_filereader reader{};
  reader.open = [](const char *path) -> void * { return vfs.iface->open(path, RETRO_VFS_FILE_ACCESS_READ, 0); };
  reader.seek = [](void *file, int64_t offset, int origin) {
    const int whence = origin == SEEK_SET ? RETRO_VFS_SEEK_POSITION_START :
        origin == SEEK_CUR ? RETRO_VFS_SEEK_POSITION_CURRENT : RETRO_VFS_SEEK_POSITION_END;
    vfs.iface->seek(static_cast<retro_vfs_file_handle *>(file), offset, whence);
  };
  reader.tell = [](void *file) -> int64_t { return vfs.iface->tell(static_cast<retro_vfs_file_handle *>(file)); };
  reader.read = [](void *file, void *buffer, size_t size) -> size_t {
    const int64_t count = vfs.iface->read(static_cast<retro_vfs_file_handle *>(file), buffer, size);
    return count > 0 ? static_cast<size_t>(count) : 0;
  };
  reader.close = [](void *file) { vfs.iface->close(static_cast<retro_vfs_file_handle *>(file)); };
  rc_hash_init_custom_filereader(&reader);

  // rcheevos itself reads only CUE and GDI. The core opens every format it plays, CHD and CDI too.
  rc_hash_cdreader disc{};
  disc.open_track = reinterpret_cast<rc_hash_cdreader_open_track_handler>(
    EmuCoreHEchDcSymbol("emucoreh_disc_track_open"));
  disc.read_sector = reinterpret_cast<rc_hash_cdreader_read_sector_handler>(
    EmuCoreHEchDcSymbol("emucoreh_disc_track_read"));
  disc.close_track = reinterpret_cast<rc_hash_cdreader_close_track_handler>(
    EmuCoreHEchDcSymbol("emucoreh_disc_track_close"));
  disc.first_track_sector = reinterpret_cast<rc_hash_cdreader_first_track_sector_handler>(
    EmuCoreHEchDcSymbol("emucoreh_disc_track_start"));
  if (disc.open_track != nullptr && disc.read_sector != nullptr && disc.close_track != nullptr &&
      disc.first_track_sector != nullptr)
    rc_hash_init_custom_cdreader(&disc);
  else
    rc_hash_init_default_cdreader();
}

void ApplyHardcoreLocked()
{
  if (g_state.client != nullptr)
    rc_client_set_hardcore_enabled(g_state.client, g_state.hardcore && !g_state.session_helped ? 1 : 0);
}

void EnsureClientLocked()
{
  if (g_state.client != nullptr)
    return;

  EnsureHashSupportLocked();
  g_state.client = rc_client_create(ReadMemory, ServerCall);
  if (g_state.client == nullptr)
  {
    RALOGE("rc_client_create failed");
    return;
  }

  rc_client_set_event_handler(g_state.client, EventHandler);
  ApplyHardcoreLocked();
  rc_client_set_unofficial_enabled(g_state.client, g_state.unofficial ? 1 : 0);
  rc_client_set_encore_mode_enabled(g_state.client, g_state.encore ? 1 : 0);
}

void ReleaseMemoryLocked()
{
  if (g_state.memory_initialized)
  {
    rc_libretro_memory_destroy(&g_state.memory_regions);
    g_state.memory_initialized = false;
  }
  g_state.read_core_memory = nullptr;
  std::memset(&g_state.memory_regions, 0, sizeof(g_state.memory_regions));
}

bool HardcoreGameLocked()
{
  if (g_state.client == nullptr || !g_state.enabled || !g_state.has_game.load(std::memory_order_relaxed) ||
      g_state.loading.load(std::memory_order_relaxed) || !rc_client_get_hardcore_enabled(g_state.client))
    return false;
  const rc_client_game_t* game = rc_client_get_game_info(g_state.client);
  return game != nullptr && game->id != 0 && rc_client_has_achievements(g_state.client);
}

uint32_t RunningConsoleLocked()
{
  switch (EmuCoreHRunningCoreId())
  {
    case 0:
      return RC_CONSOLE_DREAMCAST;
    case 1:
    {
      const auto console = reinterpret_cast<uint32_t (*)()>(EmuCoreHRunningCoreSymbol("emucoreh_achievements_console"));
      return console != nullptr ? console() : RC_CONSOLE_UNKNOWN;
    }
    case 3:
      return RC_CONSOLE_SATURN;
    default:
      return RC_CONSOLE_UNKNOWN; // Model 3 is not on RetroAchievements
  }
}

// The core tells which bytes identify the game it runs: it has already found the ROM in its archive and
// opened the disc, in every format it plays.
bool RunningGameHashLocked(char hash[33])
{
  using Receiver = void (*)(const uint8_t*, size_t, void*);
  const auto identity = reinterpret_cast<bool (*)(Receiver, void*)>(
    EmuCoreHRunningCoreSymbol("emucoreh_achievements_identity"));
  hash[0] = '\0';
  if (identity == nullptr)
    return false;
  return identity([](const uint8_t* bytes, size_t size, void* context) {
    // For the Mega Drive this is the plain MD5 of the bytes, and so it is for the other consoles of these cores.
    if (!rc_hash_generate_from_buffer(static_cast<char*>(context), RC_CONSOLE_MEGA_DRIVE, bytes, size))
      static_cast<char*>(context)[0] = '\0';
  }, hash) && hash[0] != '\0';
}

void ForgetGameLocked()
{
  g_state.has_game.store(false, std::memory_order_relaxed);
  g_state.loading.store(false, std::memory_order_relaxed);
  ++g_state.load_generation; // a load that is still running reports to nobody
  g_state.unsupported_image = false;
  g_state.last_error.clear();
  if (g_state.client != nullptr)
    rc_client_unload_game(g_state.client);
  g_state.overlay.Clear();
  ReleaseMemoryLocked();
}

}  // namespace

// ---------------------------------------------------------------------------
// Exported to native_bridge.cpp
// ---------------------------------------------------------------------------
extern "C" void EmuCoreHAchievementsInitializeJava(JNIEnv* env)
{
  if (env == nullptr)
    return;

  jclass response_class = env->FindClass("com/sbro/emucoreh/core/AchievementsHttpResponse");
  if (response_class == nullptr)
  {
    RALOGE("AchievementsHttpResponse class not found");
    env->ExceptionClear();
    return;
  }
  g_http_response_class = static_cast<jclass>(env->NewGlobalRef(response_class));
  env->DeleteLocalRef(response_class);
  if (g_http_response_class == nullptr)
    return;

  g_http_status_field = env->GetFieldID(g_http_response_class, "statusCode", "I");
  g_http_body_field = env->GetFieldID(g_http_response_class, "body", "[B");

  jclass http_class = env->FindClass("com/sbro/emucoreh/core/AchievementsHttp");
  if (http_class == nullptr)
  {
    RALOGE("AchievementsHttp class not found");
    env->ExceptionClear();
    return;
  }
  g_http_class = static_cast<jclass>(env->NewGlobalRef(http_class));
  env->DeleteLocalRef(http_class);
  if (g_http_class == nullptr)
    return;

  g_http_request_method = env->GetStaticMethodID(
    g_http_class, "request",
    "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Lcom/sbro/emucoreh/core/AchievementsHttpResponse;");
}

extern "C" void EmuCoreHAchievementsSetJavaVm(JavaVM* vm)
{
  g_vm = vm;
}

extern "C" void EmuCoreHAchievementsOnFrame()
{
  g_state.last_frame.store(NowMs(), std::memory_order_relaxed);
  if (!g_state.has_game.load(std::memory_order_relaxed) || g_state.loading.load(std::memory_order_relaxed))
    return;

  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  if (g_state.client == nullptr || !g_state.enabled || !g_state.has_game.load(std::memory_order_relaxed))
    return;

  rc_client_do_frame(g_state.client);
}

extern "C" void EmuCoreHAchievementsOnSessionStart()
{
  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  g_state.session_running = true;
}

extern "C" void EmuCoreHAchievementsOnSessionEnd()
{
  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  g_state.session_running = false;
  ForgetGameLocked();
  if (!g_state.session_restarts)
    g_state.session_helped = false;
  ApplyHardcoreLocked();
}

// Hardcore play forbids states and cheats. Before the game is known they are allowed, and then the
// session goes on without hardcore.
extern "C" bool EmuCoreHAchievementsAllowHelp()
{
  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  return g_state.session_restarts || !HardcoreGameLocked();
}

extern "C" void EmuCoreHAchievementsOnHelp()
{
  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  if (g_state.session_restarts)
    return;
  g_state.session_helped = true;
  ApplyHardcoreLocked();
}

extern "C" void EmuCoreHAchievementsOnStateLoaded()
{
  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  EmuCoreHAchievementsOnHelp();
  // The counters belong to the play before the state: going on with them could unlock what was not done.
  if (g_state.client != nullptr && g_state.has_game.load(std::memory_order_relaxed) &&
      !g_state.loading.load(std::memory_order_relaxed))
  {
    rc_client_deserialize_progress(g_state.client, nullptr);
    g_state.overlay.Clear();
  }
}

extern "C" void EmuCoreHAchievementsShutdown()
{
  StopHttpWorker();
  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  if (g_state.client != nullptr)
  {
    rc_client_destroy(g_state.client);
    g_state.client = nullptr;
  }
  g_state.overlay.Clear();
  ReleaseMemoryLocked();
  g_state.has_game.store(false, std::memory_order_relaxed);
  g_state.loading.store(false, std::memory_order_relaxed);
  g_state.unsupported_image = false;
  g_state.last_error.clear();
}

// ---------------------------------------------------------------------------
// JNI
// ---------------------------------------------------------------------------
extern "C" JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_achievementsSetEnabled(JNIEnv*, jobject, jboolean enabled)
{
  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  g_state.enabled = enabled == JNI_TRUE;
  if (g_state.enabled && !g_state.has_game.load(std::memory_order_relaxed))
    EnsureClientLocked();
}

extern "C" JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_achievementsSetHardcore(JNIEnv*, jobject, jboolean enabled)
{
  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  g_state.hardcore = enabled == JNI_TRUE;
  // Hardcore counts from the start of a game. Turned on in the middle of one, it begins with the next.
  if (!g_state.hardcore || !g_state.has_game.load(std::memory_order_relaxed))
    ApplyHardcoreLocked();
  else if (g_state.client != nullptr && !rc_client_get_hardcore_enabled(g_state.client))
    g_state.session_helped = true;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_achievementsHardcoreGame(JNIEnv*, jobject)
{
  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  return HardcoreGameLocked() ? JNI_TRUE : JNI_FALSE;
}

// Between the two calls the state of the game is only carried over, which is no help to the player.
extern "C" JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_achievementsSetSessionRestarts(JNIEnv*, jobject, jboolean restarts)
{
  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  g_state.session_restarts = restarts == JNI_TRUE;
  if (!g_state.session_restarts && !g_state.session_running)
    g_state.session_helped = false;
}

extern "C" JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_achievementsSetUnofficial(JNIEnv*, jobject, jboolean enabled)
{
  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  g_state.unofficial = enabled == JNI_TRUE;
  if (g_state.client != nullptr)
    rc_client_set_unofficial_enabled(g_state.client, g_state.unofficial ? 1 : 0);
}

extern "C" JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_achievementsSetEncore(JNIEnv*, jobject, jboolean enabled)
{
  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  g_state.encore = enabled == JNI_TRUE;
  if (g_state.client != nullptr)
    rc_client_set_encore_mode_enabled(g_state.client, g_state.encore ? 1 : 0);
}

namespace {

jstring LoginWithCredentials(JNIEnv* env, jobject, jstring user, jstring secret, bool use_token)
{
  if (user == nullptr || secret == nullptr)
    return nullptr;

  const char* user_chars = env->GetStringUTFChars(user, nullptr);
  const char* secret_chars = env->GetStringUTFChars(secret, nullptr);
  if (user_chars == nullptr || secret_chars == nullptr)
  {
    if (user_chars != nullptr)
      env->ReleaseStringUTFChars(user, user_chars);
    if (secret_chars != nullptr)
      env->ReleaseStringUTFChars(secret, secret_chars);
    return nullptr;
  }

  const std::string user_value = user_chars;
  const std::string secret_value = secret_chars;
  env->ReleaseStringUTFChars(user, user_chars);
  env->ReleaseStringUTFChars(secret, secret_chars);

  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  EnsureClientLocked();
  if (g_state.client == nullptr)
    return nullptr;

  // The token is given anew with every game, as there may have been no connection before.
  const rc_client_user_t* logged_in = rc_client_get_user_info(g_state.client);
  if (use_token && (logged_in != nullptr || g_state.login_pending))
    return logged_in != nullptr ? env->NewStringUTF(logged_in->token != nullptr ? logged_in->token : "") : nullptr;

  StartHttpWorkerLocked();
  g_state.login_pending = true;
  if (use_token)
    rc_client_begin_login_with_token(g_state.client, user_value.c_str(), secret_value.c_str(), LoginCallback, nullptr);
  else
    rc_client_begin_login_with_password(g_state.client, user_value.c_str(), secret_value.c_str(), LoginCallback,
                                        nullptr);

  const rc_client_user_t* info = rc_client_get_user_info(g_state.client);
  return info != nullptr ? env->NewStringUTF(info->token != nullptr ? info->token : "") : nullptr;
}

}  // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_achievementsLoginWithPassword(JNIEnv* env, jobject thiz, jstring user,
                                                                           jstring password)
{
  return LoginWithCredentials(env, thiz, user, password, false);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_achievementsLoginWithToken(JNIEnv* env, jobject thiz, jstring user,
                                                                        jstring token)
{
  return LoginWithCredentials(env, thiz, user, token, true);
}

extern "C" JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_achievementsLogout(JNIEnv*, jobject)
{
  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  if (g_state.client != nullptr)
    rc_client_logout(g_state.client);
  g_state.overlay.Clear();
  g_state.login_pending = false;
}

extern "C" JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_achievementsLoadGame(JNIEnv* env, jobject, jstring path)
{
  if (path == nullptr)
    return;

  const char* chars = env->GetStringUTFChars(path, nullptr);
  if (chars == nullptr)
    return;
  const std::string game_path = chars;
  env->ReleaseStringUTFChars(path, chars);
  if (game_path.empty())
    return;

  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  EnsureClientLocked();
  const uint32_t console = RunningConsoleLocked();
  if (g_state.client == nullptr || !g_state.session_running || console == RC_CONSOLE_UNKNOWN)
    return;
  ApplyHardcoreLocked();
  g_state.loading.store(true, std::memory_order_relaxed);
  ++g_state.load_generation;

  // The core has to be running for SYSTEM_RAM to be readable.
  ReleaseMemoryLocked();
  g_state.read_core_memory = reinterpret_cast<uint32_t (*)(uint32_t, uint8_t*, uint32_t)>(
    EmuCoreHRunningCoreSymbol("emucoreh_achievements_read"));
  if (g_state.read_core_memory == nullptr &&
      rc_libretro_memory_init(&g_state.memory_regions, nullptr, GetCoreMemoryInfo, console))
    g_state.memory_initialized = true;
  g_state.last_error.clear();
  g_state.overlay.Clear();
  g_state.unsupported_image = false;
  g_state.load_result = RC_OK;

  StartHttpWorkerLocked();
  // The disc is read by the core and playlists by the filereader installed above;
  // both resolve SAF paths and their sibling files via the frontend VFS.
  void* const generation = reinterpret_cast<void*>(g_state.load_generation);
  char hash[33];
  if (RunningGameHashLocked(hash))
    rc_client_begin_load_game(g_state.client, hash, LoadGameCallback, generation);
  else if (console == RC_CONSOLE_DREAMCAST)
    rc_client_begin_identify_and_load_game(g_state.client, console, game_path.c_str(), nullptr, 0,
                                         LoadGameCallback, generation);
  else
    LoadGameCallback(RC_NO_GAME_LOADED, "The game could not be identified", g_state.client, generation);
  g_state.has_game.store(true, std::memory_order_relaxed);
}

extern "C" JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_achievementsUnloadGame(JNIEnv*, jobject)
{
  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  ForgetGameLocked();
}

extern "C" JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_achievementsPump(JNIEnv*, jobject)
{
  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  if (g_state.client != nullptr && g_state.has_game.load(std::memory_order_relaxed) && g_state.enabled)
    rc_client_idle(g_state.client);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_achievementsStateJson(JNIEnv* env, jobject)
{
  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  rc_client_t* client = g_state.client;
  const rc_client_user_t* user = client != nullptr ? rc_client_get_user_info(client) : nullptr;
  const rc_client_game_t* game = client != nullptr ? rc_client_get_game_info(client) : nullptr;
  if (game != nullptr && game->id == 0)
    game = nullptr;
  rc_client_user_game_summary_t summary{};
  if (client != nullptr)
    rc_client_get_user_game_summary(client, &summary);

  // Keep the totals consistent with the filtered achievement list.
  uint32_t warning_total = 0;
  uint32_t warning_unlocked = 0;
  if (client != nullptr)
  {
    rc_client_achievement_list_t* warning_list = rc_client_create_achievement_list(
      client, RC_CLIENT_ACHIEVEMENT_CATEGORY_CORE, RC_CLIENT_ACHIEVEMENT_LIST_GROUPING_PROGRESS);
    if (warning_list != nullptr)
    {
      for (uint32_t bucket_index = 0; bucket_index < warning_list->num_buckets; ++bucket_index)
      {
        const rc_client_achievement_bucket_t& bucket = warning_list->buckets[bucket_index];
        for (size_t i = 0; i < bucket.num_achievements; ++i)
        {
          const rc_client_achievement_t* achievement = bucket.achievements[i];
          if (!IsUnsupportedEmulatorWarning(achievement))
            continue;
          ++warning_total;
          if (achievement->state == RC_CLIENT_ACHIEVEMENT_STATE_UNLOCKED)
            ++warning_unlocked;
        }
      }
      rc_client_destroy_achievement_list(warning_list);
    }
  }
  long total_achievements = static_cast<long>(summary.num_core_achievements) - static_cast<long>(warning_total);
  if (total_achievements < 0)
    total_achievements = 0;
  long unlocked_achievements =
    static_cast<long>(summary.num_unlocked_achievements) - static_cast<long>(warning_unlocked);
  if (unlocked_achievements < 0)
    unlocked_achievements = 0;

  char rich_presence[256] = "";
  if (client != nullptr && game != nullptr)
    rc_client_get_rich_presence_message(client, rich_presence, sizeof(rich_presence));

  std::string json = "{";
  json += "\"available\":true";
  json += ",\"enabled\":";
  json += g_state.enabled ? "true" : "false";
  json += ",\"hardcore\":";
  json += g_state.hardcore ? "true" : "false";
  json += ",\"hardcoreActive\":";
  json += client != nullptr && rc_client_get_hardcore_enabled(client) ? "true" : "false";
  json += ",\"loading\":";
  json += g_state.loading.load(std::memory_order_relaxed) ? "true" : "false";
  json += ",\"unofficial\":";
  json += g_state.unofficial ? "true" : "false";
  json += ",\"encore\":";
  json += g_state.encore ? "true" : "false";
  json += ",\"loggedIn\":";
  json += user != nullptr ? "true" : "false";
  json += ",\"gameLoaded\":";
  json += game != nullptr ? "true" : "false";
  json += ",\"unsupportedImage\":";
  json += g_state.unsupported_image ? "true" : "false";
  json += ",\"loadState\":";
  json += std::to_string(client != nullptr ? rc_client_get_load_game_state(client) : 0);
  json += ",\"loadCanBeRetried\":";
  json += (g_state.load_result == RC_NO_RESPONSE ||
           (g_state.load_result == RC_LOGIN_REQUIRED && g_state.login_result == RC_NO_RESPONSE)) ? "true" : "false";
  json += ",\"richPresence\":";
  AppendJsonString(&json, rich_presence);
  json += ",\"lastError\":";
  AppendJsonString(&json, g_state.last_error.c_str());
  json += ",\"user\":";
  if (user != nullptr)
  {
    char avatar[512] = "";
    rc_client_user_get_image_url(user, avatar, sizeof(avatar));
    json += "{\"username\":";
    AppendJsonString(&json, user->username);
    json += ",\"displayName\":";
    AppendJsonString(&json, user->display_name);
    json += ",\"token\":";
    AppendJsonString(&json, user->token);
    json += ",\"score\":" + std::to_string(user->score);
    json += ",\"scoreSoftcore\":" + std::to_string(user->score_softcore);
    json += ",\"avatarUrl\":";
    AppendJsonString(&json, avatar);
    json += "}";
  }
  else
  {
    json += "null";
  }
  json += ",\"game\":";
  if (game != nullptr)
  {
    char badge[512] = "";
    rc_client_game_get_image_url(game, badge, sizeof(badge));
    json += "{\"id\":" + std::to_string(game->id);
    json += ",\"consoleId\":" + std::to_string(game->console_id);
    json += ",\"title\":";
    AppendJsonString(&json, game->title);
    json += ",\"badgeUrl\":";
    AppendJsonString(&json, badge);
    json += "}";
  }
  else
  {
    json += "null";
  }
  json += ",\"summary\":{\"total\":" + std::to_string(total_achievements);
  json += ",\"unlocked\":" + std::to_string(unlocked_achievements);
  json += ",\"unsupported\":" + std::to_string(summary.num_unsupported_achievements);
  json += ",\"points\":" + std::to_string(summary.points_core);
  json += ",\"pointsUnlocked\":" + std::to_string(summary.points_unlocked);
  json += ",\"beatenTime\":" + std::to_string(static_cast<long long>(summary.beaten_time));
  json += ",\"completedTime\":" + std::to_string(static_cast<long long>(summary.completed_time));
  json += "}}";
  return env->NewStringUTF(json.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_achievementsAchievementsJson(JNIEnv* env, jobject)
{
  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  if (g_state.client == nullptr)
    return env->NewStringUTF("[]");

  rc_client_achievement_list_t* list = rc_client_create_achievement_list(
    g_state.client, RC_CLIENT_ACHIEVEMENT_CATEGORY_CORE, RC_CLIENT_ACHIEVEMENT_LIST_GROUPING_PROGRESS);
  if (list == nullptr)
    return env->NewStringUTF("[]");

  std::string json = "[";
  bool first_item = true;
  for (uint32_t bucket_index = 0; bucket_index < list->num_buckets; ++bucket_index)
  {
    const rc_client_achievement_bucket_t& bucket = list->buckets[bucket_index];
    for (size_t i = 0; i < bucket.num_achievements; ++i)
    {
      const rc_client_achievement_t* achievement = bucket.achievements[i];
      if (achievement == nullptr || IsUnsupportedEmulatorWarning(achievement))
        continue;

      char badge[512] = "";
      char badge_locked[512] = "";
      rc_client_achievement_get_image_url(achievement, achievement->state, badge, sizeof(badge));
      rc_client_achievement_get_image_url(achievement, RC_CLIENT_ACHIEVEMENT_STATE_INACTIVE, badge_locked,
                                          sizeof(badge_locked));

      if (!first_item)
        json += ",";
      first_item = false;
      json += "{\"id\":" + std::to_string(achievement->id);
      json += ",\"title\":";
      AppendJsonString(&json, achievement->title);
      json += ",\"description\":";
      AppendJsonString(&json, achievement->description);
      json += ",\"points\":" + std::to_string(achievement->points);
      json += ",\"state\":" + std::to_string(achievement->state);
      json += ",\"bucket\":";
      AppendJsonString(&json, AchievementBucketName(achievement->bucket));
      json += ",\"unlocked\":" + std::string(achievement->state == RC_CLIENT_ACHIEVEMENT_STATE_UNLOCKED ? "true" : "false");
      json += ",\"unlockTime\":" + std::to_string(static_cast<long long>(achievement->unlock_time));
      json += ",\"measuredProgress\":";
      AppendJsonString(&json, achievement->measured_progress);
      json += ",\"measuredPercent\":" + std::to_string(achievement->measured_percent);
      json += ",\"rarity\":" + std::to_string(achievement->rarity);
      json += ",\"type\":" + std::to_string(achievement->type);
      json += ",\"badgeUrl\":";
      AppendJsonString(&json, badge);
      json += ",\"badgeLockedUrl\":";
      AppendJsonString(&json, badge_locked);
      json += "}";
    }
  }
  json += "]";

  rc_client_destroy_achievement_list(list);
  return env->NewStringUTF(json.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_achievementsSetOverlayOptions(
    JNIEnv*, jobject, jboolean leaderboardPopups, jboolean indicators, jboolean trackers, jboolean soundEffects)
{
  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  g_state.leaderboard_popups = leaderboardPopups == JNI_TRUE;
  g_state.sound_effects = soundEffects == JNI_TRUE;
  if (!g_state.indicators && indicators == JNI_TRUE)
  {
    g_state.overlay.Resend(ra_overlay::CHALLENGE);
    g_state.overlay.Resend(ra_overlay::PROGRESS);
  }
  if (!g_state.trackers && trackers == JNI_TRUE)
    g_state.overlay.Resend(ra_overlay::TRACKER);
  g_state.indicators = indicators == JNI_TRUE;
  g_state.trackers = trackers == JNI_TRUE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_sbro_emucoreh_core_NativeCoreBridge_achievementsPollEventsJson(JNIEnv* env, jobject)
{
  std::lock_guard<std::recursive_mutex> lock(g_state.mutex);
  std::string json = "[";
  const auto add = [&json](const std::string& event) {
    if (json.size() > 1)
      json += ",";
    json += event;
  };
  if (g_state.overlay.TakeCleared())
    add("{\"type\":\"indicators_clear\"}");
  for (const std::string& event : g_state.events)
    add(event);
  g_state.events.clear();
  const bool wanted[ra_overlay::KIND_COUNT] = {g_state.indicators, g_state.indicators, g_state.trackers};
  g_state.overlay.Take(wanted, [&add](const ra_overlay::Item& item) { add(IndicatorJson(item)); });
  json += "]";
  return env->NewStringUTF(json.c_str());
}
