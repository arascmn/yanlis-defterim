package tr.yanlisdefterim

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoPanGeometryTest {
    @Test
    fun sameImagePointSurvivesRotationWhenItFitsBothViewports() {
        val portrait = IntSize(1080, 2400)
        val landscape = IntSize(2400, 1080)
        val cases = listOf(
            IntSize(1600, 1200), IntSize(1200, 1600), IntSize(1500, 1500),
            IntSize(1800, 1000), IntSize(1000, 1800),
        )
        val point = Offset(0.04f, -0.04f)

        cases.forEach { image ->
            val before = PhotoPanGeometry(image, portrait, scale = 5f)
            val after = PhotoPanGeometry(image, landscape, scale = 5f)
            val restored = after.fraction(after.offset(before.fraction(before.offset(point))))
            assertEquals(point.x, restored.x, 0.0001f)
            assertEquals(point.y, restored.y, 0.0001f)
        }
    }

    @Test
    fun translationStopsAtTheVisibleEdges() {
        val bounds = PhotoPanGeometry(IntSize(1600, 1200), IntSize(1080, 2400), scale = 2f)

        assertEquals(Offset(540f, 0f), bounds.offset(Offset(1f, 1f)))
        val clamped = bounds.fraction(Offset(-1000f, -1000f))
        assertEquals(-0.25f, clamped.x, 0.0001f)
        assertEquals(0f, clamped.y, 0.0001f)
        assertEquals(Offset.Zero, PhotoPanGeometry(IntSize(1600, 1200), IntSize.Zero, 2f).fraction(Offset(100f, 100f)))
    }
}
