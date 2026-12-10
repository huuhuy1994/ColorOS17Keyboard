package com.example.coloros17ime.core.engine

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Decodes continuous glide/swipe paths across QWERTY key centers into ranked
 * Vietnamese & English word candidates.
 */
object GlideTypingDecoder {

    data class Point2D(val x: Float, val y: Float)

    /**
     * @param visitedKeys Deduplicated sequence of letter keys the finger passed over (in order)
     * @param pathPoints Raw or sampled gesture points in keyboard-view coordinates
     * @param keyCenters Map of lowercase single-letter key ('a'..'z') -> center Point2D
     * @param candidatesPlainToWord Map of accent-free word -> display word(s)
     * @param keyUnitWidth Approximate width of a single key (for normalized distance scoring)
     */
    fun decode(
        visitedKeys: List<Char>,
        pathPoints: List<Point2D>,
        keyCenters: Map<Char, Point2D>,
        candidatesPlainToWord: Map<String, List<String>>,
        keyUnitWidth: Float,
        limit: Int = 3
    ): List<String> {
        if (visitedKeys.size < 2 || pathPoints.size < 2 || keyUnitWidth <= 0f) return emptyList()

        // Guard against short accidental 2-key thumb slips (e.g. j->u decoding as "iu")
        var totalPathLen = 0f
        for (i in 1 until pathPoints.size) {
            totalPathLen += hypot(pathPoints[i].x - pathPoints[i - 1].x, pathPoints[i].y - pathPoints[i - 1].y)
        }
        if (visitedKeys.size < 3 && totalPathLen < keyUnitWidth * 1.65f) return emptyList()

        val startKey = visitedKeys.first().lowercaseChar()
        val endKey = visitedKeys.last().lowercaseChar()
        val startNeighbors = neighborsOf(startKey)
        val endNeighbors = neighborsOf(endKey)

        // Downsample path to at most 28 evenly spaced points for ultra-fast O(1) matching
        val sampled = resample(pathPoints, maxPoints = 28)
        val visitedSet = visitedKeys.map { it.lowercaseChar() }.toSet()

        val scored = ArrayList<Pair<String, Float>>(24)

        for ((plain, displayVariants) in candidatesPlainToWord) {
            if (plain.length < 2 || plain.length > 11) continue
            val first = plain.first()
            val last = plain.last()

            // Fast geometric pruning: start & end must be on or adjacent to start/end keys
            val startPenalty = when {
                first == startKey -> 0f
                first in startNeighbors -> 0.55f
                else -> continue
            }
            val endPenalty = when {
                last == endKey -> 0f
                last in endNeighbors -> 0.55f
                else -> continue
            }

            // Score ordered alignment of candidate letters along the sampled swipe curve
            val pathCost = computeOrderedPathCost(plain, sampled, keyCenters, keyUnitWidth)
            if (pathCost > 1.75f) continue

            // Bonus if letters in the candidate actually appeared in visitedKeys
            var hits = 0
            for (ch in plain) if (ch in visitedSet) hits++
            val hitRatio = hits.toFloat() / plain.length.toFloat()

            // Length sanity penalty vs visited key count
            val lenDiff = abs(plain.length - visitedKeys.size).toFloat() * 0.08f
            val totalScore = startPenalty + endPenalty + pathCost + lenDiff - (hitRatio * 0.45f)

            for (variant in displayVariants.take(2)) {
                scored.add(variant to totalScore)
            }
        }

        return scored
            .sortedBy { it.second }
            .map { it.first }
            .distinct()
            .take(limit)
    }

    private fun computeOrderedPathCost(
        plain: String,
        sampled: List<Point2D>,
        keyCenters: Map<Char, Point2D>,
        unitW: Float
    ): Float {
        var cursor = 0
        var totalDist = 0f
        val n = sampled.size

        for (idx in plain.indices) {
            val ch = plain[idx]
            val center = keyCenters[ch] ?: return 99f
            var bestIdx = cursor
            var bestDist = Float.MAX_VALUE

            // Look ahead along the gesture trajectory to preserve character ordering
            val maxLook = (n - 1).coerceAtLeast(cursor)
            for (p in cursor..maxLook) {
                val pt = sampled[p]
                val d = hypot(pt.x - center.x, pt.y - center.y) / unitW
                if (d < bestDist) {
                    bestDist = d
                    bestIdx = p
                }
            }
            totalDist += bestDist
            cursor = bestIdx
        }
        return totalDist / plain.length.toFloat()
    }

    private fun resample(points: List<Point2D>, maxPoints: Int): List<Point2D> {
        if (points.size <= maxPoints) return points
        val out = ArrayList<Point2D>(maxPoints)
        val step = (points.size - 1).toFloat() / (maxPoints - 1).toFloat()
        for (i in 0 until maxPoints) {
            val idx = (i * step).toInt().coerceIn(0, points.lastIndex)
            out.add(points[idx])
        }
        return out
    }

    private fun neighborsOf(c: Char): Set<Char> = when (c) {
        'q' -> setOf('w', 'a')
        'w' -> setOf('q', 'e', 'a', 's')
        'e' -> setOf('w', 'r', 's', 'd')
        'r' -> setOf('e', 't', 'd', 'f')
        't' -> setOf('r', 'y', 'f', 'g')
        'y' -> setOf('t', 'u', 'g', 'h')
        'u' -> setOf('y', 'i', 'h', 'j')
        'i' -> setOf('u', 'o', 'j', 'k')
        'o' -> setOf('i', 'p', 'k', 'l')
        'p' -> setOf('o', 'l')
        'a' -> setOf('q', 'w', 's', 'z')
        's' -> setOf('a', 'w', 'e', 'd', 'z', 'x')
        'd' -> setOf('s', 'e', 'r', 'f', 'x', 'c')
        'f' -> setOf('d', 'r', 't', 'g', 'c', 'v')
        'g' -> setOf('f', 't', 'y', 'h', 'v', 'b')
        'h' -> setOf('g', 'y', 'u', 'j', 'b', 'n')
        'j' -> setOf('h', 'u', 'i', 'k', 'n', 'm')
        'k' -> setOf('j', 'i', 'o', 'l', 'm')
        'l' -> setOf('k', 'o', 'p')
        'z' -> setOf('a', 's', 'x')
        'x' -> setOf('z', 's', 'd', 'c')
        'c' -> setOf('x', 'd', 'f', 'v')
        'v' -> setOf('c', 'f', 'g', 'b')
        'b' -> setOf('v', 'g', 'h', 'n')
        'n' -> setOf('b', 'h', 'j', 'm')
        'm' -> setOf('n', 'j', 'k')
        else -> emptySet()
    }
}
