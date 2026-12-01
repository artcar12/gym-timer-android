package io.github.artcar12.gymtimer.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepingAppsCardTest {
    @Test
    fun showsOnSamsungWhenRestrictedAndNotDismissed() {
        assertTrue(shouldShowSleepingAppsCard("samsung", unrestricted = false, dismissed = false))
        assertTrue(shouldShowSleepingAppsCard("SAMSUNG", unrestricted = false, dismissed = false))
    }

    @Test
    fun hiddenOnOtherManufacturers() {
        assertFalse(shouldShowSleepingAppsCard("Google", unrestricted = false, dismissed = false))
    }

    @Test
    fun hiddenWhenUnrestrictedOrDismissed() {
        assertFalse(shouldShowSleepingAppsCard("samsung", unrestricted = true, dismissed = false))
        assertFalse(shouldShowSleepingAppsCard("samsung", unrestricted = false, dismissed = true))
    }
}
