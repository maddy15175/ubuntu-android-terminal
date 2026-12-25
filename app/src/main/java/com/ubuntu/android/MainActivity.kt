package com.ubuntu.android

import android.app.AlertDialog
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
import java.io.InputStreamReader
import java.io.OutputStreamWriter

class MainActivity : AppCompatActivity() {

    private lateinit var ubuntuManager: UbuntuManager
    private lateinit var terminalOutput: TextView
    private lateinit var terminalScroll: ScrollView
    private lateinit var isoStatusText: TextView
    private lateinit var commandInput: EditText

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

        findViewById<Button>(R.id.btnUpload).setOnClickListener {
            pickIsoLauncher.launch(arrayOf("*/*"))
        }
        findViewById<Button>(R.id.btnDelete).setOnClickListener {
            showDeleteIsoDialog()
        }
        findViewById<Button>(R.id.btnStart).setOnClickListener { startShell() }
        findViewById<Button>(R.id.btnClear).setOnClickListener { terminalOutput.text = "" }
        findViewById<Button>(R.id.btnSend).setOnClickListener { submitInput() }

        commandInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE) {
                submitInput()
                true
            } else {
                false
            }
        }

        appendOutput("Ubuntu Android Terminal v1.0.4\n")
        appendOutput("Tap 'Upload ISO' to import a Linux image (.iso, .img, .tar.gz).\n")
        appendOutput("Tap 'Delete ISO' to remove uploaded images.\n\n")
        refreshIsoStatus()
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
                    appendOutput("[info] Shell started in linux-images directory.\n")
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
        if (cmd.isNotBlank()) {
            sendCommand(cmd)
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
