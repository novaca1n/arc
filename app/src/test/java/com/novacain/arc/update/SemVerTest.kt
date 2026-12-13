package com.novacain.arc.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SemVerTest {

    @Test
    fun parsesValidVersionsWithAndWithoutPrefix() {
        val v1 = SemVer.parse("v0.1.0-alpha3")
        val v2 = SemVer.parse("0.1.0-alpha3")
        assertNotNull(v1)
        assertEquals(v1, v2)
        assertEquals(SemVer(0, 1, 0, listOf("alpha3")), v1)

        assertEquals(SemVer(1, 2, 0, emptyList()), SemVer.parse("V1.2"))
        assertEquals(SemVer(2, 0, 0, listOf("rc", "1")), SemVer.parse("2-rc.1+build.45"))
    }

    @Test
    fun rejectsInvalidVersions() {
        assertNull(SemVer.parse(""))
        assertNull(SemVer.parse("   "))
        assertNull(SemVer.parse("v"))
        assertNull(SemVer.parse("0.1.0-"))
        assertNull(SemVer.parse("0.1.0-alpha..1"))
        assertNull(SemVer.parse("1.2.3.4"))
        assertNull(SemVer.parse("abc"))
    }

    @Test
    fun ordersPrereleasesAndNumericSuffixesCorrectly() {
        val alpha2 = SemVer.parse("0.1.0-alpha2")!!
        val alpha3 = SemVer.parse("0.1.0-alpha3")!!
        val alpha10 = SemVer.parse("0.1.0-alpha10")!!
        val beta1 = SemVer.parse("0.1.0-beta1")!!
        val rc1 = SemVer.parse("0.1.0-rc1")!!
        val stable = SemVer.parse("0.1.0")!!
        val nextAlpha = SemVer.parse("0.2.0-alpha1")!!

        assertTrue(alpha3 > alpha2)
        assertTrue(alpha10 > alpha2)
        assertTrue(alpha10 > alpha3)
        assertTrue(beta1 > alpha3)
        assertTrue(rc1 > beta1)
        assertTrue(stable > alpha3)
        assertTrue(stable > rc1)
        assertTrue(nextAlpha > stable)
    }

    @Test
    fun isNewerHandlesPrefixAndInvalidInputs() {
        assertTrue(SemVer.isNewer("v0.1.0-alpha3", "0.1.0-alpha2"))
        assertTrue(SemVer.isNewer("0.1.0", "v0.1.0-alpha3"))
        assertFalse(SemVer.isNewer("0.1.0-alpha2", "v0.1.0-alpha2"))
        assertFalse(SemVer.isNewer("0.1.0-alpha1", "0.1.0-alpha2"))
        assertFalse(SemVer.isNewer("invalid", "0.1.0-alpha2"))
        assertFalse(SemVer.isNewer("0.1.0-alpha3", "invalid"))
    }
}
