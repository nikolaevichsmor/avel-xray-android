package io.github.nikolaevichsmor.avel

import android.app.Application
import android.system.Os
import io.github.nikolaevichsmor.avel.data.StateRepository
import io.github.nikolaevichsmor.avel.update.AppUpdateManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import libv2ray.Libv2ray

class AvelApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var repository: StateRepository
        private set

    override fun onCreate() {
        super.onCreate()
        // Set before Libv2ray triggers libgojni.so load so Go runtime respects caps.
        try {
            Os.setenv("GOMEMLIMIT", "96MiB", false)
            Os.setenv("GOGC", "75", false)
        } catch (_: Exception) {
        }
        repository = StateRepository(this)
        Libv2ray.initCoreEnv(filesDir.absolutePath, "")
        appScope.launch {
            AppUpdateManager.cleanupOldApks(this@AvelApp)
        }
    }
}
