package io.lwx.silica.bench

import io.lwx.silica.RemoteFile
import io.lwx.silica.SyncEngine
import io.lwx.silica.SyncResult
import io.lwx.silica.SyncState
import io.lwx.silica.Transport
import io.lwx.silica.sha256Hex
import org.openjdk.jmh.annotations.Benchmark
import org.openjdk.jmh.annotations.Scope
import org.openjdk.jmh.annotations.Setup
import org.openjdk.jmh.annotations.State
import org.openjdk.jmh.annotations.TearDown
import java.io.File
import java.nio.file.Files

/**
 * Sync on pause when nothing changed, the most frequent sync: scan the vault,
 * hash every file and compare with the hub's manifest and the saved base.
 * The hub is in memory so the benchmark measures the app, not the network.
 */
@State(Scope.Benchmark)
open class SyncBenchmark {
    private lateinit var dir: File
    private lateinit var engine: SyncEngine

    private class InMemoryHub(private val files: List<RemoteFile>) : Transport {
        override fun manifest(): List<RemoteFile> = files
        override fun get(path: String): ByteArray? = error("unexpected pull of $path")
        override fun put(path: String, bytes: ByteArray, mtimeMs: Long) = error("unexpected push of $path")
        override fun delete(path: String) = error("unexpected delete of $path")
    }

    @Setup
    fun setup() {
        dir = Files.createTempDirectory("silica-bench-sync").toFile()
        val vault = File(dir, "vault")
        Fixtures.writeVault(vault, NOTES, SECTIONS)
        val manifest = (0 until NOTES).map { i ->
            val f = File(vault, Fixtures.path(i))
            RemoteFile(Fixtures.path(i), sha256Hex(f.readBytes()), f.length(), f.lastModified())
        }
        val state = SyncState(File(dir, "sync-state.json"))
        engine = SyncEngine(vault, state, InMemoryHub(manifest))
        // The first run records the base for every path; later runs are no-ops.
        engine.run()
        val second = engine.run()
        check(second.errors.isEmpty() && second.pushed.isEmpty() && second.pulled.isEmpty()) {
            "sync is not in steady state: ${second.errors}"
        }
    }

    @TearDown
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Benchmark
    fun noChanges(): SyncResult = engine.run()

    companion object {
        const val NOTES = 300
        const val SECTIONS = 8
    }
}
