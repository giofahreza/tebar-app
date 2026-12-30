package us.qif.contentai.tebar.data

import java.security.MessageDigest
import java.security.SecureRandom

actual fun secureRandomBytes(count: Int): ByteArray = ByteArray(count).also(SecureRandom()::nextBytes)

actual fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)
