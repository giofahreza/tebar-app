package us.qif.contentai.tebar.model

private val driveFile = Regex("""^https://drive\.google\.com/(?:file/(?:u/\d+/)?d/([\w-]+)|(?:open|uc)\?(?:[^#]*&)?id=([\w-]+))""")

/**
 * The address Tebar should download for a pasted link, or null if it is not a web link.
 * A Google Drive share link shows a page, so it becomes the link to the file itself;
 * `confirm=t` skips the warning page Drive shows for large files.
 */
fun mediaDownloadUrl(pasted: String): String? {
    val link = pasted.trim()
    if (!link.startsWith("https://") || link.any(Char::isWhitespace)) return null
    val id = driveFile.find(link)?.let { match -> match.groupValues[1].ifEmpty { match.groupValues[2] } }
    return if (id == null) link else "https://drive.usercontent.google.com/download?id=$id&export=download&confirm=t"
}
