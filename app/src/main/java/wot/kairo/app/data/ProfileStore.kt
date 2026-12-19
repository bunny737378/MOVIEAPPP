package wot.kairo.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Immutable
data class ProfileAvatarPreset(
    val id: Int,
    val name: String,
    val bgTop: Color,
    val bgBottom: Color,
    val skinTone: Color,
    val hairColor: Color,
    val outfitColor: Color,
    val accentColor: Color,
    val styleVariant: Int
)

object ProfileStore {
    private const val PREFS_NAME = "kairo_profile_prefs"
    private const val KEY_DISPLAY_NAME = "profile_display_name_v1"
    private const val KEY_AVATAR_ID = "profile_avatar_id_v1"
    const val DEFAULT_DISPLAY_NAME = "Kairo User"

    val AVATAR_PRESETS: List<ProfileAvatarPreset> = listOf(
        ProfileAvatarPreset(0, "Crimson Pulse", Color(0xFF2E1E38), Color(0xFF1A1426), Color(0xFFF3C6A5), Color(0xFF1E1B24), Color(0xFF5D5FEF), Color(0xFFFFB74D), 0),
        ProfileAvatarPreset(1, "Cobalt Drift", Color(0xFF152A44), Color(0xFF0E1A2C), Color(0xFFE0AC8B), Color(0xFF2A211C), Color(0xFF2E86DE), Color(0xFF4DD0E1), 1),
        ProfileAvatarPreset(2, "Emerald Tide", Color(0xFF13362F), Color(0xFF0B211D), Color(0xFFF7D5B9), Color(0xFF3E2723), Color(0xFF1E9E76), Color(0xFFA7F3D0), 2),
        ProfileAvatarPreset(3, "Amber Dusk", Color(0xFF422618), Color(0xFF26160D), Color(0xFFC6865C), Color(0xFF171316), Color(0xFFD97706), Color(0xFFFDE68A), 3),
        ProfileAvatarPreset(4, "Violet Aura", Color(0xFF311B47), Color(0xFF1C102B), Color(0xFFF5CBA7), Color(0xFF4A2C59), Color(0xFF8B5CF6), Color(0xFFF472B6), 4),
        ProfileAvatarPreset(5, "Oceanic", Color(0xFF12344D), Color(0xFF0A1D2E), Color(0xFF8D5524), Color(0xFF18181B), Color(0xFF0EA5E9), Color(0xFFBAE6FD), 5),
        ProfileAvatarPreset(6, "Jade Spirit", Color(0xFF183A37), Color(0xFF0F2422), Color(0xFFEBBE9B), Color(0xFF263238), Color(0xFF10B981), Color(0xFFFBBF24), 6),
        ProfileAvatarPreset(7, "Gold Horizon", Color(0xFF3D3014), Color(0xFF241B0A), Color(0xFFF2C29B), Color(0xFF5D4037), Color(0xFFF59E0B), Color(0xFFFEF08A), 7),
        ProfileAvatarPreset(8, "Slate Mono", Color(0xFF282D38), Color(0xFF171A21), Color(0xFFD2996C), Color(0xFF202229), Color(0xFF64748B), Color(0xFFE2E8F0), 8),
        ProfileAvatarPreset(9, "Teal Spark", Color(0xFF133A42), Color(0xFF0A2126), Color(0xFFF7D1B5), Color(0xFF1E293B), Color(0xFF14B8A6), Color(0xFF67E8F9), 9),
        ProfileAvatarPreset(10, "Plum Velvet", Color(0xFF3E1F38), Color(0xFF241121), Color(0xFFB4784E), Color(0xFF1A161F), Color(0xFFA855F7), Color(0xFFF9A8D4), 10),
        ProfileAvatarPreset(11, "Pine Mist", Color(0xFF1A3524), Color(0xFF102016), Color(0xFFF0C4A0), Color(0xFF3F2D20), Color(0xFF22C55E), Color(0xFFBBF7D0), 11),
        ProfileAvatarPreset(12, "Copper Glow", Color(0xFF45241D), Color(0xFF29140F), Color(0xFFE6AC86), Color(0xFF2B1B17), Color(0xFFEA580C), Color(0xFFFDBA74), 12),
        ProfileAvatarPreset(13, "Indigo Night", Color(0xFF1C2047), Color(0xFF10132B), Color(0xFFF8D6BE), Color(0xFF1F2437), Color(0xFF6366F1), Color(0xFFA5B4FC), 13),
        ProfileAvatarPreset(14, "Mint Breeze", Color(0xFF153B34), Color(0xFF0C221E), Color(0xFFC88D66), Color(0xFF1B2A26), Color(0xFF34D399), Color(0xFFD1FAE5), 14),
        ProfileAvatarPreset(15, "Bronze Crest", Color(0xFF3A291D), Color(0xFF221710), Color(0xFFF3C6A5), Color(0xFF4E342E), Color(0xFFB45309), Color(0xFFFCD34D), 15),
        ProfileAvatarPreset(16, "Cyan Pulse", Color(0xFF103445), Color(0xFF081D27), Color(0xFF9C623E), Color(0xFF161E29), Color(0xFF06B6D4), Color(0xFF22D3EE), 16),
        ProfileAvatarPreset(17, "Sage Zen", Color(0xFF24382C), Color(0xFF142119), Color(0xFFF5D0B5), Color(0xFF374151), Color(0xFF4ADE80), Color(0xFFECFDF5), 17),
        ProfileAvatarPreset(18, "Orchid Beam", Color(0xFF391D42), Color(0xFF211026), Color(0xFFD99E73), Color(0xFF23182E), Color(0xFFC084FC), Color(0xFFFBCFE8), 18),
        ProfileAvatarPreset(19, "Steel Orbit", Color(0xFF1E293B), Color(0xFF0F172A), Color(0xFFEDC2A3), Color(0xFF334155), Color(0xFF38BDF8), Color(0xFF93C5FD), 19),
        ProfileAvatarPreset(20, "Sand Dune", Color(0xFF423421), Color(0xFF261D12), Color(0xFFAD714C), Color(0xFF292019), Color(0xFFEAB308), Color(0xFFFEF9C3), 20),
        ProfileAvatarPreset(21, "Forest Echo", Color(0xFF163829), Color(0xFF0C2017), Color(0xFFF6D2B7), Color(0xFF1B3025), Color(0xFF059669), Color(0xFF6EE7B7), 21),
        ProfileAvatarPreset(22, "Aurora Sky", Color(0xFF172B49), Color(0xFF0C182B), Color(0xFFC98C63), Color(0xFF192236), Color(0xFF3B82F6), Color(0xFF60A5FA), 22),
        ProfileAvatarPreset(23, "Ochre Flame", Color(0xFF402B16), Color(0xFF24180B), Color(0xFFF0C29F), Color(0xFF3B2314), Color(0xFFF97316), Color(0xFFFED7AA), 23),
        ProfileAvatarPreset(24, "Lavender Fog", Color(0xFF2A2347), Color(0xFF171329), Color(0xFFE8B490), Color(0xFF2C2545), Color(0xFF7C3AED), Color(0xFFDDD6FE), 24),
        ProfileAvatarPreset(25, "Deep Lagoon", Color(0xFF0F313D), Color(0xFF081B22), Color(0xFF9E6440), Color(0xFF12232B), Color(0xFF0D9488), Color(0xFF5EEAD4), 25)
    )

    private var prefs: SharedPreferences? = null

    private val _displayName = MutableStateFlow(DEFAULT_DISPLAY_NAME)
    val displayName: StateFlow<String> = _displayName.asStateFlow()

    private val _avatarId = MutableStateFlow(0)
    val avatarId: StateFlow<Int> = _avatarId.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        _displayName.value = sp.getString(KEY_DISPLAY_NAME, DEFAULT_DISPLAY_NAME)
            ?.trim()?.takeIf { it.isNotBlank() } ?: DEFAULT_DISPLAY_NAME
        _avatarId.value = sp.getInt(KEY_AVATAR_ID, 0).coerceIn(0, AVATAR_PRESETS.lastIndex)
    }

    fun setDisplayName(name: String) {
        val clean = name.trim().ifBlank { DEFAULT_DISPLAY_NAME }.take(32)
        _displayName.value = clean
        prefs?.edit()?.putString(KEY_DISPLAY_NAME, clean)?.apply()
    }

    fun setAvatarId(id: Int) {
        val clean = id.coerceIn(0, AVATAR_PRESETS.lastIndex)
        _avatarId.value = clean
        prefs?.edit()?.putInt(KEY_AVATAR_ID, clean)?.apply()
    }

    fun presetFor(id: Int): ProfileAvatarPreset =
        AVATAR_PRESETS[id.coerceIn(0, AVATAR_PRESETS.lastIndex)]
}

@Composable
fun ProfileAvatarCanvas(
    avatarId: Int,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val preset = ProfileStore.presetFor(avatarId)
    Canvas(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
    ) {
        val w = this.size.width
        val h = this.size.height
        val cx = w * 0.5f

        drawRect(
            brush = Brush.verticalGradient(listOf(preset.bgTop, preset.bgBottom))
        )

        // Ambient decorative rings / stars per variant
        when (preset.styleVariant % 3) {
            0 -> {
                drawCircle(
                    color = preset.accentColor.copy(alpha = 0.22f),
                    radius = w * 0.36f,
                    center = Offset(cx, h * 0.42f)
                )
            }
            1 -> {
                drawCircle(
                    color = preset.accentColor.copy(alpha = 0.28f),
                    radius = w * 0.08f,
                    center = Offset(w * 0.24f, h * 0.26f)
                )
                drawCircle(
                    color = preset.accentColor.copy(alpha = 0.20f),
                    radius = w * 0.05f,
                    center = Offset(w * 0.78f, h * 0.22f)
                )
            }
            else -> {
                drawCircle(
                    color = preset.accentColor.copy(alpha = 0.16f),
                    radius = w * 0.42f,
                    center = Offset(cx, h * 0.5f),
                    style = Stroke(width = w * 0.03f)
                )
            }
        }

        // Shoulders / outfit
        val shoulderTop = h * 0.67f
        val shoulderPath = Path().apply {
            moveTo(w * 0.14f, h)
            quadraticTo(w * 0.20f, shoulderTop, cx, shoulderTop)
            quadraticTo(w * 0.80f, shoulderTop, w * 0.86f, h)
            close()
        }
        drawPath(path = shoulderPath, color = preset.outfitColor)

        // Collar / scarf accent
        drawRoundRect(
            color = preset.accentColor.copy(alpha = 0.85f),
            topLeft = Offset(cx - w * 0.11f, shoulderTop - h * 0.02f),
            size = Size(w * 0.22f, h * 0.08f),
            cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
        )

        // Neck
        drawRoundRect(
            color = preset.skinTone,
            topLeft = Offset(cx - w * 0.075f, h * 0.54f),
            size = Size(w * 0.15f, h * 0.16f),
            cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
        )

        // Head
        val headY = h * 0.42f
        val headR = w * 0.195f
        drawCircle(
            color = preset.skinTone,
            radius = headR,
            center = Offset(cx, headY)
        )

        // Hair style variations
        when (preset.styleVariant % 5) {
            0 -> { // Spiky crop
                val hair = Path().apply {
                    moveTo(cx - headR * 1.05f, headY - headR * 0.1f)
                    lineTo(cx - headR * 0.85f, headY - headR * 1.15f)
                    lineTo(cx - headR * 0.2f, headY - headR * 0.9f)
                    lineTo(cx + headR * 0.25f, headY - headR * 1.25f)
                    lineTo(cx + headR * 0.85f, headY - headR * 0.95f)
                    lineTo(cx + headR * 1.05f, headY - headR * 0.1f)
                    quadraticTo(cx, headY - headR * 0.55f, cx - headR * 1.05f, headY - headR * 0.1f)
                    close()
                }
                drawPath(hair, color = preset.hairColor)
            }
            1 -> { // Side part swoop
                drawArc(
                    color = preset.hairColor,
                    startAngle = 190f,
                    sweepAngle = 165f,
                    useCenter = true,
                    topLeft = Offset(cx - headR * 1.04f, headY - headR * 1.10f),
                    size = Size(headR * 2.08f, headR * 1.6f)
                )
            }
            2 -> { // Bob / long side locks
                drawArc(
                    color = preset.hairColor,
                    startAngle = 170f,
                    sweepAngle = 200f,
                    useCenter = true,
                    topLeft = Offset(cx - headR * 1.10f, headY - headR * 1.12f),
                    size = Size(headR * 2.20f, headR * 1.9f)
                )
                drawRoundRect(
                    color = preset.hairColor,
                    topLeft = Offset(cx - headR * 1.08f, headY - headR * 0.2f),
                    size = Size(headR * 0.32f, headR * 1.2f),
                    cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
                )
                drawRoundRect(
                    color = preset.hairColor,
                    topLeft = Offset(cx + headR * 0.76f, headY - headR * 0.2f),
                    size = Size(headR * 0.32f, headR * 1.2f),
                    cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
                )
            }
            3 -> { // Top puff / pompadour
                drawCircle(
                    color = preset.hairColor,
                    radius = headR * 0.72f,
                    center = Offset(cx - headR * 0.18f, headY - headR * 0.85f)
                )
                drawCircle(
                    color = preset.hairColor,
                    radius = headR * 0.60f,
                    center = Offset(cx + headR * 0.42f, headY - headR * 0.75f)
                )
            }
            else -> { // Beanie / headband look
                drawArc(
                    color = preset.hairColor,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(cx - headR * 1.05f, headY - headR * 1.15f),
                    size = Size(headR * 2.10f, headR * 1.55f)
                )
                drawRoundRect(
                    color = preset.accentColor,
                    topLeft = Offset(cx - headR * 1.05f, headY - headR * 0.42f),
                    size = Size(headR * 2.10f, headR * 0.24f),
                    cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
                )
            }
        }

        // Eyes
        val eyeY = headY + headR * 0.06f
        val eyeOffset = headR * 0.36f
        val eyeR = headR * 0.11f
        drawCircle(color = Color(0xFF1A1B20), radius = eyeR, center = Offset(cx - eyeOffset, eyeY))
        drawCircle(color = Color(0xFF1A1B20), radius = eyeR, center = Offset(cx + eyeOffset, eyeY))
        drawCircle(color = Color.White, radius = eyeR * 0.38f, center = Offset(cx - eyeOffset - eyeR * 0.25f, eyeY - eyeR * 0.25f))
        drawCircle(color = Color.White, radius = eyeR * 0.38f, center = Offset(cx + eyeOffset - eyeR * 0.25f, eyeY - eyeR * 0.25f))

        // Glasses variant for every 4th avatar
        if (preset.styleVariant % 4 == 1) {
            val frameStroke = Stroke(width = w * 0.018f)
            drawRoundRect(
                color = preset.accentColor,
                topLeft = Offset(cx - eyeOffset - eyeR * 2.0f, eyeY - eyeR * 1.6f),
                size = Size(eyeR * 4.0f, eyeR * 3.2f),
                cornerRadius = CornerRadius(w * 0.03f, w * 0.03f),
                style = frameStroke
            )
            drawRoundRect(
                color = preset.accentColor,
                topLeft = Offset(cx + eyeOffset - eyeR * 2.0f, eyeY - eyeR * 1.6f),
                size = Size(eyeR * 4.0f, eyeR * 3.2f),
                cornerRadius = CornerRadius(w * 0.03f, w * 0.03f),
                style = frameStroke
            )
            drawLine(
                color = preset.accentColor,
                start = Offset(cx - eyeOffset + eyeR * 2.0f, eyeY),
                end = Offset(cx + eyeOffset - eyeR * 2.0f, eyeY),
                strokeWidth = w * 0.018f
            )
        }

        // Smile
        val smilePath = Path().apply {
            moveTo(cx - headR * 0.24f, headY + headR * 0.42f)
            quadraticTo(cx, headY + headR * 0.62f, cx + headR * 0.24f, headY + headR * 0.42f)
        }
        drawPath(
            path = smilePath,
            color = Color(0xFF4A251D),
            style = Stroke(width = w * 0.022f, cap = StrokeCap.Round)
        )
    }
}
