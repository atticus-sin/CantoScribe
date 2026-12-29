package com.cantoscribe.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {

    @Test
    fun normalizeVersion_stripsLeadingV() {
        assertEquals("1.2.3", AppUpdateChecker.normalizeVersion("v1.2.3"))
        assertEquals("1.2.3", AppUpdateChecker.normalizeVersion(" V1.2.3 "))
        assertEquals("1.2.3", AppUpdateChecker.normalizeVersion("1.2.3"))
    }

    @Test
    fun isNewerVersion_handlesStandardSemver() {
        assertTrue(AppUpdateChecker.isNewerVersion("v1.0.1", "1.0.0"))
        assertTrue(AppUpdateChecker.isNewerVersion("1.1.0", "1.0.9"))
        assertTrue(AppUpdateChecker.isNewerVersion("2.0.0", "1.9.9"))
        assertTrue(AppUpdateChecker.isNewerVersion("1.10.0", "1.2.0"))
        assertTrue(AppUpdateChecker.isNewerVersion("1.0.0.1", "1.0.0"))

        assertFalse(AppUpdateChecker.isNewerVersion("v1.0.0", "1.0.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("1.0.0", "1.0.1"))
        assertFalse(AppUpdateChecker.isNewerVersion("0.9.9", "1.0.0"))
    }

    @Test
    fun isNewerVersion_handlesPreReleases() {
        assertTrue(AppUpdateChecker.isNewerVersion("1.1.0", "1.1.0-beta1"))
        assertFalse(AppUpdateChecker.isNewerVersion("1.1.0-beta1", "1.1.0"))
        assertTrue(AppUpdateChecker.isNewerVersion("1.1.0-beta2", "1.1.0-beta1"))
        assertFalse(AppUpdateChecker.isNewerVersion("1.1.0-beta1", "1.1.0-beta1"))
    }
}
