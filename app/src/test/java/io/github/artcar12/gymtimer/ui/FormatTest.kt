package io.github.artcar12.gymtimer.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Port of the PWA's `src/ui/format.test.ts` (timer parts), plus the doc-1 custom bounds. */
class FormatTest {
    @Test fun `formats mm ss with ceiling to whole seconds`() {
        assertEquals("00:10", Format.mmss(10_000))
        assertEquals("00:10", Format.mmss(9_001))
        assertEquals("00:09", Format.mmss(9_000))
        assertEquals("00:01", Format.mmss(1))
        assertEquals("00:00", Format.mmss(0))
        assertEquals("01:30", Format.mmss(90_000))
        assertEquals("100:00", Format.mmss(100 * 60_000L))
    }

    @Test fun `labels presets`() {
        assertEquals(listOf("30s", "60s", "90s", "2m"), PRESETS_MS.map(Format::presetLabel))
        assertEquals("1:45", Format.presetLabel(105_000))
    }

    @Test fun `parses custom m ss or seconds`() {
        assertEquals(105_000L, Format.parseCustom("1:45"))
        assertEquals(125_000L, Format.parseCustom(" 2:05 "))
        assertEquals(75_000L, Format.parseCustom("75"))
        assertEquals(105_000L, Format.parseCustom("1.45"))
        assertNull(Format.parseCustom("0:00"))
        assertNull(Format.parseCustom("1:75"))
        assertNull(Format.parseCustom("abc"))
        assertNull(Format.parseCustom(""))
    }

    @Test fun `custom bounds are 5 s to 99 59`() {
        assertNull(Format.parseCustom("4"))
        assertEquals(5_000L, Format.parseCustom("5"))
        assertEquals(5_999_000L, Format.parseCustom("99:59"))
        assertNull(Format.parseCustom("100:00"))
        assertNull(Format.parseCustom("6000"))
    }
}
