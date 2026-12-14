package tr.yanlisdefterim

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class RewardKind(val label: String) {
    CARD("Kart tasarımı"), THEME("Uygulama teması")
}

enum class Reward(val threshold: Long, val label: String, val kind: RewardKind) {
    RULED_PAPER(1, "Çizgili kart", RewardKind.CARD),
    GRID_PAPER(3, "Kareli kart", RewardKind.CARD),
    MINT(5, "Nane yeşili", RewardKind.THEME),
    DOT_PAPER(7, "Noktalı kart", RewardKind.CARD),
    MIDNIGHT(10, "Gece indigosu", RewardKind.THEME),
    SUNSET(15, "Gün batımı", RewardKind.THEME);

    companion object {
        fun next(saves: Long): Reward? = entries.firstOrNull { it.threshold > saves }
    }
}

data class Appearance(val card: Reward? = null, val theme: Reward? = null) {
    fun selected(reward: Reward): Boolean = when (reward.kind) {
        RewardKind.CARD -> card == reward
        RewardKind.THEME -> theme == reward
    }
}

class AppearanceSettings(context: Context) {
    private val preferences = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)

    private fun read(kind: RewardKind, legacy: Reward): Reward? =
        if (preferences.contains(kind.name)) {
            Reward.entries.firstOrNull { it.kind == kind && it.name == preferences.getString(kind.name, "") }
        } else {
            legacy.takeIf { preferences.getBoolean(it.name, false) }
        }

    private val selected = MutableStateFlow(
        Appearance(read(RewardKind.CARD, Reward.GRID_PAPER), read(RewardKind.THEME, Reward.MIDNIGHT)),
    )
    val value = selected.asStateFlow()

    fun toggle(reward: Reward, saveCount: Long) {
        val existing = selected.value
        val next = if (existing.selected(reward)) null else reward.takeIf { saveCount >= it.threshold } ?: return
        preferences.edit { putString(reward.kind.name, next?.name.orEmpty()) }
        selected.value = when (reward.kind) {
            RewardKind.CARD -> existing.copy(card = next)
            RewardKind.THEME -> existing.copy(theme = next)
        }
    }
}
