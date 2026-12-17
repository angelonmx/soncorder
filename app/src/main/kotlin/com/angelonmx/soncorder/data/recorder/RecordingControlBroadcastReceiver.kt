package com.angelonmx.soncorder.data.recorder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.angelonmx.soncorder.recorder.domain.events.SystemEvent

class RecordingControlBroadcastReceiver(
    private val callback: (SystemEvent) -> Unit,
): BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_PAUSE_OR_RESUME) {
            callback(SystemEvent.TOGGLE_REC_PAUSE)
        } else if (intent.action == ACTION_STOP) {
            callback(SystemEvent.STOP)
        } else {
            Log.d("RecControlBReceiver", "Unknown action: ${intent.action}")
        }
    }

    companion object {
        const val ACTION_PAUSE_OR_RESUME = "com.angelonmx.soncorder.action_pause_or_resume"
        const val ACTION_STOP = "com.angelonmx.soncorder.action_stop"
    }

}