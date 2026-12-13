package tr.yanlisdefterim

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class Reward(val threshold: Long, val label: String) {
    GRID_PAPER(3, "Kareli kart"),
    MIDNIGHT(10, "Gece indigosu");

    companion object {
        fun next(saves: Long): Reward? = entries.firstOrNull { it.threshold > saves }
    }
}

data class Appearance(val gridPaper: Boolean = false, val midnight: Boolean = false) {
    fun selected(reward: Reward): Boolean = when (reward) {
        Reward.GRID_PAPER -> gridPaper
        Reward.MIDNIGHT -> midnight
    }
}

class AppearanceSettings(context: Context) {
    private val preferences = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
    private val selected = MutableStateFlow(
        Appearance(
            gridPaper = preferences.getBoolean(Reward.GRID_PAPER.name, false),
            midnight = preferences.getBoolean(Reward.MIDNIGHT.name, false),
        ),
    )
    val value = selected.asStateFlow()

    fun select(reward: Reward, enabled: Boolean, saveCount: Long) {
        if (enabled && saveCount < reward.threshold) return
        preferences.edit().putBoolean(reward.name, enabled).apply()
        val existing = selected.value
        selected.value = when (reward) {
            Reward.GRID_PAPER -> existing.copy(gridPaper = enabled)
            Reward.MIDNIGHT -> existing.copy(midnight = enabled)
        }
    }
}
