package io.lwx.silica

import org.json.JSONObject

/**
 * JSON Canvas 1.0 document (the `.canvas` format Obsidian and desktop Silica share):
 * nodes (text / file / link / group) with world-space rectangles and edges with side
 * endpoints. Pure Kotlin so parsing is JVM-tested.
 */
data class CanvasNode(
    val id: String,
    val type: String,
    val text: String = "",
    val file: String = "",
    val url: String = "",
    val label: String = "",
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val color: String = "",
)

data class CanvasEdge(
    val from: String,
    val to: String,
    val fromSide: String = "",
    val toSide: String = "",
    val fromEnd: String = "none",
    val toEnd: String = "none",
    val label: String = "",
    val color: String = "",
)

data class CanvasDoc(val nodes: List<CanvasNode>, val edges: List<CanvasEdge>) {
    fun bounds(): FloatArray {
        if (nodes.isEmpty()) return floatArrayOf(-200f, -150f, 200f, 150f)
        var l = Float.MAX_VALUE
        var t = Float.MAX_VALUE
        var r = -Float.MAX_VALUE
        var b = -Float.MAX_VALUE
        for (n in nodes) {
            l = minOf(l, n.x)
            t = minOf(t, n.y)
            r = maxOf(r, n.x + n.w)
            b = maxOf(b, n.y + n.h)
        }
        return floatArrayOf(l, t, r, b)
    }

    companion object {
        /** Obsidian's canvas preset colours: "1".."6" red, orange, yellow, green, cyan, purple. */
        fun preset(color: String): Int? = when (color) {
            "1" -> 0xFFFB464C.toInt()
            "2" -> 0xFFE9973F.toInt()
            "3" -> 0xFFE0DE71.toInt()
            "4" -> 0xFF44CF6E.toInt()
            "5" -> 0xFF53DFDD.toInt()
            "6" -> 0xFFA882FF.toInt()
            else -> if (color.startsWith("#") && (color.length == 7 || color.length == 9)) {
                runCatching { android.graphics.Color.parseColor(color) }.getOrNull()
            } else null
        }

        fun parse(json: String): CanvasDoc? = runCatching {
            val o = JSONObject(json)
            val nodes = ArrayList<CanvasNode>()
            val na = o.optJSONArray("nodes")
            if (na != null) {
                for (i in 0 until na.length()) {
                    val n = na.optJSONObject(i) ?: continue
                    val id = n.optString("id")
                    val type = n.optString("type")
                    if (id.isEmpty() || type.isEmpty()) continue
                    nodes.add(
                        CanvasNode(
                            id = id,
                            type = type,
                            text = n.optString("text"),
                            file = n.optString("file"),
                            url = n.optString("url"),
                            label = n.optString("label"),
                            x = n.optDouble("x", 0.0).toFloat(),
                            y = n.optDouble("y", 0.0).toFloat(),
                            w = n.optDouble("width", 250.0).toFloat(),
                            h = n.optDouble("height", 60.0).toFloat(),
                            color = n.optString("color"),
                        ),
                    )
                }
            }
            val edges = ArrayList<CanvasEdge>()
            val ea = o.optJSONArray("edges")
            if (ea != null) {
                for (i in 0 until ea.length()) {
                    val e = ea.optJSONObject(i) ?: continue
                    val from = e.optString("fromNode")
                    val to = e.optString("toNode")
                    if (from.isEmpty() || to.isEmpty()) continue
                    edges.add(
                        CanvasEdge(
                            from = from,
                            to = to,
                            fromSide = e.optString("fromSide"),
                            toSide = e.optString("toSide"),
                            fromEnd = e.optString("fromEnd", "none"),
                            toEnd = e.optString("toEnd", "none"),
                            label = e.optString("label"),
                            color = e.optString("color"),
                        ),
                    )
                }
            }
            CanvasDoc(nodes, edges)
        }.getOrNull()
    }
}
