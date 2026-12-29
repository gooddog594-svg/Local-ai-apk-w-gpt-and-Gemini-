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

/** Bounded, versioned password-encrypted envelope. The header distinguishes backup kinds. */
internal class EncryptedBackupEnvelope(private val magic: ByteArray, private val maxPlainBytes: Int) {
    private val headerBytes = magic.size + SALT_BYTES + NONCE_BYTES
    private val maxBytes = maxPlainBytes + headerBytes + TAG_BYTES

    companion object {
        private const val SALT_BYTES = 16
        private const val NONCE_BYTES = 12
        private const val TAG_BYTES = 16
        private const val ITERATIONS = 310000
    }

    private fun key(password: CharArray, salt: ByteArray): SecretKeySpec {
        require(password.size in 8..128) { "Use a passphrase of 8–128 characters" }
        val spec = PBEKeySpec(password, salt, ITERATIONS, 256)
        val bytes = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
        return try { SecretKeySpec(bytes, "AES") } finally { bytes.fill(0) }
    }

    fun encode(plain: ByteArray, password: CharArray): ByteArray {
        require(plain.size <= maxPlainBytes)
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val header = magic + salt + nonce
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt), GCMParameterSpec(128, nonce))
        cipher.updateAAD(header)
        return header + cipher.doFinal(plain)
    }

    fun decode(input: InputStream, password: CharArray): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException("Backup cancelled")
            val n = input.read(buffer)
            if (n < 0) break
            require(out.size() + n <= maxBytes) { "Encrypted backup exceeds limit" }
            out.write(buffer, 0, n)
        }
        val bytes = out.toByteArray()
        require(bytes.size in (headerBytes + TAG_BYTES)..maxBytes)
        require(bytes.copyOfRange(0, magic.size).contentEquals(magic)) { "Unknown encrypted backup format" }
        val salt = bytes.copyOfRange(magic.size, magic.size + SALT_BYTES)
        val nonce = bytes.copyOfRange(magic.size + SALT_BYTES, headerBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(password, salt), GCMParameterSpec(128, nonce))
        cipher.updateAAD(bytes.copyOfRange(0, headerBytes))
        return cipher.doFinal(bytes, headerBytes, bytes.size - headerBytes).also { require(it.size <= maxPlainBytes) }
    }
}

/** Existing LAIB format remains compatible. */
internal object EncryptedChatBackup {
    private val envelope = EncryptedBackupEnvelope(byteArrayOf(76, 65, 73, 66, 1), ChatBackup.MAX_BYTES)
    fun encode(messages: List<Pair<String, String>>, password: CharArray): ByteArray {
        val plain = ChatBackup.encode(messages)
        return try { envelope.encode(plain, password) } finally { plain.fill(0) }
    }
    fun decode(input: InputStream, password: CharArray): List<Pair<String, String>> {
        val plain = envelope.decode(input, password)
        return try { ByteArrayInputStream(plain).use(ChatBackup::decode) } finally { plain.fill(0) }
    }
}
