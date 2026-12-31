package com.tuanji.bookkeeping.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class Sha256Test {
    @Test
    fun hex_matchesKnownVectors() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            Sha256.hex("")
        )
        assertEquals(
            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
            Sha256.hex("hello")
        )
        assertEquals(
            "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08",
            Sha256.hex("test".toByteArray(Charsets.UTF_8))
        )
    }
}
