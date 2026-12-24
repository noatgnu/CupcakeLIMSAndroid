package info.proteo.cupcakelims.session.ui

import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notes
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.VideoCall
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

internal object AnnotationTestMediaHook {
    @Volatile
    var photoBytes: ByteArray? = null
}

val SessionAnnotationKinds = listOf(
    AnnotationKind.PHOTO,
    AnnotationKind.VIDEO,
    AnnotationKind.RECORD_VIDEO,
    AnnotationKind.AUDIO,
    AnnotationKind.SKETCH
)

enum class AnnotationKind(val label: String, val icon: ImageVector) {
    TEXT("Text note", Icons.Outlined.Notes),
    PHOTO("Photo", Icons.Outlined.Photo),
    VIDEO("Video", Icons.Outlined.Videocam),
    RECORD_VIDEO("Record video", Icons.Outlined.VideoCall),
    AUDIO("Audio note", Icons.Outlined.Mic),
    SKETCH("Sketch", Icons.Outlined.Brush),
    CALCULATOR("Calculator", Icons.Outlined.Calculate),
    MOLARITY("Molarity calculator", Icons.Outlined.Science),
    BOOKING("Book instrument", Icons.Outlined.Build)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddAnnotationSheet(
    onDismiss: () -> Unit,
    onPick: (AnnotationKind) -> Unit,
    photoPicker: (ByteArray) -> Unit,
    videoPicker: (ByteArray, String) -> Unit,
    kinds: List<AnnotationKind> = AnnotationKind.entries
) {
    val context = androidx.compose.ui.platform.LocalContext.current

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.let(photoPicker)
        } else {
            onDismiss()
        }
    }
    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            val extension = context.contentResolver.getType(uri)
                ?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) } ?: "mp4"
            if (bytes != null) videoPicker(bytes, extension)
        } else {
            onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        dragHandle = {
            Box(modifier = Modifier.widthIn(min = 48.dp), contentAlignment = Alignment.Center) {
                BottomSheetDefaults.DragHandle()
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                "Add annotation",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            )
            kinds.forEach { kind ->
                ListItem(
                    headlineContent = { Text(kind.label) },
                    leadingContent = { Icon(kind.icon, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth().testTag("annotationKind_${kind.name.lowercase()}").clickable {
                        when (kind) {
                            AnnotationKind.PHOTO -> {
                                val testPhoto = AnnotationTestMediaHook.photoBytes
                                if (testPhoto != null) {
                                    photoPicker(testPhoto)
                                } else {
                                    pickPhoto.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            }
                            AnnotationKind.VIDEO ->
                                pickVideo.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                )
                            else -> onPick(kind)
                        }
                    }
                )
            }
        }
    }
}
