package tr.yanlisdefterim

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
fun AppearanceScreen(saves: Long?, appearance: Appearance, settings: AppearanceSettings, credits: Long) {
    if (saves == null) {
        LoadingPage()
        return
    }
    val quiet by settings.quietCelebrations.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .toggleable(quiet, role = Role.Switch, onValueChange = settings::setQuietCelebrations),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Ödül kutlamalarını azalt", Modifier.weight(1f))
            Switch(checked = quiet, onCheckedChange = null)
        }
        RewardProgressCard(saves, credits = credits)
        Reward.entries.forEach { reward ->
            RewardPreview(
                reward = reward,
                unlocked = reward.unlocked(saves, credits),
                selected = appearance.selected(reward) && reward.unlocked(saves, credits),
                onSelect = { settings.toggle(reward, saves, credits) },
            )
        }
    }
}

@Composable
fun RewardProgressCard(saves: Long, onOpen: (() -> Unit)? = null, credits: Long = 0) {
    val next = Reward.next(saves)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("Görünüm ödülleri", style = MaterialTheme.typography.titleMedium)
            if (next == null) {
                Text("Kayıt ödülleri açıldı.", style = MaterialTheme.typography.bodyMedium)
            } else {
                Text("$saves/${next.threshold} kayıt · ${next.label}", style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(
                    progress = { (saves.toFloat() / next.threshold).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            val studyReward = Reward.CORNELL_PAPER
            if (!studyReward.unlocked(saves, credits)) {
                Text("$credits/${studyReward.threshold} çözülen tekrar · ${studyReward.label}", style = MaterialTheme.typography.bodyMedium)
            }
            if (onOpen != null) {
                OutlinedButton(onClick = onOpen, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Görünümler")
                }
            }
        }
    }
}

@Composable
private fun RewardPreview(reward: Reward, unlocked: Boolean, selected: Boolean, onSelect: () -> Unit) {
    val theme = reward.kind == RewardKind.THEME
    val colors = if (theme) notebookColors(reward, isSystemInDarkTheme()) else MaterialTheme.colorScheme
    val preview = if (theme) colors.background else colors.primaryContainer
    val ink = if (theme) colors.onBackground else colors.onPrimaryContainer
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = preview,
                contentColor = ink,
            ) {
                Box {
                    if (!theme) CardPaper(reward, ink.copy(alpha = 0.12f), Modifier.matchParentSize())
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            reward.label,
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(reward.kind.label)
                    }
                }
            }
            if (unlocked) {
                OutlinedButton(onClick = onSelect, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(if (selected) "Varsayılana dön" else if (theme) "Temayı uygula" else "Kart tasarımını uygula")
                }
                if (selected) Text("Kullanımda", style = MaterialTheme.typography.labelMedium)
            } else {
                val requirement = if (reward.forReviews) "tekrar çözünce" else "soru kaydedince"
                Text("${reward.threshold} $requirement açılır.", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
fun CardPaper(design: Reward, lineColor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val spacing = 19.dp.toPx()
        if (design == Reward.CORNELL_PAPER) {
            drawLine(lineColor, Offset(size.width * .28f, 0f), Offset(size.width * .28f, size.height))
        }
        if (design == Reward.GRID_PAPER) {
            var x = spacing
            while (x < size.width) {
                drawLine(lineColor, Offset(x, 0f), Offset(x, size.height))
                x += spacing
            }
        }
        var y = spacing
        while (y < size.height) {
            if (design == Reward.DOT_PAPER) {
                var x = spacing
                while (x < size.width) {
                    drawCircle(lineColor, 1.dp.toPx(), Offset(x, y))
                    x += spacing
                }
            } else {
                drawLine(lineColor, Offset(0f, y), Offset(size.width, y))
            }
            y += spacing
        }
    }
}
