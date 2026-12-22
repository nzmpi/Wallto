package com.nzm.wallet.dbs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactNamesTest {
    private val saved = listOf(Contact("0xAA", "Bob"), Contact("0xBB", "Ann"), Contact("0xCC", "Bob"))

    @Test
    fun refusesANameAnotherContactHas() {
        assertFalse(saved.nameFree(Contact("0xDD", " bOB ")))
        assertFalse(saved.nameFree(Contact("0xBB", "Bob")))
        assertTrue(saved.nameFree(Contact("0xDD", "Eve")))
    }

    @Test
    fun aContactKeepsItsOwnName() {
        assertTrue(saved.nameFree(Contact("0xbb", "Ann")))
        assertTrue(saved.nameFree(Contact("0xBB", "ANN")))
        assertTrue(saved.nameFree(Contact("0xCC", "Bob"))) // saved before names had to be unique
    }

    @Test
    fun undoNumbersANameTakenMeanwhile() {
        assertEquals("Eve", saved.withFreeName(Contact("0xDD", "Eve")).name)
        assertEquals("Bob 2", saved.withFreeName(Contact("0xDD", "Bob")).name)
        assertEquals("Bob 3", (saved + Contact("0xEE", "bob 2")).withFreeName(Contact("0xDD", "Bob")).name)
    }
}
