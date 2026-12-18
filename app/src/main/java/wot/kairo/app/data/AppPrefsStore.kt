package wot.kairo.app.data

import android.content.Context
import android.content.SharedPreferences
import wot.kairo.app.ui.components.GridDisplayMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object AppPrefsStore {
    private const val PREFS_NAME = "movieappp_general_prefs"
    private const val KEY_PIP_ENABLED = "pip_auto_enter_enabled_v1"
    private const val KEY_DEFAULT_QUALITY_HEIGHT = "default_quality_height_v1"
    private const val KEY_PREFERRED_AUDIO_LANG = "preferred_audio_language_v1"
    private const val KEY_DEFAULT_GRID_STYLE = "default_grid_style_v1"

    val AUDIO_LANGUAGE_OPTIONS = listOf(
        "Original",
        "English",
        "Hindi",
        "Japanese",
        "Spanish",
        "Sub",
        "Dub"
    )

    private var prefs: SharedPreferences? = null

    private val _pipEnabled = MutableStateFlow(true)
    val pipEnabled: StateFlow<Boolean> = _pipEnabled.asStateFlow()

    // 0 means "All" (no cap); otherwise 2160, 1440, 1080, 720, 480, 360
    private val _defaultQualityHeight = MutableStateFlow(0)
    val defaultQualityHeight: StateFlow<Int> = _defaultQualityHeight.asStateFlow()

    private val _preferredAudioLanguage = MutableStateFlow("Original")
    val preferredAudioLanguage: StateFlow<String> = _preferredAudioLanguage.asStateFlow()

    private val _defaultGridStyle = MutableStateFlow(GridDisplayMode.GRID_WITH_TITLE)
    val defaultGridStyle: StateFlow<GridDisplayMode> = _defaultGridStyle.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        _pipEnabled.value = sp.getBoolean(KEY_PIP_ENABLED, true)
        _defaultQualityHeight.value = sp.getInt(KEY_DEFAULT_QUALITY_HEIGHT, 0).coerceAtLeast(0)
        _preferredAudioLanguage.value = sp.getString(KEY_PREFERRED_AUDIO_LANG, "Original")
            ?.takeIf { it.isNotBlank() } ?: "Original"
        val rawGrid = sp.getString(KEY_DEFAULT_GRID_STYLE, GridDisplayMode.GRID_WITH_TITLE.name)
        _defaultGridStyle.value = runCatching {
            GridDisplayMode.valueOf(rawGrid ?: GridDisplayMode.GRID_WITH_TITLE.name)
        }.getOrDefault(GridDisplayMode.GRID_WITH_TITLE)
    }

    fun setPipEnabled(enabled: Boolean) {
        _pipEnabled.value = enabled
        prefs?.edit()?.putBoolean(KEY_PIP_ENABLED, enabled)?.apply()
    }

    fun setDefaultQualityHeight(height: Int) {
        val clean = height.coerceAtLeast(0)
        _defaultQualityHeight.value = clean
        prefs?.edit()?.putInt(KEY_DEFAULT_QUALITY_HEIGHT, clean)?.apply()
    }

    fun setPreferredAudioLanguage(language: String) {
        val clean = language.trim().ifBlank { "Original" }
        _preferredAudioLanguage.value = clean
        prefs?.edit()?.putString(KEY_PREFERRED_AUDIO_LANG, clean)?.apply()
    }

    fun setDefaultGridStyle(style: GridDisplayMode) {
        _defaultGridStyle.value = style
        prefs?.edit()?.putString(KEY_DEFAULT_GRID_STYLE, style.name)?.apply()
    }
}
