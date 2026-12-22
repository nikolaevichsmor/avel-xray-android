package io.github.nikolaevichsmor.avel.data

import io.github.nikolaevichsmor.avel.model.AppState
import io.github.nikolaevichsmor.avel.model.CustomRouteRule
import io.github.nikolaevichsmor.avel.model.Subscription
import io.github.nikolaevichsmor.avel.model.VlessNode

/**
 * Offline-first atomic subscription merger:
 * - Never deletes or replaces existing nodes when incoming list is empty.
 * - Preserves manual nodes (sourceSubId == null) and nodes from other subscriptions.
 * - Preserves cached ping metrics when a node ID matches across refreshes.
 */
object SubscriptionMerger {

    fun merge(state: AppState, updatedSub: Subscription, incomingNodes: List<VlessNode>): AppState {
        if (incomingNodes.isEmpty()) return state

        val prevById = state.nodes.associateBy { it.id }
        val mergedIncoming = incomingNodes.map { node ->
            val prev = prevById[node.id]
            if (prev != null) {
                node.copy(
                    lastTcpPingMs = prev.lastTcpPingMs,
                    lastRealPingMs = prev.lastRealPingMs,
                    lastTcpPingFailed = prev.lastTcpPingFailed,
                    lastRealPingFailed = prev.lastRealPingFailed,
                    lastPingSource = prev.lastPingSource,
                )
            } else {
                node
            }
        }

        val oldSubNodes = state.nodes.filter { it.sourceSubId == updatedSub.id }
        val oldNameById = oldSubNodes.associate { it.id to it.name }
        val newIdByUniqueName = mergedIncoming
            .groupBy { it.name }
            .filterValues { it.size == 1 }
            .mapValues { it.value.first().id }

        val keptOthers = state.nodes.filter { it.sourceSubId != updatedSub.id }
        val nextNodes = keptOthers + mergedIncoming
        val nextIds = nextNodes.map { it.id }.toSet()

        val subExists = state.subscriptions.any { it.id == updatedSub.id }
        val nextSubs = if (subExists) {
            state.subscriptions.map { if (it.id == updatedSub.id) updatedSub else it }
        } else {
            state.subscriptions + updatedSub
        }

        val selectedId = state.selectedNodeId
        val nextSelected = when {
            selectedId != null && selectedId in nextIds -> selectedId
            selectedId != null -> oldNameById[selectedId]?.let { newIdByUniqueName[it] } ?: nextNodes.firstOrNull()?.id
            else -> nextNodes.firstOrNull()?.id
        }

        val existingRules = state.settings.customRules
        val remappedRules = existingRules?.map { rule ->
            if (!rule.target.startsWith(CustomRouteRule.TARGET_NODE_PREFIX)) {
                rule
            } else {
                val targetId = rule.target.removePrefix(CustomRouteRule.TARGET_NODE_PREFIX)
                if (targetId in nextIds) {
                    rule
                } else {
                    val replacementId = oldNameById[targetId]?.let { newIdByUniqueName[it] }
                    if (replacementId != null) {
                        rule.copy(target = CustomRouteRule.nodeTarget(replacementId))
                    } else {
                        rule
                    }
                }
            }
        }
        val nextSettings = if (remappedRules != null && remappedRules != existingRules) {
            state.settings.copy(customRules = remappedRules)
        } else {
            state.settings
        }

        return state.copy(
            nodes = nextNodes,
            subscriptions = nextSubs,
            selectedNodeId = nextSelected,
            settings = nextSettings,
        )
    }

    fun removeSubscription(state: AppState, subId: String): AppState {
        val nextNodes = state.nodes.filter { it.sourceSubId != subId }
        val nextSubs = state.subscriptions.filter { it.id != subId }
        val nextSelected = if (nextNodes.any { it.id == state.selectedNodeId }) {
            state.selectedNodeId
        } else {
            nextNodes.firstOrNull()?.id
        }
        return state.copy(
            nodes = nextNodes,
            subscriptions = nextSubs,
            selectedNodeId = nextSelected,
        )
    }
}
