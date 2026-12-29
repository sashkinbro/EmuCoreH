// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh

import android.app.Application
import android.app.ActivityManager
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.os.Trace
import android.util.Log
import com.sbro.emucoreh.core.AppAnalytics
import com.sbro.emucoreh.core.AppIconManager
import com.sbro.emucoreh.core.AppMotion
import com.sbro.emucoreh.core.BackupSessionGate
import com.sbro.emucoreh.core.CrashLogger
import com.sbro.emucoreh.core.EmulatorBridge
import com.sbro.emucoreh.core.FormerCoreNames
import com.sbro.emucoreh.data.AppPreferences
import com.sbro.emucoreh.data.PlayTimeRepository
import com.sbro.emucoreh.data.PlayTimeWrites
import com.sbro.emucoreh.data.drive.DriveBackupArchive
import com.sbro.emucoreh.data.drive.DriveBackupException
import com.sbro.emucoreh.data.drive.DriveBackupWork
import com.sbro.emucoreh.discord.DiscordIntegration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class EmuCoreHApp : Application() {
    internal val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        val startupStartedNanos = SystemClock.elapsedRealtimeNanos()
        // The Discord SDK helper must not initialize the emulator-side application graph.
        val processName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            getProcessName()
        } else {
            getSystemService(ActivityManager::class.java)?.runningAppProcesses
                ?.firstOrNull { it.pid == Process.myPid() }?.processName
        }
        if (processName?.endsWith(":discord") == true) return
        // CrashLogger must be the very first thing — it catches crashes in all
        // subsequent init steps. Release builds keep it too: a tester build has
        // to leave the reason a game failed to start in files/logs/crash.log.
        startupStep("crash_logger") { CrashLogger.init(this) }
        // Before anything opens a folder or a setting of a core.
        startupStep("former_core_names") { FormerCoreNames.migrateApp(this) }
        // Close play sessions a killed process left open, at their last heartbeat. Queued on the
        // play-time writer ahead of any new session; sessions of this process are never touched.
        val processStartedAtMs = System.currentTimeMillis()
        PlayTimeWrites.scope.launch {
            val _ = runCatching { PlayTimeRepository(this@EmuCoreHApp).recoverOpenSessions(processStartedAtMs) }
        }
        if (DriveBackupArchive.hasPendingRecovery(this)) applicationScope.launch {
            try { BackupSessionGate.whileStopped { DriveBackupArchive(this@EmuCoreHApp).recoverPending() } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                // VM startup performs the same recovery under the gate before it can open cards.
                if ((error as? DriveBackupException)?.reason != "busy") {
                    if (BuildConfig.DEBUG) Log.w("DriveBackup", "Pending restore recovery will be retried before VM startup")
                }
            }
        }
        startupStep("analytics") { AppAnalytics.initialize(this) }
        startupStep("app_icon") { AppIconManager.applyProIcon(this, AppPreferences(this).getProUnlockedSync()) }
        startupStep("pending_backup") { DriveBackupWork.resumePending(this) }
        startupStep("emulator_bridge") { EmulatorBridge.initializeOnce(this) }
        startupStep("discord") { DiscordIntegration.initialize(this) }
        AppMotion.install(this, AppPreferences(this).getAnimationSpeedsSync())
        // One line per launch, in release builds too: without it, a process that
        // dies before the first screen leaves nothing but the APP START banner,
        // and there is no way to tell how far startup got or how long it took.
        CrashLogger.logStep(
            "Startup",
            "application ready elapsedMs=${(SystemClock.elapsedRealtimeNanos() - startupStartedNanos) / 1_000_000}"
        )
    }

    private inline fun startupStep(name: String, block: () -> Unit) {
        if (!BuildConfig.DEBUG) {
            block()
            return
        }
        val started = SystemClock.elapsedRealtimeNanos()
        Trace.beginSection("AppStartup:$name")
        try { block() }
        finally {
            Trace.endSection()
            Log.i("AppStartup", "$name elapsedMs=${(SystemClock.elapsedRealtimeNanos() - started) / 1_000_000}")
        }
    }
}
