package io.lwx.silica

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Obsidian/Silica-styled link graph: muted nodes sized 2.5 + sqrt(degree) * 1.2,
 * links #3F3F3F, focused node in the accent, labels in --text-normal, labels
 * fading in by zoom for larger graphs (Silica graph/view.rs).
 */
class GraphView(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private var graph: Graph? = null
    private var layout: GraphLayout? = null
    private var selected = -1
    var onNodeTap: ((GraphNode) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.BORDER_STRONG
        strokeWidth = 1f * density
        style = Paint.Style.STROKE
    }
    private val nodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.MUTED
        style = Paint.Style.FILL
    }
    private val selectedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.ACCENT
        style = Paint.Style.FILL
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.FG
        textSize = 11f * density
        textAlign = Paint.Align.CENTER
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.MUTED
        textSize = 13f * density
        textAlign = Paint.Align.CENTER
    }

    private var fit = 1f
    private var centerX = 0f
    private var centerY = 0f
    private var zoom = 1f
    private var panX = 0f
    private var panY = 0f
    private var ready = false
    private var loading = false

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val f = detector.scaleFactor.coerceIn(0.8f, 1.25f)
                val fx = detector.focusX
                val fy = detector.focusY
                val wx = (fx - width / 2f - panX) / (fit * zoom) + centerX
                val wy = (fy - height / 2f - panY) / (fit * zoom) + centerY
                zoom = (zoom * f).coerceIn(0.35f, 5f)
                panX = fx - width / 2f - (wx - centerX) * fit * zoom
                panY = fy - height / 2f - (wy - centerY) * fit * zoom
                invalidate()
                return true
            }
        },
    )

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                panX -= dx
                panY -= dy
                invalidate()
                return true
            }

            override fun onSingleTapUp(e: MotionEvent): Boolean {
                performClick()
                val idx = nodeAt(e.x, e.y)
                if (idx >= 0) {
                    selected = idx
                    invalidate()
                    graph?.nodes?.getOrNull(idx)?.let { onNodeTap?.invoke(it) }
                }
                return true
            }
        },
    )

    override fun performClick(): Boolean = super.performClick()

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        if (!scaleDetector.isInProgress) gestureDetector.onTouchEvent(event)
        return true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fitToView()
    }

    fun hasGraph(): Boolean {
        val g = graph
        return g != null && g.nodes.isNotEmpty() && layout != null
    }

    fun setGraph(g: Graph) {
        graph = g
        selected = -1
        ready = false
        layout = null
        if (g.nodes.isEmpty()) {
            loading = false
            invalidate()
            return
        }
        loading = true
        invalidate()
        val l = GraphLayout(g.nodes.size, g.edges)
        Thread {
            l.run()
            post {
                if (graph === g) {
                    layout = l
                    loading = false
                    fitToView()
                    invalidate()
                }
            }
        }.start()
    }

    private fun fitToView() {
        val l = layout ?: return
        if (width == 0 || height == 0) return
        val b = l.bounds()
        centerX = (b[0] + b[2]) / 2f
        centerY = (b[1] + b[3]) / 2f
        val bw = (b[2] - b[0]).coerceAtLeast(1f)
        val bh = (b[3] - b[1]).coerceAtLeast(1f)
        fit = min(width / bw, height / bh) * 0.76f
        zoom = 1f
        panX = 0f
        panY = 0f
        ready = true
    }

    private fun sx(wx: Float): Float = (wx - centerX) * fit * zoom + width / 2f + panX
    private fun sy(wy: Float): Float = (wy - centerY) * fit * zoom + height / 2f + panY

    /** Silica graph/view.rs: (2.5 + sqrt(degree) * 1.2) scaled to dp. */
    private fun nodeRadius(degree: Int): Float = (2.5f + sqrt(degree.toFloat()) * 1.2f) * 2.2f * density

    private fun labelThreshold(): Float {
        val n = (graph?.nodes?.size ?: 0).coerceAtLeast(1)
        return 0.4f + kotlin.math.ln(n / 300f).coerceAtLeast(0f) * 0.5f
    }

    private fun nodeAt(px: Float, py: Float): Int {
        val l = layout ?: return -1
        val nodes = graph?.nodes ?: return -1
        var best = -1
        var bestD = (26f * density) * (26f * density)
        for (i in nodes.indices) {
            val dx = px - sx(l.x[i])
            val dy = py - sy(l.y[i])
            val d2 = dx * dx + dy * dy
            if (d2 <= bestD) {
                bestD = d2
                best = i
            }
        }
        return best
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = graph
        val l = layout
        if (g == null || g.nodes.isEmpty()) {
            if (!loading) canvas.drawText(context.getString(R.string.graph_empty), width / 2f, height / 2f, hintPaint)
            return
        }
        if (l == null || !ready) {
            canvas.drawText(context.getString(R.string.graph_loading), width / 2f, height / 2f, hintPaint)
            return
        }
        for (e in g.edges) {
            canvas.drawLine(sx(l.x[e.a]), sy(l.y[e.a]), sx(l.x[e.b]), sy(l.y[e.b]), edgePaint)
        }
        val showLabels = g.nodes.size <= 60 || zoom >= labelThreshold()
        for (i in g.nodes.indices) {
            val n = g.nodes[i]
            val x = sx(l.x[i])
            val y = sy(l.y[i])
            if (x < -100 || x > width + 100 || y < -100 || y > height + 100) continue
            val r = nodeRadius(n.degree)
            canvas.drawCircle(x, y, r, if (i == selected) selectedPaint else nodePaint)
            if (showLabels || i == selected) {
                val label = if (n.title.length > 18) n.title.take(17) + "…" else n.title
                canvas.drawText(label, x, y - r - 4f * density, labelPaint)
            }
        }
    }
}
