package com.netflixclone.plugins

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal enum class AvatarArt {
    CLASSIC, SHADES, WINK, NINJA, CROWN, CAT, STARRY, KIDS_RAINBOW, ROBOT, PANDA, ALIEN, BEAR
}

internal data class AvatarPreset(
    val id: Int,
    val category: String,
    val top: Color,
    val bot: Color,
    val art: AvatarArt
)

private val KIDS_STRIPES = listOf(
    Color(0xFF43B54A), Color(0xFF91D04F), Color(0xFFFFD43B),
    Color(0xFFFF6B9D), Color(0xFF8C52FF), Color(0xFF38B6FF)
)

internal val PROFILE_ICON_PRESETS = listOf(
    // The Classics (0..7)
    AvatarPreset(0, "The Classics", Color(0xFF2B88D8), Color(0xFF104B8F), AvatarArt.CLASSIC),
    AvatarPreset(1, "The Classics", Color(0xFFE50914), Color(0xFF8E000A), AvatarArt.CLASSIC),
    AvatarPreset(2, "The Classics", Color(0xFFF39C12), Color(0xFFB85B00), AvatarArt.CLASSIC),
    AvatarPreset(3, "The Classics", Color(0xFF22A06B), Color(0xFF0E5E3C), AvatarArt.CLASSIC),
    AvatarPreset(4, "The Classics", Color(0xFF9B59B6), Color(0xFF51236B), AvatarArt.CLASSIC),
    AvatarPreset(5, "The Classics", Color(0xFF00ACC1), Color(0xFF005C6B), AvatarArt.CLASSIC),
    AvatarPreset(6, "The Classics", Color(0xFFE91E63), Color(0xFF880E4F), AvatarArt.CLASSIC),
    AvatarPreset(7, "The Classics", Color(0xFF546E7A), Color(0xFF263238), AvatarArt.CLASSIC),
    // Character Icons (8..13)
    AvatarPreset(8, "Character Icons", Color(0xFF1E88E5), Color(0xFF0D47A1), AvatarArt.SHADES),
    AvatarPreset(9, "Character Icons", Color(0xFFFFA726), Color(0xFFE65100), AvatarArt.WINK),
    AvatarPreset(10, "Character Icons", Color(0xFF263238), Color(0xFF0E1318), AvatarArt.NINJA),
    AvatarPreset(11, "Character Icons", Color(0xFF8E24AA), Color(0xFF4A148C), AvatarArt.CROWN),
    AvatarPreset(12, "Character Icons", Color(0xFFEC407A), Color(0xFF880E4F), AvatarArt.CAT),
    AvatarPreset(13, "Character Icons", Color(0xFF3949AB), Color(0xFF1A237E), AvatarArt.STARRY),
    // Kids (14..18)
    AvatarPreset(14, "Kids", Color(0xFF43B54A), Color(0xFF38B6FF), AvatarArt.KIDS_RAINBOW),
    AvatarPreset(15, "Kids", Color(0xFF00BFA5), Color(0xFF00695C), AvatarArt.ROBOT),
    AvatarPreset(16, "Kids", Color(0xFF42A5F5), Color(0xFF1565C0), AvatarArt.PANDA),
    AvatarPreset(17, "Kids", Color(0xFF7CB342), Color(0xFF33691E), AvatarArt.ALIEN),
    AvatarPreset(18, "Kids", Color(0xFFFFB74D), Color(0xFFE65100), AvatarArt.BEAR)
)

internal fun resolvePreset(profile: UserProfile): AvatarPreset {
    val idx = if (profile.iconId >= 0) profile.iconId else if (profile.isKids) 14 else profile.colorIdx
    return PROFILE_ICON_PRESETS.getOrNull(idx) ?: PROFILE_ICON_PRESETS[0]
}

@Composable
internal fun RenderPresetAvatar(preset: AvatarPreset, sizeDp: Dp, bordered: Boolean = false, radiusDp: Dp? = null) {
    val rad = radiusDp ?: if (sizeDp > 40.dp) 8.dp else if (sizeDp > 26.dp) 6.dp else 5.dp
    Box(
        Modifier.size(sizeDp).clip(RoundedCornerShape(rad))
            .background(Brush.linearGradient(listOf(preset.top, preset.bot)))
            .border(if (bordered) 2.dp else 0.dp, if (bordered) Color.White else Color.Transparent, RoundedCornerShape(rad)),
        Alignment.Center
    ) {
        if (preset.art == AvatarArt.KIDS_RAINBOW) {
            Row(Modifier.fillMaxSize()) { KIDS_STRIPES.forEach { Box(Modifier.weight(1f).fillMaxHeight().background(it)) } }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x22000000), Color(0x44000000)))))
            Text("kids", color = Color.White, fontSize = (sizeDp.value * 0.30f).sp, fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp)
        } else {
            Canvas(Modifier.fillMaxSize()) { drawAvatarArt(preset.art) }
        }
    }
}

private fun DrawScope.drawAvatarArt(art: AvatarArt) {
    val w = size.width; val h = size.height; val sw = (w * 0.072f).coerceAtLeast(1.6f)
    drawRect(Brush.verticalGradient(listOf(Color(0x2AFFFFFF), Color.Transparent), 0f, h * 0.45f))
    when (art) {
        AvatarArt.CLASSIC -> {
            drawCircle(Color.White, w * 0.072f, Offset(w * 0.30f, h * 0.37f))
            drawCircle(Color.White, w * 0.072f, Offset(w * 0.70f, h * 0.37f))
            drawArc(Color.White, 14f, 148f, false, Offset(w * 0.21f, h * 0.42f), Size(w * 0.58f, h * 0.32f), style = Stroke(sw, cap = StrokeCap.Round))
        }
        AvatarArt.SHADES -> {
            drawRoundRect(Color(0xFF101014), Offset(w * 0.14f, h * 0.28f), Size(w * 0.32f, h * 0.20f), CornerRadius(w * 0.06f))
            drawRoundRect(Color(0xFF101014), Offset(w * 0.54f, h * 0.28f), Size(w * 0.32f, h * 0.20f), CornerRadius(w * 0.06f))
            drawLine(Color(0xFF101014), Offset(w * 0.44f, h * 0.35f), Offset(w * 0.56f, h * 0.35f), sw)
            drawLine(Color(0x55FFFFFF), Offset(w * 0.19f, h * 0.33f), Offset(w * 0.29f, h * 0.33f), sw * 0.5f, StrokeCap.Round)
            drawLine(Color(0x55FFFFFF), Offset(w * 0.59f, h * 0.33f), Offset(w * 0.69f, h * 0.33f), sw * 0.5f, StrokeCap.Round)
            drawArc(Color.White, 18f, 130f, false, Offset(w * 0.26f, h * 0.48f), Size(w * 0.48f, h * 0.26f), style = Stroke(sw, cap = StrokeCap.Round))
        }
        AvatarArt.WINK -> {
            drawCircle(Color.White, w * 0.072f, Offset(w * 0.30f, h * 0.37f))
            drawArc(Color.White, 200f, 140f, false, Offset(w * 0.60f, h * 0.31f), Size(w * 0.19f, h * 0.14f), style = Stroke(sw, cap = StrokeCap.Round))
            drawArc(Color.White, 12f, 152f, false, Offset(w * 0.21f, h * 0.43f), Size(w * 0.58f, h * 0.32f), style = Stroke(sw, cap = StrokeCap.Round))
        }
        AvatarArt.NINJA -> {
            drawRect(Color(0xFFE50914), Offset(0f, h * 0.24f), Size(w, h * 0.16f))
            drawRoundRect(Color(0xFFF3D5B5), Offset(w * 0.18f, h * 0.40f), Size(w * 0.64f, h * 0.21f), CornerRadius(w * 0.09f))
            drawCircle(Color(0xFF141418), w * 0.06f, Offset(w * 0.35f, h * 0.50f))
            drawCircle(Color(0xFF141418), w * 0.06f, Offset(w * 0.65f, h * 0.50f))
        }
        AvatarArt.CROWN -> {
            val p = Path().apply {
                moveTo(w * 0.24f, h * 0.33f); lineTo(w * 0.28f, h * 0.14f); lineTo(w * 0.41f, h * 0.24f)
                lineTo(w * 0.50f, h * 0.11f); lineTo(w * 0.59f, h * 0.24f); lineTo(w * 0.72f, h * 0.14f)
                lineTo(w * 0.76f, h * 0.33f); close()
            }
            drawPath(p, Color(0xFFFFD54F))
            drawCircle(Color.White, w * 0.068f, Offset(w * 0.32f, h * 0.48f))
            drawCircle(Color.White, w * 0.068f, Offset(w * 0.68f, h * 0.48f))
            drawArc(Color.White, 16f, 148f, false, Offset(w * 0.24f, h * 0.52f), Size(w * 0.52f, h * 0.26f), style = Stroke(sw, cap = StrokeCap.Round))
        }
        AvatarArt.CAT -> {
            val lEar = Path().apply { moveTo(w * 0.16f, h * 0.32f); lineTo(w * 0.22f, h * 0.13f); lineTo(w * 0.38f, h * 0.26f); close() }
            val rEar = Path().apply { moveTo(w * 0.84f, h * 0.32f); lineTo(w * 0.78f, h * 0.13f); lineTo(w * 0.62f, h * 0.26f); close() }
            drawPath(lEar, Color(0x66FFFFFF)); drawPath(rEar, Color(0x66FFFFFF))
            drawCircle(Color.White, w * 0.068f, Offset(w * 0.32f, h * 0.45f))
            drawCircle(Color.White, w * 0.068f, Offset(w * 0.68f, h * 0.45f))
            drawCircle(Color(0xFFFFCDD2), w * 0.045f, Offset(w * 0.50f, h * 0.56f))
            drawArc(Color.White, 15f, 150f, false, Offset(w * 0.32f, h * 0.54f), Size(w * 0.18f, h * 0.16f), style = Stroke(sw * 0.8f, cap = StrokeCap.Round))
            drawArc(Color.White, 15f, 150f, false, Offset(w * 0.50f, h * 0.54f), Size(w * 0.18f, h * 0.16f), style = Stroke(sw * 0.8f, cap = StrokeCap.Round))
        }
        AvatarArt.STARRY -> {
            drawCircle(Color(0xFFFFEB3B), w * 0.095f, Offset(w * 0.31f, h * 0.38f))
            drawCircle(Color(0xFFFFEB3B), w * 0.095f, Offset(w * 0.69f, h * 0.38f))
            drawCircle(Color.White, w * 0.035f, Offset(w * 0.29f, h * 0.36f))
            drawCircle(Color.White, w * 0.035f, Offset(w * 0.67f, h * 0.36f))
            drawArc(Color.White, 14f, 152f, false, Offset(w * 0.23f, h * 0.45f), Size(w * 0.54f, h * 0.30f), style = Stroke(sw, cap = StrokeCap.Round))
        }
        AvatarArt.ROBOT -> {
            drawLine(Color.White, Offset(w * 0.50f, h * 0.13f), Offset(w * 0.50f, h * 0.24f), sw * 0.8f, StrokeCap.Round)
            drawCircle(Color(0xFFFFD54F), w * 0.055f, Offset(w * 0.50f, h * 0.12f))
            drawRoundRect(Color(0x33000000), Offset(w * 0.18f, h * 0.26f), Size(w * 0.64f, h * 0.25f), CornerRadius(w * 0.08f))
            drawCircle(Color(0xFF80FFE8), w * 0.07f, Offset(w * 0.35f, h * 0.38f))
            drawCircle(Color(0xFF80FFE8), w * 0.07f, Offset(w * 0.65f, h * 0.38f))
            drawRoundRect(Color.White, Offset(w * 0.28f, h * 0.63f), Size(w * 0.44f, h * 0.11f), CornerRadius(w * 0.05f))
        }
        AvatarArt.PANDA -> {
            drawCircle(Color(0xFF141418), w * 0.12f, Offset(w * 0.23f, h * 0.23f))
            drawCircle(Color(0xFF141418), w * 0.12f, Offset(w * 0.77f, h * 0.23f))
            drawCircle(Color.White, w * 0.32f, Offset(w * 0.50f, h * 0.54f))
            drawCircle(Color(0xFF141418), w * 0.095f, Offset(w * 0.37f, h * 0.49f))
            drawCircle(Color(0xFF141418), w * 0.095f, Offset(w * 0.63f, h * 0.49f))
            drawCircle(Color.White, w * 0.032f, Offset(w * 0.38f, h * 0.47f))
            drawCircle(Color.White, w * 0.032f, Offset(w * 0.64f, h * 0.47f))
            drawCircle(Color(0xFF141418), w * 0.045f, Offset(w * 0.50f, h * 0.60f))
        }
        AvatarArt.ALIEN -> {
            drawCircle(Color.White, w * 0.075f, Offset(w * 0.28f, h * 0.40f))
            drawCircle(Color.White, w * 0.09f, Offset(w * 0.50f, h * 0.30f))
            drawCircle(Color.White, w * 0.075f, Offset(w * 0.72f, h * 0.40f))
            drawCircle(Color(0xFF141418), w * 0.035f, Offset(w * 0.28f, h * 0.40f))
            drawCircle(Color(0xFF141418), w * 0.042f, Offset(w * 0.50f, h * 0.30f))
            drawCircle(Color(0xFF141418), w * 0.035f, Offset(w * 0.72f, h * 0.40f))
            drawArc(Color.White, 15f, 150f, false, Offset(w * 0.26f, h * 0.50f), Size(w * 0.48f, h * 0.24f), style = Stroke(sw, cap = StrokeCap.Round))
        }
        AvatarArt.BEAR -> {
            drawCircle(Color(0x55FFFFFF), w * 0.13f, Offset(w * 0.24f, h * 0.24f))
            drawCircle(Color(0x55FFFFFF), w * 0.13f, Offset(w * 0.76f, h * 0.24f))
            drawCircle(Color.White, w * 0.068f, Offset(w * 0.34f, h * 0.44f))
            drawCircle(Color.White, w * 0.068f, Offset(w * 0.66f, h * 0.44f))
            drawOval(Color(0x55FFFFFF), Offset(w * 0.33f, h * 0.50f), Size(w * 0.34f, h * 0.25f))
            drawCircle(Color(0xFF26180F), w * 0.055f, Offset(w * 0.50f, h * 0.58f))
        }
        AvatarArt.KIDS_RAINBOW -> Unit
    }
}
