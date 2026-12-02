package io.github.aedev.flow.adminbridge

import org.junit.Assert.assertEquals
import org.junit.Test

class RemoteConfigRuntimePolicyTest {
    private val local = listOf("Home", "Shorts", "Music", "Subscriptions", "Library", "Search", "Explore", "Downloads")

    @Test fun remoteNavigationFiltersTabsAndKeepsMandatoryTabs() {
        assertEquals(listOf("Home", "Subscriptions", "Library"), RemoteConfigRuntimePolicy.visibleTabs(local, listOf("Home", "Subscriptions", "Library"), emptyMap()))
    }
    @Test fun featureFlagsDisableOnlyTheirMappedNavigationFeatures() {
        val result = RemoteConfigRuntimePolicy.visibleTabs(local, emptyList(), mapOf("shorts" to false, "music" to false, "downloads" to false, "explore" to false))
        assertEquals(listOf("Home", "Subscriptions", "Library", "Search"), result)
    }
    @Test fun mandatoryTabsAreRestoredEvenIfMalformedRemotePolicyOmitsThem() {
        assertEquals(setOf("Home", "Subscriptions", "Library"), RemoteConfigRuntimePolicy.visibleTabs(local, listOf("Home"), emptyMap()).toSet())
    }
    @Test fun newPlayerFlagIsAvailableToRuntimeConsumers() {
        assertEquals(false, RemoteConfigRuntimePolicy.featureEnabled("newPlayer", mapOf("newPlayer" to false)))
        assertEquals(true, RemoteConfigRuntimePolicy.featureEnabled("newPlayer", emptyMap()))
    }
}
