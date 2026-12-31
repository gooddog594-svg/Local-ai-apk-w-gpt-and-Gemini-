package com.localai.workspace

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.io.File
import java.security.MessageDigest

internal object ApkVerification {
    fun normalizeHash(value: String): String {
        val hash = value.trim().lowercase(java.util.Locale.ROOT)
        require(hash.matches(Regex("[0-9a-f]{64}"))) { "Enter an exact SHA-256 digest" }
        return hash
    }
    private const val MAX_BYTES = 512L * 1024 * 1024
    @Suppress("DEPRECATION")
    private fun signatures(info: PackageInfo): Set<String> {
        val signers = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        return signers.orEmpty().map { signature ->
            MessageDigest.getInstance("SHA-256").digest(signature.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }
        }.toSet()
    }
    @Suppress("DEPRECATION")
    fun check(context: Context, uri: Uri, expectedHash: String): String {
        val expected = normalizeHash(expectedHash)
        val cache = context.cacheDir
        val file = File.createTempFile("verify-release-", ".apk", cache)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var size = 0L
            context.contentResolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        if (Thread.currentThread().isInterrupted) throw InterruptedException("Verification cancelled")
                        val n = input.read(buffer)
                        if (n < 0) break
                        check(n > 0) { "APK read stalled" }
                        check(cache.usableSpace > n + 32L * 1024 * 1024) { "Insufficient temporary verification storage" }
                        size += n
                        require(size <= MAX_BYTES) { "APK exceeds the 512 MiB verification limit" }
                        digest.update(buffer, 0, n)
                        output.write(buffer, 0, n)
                    }
                }
            } ?: error("Cannot open APK")
            if (Thread.currentThread().isInterrupted) throw InterruptedException("Verification cancelled")
            require(size > 0)
            val actual = FileIntegrity.finish(digest)
            check(actual == expected) { "SHA-256 does not match" }
            val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
            val pm = context.packageManager
            val archive = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: error("Cannot inspect APK package")
            check(archive.packageName == context.packageName) { "APK package differs from installed application" }
            val installed = pm.getPackageInfo(context.packageName, flags)
            val installedSigners = signatures(installed)
            check(installedSigners.isNotEmpty() && signatures(archive) == installedSigners) { "APK signer does not match installed app" }
            val currentVersion = if (Build.VERSION.SDK_INT >= 28) installed.longVersionCode else installed.versionCode.toLong()
            val newVersion = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong()
            check(newVersion >= currentVersion) { "APK is older than installed version" }
            return "SHA-256, package name and current signer match. Version ${archive.versionName}. Android installer still makes the final compatibility decision."
        } finally {
            file.delete()
        }
    }
}
