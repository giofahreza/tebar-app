package us.qif.contentai.tebar.data

internal expect fun sha256(bytes: ByteArray): ByteArray

internal expect fun secureRandomBytes(count: Int): ByteArray
