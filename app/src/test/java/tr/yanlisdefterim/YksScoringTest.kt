package tr.yanlisdefterim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YksScoringTest {
    @Test
    fun everyTrackReaches500AndCanBeSavedInItsOwnSeries() {
        YksTrack.entries.forEach { track ->
            val template = allBuiltInExamTemplates.single { it.id == track.resultTemplateId }
            val counts = template.sections.map { ExamAnswers(it.questions, 0) }
            val result = ExamResult("result", template, template.name, 0, counts)
            assertEquals(500.0, result.displayScore!!.value, 0.00001)
            assertEquals(560.0, track.estimate(track.answersBySubject(counts), 100.0)!!.placement!!, 0.00001)
        }
    }

    @Test
    fun tracksUseOfficialWeightsForUnevenNets() {
        val setups = listOf(
            Triple(YksTrack.SAY, YksSubject.PHYSICS, 192.8),
            Triple(YksTrack.EA, YksSubject.HISTORY_1, 180.8),
            Triple(YksTrack.SOZ, YksSubject.HISTORY_2, 184.8),
            Triple(YksTrack.DIL, YksSubject.LANGUAGE, 392.8),
        )
        setups.forEach { (track, subject, expected) ->
            val answers = emptyAnswers(track) + mapOf(
                YksSubject.TURKISH to ExamAnswers(40, 0),
                subject to ExamAnswers(subject.section.questions, 0),
            )
            val estimate = requireNotNull(track.estimate(answers))
            assertEquals(expected, estimate.exam, 0.00001)
        }
    }

    @Test
    fun combinedTracksRequireEligibleTytAndWholeSessionTestNets() {
        val track = YksTrack.SAY
        val empty = emptyAnswers(track)
        val mathOnly = empty + (YksSubject.MATH to ExamAnswers(40, 0))
        assertNull(track.estimate(mathOnly))
        val tyt = empty + (YksSubject.BASIC_MATH to ExamAnswers(1, 2))
        assertNull(track.estimate(tyt))
        val half = tyt + (YksSubject.PHYSICS to ExamAnswers(1, 2))
        requireNotNull(track.estimate(half))
        assertNull(track.estimate(half + (YksSubject.CHEMISTRY to ExamAnswers(0, 1))))
        assertNull(track.estimate(half + (YksSubject.BIOLOGY to ExamAnswers(14, 0))))
    }

    @Test
    fun placementIsOptionalAndAppliesTheObpFloorAndReduction() {
        val track = YksTrack.TYT
        val answers = emptyAnswers(track) + (YksSubject.TURKISH to ExamAnswers(20, 0))
        val exam = track.estimate(answers)!!.exam
        assertNull(track.estimate(answers)!!.placement)
        assertEquals(exam + 30, track.estimate(answers, 40.0)!!.placement!!, 0.00001)
        assertEquals(exam + 24, track.estimate(answers, 80.0, true)!!.placement!!, 0.00001)
        assertNull(track.estimate(answers, 100.01))
        assertEquals(85.5, parseDiplomaGrade("85,5")!!, 0.0)
    }

    private fun emptyAnswers(track: YksTrack) = track.allTests.associate { it.subject to ExamAnswers(0, 0) }
}
