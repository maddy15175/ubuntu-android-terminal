package com.ubuntu.android

import android.content.Context
import java.io.File
import java.io.IOException

/**
 * Manages the Ubuntu 24.04 LTS rootfs environment inside the app's private storage.
 * Uses PRoot userspace emulation so no root access is required.
 */
class UbuntuManager(private val context: Context) {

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
        return pb.start()
    }
}
