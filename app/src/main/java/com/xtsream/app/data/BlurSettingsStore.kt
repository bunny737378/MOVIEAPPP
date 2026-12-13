package com.xtsream.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object BlurSettingsStore {
    private const val PREFS_NAME = "movieappp_appearance_prefs"
    private const val KEY_BLUR_RADIUS = "glass_blur_radius_dp"
    const val DEFAULT_BLUR_RADIUS = 18f
    const val MIN_BLUR_RADIUS = 7f
    const val MAX_BLUR_RADIUS = 35f

    private var prefs: SharedPreferences? = null

    private val _blurRadius = MutableStateFlow(DEFAULT_BLUR_RADIUS)
    val blurRadius: StateFlow<Float> = _blurRadius.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        _blurRadius.value = sp.getFloat(KEY_BLUR_RADIUS, DEFAULT_BLUR_RADIUS)
            .coerceIn(MIN_BLUR_RADIUS, MAX_BLUR_RADIUS)
    }

    fun setBlurRadius(radiusDp: Float) {
        val clamped = radiusDp.coerceIn(MIN_BLUR_RADIUS, MAX_BLUR_RADIUS)
        _blurRadius.value = clamped
        prefs?.edit()?.putFloat(KEY_BLUR_RADIUS, clamped)?.apply()
    }
}
