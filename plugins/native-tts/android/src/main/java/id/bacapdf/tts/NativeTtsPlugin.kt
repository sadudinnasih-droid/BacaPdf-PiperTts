package id.bacapdf.tts

import android.media.AudioFormat
import android.media.AudioTrack
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.getcapacitor.JSArray
import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Plugin "NativeTts" untuk web app BacaPDF.
 * - Bahasa Indonesia : Piper (offline) via sherpa-onnx, model diunduh otomatis
 * - Arab & Inggris   : engine TTS Android bawaan
 *
 * Progres unduhan dikirim lewat event "ttsDownload" dan bisa dibaca dengan downloadStatus().
 */
@CapacitorPlugin(name = "NativeTts")
class NativeTtsPlugin : Plugin() {

    @Volatile private var stopped = false
    private var worker: Thread? = null
    private var track: AudioTrack? = null
    private var androidTts: TextToSpeech? = null

    // Status unduhan, dibaca oleh web app saat dibuka ulang
    @Volatile private var dlActive = false
    @Volatile private var dlPercent = -1
    @Volatile private var dlMessage = ""

    override fun load() {
        // Saat app dibuka, pastikan suara Indonesia sudah terunduh. Error tidak ditampilkan
        // (misalnya saat offline), karena akan dicoba lagi saat dipakai.
        Thread {
            PiperModelManager.ensureReady(context) { s, m, p ->
                if (s == "error") dlActive = false else onDownloadProgress(s, m, p)
            }
        }.start()
    }

    private fun onDownloadProgress(state: String, message: String?, percent: Int) {
        dlActive = state == "download"
        dlPercent = if (state == "download_done") 100 else percent
        if (message != null) dlMessage = message

        val ev = JSObject().put("state", state).put("percent", dlPercent)
        if (message != null) ev.put("message", message)
        notifyListeners("ttsDownload", ev)
    }

    @PluginMethod
    fun downloadStatus(call: PluginCall) {
        call.resolve(
            JSObject()
                .put("downloading", dlActive)
                .put("percent", dlPercent)
                .put("message", dlMessage)
                .put("ready", PiperModelManager.isReady(context))
        )
    }

    @PluginMethod
    fun checkLanguages(call: PluginCall) {
        val ret = JSObject()
        val idReady = PiperModelManager.isReady(context)
        ret.put("idAvailable", idReady)
        ret.put("arAvailable", true)
        ret.put("enAvailable", true)
        ret.put("googleInstalled", false)
        ret.put("defaultEngine", "Piper (offline)")

        val voices = JSArray()
        if (idReady) {
            voices.put(
                JSObject()
                    .put("name", "Piper Indonesia")
                    .put("lang", "id")
                    .put("locale", "id-ID")
            )
        }
        ret.put("voices", voices)
        call.resolve(ret)
    }

    @PluginMethod
    fun speak(call: PluginCall) {
        stopInternal()
        stopped = false

        val segments = call.getArray("segments")
        if (segments == null) {
            call.reject("segments kosong")
            return
        }
        val rate = call.getFloat("rate", 1f) ?: 1f

        emit("start")
        worker = Thread {
            try {
                for (i in 0 until segments.length()) {
                    if (stopped) break
                    val seg = segments.getJSONObject(i)
                    val text = seg.getString("text")
                    val lang = seg.getString("lang")
                    if (lang.startsWith("id")) {
                        speakPiper(text, rate)
                    } else {
                        speakAndroid(text, lang, rate)
                    }
                }
                if (stopped) emit("stopped") else emit("done")
            } catch (e: Exception) {
                emit("error", e.message ?: "Gagal memutar suara")
            }
        }.also { it.start() }

        call.resolve()
    }

    private fun speakPiper(text: String, rate: Float) {
        if (!PiperModelManager.isReady(context)) {
            val ok = PiperModelManager.ensureReady(context) { s, m, p -> onDownloadProgress(s, m, p) }
            if (!ok) {
                emit("error", "Suara Indonesia belum siap. Periksa koneksi lalu coba lagi.")
                stopped = true
                return
            }
        }
        val audio = PiperEngine.get(context).generate(text = text, sid = 0, speed = rate)
        if (stopped) return

        val t = AudioTrack.Builder()
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(audio.sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track = t
        try {
            t.play()
            var offset = 0
            while (offset < audio.samples.size && !stopped) {
                val written = t.write(
                    audio.samples,
                    offset,
                    audio.samples.size - offset,
                    AudioTrack.WRITE_BLOCKING
                )
                if (written <= 0) break
                offset += written
            }
        } finally {
            try { t.stop() } catch (_: Exception) {}
            t.release()
            track = null
        }
    }

    private fun androidTts(): TextToSpeech {
        androidTts?.let { return it }
        val ready = CountDownLatch(1)
        val tts = TextToSpeech(context) { ready.countDown() }
        ready.await(5, TimeUnit.SECONDS)
        androidTts = tts
        return tts
    }

    private fun speakAndroid(text: String, lang: String, rate: Float) {
        val tts = androidTts()
        val done = CountDownLatch(1)
        val id = UUID.randomUUID().toString()

        tts.setLanguage(if (lang.startsWith("ar")) Locale("ar", "SA") else Locale.US)
        tts.setSpeechRate(rate)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { if (utteranceId == id) done.countDown() }
            @Suppress("OVERRIDE_DEPRECATION")
            override fun onError(utteranceId: String?) { if (utteranceId == id) done.countDown() }
        })
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
        while (!done.await(200, TimeUnit.MILLISECONDS)) {
            if (stopped) {
                tts.stop()
                break
            }
        }
    }

    private fun stopInternal() {
        stopped = true
        track?.let {
            try { it.pause(); it.flush() } catch (_: Exception) {}
        }
        androidTts?.stop()
    }

    @PluginMethod
    fun stop(call: PluginCall) {
        stopInternal()
        emit("stopped")
        call.resolve()
    }

    /** Dipanggil dari tombol "Unduh Suara Gratis" di pengaturan. */
    @PluginMethod
    fun openInstallVoice(call: PluginCall) {
        Thread {
            PiperModelManager.ensureReady(context) { s, m, p -> onDownloadProgress(s, m, p) }
        }.start()
        call.resolve()
    }

    @PluginMethod
    fun openTtsSettings(call: PluginCall) {
        try {
            val intent = android.content.Intent("com.android.settings.TTS_SETTINGS")
            activity.startActivity(intent)
            call.resolve()
        } catch (e: Exception) {
            call.reject("Tidak bisa membuka setelan TTS: ${e.message}")
        }
    }

    private fun emit(state: String, message: String? = null) {
        val ev = JSObject().put("state", state)
        if (message != null) ev.put("message", message)
        notifyListeners("ttsState", ev)
    }
}
