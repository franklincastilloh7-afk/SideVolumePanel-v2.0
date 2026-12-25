package com.example.sidevolume

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils

/** Selector de color sencillo: matiz, saturación, brillo, opacidad y código hexadecimal. */
class ColorPickerDialog(
    private val context: Context,
    initial: Int,
    private val onPicked: (Int) -> Unit
) {
    private val hsv = FloatArray(3)
    private var alpha = Color.alpha(initial)
    private var updating = false

    private lateinit var swatch: View
    private lateinit var hex: EditText
    private lateinit var sbHue: SeekBar
    private lateinit var sbSat: SeekBar
    private lateinit var sbVal: SeekBar
    private lateinit var sbAlpha: SeekBar

    init {
        Color.colorToHSV(initial, hsv)
    }

    private fun color(): Int = ColorUtils.setAlphaComponent(Color.HSVToColor(hsv), alpha)

    fun show() {
        val pad = context.dp(20)
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }
        swatch = View(context)
        col.addView(
            swatch,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, context.dp(56))
        )

        sbHue = addSeek(col, context.getString(R.string.color_hue), 360, hsv[0].toInt()) {
            hsv[0] = it.toFloat(); sync(true)
        }
        sbSat = addSeek(col, context.getString(R.string.color_saturation), 100, (hsv[1] * 100).toInt()) {
            hsv[1] = it / 100f; sync(true)
        }
        sbVal = addSeek(col, context.getString(R.string.color_brightness), 100, (hsv[2] * 100).toInt()) {
            hsv[2] = it / 100f; sync(true)
        }
        sbAlpha = addSeek(col, context.getString(R.string.color_opacity), 255, alpha) {
            alpha = it; sync(true)
        }

        hex = EditText(context).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setSingleLine(true)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (updating) return
                    try {
                        val c = Color.parseColor(s.toString().trim())
                        Color.colorToHSV(c, hsv)
                        val alphaInt = Color.alpha(c)
                        alpha = alphaInt / 255f
                        updating = true
                        sbHue.progress = hsv[0].toInt()
                        sbSat.progress = (hsv[1] * 100).toInt()
                        sbVal.progress = (hsv[2] * 100).toInt()
                        sbAlpha.progress = alphaInt
                        updating = false
                        sync(false)
                    } catch (e: IllegalArgumentException) {
                        // texto incompleto: se ignora
                    }
                }
            })
        }
        col.addView(hex)
        sync(true)

        AlertDialog.Builder(context)
            .setTitle(R.string.pick_color)
            .setView(col)
            .setPositiveButton(android.R.string.ok) { _, _ -> onPicked(color()) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun sync(writeHex: Boolean) {
        val c = color()
        swatch.background = GradientDrawable().apply {
            setColor(c)
            cornerRadius = context.dpf(12f)
            setStroke(context.dp(1), 0x66808080)
        }
        if (writeHex) {
            updating = true
            hex.setText(String.format("#%08X", c))
            updating = false
        }
    }

    private fun addSeek(
        parent: LinearLayout,
        label: String,
        limit: Int,
        value: Int,
        onChange: (Int) -> Unit
    ): SeekBar {
        parent.addView(TextView(context).apply {
            text = label
            setPadding(0, context.dp(10), 0, 0)
        })
        val bar = SeekBar(context)
        bar.max = limit
        bar.progress = value
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser && !updating) onChange(p)
            }

            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        parent.addView(bar)
        return bar
    }
}
