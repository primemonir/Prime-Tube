package io.github.aedev.flow.adminbridge

/** Pure policy helpers shared by the Compose shell and JVM tests. */
object RemoteConfigRuntimePolicy {
    private val mandatoryTabs = setOf("Subscriptions", "Library")
    fun visibleTabs(localTabs: List<String>, remoteTabs: List<String>, flags: Map<String, Boolean>): List<String> {
        val candidates = if (remoteTabs.isEmpty()) localTabs else localTabs.filter { it in remoteTabs }
        val visible = candidates.filter { tab ->
            when (tab) {
                "Shorts" -> featureEnabled("shorts", flags)
                "Music" -> featureEnabled("music", flags)
                "Downloads" -> featureEnabled("downloads", flags)
                "Explore" -> featureEnabled("explore", flags)
                else -> true
            }
        }.toMutableList()
        mandatoryTabs.forEach { if (it !in visible) visible.add(it) }
        return visible.distinct().sortedBy { name ->
            val remoteIndex = remoteTabs.indexOf(name)
            if (remoteIndex >= 0) remoteIndex else 100 + listOf("Home", "Shorts", "Music", "Subscriptions", "Library", "Search", "Explore", "Downloads").indexOf(name).coerceAtLeast(0)
        }
    }
    fun featureEnabled(name: String, flags: Map<String, Boolean>): Boolean = flags[name] ?: true
}
