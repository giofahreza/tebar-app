package us.qif.contentai.tebar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import coil3.SingletonImageLoader
import java.io.File
import java.io.RandomAccessFile
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import us.qif.contentai.tebar.data.MediaFiles

private const val THUMBNAIL_PIXELS = 480
private const val MAX_DOWNLOAD_BYTES = 9 * 1024 * 1024

internal fun pickedDirectory(context: Context) = File(context.filesDir, "picked")

class AndroidMediaFiles(private val context: Context) : MediaFiles {
    private val thumbnails = File(context.filesDir, "thumbnails")

    override suspend fun read(path: String, offset: Long, length: Int): ByteArray = withContext(Dispatchers.IO) {
        RandomAccessFile(path, "r").use { file ->
            file.seek(offset)
            ByteArray(length).also(file::readFully)
        }
    }

    override suspend fun delete(path: String) {
        withContext(Dispatchers.IO) { File(path).delete() }
    }

    override suspend fun deleteAllPicked() {
        withContext(Dispatchers.IO) { pickedDirectory(context).deleteRecursively() }
    }

    // Media ids come from the server; only the file name part is used.
    private fun thumbnail(mediaId: String) = File(thumbnails, File(mediaId).name + ".jpg")

    override fun thumbnailPath(mediaId: String): String? = thumbnail(mediaId).takeIf(File::exists)?.path

    override suspend fun saveThumbnail(mediaId: String, url: String) {
        withContext(Dispatchers.IO) {
            val source = URL(url)
            require(source.protocol == "https" || source.protocol == "http")
            val connection = source.openConnection().apply {
                connectTimeout = 15_000
                readTimeout = 30_000
            }
            val bytes = connection.getInputStream().use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    check(output.size() <= MAX_DOWNLOAD_BYTES) { "Image too large" }
                }
                output.toByteArray()
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= THUMBNAIL_PIXELS) sample *= 2
            val bitmap = BitmapFactory.decodeByteArray(
                bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample },
            ) ?: return@withContext
            thumbnails.mkdirs()
            val partial = File(thumbnails, File(mediaId).name + ".part")
            partial.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it) }
            partial.renameTo(thumbnail(mediaId))
        }
    }

    override suspend fun deleteThumbnails(mediaIds: List<String>) {
        withContext(Dispatchers.IO) { mediaIds.forEach { thumbnail(it).delete() } }
    }

    override suspend fun deleteAllThumbnails() {
        withContext(Dispatchers.IO) {
            thumbnails.deleteRecursively()
            // Avatars and previews shown on screen are cached by the image loader.
            val images = SingletonImageLoader.get(context)
            images.memoryCache?.clear()
            images.diskCache?.clear()
        }
    }
}
