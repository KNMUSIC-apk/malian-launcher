package dev.malian.core

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object Net {
    const val USER_AGENT = "malian-launcher/0.1"
    private const val TIMEOUT_MS = 20_000

    fun open(url: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = TIMEOUT_MS
        conn.readTimeout = TIMEOUT_MS
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", USER_AGENT)
        return conn
    }

    fun readText(url: String): String {
        val conn = open(url)
        try {
            if (conn.responseCode !in 200..299) {
                throw IOException("HTTP ${conn.responseCode} khi tải $url")
            }
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    fun sha1(file: File): String {
        val digest = MessageDigest.getInstance("SHA-1")
        file.inputStream().buffered().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

/**
 * Tải [url] về [dest].
 * - Bỏ qua nếu [dest] đã có và khớp [sha1].
 * - Ghi vào file tạm rồi đổi tên, nên kết nối đứt không để lại file dở dang.
 * - Thử lại tối đa 3 lần. [onBytes] nhận số byte mới (âm nếu một lần thử bị hủy để đếm lại).
 */
internal fun downloadFile(
    url: String,
    dest: File,
    sha1: String?,
    size: Long,
    onBytes: (Long) -> Unit,
) {
    if (dest.isFile && (sha1 == null || Net.sha1(dest).equals(sha1, ignoreCase = true))) {
        onBytes(size)
        return
    }
    dest.parentFile?.mkdirs()
    val tmp = File(dest.parentFile, dest.name + ".part")
    var lastError: IOException? = null
    for (attempt in 1..3) {
        var written = 0L
        try {
            val conn = Net.open(url)
            try {
                if (conn.responseCode !in 200..299) {
                    throw IOException("HTTP ${conn.responseCode} khi tải $url")
                }
                conn.inputStream.use { input ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            written += n
                            onBytes(n.toLong())
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
            if (sha1 != null && !Net.sha1(tmp).equals(sha1, ignoreCase = true)) {
                throw IOException("Sai checksum: $url")
            }
            dest.delete()
            if (!tmp.renameTo(dest)) throw IOException("Không ghi được ${dest.name}")
            return
        } catch (e: IOException) {
            onBytes(-written)
            tmp.delete()
            lastError = e
        }
    }
    throw lastError ?: IOException("Tải thất bại: $url")
}
