package us.qif.contentai.tebar.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import us.qif.contentai.tebar.model.PickedMedia
import us.qif.contentai.tebar.pickedDirectory

private const val PHOTO_LIMIT_BYTES = 8L * 1024 * 1024
private const val PHOTO_MAX_SIDE = 4096

@Composable
actual fun rememberMediaPicker(
    onSkipped: (Int) -> Unit,
    onPicked: (List<PickedMedia>) -> Unit,
): () -> Unit {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val callback by rememberUpdatedState(onPicked)
    val skipped by rememberUpdatedState(onSkipped)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val copied = withContext(Dispatchers.IO) { uris.mapNotNull { copy(context, it) } }
                if (copied.size < uris.size) skipped(uris.size - copied.size)
                callback(copied)
            }
        }
    }
    return { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
}

/** Copies into app storage so the draft stays usable after a restart. null if it cannot be read. */
private fun copy(context: Context, uri: Uri): PickedMedia? {
    var written: File? = null
    return runCatching {
        val resolver = context.contentResolver
        val mimeType = resolver.getType(uri) ?: return@runCatching null
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: "media"
        val directory = pickedDirectory(context).apply { mkdirs() }
        val target = File(directory, UUID.randomUUID().toString()).also { written = it }
        resolver.openInputStream(uri)?.use { input -> target.outputStream().use(input::copyTo) } ?: return@runCatching null

        val supported = mimeType in setOf("image/jpeg", "image/png", "video/mp4", "video/quicktime")
        val isImage = mimeType.startsWith("image/")
        if (isImage && (!supported || target.length() > PHOTO_LIMIT_BYTES)) {
            // HEIC, WebP and oversized pictures become a JPEG that Tebar accepts.
            val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(target)) { decoder, info, _ ->
                val side = maxOf(info.size.width, info.size.height)
                if (side > PHOTO_MAX_SIDE) {
                    decoder.setTargetSize(info.size.width * PHOTO_MAX_SIDE / side, info.size.height * PHOTO_MAX_SIDE / side)
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            PickedMedia(target.path, name.substringBeforeLast('.') + ".jpg", "image/jpeg", target.length())
        } else {
            if (isImage && !isPicture(target)) return@runCatching null
            PickedMedia(target.path, name, mimeType, target.length())
        }
    }.getOrNull().also { if (it == null) written?.delete() }
}

/** Reads the header only, so a damaged file is refused here and not at the end of an upload. */
private fun isPicture(file: File): Boolean {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, options)
    return options.outWidth > 0
}
