package com.songrichard.novastream.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.songrichard.novastream.data.Palette

/** The launcher icon follows the colour theme: one activity-alias per palette, only the active one is enabled. */
object IconSwitcher {
    fun apply(ctx: Context, p: Palette) {
        try {
            val pm = ctx.packageManager
            fun cn(x: Palette) = ComponentName(ctx.packageName, "com.songrichard.novastream.Icon${x.name}")
            fun enabled(x: Palette): Boolean {
                val st = pm.getComponentEnabledSetting(cn(x))
                return st == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
                    (st == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && x == Palette.Blue)
            }
            if (enabled(p) && Palette.entries.none { it != p && enabled(it) }) return
            pm.setComponentEnabledSetting(cn(p), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            Palette.entries.filter { it != p }.forEach {
                pm.setComponentEnabledSetting(cn(it), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            }
        } catch (_: Exception) {
        }
    }
}
