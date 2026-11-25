package io.github.artcar12.gymtimer.timer

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Port of the PWA's `purity.test.ts`: the timer core imports nothing from Android. */
class PurityTest {
    @Test fun `timer package has no Android imports`() {
        val dir = File("src/main/java/io/github/artcar12/gymtimer/timer")
        val files = dir.listFiles { f -> f.extension == "kt" }.orEmpty()
        assertTrue("no sources found in ${dir.absolutePath}", files.isNotEmpty())
        for (f in files) {
            val bad = f.readLines().filter { it.startsWith("import android") || it.startsWith("import androidx") }
            assertTrue("${f.name} imports $bad", bad.isEmpty())
        }
    }
}
