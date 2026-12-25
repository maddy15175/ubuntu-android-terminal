package com.ubuntu.android

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Manages Ubuntu rootfs (direct download from GitHub Releases) and optional Linux images.
 */
class UbuntuManager(private val context: Context) {

    companion object {
        const val GITHUB_ROOTFS_URL =
            "https://github.com/maddy15175/ubuntu-android-terminal/releases/download/v1.0.6/ubuntu-base-24.04.5-base-arm64.tar.gz"
    }

    val imagesDir: File = File(context.filesDir, "linux-images")
    val rootfsDir: File = File(context.filesDir, "ubuntu-rootfs")

    val isUbuntuInstalled: Boolean
        get() = File(rootfsDir, "bin/bash").exists()

    init {
        if (!imagesDir.exists()) imagesDir.mkdirs()
        if (!rootfsDir.exists()) rootfsDir.mkdirs()
    }

    fun listImages(): List<File> {
        return imagesDir.listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }

    fun getFileName(uri: Uri): String {
        var name = "linux-image.iso"
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                val display = cursor.getString(idx)
                if (!display.isNullOrBlank()) name = display
            }
        }
        return name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
    }

    fun importImage(uri: Uri, onLog: (String) -> Unit): File? {
        return try {
            if (!imagesDir.exists()) imagesDir.mkdirs()
            val fileName = getFileName(uri)
            val destFile = File(imagesDir, fileName)
            onLog("Uploading '$fileName'...\n")

            var totalBytes = 0L
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                        totalBytes += read
                    }
                }
            } ?: run {
                onLog("[error] Unable to read selected file.\n")
                return null
            }

            val sizeMb = String.format("%.2f", totalBytes / (1024.0 * 1024.0))
            onLog("Uploaded '$fileName' ($sizeMb MB) successfully!\n")
            onLog("Saved to: ${destFile.absolutePath}\n")
            destFile
        } catch (e: Exception) {
            onLog("[error] Upload failed: ${e.message}\n")
            null
        }
    }

    fun deleteImage(file: File): Boolean {
        return file.exists() && file.delete()
    }

    fun deleteAllImages(): Int {
        var count = 0
        listImages().forEach { file ->
            if (file.delete()) count++
        }
        return count
    }

    fun buildShellCommand(): List<String> {
        return listOf("/system/bin/sh", "-i")
    }

    @Throws(IOException::class)
    fun startShellProcess(): Process {
        val pb = ProcessBuilder(buildShellCommand())
        pb.directory(imagesDir)
        pb.redirectErrorStream(true)
        pb.environment()["IMAGES_DIR"] = imagesDir.absolutePath
        pb.environment()["UBUNTU_ROOTFS"] = rootfsDir.absolutePath
        return pb.start()
    }
}
