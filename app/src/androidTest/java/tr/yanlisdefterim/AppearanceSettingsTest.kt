package tr.yanlisdefterim

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.UUID

class AppearanceSettingsTest {
    @Test
    fun storedStylesUpgradeAndNewSelectionsRespectMilestones() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val name = "appearance-test-${UUID.randomUUID()}"
        val storage = app.getSharedPreferences(name, Context.MODE_PRIVATE)
        val context = object : ContextWrapper(app) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = storage
        }
        try {
            storage.edit().putBoolean("GRID_PAPER", true).putBoolean("MIDNIGHT", true).commit()
            val settings = AppearanceSettings(context)
            assertEquals(Appearance(Reward.GRID_PAPER, Reward.MIDNIGHT), settings.value.value)
            settings.toggle(Reward.DOT_PAPER, 6)
            assertEquals(Reward.GRID_PAPER, settings.value.value.card)
            settings.toggle(Reward.DOT_PAPER, 7)
            settings.toggle(Reward.MINT, 7)
            assertEquals(Appearance(Reward.DOT_PAPER, Reward.MINT), AppearanceSettings(context).value.value)
            settings.toggle(Reward.MINT, 7)
            assertNull(AppearanceSettings(context).value.value.theme)
            assertEquals(Reward.DOT_PAPER, settings.value.value.card)
            settings.toggle(Reward.SUNSET, 14)
            assertNull(settings.value.value.theme)
            settings.toggle(Reward.SUNSET, 15)
            assertEquals(Reward.SUNSET, AppearanceSettings(context).value.value.theme)
        } finally {
            storage.edit().clear().commit()
        }
    }
}
