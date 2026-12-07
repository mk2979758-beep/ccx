package com.lifeos.app.ui

import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lifeos.app.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object LC {
    val Rose = Color(0xFFFF6B9D)
    val Coral = Color(0xFFFF8E72)
    val Mint = Color(0xFF34D399)
    val Red = Color(0xFFFB7185)
    val Lavender = Color(0xFFB794F6)
    val Sky = Color(0xFF60A5FA)
    val Amber = Color(0xFFF59E0B)
    val choices = listOf(Rose, Coral, Mint, Lavender, Sky, Amber)
}

data class LifeStyle(
    val dark: Boolean, val accent: Color, val alpha: Float, val corner: Dp, val blur: Float,
    val text: Color, val sub: Color, val bg: Color, val hasWallpaper: Boolean
)

val LocalLife = staticCompositionLocalOf<LifeStyle> { error("LifeTheme missing") }

@Composable
fun LifeTheme(p: Prefs, content: @Composable () -> Unit) {
    val dark = when (p.mode) { "DARK" -> true; "LIGHT" -> false; else -> isSystemInDarkTheme() }
    val accent = Color(p.accent)
    val text = if (dark) Color(0xFFF4F4F8) else Color(0xFF1E1E24)
    val bg = if (dark) Color(0xFF121216) else Color(0xFFFAFAFC)
    val ls = LifeStyle(dark, accent, p.alpha, p.corner.dp, p.blur, text, text.copy(alpha = 0.62f), bg, p.wallpaper.isNotBlank())
    val scheme = if (dark) darkColorScheme(primary = accent, onPrimary = Color.White, background = bg, surface = Color(0xFF1C1C22),
        onSurface = text, onBackground = text, secondary = LC.Coral, tertiary = LC.Mint)
    else lightColorScheme(primary = accent, onPrimary = Color.White, background = bg, surface = Color.White,
        onSurface = text, onBackground = text, secondary = LC.Coral, tertiary = LC.Mint)
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalLife provides ls, LocalContentColor provides text) { content() }
    }
}

/** Pearl-white base, blush/lavender ambient mesh, and an optional user wallpaper.
 *  The wallpaper layer is blurred with the native RenderEffect blur on Android 12+; on older
 *  devices a soft scrim gives a visually similar frosted result without any custom shaders. */
@Composable
fun AppBackground(p: Prefs, l: LifeStyle) {
    val bmp by produceState<ImageBitmap?>(null, p.wallpaper) {
        value = if (p.wallpaper.isBlank()) null
        else withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(p.wallpaper)?.asImageBitmap() }.getOrNull() }
    }
    Box(Modifier.fillMaxSize().background(l.bg)) {
        Canvas(Modifier.fillMaxSize()) {
            val a = if (l.dark) 0.16f else 1f
            val c1 = if (l.dark) Color(0xFF8A2A55) else Color(0xFFFFEBF0)
            val c2 = if (l.dark) Color(0xFF4B3A8C) else Color(0xFFF8E8EE)
            val c3 = if (l.dark) Color(0xFF7A3B2E) else Color(0xFFEFE7FF)
            drawCircle(Brush.radialGradient(listOf(c1.copy(alpha = a), Color.Transparent), Offset(size.width * 0.1f, size.height * 0.08f), size.width * 0.95f), size.width * 0.95f, Offset(size.width * 0.1f, size.height * 0.08f))
            drawCircle(Brush.radialGradient(listOf(c2.copy(alpha = a), Color.Transparent), Offset(size.width * 0.95f, size.height * 0.5f), size.width * 0.9f), size.width * 0.9f, Offset(size.width * 0.95f, size.height * 0.5f))
            drawCircle(Brush.radialGradient(listOf(c3.copy(alpha = a), Color.Transparent), Offset(size.width * 0.2f, size.height * 0.95f), size.width * 0.9f), size.width * 0.9f, Offset(size.width * 0.2f, size.height * 0.95f))
        }
        bmp?.let { b ->
            val blurMod = if (Build.VERSION.SDK_INT >= 31) Modifier.blur((p.blur * 28f).dp, BlurredEdgeTreatment.Unbounded) else Modifier
            Image(b, null, Modifier.fillMaxSize()
                .graphicsLayer { scaleX = p.wzoom; scaleY = p.wzoom; translationX = p.wx * size.width * 0.5f; translationY = p.wy * size.height * 0.5f }
                .then(blurMod), contentScale = ContentScale.Crop)
            val scrim = (if (Build.VERSION.SDK_INT >= 31) 0.22f else 0.25f + p.blur * 0.35f)
            Box(Modifier.fillMaxSize().background(l.bg.copy(alpha = scrim)))
        }
    }
}
