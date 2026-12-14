package dev.pocketagent.ui

import dev.pocketagent.agent.contextCompactionThreshold
import kotlin.math.roundToInt

internal data class ContextOccupancy(val usedTokens: Int?, val limit: Int) {
    val fraction: Float? = usedTokens?.let { (it.toFloat() / limit).coerceIn(0f, 1f) }
    val percent: Int? = fraction?.let { (it * 100).roundToInt() }
    val compactAt: Int = contextCompactionThreshold(limit)
    val nearLimit: Boolean = usedTokens?.let { it >= compactAt } == true
    val remaining: Int? = usedTokens?.let { (limit - it).coerceAtLeast(0) }
}

internal fun contextOccupancy(liveTokens: Int, lastPromptTokens: Int?, limit: Int): ContextOccupancy =
    ContextOccupancy(
        usedTokens = liveTokens.takeIf { it > 0 } ?: lastPromptTokens?.takeIf { it > 0 },
        limit = limit.coerceAtLeast(1),
    )
