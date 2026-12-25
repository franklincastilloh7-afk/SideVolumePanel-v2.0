package com.example.sidevolume

import android.content.Context
import androidx.preference.PreferenceManager
import org.json.JSONArray
import org.json.JSONObject

/** Exporta/importa los ajustes como JSON (los iconos personalizados no se incluyen). */
object Backup {

    fun export(ctx: Context): String {
        val prefs = PreferenceManager.getDefaultSharedPreferences(ctx)
        val data = JSONObject()
        for ((k, v) in prefs.all) {
            if (k == Keys.ICONS_VERSION) continue
            when (v) {
                is Boolean -> data.put(k, JSONObject().put("t", "b").put("v", v))
                is Int -> data.put(k, JSONObject().put("t", "i").put("v", v))
                is String -> data.put(k, JSONObject().put("t", "s").put("v", v))
                is Set<*> -> data.put(
                    k,
                    JSONObject().put("t", "set").put("v", JSONArray(v.map { it.toString() }))
                )
            }
        }
        return JSONObject()
            .put("app", "SideVolumePanel")
            .put("version", 2)
            .put("prefs", data)
            .toString(2)
    }

    fun import(ctx: Context, json: String): Boolean {
        return try {
            val data = JSONObject(json).getJSONObject("prefs")
            val editor = PreferenceManager.getDefaultSharedPreferences(ctx).edit()
            editor.clear()
            val keys = data.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val o = data.getJSONObject(k)
                when (o.getString("t")) {
                    "b" -> editor.putBoolean(k, o.getBoolean("v"))
                    "i" -> editor.putInt(k, o.getInt("v"))
                    "s" -> editor.putString(k, o.getString("v"))
                    "set" -> {
                        val arr = o.getJSONArray("v")
                        val set = HashSet<String>()
                        for (i in 0 until arr.length()) set.add(arr.getString(i))
                        editor.putStringSet(k, set)
                    }
                }
            }
            editor.apply()
            true
        } catch (e: Exception) {
            false
        }
    }
}
