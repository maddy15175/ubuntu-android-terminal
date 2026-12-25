package com.ubuntu.android

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Manages the Ubuntu 24.04 LTS rootfs environment inside the app's private storage.
 * Uses PRoot userspace emulation so no root access is required.
 */
class UbuntuManager(private val context: Context) {

    companion object {
        const val UBUNTU_RELEASE_DIR =
            "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/"
        const val UBUNTU_URL =
            "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.5-base-arm64.tar.gz"
    }

    val rootfsDir: File = File(context.filesDir, "ubuntu-rootfs")
    val scriptsDir: File = File(context.filesDir, "scripts")
    val setupScript: File = File(scriptsDir, "setup-ubuntu.sh")

    val isInstalled: Boolean
        get() = File(rootfsDir, "bin/bash").exists()

    fun prepareAssets() {
        if (!scriptsDir.exists()) scriptsDir.mkdirs()
        if (!rootfsDir.exists()) rootfsDir.mkdirs()

        context.assets.open("scripts/setup-ubuntu.sh").use { input ->
            setupScript.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        setupScript.setExecutable(true)
    }

    /**
     * Downloads and extracts Ubuntu 24.04 LTS base rootfs natively via HttpURLConnection
     * so curl/wget are not required on Android's /system/bin/sh.
     */
    fun downloadAndInstallUbuntu(onLog: (String) -> Unit): Boolean {
        return try {
            if (!rootfsDir.exists()) rootfsDir.mkdirs()
            val archive = File(context.filesDir, "ubuntu-base.tar.gz")

            if (!isInstalled) {
                onLog("Downloading Ubuntu 24.04 LTS base rootfs (arm64)...\n")
                val conn = (URL(UBUNTU_URL).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 15000
                    readTimeout = 30000
                }
                conn.connect()
                if (conn.responseCode !in 200..299) {
                    onLog("[error] HTTP ${conn.responseCode} while downloading Ubuntu.\n")
                    return false
                }

                val totalBytes = conn.contentLengthLong
                var downloaded = 0L
                var lastPct = -1

                conn.inputStream.use { input ->
                    FileOutputStream(archive).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0) {
                                val pct = ((downloaded * 100) / totalBytes).toInt()
                                if (pct >= lastPct + 10 || pct == 100) {
                                    lastPct = pct
                                    val mb = downloaded / (1024 * 1024)
                                    val totalMb = totalBytes / (1024 * 1024)
                                    onLog("Downloaded $pct% ($mb/$totalMb MB)\n")
                                }
                            }
                        }
                    }
                }
                conn.disconnect()

                onLog("Extracting rootfs (this may take a moment)...\n")
                val tarProcess = ProcessBuilder(
                    "tar", "-xzf", archive.absolutePath, "-C", rootfsDir.absolutePath
                ).redirectErrorStream(true).start()
                tarProcess.waitFor()
                archive.delete()
            } else {
                onLog("Ubuntu rootfs is already installed.\n")
            }

            onLog("Configuring DNS (/etc/resolv.conf)...\n")
            val etcDir = File(rootfsDir, "etc")
            if (!etcDir.exists()) etcDir.mkdirs()
            File(etcDir, "resolv.conf").writeText("nameserver 8.8.8.8\nnameserver 1.1.1.1\n")

            if (isInstalled) {
                onLog("Setup complete! Ubuntu rootfs is ready.\n")
                true
            } else {
                onLog("[warn] Extraction finished, but /bin/bash was not found in rootfs.\n")
                false
            }
        } catch (e: Exception) {
            onLog("[error] Setup failed: ${e.message}\n")
            false
        }
    }

    /**
     * Builds a command to launch an interactive shell.
     * Uses proot if available on the device, otherwise falls back to /system/bin/sh
     * for initial bootstrap and diagnostics.
     */
    fun buildShellCommand(): List<String> {
        val prootBinary = File(context.applicationInfo.nativeLibraryDir, "libproot.so")
        return if (prootBinary.exists() && isInstalled) {
            listOf(
                prootBinary.absolutePath,
                "--link2symlink",
                "-0",
                "-r", rootfsDir.absolutePath,
                "-b", "/dev",
                "-b", "/proc",
                "-b", "/sys",
                "-w", "/root",
                "/usr/bin/env",
                "-i",
                "HOME=/root",
                "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
                "TERM=xterm-256color",
                "/bin/bash",
                "--login"
            )
        } else {
            listOf("/system/bin/sh", "-i")
        }
    }

    @Throws(IOException::class)
    fun startShellProcess(): Process {
        val pb = ProcessBuilder(buildShellCommand())
        pb.directory(context.filesDir)
        pb.redirectErrorStream(true)
        pb.environment()["UBUNTU_ROOTFS"] = rootfsDir.absolutePath
        pb.environment()["SETUP_SCRIPT"] = setupScript.absolutePath
        pb.environment()["PROOT_TMP_DIR"] = context.cacheDir.absolutePath
        val loaderBinary = File(context.applicationInfo.nativeLibraryDir, "libproot-loader.so")
        if (loaderBinary.exists()) {
            pb.environment()["PROOT_LOADER"] = loaderBinary.absolutePath
        }
        return pb.start()
    }
}
