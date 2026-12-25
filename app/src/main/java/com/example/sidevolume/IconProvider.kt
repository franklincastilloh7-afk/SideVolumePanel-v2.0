package com.example.sidevolume

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

enum class IconKey(
    val id: String,
    @DrawableRes val fallback: Int,
    @StringRes val label: Int
) {
    MUSIC("music", R.drawable.ic_music_note, R.string.icon_music),
    CALL("call", R.drawable.ic_call, R.string.icon_call),
    RING("ring", R.drawable.ic_notifications, R.string.icon_ring),
    VIBRATE("vibrate", R.drawable.ic_vibration, R.string.icon_vibrate),
    SILENT("silent", R.drawable.ic_notifications_off, R.string.icon_silent),
    ALARM("alarm", R.drawable.ic_alarm, R.string.icon_alarm),
    NOTIFICATION("notification", R.drawable.ic_notifications, R.string.icon_notification),
    SOUND("sound", R.drawable.ic_volume_up, R.string.icon_sound),
    DND("dnd", R.drawable.ic_dnd, R.string.icon_dnd),
    MIC("mic", R.drawable.ic_mic, R.string.icon_mic),
    MIC_OFF("mic_off", R.drawable.ic_mic_off, R.string.icon_mic_off),
    BLUETOOTH("bluetooth", R.drawable.ic_bluetooth, R.string.icon_bluetooth),
    APP("app", R.drawable.ic_settings, R.string.icon_app),
    EXPAND("expand", R.drawable.ic_tune, R.string.icon_expand),
    BACK("back", R.drawable.ic_check, R.string.icon_back)
}

class LoadedIcon(val drawable: Drawable, val tint: Boolean)

/** Carga el icono por defecto (vector) o el PNG personalizado guardado en filesDir/icons. */
object IconProvider {

    private val cache = HashMap<String, Pair<Long, Bitmap>>()

    private fun dir(ctx: Context): File = File(ctx.filesDir, "icons").also { it.mkdirs() }

    fun file(ctx: Context, key: IconKey): File = File(dir(ctx), key.id + ".png")

    fun hasCustom(ctx: Context, key: IconKey): Boolean = file(ctx, key).exists()

    fun load(ctx: Context, key: IconKey, tintCustom: Boolean): LoadedIcon {
        val f = file(ctx, key)
        if (f.exists()) {
            val stamp = f.lastModified()
            var entry: Pair<Long, Bitmap>? = cache[key.id]
            if (entry == null || entry.first != stamp) {
                val bmp = BitmapFactory.decodeFile(f.absolutePath)
                if (bmp != null) {
                    entry = Pair(stamp, bmp)
                    cache[key.id] = entry
                } else {
                    entry = null
                }
            }
            if (entry != null) {
                return LoadedIcon(BitmapDrawable(ctx.resources, entry.second), tintCustom)
            }
        }
        val d = ContextCompat.getDrawable(ctx, key.fallback)!!.mutate()
        return LoadedIcon(d, true)
    }

    fun saveCustom(ctx: Context, key: IconKey, uri: Uri): Boolean {
        return try {
            val maxSide = 192
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val src = ctx.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return false
            val ratio = minOf(1f, maxSide.toFloat() / max(src.width, src.height))
            val bmp = if (ratio < 1f) {
                Bitmap.createScaledBitmap(
                    src,
                    (src.width * ratio).roundToInt().coerceAtLeast(1),
                    (src.height * ratio).roundToInt().coerceAtLeast(1),
                    true
                )
            } else src
            FileOutputStream(file(ctx, key)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            cache.remove(key.id)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun clear(ctx: Context, key: IconKey) {
        file(ctx, key).delete()
        cache.remove(key.id)
    }

    fun clearAll(ctx: Context) {
        IconKey.values().forEach { clear(ctx, it) }
    }
}
