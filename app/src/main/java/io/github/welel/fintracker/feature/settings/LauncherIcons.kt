package io.github.welel.fintracker.feature.settings

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
import android.content.pm.PackageManager.DONT_KILL_APP
import android.content.pm.PackageManager.SYNCHRONOUS
import io.github.welel.fintracker.MainActivity
import io.github.welel.fintracker.R

internal enum class LauncherIcon(val label: Int, val preview: Int) {
    DEFAULT(R.string.appearance_default_icon, R.mipmap.ic_launcher),
    GROWTH(R.string.appearance_growth_icon, R.mipmap.ic_launcher_growth),
    SAVINGS(R.string.appearance_savings_icon, R.mipmap.ic_launcher_savings),
    LEDGER(R.string.appearance_ledger_icon, R.mipmap.ic_launcher_ledger),
}

internal class LauncherIcons(context: Context) {
    private val packageManager = context.packageManager
    private val launcherIntent =
        Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(context.packageName)
    private val components =
        mapOf(
            LauncherIcon.DEFAULT to ComponentName(context, MainActivity::class.java),
            LauncherIcon.GROWTH to component(context, "GrowthLauncher"),
            LauncherIcon.SAVINGS to component(context, "SavingsLauncher"),
            LauncherIcon.LEDGER to component(context, "LedgerLauncher"),
        )

    fun selected(): LauncherIcon {
        val active =
            packageManager
                .queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
                .singleOrNull()
                ?.activityInfo
                ?.name
        return components.entries.firstOrNull { it.value.className == active }?.key
            ?: LauncherIcon.DEFAULT
    }

    fun select(icon: LauncherIcon) {
        // Android persists the full component selection together, including across package updates.
        val flags = DONT_KILL_APP or SYNCHRONOUS
        val changes =
            components.map { (option, component) ->
                val state =
                    when {
                        icon == LauncherIcon.DEFAULT -> COMPONENT_ENABLED_STATE_DEFAULT
                        option == icon -> COMPONENT_ENABLED_STATE_ENABLED
                        option == LauncherIcon.DEFAULT -> COMPONENT_ENABLED_STATE_DISABLED
                        else -> COMPONENT_ENABLED_STATE_DEFAULT
                    }
                PackageManager.ComponentEnabledSetting(component, state, flags)
            }
        packageManager.setComponentEnabledSettings(changes)
    }

    private fun component(context: Context, name: String) =
        ComponentName(context, "${MainActivity::class.java.packageName}.$name")
}
