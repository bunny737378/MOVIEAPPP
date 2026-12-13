package com.xtsream.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppThemePreset(
    val id: String,
    val label: String,
    val subtitle: String
) {
    SYSTEM("system", "System", "Follow device theme"),
    LIGHT("light", "Light", "Clean bright daylight surface"),
    DARK("dark", "Dark", "Deep charcoal studio look"),
    OBSIDIAN("obsidian", "Crimson", "True obsidian black & crimson"),
    MIDNIGHT("midnight", "Midnight", "Cool slate & cobalt blue"),
    EMERALD("emerald", "Emerald", "Editorial noir & emerald green");

    companion object {
        fun fromId(id: String?): AppThemePreset =
            entries.firstOrNull { it.id == id } ?: DARK
    }
}

object AppThemeStore {
    private const val PREFS_NAME = "movieappp_appearance_prefs"
    private const val KEY_THEME_PRESET = "app_theme_preset_v1"

    private var prefs: SharedPreferences? = null

    private val _themePreset = MutableStateFlow(AppThemePreset.DARK)
    val themePreset: StateFlow<AppThemePreset> = _themePreset.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        _themePreset.value = AppThemePreset.fromId(sp.getString(KEY_THEME_PRESET, AppThemePreset.DARK.id))
    }

    fun setThemePreset(preset: AppThemePreset) {
        _themePreset.value = preset
        prefs?.edit()?.putString(KEY_THEME_PRESET, preset.id)?.apply()
    }
}
