package tr.yanlisdefterim

import org.junit.Assert.assertEquals
import org.junit.Test

class EditorTopicsTest {
    private fun card(topic: String, subject: Subject = Subject.FEN) = Question(
        subject = subject.name, topic = topic, prompt = "Soru", correctAnswer = "",
        originalAnswer = "", source = "", reason = "", photoName = null, dueDay = null,
    )

    private val recent = listOf(
        card("Kesirler", Subject.MATEMATIK), card(" "), card("Işık"), card("ışık"),
        card("Işığın yansıması"), card("Basınç"),
    )

    @Test
    fun compactShortcutUsesTheNewestNonBlankTopicInTheSelectedSubject() {
        assertEquals(listOf("Işık"), suggestedTopics(recent, "FEN", "", 1))
        assertEquals(emptyList<String>(), suggestedTopics(recent, "", "", 1))
    }

    @Test
    fun expandedTopicsMatchTurkishCaseOnceAndExcludeTheCurrentTopic() {
        assertEquals(listOf("Işık", "Işığın yansıması"), suggestedTopics(recent, "FEN", "IŞI", 5))
        assertEquals(emptyList<String>(), suggestedTopics(recent, "FEN", "IŞIK", 5))
    }
}
