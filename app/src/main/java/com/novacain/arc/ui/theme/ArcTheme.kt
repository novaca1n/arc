package com.novacain.arc.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.novacain.arc.faces.R as FacesR
import java.io.File

private fun loadNTypeHeadings(): FontFamily {
    val headlineFile = File("/system/fonts/NType82-Headline.otf")
    val regularFile = File("/system/fonts/NType82-Regular.otf")
    if (headlineFile.canRead()) {
        val regular = if (regularFile.canRead()) regularFile else headlineFile
        return FontFamily(
            Font(regular, weight = FontWeight.Normal),
            Font(headlineFile, weight = FontWeight.Medium),
            Font(headlineFile, weight = FontWeight.SemiBold),
            Font(headlineFile, weight = FontWeight.Bold),
        )
    }
    return FontFamily(Font(FacesR.font.crd_ntype82))
}

private fun loadArcBodySans(): FontFamily {
    val interVar = File("/system/fonts/Inter-Regular.ttf")
    if (interVar.canRead()) {
        return FontFamily(
            Font(
                interVar,
                weight = FontWeight.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(400)),
            ),
            Font(
                interVar,
                weight = FontWeight.Medium,
                variationSettings = FontVariation.Settings(FontVariation.weight(500)),
            ),
            Font(
                interVar,
                weight = FontWeight.SemiBold,
                variationSettings = FontVariation.Settings(FontVariation.weight(600)),
            ),
            Font(
                interVar,
                weight = FontWeight.Bold,
                variationSettings = FontVariation.Settings(FontVariation.weight(700)),
            ),
        )
    }
    return FontFamily.SansSerif
}

private val ArcTypography: Typography by lazy {
    val headings = loadNTypeHeadings()
    val body = loadArcBodySans()
    val base = Typography()
    base.copy(
        displayLarge = base.displayLarge.copy(
            fontFamily = headings,
            fontWeight = FontWeight.Medium,
            letterSpacing = (-0.5).sp,
        ),
        displayMedium = base.displayMedium.copy(
            fontFamily = headings,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.25).sp,
        ),
        displaySmall = base.displaySmall.copy(fontFamily = headings, fontWeight = FontWeight.Medium),
        headlineLarge = base.headlineLarge.copy(fontFamily = headings, fontWeight = FontWeight.SemiBold),
        headlineMedium = base.headlineMedium.copy(fontFamily = headings, fontWeight = FontWeight.Medium),
        headlineSmall = base.headlineSmall.copy(fontFamily = headings, fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.copy(fontFamily = headings, fontWeight = FontWeight.Medium),
        titleMedium = base.titleMedium.copy(
            fontFamily = body,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.sp,
        ),
        titleSmall = base.titleSmall.copy(fontFamily = body, fontWeight = FontWeight.Medium),
        bodyLarge = base.bodyLarge.copy(fontFamily = body, fontWeight = FontWeight.Normal),
        bodyMedium = base.bodyMedium.copy(fontFamily = body, fontWeight = FontWeight.Normal),
        bodySmall = base.bodySmall.copy(fontFamily = body, fontWeight = FontWeight.Normal),
        labelLarge = base.labelLarge.copy(fontFamily = body, fontWeight = FontWeight.SemiBold),
        labelMedium = base.labelMedium.copy(fontFamily = body, fontWeight = FontWeight.Medium),
        labelSmall = base.labelSmall.copy(fontFamily = body, fontWeight = FontWeight.Medium),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ArcTheme(
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val scheme = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        typography = ArcTypography,
        content = content,
    )
}

internal data class ArcBackdropPalette(
    val base: Color,
    val upperWash: Color,
    val lowerWash: Color,
)

@Composable
internal fun rememberArcBackdropPalette(
    dark: Boolean = isSystemInDarkTheme(),
    scheme: ColorScheme = MaterialTheme.colorScheme,
): ArcBackdropPalette =
    remember(dark, scheme) {
        ArcBackdropPalette(
            base = scheme.surface,
            upperWash = scheme.primaryContainer.copy(alpha = if (dark) 0.22f else 0.16f),
            lowerWash = scheme.tertiaryContainer.copy(alpha = if (dark) 0.18f else 0.12f),
        )
    }

@Composable
fun ArcAtmosphericBackdrop(modifier: Modifier = Modifier) {
    val palette = rememberArcBackdropPalette()
    Canvas(modifier = modifier) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        drawRect(color = palette.base)
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(palette.upperWash, Color.Transparent),
                center = Offset(size.width * 0.22f, size.height * 0.18f),
                radius = size.height * 0.52f,
            ),
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(palette.lowerWash, Color.Transparent),
                center = Offset(size.width * 0.82f, size.height * 0.80f),
                radius = size.height * 0.48f,
            ),
        )
    }
}
