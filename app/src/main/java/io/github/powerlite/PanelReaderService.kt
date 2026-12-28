package io.github.powerlite

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Intent
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import io.github.powerlite.meter.PanelFields
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

const val HOME_PACKAGE = "com.dji.home"

class PanelReaderService : AccessibilityService() {
    companion object {
        private val bound = MutableStateFlow(false)
        val connected = bound.asStateFlow()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sampling: Job? = null
    private var pending = false
    private val power by lazy { getSystemService(PowerManager::class.java) }
    private val lock by lazy { getSystemService(KeyguardManager::class.java) }
    private fun unlocked() = power.isInteractive && !lock.isKeyguardLocked

    override fun onServiceConnected() {
        bound.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (!bound.value || event.packageName != HOME_PACKAGE || !unlocked()) return
        pending = true
        if (sampling?.isActive == true) return
        sampling = scope.launch {
            do {
                pending = false
                if (!unlocked()) break
                val reading = withContext(Dispatchers.IO) {
                    val root = rootInActiveWindow ?: return@withContext null
                    if (root.packageName != HOME_PACKAGE) return@withContext null
                    parseReading(PanelFields.read(root))
                }
                if (!unlocked()) break
                if (reading != null) MeterStore.get(applicationContext).record(reading)
                // Continue on a static dashboard. Else wait for the next DJI window update.
                if (reading == null && !pending) break
                delay(2000)
            } while (isActive)
        }
    }

    override fun onInterrupt() {
        sampling?.cancel()
    }

    override fun onUnbind(intent: Intent): Boolean {
        bound.value = false
        onInterrupt()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        bound.value = false
        scope.cancel()
        super.onDestroy()
    }
}
