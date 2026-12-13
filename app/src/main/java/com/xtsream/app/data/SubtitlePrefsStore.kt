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
    private const val KEY_TEXT_COLOR = "sub_text_color_argb"
    private const val KEY_BG_COLOR = "sub_bg_color_argb"
    private const val KEY_BG_ALPHA = "sub_bg_alpha"
    private const val KEY_BOLD = "sub_bold"
    private const val KEY_EDGE_SHADOW = "sub_edge_shadow"
    private const val KEY_BOTTOM_OFFSET = "sub_bottom_offset_dp"

    private var prefs: SharedPreferences? = null

    private val _subtitleStyle = MutableStateFlow(PlayerSubtitleStyle())
    val subtitleStyle: StateFlow<PlayerSubtitleStyle> = _subtitleStyle.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        _subtitleStyle.value = PlayerSubtitleStyle(
            fontSizeSp = sp.getFloat(KEY_FONT_SIZE, 17f).coerceIn(12f, 28f),
            textColorArgb = sp.getLong(KEY_TEXT_COLOR, 0xFFFFFFFFL),
            backgroundColorArgb = sp.getLong(KEY_BG_COLOR, 0xFF0C0C10L),
            backgroundAlpha = sp.getFloat(KEY_BG_ALPHA, 0.45f).coerceIn(0f, 0.90f),
            bold = sp.getBoolean(KEY_BOLD, false),
            edgeShadow = sp.getBoolean(KEY_EDGE_SHADOW, true),
            bottomPaddingDp = sp.getFloat(KEY_BOTTOM_OFFSET, 18f).coerceIn(6f, 48f)
        )
    }

    fun update(transform: (PlayerSubtitleStyle) -> PlayerSubtitleStyle) {
        val next = transform(_subtitleStyle.value).let { s ->
            s.copy(
                fontSizeSp = s.fontSizeSp.coerceIn(12f, 28f),
                backgroundAlpha = s.backgroundAlpha.coerceIn(0f, 0.90f),
                bottomPaddingDp = s.bottomPaddingDp.coerceIn(6f, 48f)
            )
        }
        _subtitleStyle.value = next
        prefs?.edit()
            ?.putFloat(KEY_FONT_SIZE, next.fontSizeSp)
            ?.putLong(KEY_TEXT_COLOR, next.textColorArgb)
            ?.putLong(KEY_BG_COLOR, next.backgroundColorArgb)
            ?.putFloat(KEY_BG_ALPHA, next.backgroundAlpha)
            ?.putBoolean(KEY_BOLD, next.bold)
            ?.putBoolean(KEY_EDGE_SHADOW, next.edgeShadow)
            ?.putFloat(KEY_BOTTOM_OFFSET, next.bottomPaddingDp)
            ?.apply()
    }

    fun reset() {
        update { PlayerSubtitleStyle() }
    }
}
