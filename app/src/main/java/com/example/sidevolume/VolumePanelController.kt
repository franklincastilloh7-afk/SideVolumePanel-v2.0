package com.example.sidevolume

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.doOnLayout
import kotlin.math.roundToInt

/**
 * Panel lateral de volumen (v2).
 *
 *  - Panel compacto: ajusta el stream activo, con botón de timbre y botón para ampliar.
 *  - Panel ampliado: varios sliders + acciones (ajustes de sonido, No molestar, micrófono...).
 *    El botón OK vuelve al panel compacto.
 *
 * Todo el aspecto (tema, tamaños, posición, orientación, animaciones...) sale de [PanelConfig].
 */
class VolumePanelController(private val service: AccessibilityService) {

    private val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val audio = service.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val uiHandler = Handler(Looper.getMainLooper())

    private var cfg: PanelConfig = PanelConfig.load(service)
    private var palette: Palette = Palettes.resolve(service, cfg)

    private var root: FrameLayout? = null
    private var panel: View? = null
    private var dim: View? = null
    private var rootParams: WindowManager.LayoutParams? = null
    private var outgoing: FrameLayout? = null

    private var expanded = false
    private var hiding = false
    private var dragging = false
    private var switching = false
    private var collapsedStream = AudioManager.STREAM_RING
    private var startOverride: Pair<Int, Float>? = null

    private val sliders = LinkedHashMap<Int, VolumeSliderView>()
    private val stepStreams = HashSet<Int>()
    private var ringerButton: ImageView? = null
    private var micButton: ImageView? = null
    private var dndButton: ImageView? = null

    private val hideRunnable = Runnable { hide() }

    private val scale: Float get() = cfg.scale / 100f
    private val unit: Float get() = service.resources.displayMetrics.density * scale
    private fun d(v: Int): Int = (v * unit).roundToInt()

    // ------------------------------------------------------------------ API pública

    fun onVolumeKey(direction: Int) {
        if (root == null || hiding) reloadConfig()
        val stream = pickStream()
        val before = toProgress(stream)
        try {
            audio.adjustStreamVolume(stream, direction, 0)
        } catch (_: SecurityException) {
        }
        startOverride = Pair(stream, before)
        show(stream)
        startOverride = null
    }

    fun onSystemVolumeChanged() {
        if (root != null && !hiding && !dragging) refresh()
    }

    /** Muestra el panel de ejemplo (lo usan los ajustes para la vista previa en vivo). */
    fun showPreview(expandedMode: Boolean) {
        val wasShowing = root != null && !hiding
        reloadConfig()
        removeRoot()
        expanded = expandedMode
        collapsedStream = AudioManager.STREAM_MUSIC
        buildRoot(expanded)
        if (!wasShowing) playEnter()
        refresh()
        uiHandler.removeCallbacks(hideRunnable)
        uiHandler.postDelayed(hideRunnable, 4000L)
    }

    fun destroy() {
        uiHandler.removeCallbacks(hideRunnable)
        removeRoot()
    }

    fun hide() {
        uiHandler.removeCallbacks(hideRunnable)
        val r = root ?: return
        if (hiding) return
        hiding = true
        val wasExpanded = expanded
        expanded = false
        val p = panel
        val style = cfg.animStyle
        if (style == "none" || p == null) {
            removeRoot()
            return
        }
        val t = dur(170L)
        val dir = edgeDir()
        if (wasExpanded) {
            dim?.animate()?.alpha(0f)?.setDuration(t)?.start()
            val params = rootParams
            val current = if (params != null && Build.VERSION.SDK_INT >= 31) params.blurBehindRadius else 0
            animateBlur(current, 0, t)
        }
        p.animate().cancel()
        var a = p.animate().alpha(0f).setDuration(t).setInterpolator(AccelerateInterpolator())
        val dist = d(if (wasExpanded) 40 else 72).toFloat()
        when (style) {
            "slide" -> a = a.translationX(dir[0] * dist).translationY(dir[1] * dist)
            "scale" -> a = a.scaleX(0.8f).scaleY(0.8f)
        }
        a.withEndAction {
            if (root === r && hiding) removeRoot()
        }.start()
    }

    // ------------------------------------------------------------------ mostrar

    private fun reloadConfig() {
        cfg = PanelConfig.load(service)
        palette = Palettes.resolve(service, cfg)
    }

    private fun pickStream(): Int {
        if (audio.mode == AudioManager.MODE_IN_CALL ||
            audio.mode == AudioManager.MODE_IN_COMMUNICATION
        ) return AudioManager.STREAM_VOICE_CALL
        return when (cfg.streamPolicy) {
            "music" -> AudioManager.STREAM_MUSIC
            "ring" -> AudioManager.STREAM_RING
            else -> if (audio.isMusicActive) AudioManager.STREAM_MUSIC else AudioManager.STREAM_RING
        }
    }

    private fun show(stream: Int) {
        if (hiding) removeRoot()
        if (root == null) {
            collapsedStream = stream
            expanded = false
            buildRoot(false)
            playEnter()
            refresh()
        } else if (!expanded && stream != collapsedStream) {
            collapsedStream = stream
            removeRoot()
            buildRoot(false)
            refresh()
        } else {
            refresh()
        }
        scheduleHide()
    }

    private fun scheduleHide() {
        uiHandler.removeCallbacks(hideRunnable)
        val sec = if (expanded) cfg.hideExpandedSec else cfg.hideCompactSec
        uiHandler.postDelayed(hideRunnable, sec * 1000L)
    }

    // ------------------------------------------------------------------ ventanas

    private fun windowParams(w: Int, h: Int, gravity: Int) = WindowManager.LayoutParams(
        w, h,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT
    ).also { it.gravity = gravity }

    private fun edgeGravity(): Int = when (cfg.edge) {
        "start" -> Gravity.START or Gravity.CENTER_VERTICAL
        "top" -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
        "bottom" -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        else -> Gravity.END or Gravity.CENTER_VERTICAL
    }

    private fun edgeDir(): FloatArray = when (cfg.edge) {
        "start" -> floatArrayOf(-1f, 0f)
        "top" -> floatArrayOf(0f, -1f)
        "bottom" -> floatArrayOf(0f, 1f)
        else -> floatArrayOf(1f, 0f)
    }

    private fun edgeMarginPx(): Int = d(cfg.edgeMargin) + when (cfg.edge) {
        "top" -> service.dp(28)
        "bottom" -> service.dp(12)
        else -> 0
    }

    private fun applyPosition(p: WindowManager.LayoutParams) {
        val m = service.resources.displayMetrics
        val shift = cfg.offset / 100f
        when (cfg.edge) {
            "top", "bottom" -> {
                p.y = edgeMarginPx()
                p.x = (shift * m.widthPixels * 0.4f).roundToInt()
            }
            else -> {
                p.x = edgeMarginPx()
                p.y = (shift * m.heightPixels * 0.4f).roundToInt()
            }
        }
    }

    private fun buildRoot(mode: Boolean) {
        sliders.clear()
        ringerButton = null
        micButton = null
        dndButton = null

        val container = FrameLayout(service)
        val params: WindowManager.LayoutParams
        val card: View
        var dimView: View? = null

        if (mode) {
            params = windowParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            )
            val blurOn = cfg.blur && Build.VERSION.SDK_INT >= 31 && wm.isCrossWindowBlurEnabled
            if (blurOn) {
                params.flags = params.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                params.blurBehindRadius = 0
            }
            dimView = View(service).apply {
                setBackgroundColor(if (blurOn) 0x33000000 else 0x66000000)
            }
            container.addView(
                dimView,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            container.setOnClickListener { hide() }
            card = buildExpanded()
            val lp = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                if (cfg.expandedPosition == "edge") edgeGravity() else Gravity.CENTER
            )
            val base = d(16)
            var left = base
            var top = base
            var right = base
            var bottom = base
            if (cfg.expandedPosition == "edge") {
                when (cfg.edge) {
                    "start" -> left = edgeMarginPx()
                    "top" -> top = edgeMarginPx()
                    "bottom" -> bottom = edgeMarginPx()
                    else -> right = edgeMarginPx()
                }
            }
            lp.setMargins(left, top, right, bottom)
            container.addView(card, lp)
        } else {
            params = windowParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                edgeGravity()
            )
            applyPosition(params)
            card = buildCollapsed()
            container.addView(card)
        }

        wm.addView(container, params)
        root = container
        panel = card
        dim = dimView
        rootParams = params
    }

    private fun removeView(v: View?) {
        if (v == null) return
        try {
            wm.removeView(v)
        } catch (_: Exception) {
        }
    }

    private fun removeRoot() {
        panel?.animate()?.cancel()
        dim?.animate()?.cancel()
        outgoing?.let { removeView(it) }
        outgoing = null
        removeView(root)
        root = null
        panel = null
        dim = null
        rootParams = null
        hiding = false
        dragging = false
        switching = false
        sliders.clear()
        ringerButton = null
        micButton = null
        dndButton = null
    }

    // ------------------------------------------------------------------ compacto

    private fun buildCollapsed(): View {
        val horizontal = cfg.horizontal
        val bar = LinearLayout(service).apply {
            orientation = if (horizontal) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(d(8), d(8), d(8), d(8))
            background = rounded(palette.surface, cfg.cornerRadius)
        }

        if (cfg.showRinger) {
            val b = iconButton(ringerKey()) { cycleRinger() }
            ringerButton = b
            bar.addView(b, buttonParams(horizontal))
        }

        val slider = createSlider(collapsedStream)
        sliders[collapsedStream] = slider
        bar.addView(slider, sliderParams(horizontal, 8))

        if (cfg.compactSound) {
            bar.addView(
                iconButton(IconKey.SOUND) { openSettings(Settings.ACTION_SOUND_SETTINGS) },
                buttonParams(horizontal)
            )
        }
        bar.addView(iconButton(IconKey.EXPAND) { switchMode(true) }, buttonParams(horizontal))
        return bar
    }

    private fun buttonParams(horizontal: Boolean) =
        LinearLayout.LayoutParams(d(44), d(44)).apply {
            if (horizontal) leftMargin = d(2) else topMargin = d(2)
        }

    private fun sliderParams(horizontal: Boolean, gapDp: Int) =
        if (horizontal) {
            LinearLayout.LayoutParams(d(cfg.sliderLength), d(cfg.sliderWidth))
                .apply { setMargins(d(gapDp), 0, d(gapDp), 0) }
        } else {
            LinearLayout.LayoutParams(d(cfg.sliderWidth), d(cfg.sliderLength))
                .apply { setMargins(0, d(gapDp), 0, d(gapDp)) }
        }

    // ------------------------------------------------------------------ ampliado

    private fun visibleStreams(): List<Int> {
        val list = STREAM_MAP.filter { it.first in cfg.expandedStreams }.map { it.second }
        return if (list.isEmpty()) listOf(AudioManager.STREAM_MUSIC) else list
    }

    private fun buildExpanded(): View {
        val horizontal = cfg.horizontal
        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(14), d(14), d(14), d(14))
            background = rounded(palette.surface, cfg.cornerRadius)
            isClickable = true
        }

        if (cfg.showBt) {
            btDeviceName()?.let { name ->
                val chip = TextView(service).apply {
                    text = name
                    setTextColor(palette.icon)
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, 13f * unit)
                    setPadding(d(12), d(7), d(12), d(7))
                    background = rounded(palette.track, 18)
                }
                card.addView(
                    chip,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        gravity = Gravity.END
                        bottomMargin = d(10)
                    }
                )
            }
        }

        val box = LinearLayout(service).apply {
            orientation = if (horizontal) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        for (stream in visibleStreams()) {
            val s = createSlider(stream)
            sliders[stream] = s
            val lp = if (horizontal) {
                LinearLayout.LayoutParams(d(cfg.sliderLength), d(cfg.sliderWidth))
                    .apply { setMargins(0, d(4), 0, d(4)) }
            } else {
                LinearLayout.LayoutParams(d(cfg.sliderWidth), d(cfg.sliderLength))
                    .apply { setMargins(d(4), 0, d(4), 0) }
            }
            box.addView(s, lp)
        }
        card.addView(
            box,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
        )

        val actions = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun ap() = LinearLayout.LayoutParams(d(44), d(44)).apply { setMargins(d(3), 0, d(3), 0) }

        var count = 1
        for (key in ACTION_ORDER) {
            if (key !in cfg.expandedActions) continue
            count++
            when (key) {
                "sound" -> actions.addView(
                    iconButton(IconKey.SOUND) { openSettings(Settings.ACTION_SOUND_SETTINGS) }, ap()
                )
                "dnd" -> {
                    val b = iconButton(IconKey.DND) { toggleDnd() }
                    dndButton = b
                    actions.addView(b, ap())
                }
                "mic" -> {
                    val b = iconButton(IconKey.MIC) { toggleMic() }
                    micButton = b
                    actions.addView(b, ap())
                }
                "bluetooth" -> actions.addView(
                    iconButton(IconKey.BLUETOOTH) { openSettings(Settings.ACTION_BLUETOOTH_SETTINGS) },
                    ap()
                )
                "app" -> actions.addView(iconButton(IconKey.APP) { openApp() }, ap())
            }
        }
        // OK: vuelve al panel simple
        actions.addView(
            iconButton(IconKey.BACK, palette.accent, palette.onAccent) { switchMode(false) },
            ap()
        )
        card.minimumWidth = d(count * 50 + 28)
        card.addView(
            actions,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = d(12) }
        )
        return card
    }

    // ------------------------------------------------------------------ transición compacto <-> ampliado

    private fun switchMode(toExpanded: Boolean) {
        val old = root ?: return
        if (switching || hiding || expanded == toExpanded) return
        switching = true
        uiHandler.removeCallbacks(hideRunnable)
        val oldPanel = panel
        val oldDim = dim
        outgoing = old
        expanded = toExpanded

        buildRoot(toExpanded)
        playEnter()
        refresh()

        val finish = Runnable {
            removeView(old)
            if (outgoing === old) outgoing = null
            switching = false
        }
        if (cfg.animStyle == "none" || oldPanel == null) {
            finish.run()
        } else {
            val t = dur(190L)
            oldDim?.animate()?.alpha(0f)?.setDuration(t)?.start()
            oldPanel.animate().alpha(0f).scaleX(0.92f).scaleY(0.92f).setDuration(t)
                .withEndAction(finish).start()
            uiHandler.postDelayed(finish, t + 120L)
        }
        scheduleHide()
    }

    // ------------------------------------------------------------------ animaciones

    private fun dur(base: Long): Long = (base * 100f / cfg.animSpeed).toLong()

    private fun playEnter() {
        val p = panel ?: return
        val style = cfg.animStyle
        if (style == "none") return
        val isExpanded = expanded
        val dir = edgeDir()
        val t = dur(if (isExpanded) 280L else 260L)

        p.alpha = 0f
        if (isExpanded) {
            dim?.let {
                it.alpha = 0f
                it.animate().alpha(1f).setDuration(t).start()
            }
            animateBlur(0, (20 * service.resources.displayMetrics.density).toInt(), t)
        }
        p.doOnLayout { v ->
            v.pivotX = when {
                !isExpanded && dir[0] > 0f -> v.width.toFloat()
                !isExpanded && dir[0] < 0f -> 0f
                else -> v.width / 2f
            }
            v.pivotY = when {
                !isExpanded && dir[1] > 0f -> v.height.toFloat()
                !isExpanded && dir[1] < 0f -> 0f
                else -> v.height / 2f
            }
            val dist = d(if (isExpanded) 40 else 72).toFloat()
            var a = v.animate().alpha(1f).setDuration(t)
            when (style) {
                "slide" -> {
                    v.translationX = dir[0] * dist
                    v.translationY = dir[1] * dist
                    if (isExpanded) {
                        v.scaleX = 0.92f
                        v.scaleY = 0.92f
                        a = a.scaleX(1f).scaleY(1f)
                    }
                    a = a.translationX(0f).translationY(0f).setInterpolator(
                        if (isExpanded) DecelerateInterpolator(1.6f) else OvershootInterpolator(0.8f)
                    )
                }
                "scale" -> {
                    v.scaleX = 0.7f
                    v.scaleY = 0.7f
                    a = a.scaleX(1f).scaleY(1f).setInterpolator(OvershootInterpolator(1.1f))
                }
                else -> a = a.setInterpolator(DecelerateInterpolator())
            }
            a.start()
        }
    }

    private fun animateBlur(from: Int, to: Int, ms: Long) {
        val r = root ?: return
        val params = rootParams ?: return
        if (Build.VERSION.SDK_INT < 31) return
        if (params.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND == 0) return
        ValueAnimator.ofInt(from, to).apply {
            duration = ms
            addUpdateListener {
                try {
                    params.blurBehindRadius = it.animatedValue as Int
                    wm.updateViewLayout(r, params)
                } catch (_: Exception) {
                    cancel()
                }
            }
            start()
        }
    }

    // ------------------------------------------------------------------ estado

    private fun refresh() {
        if (dragging) return
        for ((stream, slider) in sliders) {
            slider.setTarget(toProgress(stream), cfg.animSmooth, cfg.animPulse, dur(260L))
            val l = IconProvider.load(service, iconKeyFor(stream), cfg.tintCustom)
            slider.icon = l.drawable
            slider.iconTinted = l.tint
        }
        ringerButton?.let { bindIcon(it, ringerKey()) }
        micButton?.let { m ->
            val muted = audio.isMicrophoneMute
            bindIcon(m, if (muted) IconKey.MIC_OFF else IconKey.MIC)
            m.background = rounded(if (muted) palette.container else palette.track, 22)
        }
        dndButton?.let { b ->
            val nm = service.getSystemService(NotificationManager::class.java)
            val filter = nm.currentInterruptionFilter
            val active = filter != NotificationManager.INTERRUPTION_FILTER_ALL &&
                filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
            bindIcon(b, IconKey.DND)
            b.background = rounded(if (active) palette.container else palette.track, 22)
        }
    }

    // ------------------------------------------------------------------ volumen

    private fun minVolume(stream: Int): Int = when {
        Build.VERSION.SDK_INT >= 28 -> audio.getStreamMinVolume(stream)
        stream == AudioManager.STREAM_VOICE_CALL -> 1
        else -> 0
    }

    private fun toProgress(stream: Int): Float {
        val min = minVolume(stream)
        val max = audio.getStreamMaxVolume(stream)
        if (max <= min) return 0f
        return ((audio.getStreamVolume(stream) - min).toFloat() / (max - min)).coerceIn(0f, 1f)
    }

    /**
     * Aplica el volumen táctil. Si el sistema/OEM ignora setStreamVolume para ese stream
     * (p. ej. multimedia con auriculares Bluetooth), se pasa a ajustar paso a paso con
     * adjustStreamVolume, que es lo mismo que hacen las teclas físicas.
     */
    private fun applyVolume(stream: Int, fraction: Float) {
        val min = minVolume(stream)
        val max = audio.getStreamMaxVolume(stream)
        if (max <= min) return
        val target = (min + fraction.coerceIn(0f, 1f) * (max - min)).roundToInt().coerceIn(min, max)
        if (audio.getStreamVolume(stream) == target) return

        if (stream !in stepStreams) {
            try {
                audio.setStreamVolume(stream, target, 0)
            } catch (e: SecurityException) {
                Log.w(TAG, "setStreamVolume($stream) denegado", e)
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "setStreamVolume($stream) inválido", e)
            }
            if (audio.getStreamVolume(stream) == target) return
            Log.w(TAG, "setStreamVolume($stream) no tuvo efecto; se usa modo paso a paso")
            stepStreams.add(stream)
        }
        stepVolume(stream, target)
    }

    private fun stepVolume(stream: Int, target: Int) {
        var current = audio.getStreamVolume(stream)
        var guard = 0
        while (current != target && guard++ < 40) {
            val dir = if (target > current) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
            try {
                audio.adjustStreamVolume(stream, dir, 0)
            } catch (e: SecurityException) {
                break
            }
            val next = audio.getStreamVolume(stream)
            if (next == current) break
            current = next
        }
    }

    // ------------------------------------------------------------------ acciones

    private fun cycleRinger() {
        val nm = service.getSystemService(NotificationManager::class.java)
        val canSilent = nm.isNotificationPolicyAccessGranted
        try {
            audio.ringerMode = when (audio.ringerMode) {
                AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
                AudioManager.RINGER_MODE_VIBRATE ->
                    if (canSilent) AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_NORMAL
                else -> AudioManager.RINGER_MODE_NORMAL
            }
        } catch (_: SecurityException) {
        }
        refresh()
    }

    private fun toggleMic() {
        try {
            audio.isMicrophoneMute = !audio.isMicrophoneMute
        } catch (_: SecurityException) {
        }
        refresh()
    }

    private fun toggleDnd() {
        val nm = service.getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) {
            openSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            return
        }
        try {
            val on = nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
            nm.setInterruptionFilter(
                if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY
                else NotificationManager.INTERRUPTION_FILTER_ALL
            )
        } catch (_: SecurityException) {
        }
        uiHandler.postDelayed({ if (root != null) refresh() }, 250L)
    }

    private fun openSettings(action: String) {
        try {
            service.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
        hide()
    }

    private fun openApp() {
        try {
            service.startActivity(
                Intent(service, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
        }
        hide()
    }

    // ------------------------------------------------------------------ helpers de UI

    private fun ringerKey(): IconKey = when (audio.ringerMode) {
        AudioManager.RINGER_MODE_SILENT -> IconKey.SILENT
        AudioManager.RINGER_MODE_VIBRATE -> IconKey.VIBRATE
        else -> IconKey.RING
    }

    private fun iconKeyFor(stream: Int): IconKey = when (stream) {
        AudioManager.STREAM_MUSIC -> IconKey.MUSIC
        AudioManager.STREAM_VOICE_CALL -> IconKey.CALL
        AudioManager.STREAM_RING -> ringerKey()
        AudioManager.STREAM_NOTIFICATION -> IconKey.NOTIFICATION
        AudioManager.STREAM_ALARM -> IconKey.ALARM
        else -> IconKey.MUSIC
    }

    private fun btDeviceName(): String? =
        audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            }?.productName?.toString()

    private fun createSlider(stream: Int): VolumeSliderView {
        val s = VolumeSliderView(service)
        s.horizontal = cfg.horizontal
        s.unit = unit
        s.trackColor = palette.track
        s.fillColor = palette.accent
        s.iconColor = palette.icon
        s.iconOnFillColor = palette.onAccent
        s.iconSizeDp = cfg.iconSize.toFloat()
        s.showPercent = cfg.showPercent
        s.haptics = cfg.haptics
        s.steps = (audio.getStreamMaxVolume(stream) - minVolume(stream)).coerceAtLeast(1)
        s.onUserChange = { value ->
            applyVolume(stream, value)
            scheduleHide()
        }
        s.onTouching = { touching ->
            dragging = touching
            if (touching) {
                uiHandler.removeCallbacks(hideRunnable)
            } else {
                refresh()
                scheduleHide()
            }
        }
        val ov = startOverride
        s.jumpTo(if (ov != null && ov.first == stream) ov.second else toProgress(stream))
        return s
    }

    private fun iconButton(
        key: IconKey,
        bg: Int = palette.track,
        iconColor: Int = palette.icon,
        onClick: () -> Unit
    ): ImageView {
        val iv = ImageView(service)
        iv.scaleType = ImageView.ScaleType.FIT_CENTER
        val pad = ((d(44) - (cfg.iconSize * unit).roundToInt()) / 2).coerceAtLeast(0)
        iv.setPadding(pad, pad, pad, pad)
        iv.background = rounded(bg, 22)
        bindIcon(iv, key, iconColor)
        iv.contentDescription = service.getString(key.label)
        iv.setOnClickListener {
            onClick()
            if (root != null) scheduleHide()
        }
        return iv
    }

    private fun bindIcon(iv: ImageView, key: IconKey, color: Int = palette.icon) {
        val l = IconProvider.load(service, key, cfg.tintCustom)
        iv.setImageDrawable(l.drawable)
        if (l.tint) iv.setColorFilter(color) else iv.clearColorFilter()
    }

    private fun rounded(color: Int, radiusDp: Int): GradientDrawable {
        val radiusPx = service.dpf(radiusDp.toFloat()) * scale
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = radiusPx
        }
    }

    private companion object {
        const val TAG = "SideVolume"

        val STREAM_MAP = listOf(
            "music" to AudioManager.STREAM_MUSIC,
            "call" to AudioManager.STREAM_VOICE_CALL,
            "ring" to AudioManager.STREAM_RING,
            "notification" to AudioManager.STREAM_NOTIFICATION,
            "alarm" to AudioManager.STREAM_ALARM
        )

        val ACTION_ORDER = listOf("sound", "dnd", "mic", "bluetooth", "app")
    }
}
