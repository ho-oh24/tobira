package io.github.hooh24.tobira.adblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FilterListsTest {

    @Test
    fun parsesHeader() {
        val head = """
            [Adblock Plus 2.0]
            ! Version: 202612140000
            ! Title: EasyList
            ! Expires: 4 days (update frequency)
            ! Homepage: https://easylist.to/
            ||ads.example^
        """.trimIndent()
        val meta = FilterLists.parseMeta(head.lineSequence())
        assertEquals("EasyList", meta.title)
        assertEquals(96, meta.expiresHours)
    }

    @Test
    fun expiresIsClamped() {
        assertEquals(12, FilterLists.parseExpires("1 hours"))
        assertEquals(24, FilterLists.parseExpires("1 day"))
        assertEquals(14 * 24, FilterLists.parseExpires("90 days"))
        assertNull(FilterLists.parseExpires("soon"))
    }

    @Test
    fun recognisesFilterLists() {
        assertTrue(FilterLists.looksLikeFilterList("[Adblock Plus 2.0]\n! Title: x"))
        assertTrue(FilterLists.looksLikeFilterList("﻿! Title: x"))
        assertTrue(FilterLists.looksLikeFilterList("||ads.example^\n"))
        assertFalse(FilterLists.looksLikeFilterList("<!DOCTYPE html><html>"))
    }

    @Test
    fun roundTrip() {
        val lists = FilterLists.DEFAULTS + FilterSubscription(
            id = "x",
            url = "https://example.com/list.txt",
            enabled = false,
            lastUpdated = 123,
            lastAttempt = 456,
            failed = true,
            ruleCount = 42,
            expiresHours = 24,
        )
        assertEquals(lists, FilterLists.decode(FilterLists.encode(lists)))
    }

    @Test
    fun staleness() {
        val s = FilterSubscription(id = "a", url = "u", lastUpdated = 1_000, expiresHours = 1)
        assertFalse(s.isStale(1_000 + FilterSubscription.HOUR_MS - 1))
        assertTrue(s.isStale(1_000 + FilterSubscription.HOUR_MS))
        assertTrue(s.copy(lastUpdated = 0).isStale(0))
    }

    @Test
    fun allowedHosts() {
        val allowed = setOf("example.com")
        assertTrue(FilterLists.isHostAllowed("example.com", allowed))
        assertTrue(FilterLists.isHostAllowed("www.example.com", allowed))
        assertFalse(FilterLists.isHostAllowed("notexample.com", allowed))
        assertFalse(FilterLists.isHostAllowed(null, allowed))
    }
}
