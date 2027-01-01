package org.frknkrc44.hma_oss.zygote.util

import android.util.Log
import java.io.File
import java.util.concurrent.TimeUnit

object ChiribanaBridge {
    private const val TAG = "HMA-Chiribana"
    private const val API_BINARY = "/data/adb/modules/chiribana_api/bin/chiribana-api"
    private const val MODULE_ID = "hma_oss_zygisk"
    private const val EVENT_CONFIG = "hma_oss_zygisk:config.changed"

    fun emitConfigChanged(section: String) {
        emit(
            EVENT_CONFIG,
            "{\"section\":\"$section\"}",
        )
    }

    private fun emit(event: String, payload: String) {
        try {
            val binary = File(API_BINARY)
            if (!binary.exists() || !binary.canExecute()) return
            val process = ProcessBuilder(
                API_BINARY,
                "events.emit",
                MODULE_ID,
                event,
                payload,
            ).redirectErrorStream(true).start()
            if (!process.waitFor(2, TimeUnit.SECONDS)) {
                process.destroy()
            }
        } catch (cause: Throwable) {
            Log.w(TAG, "Failed to emit $event", cause)
        }
    }
}
