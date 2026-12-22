package com.iton.freemusic.ui

import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

val Night = Color(0xFF15112B)
val Apricot = Color(0xFFFFB27A)
private val Indigo = Color(0xFF4A3AB5)
private val Teal = Color(0xFF12697A)
private val Rose = Color(0xFFA33B6E)
val Quiet = Color.White.copy(alpha = 0.68f)

@Composable
fun FreeMusicTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Apricot,
            onPrimary = Night,
            background = Night,
            onBackground = Color.White,
            surface = Color(0xFF241D42),
            onSurface = Color.White,
            onSurfaceVariant = Quiet,
            surfaceContainer = Color(0xFF2B2350),
            surfaceContainerHigh = Color(0xFF2F2757),
            error = Color(0xFFFF9C9C),
        ),
        typography = Typography(
            headlineLarge = TextStyle(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp),
            headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
            titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold),
            bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
            bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 19.sp),
            labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
            labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
        ),
        content = content,
    )
}

/** The playing song's cover, blurred until only its colours are left. */
@Composable
fun Backdrop(art: Any?, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(Night).glow()) {
        Crossfade(art, animationSpec = tween(900), label = "backdrop") { cover ->
            if (cover != null) {
                // A tiny copy stretched to full size is already soft. That covers phones without blur.
                val request = ImageRequest.Builder(LocalContext.current)
                    .data(cover).size(24).allowHardware(false).build()
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().blur(64.dp),
                )
            }
        }
        // Keeps white text readable over pale covers.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Night.copy(alpha = 0.52f), Night.copy(alpha = 0.78f))),
            ),
        )
    }
}

private fun Modifier.glow() = drawBehind {
    fun light(color: Color, x: Float, y: Float) = drawRect(
        Brush.radialGradient(
            listOf(color, Color.Transparent),
            center = Offset(size.width * x, size.height * y),
            radius = size.maxDimension * 0.55f,
        ),
    )
    light(Indigo, 0.1f, 0.05f)
    light(Teal, 1f, 0.42f)
    light(Rose, 0.15f, 0.95f)
}

private val edge = Brush.verticalGradient(
    listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.06f)),
)

/** Frosted glass: blurs whatever scrolls behind it. */
fun Modifier.frosted(state: HazeState, shape: Shape): Modifier = clip(shape)
    .hazeEffect(
        state,
        HazeStyle(
            backgroundColor = Night,
            tint = HazeTint(
                // Phones older than Android 12 cannot blur, so they get a more solid panel.
                if (Build.VERSION.SDK_INT >= 31) Color(0xFF3B3266).copy(alpha = 0.42f)
                else Color(0xFF2B2350).copy(alpha = 0.95f),
            ),
            blurRadius = 28.dp,
            noiseFactor = 0.06f,
        ),
    )
    .border(1.dp, edge, shape)

/** Clear glass, for panels that sit straight on the already blurred backdrop. */
fun Modifier.glass(shape: Shape = RoundedCornerShape(20.dp)): Modifier = clip(shape)
    .background(Color.White.copy(alpha = 0.10f))
    .border(1.dp, edge, shape)
