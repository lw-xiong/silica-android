package io.lwx.silica.bench

import io.lwx.silica.Backlink
import io.lwx.silica.Graph
import io.lwx.silica.GraphData
import io.lwx.silica.Note
import io.lwx.silica.NoteStore
import io.lwx.silica.SearchHit
import org.openjdk.jmh.annotations.Benchmark
import org.openjdk.jmh.annotations.Scope
import org.openjdk.jmh.annotations.Setup
import org.openjdk.jmh.annotations.State
import org.openjdk.jmh.annotations.TearDown
import java.io.File
import java.nio.file.Files

/** Vault-wide features over a 300-note vault on disk. */
@State(Scope.Benchmark)
open class VaultBenchmark {
    private lateinit var vault: File
    private lateinit var notes: List<Note>
    private lateinit var target: Note

    @Setup
    fun setup() {
        vault = Files.createTempDirectory("silica-bench-vault").toFile()
        Fixtures.writeVault(vault, NOTES, SECTIONS)
        notes = NoteStore.listNotes(vault)
        check(notes.size == NOTES) { "expected $NOTES notes, found ${notes.size}" }
        target = notes.first { it.title == Fixtures.title(1) }
    }

    @TearDown
    fun tearDown() {
        vault.deleteRecursively()
    }

    /** Graph tab: list notes, read each one and resolve its links. */
    @Benchmark
    fun graphBuild(): Graph = GraphData.build(vault)

    /** Search tab: case-insensitive full-text search over every note. */
    @Benchmark
    fun fullTextSearch(): List<SearchHit> = NoteStore.search(vault, notes, "needle", limit = Int.MAX_VALUE)

    /** Backlinks panel of one note. */
    @Benchmark
    fun backlinks(): List<Backlink> = NoteStore.backlinksWithContext(vault, notes, target)

    /** Quick switcher: fuzzy title match on each keystroke. */
    @Benchmark
    fun quickSwitcher(): List<Note> = NoteStore.fuzzySearch(notes, "nt 12")

    companion object {
        const val NOTES = 300
        const val SECTIONS = 8
    }
}
