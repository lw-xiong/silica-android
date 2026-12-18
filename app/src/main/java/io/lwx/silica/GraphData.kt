package io.lwx.silica

import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class GraphNode(val path: String, val title: String, val degree: Int)
data class GraphEdge(val a: Int, val b: Int)
data class Graph(val nodes: List<GraphNode>, val edges: List<GraphEdge>)

/** Builds the link graph from the vault: wikilinks and .md links resolved to notes. */
object GraphData {
    fun build(vault: File): Graph {
        val notes = NoteStore.listNotes(vault)
        val index = HashMap<String, Int>()
        for ((i, n) in notes.withIndex()) index[n.path] = i
        val edgeSet = LinkedHashSet<Long>()
        val degree = IntArray(notes.size)
        for ((i, n) in notes.withIndex()) {
            val text = runCatching { NoteStore.read(vault, n.path) }.getOrDefault("")
            for (target in Markdown.linkTargets(text)) {
                val hit = NoteStore.resolve(target, notes) ?: continue
                val j = index[hit.path] ?: continue
                if (i == j) continue
                val lo = min(i, j)
                val hi = max(i, j)
                val key = (lo.toLong() shl 32) or hi.toLong()
                if (edgeSet.add(key)) {
                    degree[lo]++
                    degree[hi]++
                }
            }
        }
        val nodes = notes.mapIndexed { i, n -> GraphNode(n.path, n.title, degree[i]) }
        val edges = edgeSet.map { k ->
            GraphEdge((k shr 32).toInt(), (k and 0xffffffffL).toInt())
        }
        return Graph(nodes, edges)
    }
}

/**
 * Force-directed simulation mirroring Silica's desktop graph
 * (crates/silica/src/graph/layout.rs): golden-angle spiral seed, repulsion
 * (repel * 1500 / d^2), edge attraction toward link_distance, weak centering,
 * velocity decay (0.6), alpha decay (0.025, min 0.003), speed cap 40.
 * [step] advances one tick so a view can animate the settle frame by frame;
 * [run] runs it to rest (tests, screenshots). Pinned nodes (a finger dragging)
 * follow the pointer and still push/pull their neighbours.
 */
class GraphLayout(n: Int, edges: List<GraphEdge>) {
    val x = FloatArray(n)
    val y = FloatArray(n)
    private val vx = FloatArray(n)
    private val vy = FloatArray(n)
    private val pinned = BooleanArray(n)
    private val edges = edges

    private val center = 0.5f
    private val repel = 10.0f
    private val link = 1.0f
    private val linkDistance = 250.0f
    private var alpha = 1.0f

    companion object {
        const val ALPHA_MIN = 0.003f
        const val ALPHA_DECAY = 0.025f
        const val VELOCITY_DECAY = 0.6f
        const val HEAT_ANIMATE = 0.3f
    }

    init {
        for (i in 0 until n) {
            val angle = i * 2.399963f
            val radius = 12.0f * sqrt(i.toFloat())
            x[i] = radius * cos(angle)
            y[i] = radius * sin(angle)
        }
    }

    fun isSettled(): Boolean = alpha < ALPHA_MIN

    /** Restart the layout animation like Obsidian's "Restart layout". */
    fun reheat(to: Float = HEAT_ANIMATE) {
        alpha = max(alpha, to)
    }

    fun alpha(): Float = alpha

    /** Pin node [i] where the finger holds it; unpin with [release]. */
    fun moveNode(i: Int, nx: Float, ny: Float) {
        if (i !in x.indices) return
        x[i] = nx
        y[i] = ny
        vx[i] = 0f
        vy[i] = 0f
        pinned[i] = true
        reheat()
    }

    fun release(i: Int) {
        if (i !in pinned.indices) return
        pinned[i] = false
        reheat(0.25f)
    }

    fun isPinned(i: Int): Boolean = i in pinned.indices && pinned[i]

    /** One physics tick. Returns true while the layout is still moving. */
    fun step(): Boolean {
        val n = x.size
        if (n == 0) return false
        if (alpha < ALPHA_MIN) return false
        val fx = FloatArray(n)
        val fy = FloatArray(n)
        // Repulsion.
        for (i in 0 until n) {
            for (j in i + 1 until n) {
                var dx = x[j] - x[i]
                var dy = y[j] - y[i]
                var d2 = dx * dx + dy * dy
                if (d2 < 1.0f) {
                    dx = 0.01f * (i + 1)
                    dy = 0.01f * (j + 1)
                    d2 = dx * dx + dy * dy
                }
                val d = sqrt(d2)
                val f = repel * 1500.0f / d2
                val ux = dx / d
                val uy = dy / d
                fx[i] -= ux * f
                fy[i] -= uy * f
                fx[j] += ux * f
                fy[j] += uy * f
            }
        }
        // Edge attraction.
        for (e in edges) {
            val a = e.a
            val b = e.b
            if (a == b || a >= n || b >= n) continue
            val dx = x[b] - x[a]
            val dy = y[b] - y[a]
            val dist = max(sqrt(dx * dx + dy * dy), 1.0f)
            val pull = (dist - linkDistance) / dist * link * 0.05f
            fx[a] += dx * pull
            fy[a] += dy * pull
            fx[b] -= dx * pull
            fy[b] -= dy * pull
        }
        // Centering.
        for (i in 0 until n) {
            fx[i] -= x[i] * center * 0.002f
            fy[i] -= y[i] * center * 0.002f
        }
        // Integrate (pinned nodes stay put).
        for (i in 0 until n) {
            if (pinned[i]) continue
            vx[i] = (vx[i] + fx[i] * alpha) * VELOCITY_DECAY
            vy[i] = (vy[i] + fy[i] * alpha) * VELOCITY_DECAY
            val speed = sqrt(vx[i] * vx[i] + vy[i] * vy[i])
            if (speed > 40.0f) {
                vx[i] *= 40.0f / speed
                vy[i] *= 40.0f / speed
            }
            x[i] += vx[i]
            y[i] += vy[i]
        }
        alpha += (0f - alpha) * ALPHA_DECAY
        return alpha >= ALPHA_MIN
    }

    /** Runs the simulation to rest in one call (headless tests, snapshots). */
    fun run(maxSteps: Int = 400) {
        var steps = 0
        while (steps < maxSteps && !isSettled()) {
            step()
            steps++
        }
    }

    fun bounds(): FloatArray {
        if (x.isEmpty()) return floatArrayOf(0f, 0f, 0f, 0f)
        var minX = x[0]; var minY = y[0]; var maxX = x[0]; var maxY = y[0]
        for (i in x.indices) {
            minX = min(minX, x[i]); maxX = max(maxX, x[i])
            minY = min(minY, y[i]); maxY = max(maxY, y[i])
        }
        if (abs(maxX - minX) < 1f) { minX -= 1f; maxX += 1f }
        if (abs(maxY - minY) < 1f) { minY -= 1f; maxY += 1f }
        return floatArrayOf(minX, minY, maxX, maxY)
    }
}
