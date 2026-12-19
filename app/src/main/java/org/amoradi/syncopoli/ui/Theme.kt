package org.amoradi.syncopoli.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Light = lightColorScheme(primary = Color(0xFF00658E), secondary = Color(0xFF4F616E), tertiary = Color(0xFF63597C))
private val Dark = darkColorScheme(primary = Color(0xFF8BCEFF), secondary = Color(0xFFB6C9D8), tertiary = Color(0xFFCDC0E9))

@Composable
fun SyncopoliTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

/** Colours for run outcomes that sit well next to the dynamic scheme. */
object StatusColors {
    val success @Composable get() = if (isSystemInDarkTheme()) Color(0xFF7DD99A) else Color(0xFF1E7A3E)
    val warning @Composable get() = if (isSystemInDarkTheme()) Color(0xFFF2C14E) else Color(0xFF8A5A00)
}
