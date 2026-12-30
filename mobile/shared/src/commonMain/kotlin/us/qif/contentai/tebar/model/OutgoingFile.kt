package us.qif.contentai.tebar.model

/** A file already on Tebar that will go with a reply or a message. */
data class OutgoingFile(val id: String, val name: String, val isVideo: Boolean)
