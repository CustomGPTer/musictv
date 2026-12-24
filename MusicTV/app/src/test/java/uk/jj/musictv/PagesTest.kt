// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.jj.musictv.core.LinkPage
import java.io.File

/** The phone page itself: nothing from outside, names made safe, and copies written out so the look can be checked. */
class PagesTest {
    @Test fun pages() {
        val d = File("build/pages").apply { mkdirs() }; val nasty = "Den <script>alert(1)</script>"
        val all = mapOf("host" to LinkPage.page("Living room TV", true), "guest" to LinkPage.page("Living room TV", false), "locked" to LinkPage.locked("Living room TV"), "closed" to LinkPage.closed(nasty))
        all.forEach { (n, h) -> File(d, "$n.html").writeText(h); assertFalse("$n loads something from the web", Regex("(src|href)=[\"']https?:").containsMatchIn(h)); assertTrue(h.startsWith("<!doctype html>")) }
        assertFalse(all.getValue("closed").contains("<script>alert")); assertFalse("Guests get no remote", all.getValue("guest").contains("p-remote\"")); assertTrue(all.getValue("host").contains("function \$(i)"))
    }
}
