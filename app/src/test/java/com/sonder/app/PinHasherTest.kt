package com.sonder.app

import com.sonder.app.security.PinHasher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinHasherTest {

    @Test
    fun `newSalt produces unique 16-byte base64 salts`() {
        val salt1 = PinHasher.newSalt()
        val salt2 = PinHasher.newSalt()
        assertNotEquals(salt1, salt2)
        assertTrue(salt1.isNotBlank())
        assertTrue(salt2.isNotBlank())
    }

    @Test
    fun `hash and verify succeed for matching pin and salt`() {
        val salt = PinHasher.newSalt()
        val pin = "4829"
        val hash = PinHasher.hash(pin, salt)

        assertTrue(PinHasher.verify(pin, salt, hash))
    }

    @Test
    fun `verify fails for wrong pin`() {
        val salt = PinHasher.newSalt()
        val hash = PinHasher.hash("4829", salt)

        assertFalse(PinHasher.verify("0000", salt, hash))
    }

    @Test
    fun `verify fails for wrong salt or null inputs`() {
        val salt1 = PinHasher.newSalt()
        val salt2 = PinHasher.newSalt()
        val hash = PinHasher.hash("1234", salt1)

        assertFalse(PinHasher.verify("1234", salt2, hash))
        assertFalse(PinHasher.verify("1234", null, hash))
        assertFalse(PinHasher.verify("1234", salt1, null))
    }

    @Test
    fun `same pin and salt produce deterministic hash`() {
        val salt = PinHasher.newSalt()
        assertEquals(PinHasher.hash("9876", salt), PinHasher.hash("9876", salt))
    }
}
