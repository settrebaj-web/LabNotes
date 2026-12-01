package kz.aues.labnotes

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 1.4.0: жазбаның тақырыбы мен мазмұны бөлек. */
data class UserNote(val id: Long, val title: String, val body: String, val createdAt: Long, val updatedAt: Long = createdAt)

/** Жазба ережелері — таза Kotlin, unit-тесттермен тексеріледі. */
object UserNoteRules {
    const val MAX_TITLE = 80
    const val MAX_BODY = 5000

    /** Тақырып міндетті; null — тақырып бос. */
    fun normalizeTitle(title: String): String? = title.trim().replace(Regex("\\s+"), " ").take(MAX_TITLE).ifEmpty { null }

    fun normalizeBody(body: String): String = body.trim().take(MAX_BODY)

    /** Іздеу тақырыптан да, мазмұннан да жүреді (регистрге тәуелсіз). */
    fun search(notes: List<UserNote>, query: String): List<UserNote> {
        val q = query.trim()
        if (q.isEmpty()) return notes
        return notes.filter { it.title.contains(q, ignoreCase = true) || it.body.contains(q, ignoreCase = true) }
    }

    fun sortNewestFirst(notes: List<UserNote>): List<UserNote> = notes.sortedByDescending { it.updatedAt }

    /**
     * Ескі форматтағы (тек "text") жазбаны оқу: бірінші жол — тақырып, қалғаны — мазмұн.
     */
    fun fromLegacyText(id: Long, text: String, createdAt: Long): UserNote {
        val lines = text.trim().lines()
        val title = normalizeTitle(lines.firstOrNull().orEmpty()) ?: "Атаусыз"
        val body = lines.drop(1).joinToString("\n").trim()
        return UserNote(id, title, body, createdAt)
    }

    /** Тізімдегі қысқа үзінді. */
    fun preview(body: String, max: Int = 120): String {
        val flat = body.replace(Regex("\\s+"), " ").trim()
        return if (flat.length <= max) flat else flat.take(max).trimEnd() + "…"
    }
}

sealed interface SaveResult {
    data class Saved(val notes: List<UserNote>) : SaveResult

    data class Invalid(val message: String) : SaveResult
}

/**
 * Әр пайдаланушының жазбалары бөлек сақталады: SharedPreferences "notes_<userId>".
 * Бір пайдаланушы екіншісінің жазбаларын көрмейді.
 */
class UserNoteRepository(private val context: Context, userId: Long) {
    private val prefs = context.getSharedPreferences("$PREFS_PREFIX$userId", Context.MODE_PRIVATE)

    fun load(): List<UserNote> {
        val raw = prefs.getString(KEY_NOTES, null) ?: return emptyList()
        return UserNoteRules.sortNewestFirst(parse(raw))
    }

    /** id == null — жаңа жазба, әйтпесе бар жазбаны жаңарту. */
    fun save(id: Long?, title: String, body: String): SaveResult {
        val cleanTitle = UserNoteRules.normalizeTitle(title) ?: return SaveResult.Invalid("Тақырыпты жазыңыз")
        val cleanBody = UserNoteRules.normalizeBody(body)
        val now = System.currentTimeMillis()
        val current = load()
        val updated =
            if (id == null) {
                current + UserNote(now, cleanTitle, cleanBody, now)
            } else {
                current.map { if (it.id == id) it.copy(title = cleanTitle, body = cleanBody, updatedAt = now) else it }
            }
        return SaveResult.Saved(write(updated))
    }

    fun delete(id: Long): List<UserNote> = write(load().filterNot { it.id == id })

    fun deleteAll() {
        prefs.edit().clear().apply()
    }

    /**
     * 1.2.x нұсқасынан қалған ортақ жазбаларды ("notes") алғашқы тіркелген
     * пайдаланушыға көшіреді, сонда жаңартудан кейін деректер жоғалмайды.
     */
    fun importLegacyNotes(): Int {
        val legacy = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        val raw = legacy.getString(LEGACY_KEY, null) ?: return 0
        val imported = parse(raw)
        write(load() + imported)
        legacy.edit().remove(LEGACY_KEY).apply()
        return imported.size
    }

    /** Жаңа формат: title/body; ескі формат (1.2.x–1.3.0): тек text. */
    private fun parse(raw: String): List<UserNote> {
        val array = JSONArray(raw)
        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            val id = o.getLong("id")
            val createdAt = o.getLong("createdAt")
            if (o.has("title")) {
                UserNote(id, o.getString("title"), o.optString("body"), createdAt, o.optLong("updatedAt", createdAt))
            } else {
                UserNoteRules.fromLegacyText(id, o.optString("text"), createdAt)
            }
        }
    }

    private fun write(notes: List<UserNote>): List<UserNote> {
        val array = JSONArray()
        notes.forEach {
            array.put(
                JSONObject()
                    .put("id", it.id)
                    .put("title", it.title)
                    .put("body", it.body)
                    .put("createdAt", it.createdAt)
                    .put("updatedAt", it.updatedAt)
            )
        }
        prefs.edit().putString(KEY_NOTES, array.toString()).apply()
        return UserNoteRules.sortNewestFirst(notes)
    }

    private companion object {
        const val PREFS_PREFIX = "notes_"
        const val KEY_NOTES = "notes_json"
        const val LEGACY_PREFS = "notes"
        const val LEGACY_KEY = "notes_json"
    }
}
