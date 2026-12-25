package id.bacapdf.tts

import android.content.Context
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File

/** Memuat model Piper yang sudah diunduh oleh PiperModelManager. */
object PiperEngine {

    private var tts: OfflineTts? = null

    @Synchronized
    fun get(ctx: Context): OfflineTts {
        tts?.let { return it }
        val d = PiperModelManager.dir(ctx)
        val vits = OfflineTtsVitsModelConfig(
            model = File(d, PiperModelManager.MODEL_NAME).absolutePath,
            tokens = File(d, "tokens.txt").absolutePath,
            dataDir = File(d, "espeak-ng-data").absolutePath
        )
        val config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                vits = vits,
                numThreads = 2,
                debug = false,
                provider = "cpu"
            )
        )
        return OfflineTts(assetManager = null, config = config).also { tts = it }
    }
}
