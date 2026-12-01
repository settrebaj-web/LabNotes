package kz.aues.labnotes

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import org.json.JSONArray
import org.json.JSONObject

/** Пайдаланушы аккаунты (құпиясөз тек хеш түрінде сақталады). */
data class Account(val id: Long, val name: String, val email: String, val createdAt: Long)

/** Тіркелу/кіру деректерін тексеру — таза Kotlin, unit-тесттермен тексеріледі. */
object AuthRules {
    const val MIN_PASSWORD = 6
    const val MAX_NAME = 40
    private val EMAIL = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun normalizeEmail(email: String): String = email.trim().lowercase()

    fun nameError(name: String): String? = when {
        name.isBlank() -> "Атыңызды енгізіңіз"
        name.trim().length > MAX_NAME -> "Аты $MAX_NAME таңбадан аспауы керек"
        else -> null
    }

    fun emailError(email: String): String? = when {
        email.isBlank() -> "Email енгізіңіз"
        !EMAIL.matches(normalizeEmail(email)) -> "Email форматы қате (мысалы: aset@mail.kz)"
        else -> null
    }

    fun passwordError(password: String): String? = when {
        password.length < MIN_PASSWORD -> "Құпиясөз кемінде $MIN_PASSWORD таңба болуы керек"
        password.none { it.isLetter() } || password.none { it.isDigit() } ->
            "Құпиясөзде кемінде бір әріп және бір цифр болуы керек"
        else -> null
    }

    fun confirmError(password: String, confirm: String): String? = if (password != confirm) "Құпиясөздер сәйкес емес" else null

    /** Профильдегі аватар үшін бас әріптер: «Торебай Әсет» → «ТӘ». */
    fun initials(name: String): String = name
        .trim()
        .split(Regex("\\s+"))
        .filter { it.isNotEmpty() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifEmpty { "?" }
}

/** PBKDF2-HMAC-SHA256: әр аккаунтқа жеке тұз (salt), 120 000 итерация. */
object PasswordHasher {
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16
    private val random = SecureRandom()

    fun newSalt(): String = encode(ByteArray(SALT_BYTES).also(random::nextBytes))

    fun hash(password: String, salt: String): String {
        val spec = PBEKeySpec(password.toCharArray(), Base64.getDecoder().decode(salt), ITERATIONS, KEY_BITS)
        try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            return encode(factory.generateSecret(spec).encoded)
        } finally {
            spec.clearPassword()
        }
    }

    /** Уақыты тұрақты салыстыру (timing attack-тан қорғау). */
    fun verify(password: String, salt: String, expectedHash: String): Boolean =
        MessageDigest.isEqual(hash(password, salt).toByteArray(), expectedHash.toByteArray())

    private fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
}

sealed interface AuthResult {
    data class Success(val account: Account) : AuthResult

    data class Failure(val message: String) : AuthResult
}

/**
 * Аккаунттар мен сессия құрылғыда (SharedPreferences) сақталады.
 * Серверге ештеңе жіберілмейді, құпиясөз ашық түрде ешқайда жазылмайды.
 */
// Әр әдістегі ерте return — енгізуді тексеретін guard-тар, оқуды жеңілдетеді.
@Suppress("ReturnCount", "TooManyFunctions")
class AccountStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun currentAccount(): Account? {
        val id = prefs.getLong(KEY_SESSION, NO_SESSION)
        return if (id == NO_SESSION) null else accounts().firstOrNull { it.account.id == id }?.account
    }

    fun register(name: String, email: String, password: String): AuthResult {
        val error = AuthRules.nameError(name) ?: AuthRules.emailError(email) ?: AuthRules.passwordError(password)
        if (error != null) return AuthResult.Failure(error)
        val normalized = AuthRules.normalizeEmail(email)
        val all = accounts()
        if (all.any { it.account.email == normalized }) {
            return AuthResult.Failure("Бұл email-мен аккаунт бұрыннан бар. Кіріп көріңіз.")
        }
        val now = System.currentTimeMillis()
        val salt = PasswordHasher.newSalt()
        val account = Account(id = now, name = name.trim(), email = normalized, createdAt = now)
        save(all + Stored(account, salt, PasswordHasher.hash(password, salt)))
        startSession(account.id)
        return AuthResult.Success(account)
    }

    fun login(email: String, password: String): AuthResult {
        if (email.isBlank() || password.isEmpty()) return AuthResult.Failure("Email мен құпиясөзді енгізіңіз")
        val stored = accounts().firstOrNull { it.account.email == AuthRules.normalizeEmail(email) }
        // Қай өріс қате екенін айтпаймыз — аккаунттарды іріктеп табудан қорғау.
        if (stored == null || !PasswordHasher.verify(password, stored.salt, stored.hash)) {
            return AuthResult.Failure("Email немесе құпиясөз қате")
        }
        startSession(stored.account.id)
        return AuthResult.Success(stored.account)
    }

    fun logout() {
        prefs.edit().remove(KEY_SESSION).apply()
    }

    fun rename(id: Long, newName: String): AuthResult {
        AuthRules.nameError(newName)?.let { return AuthResult.Failure(it) }
        val all = accounts()
        val target = all.firstOrNull { it.account.id == id } ?: return AuthResult.Failure("Аккаунт табылмады")
        val updated = target.copy(account = target.account.copy(name = newName.trim()))
        save(all.map { if (it.account.id == id) updated else it })
        return AuthResult.Success(updated.account)
    }

    fun changePassword(id: Long, oldPassword: String, newPassword: String): AuthResult {
        val all = accounts()
        val target = all.firstOrNull { it.account.id == id } ?: return AuthResult.Failure("Аккаунт табылмады")
        if (!PasswordHasher.verify(oldPassword, target.salt, target.hash)) {
            return AuthResult.Failure("Қазіргі құпиясөз қате")
        }
        AuthRules.passwordError(newPassword)?.let { return AuthResult.Failure(it) }
        val salt = PasswordHasher.newSalt()
        save(all.map { if (it.account.id == id) it.copy(salt = salt, hash = PasswordHasher.hash(newPassword, salt)) else it })
        return AuthResult.Success(target.account)
    }

    fun delete(id: Long, password: String): AuthResult {
        val all = accounts()
        val target = all.firstOrNull { it.account.id == id } ?: return AuthResult.Failure("Аккаунт табылмады")
        if (!PasswordHasher.verify(password, target.salt, target.hash)) return AuthResult.Failure("Құпиясөз қате")
        save(all.filterNot { it.account.id == id })
        logout()
        return AuthResult.Success(target.account)
    }

    fun accountCount(): Int = accounts().size

    private fun startSession(id: Long) {
        prefs.edit().putLong(KEY_SESSION, id).apply()
    }

    private data class Stored(val account: Account, val salt: String, val hash: String)

    private fun accounts(): List<Stored> {
        val raw = prefs.getString(KEY_ACCOUNTS, null) ?: return emptyList()
        val array = JSONArray(raw)
        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            Stored(
                Account(o.getLong("id"), o.getString("name"), o.getString("email"), o.getLong("createdAt")),
                o.getString("salt"),
                o.getString("hash")
            )
        }
    }

    private fun save(list: List<Stored>) {
        val array = JSONArray()
        list.forEach {
            array.put(
                JSONObject()
                    .put("id", it.account.id)
                    .put("name", it.account.name)
                    .put("email", it.account.email)
                    .put("createdAt", it.account.createdAt)
                    .put("salt", it.salt)
                    .put("hash", it.hash)
            )
        }
        prefs.edit().putString(KEY_ACCOUNTS, array.toString()).apply()
    }

    private companion object {
        const val PREFS = "accounts"
        const val KEY_ACCOUNTS = "accounts_json"
        const val KEY_SESSION = "session_user_id"
        const val NO_SESSION = -1L
    }
}
