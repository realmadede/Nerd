package org.commitmentblocker.usage

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainMatchingTest {

    @Test
    fun `matches exact host and subdomains without substring false positives`() {
        assertTrue(CommitmentAccessibilityService.matchesBlockedDomain("x.com", "x.com"))
        assertTrue(CommitmentAccessibilityService.matchesBlockedDomain("https://www.x.com/home", "x.com"))
        assertTrue(CommitmentAccessibilityService.matchesBlockedDomain("m.x.com/explore?tab=1", "x.com"))
        assertTrue(CommitmentAccessibilityService.matchesBlockedDomain("youtube.com/watch?v=123", "https://www.youtube.com/"))

        assertFalse(CommitmentAccessibilityService.matchesBlockedDomain("netflix.com", "x.com"))
        assertFalse(CommitmentAccessibilityService.matchesBlockedDomain("https://www.dropbox.com/home", "x.com"))
        assertFalse(CommitmentAccessibilityService.matchesBlockedDomain("box.com/files", "x.com"))
        assertFalse(CommitmentAccessibilityService.matchesBlockedDomain("search x.com news", "x.com"))
        assertFalse(CommitmentAccessibilityService.matchesBlockedDomain("google.com/search?q=x.com", "x.com"))
    }
}
