package com.example.sidevolume

import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Menu
import android.view.MenuItem
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager

/**
 * Pantalla de ajustes. Cada cambio muestra el panel real (vista previa en vivo)
 * siempre que el servicio de accesibilidad esté activado.
 */
class SettingsActivity : AppCompatActivity(),
    PreferenceFragmentCompat.OnPreferenceStartFragmentCallback,
    SharedPreferences.OnSharedPreferenceChangeListener {

    private var previewExpanded = false
    private val ui = Handler(Looper.getMainLooper())
    private val previewRunnable = Runnable {
        VolumeAccessibilityService.instance?.preview(previewExpanded)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        setSupportActionBar(findViewById(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.settings_container, RootFragment())
                .commit()
        }
    }

    override fun onResume() {
        super.onResume()
        PreferenceManager.getDefaultSharedPreferences(this)
            .registerOnSharedPreferenceChangeListener(this)
    }

    override fun onPause() {
        PreferenceManager.getDefaultSharedPreferences(this)
            .unregisterOnSharedPreferenceChangeListener(this)
        ui.removeCallbacks(previewRunnable)
        super.onPause()
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        ui.removeCallbacks(previewRunnable)
        ui.postDelayed(previewRunnable, 150L)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.settings_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_preview_compact -> {
                previewExpanded = false
                showPreviewNow()
                true
            }
            R.id.action_preview_expanded -> {
                previewExpanded = true
                showPreviewNow()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun showPreviewNow() {
        val service = VolumeAccessibilityService.instance
        if (service == null) {
            Toast.makeText(this, R.string.toast_no_service, Toast.LENGTH_LONG).show()
        } else {
            service.preview(previewExpanded)
        }
    }

    override fun onPreferenceStartFragment(
        caller: PreferenceFragmentCompat,
        pref: Preference
    ): Boolean {
        val name = pref.fragment ?: return false
        val fragment = supportFragmentManager.fragmentFactory.instantiate(classLoader, name)
        fragment.arguments = pref.extras
        supportFragmentManager.beginTransaction()
            .replace(R.id.settings_container, fragment)
            .addToBackStack(null)
            .commit()
        return true
    }

    override fun onSupportNavigateUp(): Boolean {
        if (supportFragmentManager.popBackStackImmediate()) return true
        finish()
        return true
    }
}
