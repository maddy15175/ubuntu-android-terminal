package com.ubuntu.android

import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter

class MainActivity : AppCompatActivity() {

    private lateinit var ubuntuManager: UbuntuManager
    private lateinit var terminalOutput: TextView
    private lateinit var terminalScroll: ScrollView
    private lateinit var isoStatusText: TextView
    private lateinit var commandInput: EditText
    private lateinit var keyCtrl: Button
    private lateinit var keyAlt: Button

    private var ctrlActive = false
    private var altActive = false
    private var shellProcess: Process? = null
    private var shellWriter: BufferedWriter? = null
    private val uiScope = CoroutineScope(Dispatchers.Main + Job())

    private val pickIsoLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            uiScope.launch(Dispatchers.IO) {
                ubuntuManager.importImage(uri) { msg ->
                    uiScope.launch(Dispatchers.Main) { appendOutput(msg) }
                }
                withContext(Dispatchers.Main) { refreshIsoStatus() }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        ubuntuManager = UbuntuManager(this)

        terminalOutput = findViewById(R.id.terminalOutput)
        terminalScroll = findViewById(R.id.terminalScroll)
        isoStatusText = findViewById(R.id.isoStatusText)
        commandInput = findViewById(R.id.commandInput)
        keyCtrl = findViewById(R.id.keyCtrl)
        keyAlt = findViewById(R.id.keyAlt)

        findViewById<Button>(R.id.btnUpload).setOnClickListener {
            pickIsoLauncher.launch(arrayOf("*/*"))
        }
        findViewById<Button>(R.id.btnBoot).setOnClickListener {
            runDirectUbuntu()
        }
        findViewById<Button>(R.id.btnDelete).setOnClickListener {
            showDeleteIsoDialog()
        }
        findViewById<Button>(R.id.btnStart).setOnClickListener { startShell() }
        findViewById<Button>(R.id.btnClear).setOnClickListener { terminalOutput.text = "" }
        findViewById<Button>(R.id.btnSend).setOnClickListener { submitInput() }

        setupExtraKeys()

        commandInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE) {
                submitInput()
                true
            } else {
                false
            }
        }

        appendOutput("Ubuntu Android Terminal v1.0.7\n")
        appendOutput("Tap 'Boot' to directly download & run Ubuntu from GitHub (no upload needed).\n\n")
        refreshIsoStatus()
        startShell()
    }

    private fun setupExtraKeys() {
        findViewById<Button>(R.id.keyEsc).setOnClickListener { sendRaw("\u001b") }
        findViewById<Button>(R.id.keyTab).setOnClickListener { sendRaw("\t") }
        findViewById<Button>(R.id.keyCtrlC).setOnClickListener {
            sendRaw("\u0003")
            appendOutput("^C\n")
        }
        findViewById<Button>(R.id.keyUp).setOnClickListener { sendRaw("\u001b[A") }
        findViewById<Button>(R.id.keyDown).setOnClickListener { sendRaw("\u001b[B") }
        findViewById<Button>(R.id.keyLeft).setOnClickListener { sendRaw("\u001b[D") }
        findViewById<Button>(R.id.keyRight).setOnClickListener { sendRaw("\u001b[C") }
        findViewById<Button>(R.id.keyHome).setOnClickListener { sendRaw("\u001b[H") }
        findViewById<Button>(R.id.keyEnd).setOnClickListener { sendRaw("\u001b[F") }

        findViewById<Button>(R.id.keyPipe).setOnClickListener { appendInput("|") }
        findViewById<Button>(R.id.keySlash).setOnClickListener { appendInput("/") }
        findViewById<Button>(R.id.keyDash).setOnClickListener { appendInput("-") }
        findViewById<Button>(R.id.keyTilde).setOnClickListener { appendInput("~") }

        keyCtrl.setOnClickListener {
            ctrlActive = !ctrlActive
            keyCtrl.setTextColor(if (ctrlActive) Color.parseColor("#E95420") else Color.parseColor("#E6EDF3"))
        }
        keyAlt.setOnClickListener {
            altActive = !altActive
            keyAlt.setTextColor(if (altActive) Color.parseColor("#E95420") else Color.parseColor("#E6EDF3"))
        }
    }

    private fun appendInput(ch: String) {
        val pos = commandInput.selectionStart.coerceAtLeast(0)
        commandInput.text.insert(pos, ch)
    }

    private fun refreshIsoStatus() {
        val images = ubuntuManager.listImages()
        if (images.isEmpty()) {
            isoStatusText.text = "Uploaded Images: None"
        } else {
            val summary = images.joinToString("\n") { file ->
                val mb = String.format("%.2f", file.length() / (1024.0 * 1024.0))
                "• ${file.name} ($mb MB)"
            }
            isoStatusText.text = "Uploaded Images (${images.size}):\n$summary"
        }
    }

    private fun runDirectUbuntu() {
        appendOutput("=== Direct Ubuntu Setup (GitHub Release) ===\n")
        uiScope.launch(Dispatchers.IO) {
            val ok = ubuntuManager.downloadAndExtractFromGitHub { msg ->
                uiScope.launch(Dispatchers.Main) { appendOutput(msg) }
            }
            if (ok) {
                withContext(Dispatchers.Main) {
                    shellProcess?.destroy()
                    shellProcess = null
                    shellWriter = null
                    startShell()
                }
            }
        }
    }

    private fun showBootDialog() {
        val images = ubuntuManager.listImages()
        if (images.isEmpty()) {
            appendOutput("[warn] No Linux image uploaded yet. Tap 'Upload ISO' first.\n")
            return
        }
        val labels = images.map { file ->
            val mb = String.format("%.2f", file.length() / (1024.0 * 1024.0))
            "${file.name} ($mb MB)"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Boot / Inspect Linux Image")
            .setItems(labels) { _, which ->
                bootImage(images[which])
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun bootImage(file: File) {
        val name = file.name.lowercase()
        appendOutput("=== Booting '${file.name}' ===\n")
        when {
            name.endsWith(".tar.gz") || name.endsWith(".tgz") -> {
                appendOutput("[info] Rootfs archive detected. Extracting into ubuntu-rootfs...\n")
                sendCommand("tar -xzf \"${file.absolutePath}\" -C \"${ubuntuManager.rootfsDir.absolutePath}\" && ls -la \"${ubuntuManager.rootfsDir.absolutePath}\"")
                appendOutput("[note] Full rootfs chroot requires PRoot (libproot.so) bundled in the APK.\n")
            }
            name.endsWith(".iso") -> {
                appendOutput("[info] ISO image detected (${file.length() / (1024 * 1024)} MB).\n")
                appendOutput("[note] Booting a raw .iso requires a VM emulator (QEMU: qemu-system-aarch64 / qemu-system-x86_64) bundled in the APK.\n")
                appendOutput("[info] Inspecting image file in shell:\n")
                sendCommand("ls -lh \"${file.absolutePath}\"")
            }
            else -> {
                appendOutput("[info] Image ready at: ${file.absolutePath}\n")
                sendCommand("ls -lh \"${file.absolutePath}\"")
            }
        }
    }

    private fun showDeleteIsoDialog() {
        val images = ubuntuManager.listImages()
        if (images.isEmpty()) {
            appendOutput("[info] No uploaded ISO/images to delete.\n")
            return
        }

        val labels = images.map { file ->
            val mb = String.format("%.2f", file.length() / (1024.0 * 1024.0))
            "${file.name} ($mb MB)"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Delete Linux Image / ISO")
            .setItems(labels) { _, which ->
                val target = images[which]
                if (ubuntuManager.deleteImage(target)) {
                    appendOutput("[info] Deleted '${target.name}'.\n")
                } else {
                    appendOutput("[error] Failed to delete '${target.name}'.\n")
                }
                refreshIsoStatus()
            }
            .setNeutralButton("Delete All") { _, _ ->
                val count = ubuntuManager.deleteAllImages()
                appendOutput("[info] Deleted $count uploaded image(s).\n")
                refreshIsoStatus()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun startShell() {
        if (shellProcess != null) {
            appendOutput("[info] Shell already running.\n")
            return
        }
        uiScope.launch(Dispatchers.IO) {
            try {
                val proc = ubuntuManager.startShellProcess()
                shellProcess = proc
                shellWriter = BufferedWriter(OutputStreamWriter(proc.outputStream))
                withContext(Dispatchers.Main) {
                    appendOutput("[info] Shell started in ${ubuntuManager.imagesDir.name}/\n")
                }
                val reader = BufferedReader(InputStreamReader(proc.inputStream))
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val outLine = line + "\n"
                    withContext(Dispatchers.Main) { appendOutput(outLine) }
                }
                withContext(Dispatchers.Main) {
                    appendOutput("\n[info] Shell exited (code ${proc.waitFor()}).\n")
                    shellProcess = null
                    shellWriter = null
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    appendOutput("[error] ${e.message}\n")
                }
            }
        }
    }

    private fun submitInput() {
        val cmd = commandInput.text.toString()
        commandInput.text.clear()
        if (ctrlActive && cmd.length == 1) {
            val ch = cmd[0].lowercaseChar()
            if (ch in 'a'..'z') {
                val ctrlChar = (ch.code - 'a'.code + 1).toChar()
                sendRaw(ctrlChar.toString())
                appendOutput("^${ch.uppercaseChar()}\n")
            }
            ctrlActive = false
            keyCtrl.setTextColor(Color.parseColor("#E6EDF3"))
            return
        }
        if (altActive && cmd.isNotEmpty()) {
            sendRaw("\u001b$cmd")
            altActive = false
            keyAlt.setTextColor(Color.parseColor("#E6EDF3"))
            return
        }
        if (cmd.isNotBlank()) {
            sendCommand(cmd)
        } else {
            sendRaw("\n")
        }
    }

    private fun sendRaw(seq: String) {
        uiScope.launch(Dispatchers.IO) {
            try {
                shellWriter?.apply {
                    write(seq)
                    flush()
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun sendCommand(cmd: String) {
        appendOutput("$ $cmd\n")
        uiScope.launch(Dispatchers.IO) {
            try {
                shellWriter?.apply {
                    write(cmd)
                    newLine()
                    flush()
                } ?: withContext(Dispatchers.Main) {
                    appendOutput("[warn] No active shell. Tap 'Shell' first.\n")
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    appendOutput("[error] Failed to send command: ${e.message}\n")
                }
            }
        }
    }

    private fun appendOutput(text: String) {
        terminalOutput.append(text)
        terminalScroll.post { terminalScroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    override fun onDestroy() {
        super.onDestroy()
        shellProcess?.destroy()
    }
}
