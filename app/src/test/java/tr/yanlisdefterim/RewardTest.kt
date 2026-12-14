package tr.yanlisdefterim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RewardTest {
    @Test
    fun milestonesAreOrderedAndPreservePreviousUnlocks() {
        assertEquals(listOf(1L, 3L, 5L, 7L, 10L, 15L), Reward.entries.filterNot(Reward::forReviews).map { it.threshold })
        Reward.entries.filterNot(Reward::forReviews).forEach { assertEquals(it, Reward.next(it.threshold - 1)) }
        assertFalse(Reward.CORNELL_PAPER.unlocked(50, 9))
        assertTrue(Reward.CORNELL_PAPER.unlocked(0, 10))
        assertNull(Reward.next(15))
        assertEquals(3L, Reward.GRID_PAPER.threshold)
        assertEquals(10L, Reward.MIDNIGHT.threshold)
    }

    @Test
    fun oneCardDesignAndOneThemeCanBeAppliedTogether() {
        val appearance = Appearance(card = Reward.DOT_PAPER, theme = Reward.MINT)
        assertTrue(appearance.selected(Reward.DOT_PAPER))
        assertTrue(appearance.selected(Reward.MINT))
        assertFalse(appearance.selected(Reward.GRID_PAPER))
        assertFalse(appearance.selected(Reward.MIDNIGHT))
    }
}
