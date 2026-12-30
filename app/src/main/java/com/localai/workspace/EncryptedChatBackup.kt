package com.localai.workspace

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Versioned password-encrypted chat snapshots. No credential or device key is included. */
internal object EncryptedChatBackup {
    private val archive = PasswordArchive(66) // LAIB version 1
    fun encode(messages: List<Pair<String, String>>, password: CharArray): ByteArray =
        archive.encode(ChatBackup.encode(messages), password)

    fun decode(input: InputStream, password: CharArray): List<Pair<String, String>> =
        archive.decode(input, password) { ByteArrayInputStream(it).use(ChatBackup::decode) }
}

/** Authenticated format byte separates workspace and chat archives. Consumes the plaintext buffer. */
internal class PasswordArchive(format: Byte) {
    private val magic = byteArrayOf(76, 65, 73, format, 1)
    private companion object {
        private const val SALT_BYTES = 16
        private const val NONCE_BYTES = 12
        private const val TAG_BYTES = 16
        private const val ITERATIONS = 310000
        private const val HEADER_BYTES = 5 + SALT_BYTES + NONCE_BYTES
        private const val MAX_BYTES = ChatBackup.MAX_BYTES + HEADER_BYTES + TAG_BYTES

    }

    private fun key(password: CharArray, salt: ByteArray): SecretKeySpec {
        require(password.size in 8..128) { "Use a passphrase of 8–128 characters" }
        val spec = PBEKeySpec(password, salt, ITERATIONS, 256)
        val bytes = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
        return try { SecretKeySpec(bytes, "AES") } finally { bytes.fill(0) }
    }

    fun encode(plain: ByteArray, password: CharArray): ByteArray = try {
        require(plain.size <= ChatBackup.MAX_BYTES) { "Archive exceeds 4 MiB" }
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val header = magic + salt + nonce
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt), GCMParameterSpec(128, nonce))
        cipher.updateAAD(header)
        header + cipher.doFinal(plain)
    } finally { plain.fill(0) }

    fun <T> decode(input: InputStream, password: CharArray, parse: (ByteArray) -> T): T {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException("Backup cancelled")
            val n = input.read(buffer)
            if (n < 0) break
            require(out.size() + n <= MAX_BYTES) { "Encrypted backup exceeds limit" }
            out.write(buffer, 0, n)
        }
        val bytes = out.toByteArray()
        require(bytes.size in (HEADER_BYTES + TAG_BYTES)..MAX_BYTES)
        require(bytes.copyOfRange(0, magic.size).contentEquals(magic)) { "Unknown encrypted backup format" }
        val salt = bytes.copyOfRange(magic.size, magic.size + SALT_BYTES)
        val nonce = bytes.copyOfRange(magic.size + SALT_BYTES, HEADER_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(password, salt), GCMParameterSpec(128, nonce))
        cipher.updateAAD(bytes.copyOfRange(0, HEADER_BYTES))
        val plain = cipher.doFinal(bytes, HEADER_BYTES, bytes.size - HEADER_BYTES)
        return try { parse(plain) } finally { plain.fill(0) }
    }
}
