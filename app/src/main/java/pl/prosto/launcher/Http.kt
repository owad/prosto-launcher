package pl.prosto.launcher

import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Proste HTTPS bez bibliotek. Tylko poza wątkiem UI. */
object Http {
    private fun open(url: String, timeoutMs: Int): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = timeoutMs
        connection.readTimeout = timeoutMs
        connection.instanceFollowRedirects = true // GitHub przekierowuje pobieranie wydań na swój CDN
        connection.setRequestProperty("User-Agent", "Prosto-Launcher")
        return connection
    }

    fun get(url: String): String {
        val connection = open(url, 10_000)
        try {
            if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    /** Pobiera plik do [target] (przez plik tymczasowy) i zwraca jego SHA-256 (hex, małe litery). */
    fun download(url: String, target: File): String {
        val connection = open(url, 30_000)
        val partial = File(target.path + ".part")
        try {
            if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
            val digest = MessageDigest.getInstance("SHA-256")
            connection.inputStream.use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (Thread.currentThread().isInterrupted) throw InterruptedIOException("przerwano")
                        val n = input.read(buffer)
                        if (n < 0) break
                        digest.update(buffer, 0, n)
                        output.write(buffer, 0, n)
                    }
                }
            }
            if (target.exists()) target.delete()
            if (!partial.renameTo(target)) throw IOException("nie da się zapisać pliku")
            return hex(digest.digest())
        } finally {
            connection.disconnect()
            partial.delete()
        }
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return hex(digest.digest())
    }

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
}
