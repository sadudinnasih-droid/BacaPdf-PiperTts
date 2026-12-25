package id.bacapdf.tts

import android.content.Context
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Callback progres: (state, pesan, persen 0-100 atau -1 bila belum diketahui) */
typealias Progress = (String, String?, Int) -> Unit

/**
 * Mengunduh model Piper Bahasa Indonesia dan espeak-ng-data saat pertama kali dibutuhkan.
 * File disimpan di filesDir, jadi hanya diunduh sekali (kecuali VOICE_VERSION berubah).
 */
object PiperModelManager {

    // Naikkan angka ini jika model atau data perlu diunduh ulang.
    const val VOICE_VERSION = "1"

    const val MODEL_NAME = "id_ID-news_tts-medium.onnx"
    private const val TOKENS_NAME = "tokens.txt"
    private const val HF_BASE =
        "https://huggingface.co/csukuangfj/vits-piper-id_ID-news_tts-medium/resolve/main/"
    private const val ESPEAK_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/espeak-ng-data.tar.bz2"

    fun dir(ctx: Context): File = File(ctx.filesDir, "piper/id")

    fun isReady(ctx: Context): Boolean {
        val d = dir(ctx)
        val version = File(d, "version.txt")
        return File(d, MODEL_NAME).isFile &&
            File(d, TOKENS_NAME).isFile &&
            File(d, "espeak-ng-data").isDirectory &&
            version.isFile &&
            version.readText().trim() == VOICE_VERSION
    }

    /** Mengembalikan true bila model siap dipakai. */
    @Synchronized
    fun ensureReady(ctx: Context, progress: Progress): Boolean {
        if (isReady(ctx)) return true
        val d = dir(ctx)
        return try {
            d.mkdirs()
            val files = listOf(
                Triple(HF_BASE + MODEL_NAME, File(d, MODEL_NAME), "model suara"),
                Triple(HF_BASE + TOKENS_NAME, File(d, TOKENS_NAME), "tokens"),
                Triple(ESPEAK_URL, File(d, "espeak-ng-data.tar.bz2"), "data fonetik")
            )

            // Ukuran tiap file diambil dulu agar persen keseluruhan akurat
            val sizes = files.map { sizeOf(it.first) }
            val total = if (sizes.all { it > 0 }) sizes.sum() else -1L
            var doneBefore = 0L

            files.forEachIndexed { i, f ->
                val (url, dest, label) = f
                val title = "Mengunduh $label (${i + 1}/${files.size})"
                progress("download", title, percentOf(doneBefore, total))
                fetch(url, dest) { got ->
                    progress("download", title, percentOf(doneBefore + got, total))
                }
                doneBefore += if (sizes[i] > 0) sizes[i] else 0L
            }

            progress("download", "Menyiapkan data fonetik...", 99)
            val archive = File(d, "espeak-ng-data.tar.bz2")
            File(d, "espeak-ng-data").deleteRecursively()
            extractTarBz2(archive, d)
            archive.delete()

            File(d, "version.txt").writeText(VOICE_VERSION)
            progress("download_done", "Suara Bahasa Indonesia siap.", 100)
            true
        } catch (e: Exception) {
            progress("error", "Gagal mengunduh suara Indonesia: ${e.message}", -1)
            false
        }
    }

    private fun percentOf(done: Long, total: Long): Int =
        if (total > 0) minOf(99, (done * 100 / total).toInt()) else -1

    private fun sizeOf(url: String): Long = try {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "HEAD"
            c.instanceFollowRedirects = true
            c.connectTimeout = 10_000
            c.readTimeout = 10_000
            val code = c.responseCode
            if (code in 200..299) c.contentLengthLong else -1L
        } finally {
            c.disconnect()
        }
    } catch (_: Exception) {
        -1L
    }

    /** Mengunduh satu file. onBytes dipanggil berkala dengan jumlah byte yang sudah diterima. */
    private fun fetch(url: String, dest: File, onBytes: (Long) -> Unit) {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 60_000
            conn.instanceFollowRedirects = true
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code untuk ${dest.name}")

            val tmp = File(dest.parentFile, dest.name + ".part")
            conn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastReport = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (done - lastReport >= 256 * 1024) {
                            lastReport = done
                            onBytes(done)
                        }
                    }
                    onBytes(done)
                }
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) throw IOException("Gagal menyimpan ${dest.name}")
        } finally {
            conn.disconnect()
        }
    }

    private fun extractTarBz2(archive: File, destDir: File) {
        val root = destDir.canonicalFile
        TarArchiveInputStream(
            BZip2CompressorInputStream(BufferedInputStream(archive.inputStream()))
        ).use { tar ->
            var entry = tar.nextTarEntry
            while (entry != null) {
                val out = File(root, entry.name).canonicalFile
                if (!out.path.startsWith(root.path + File.separator)) {
                    throw IOException("Path tidak aman di arsip: ${entry.name}")
                }
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { tar.copyTo(it) }
                }
                entry = tar.nextTarEntry
            }
        }
    }
}
