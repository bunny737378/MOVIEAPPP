package com.xtsream.app.data

import android.content.Context
import android.content.SharedPreferences
import com.xtsream.player.model.PlayerSubtitleStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object SubtitlePrefsStore {
    private const val PREFS_NAME = "movieappp_subtitle_prefs"
    private const val KEY_FONT_SIZE = "sub_font_size_sp"
    private const val KEY_LANDSCAPE_FONT_SIZE = "sub_landscape_font_size_sp"
    private const val KEY_PORTRAIT_FONT_SIZE = "sub_portrait_font_size_sp"
    private const val KEY_TEXT_COLOR = "sub_text_color_argb"
    private const val KEY_BG_COLOR = "sub_bg_color_argb"
    private const val KEY_BG_ALPHA = "sub_bg_alpha"
    private const val KEY_BOLD = "sub_bold"
    private const val KEY_EDGE_SHADOW = "sub_edge_shadow"
    private const val KEY_LANDSCAPE_HORIZ_BIAS = "sub_landscape_horiz_bias"
    private const val KEY_LANDSCAPE_VERT_BIAS = "sub_landscape_vert_bias"
    private const val KEY_PORTRAIT_HORIZ_BIAS = "sub_portrait_horiz_bias"
    private const val KEY_PORTRAIT_VERT_BIAS = "sub_portrait_vert_bias"

    private var prefs: SharedPreferences? = null

    private val _subtitleStyle = MutableStateFlow(PlayerSubtitleStyle())
    val subtitleStyle: StateFlow<PlayerSubtitleStyle> = _subtitleStyle.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        val legacySize = sp.getFloat(KEY_FONT_SIZE, 18f).coerceIn(10f, 36f)
        _subtitleStyle.value = PlayerSubtitleStyle(
            landscapeFontSizeSp = sp.getFloat(KEY_LANDSCAPE_FONT_SIZE, legacySize).coerceIn(10f, 36f),
            portraitFontSizeSp = sp.getFloat(KEY_PORTRAIT_FONT_SIZE, (legacySize - 3f).coerceIn(10f, 32f)).coerceIn(10f, 36f),
            textColorArgb = sp.getLong(KEY_TEXT_COLOR, 0xFFFFFFFFL),
            backgroundColorArgb = sp.getLong(KEY_BG_COLOR, 0xFF0C0C10L),
            backgroundAlpha = sp.getFloat(KEY_BG_ALPHA, 0.45f).coerceIn(0f, 0.90f),
            bold = sp.getBoolean(KEY_BOLD, false),
            edgeShadow = sp.getBoolean(KEY_EDGE_SHADOW, true),
            landscapeHorizontalBias = sp.getFloat(KEY_LANDSCAPE_HORIZ_BIAS, 0f).coerceIn(-1f, 1f),
            landscapeVerticalBias = sp.getFloat(KEY_LANDSCAPE_VERT_BIAS, 0.88f).coerceIn(-1f, 1f),
            portraitHorizontalBias = sp.getFloat(KEY_PORTRAIT_HORIZ_BIAS, 0f).coerceIn(-1f, 1f),
            portraitVerticalBias = sp.getFloat(KEY_PORTRAIT_VERT_BIAS, 0.88f).coerceIn(-1f, 1f)
        )
    }

    fun update(transform: (PlayerSubtitleStyle) -> PlayerSubtitleStyle) {
        val next = transform(_subtitleStyle.value).let { s ->
            s.copy(
                landscapeFontSizeSp = s.landscapeFontSizeSp.coerceIn(10f, 36f),
                portraitFontSizeSp = s.portraitFontSizeSp.coerceIn(10f, 36f),
                backgroundAlpha = s.backgroundAlpha.coerceIn(0f, 0.90f),
                landscapeHorizontalBias = s.landscapeHorizontalBias.coerceIn(-1f, 1f),
                landscapeVerticalBias = s.landscapeVerticalBias.coerceIn(-1f, 1f),
                portraitHorizontalBias = s.portraitHorizontalBias.coerceIn(-1f, 1f),
                portraitVerticalBias = s.portraitVerticalBias.coerceIn(-1f, 1f)
            )
        }
        _subtitleStyle.value = next
        prefs?.edit()
            ?.putFloat(KEY_LANDSCAPE_FONT_SIZE, next.landscapeFontSizeSp)
            ?.putFloat(KEY_PORTRAIT_FONT_SIZE, next.portraitFontSizeSp)
            ?.putLong(KEY_TEXT_COLOR, next.textColorArgb)
            ?.putLong(KEY_BG_COLOR, next.backgroundColorArgb)
            ?.putFloat(KEY_BG_ALPHA, next.backgroundAlpha)
            ?.putBoolean(KEY_BOLD, next.bold)
            ?.putBoolean(KEY_EDGE_SHADOW, next.edgeShadow)
            ?.putFloat(KEY_LANDSCAPE_HORIZ_BIAS, next.landscapeHorizontalBias)
            ?.putFloat(KEY_LANDSCAPE_VERT_BIAS, next.landscapeVerticalBias)
            ?.putFloat(KEY_PORTRAIT_HORIZ_BIAS, next.portraitHorizontalBias)
            ?.putFloat(KEY_PORTRAIT_VERT_BIAS, next.portraitVerticalBias)
            ?.apply()
    }

    fun reset() {
        update { PlayerSubtitleStyle() }
    }
}
