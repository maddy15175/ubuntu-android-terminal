package com.ubuntu.android

import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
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
    private lateinit var commandInput: EditText

    private var shellProcess: Process? = null
    private var shellWriter: BufferedWriter? = null
    private val uiScope = CoroutineScope(Dispatchers.Main + Job())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        ubuntuManager = UbuntuManager(this)
        ubuntuManager.prepareAssets()

        terminalOutput = findViewById(R.id.terminalOutput)
        terminalScroll = findViewById(R.id.terminalScroll)
        commandInput = findViewById(R.id.commandInput)

        findViewById<Button>(R.id.btnStart).setOnClickListener { startShell() }
        findViewById<Button>(R.id.btnSetup).setOnClickListener { runSetup() }
        findViewById<Button>(R.id.btnGui).setOnClickListener {
            sendCommand("apt update && apt install -y xfce4 xfce4-goodies tigervnc-standalone-server && vncserver :1 -geometry 1280x720")
        }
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

        appendOutput("Ubuntu Android Terminal v1.0.2\n")
        appendOutput("Status: ${if (ubuntuManager.isInstalled) "Ubuntu rootfs detected" else "Not installed (tap Setup)"}\n")
        appendOutput("Tap 'Start Shell' to begin.\n\n")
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
                    appendOutput("[info] Shell started.\n")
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

    private fun runSetup() {
        appendOutput("=== Ubuntu Android Terminal Setup ===\n")
        uiScope.launch(Dispatchers.IO) {
            val ok = ubuntuManager.downloadAndInstallUbuntu { msg ->
                uiScope.launch(Dispatchers.Main) { appendOutput(msg) }
            }
            if (ok) {
                withContext(Dispatchers.Main) {
                    appendOutput("[info] Tap 'Start Shell' to launch.\n")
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
                    appendOutput("[warn] No active shell. Tap 'Start Shell' first.\n")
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
