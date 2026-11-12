package com.phubv.oneboard.ui.settings

import com.phubv.oneboard.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// AC-20 (the credits screen names the licence of each track)
class LicenceNameTest {
    @Test
    fun knownLicenceLinksHaveAShortName() {
        assertEquals(R.string.licence_cc_by_4, licenceNameRes("https://creativecommons.org/licenses/by/4.0/"))
        assertEquals(R.string.licence_cc0_1, licenceNameRes("https://creativecommons.org/publicdomain/zero/1.0/"))
    }

    @Test
    fun anyOtherLinkHasNoShortName() {
        assertNull(licenceNameRes("https://creativecommons.org/licenses/by-nc/4.0/"))
        assertNull(licenceNameRes("https://example.org/licence"))
    }
}
