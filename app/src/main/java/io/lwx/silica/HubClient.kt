package io.lwx.silica

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Hub answered with a non-2xx status. Code 401 is the wrong pairing code. */
class HubException(val code: Int, message: String) : IOException(message)

data class PingInfo(val app: String, val version: Int, val vault: String)

/**
 * Client for the Silica LAN Direct hub (protocol v1).
 * Wire contract: crates/silica-lan-sync/src/lib.rs in lw-xiong/Silica.
 */
class HubClient(private val host: String, private val port: Int, private val token: String) : Transport {
    private fun open(method: String, pathAndQuery: String): HttpURLConnection =
        (URL("http://$host:$port$pathAndQuery").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 5000
            readTimeout = 30000
            instanceFollowRedirects = false
            setRequestProperty("X-Silica-Token", token)
        }

    private fun call(method: String, pathAndQuery: String, body: ByteArray? = null): Pair<Int, ByteArray> {
        val c = open(method, pathAndQuery)
        try {
            if (body != null) {
                c.doOutput = true
                c.setFixedLengthStreamingMode(body.size)
                c.outputStream.use { it.write(body) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            return code to bytes
        } finally {
            c.disconnect()
        }
    }

    private fun ok(method: String, pathAndQuery: String, body: ByteArray? = null): ByteArray {
        val (code, bytes) = call(method, pathAndQuery, body)
        if (code == 200) return bytes
        throw HubException(code, errorMessage(code, bytes))
    }

    private fun errorMessage(code: Int, bytes: ByteArray): String {
        if (code == 401) return "wrong pairing code"
        val text = runCatching { JSONObject(String(bytes)).optString("error") }.getOrNull().orEmpty()
        return if (text.isNotEmpty()) text else "hub answered HTTP $code"
    }

    fun ping(): PingInfo {
        val o = JSONObject(String(ok("GET", "/v1/ping")))
        return PingInfo(o.optString("app"), o.optInt("version"), o.optString("vault"))
    }

    override fun manifest(): List<RemoteFile> {
        val o = JSONObject(String(ok("GET", "/v1/manifest")))
        val arr = o.optJSONArray("files") ?: return emptyList()
        val out = ArrayList<RemoteFile>(arr.length())
        for (i in 0 until arr.length()) {
            val f = arr.optJSONObject(i) ?: continue
            val path = f.optString("path")
            val sha = f.optString("sha256")
            if (path.isEmpty() || sha.isEmpty()) continue
            out.add(RemoteFile(path, sha, f.optLong("size"), f.optLong("mtime")))
        }
        return out
    }

    override fun get(path: String): ByteArray? {
        val (code, bytes) = call("GET", "/v1/file?path=" + enc(path))
        return when (code) {
            200 -> bytes
            404 -> null
            else -> throw HubException(code, errorMessage(code, bytes))
        }
    }

    override fun put(path: String, bytes: ByteArray, mtimeMs: Long) {
        ok("PUT", "/v1/file?path=" + enc(path) + "&mtime=" + mtimeMs, bytes)
    }

    override fun delete(path: String) {
        val (code, bytes) = call("DELETE", "/v1/file?path=" + enc(path))
        if (code != 200 && code != 404) throw HubException(code, errorMessage(code, bytes))
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}
