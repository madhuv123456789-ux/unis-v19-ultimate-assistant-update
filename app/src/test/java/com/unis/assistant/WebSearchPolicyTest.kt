package com.unis.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSearchPolicyTest {
    @Test fun disabledSettingSuppressesExplicitAndLiveSearch() {
        assertFalse(WebSearchPolicy.shouldEnableSearch(true, false, false))
        assertFalse(WebSearchPolicy.shouldEnableSearch(false, true, false))
    }

    @Test fun enabledSettingPreservesExplicitAndLiveSearchRequests() {
        assertTrue(WebSearchPolicy.shouldEnableSearch(true, false, true))
        assertTrue(WebSearchPolicy.shouldEnableSearch(false, true, true))
        assertFalse(WebSearchPolicy.shouldEnableSearch(false, false, true))
    }
}
