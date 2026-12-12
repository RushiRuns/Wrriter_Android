package com.rushi.wrriter.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutsideChangeTest {
    private fun bytes(text: String) = text.toByteArray(Charsets.UTF_8)

    @Test
    fun anUntouchedFileCanBeWritten() {
        assertFalse(OutsideChange.wouldBeLost(bytes("old"), replacing = "old", writing = "old and new"))
    }

    @Test
    fun aFileChangedElsewhereWouldBeLost() {
        assertTrue(OutsideChange.wouldBeLost(bytes("from the PC"), replacing = "old", writing = "old and new"))
    }

    @Test
    fun aFileEmptiedElsewhereWouldBeLost() {
        assertTrue(OutsideChange.wouldBeLost(bytes(""), replacing = "old", writing = "old and new"))
    }

    @Test
    fun theSameTextAsIsBeingWrittenIsNotLost() {
        assertFalse(OutsideChange.wouldBeLost(bytes("same"), replacing = "old", writing = "same"))
    }

    @Test
    fun windowsLineEndingsAndABomAreNotAChange() {
        assertFalse(OutsideChange.wouldBeLost(bytes("﻿one\r\ntwo"), replacing = "one\ntwo", writing = "one"))
    }

    @Test
    fun whatAFailedSaveLeftBehindIsNotLost() {
        val attempted = bytes("old and new")
        assertFalse(OutsideChange.wouldBeLost(bytes("old an"), "old", "old and newer", failedWrite = attempted))
        assertTrue(OutsideChange.wouldBeLost(bytes("from the PC"), "old", "old and newer", failedWrite = attempted))
    }

    @Test
    fun copiesAreNumberedFromTheSecond() {
        assertEquals("Plan (External)", OutsideChange.copyName("Plan", 1))
        assertEquals("Plan (External 2)", OutsideChange.copyName("Plan", 2))
    }
}
