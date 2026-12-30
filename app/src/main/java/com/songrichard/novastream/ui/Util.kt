package com.songrichard.novastream.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import com.songrichard.novastream.core.Lang
import com.songrichard.novastream.core.S
import com.songrichard.novastream.NovaApp
import com.songrichard.novastream.data.SavedFile
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

fun readClipboard(ctx: Context): String? = try {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()
} catch (_: Exception) {
    null
}

fun copyToClipboard(ctx: Context, label: String, text: String) {
    try {
        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(label, text))
    } catch (_: Exception) {
    }
}

fun openFile(ctx: Context, f: SavedFile, lang: Lang) {
    if (!NovaApp.instance.saver.exists(f.uri)) {
        Toast.makeText(ctx, S.fileMissing.get(lang), Toast.LENGTH_LONG).show()
        return
    }
    if (f.mime.startsWith("video/") || f.mime.startsWith("audio/")) {
        val owner = NovaApp.instance.manager.items.value.firstOrNull { it.files.any { x -> x.uri == f.uri } }
        ctx.startActivity(
            com.songrichard.novastream.PlayerActivity.intent(ctx, f.uri, f.name.substringBeforeLast('.'), f.mime.startsWith("audio/"), owner?.id.orEmpty())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        return
    }
    val i = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(f.uri), f.mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        ctx.startActivity(i)
    } catch (_: Exception) {
        Toast.makeText(ctx, S.noAppToOpen.get(lang), Toast.LENGTH_LONG).show()
    }
}

/** Plays the whole music library, from the top or shuffled. */
fun playAll(ctx: Context, files: List<SavedFile>, shuffle: Boolean, lang: Lang) {
    val available = files.filter { NovaApp.instance.saver.exists(it.uri) }
    val first = (if (shuffle) available.randomOrNull() else available.firstOrNull())
    if (first == null) {
        Toast.makeText(ctx, S.fileMissing.get(lang), Toast.LENGTH_LONG).show()
        return
    }
    ctx.startActivity(
        com.songrichard.novastream.PlayerActivity.intent(ctx, first.uri, first.baseName, audio = true)
            .putExtra(com.songrichard.novastream.PlayerActivity.EXTRA_SHUFFLE, shuffle)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

fun shareFile(ctx: Context, f: SavedFile, lang: Lang) {
    if (!NovaApp.instance.saver.exists(f.uri)) {
        Toast.makeText(ctx, S.fileMissing.get(lang), Toast.LENGTH_LONG).show()
        return
    }
    val send = Intent(Intent.ACTION_SEND).setType(f.mime).putExtra(Intent.EXTRA_STREAM, Uri.parse(f.uri))
        .putExtra(Intent.EXTRA_TITLE, f.name)
        .apply { clipData = ClipData.newRawUri(f.name, Uri.parse(f.uri)) }
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        ctx.startActivity(Intent.createChooser(send, S.actionShare.get(lang)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
    }
}

fun openBatterySettings(ctx: Context) {
    try {
        val i = if (Build.VERSION.SDK_INT >= 23) Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        else Intent(Settings.ACTION_SETTINGS)
        ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
    }
}

fun openEmail(ctx: Context, to: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$to")).putExtra(Intent.EXTRA_SUBJECT, "NovaStream").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        copyToClipboard(ctx, "email", to)
    }
}

fun openUrl(ctx: Context, url: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
    }
}

/** "Aujourd'hui" / "Hier" / localized date. */
fun dayLabel(ts: Long, lang: Lang): String {
    val cal = Calendar.getInstance().apply { timeInMillis = ts }
    val today = Calendar.getInstance()
    fun same(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    if (same(cal, today)) return S.today.get(lang)
    val y = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    if (same(cal, y)) return S.yesterday.get(lang)
    val loc = java.util.Locale(lang.tag)
    return DateFormat.getDateInstance(DateFormat.MEDIUM, loc).format(Date(ts))
}

fun dayKey(ts: Long): Int {
    val c = Calendar.getInstance().apply { timeInMillis = ts }
    return c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
}

fun formatDateTime(ts: Long, lang: Lang): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, java.util.Locale(lang.tag)).format(Date(ts))
