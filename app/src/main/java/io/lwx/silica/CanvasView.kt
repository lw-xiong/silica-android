package io.lwx.silica

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.max
import kotlin.math.min

/**
 * Read-only JSON Canvas renderer: rounded cards for text / file / link / group nodes,
 * coloured edges with optional labels, pan with one finger, pinch to zoom, tap a file
 * card to open its note. Theme-aware through [Palette].
 */
class CanvasView @JvmOverloads constructor(
    ctx: Context,
    attrs: AttributeSet? = null,
) : View(ctx, attrs) {

    var onOpenFile: ((String) -> Unit)? = null

    private var doc: CanvasDoc? = null
    private var scale = 1f
    private var tx = 0f
    private var ty = 0f
    private var fitted = false
    private val density: Float get() = resources.displayMetrics.density
    private val sp: (Float) -> Float = { it * resources.displayMetrics.scaledDensity }
    private val dp: (Float) -> Float = { it * density }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.6f)
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(13f)
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val strong = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(13f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(11f)
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val cardRect = RectF()
    private val linePath = Path()

    private val scaleDetector = ScaleGestureDetector(
        ctx,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val old = scale
                val next = (old * detector.scaleFactor).coerceIn(0.15f, 3.5f)
                val fx = detector.focusX
                val fy = detector.focusY
                tx = fx - (fx - tx) * (next / old)
                ty = fy - (fy - ty) * (next / old)
                scale = next
                invalidate()
                return true
            }
        },
    )
    private val gestures = GestureDetector(
        ctx,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                tx -= dx
                ty -= dy
                invalidate()
                return true
            }

            override fun onSingleTapUp(e: MotionEvent): Boolean {
                val wx = (e.x - tx) / scale
                val wy = (e.y - ty) / scale
                val nodes = doc?.nodes ?: return false
                for (n in nodes.asReversed()) {
                    if (wx >= n.x && wx <= n.x + n.w && wy >= n.y && wy <= n.y + n.h) {
                        if (n.type == "file" && n.file.isNotEmpty()) {
                            onOpenFile?.invoke(n.file)
                            return true
                        }
                        return true
                    }
                }
                return false
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                fit()
                invalidate()
                return true
            }
        },
    )

    fun setDoc(d: CanvasDoc) {
        doc = d
        fitted = false
        fit()
        invalidate()
    }

    private fun fit() {
        val d = doc ?: return
        if (width == 0 || height == 0) return
        val b = d.bounds()
        val bw = max(1f, b[2] - b[0])
        val bh = max(1f, b[3] - b[1])
        val pad = dp(24f)
        scale = min((width - pad * 2) / bw, (height - pad * 2) / bh).coerceIn(0.15f, 1.6f)
        tx = width / 2f - (b[0] + bw / 2f) * scale
        ty = height / 2f - (b[1] + bh / 2f) * scale
        fitted = true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!fitted) fit()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        gestures.onTouchEvent(event)
        return true
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Palette.BG)
        val d = doc ?: return
        if (d.nodes.isEmpty()) {
            body.color = Palette.MUTED
            body.textAlign = Paint.Align.CENTER
            canvas.drawText("Empty canvas", width / 2f, height / 2f, body)
            body.textAlign = Paint.Align.LEFT
            return
        }
        val byId = d.nodes.associateBy { it.id }
        canvas.save()
        canvas.translate(tx, ty)
        canvas.scale(scale, scale)

        // Edges under the cards.
        for (e in d.edges) {
            val a = byId[e.from] ?: continue
            val b = byId[e.to] ?: continue
            val p1 = anchor(a, e.fromSide)
            val p2 = anchor(b, e.toSide)
            stroke.color = CanvasDoc.preset(e.color) ?: Palette.BORDER_STRONG
            stroke.strokeWidth = dp(1.6f)
            linePath.reset()
            linePath.moveTo(p1.first, p1.second)
            val mx = (p1.first + p2.first) / 2f
            linePath.cubicTo(mx, p1.second, mx, p2.second, p2.first, p2.second)
            canvas.drawPath(linePath, stroke)
            if (e.label.isNotEmpty()) {
                val mxp = (p1.first + p2.first) / 2f
                val myp = (p1.second + p2.second) / 2f
                small.color = Palette.MUTED
                small.textAlign = Paint.Align.CENTER
                val tw = small.measureText(e.label)
                fill.color = Palette.SURFACE
                cardRect.set(mxp - tw / 2 - dp(5f), myp - sp(8f), mxp + tw / 2 + dp(5f), myp + sp(8f))
                canvas.drawRoundRect(cardRect, dp(6f), dp(6f), fill)
                canvas.drawText(e.label, mxp, myp + sp(4f), small)
                small.textAlign = Paint.Align.LEFT
            }
        }

        // Cards on top.
        for (n in d.nodes) {
            val accent = CanvasDoc.preset(n.color)
            cardRect.set(n.x, n.y, n.x + n.w, n.y + n.h)
            val radius = dp(8f)
            if (n.type == "group") {
                fill.color = accent?.let { withAlpha(it, 0x1F) } ?: 0
                if (fill.color != 0) canvas.drawRoundRect(cardRect, radius, radius, fill)
                stroke.color = accent ?: Palette.BORDER_STRONG
                canvas.drawRoundRect(cardRect, radius, radius, stroke)
                if (n.label.isNotEmpty()) {
                    strong.color = Palette.MUTED
                    canvas.drawText(ellipsize(n.label, n.w - dp(16f), strong), n.x + dp(8f), n.y + sp(16f), strong)
                }
                continue
            }
            fill.color = Palette.SURFACE
            canvas.drawRoundRect(cardRect, radius, radius, fill)
            stroke.color = accent ?: Palette.BORDER_STRONG
            canvas.drawRoundRect(cardRect, radius, radius, stroke)

            val pad = dp(10f)
            val innerW = max(10f, n.w - pad * 2)
            when (n.type) {
                "file" -> {
                    val name = n.file.substringAfterLast('/').removeSuffix(".md")
                    strong.color = Palette.FG
                    canvas.drawText(ellipsize(name, innerW, strong), n.x + pad, n.y + pad + sp(12f), strong)
                    small.color = Palette.FAINT
                    val ext = n.file.substringAfterLast('/').substringAfterLast('.', "note")
                    canvas.drawText(ext.lowercase(), n.x + pad, n.y + pad + sp(28f), small)
                }
                "link" -> {
                    small.color = Palette.ACCENT
                    canvas.drawText(ellipsize(n.url, innerW, small), n.x + pad, n.y + pad + sp(12f), small)
                }
                else -> {
                    body.color = Palette.FG
                    var y = n.y + pad + sp(12f)
                    val bottom = n.y + n.h - pad / 2
                    for (line in wrap(n.text, innerW, body)) {
                        if (y > bottom) break
                        canvas.drawText(line, n.x + pad, y, body)
                        y += sp(17f)
                    }
                }
            }
        }
        canvas.restore()
    }

    private fun anchor(n: CanvasNode, side: String): Pair<Float, Float> = when (side.lowercase()) {
        "top" -> (n.x + n.w / 2f) to n.y
        "bottom" -> (n.x + n.w / 2f) to (n.y + n.h)
        "left" -> n.x to (n.y + n.h / 2f)
        "right" -> (n.x + n.w) to (n.y + n.h / 2f)
        else -> (n.x + n.w / 2f) to (n.y + n.h / 2f)
    }

    private fun ellipsize(s: String, maxW: Float, paint: Paint): String {
        if (paint.measureText(s) <= maxW) return s
        var out = s
        while (out.length > 1 && paint.measureText("$out…") > maxW) out = out.dropLast(1)
        return "$out…"
    }

    private fun wrap(text: String, maxW: Float, paint: Paint): List<String> {
        val out = ArrayList<String>()
        for (para in text.split('\n')) {
            var line = ""
            for (word in para.split(' ')) {
                if (word.isEmpty()) continue
                val cand = if (line.isEmpty()) word else "$line $word"
                if (paint.measureText(cand) <= maxW) {
                    line = cand
                } else {
                    if (line.isNotEmpty()) out.add(line)
                    line = word
                }
            }
            out.add(line)
        }
        return out
    }

    private fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)
}
