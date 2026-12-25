package com.example.sidevolume

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.preference.PreferenceManager

/** Claves de SharedPreferences (deben coincidir con los XML de res/xml/pref_*.xml). */
object Keys {
    const val ENABLED = "panel_enabled"
    const val THEME = "theme"
    const val COLOR_SURFACE = "color_surface"
    const val COLOR_TRACK = "color_track"
    const val COLOR_ACCENT = "color_accent"
    const val COLOR_ICON = "color_icon"
    const val OPACITY = "panel_opacity"
    const val CORNER = "corner_radius"
    const val SHOW_PERCENT = "show_percent"
    const val BLUR = "blur_background"
    const val SCALE = "panel_scale"
    const val SLIDER_LENGTH = "slider_length"
    const val SLIDER_WIDTH = "slider_width"
    const val ICON_SIZE = "icon_size"
    const val EDGE = "edge"
    const val ORIENTATION = "orientation"
    const val OFFSET = "position_offset"
    const val MARGIN = "edge_margin"
    const val EXPANDED_POSITION = "expanded_position"
    const val ANIM_STYLE = "anim_style"
    const val ANIM_SPEED = "anim_speed"
    const val ANIM_SMOOTH = "anim_smooth"
    const val ANIM_PULSE = "anim_pulse"
    const val HIDE_COMPACT = "hide_compact_sec"
    const val HIDE_EXPANDED = "hide_expanded_sec"
    const val STREAM_POLICY = "stream_policy"
    const val HAPTICS = "haptics"
    const val EXPANDED_STREAMS = "expanded_streams"
    const val EXPANDED_ACTIONS = "expanded_actions"
    const val SHOW_RINGER = "show_ringer_button"
    const val SHOW_BT = "show_bt_chip"
    const val COMPACT_SOUND = "compact_sound_button"
    const val TINT_CUSTOM = "tint_custom_icons"
    const val ICONS_VERSION = "icons_version"
}

private fun SharedPreferences.safeInt(k: String, d: Int): Int =
    try { getInt(k, d) } catch (e: ClassCastException) { d }

private fun SharedPreferences.safeBool(k: String, d: Boolean): Boolean =
    try { getBoolean(k, d) } catch (e: ClassCastException) { d }

private fun SharedPreferences.safeString(k: String, d: String): String =
    try { getString(k, d) ?: d } catch (e: ClassCastException) { d }

private fun SharedPreferences.safeSet(k: String, d: Set<String>): Set<String> =
    try { getStringSet(k, d) ?: d } catch (e: ClassCastException) { d }

data class PanelConfig(
    val theme: String,
    val customSurface: Int,
    val customTrack: Int,
    val customAccent: Int,
    val customIcon: Int,
    val opacity: Int,
    val cornerRadius: Int,
    val showPercent: Boolean,
    val blur: Boolean,
    val scale: Int,
    val sliderLength: Int,
    val sliderWidth: Int,
    val iconSize: Int,
    val edge: String,
    val orientation: String,
    val offset: Int,
    val edgeMargin: Int,
    val expandedPosition: String,
    val animStyle: String,
    val animSpeed: Int,
    val animSmooth: Boolean,
    val animPulse: Boolean,
    val hideCompactSec: Int,
    val hideExpandedSec: Int,
    val streamPolicy: String,
    val haptics: Boolean,
    val expandedStreams: Set<String>,
    val expandedActions: Set<String>,
    val showRinger: Boolean,
    val showBt: Boolean,
    val compactSound: Boolean,
    val tintCustom: Boolean
) {
    /** true si el panel se dibuja en horizontal. */
    val horizontal: Boolean
        get() = orientation == "horizontal" ||
            (orientation == "auto" && (edge == "top" || edge == "bottom"))

    companion object {
        val DEFAULT_STREAMS: Set<String> = setOf("music", "call", "ring", "alarm")
        val DEFAULT_ACTIONS: Set<String> = setOf("sound", "dnd", "mic", "app")

        fun defaultColor(key: String): Int = when (key) {
            Keys.COLOR_SURFACE -> 0xFFF0EAF6.toInt()
            Keys.COLOR_TRACK -> 0xFFD8D1E2.toInt()
            Keys.COLOR_ACCENT -> 0xFF52658F.toInt()
            Keys.COLOR_ICON -> 0xFF252333.toInt()
            else -> 0xFF808080.toInt()
        }

        fun isEnabled(ctx: Context): Boolean =
            PreferenceManager.getDefaultSharedPreferences(ctx).safeBool(Keys.ENABLED, true)

        fun load(ctx: Context): PanelConfig {
            val p = PreferenceManager.getDefaultSharedPreferences(ctx)
            return PanelConfig(
                theme = p.safeString(Keys.THEME, "light"),
                customSurface = p.safeInt(Keys.COLOR_SURFACE, defaultColor(Keys.COLOR_SURFACE)),
                customTrack = p.safeInt(Keys.COLOR_TRACK, defaultColor(Keys.COLOR_TRACK)),
                customAccent = p.safeInt(Keys.COLOR_ACCENT, defaultColor(Keys.COLOR_ACCENT)),
                customIcon = p.safeInt(Keys.COLOR_ICON, defaultColor(Keys.COLOR_ICON)),
                opacity = p.safeInt(Keys.OPACITY, 100),
                cornerRadius = p.safeInt(Keys.CORNER, 28),
                showPercent = p.safeBool(Keys.SHOW_PERCENT, false),
                blur = p.safeBool(Keys.BLUR, true),
                scale = p.safeInt(Keys.SCALE, 100).coerceIn(50, 200),
                sliderLength = p.safeInt(Keys.SLIDER_LENGTH, 210),
                sliderWidth = p.safeInt(Keys.SLIDER_WIDTH, 48),
                iconSize = p.safeInt(Keys.ICON_SIZE, 22),
                edge = p.safeString(Keys.EDGE, "end"),
                orientation = p.safeString(Keys.ORIENTATION, "auto"),
                offset = p.safeInt(Keys.OFFSET, 0),
                edgeMargin = p.safeInt(Keys.MARGIN, 8),
                expandedPosition = p.safeString(Keys.EXPANDED_POSITION, "center"),
                animStyle = p.safeString(Keys.ANIM_STYLE, "slide"),
                animSpeed = p.safeInt(Keys.ANIM_SPEED, 100).coerceIn(25, 300),
                animSmooth = p.safeBool(Keys.ANIM_SMOOTH, true),
                animPulse = p.safeBool(Keys.ANIM_PULSE, true),
                hideCompactSec = p.safeInt(Keys.HIDE_COMPACT, 3).coerceAtLeast(1),
                hideExpandedSec = p.safeInt(Keys.HIDE_EXPANDED, 6).coerceAtLeast(1),
                streamPolicy = p.safeString(Keys.STREAM_POLICY, "auto"),
                haptics = p.safeBool(Keys.HAPTICS, true),
                expandedStreams = p.safeSet(Keys.EXPANDED_STREAMS, DEFAULT_STREAMS),
                expandedActions = p.safeSet(Keys.EXPANDED_ACTIONS, DEFAULT_ACTIONS),
                showRinger = p.safeBool(Keys.SHOW_RINGER, true),
                showBt = p.safeBool(Keys.SHOW_BT, true),
                compactSound = p.safeBool(Keys.COMPACT_SOUND, false),
                tintCustom = p.safeBool(Keys.TINT_CUSTOM, true)
            )
        }
    }
}

data class Palette(
    val surface: Int,
    val track: Int,
    val accent: Int,
    val icon: Int,
    val onAccent: Int,
    val container: Int
)

object Palettes {

    private val LIGHT = Palette(
        0xFFF0EAF6.toInt(), 0xFFD8D1E2.toInt(), 0xFF52658F.toInt(),
        0xFF252333.toInt(), 0xFFF0EAF6.toInt(), 0xFFC5D4F5.toInt()
    )
    private val DARK = Palette(
        0xFF2B2930.toInt(), 0xFF1B1B1D.toInt(), 0xFFE6E1EC.toInt(),
        0xFFE6E1EC.toInt(), 0xFF1B1B1D.toInt(), 0xFF4A4458.toInt()
    )
    private val AMOLED = Palette(
        0xFF000000.toInt(), 0xFF1C1C1E.toInt(), 0xFFE6E1EC.toInt(),
        0xFFE6E1EC.toInt(), 0xFF000000.toInt(), 0xFF332D41.toInt()
    )

    fun resolve(ctx: Context, cfg: PanelConfig): Palette {
        val night = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val base = when (cfg.theme) {
            "dynamic" -> dynamic(ctx, night) ?: LIGHT
            "auto" -> if (night) DARK else LIGHT
            "dark" -> DARK
            "amoled" -> AMOLED
            "custom" -> custom(cfg)
            else -> LIGHT
        }
        val alpha = Color.alpha(base.surface) * cfg.opacity.coerceIn(0, 100) / 100
        return base.copy(surface = ColorUtils.setAlphaComponent(base.surface, alpha))
    }

    private fun custom(cfg: PanelConfig): Palette {
        val onAccent =
            if (ColorUtils.calculateLuminance(cfg.customAccent) > 0.5) 0xFF1B1B1D.toInt()
            else 0xFFFFFFFF.toInt()
        return Palette(
            surface = cfg.customSurface,
            track = cfg.customTrack,
            accent = cfg.customAccent,
            icon = cfg.customIcon,
            onAccent = onAccent,
            container = ColorUtils.blendARGB(cfg.customSurface, cfg.customAccent, 0.25f)
        )
    }

    private fun dynamic(ctx: Context, night: Boolean): Palette? {
        if (Build.VERSION.SDK_INT < 31) return null
        fun c(id: Int) = ContextCompat.getColor(ctx, id)
        return try {
            if (!night) {
                Palette(
                    c(android.R.color.system_neutral1_50),
                    c(android.R.color.system_neutral2_200),
                    c(android.R.color.system_accent1_600),
                    c(android.R.color.system_neutral1_900),
                    c(android.R.color.system_neutral1_50),
                    c(android.R.color.system_accent1_100)
                )
            } else {
                Palette(
                    c(android.R.color.system_neutral1_900),
                    c(android.R.color.system_neutral2_700),
                    c(android.R.color.system_accent1_200),
                    c(android.R.color.system_neutral1_100),
                    c(android.R.color.system_accent1_800),
                    c(android.R.color.system_accent1_700)
                )
            }
        } catch (e: Exception) {
            null
        }
    }
}
