package info.proteo.cupcakelims.bench.data

import android.graphics.Bitmap
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TesseractOcrBackend @Inject constructor(
    private val modelStore: TesseractModelStore
) : OcrTextBackend {
    override val isAvailable: Boolean = true

    private val recognitionMutex = Mutex()
    private var tessApi: TessBaseAPI? = null

    override suspend fun recognizeBoxes(bitmap: Bitmap): List<BenchOCRTextBox> = withContext(Dispatchers.IO) {
        modelStore.ensureModelReady()
        recognitionMutex.withLock {
            val api = ensureInitialized()
            val argbBitmap = if (bitmap.config == Bitmap.Config.ARGB_8888) {
                bitmap
            } else {
                bitmap.copy(Bitmap.Config.ARGB_8888, false)
            }
            try {
                val primary = recognizeWithMode(api, argbBitmap, TessBaseAPI.PageSegMode.PSM_AUTO)
                if (primary.isNotEmpty()) {
                    primary
                } else {
                    recognizeWithMode(api, argbBitmap, TessBaseAPI.PageSegMode.PSM_SINGLE_LINE)
                }
            } finally {
                if (argbBitmap !== bitmap) {
                    argbBitmap.recycle()
                }
            }
        }
    }

    private fun recognizeWithMode(
        api: TessBaseAPI,
        bitmap: Bitmap,
        pageSegMode: Int
    ): List<BenchOCRTextBox> {
        api.pageSegMode = pageSegMode
        api.setImage(bitmap)
        try {
            api.getUTF8Text()
            val iterator = api.resultIterator ?: return emptyList()
            val boxes = mutableListOf<BenchOCRTextBox>()
            try {
                iterator.begin()
                do {
                    val word = iterator.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD)?.trim().orEmpty()
                    if (word.isNotEmpty()) {
                        val rect = iterator.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                        val confidence = (iterator.confidence(TessBaseAPI.PageIteratorLevel.RIL_WORD) / 100f)
                            .coerceIn(0f, 1f)
                        boxes.add(
                            BenchOCRTextBox(
                                text = word,
                                boundingBox = rect,
                                confidence = confidence
                            )
                        )
                    }
                } while (iterator.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))
            } finally {
                iterator.delete()
            }
            return boxes
        } finally {
            api.clear()
        }
    }

    private fun ensureInitialized(): TessBaseAPI {
        tessApi?.let { return it }
        val created = TessBaseAPI()
        val initialized = created.init(modelStore.dataPath().absolutePath, TesseractModelStore.LANGUAGE_CODE)
        if (!initialized) {
            created.recycle()
            error("Could not initialize Tesseract OCR engine.")
        }
        tessApi = created
        return created
    }
}
