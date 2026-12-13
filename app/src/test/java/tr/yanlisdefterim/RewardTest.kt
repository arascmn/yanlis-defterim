package tr.yanlisdefterim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RewardTest {
    @Test
    fun unlocksCardDesignAtThreeSavesAndThemeAtTen() {
        assertEquals(3L, Reward.GRID_PAPER.threshold)
        assertEquals(10L, Reward.MIDNIGHT.threshold)
        assertEquals(Reward.GRID_PAPER, Reward.next(2))
        assertEquals(Reward.MIDNIGHT, Reward.next(3))
        assertEquals(Reward.MIDNIGHT, Reward.next(9))
        assertNull(Reward.next(10))
    }
}
