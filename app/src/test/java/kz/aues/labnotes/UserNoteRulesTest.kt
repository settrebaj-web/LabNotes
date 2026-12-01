package kz.aues.labnotes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 1.4.0: тақырып пен мазмұнды бөлек сақтау ережелері. */
class UserNoteRulesTest {
    private val notes =
        listOf(
            UserNote(1, "Мобильді қосымшалар", "Activity өмірлік циклі", createdAt = 10),
            UserNote(2, "Дерекқор", "SQL JOIN түрлері", createdAt = 20, updatedAt = 30),
            UserNote(3, "Сатып алу", "сүт, нан", createdAt = 25)
        )

    @Test
    fun title_is_required_and_trimmed() {
        assertNull(UserNoteRules.normalizeTitle("   "))
        assertEquals("Дәріс 9", UserNoteRules.normalizeTitle("  Дәріс   9 "))
        assertEquals(UserNoteRules.MAX_TITLE, UserNoteRules.normalizeTitle("а".repeat(200))!!.length)
    }

    @Test
    fun search_matches_title_and_body() {
        assertEquals(listOf(1L), UserNoteRules.search(notes, "мобильді").map { it.id })
        assertEquals(listOf(2L), UserNoteRules.search(notes, "join").map { it.id })
        assertEquals(3, UserNoteRules.search(notes, " ").size)
    }

    @Test
    fun sort_uses_last_update() {
        assertEquals(listOf(2L, 3L, 1L), UserNoteRules.sortNewestFirst(notes).map { it.id })
    }

    @Test
    fun legacy_text_becomes_title_and_body() {
        val n = UserNoteRules.fromLegacyText(7, "Тақырып\nбірінші жол\nекінші жол", 5)
        assertEquals("Тақырып", n.title)
        assertEquals("бірінші жол\nекінші жол", n.body)
        assertEquals("Атаусыз", UserNoteRules.fromLegacyText(8, "  ", 5).title)
    }

    @Test
    fun preview_is_shortened() {
        assertEquals("а б", UserNoteRules.preview("а\n\nб"))
        assertEquals(11, UserNoteRules.preview("х".repeat(50), max = 10).length)
    }
}
