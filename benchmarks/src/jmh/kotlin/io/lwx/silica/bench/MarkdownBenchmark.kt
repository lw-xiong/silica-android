package io.lwx.silica.bench

import io.lwx.silica.Markdown
import io.lwx.silica.ParsedDoc
import io.lwx.silica.SynSpan
import io.lwx.silica.Syntax
import org.openjdk.jmh.annotations.Benchmark
import org.openjdk.jmh.annotations.Scope
import org.openjdk.jmh.annotations.Setup
import org.openjdk.jmh.annotations.State

/**
 * The parser and highlighter on one long note (~1,500 lines): the reading
 * view parses on every note open, and the live-preview editor recomputes
 * syntax spans on every edit.
 */
@State(Scope.Benchmark)
open class MarkdownBenchmark {
    private lateinit var note: String

    @Setup
    fun setup() {
        note = Fixtures.note(0, 500, 50)
    }

    @Benchmark
    fun parse(): ParsedDoc = Markdown.parse(note)

    @Benchmark
    fun linkTargets(): List<String> = Markdown.linkTargets(note)

    @Benchmark
    fun syntaxSpans(): List<SynSpan> = Syntax.spans(note)
}
