package com.lifeos.app.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lifeos.app.AppVM
import com.lifeos.app.data.DEFAULT_ACCENT
import kotlinx.coroutines.launch

@Composable
fun AppearanceScreen(vm: AppVM, back: () -> Unit) {
    val p by vm.prefs.collectAsState(); val l = LocalLife.current
    val scope = rememberCoroutineScope(); val ctx = LocalContext.current; val s = vm.settings
    var saveName by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch { if (!vm.importWallpaper(uri)) Toast.makeText(ctx, "Couldn't load that image", Toast.LENGTH_SHORT).show() }
    }
    Page("Appearance", back) {
        Glass(Modifier.fillMaxWidth()) {
            Title("Mode"); Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("LIGHT" to "Light", "DARK" to "Dark", "SYSTEM" to "System").forEach { (k, n) -> Pill(n, p.mode == k, { scope.launch { s.setMode(k) } }) } }
        }
        Glass(Modifier.fillMaxWidth()) {
            Title("Accent colour"); Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LC.choices.forEach { c ->
                    Box(Modifier.size(38.dp).clip(CircleShape).background(c).then(if (p.accent == c.toArgb2()) Modifier.border(BorderStroke(3.dp, l.text), CircleShape) else Modifier)
                        .clickable { scope.launch { s.setAccent(c.toArgb2()) } })
                }
            }
        }
        Glass(Modifier.fillMaxWidth()) {
            Title("Glass & background"); Spacer(Modifier.height(4.dp))
            Sub("Background blur (${(p.blur * 100).toInt()}%)"); Slider(p.blur, { scope.launch { s.setBlur(it) } })
            Sub("Glass transparency (card opacity ${(p.alpha * 100).toInt()}%)"); Slider(p.alpha, { scope.launch { s.setAlpha(it) } }, valueRange = 0.15f..0.95f)
            Sub("Card corner radius (${p.corner} dp)"); Slider(p.corner.toFloat(), { scope.launch { s.setCorner(it.toInt()) } }, valueRange = 8f..40f)
        }
        Glass(Modifier.fillMaxWidth()) {
            Title("Wallpaper"); Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GButton("Choose photo", { pick.launch("image/*") }, icon = Icons.Rounded.Image, small = true)
                if (p.wallpaper.isNotBlank()) GButton("Remove", { scope.launch { s.setWallpaper(""); s.setCrop(1f, 0f, 0f) } }, filled = false, color = LC.Red, small = true)
            }
            if (p.wallpaper.isNotBlank()) {
                Spacer(Modifier.height(8.dp)); Sub("Crop and reposition. The live background behind this page is the preview.", size = 11)
                Sub("Zoom"); Slider(p.wzoom, { scope.launch { s.setCrop(it, p.wx, p.wy) } }, valueRange = 1f..3f)
                Sub("Horizontal"); Slider(p.wx, { scope.launch { s.setCrop(p.wzoom, it, p.wy) } }, valueRange = -1f..1f)
                Sub("Vertical"); Slider(p.wy, { scope.launch { s.setCrop(p.wzoom, p.wx, it) } }, valueRange = -1f..1f)
            }
        }
        Glass(Modifier.fillMaxWidth()) {
            Title("Themes"); Spacer(Modifier.height(8.dp))
            if (p.themes.isEmpty()) Sub("Save your current look to reuse it later.", size = 12)
            Flow { p.themes.sorted().forEach { e -> Pill(e.substringBefore('|') + "  ✕", false, { scope.launch { s.deleteTheme(e) } }, color = l.sub); Pill("Apply " + e.substringBefore('|'), false, { scope.launch { s.applyTheme(e) } }) } }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GButton("Save current theme", { saveName = "" }, small = true)
                GButton("Restore default", { scope.launch { s.resetAppearance() } }, filled = false, color = LC.Coral, small = true)
            }
            Sub("Default: Pearl White & Blush Pink Liquid Glass.", size = 11)
        }
    }
    saveName?.let { n -> GDialog("Save theme", { saveName = null }, onConfirm = { scope.launch { s.saveTheme(n, p) }; saveName = null }) { Field(n, { saveName = it }, "Theme name") } }
}

private fun Color.toArgb2(): Int = this.toArgb()
