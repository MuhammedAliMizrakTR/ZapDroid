package com.zapdroid.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Indigo = Color(0xFF6750A4)
private val Violet = Color(0xFF9A67EA)
private val Mint = Color(0xFF6DD5C1)
private val Ink = Color(0xFF201A2E)

private val ZapShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(30.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(38.dp)
)

private val ZapTypography = Typography(
    displaySmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
)

/** Material 3 expressive tokens: oversized shapes, vivid tonal surfaces and spring-like motion in screens. */
@Composable
fun ZapDroidTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (darkTheme) {
        darkColorScheme(
            primary = Color(0xFFCFBCFF),
            onPrimary = Color(0xFF381E72),
            primaryContainer = Color(0xFF4F378B),
            onPrimaryContainer = Color(0xFFEADDFF),
            secondary = Mint,
            onSecondary = Color(0xFF073B36),
            secondaryContainer = Color(0xFF174C47),
            onSecondaryContainer = Color(0xFFB8F5E9),
            tertiary = Color(0xFFEFB8C8),
            background = Color(0xFF171320),
            onBackground = Color(0xFFE8E0EF),
            surface = Color(0xFF171320),
            onSurface = Color(0xFFE8E0EF),
            surfaceVariant = Color(0xFF49454F),
            onSurfaceVariant = Color(0xFFCAC4D0),
            outline = Color(0xFF948E99)
        )
    } else {
        lightColorScheme(
            primary = Indigo,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFEADDFF),
            onPrimaryContainer = Color(0xFF21005D),
            secondary = Color(0xFF006A60),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFF9DF5E3),
            onSecondaryContainer = Color(0xFF002019),
            tertiary = Violet,
            background = Color(0xFFFFFBFE),
            onBackground = Ink,
            surface = Color(0xFFFFFBFE),
            onSurface = Ink,
            surfaceVariant = Color(0xFFE7E0EC),
            onSurfaceVariant = Color(0xFF49454F),
            outline = Color(0xFF79747E)
        )
    }
    MaterialTheme(
        colorScheme = colors,
        shapes = ZapShapes,
        typography = ZapTypography,
        content = content
    )
}
