package io.lwx.silica

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Obsidian/Silica-styled link graph with a live force simulation: nodes repel,
 * edges pull toward linkDistance, the viewport glides to fit as the layout
 * settles. Drag a node to pin it (neighbours react), release it and the graph
 * relaxes again; pinch zooms, one-finger pan, tap opens a note, double-tap
 * restarts the layout (Obsidian's "Restart layout").
 * Node radius 2.5 + sqrt(degree) * 1.2 (Silica graph/view.rs), muted nodes,
 * accent focus, labels fading in by zoom.
 */
class GraphView(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private var graph: Graph? = null
    private var layout: GraphLayout? = null
    private var selected = -1
    private var loading = false
    var onNodeTap: ((GraphNode) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1f * density
        style = Paint.Style.STROKE
    }
    private val nodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val selectedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 11f * density
        textAlign = Paint.Align.CENTER
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13f * density
        textAlign = Paint.Align.CENTER
    }

    // Viewport: screen = (world - center) * fit * zoom + screenCenter + pan.
    private var fit = 1f
    private var centerX = 0f
    private var centerY = 0f
    private var zoom = 1f
    private var panX = 0f
    private var panY = 0f
    private var ready = false

    // Touch state.
    private var dragIndex = -1
    private var moved = false
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var lastX = 0f
    private var lastY = 0f
    private var lastTapTime = 0L

    private var animating = false
    private val frame = object : Runnable {
        override fun run() {
            val l = layout ?: run { animating = false; return }
            var more = false
            if (!l.isSettled()) {
                l.step()
                more = true
            }
            if (dragIndex < 0 && width > 0 && height > 0) {
                val b = l.bounds()
                val cx = (b[0] + b[2]) / 2f
                val cy = (b[1] + b[3]) / 2f
                val bw = (b[2] - b[0]).coerceAtLeast(1f)
                val bh = (b[3] - b[1]).coerceAtLeast(1f)
                val fitTarget = min(width / (bw * 1.3f), height / (bh * 1.3f)).coerceAtLeast(0.001f)
                val dcx = cx - centerX
                val dcy = cy - centerY
                val dfit = fitTarget - fit
                centerX += dcx * 0.1f
                centerY += dcy * 0.1f
                fit += dfit * 0.1f
                if (abs(dcx) > 0.05f || abs(dcy) > 0.05f || abs(dfit) > 0.0005f) more = true
            }
            invalidate()
            if (more) postOnAnimation(this) else animating = false
        }
    }

    private fun wake() {
        if (!animating) {
            animating = true
            postOnAnimation(frame)
        }
    }

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                // Keep the world point under the pinch focus pinned to the fingers.
                val f = detector.scaleFactor.coerceIn(0.8f, 1.25f)
                val wx = toWorldX(detector.focusX)
                val wy = toWorldY(detector.focusY)
                zoom = (zoom * f).coerceIn(0.35f, 5f)
                panX = detector.focusX - width / 2f - (wx - centerX) * fit * zoom
                panY = detector.focusY - height / 2f - (wy - centerY) * fit * zoom
                invalidate()
                return true
            }
        },
    )

    override fun performClick(): Boolean = super.performClick()

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                lastX = event.x
                lastY = event.y
                downTime = event.eventTime
                moved = false
                dragIndex = nodeAt(event.x, event.y)
                if (dragIndex >= 0) wake()
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (dragIndex >= 0) {
                    layout?.release(dragIndex)
                    dragIndex = -1
                    wake()
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount == 1) {
                    if (hypot(event.x - downX, event.y - downY) > 8f * density) moved = true
                    if (dragIndex >= 0) {
                        layout?.moveNode(dragIndex, toWorldX(event.x), toWorldY(event.y))
                        wake()
                        invalidate()
                    } else if (moved) {
                        panX += event.x - lastX
                        panY += event.y - lastY
                        invalidate()
                    }
                }
                lastX = event.x
                lastY = event.y
            }
            MotionEvent.ACTION_UP -> {
                if (dragIndex >= 0) {
                    if (!moved && event.eventTime - downTime < 350) {
                        val idx = dragIndex
                        layout?.release(idx)
                        wake()
                        performClick()
                        selected = idx
                        invalidate()
                        graph?.nodes?.getOrNull(idx)?.let { onNodeTap?.invoke(it) }
                    } else {
                        layout?.release(dragIndex)
                        wake()
                    }
                    dragIndex = -1
                } else if (!moved && event.eventTime - downTime < 300 && event.pointerCount == 1) {
                    // Double-tap on empty space restarts the layout animation.
                    if (event.eventTime - lastTapTime < 300) {
                        restartLayout()
                        lastTapTime = 0
                    } else {
                        lastTapTime = event.eventTime
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                if (dragIndex >= 0) {
                    layout?.release(dragIndex)
                    dragIndex = -1
                    wake()
                }
            }
        }
        return true
    }

    /** Reheat the simulation and recentre the viewport — Obsidian's "Restart layout". */
    fun restartLayout() {
        val l = layout ?: return
        l.reheat()
        zoom = 1f
        panX = 0f
        panY = 0f
        wake()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (layout != null && !ready) resetCamera()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeCallbacks(frame)
        animating = false
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (layout != null && !ready) resetCamera()
        val l = layout
        if (l != null && !l.isSettled()) wake()
    }

    fun hasGraph(): Boolean {
        val g = graph
        return g != null && g.nodes.isNotEmpty() && layout != null
    }

    fun setGraph(g: Graph) {
        graph = g
        selected = -1
        ready = false
        removeCallbacks(frame)
        animating = false
        dragIndex = -1
        layout = null
        if (g.nodes.isEmpty()) {
            loading = false
            invalidate()
            return
        }
        // Seed immediately (golden-angle spiral) and let the simulation animate
        // the settle frame by frame on the main thread.
        val l = GraphLayout(g.nodes.size, g.edges)
        layout = l
        loading = false
        resetCamera()
        invalidate()
        wake()
    }

    private fun resetCamera() {
        val l = layout ?: return
        if (width == 0 || height == 0) return
        val b = l.bounds()
        centerX = (b[0] + b[2]) / 2f
        centerY = (b[1] + b[3]) / 2f
        val bw = (b[2] - b[0]).coerceAtLeast(1f)
        val bh = (b[3] - b[1]).coerceAtLeast(1f)
        fit = min(width / (bw * 1.3f), height / (bh * 1.3f)).coerceAtLeast(0.001f)
        zoom = 1f
        panX = 0f
        panY = 0f
        ready = true
    }

    private fun sx(wx: Float): Float = (wx - centerX) * fit * zoom + width / 2f + panX
    private fun sy(wy: Float): Float = (wy - centerY) * fit * zoom + height / 2f + panY
    private fun toWorldX(px: Float): Float = (px - width / 2f - panX) / (fit * zoom) + centerX
    private fun toWorldY(py: Float): Float = (py - height / 2f - panY) / (fit * zoom) + centerY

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
        var bestD = (28f * density) * (28f * density)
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
        edgePaint.color = Palette.BORDER_STRONG
        nodePaint.color = Palette.MUTED
        selectedPaint.color = Palette.ACCENT
        labelPaint.color = Palette.FG
        hintPaint.color = Palette.MUTED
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
            val r = nodeRadius(n.degree) * if (i == dragIndex) 1.25f else 1f
            canvas.drawCircle(x, y, r, if (i == selected || i == dragIndex) selectedPaint else nodePaint)
            if (showLabels || i == selected || i == dragIndex) {
                val label = if (n.title.length > 18) n.title.take(17) + "…" else n.title
                canvas.drawText(label, x, y - r - 4f * density, labelPaint)
            }
        }
    }
}
