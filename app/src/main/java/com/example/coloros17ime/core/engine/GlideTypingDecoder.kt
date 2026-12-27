package com.example.coloros17ime.core.engine

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Decodes continuous glide/swipe paths across QWERTY key centers into ranked
 * Vietnamese & English word candidates (v18.0).
 *
 * Every candidate is drawn as an ideal polyline through its key centers. The finger path and the
 * polyline are both resampled to the same number of evenly spaced points and compared point by point,
 * so "nguoi" no longer matches "ngoi" just because the same keys were crossed. Word frequency and
 * the previous word break the remaining ties.
 */
object GlideTypingDecoder {

    data class Point2D(val x: Float, val y: Float)

    private const val SAMPLES = 32

    /**
     * @param visitedKeys Deduplicated sequence of letter keys the finger passed over (in order)
     * @param pathPoints Raw or sampled gesture points in keyboard-view coordinates
     * @param keyCenters Map of lowercase single-letter key ('a'..'z') -> center Point2D
     * @param candidatesPlainToWord Map of accent-free word -> display word(s), most likely first
     * @param keyUnitWidth Approximate width of a single key (for normalized distance scoring)
     * @param frequencyOf log10 frequency per billion words, 0 when unknown
     * @param contextWords lowercase words that usually follow the previous word
     */
    fun decode(
        visitedKeys: List<Char>,
        pathPoints: List<Point2D>,
        keyCenters: Map<Char, Point2D>,
        candidatesPlainToWord: Map<String, List<String>>,
        keyUnitWidth: Float,
        limit: Int = 3,
        frequencyOf: (String) -> Float = { 0f },
        contextWords: Set<String> = emptySet()
    ): List<String> {
        if (visitedKeys.size < 2 || pathPoints.size < 2 || keyUnitWidth <= 0f) return emptyList()

        val pathLen = lengthOf(pathPoints)
        // Guard against short accidental 2-key thumb slips (e.g. j->u decoding as "iu")
        if (visitedKeys.size < 3 && pathLen < keyUnitWidth * 1.65f) return emptyList()

        val gesture = resampleEvenly(pathPoints, pathLen)
        val start = pathPoints.first()
        val end = pathPoints.last()
        val scratch = FloatArray(SAMPLES * 2)
        val scored = ArrayList<Pair<String, Float>>(48)

        for ((plain, displayVariants) in candidatesPlainToWord) {
            if (plain.length < 2 || plain.length > 14) continue
            val first = keyCenters[plain.first()] ?: continue
            val last = keyCenters[plain.last()] ?: continue
            val startDist = hypot(start.x - first.x, start.y - first.y) / keyUnitWidth
            if (startDist > 1.3f) continue
            val endDist = hypot(end.x - last.x, end.y - last.y) / keyUnitWidth
            if (endDist > 1.3f) continue

            val template = templateOf(plain, keyCenters) ?: continue
            val templateLen = lengthOf(template)
            if (templateLen <= 0f) continue
            if (abs(templateLen - pathLen) > maxOf(keyUnitWidth * 1.8f, pathLen * 0.4f)) continue

            sampleInto(template, templateLen, scratch)
            var sum = 0f
            for (i in 0 until SAMPLES) {
                sum += hypot(gesture[i * 2] - scratch[i * 2], gesture[i * 2 + 1] - scratch[i * 2 + 1])
            }
            val shapeCost = sum / SAMPLES / keyUnitWidth
            if (shapeCost > 1.05f) continue

            val geometry = shapeCost * 1.6f + (startDist + endDist) * 0.22f
            for (variant in displayVariants) {
                val prior = frequencyOf(variant) * 0.085f + if (variant.lowercase() in contextWords) 0.35f else 0f
                scored.add(variant to geometry - prior)
            }
        }

        return scored
            .sortedBy { it.second }
            .map { it.first }
            .distinct()
            .take(limit)
    }

    private fun templateOf(plain: String, keyCenters: Map<Char, Point2D>): List<Point2D>? {
        val out = ArrayList<Point2D>(plain.length)
        var prev = '\u0000'
        for (ch in plain) {
            if (ch != prev) out.add(keyCenters[ch] ?: return null)
            prev = ch
        }
        return out
    }

    private fun lengthOf(points: List<Point2D>): Float {
        var total = 0f
        for (i in 1 until points.size) total += hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
        return total
    }

    private fun resampleEvenly(points: List<Point2D>, total: Float): FloatArray =
        FloatArray(SAMPLES * 2).also { sampleInto(points, total, it) }

    /** Writes SAMPLES evenly spaced points of the polyline as x0,y0,x1,y1,... */
    private fun sampleInto(points: List<Point2D>, total: Float, out: FloatArray) {
        val step = total / (SAMPLES - 1)
        var seg = 1
        var segStart = 0f
        var segLen = if (points.size > 1) hypot(points[1].x - points[0].x, points[1].y - points[0].y) else 0f
        for (i in 0 until SAMPLES) {
            val target = step * i
            while (seg < points.size - 1 && target > segStart + segLen) {
                segStart += segLen
                seg++
                segLen = hypot(points[seg].x - points[seg - 1].x, points[seg].y - points[seg - 1].y)
            }
            if (points.size < 2) {
                out[i * 2] = points[0].x
                out[i * 2 + 1] = points[0].y
                continue
            }
            val t = if (segLen > 0f) ((target - segStart) / segLen).coerceIn(0f, 1f) else 0f
            out[i * 2] = points[seg - 1].x + (points[seg].x - points[seg - 1].x) * t
            out[i * 2 + 1] = points[seg - 1].y + (points[seg].y - points[seg - 1].y) * t
        }
    }
}
