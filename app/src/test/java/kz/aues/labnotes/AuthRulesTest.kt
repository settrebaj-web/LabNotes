package kz.aues.labnotes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.3.0: тіркелу деректерін тексеру және құпиясөз хештеу. */
class AuthRulesTest {
    @Test
    fun email_validation() {
        assertNull(AuthRules.emailError("aset@mail.kz"))
        assertNull(AuthRules.emailError("  Aset.Torebay@AUES.kz "))
        assertNotNull(AuthRules.emailError(""))
        assertNotNull(AuthRules.emailError("aset@"))
        assertNotNull(AuthRules.emailError("aset mail.kz"))
        assertEquals("aset@mail.kz", AuthRules.normalizeEmail("  ASET@Mail.KZ "))
    }

    @Test
    fun password_rules() {
        assertNotNull(AuthRules.passwordError("a1b2"))
        assertNotNull(AuthRules.passwordError("abcdefg"))
        assertNotNull(AuthRules.passwordError("1234567"))
        assertNull(AuthRules.passwordError("labnotes1"))
        assertNotNull(AuthRules.confirmError("labnotes1", "labnotes2"))
        assertNull(AuthRules.confirmError("labnotes1", "labnotes1"))
    }

    @Test
    fun name_and_initials() {
        assertNotNull(AuthRules.nameError("   "))
        assertNull(AuthRules.nameError("Торебай Әсет"))
        assertEquals("ТӘ", AuthRules.initials("Торебай Әсет"))
        assertEquals("A", AuthRules.initials("aset"))
        assertEquals("?", AuthRules.initials(" "))
    }

    @Test
    fun password_hash_is_salted_and_verifiable() {
        val salt1 = PasswordHasher.newSalt()
        val salt2 = PasswordHasher.newSalt()
        val hash1 = PasswordHasher.hash("labnotes1", salt1)
        assertNotEquals("labnotes1", hash1)
        assertNotEquals(hash1, PasswordHasher.hash("labnotes1", salt2))
        assertTrue(PasswordHasher.verify("labnotes1", salt1, hash1))
        assertFalse(PasswordHasher.verify("labnotes2", salt1, hash1))
    }
}
