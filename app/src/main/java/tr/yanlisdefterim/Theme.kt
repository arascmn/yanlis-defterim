package tr.yanlisdefterim

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val notebookLight = lightColorScheme(
    primary = Color(0xFF414D98),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E2FF),
    onPrimaryContainer = Color(0xFF1C2768),
    secondary = Color(0xFF585C76),
    secondaryContainer = Color(0xFFE2E3F9),
    onSecondaryContainer = Color(0xFF242940),
    tertiary = Color(0xFF765632),
    tertiaryContainer = Color(0xFFFFE5C7),
    onTertiaryContainer = Color(0xFF3E2B16),
    background = Color(0xFFFBF8F1),
    onBackground = Color(0xFF211F24),
    surface = Color(0xFFFBF8F1),
    onSurface = Color(0xFF211F24),
    surfaceVariant = Color(0xFFE6E1E8),
    onSurfaceVariant = Color(0xFF4C4957),
    surfaceContainer = Color(0xFFF1EEE8),
    surfaceContainerLow = Color(0xFFF6F2EB),
    surfaceContainerLowest = Color(0xFFFFFDF8),
    surfaceContainerHigh = Color(0xFFECE8E1),
    outline = Color(0xFF787583),
    outlineVariant = Color(0xFFCDC6D0),
)

private val notebookDark = darkColorScheme(
    primary = Color(0xFFBAC2FF),
    onPrimary = Color(0xFF242F73),
    primaryContainer = Color(0xFF384487),
    onPrimaryContainer = Color(0xFFE0E2FF),
    secondary = Color(0xFFC0C3DC),
    secondaryContainer = Color(0xFF40445A),
    onSecondaryContainer = Color(0xFFE2E3F9),
    tertiary = Color(0xFFE8BD8D),
    tertiaryContainer = Color(0xFF5D4224),
    onTertiaryContainer = Color(0xFFFFE5C7),
    background = Color(0xFF17161B),
    onBackground = Color(0xFFE9E3E7),
    surface = Color(0xFF17161B),
    onSurface = Color(0xFFE9E3E7),
    surfaceVariant = Color(0xFF474451),
    onSurfaceVariant = Color(0xFFCBC5D1),
    surfaceContainer = Color(0xFF24232A),
    surfaceContainerLow = Color(0xFF1E1D24),
    surfaceContainerLowest = Color(0xFF121116),
    surfaceContainerHigh = Color(0xFF2D2C34),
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

@Composable
fun NotebookTheme(theme: Reward? = null, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = notebookColors(theme, isSystemInDarkTheme()), content = content)
}
