package app.goodboy13.bignotes.core.search.recognition

import android.util.Log
import app.goodboy13.bignotes.core.search.model.ModelDownloadStatus
import app.goodboy13.bignotes.core.search.model.StrokeCluster
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Manages the on-device ML Kit Digital Ink Recognition model lifecycle and stroke conversion.
 * Once the initial ~20MB language model is downloaded, recognition is completely offline with zero latency.
 */
class DigitalInkRecognitionEngine(
    private val languageTag: String = "en-US"
) {
    private val TAG = "DigitalInkEngine"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val remoteModelManager = RemoteModelManager.getInstance()

    private val modelIdentifier: DigitalInkRecognitionModelIdentifier? by lazy {
        DigitalInkRecognitionModelIdentifier.fromLanguageTag(languageTag)
            ?: DigitalInkRecognitionModelIdentifier.fromLanguageTag("en")
    }

    private val model: DigitalInkRecognitionModel? by lazy {
        modelIdentifier?.let { id ->
            DigitalInkRecognitionModel.builder(id).build()
        }
    }

    private val recognizerLock = Any()
    @Volatile
    private var isClosed: Boolean = false
    @Volatile
    private var recognizer: DigitalInkRecognizer? = null
    private val downloadInFlight = java.util.concurrent.atomic.AtomicBoolean(false)

    private val _downloadStatus = MutableStateFlow<ModelDownloadStatus>(ModelDownloadStatus.Checking)
    val downloadStatus: StateFlow<ModelDownloadStatus> = _downloadStatus.asStateFlow()

    init {
        scope.launch {
            checkAndInitModel()
        }
    }

    suspend fun checkAndInitModel(): Boolean {
        if (isClosed) return false
        val targetModel = model ?: run {
            _downloadStatus.value = ModelDownloadStatus.Failed("Language $languageTag not supported")
            return false
        }

        return try {
            val isDownloaded = isModelDownloadedInternal(targetModel)
            if (isClosed) return false
            if (isDownloaded) {
                initRecognizer(targetModel)
                _downloadStatus.value = ModelDownloadStatus.Ready
                true
            } else {
                _downloadStatus.value = ModelDownloadStatus.NotDownloaded
                false
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "Error checking model status", e)
            _downloadStatus.value = ModelDownloadStatus.Failed(e.message ?: "Unknown error")
            false
        }
    }

    fun downloadModelAsync(
        allowCellular: Boolean = false,
        onComplete: ((Boolean) -> Unit)? = null
    ) {
        if (isClosed) {
            onComplete?.invoke(false)
            return
        }
        if (_downloadStatus.value is ModelDownloadStatus.Ready) {
            onComplete?.invoke(true)
            return
        }
        val targetModel = model ?: run {
            _downloadStatus.value = ModelDownloadStatus.Failed("Language $languageTag not supported")
            onComplete?.invoke(false)
            return
        }
        if (!downloadInFlight.compareAndSet(false, true)) {
            return
        }

        _downloadStatus.value = ModelDownloadStatus.Downloading
        scope.launch {
            try {
                // Re-check before downloading so cached offline models never re-download
                if (isModelDownloadedInternal(targetModel)) {
                    if (isClosed) {
                        onComplete?.invoke(false)
                        return@launch
                    }
                    initRecognizer(targetModel)
                    _downloadStatus.value = ModelDownloadStatus.Ready
                    onComplete?.invoke(true)
                    return@launch
                }

                val conditionsBuilder = DownloadConditions.Builder()
                if (!allowCellular) {
                    conditionsBuilder.requireWifi()
                }
                val conditions = conditionsBuilder.build()
                val success = suspendCancellableCoroutine<Boolean> { cont ->
                    remoteModelManager.download(targetModel, conditions)
                        .addOnSuccessListener {
                            if (cont.isActive) cont.resume(true)
                        }
                        .addOnFailureListener { err ->
                            Log.e(TAG, "Model download failed", err)
                            if (cont.isActive) cont.resume(false)
                        }
                        .addOnCanceledListener {
                            if (cont.isActive) cont.cancel()
                        }
                }

                if (isClosed) {
                    onComplete?.invoke(false)
                    return@launch
                }
                if (success) {
                    initRecognizer(targetModel)
                    _downloadStatus.value = ModelDownloadStatus.Ready
                    onComplete?.invoke(true)
                } else {
                    _downloadStatus.value = ModelDownloadStatus.Failed("Download failed")
                    onComplete?.invoke(false)
                }
            } catch (ce: CancellationException) {
                if (!isClosed) {
                    _downloadStatus.value = ModelDownloadStatus.NotDownloaded
                }
                throw ce
            } catch (e: Exception) {
                Log.e(TAG, "Exception downloading model", e)
                if (!isClosed) {
                    _downloadStatus.value = ModelDownloadStatus.Failed(e.message ?: "Download exception")
                }
                onComplete?.invoke(false)
            } finally {
                downloadInFlight.set(false)
            }
        }
    }

    private fun initRecognizer(targetModel: DigitalInkRecognitionModel) {
        synchronized(recognizerLock) {
            if (isClosed) return
            try {
                recognizer?.close()
                val options = DigitalInkRecognizerOptions.builder(targetModel).build()
                recognizer = DigitalInkRecognition.getClient(options)
                Log.i(TAG, "DigitalInkRecognizer initialized successfully for $languageTag")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize DigitalInkRecognizer", e)
            }
        }
    }

    private suspend fun isModelDownloadedInternal(targetModel: DigitalInkRecognitionModel): Boolean =
        suspendCancellableCoroutine { cont ->
            remoteModelManager.isModelDownloaded(targetModel)
                .addOnSuccessListener { downloaded ->
                    if (cont.isActive) cont.resume(downloaded == true)
                }
                .addOnFailureListener { err ->
                    Log.w(TAG, "Error checking if model is downloaded", err)
                    if (cont.isActive) cont.resume(false)
                }
                .addOnCanceledListener {
                    if (cont.isActive) cont.cancel()
                }
        }

    /**
     * Converts a stroke cluster into an ML Kit Ink object and performs on-device handwriting recognition.
     * Returns the highest-confidence recognized text, or null if recognition fails or model is not ready.
     */
    suspend fun recognizeCluster(cluster: StrokeCluster): String? {
        if (isClosed || cluster.strokes.isEmpty()) return null

        val client = synchronized(recognizerLock) { recognizer } ?: run {
            if (_downloadStatus.value is ModelDownloadStatus.NotDownloaded ||
                _downloadStatus.value is ModelDownloadStatus.Checking
            ) {
                if (checkAndInitModel()) {
                    synchronized(recognizerLock) { recognizer }
                } else null
            } else null
        } ?: return null

        val ink = convertClusterToInk(cluster)
        return try {
            // Synchronize task dispatch against close() so client.recognize() never runs on a closed recognizer
            val task = synchronized(recognizerLock) {
                if (isClosed || recognizer !== client) return null
                client.recognize(ink)
            }
            suspendCancellableCoroutine { cont ->
                task
                    .addOnSuccessListener { result ->
                        val topCandidate = result.candidates.firstOrNull()?.text?.trim()
                        if (cont.isActive) {
                            cont.resume(if (topCandidate.isNullOrEmpty()) null else topCandidate)
                        }
                    }
                    .addOnFailureListener { err ->
                        Log.w(TAG, "Ink recognition failed for cluster ${cluster.clusterId}", err)
                        if (cont.isActive) cont.resume(null)
                    }
                    .addOnCanceledListener {
                        if (cont.isActive) cont.cancel()
                    }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Recognition error", e)
            null
        }
    }

    /**
     * Translates BigNotes Stroke points into an ML Kit Ink data structure.
     */
    fun convertClusterToInk(cluster: StrokeCluster): Ink {
        val inkBuilder = Ink.builder()
        for (stroke in cluster.strokes) {
            if (stroke.points.isEmpty()) continue
            val strokeBuilder = Ink.Stroke.builder()
            for (p in stroke.points) {
                val t = if (p.timeMillis > 0L) p.timeMillis else cluster.averageTimestamp
                strokeBuilder.addPoint(Ink.Point.create(p.x, p.y, t))
            }
            inkBuilder.addStroke(strokeBuilder.build())
        }
        return inkBuilder.build()
    }

    fun close() {
        isClosed = true
        scope.cancel()
        synchronized(recognizerLock) {
            recognizer?.close()
            recognizer = null
        }
    }
}
