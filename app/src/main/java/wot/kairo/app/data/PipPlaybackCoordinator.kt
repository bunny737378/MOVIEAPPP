package wot.kairo.app.data

import android.util.Rational
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PipPlaybackSnapshot(
    val isPlaying: Boolean = false,
    val aspectRatio: Rational = Rational(16, 9)
)

object PipPlaybackCoordinator {
    private val lock = Any()
    private val activeEngines = linkedMapOf<Int, PipPlaybackSnapshot>()

    private val _isAnyVideoPlaying = MutableStateFlow(false)
    val isAnyVideoPlaying: StateFlow<Boolean> = _isAnyVideoPlaying.asStateFlow()

    private val _activeAspectRatio = MutableStateFlow(Rational(16, 9))
    val activeAspectRatio: StateFlow<Rational> = _activeAspectRatio.asStateFlow()

    fun updatePlayback(
        engineId: Int,
        isPlaying: Boolean,
        videoWidth: Int,
        videoHeight: Int
    ) {
        val safeRatio = sanitizePipAspectRatio(videoWidth, videoHeight)
        synchronized(lock) {
            if (isPlaying) {
                activeEngines[engineId] = PipPlaybackSnapshot(isPlaying = true, aspectRatio = safeRatio)
            } else {
                activeEngines[engineId] = PipPlaybackSnapshot(isPlaying = false, aspectRatio = safeRatio)
            }
            recomputeLocked()
        }
    }

    fun clearPlayback(engineId: Int) {
        synchronized(lock) {
            if (activeEngines.remove(engineId) != null) {
                recomputeLocked()
            }
        }
    }

    private fun recomputeLocked() {
        val playing = activeEngines.values.lastOrNull { it.isPlaying }
        _isAnyVideoPlaying.value = playing != null
        _activeAspectRatio.value = playing?.aspectRatio ?: Rational(16, 9)
    }

    private fun sanitizePipAspectRatio(width: Int, height: Int): Rational {
        if (width <= 0 || height <= 0) return Rational(16, 9)
        val raw = width.toFloat() / height.toFloat()
        // Android requires PiP Rational strictly inside [0.418410f, 2.390000f]
        val clamped = raw.coerceIn(0.45f, 2.35f)
        val scaledHeight = 1000
        val scaledWidth = (clamped * scaledHeight).toInt().coerceIn(450, 2350)
        return Rational(scaledWidth, scaledHeight)
    }
}
