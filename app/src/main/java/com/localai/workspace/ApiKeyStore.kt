package com.localai.workspace

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class ApiKeyStore(context: Context) {
    private val prefs = context.getSharedPreferences("encrypted_provider_keys", Context.MODE_PRIVATE)
    private val alias = "localai_provider_keys_v1"

    private fun key(): SecretKey = synchronized(lock) {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey) ?: KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
        ).apply {
            init(KeyGenParameterSpec.Builder(alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
        }.generateKey()
    }

    fun save(provider: CloudProviderId, value: String) = saveNamed(provider.name, value)
    fun saveGitHubToken(value: String) = saveNamed("GITHUB_TOKEN", value)

    private fun compatibleName(endpoint: String): String {
        val normalized = CompatibleEndpoint.validate(endpoint)
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
        return "COMPATIBLE_" + digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
    fun saveCompatibleKey(endpoint: String, value: String) = saveNamed(compatibleName(endpoint), value)
    fun readCompatibleKey(endpoint: String): String? = readNamed(compatibleName(endpoint))
    fun removeCompatibleKey(endpoint: String) = removeNamed(compatibleName(endpoint))

    private fun saveNamed(name: String, value: String) {
        require(value.isNotBlank()) { "API key is empty" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(name.toByteArray(Charsets.UTF_8))
        val encrypted = cipher.doFinal(value.trim().toByteArray(Charsets.UTF_8))
        val encoded = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(encrypted, Base64.NO_WRAP)
        check(prefs.edit().putString(name, encoded).commit()) { "Cannot save API key" }
    }

    fun read(provider: CloudProviderId): String? = readNamed(provider.name)
    fun readGitHubToken(): String? = readNamed("GITHUB_TOKEN")

    private fun readNamed(name: String): String? {
        val encoded = prefs.getString(name, null) ?: return null
        val parts = encoded.split(':')
        check(parts.size == 2) { "Invalid stored credential" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(),
            GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
        cipher.updateAAD(name.toByteArray(Charsets.UTF_8))
        return cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)).toString(Charsets.UTF_8)
    }

    fun remove(provider: CloudProviderId) = removeNamed(provider.name)
    fun removeGitHubToken() = removeNamed("GITHUB_TOKEN")

    private fun removeNamed(name: String) {
        check(prefs.edit().remove(name).commit()) { "Cannot remove API key" }
    }

    companion object { private val lock = Any() }
}
