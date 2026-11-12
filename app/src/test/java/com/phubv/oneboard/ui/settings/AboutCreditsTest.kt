package com.phubv.oneboard.ui.settings

import com.phubv.oneboard.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// AC-38: every credit on S13 opens a pop-up with its text and ends with one link.
class AboutCreditsTest {

    private val source = "https://github.com/someone/oneboard"
    private val credits = aboutCredits(source)
    private val all = credits.top + credits.bottom + noticesCredit(source)

    @Test
    fun everyCreditHasItsOwnTextAndAnHttpsLink() {
        all.forEach { assertTrue(it.url, it.url.startsWith("https://")) }
        assertEquals(all.size, all.map { it.row }.toSet().size)
        assertEquals(all.size, all.map { it.body }.toSet().size)
    }

    @Test
    fun licenceAndSourceComeFirst_withTheirLinks() {
        assertEquals(listOf(R.string.about_licence, R.string.about_source_code), credits.top.map { it.row })
        assertEquals(GPL_URL, credits.top[0].url)
        assertEquals(R.string.about_copyright, credits.top[0].supporting)
        assertEquals(source, credits.top[1].url)
    }

    @Test
    fun bottomGroupListsEveryOtherCredit_andNoticesLinkToTheRepository() {
        assertEquals(
            listOf(
                R.string.about_stockfish_credit,
                R.string.about_puzzles_credit,
                R.string.about_jamendo_credit,
                R.string.about_radio_credit,
                R.string.about_other_credits,
            ),
            credits.bottom.map { it.row },
        )
        assertEquals("$source/blob/main/THIRD_PARTY_NOTICES.md", noticesCredit(source).url)
    }
}
