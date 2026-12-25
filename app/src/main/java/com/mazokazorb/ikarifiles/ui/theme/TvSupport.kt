package com.mazokazorb.ikarifiles.ui.theme

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

val LocalIsTv = compositionLocalOf { false }

fun isTelevisionDevice(context: Context): Boolean {
    val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    val isTvMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    val hasLeanback = context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    return isTvMode || hasLeanback
}

/**
 * Adds a crisp, high-contrast Android TV focus ring drawn cleanly around content
 * without washing out text/icons or overflowing neighboring cards or screen edges.
 * Tint is drawn BEHIND content, and only the crisp border stroke is drawn on top.
 */
fun Modifier.tvFocusHighlight(
    shape: Shape = RoundedCornerShape(16.dp),
    focusColor: Color = IkariTeal,
    borderWidth: Dp = 2.5.dp,
    focusScale: Float = 1.0f
): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    // Cap scale gently so wide cards and full-width rows never overlap neighbors or clip at TV edges
    val safeScale = focusScale.coerceIn(1.0f, 1.04f)
    val scale by animateFloatAsState(
        targetValue = if (focused) safeScale else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "tvFocusScale"
    )
    this
        .zIndex(if (focused) 1f else 0f)
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .onFocusChanged { focused = it.isFocused || it.hasFocus }
        .then(
            if (focused) {
                Modifier
                    .shadow(
                        elevation = 8.dp,
                        shape = shape,
                        ambientColor = focusColor.copy(alpha = 0.65f),
                        spotColor = focusColor.copy(alpha = 0.65f)
                    )
                    .drawBehind {
                        val outline = shape.createOutline(size, layoutDirection, this)
                        drawOutline(outline = outline, color = focusColor.copy(alpha = 0.14f))
                    }
                    .drawWithContent {
                        drawContent()
                        val outline = shape.createOutline(size, layoutDirection, this)
                        drawOutline(
                            outline = outline,
                            color = focusColor,
                            style = Stroke(width = borderWidth.toPx())
                        )
                    }
            } else {
                Modifier
            }
        )
}
