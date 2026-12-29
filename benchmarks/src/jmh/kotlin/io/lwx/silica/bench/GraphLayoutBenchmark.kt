package io.lwx.silica.bench

import io.lwx.silica.GraphEdge
import io.lwx.silica.GraphLayout
import org.openjdk.jmh.annotations.Benchmark
import org.openjdk.jmh.annotations.Param
import org.openjdk.jmh.annotations.Scope
import org.openjdk.jmh.annotations.Setup
import org.openjdk.jmh.annotations.State

/** The graph view's force-directed layout, which is O(n²) per tick. */
@State(Scope.Benchmark)
open class GraphLayoutBenchmark {
    @Param("100", "400")
    var nodes: Int = 0

    private lateinit var edges: List<GraphEdge>
    private lateinit var live: GraphLayout

    @Setup
    fun setup() {
        edges = Fixtures.graphEdges(nodes, 3)
        live = GraphLayout(nodes, edges)
    }

    /** Opening the graph: seed and run the simulation to rest. */
    @Benchmark
    fun settle(): FloatArray {
        val layout = GraphLayout(nodes, edges)
        layout.run()
        return layout.bounds()
    }

    /** One animation frame of a layout kept warm, as while dragging a node. */
    @Benchmark
    fun frame(): Boolean {
        live.reheat()
        return live.step()
    }
}
