package com.bydassistantng.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.bydassistantng.offline.OfflineActivity

const val EXTRA_REQUEST_MIC_PERMISSION = "EXTRA_REQUEST_MIC_PERMISSION"
const val EXTRA_OPEN_UPDATES = "EXTRA_OPEN_UPDATES"

/** Compatibility target for upstream local helpers. Always enters the offline UI. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(this, OfflineActivity::class.java))
        finish()
    }
}
