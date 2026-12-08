package info.proteo.cupcakelims.storage.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import info.proteo.cupcakelims.storage.data.CupcakeQRLabelEncodingMode
import info.proteo.cupcakelims.storage.data.CupcakeQRLabelSpec
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.ceil
import kotlin.math.min

object QRCodeMatrixEncoder {
    fun encodeMatrix(payload: String, sizePx: Int = 256): BitMatrix {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        return QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
    }

    fun renderBitmap(payload: String, sizePx: Int = 256): Bitmap {
        val matrix = encodeMatrix(payload, sizePx)
        val width = matrix.width
        val height = matrix.height
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val offset = y * width
            for (x in 0 until width) {
                pixels[offset + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
            }
        }
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }
}

object QRLabelPdfGenerator {
    const val PAGE_WIDTH = 612
    const val PAGE_HEIGHT = 792
    const val MARGIN_X = 36f
    const val MARGIN_TOP = 58f
    const val MARGIN_BOTTOM = 36f
    const val COLUMNS = 2
    const val ROWS = 4
    const val GAP_X = 16f
    const val GAP_Y = 14f
    const val CARDS_PER_PAGE = COLUMNS * ROWS

    fun cardRect(indexOnPage: Int): RectF {
        val usableW = PAGE_WIDTH - (MARGIN_X * 2f) - (GAP_X * (COLUMNS - 1))
        val usableH = PAGE_HEIGHT - MARGIN_TOP - MARGIN_BOTTOM - (GAP_Y * (ROWS - 1))
        val cardW = usableW / COLUMNS
        val cardH = usableH / ROWS
        val col = indexOnPage % COLUMNS
        val row = indexOnPage / COLUMNS
        val left = MARGIN_X + col * (cardW + GAP_X)
        val top = MARGIN_TOP + row * (cardH + GAP_Y)
        return RectF(left, top, left + cardW, top + cardH)
    }

    fun writePdfFile(
        context: Context,
        specs: List<CupcakeQRLabelSpec>,
        documentTitle: String,
        filenameBase: String
    ): File {
        val items = specs.ifEmpty { CupcakeQRLabelSpec.benchActionDeck() }
        val pageCount = maxOf(1, ceil(items.size.toDouble() / CARDS_PER_PAGE.toDouble()).toInt())
        val pdfDocument = PdfDocument()

        try {
            for (pageIndex in 0 until pageCount) {
                val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageIndex + 1).create()
                val page = pdfDocument.startPage(pageInfo)
                val start = pageIndex * CARDS_PER_PAGE
                val end = min(items.size, start + CARDS_PER_PAGE)
                drawPage(
                    canvas = page.canvas,
                    specs = items.subList(start, end),
                    documentTitle = documentTitle,
                    pageNumber = pageIndex + 1,
                    totalPages = pageCount
                )
                pdfDocument.finishPage(page)
            }

            val dir = File(context.cacheDir, "qr_labels").apply { mkdirs() }
            val safeName = filenameBase.replace(Regex("[^A-Za-z0-9_-]"), "_").trim('_')
            val file = File(dir, "${safeName.ifEmpty { "cupcake_qr_labels" }}.pdf")
            FileOutputStream(file).use { out ->
                pdfDocument.writeTo(out)
            }
            return file
        } finally {
            pdfDocument.close()
        }
    }

    fun sharePdf(context: Context, pdfFile: File, title: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share $title"))
    }

    fun printPdf(context: Context, pdfFile: File, jobName: String) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(pdfFile.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                if (destination == null) {
                    callback?.onWriteFailed("Missing destination")
                    return
                }
                try {
                    FileInputStream(pdfFile).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.message ?: "Print failed")
                }
            }
        }
        printManager.print(jobName, adapter, PrintAttributes.Builder().build())
    }

    private fun drawPage(
        canvas: Canvas,
        specs: List<CupcakeQRLabelSpec>,
        documentTitle: String,
        pageNumber: Int,
        totalPages: Int
    ) {
        canvas.drawColor(Color.WHITE)

        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(26, 26, 26)
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(documentTitle, MARGIN_X, 34f, headerPaint)

        val pageNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(115, 115, 115)
            textSize = 10f
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("Page $pageNumber of $totalPages", PAGE_WIDTH - MARGIN_X, 34f, pageNumPaint)

        val rulePaint = Paint().apply {
            color = Color.rgb(217, 217, 217)
            strokeWidth = 0.75f
        }
        canvas.drawLine(MARGIN_X, 46f, PAGE_WIDTH - MARGIN_X, 46f, rulePaint)

        specs.forEachIndexed { index, spec ->
            drawCard(canvas, cardRect(index), spec)
        }
    }

    private fun drawCard(canvas: Canvas, rect: RectF, spec: CupcakeQRLabelSpec) {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(252, 252, 252)
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(rect, 10f, 10f, fillPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(166, 166, 166)
            style = Paint.Style.STROKE
            strokeWidth = 1f
            pathEffect = DashPathEffect(floatArrayOf(4f, 3f), 0f)
        }
        canvas.drawRoundRect(rect, 10f, 10f, borderPaint)

        val padding = 12f
        val qrSize = min(104f, rect.height() - padding * 2f)
        val qrLeft = rect.left + padding
        val qrTop = rect.centerY() - qrSize / 2f
        val qrDst = Rect(
            qrLeft.toInt(),
            qrTop.toInt(),
            (qrLeft + qrSize).toInt(),
            (qrTop + qrSize).toInt()
        )

        val bitmap = QRCodeMatrixEncoder.renderBitmap(spec.payload, 320)
        val bitmapPaint = Paint().apply { isFilterBitmap = false }
        canvas.drawBitmap(bitmap, null, qrDst, bitmapPaint)
        bitmap.recycle()

        val textX = qrLeft + qrSize + 12f
        val textW = (rect.right - padding - textX).coerceAtLeast(40f).toInt()

        val badgeRect = RectF(textX, rect.top + padding, textX + min(textW.toFloat(), 96f), rect.top + padding + 16f)
        val badgeBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(38, 38, 38) }
        canvas.drawRoundRect(badgeRect, 4f, 4f, badgeBg)

        val badgeText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(spec.badge, badgeRect.left + 6f, badgeRect.top + 11.5f, badgeText)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(20, 20, 20)
            textSize = 12.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        drawMultilineText(canvas, spec.title, titlePaint, textX, badgeRect.bottom + 6f, textW, maxLines = 2)

        spec.subtitle?.takeIf { it.isNotBlank() }?.let { subtitle ->
            val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(77, 77, 77)
                textSize = 9.5f
            }
            drawMultilineText(canvas, subtitle, subPaint, textX, badgeRect.bottom + 42f, textW, maxLines = 2)
        }

        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(115, 115, 115)
            textSize = 7.5f
            typeface = Typeface.MONOSPACE
        }
        drawMultilineText(canvas, spec.footer ?: spec.payload, footerPaint, textX, rect.bottom - padding - 22f, textW, maxLines = 2)
    }

    private fun drawMultilineText(
        canvas: Canvas,
        text: String,
        paint: TextPaint,
        x: Float,
        y: Float,
        width: Int,
        maxLines: Int
    ) {
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setMaxLines(maxLines)
            .build()
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QRLabelExportDialog(
    documentTitle: String,
    filenameBase: String,
    allowsEncodingModeChoice: Boolean = true,
    allowsMultipleCopies: Boolean = true,
    specsBuilder: (CupcakeQRLabelEncodingMode) -> List<CupcakeQRLabelSpec>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var encodingMode by remember { mutableStateOf(CupcakeQRLabelEncodingMode.WEB_SHARE_URL) }
    var copiesCount by remember { mutableIntStateOf(1) }
    var generatedFile by remember { mutableStateOf<File?>(null) }
    var exportError by remember { mutableStateOf<String?>(null) }

    val previewSpecs = remember(encodingMode) { specsBuilder(encodingMode) }
    val expandedSpecs = remember(previewSpecs, copiesCount, allowsMultipleCopies) {
        if (!allowsMultipleCopies || copiesCount <= 1) {
            previewSpecs
        } else {
            (0 until copiesCount).flatMap { idx ->
                previewSpecs.map { it.copy(id = "${it.id}-copy-$idx") }
            }
        }
    }

    LaunchedEffect(expandedSpecs) {
        runCatching {
            QRLabelPdfGenerator.writePdfFile(context, expandedSpecs, documentTitle, filenameBase)
        }.onSuccess { file ->
            generatedFile = file
            exportError = null
        }.onFailure { err ->
            generatedFile = null
            exportError = err.message ?: "Unable to generate PDF"
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(documentTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close")
                        }
                    }
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (allowsEncodingModeChoice) {
                    Text("QR Payload Format", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CupcakeQRLabelEncodingMode.entries.forEach { mode ->
                            FilterChip(
                                selected = encodingMode == mode,
                                onClick = { encodingMode = mode },
                                label = { Text(mode.title) }
                            )
                        }
                    }
                    Text(
                        encodingMode.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }

                if (allowsMultipleCopies) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Labels on Sheet", style = MaterialTheme.typography.titleSmall)
                        listOf(1, 2, 4, 8).forEach { count ->
                            FilterChip(
                                selected = copiesCount == count,
                                onClick = { copiesCount = count },
                                label = { Text(if (count == 8) "8 (Full)" else "$count") }
                            )
                        }
                    }
                }

                exportError?.let { err ->
                    Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(previewSpecs, key = { it.id }) { spec ->
                        QRCardPreviewRow(spec)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = { generatedFile?.let { QRLabelPdfGenerator.sharePdf(context, it, documentTitle) } },
                        enabled = generatedFile != null,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Share PDF")
                    }
                    OutlinedButton(
                        onClick = { generatedFile?.let { QRLabelPdfGenerator.printPdf(context, it, documentTitle) } },
                        enabled = generatedFile != null,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Print, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Print")
                    }
                }
            }
        }
    }
}

@Composable
private fun QRCardPreviewRow(spec: CupcakeQRLabelSpec) {
    val bitmap = remember(spec.payload) { QRCodeMatrixEncoder.renderBitmap(spec.payload, 220) }
    Surface(
        shape = RoundedCornerShape(10.dp),
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .background(androidx.compose.ui.graphics.Color.White, RoundedCornerShape(6.dp))
                    .padding(4.dp)
            ) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = spec.title,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    spec.badge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    spec.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                spec.subtitle?.takeIf { it.isNotBlank() }?.let { sub ->
                    Text(
                        sub,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    spec.payload,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
