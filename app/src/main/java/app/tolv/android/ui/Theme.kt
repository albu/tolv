package app.tolv.android.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val BgBase = Color(0xFFF8FAFC)
val BgCard = Color(0xFFFFFFFF)
val BgSubtle = Color(0xFFF1F5F9)
val BorderColor = Color(0xFFE2E8F0)
val BorderHover = Color(0xFFCBD5E1)

val TextMain = Color(0xFF0F172A)
val TextSub = Color(0xFF64748B)
val TextMuted = Color(0xFF94A3B8)

val AccentGreen = Color(0xFF059669)
val AccentGreenSubtle = Color(0xFFECFDF5)
val AccentBlue = Color(0xFF2563EB)
val AccentBlueSubtle = Color(0xFFEFF6FF)
val AccentIndigo = Color(0xFF4F46E5)
val AccentIndigoSubtle = Color(0xFFEEF2FF)
val AccentPurple = Color(0xFF7C3AED)
val AccentPurpleSubtle = Color(0xFFF5F3FF)
val AccentAmber = Color(0xFFD97706)
val AccentAmberSubtle = Color(0xFFFFFBEB)
val AccentRed = Color(0xFFDC2626)
val AccentRedSubtle = Color(0xFFFEF2F2)

val StageDeep = Color(0xFF4338CA)      // Deep Indigo
val StageRem = Color(0xFF818CF8)       // Soft Lavender / Purple
val StageLight = Color(0xFF38BDF8)     // Sky / Cyan
val StageAwake = Color(0xFFF59E0B)     // Amber

private val LightColorScheme = lightColorScheme(
    primary = AccentBlue,
    onPrimary = Color.White,
    primaryContainer = AccentBlueSubtle,
    onPrimaryContainer = AccentBlue,
    secondary = AccentGreen,
    onSecondary = Color.White,
    secondaryContainer = AccentGreenSubtle,
    onSecondaryContainer = AccentGreen,
    background = BgBase,
    onBackground = TextMain,
    surface = BgCard,
    onSurface = TextMain,
    surfaceVariant = BgSubtle,
    onSurfaceVariant = TextSub,
    outline = BorderColor
)

@Composable
fun TolvTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColorScheme,
        typography = Typography(
            bodyLarge = TextStyle(
                fontFamily = FontFamily.Default,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                letterSpacing = 0.5.sp
            )
        ),
        content = content
    )
}
