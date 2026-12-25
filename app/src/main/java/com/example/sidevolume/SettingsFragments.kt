package com.example.sidevolume

import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.annotation.XmlRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import com.google.android.material.color.MaterialColors

abstract class BasePrefFragment(
    @XmlRes private val xml: Int,
    @StringRes private val title: Int
) : PreferenceFragmentCompat() {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(xml, rootKey)
        onPrefsReady()
    }

    open fun onPrefsReady() {}

    override fun onResume() {
        super.onResume()
        (activity as? AppCompatActivity)?.supportActionBar?.setTitle(title)
    }

    protected fun toast(@StringRes id: Int) {
        Toast.makeText(requireContext(), id, Toast.LENGTH_SHORT).show()
    }
}

class RootFragment : BasePrefFragment(R.xml.pref_root, R.string.app_name)

class AppearanceFragment : BasePrefFragment(R.xml.pref_appearance, R.string.pref_cat_appearance) {
    override fun onPrefsReady() {
        val theme = findPreference<ListPreference>(Keys.THEME)
        fun update(value: String?) {
            listOf(Keys.COLOR_SURFACE, Keys.COLOR_TRACK, Keys.COLOR_ACCENT, Keys.COLOR_ICON)
                .forEach { findPreference<Preference>(it)?.isEnabled = value == "custom" }
        }
        update(theme?.value)
        theme?.setOnPreferenceChangeListener { _, newValue ->
            update(newValue as? String)
            true
        }
    }
}

class LayoutFragment : BasePrefFragment(R.xml.pref_layout, R.string.pref_cat_layout)

class AnimationsFragment : BasePrefFragment(R.xml.pref_animations, R.string.pref_cat_animations)

class BehaviorFragment : BasePrefFragment(R.xml.pref_behavior, R.string.pref_cat_behavior)

class IconsFragment : BasePrefFragment(R.xml.pref_icons, R.string.pref_cat_icons) {

    private var pendingKey: IconKey? = null
    private val previews = HashMap<IconKey, Preference>()

    private val picker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val k = pendingKey
        if (uri != null && k != null) {
            if (IconProvider.saveCustom(requireContext(), k, uri)) {
                afterChange(k)
            } else {
                toast(R.string.icon_error)
            }
        }
    }

    override fun onPrefsReady() {
        val category = findPreference<PreferenceCategory>("icons_list") ?: return
        for (iconKey in IconKey.values()) {
            val p = Preference(requireContext())
            p.key = "icon_pref_" + iconKey.id
            p.setTitle(iconKey.label)
            p.isPersistent = false
            p.isIconSpaceReserved = true
            p.setOnPreferenceClickListener {
                showDialog(iconKey)
                true
            }
            category.addPreference(p)
            previews[iconKey] = p
            updatePreview(iconKey)
        }
        findPreference<Preference>("icons_reset_all")?.setOnPreferenceClickListener {
            IconProvider.clearAll(requireContext())
            IconKey.values().forEach { updatePreview(it) }
            bumpVersion()
            true
        }
    }

    private fun showDialog(iconKey: IconKey) {
        AlertDialog.Builder(requireContext())
            .setTitle(iconKey.label)
            .setItems(
                arrayOf(getString(R.string.icon_pick), getString(R.string.icon_restore))
            ) { _, which ->
                if (which == 0) {
                    pendingKey = iconKey
                    picker.launch("image/*")
                } else {
                    IconProvider.clear(requireContext(), iconKey)
                    afterChange(iconKey)
                }
            }
            .show()
    }

    private fun afterChange(iconKey: IconKey) {
        updatePreview(iconKey)
        bumpVersion()
    }

    private fun bumpVersion() {
        PreferenceManager.getDefaultSharedPreferences(requireContext())
            .edit().putLong(Keys.ICONS_VERSION, System.currentTimeMillis()).apply()
    }

    private fun updatePreview(iconKey: IconKey) {
        val p = previews[iconKey] ?: return
        val ctx = requireContext()
        val custom = IconProvider.hasCustom(ctx, iconKey)
        val loaded = IconProvider.load(ctx, iconKey, false)
        val drawable = loaded.drawable
        if (!custom) {
            drawable.setTint(
                MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnSurface, Color.DKGRAY)
            )
        }
        p.icon = drawable
        p.setSummary(if (custom) R.string.icon_custom else R.string.icon_default)
    }
}

class BackupFragment : BasePrefFragment(R.xml.pref_backup, R.string.pref_cat_backup) {

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                requireContext().contentResolver.openOutputStream(uri)?.use {
                    it.write(Backup.export(requireContext()).toByteArray())
                }
                toast(R.string.backup_exported)
            } catch (e: Exception) {
                toast(R.string.backup_error)
            }
        }
    }

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val text = try {
                requireContext().contentResolver.openInputStream(uri)?.use { String(it.readBytes()) }
            } catch (e: Exception) {
                null
            }
            if (text != null && Backup.import(requireContext(), text)) {
                toast(R.string.backup_imported)
                requireActivity().recreate()
            } else {
                toast(R.string.backup_error)
            }
        }
    }

    override fun onPrefsReady() {
        findPreference<Preference>("backup_export")?.setOnPreferenceClickListener {
            exportLauncher.launch("sidevolume-ajustes.json")
            true
        }
        findPreference<Preference>("backup_import")?.setOnPreferenceClickListener {
            importLauncher.launch(arrayOf("*/*"))
            true
        }
        findPreference<Preference>("backup_reset")?.setOnPreferenceClickListener {
            AlertDialog.Builder(requireContext())
                .setTitle(R.string.pref_reset)
                .setMessage(R.string.pref_reset_confirm)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    PreferenceManager.getDefaultSharedPreferences(requireContext())
                        .edit().clear().apply()
                    IconProvider.clearAll(requireContext())
                    requireActivity().recreate()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            true
        }
    }
}
