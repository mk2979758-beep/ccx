package com.lifeos.app.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File

private val Context.ds by preferencesDataStore("lifeos_settings")

const val DEFAULT_ACCENT: Int = 0xFFFF6B9D.toInt()

data class Prefs(
    val mode: String = "SYSTEM",
    val accent: Int = DEFAULT_ACCENT,
    val blur: Float = 0.5f,
    val alpha: Float = 0.55f,
    val corner: Int = 26,
    val wallpaper: String = "",
    val wzoom: Float = 1f,
    val wx: Float = 0f,
    val wy: Float = 0f,
    val themes: Set<String> = emptySet()
)

private val MODE = stringPreferencesKey("mode")
private val ACCENT = intPreferencesKey("accent")
private val BLUR = floatPreferencesKey("blur")
private val ALPHA = floatPreferencesKey("alpha")
private val CORNER = intPreferencesKey("corner")
private val WALL = stringPreferencesKey("wallpaper")
private val WZ = floatPreferencesKey("wzoom")
private val WX = floatPreferencesKey("wx")
private val WY = floatPreferencesKey("wy")
private val THEMES = stringSetPreferencesKey("themes")

class SettingsRepo(private val c: Context) {
    val flow: Flow<Prefs> = c.ds.data.map { p ->
        Prefs(
            p[MODE] ?: "SYSTEM", p[ACCENT] ?: DEFAULT_ACCENT, p[BLUR] ?: 0.5f, p[ALPHA] ?: 0.55f,
            p[CORNER] ?: 26, p[WALL] ?: "", p[WZ] ?: 1f, p[WX] ?: 0f, p[WY] ?: 0f, p[THEMES] ?: emptySet()
        )
    }

    suspend fun setMode(m: String) { c.ds.edit { it[MODE] = m } }
    suspend fun setAccent(a: Int) { c.ds.edit { it[ACCENT] = a } }
    suspend fun setBlur(v: Float) { c.ds.edit { it[BLUR] = v } }
    suspend fun setAlpha(v: Float) { c.ds.edit { it[ALPHA] = v } }
    suspend fun setCorner(v: Int) { c.ds.edit { it[CORNER] = v } }
    suspend fun setCrop(z: Float, x: Float, y: Float) { c.ds.edit { it[WZ] = z; it[WX] = x; it[WY] = y } }
    suspend fun setWallpaper(path: String) {
        c.ds.edit { it[WALL] = path; it[WZ] = 1f; it[WX] = 0f; it[WY] = 0f }
    }

    /** Theme entry format: name|accent|blur|alpha|corner */
    suspend fun saveTheme(name: String, p: Prefs) {
        val clean = name.replace("|", " ").trim().ifBlank { "My theme" }
        val entry = "$clean|${p.accent}|${p.blur}|${p.alpha}|${p.corner}"
        c.ds.edit { prefs ->
            val cur = (prefs[THEMES] ?: emptySet()).filterNot { it.substringBefore('|') == clean }
            prefs[THEMES] = (cur + entry).toSet()
        }
    }

    suspend fun deleteTheme(entry: String) { c.ds.edit { it[THEMES] = (it[THEMES] ?: emptySet()) - entry } }

    suspend fun applyTheme(entry: String) {
        val s = entry.split('|')
        if (s.size < 5) return
        c.ds.edit {
            it[ACCENT] = s[1].toIntOrNull() ?: DEFAULT_ACCENT
            it[BLUR] = s[2].toFloatOrNull() ?: 0.5f
            it[ALPHA] = s[3].toFloatOrNull() ?: 0.55f
            it[CORNER] = s[4].toIntOrNull() ?: 26
        }
    }

    /** Restores the default Pearl White / Blush Pink Liquid Glass look. Saved themes are kept. */
    suspend fun resetAppearance() {
        c.ds.edit { it.remove(MODE); it.remove(ACCENT); it.remove(BLUR); it.remove(ALPHA); it.remove(CORNER)
            it.remove(WALL); it.remove(WZ); it.remove(WX); it.remove(WY) }
    }

    suspend fun clearAll() {
        c.ds.edit { it.clear() }
        c.filesDir.listFiles { f -> f.name.startsWith("wallpaper_") }?.forEach(File::delete)
    }
}
