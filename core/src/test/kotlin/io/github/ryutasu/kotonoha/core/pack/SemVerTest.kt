package io.github.ryutasu.kotonoha.core.pack

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SemVerTest {
    @Test fun comparesNumericallyNotAsText() {
        assertTrue(SemVer.isNewer("1.10.0", "1.9.3"))
        assertTrue(SemVer.isNewer("2.0.0", "1.99.99"))
        assertFalse(SemVer.isNewer("1.0.0", "1.0.0"))
        assertFalse(SemVer.isNewer("1.0.0", "1.0.1"))
    }

    @Test fun legacyOrMissingInstalledVersionCountsAsOlder() {
        assertTrue(SemVer.isNewer("1.0.0", "20261212-32cc237"))
        assertTrue(SemVer.isNewer("1.0.0", null))
        assertFalse(SemVer.isNewer("garbage", "1.0.0"))
    }

    @Test fun parses() {
        assertEquals(SemVer(1, 2, 3), SemVer.parse("1.2.3"))
        assertNull(SemVer.parse("1.2"))
        assertNull(SemVer.parse("v1.2.3"))
    }
}
