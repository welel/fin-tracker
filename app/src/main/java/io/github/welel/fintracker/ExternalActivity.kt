package io.github.welel.fintracker

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.annotation.StringRes

internal fun Context.launchExternalActivity(
    intent: Intent,
    @StringRes errorMessage: Int = R.string.external_action_unavailable,
) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, errorMessage, Toast.LENGTH_SHORT).show()
    }
}
