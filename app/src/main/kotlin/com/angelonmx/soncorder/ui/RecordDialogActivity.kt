package com.angelonmx.soncorder.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import dagger.hilt.android.AndroidEntryPoint
import com.angelonmx.soncorder.R

/**
 * an activity that is launched when some other app requests to record an audio.
 * shown as a dialog
 */
@AndroidEntryPoint
class RecordDialogActivity: AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.record_dialog)

    }

}