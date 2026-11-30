package com.aprivity.quickdict.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpellingTest {
    @Test fun normalization() {
        assertEquals("listening", Spelling.normalize("  LISTENING  "))
        assertEquals("take part", Spelling.normalize("Take    Part"))
        assertFalse(Spelling.isValid("listen!"))
        assertTrue(Spelling.isValid("well-known"))
    }

    @Test fun oneEdit() {
        assertEquals(0, Spelling.distance("listen", "listen"))
        assertEquals(1, Spelling.distance("lissten", "listen"))
        assertEquals(1, Spelling.distance("lisen", "listen"))
        assertEquals(1, Spelling.distance("listan", "listen"))
        assertEquals(1, Spelling.distance("listen", "listne"))
        assertTrue(Spelling.distance("xyz", "listen") > 1)
    }

    @Test fun deletionIndexHandlesFirstCharacterErrors() {
        assertTrue(Spelling.signatures("vocabulary").intersect(Spelling.signatures("bocabulary")).isNotEmpty())
        assertTrue(Spelling.signatures("vocabulary").intersect(Spelling.signatures("vcoabulary")).isNotEmpty())
    }

    @Test fun csvQuoting() {
        assertEquals("\"a,\"\"b\"\"\nc\"", CsvExporter.quote("a,\"b\"\nc"))
    }
}
