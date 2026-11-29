package com.goosecoree.goosecore

import android.app.ActivityManager
import android.app.Application
import android.os.Build
import android.os.Process
import com.goosecoree.goosecore.core.AppAnalytics
import com.goosecoree.goosecore.core.AppIconManager
import com.goosecoree.goosecore.core.BackupSessionGate
import com.goosecoree.goosecore.core.CrashLogger
import com.goosecoree.goosecore.core.EmulatorBridge
import com.goosecoree.goosecore.core.FeatureGate
import com.goosecoree.goosecore.data.AppPreferences
import com.goosecoree.goosecore.data.RemoteContentCatalogRepository
import com.goosecoree.goosecore.data.drive.DriveBackupArchive
import com.goosecoree.goosecore.data.drive.DriveBackupException
import com.goosecoree.goosecore.data.drive.DriveBackupWork
import com.goosecoree.goosecore.discord.DiscordIntegration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class GooseCoreApp : Application() {
    internal val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // The Discord SDK helper must not initialize the emulator-side application graph.
        val processName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            getProcessName()
        } else {
            getSystemService(ActivityManager::class.java)?.runningAppProcesses
                ?.firstOrNull { it.pid == Process.myPid() }
                ?.processName
        }
        if (processName?.endsWith(":discord") == true) return
        // CrashLogger must be the very first thing — it catches crashes in all subsequent init steps
        CrashLogger.init(this)
        AppAnalytics.initialize(this)
        if (DriveBackupArchive.hasPendingRecovery(this)) applicationScope.launch {
            try { BackupSessionGate.whileStopped { DriveBackupArchive(this@GooseCoreApp).recoverPending() } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                // VM startup performs the same recovery under the gate before it can open cards.
                if ((error as? DriveBackupException)?.reason != "busy") {
                    android.util.Log.w("DriveBackup", "Pending restore recovery will be retried before VM startup")
                }
            }
        }
        AppIconManager.applyProIcon(this, AppPreferences(this).getProUnlockedSync())
        DriveBackupWork.resumePending(this)
        EmulatorBridge.initializeOnce(this)
        // Warm the remote catalogs as early as possible so the cheat and texture
        // screens open with a fresh cache instead of depending on the first
        // network request made while the user is already looking at them.
        if (FeatureGate.isEnabled(this)) {
            applicationScope.launch {
                try {
                    val repository = RemoteContentCatalogRepository(this@GooseCoreApp)
                    repository.loadCheatCatalog()
                    repository.loadTextureCatalog()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    android.util.Log.w("GooseCore", "Catalog prefetch failed", error)
                }
            }
        }
        DiscordIntegration.initialize(this)
    }
}
