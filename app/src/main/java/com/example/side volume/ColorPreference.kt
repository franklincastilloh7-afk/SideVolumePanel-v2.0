package com.example.sidevolume

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder

/** Preferencia que guarda un color ARGB (Int) y muestra una muestra circular. */
class ColorPreference(context: Context, attrs: AttributeSet?) : Preference(context, attrs) {

    init {
        widgetLayoutResource = R.layout.pref_color_swatch
    }

    private fun current(): Int = getPersistedInt(PanelConfig.defaultColor(key))

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val swatch = holder.findViewById(R.id.color_swatch)
        swatch?.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(current())
            setStroke(context.dp(1), 0x66808080)
        }
    }

    override fun onClick() {
        ColorPickerDialog(context, current()) { color ->
            persistInt(color)
            notifyChanged()
        }.show()
    }
}
