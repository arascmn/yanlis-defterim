package tr.yanlisdefterim

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val notebookLight = lightColorScheme(
    primary = Color(0xFF3049AB),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE6FF),
    onPrimaryContainer = Color(0xFF172E73),
    secondary = Color(0xFF46587D),
    secondaryContainer = Color(0xFFE4EAF7),
    onSecondaryContainer = Color(0xFF253968),
    tertiary = Color(0xFF80531D),
    tertiaryContainer = Color(0xFFFFEAC2),
    onTertiaryContainer = Color(0xFF54360B),
    background = Color(0xFFF7F6F2),
    onBackground = Color(0xFF18233B),
    surface = Color(0xFFF7F6F2),
    onSurface = Color(0xFF18233B),
    surfaceVariant = Color(0xFFE9ECF1),
    onSurfaceVariant = Color(0xFF49566C),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFECEEF3),
    outline = Color(0xFF68758C),
    outlineVariant = Color(0xFFD6DBE4),
)

private val notebookDark = darkColorScheme(
    primary = Color(0xFFB4C7FF),
    onPrimary = Color(0xFF242F73),
    primaryContainer = Color(0xFF273F79),
    onPrimaryContainer = Color(0xFFDDE6FF),
    secondary = Color(0xFFC0C3DC),
    secondaryContainer = Color(0xFF40445A),
    onSecondaryContainer = Color(0xFFE4EAF7),
    tertiary = Color(0xFFE8BD8D),
    tertiaryContainer = Color(0xFF5D4224),
    onTertiaryContainer = Color(0xFFFFEAC2),
    background = Color(0xFF101625),
    onBackground = Color(0xFFEDF1FF),
    surface = Color(0xFF101625),
    onSurface = Color(0xFFEDF1FF),
    surfaceVariant = Color(0xFF474451),
    onSurfaceVariant = Color(0xFFCBC5D1),
    surfaceContainer = Color(0xFF1D273C),
    surfaceContainerLow = Color(0xFF192337),
    surfaceContainerLowest = Color(0xFF121116),
    surfaceContainerHigh = Color(0xFF28344F),
    outline = Color(0xFF9691A0),
    outlineVariant = Color(0xFF474451),
)

private val midnightIndigo = notebookDark.copy(
    primary = Color(0xFFC0C8FF),
    onPrimary = Color(0xFF232C68),
    primaryContainer = Color(0xFF333D83),
    onPrimaryContainer = Color(0xFFE2E6FF),
    background = Color(0xFF12152B),
    onBackground = Color(0xFFE8E9FB),
    surface = Color(0xFF12152B),
    onSurface = Color(0xFFE8E9FB),
    surfaceContainerLow = Color(0xFF1A1E38),
    surfaceContainer = Color(0xFF222643),
    surfaceContainerHigh = Color(0xFF2C3150),
    onSurfaceVariant = Color(0xFFC7CAE6),
)

private val mintLight = notebookLight.copy(
    primary = Color(0xFF17634D), primaryContainer = Color(0xFFB8EDD7),
    onPrimaryContainer = Color(0xFF073B2B), background = Color(0xFFF3FAF5),
    surface = Color(0xFFF3FAF5), surfaceContainerLow = Color(0xFFEAF5EE),
    surfaceContainer = Color(0xFFE2F1E7), surfaceContainerHigh = Color(0xFFD9EBDF),
)
private val mintDark = notebookDark.copy(
    primary = Color(0xFF9CDEC2), onPrimary = Color(0xFF103D30),
    primaryContainer = Color(0xFF205846), onPrimaryContainer = Color(0xFFC7F2DE),
    background = Color(0xFF111D18), surface = Color(0xFF111D18),
    surfaceContainerLow = Color(0xFF182820), surfaceContainer = Color(0xFF203228),
    surfaceContainerHigh = Color(0xFF283E32),
)
private val sunsetLight = notebookLight.copy(
    primary = Color(0xFF914A39), primaryContainer = Color(0xFFFFD9CC),
    onPrimaryContainer = Color(0xFF57271D), background = Color(0xFFFFF7F1),
    surface = Color(0xFFFFF7F1), surfaceContainerLow = Color(0xFFFBEDE4),
    surfaceContainer = Color(0xFFF8E5DA), surfaceContainerHigh = Color(0xFFF2DCD0),
)
private val sunsetDark = notebookDark.copy(
    primary = Color(0xFFFFB6A1), onPrimary = Color(0xFF522619),
    primaryContainer = Color(0xFF733B2D), onPrimaryContainer = Color(0xFFFFD9CC),
    background = Color(0xFF241814), surface = Color(0xFF241814),
    surfaceContainerLow = Color(0xFF2C1E19), surfaceContainer = Color(0xFF392721),
    surfaceContainerHigh = Color(0xFF46312A),
)

fun notebookColors(theme: Reward?, dark: Boolean) = when (theme) {
    Reward.MIDNIGHT -> midnightIndigo
    Reward.MINT -> if (dark) mintDark else mintLight
    Reward.SUNSET -> if (dark) sunsetDark else sunsetLight
    else -> if (dark) notebookDark else notebookLight
}

private val publicSans = FontFamily(
    Font(R.font.public_sans_regular),
    Font(R.font.public_sans_semibold, FontWeight.SemiBold),
    Font(R.font.public_sans_bold, FontWeight.Bold),
)

private fun type(size: Int, height: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = publicSans,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = height.sp,
    letterSpacing = if (size >= 22) (-0.55).sp else 0.sp,
)

private val notebookType = Typography(
    displayLarge = type(54, 62, FontWeight.Bold),
    displayMedium = type(44, 52, FontWeight.Bold),
    displaySmall = type(36, 44, FontWeight.Bold),
    headlineLarge = type(32, 40, FontWeight.Bold),
    headlineMedium = type(27, 34, FontWeight.Bold),
    headlineSmall = type(23, 30, FontWeight.Bold),
    titleLarge = type(21, 28, FontWeight.Bold),
    titleMedium = type(17, 23, FontWeight.SemiBold),
    titleSmall = type(15, 21, FontWeight.SemiBold),
    bodyLarge = type(16, 24),
    bodyMedium = type(14, 21),
    bodySmall = type(13, 18),
    labelLarge = type(14, 20, FontWeight.SemiBold),
    labelMedium = type(12, 17, FontWeight.SemiBold),
    labelSmall = type(11, 16, FontWeight.SemiBold),
)

private val notebookShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun NotebookTheme(theme: Reward? = null, content: @Composable () -> Unit) {
    val palette = notebookColors(theme, isSystemInDarkTheme())
    MaterialTheme(
        colorScheme = palette.copy(
            secondaryContainer = palette.primaryContainer,
            onSecondaryContainer = palette.onPrimaryContainer,
            surfaceContainerHighest = palette.surfaceContainerLow,
        ),
        shapes = notebookShapes,
        typography = notebookType,
        content = content,
    )
}
