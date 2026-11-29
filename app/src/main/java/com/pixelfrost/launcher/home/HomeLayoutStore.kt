package com.pixelfrost.launcher.home

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

sealed class HomeEntry {
    data class App(val packageName: String) : HomeEntry()
    data class Folder(
        val id: String,
        val name: String,
        val packages: List<String>,
    ) : HomeEntry()
}

object HomeLayoutStore {
    private const val PREFS = "home_layout"
    private const val KEY_LAYOUT = "layout"
    private const val KEY_HIDDEN = "hidden"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun loadLayout(context: Context): List<HomeEntry> {
        val raw = prefs(context).getString(KEY_LAYOUT, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            val result = mutableListOf<HomeEntry>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                if (obj.getString("type") == "app") {
                    result.add(HomeEntry.App(obj.getString("pkg")))
                } else {
                    val pkgs = obj.getJSONArray("pkgs")
                    val list = (0 until pkgs.length()).map { pkgs.getString(it) }
                    result.add(HomeEntry.Folder(obj.getString("id"), obj.getString("name"), list))
                }
            }
            result
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveLayout(context: Context, layout: List<HomeEntry>) {
        val array = JSONArray()
        layout.forEach { entry ->
            val obj = JSONObject()
            when (entry) {
                is HomeEntry.App -> {
                    obj.put("type", "app")
                    obj.put("pkg", entry.packageName)
                }
                is HomeEntry.Folder -> {
                    obj.put("type", "folder")
                    obj.put("id", entry.id)
                    obj.put("name", entry.name)
                    obj.put("pkgs", JSONArray(entry.packages))
                }
            }
            array.put(obj)
        }
        prefs(context).edit().putString(KEY_LAYOUT, array.toString()).apply()
    }

    fun loadHidden(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_HIDDEN, emptySet())?.toSet() ?: emptySet()

    fun saveHidden(context: Context, hidden: Set<String>) {
        prefs(context).edit().putStringSet(KEY_HIDDEN, hidden).apply()
    }
}
