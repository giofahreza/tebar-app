package us.qif.contentai.tebar.data

/** The API key, kept in the platform's secure storage. */
interface SecureCredentialStore {
    fun read(): String?
    fun write(value: String): Boolean
    fun clear(): Boolean
}

/** Local files: picked media waiting to be uploaded, and kept thumbnails. */
interface MediaFiles {
    suspend fun read(path: String, offset: Long, length: Int): ByteArray
    suspend fun delete(path: String)
    suspend fun deleteAllPicked()

    fun thumbnailPath(mediaId: String): String?
    suspend fun saveThumbnail(mediaId: String, url: String)
    suspend fun deleteThumbnails(mediaIds: List<String>)
    suspend fun deleteAllThumbnails()
}

/** Runs the periodic check for new comments and failed posts (phase 2). */
interface BackgroundScheduler {
    fun setEnabled(enabled: Boolean)

    object None : BackgroundScheduler {
        override fun setEnabled(enabled: Boolean) = Unit
    }
}
