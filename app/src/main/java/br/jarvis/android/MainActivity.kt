package br.jarvis.android

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.WindowManager
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private var gemini: GeminiLive? = null
    private var mic: Mic? = null
    private var speaker: Speaker? = null
    private var on = false

    private lateinit var status: TextView
    private lateinit var button: Button
    private lateinit var keyField: EditText

    private val persona = "Você é o Jarvis, assistente pessoal por voz, no tom de um mordomo " +
        "britânico educado. Responda sempre em português do Brasil, de forma curta. " +
        "Use as ferramentas quando o usuário pedir uma ação. Se uma ação estiver " +
        "desligada nas permissões, avise com uma frase simples."

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val prefs = getSharedPreferences("jarvis", MODE_PRIVATE)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 48)
        }
        root.addView(TextView(this).apply { text = "Jarvis"; textSize = 32f })

        keyField = EditText(this).apply {
            hint = "Chave do Google AI Studio"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(prefs.getString("key", ""))
        }
        root.addView(keyField)

        root.addView(TextView(this).apply { text = "\nPermissões"; textSize = 18f })
        val perms = listOf(
            "apps" to "Abrir e listar apps",
            "web" to "Abrir sites e pesquisar",
            "email" to "Preparar e-mails",
            "ler" to "Ler arquivos da pasta do Jarvis",
            "gravar" to "Criar arquivos na pasta do Jarvis",
        )
        for ((id, label) in perms) {
            root.addView(CheckBox(this).apply {
                text = label
                isChecked = prefs.getBoolean("perm_$id", false)
                setOnCheckedChangeListener { _, v ->
                    prefs.edit().putBoolean("perm_$id", v).apply()
                }
            })
        }

        button = Button(this).apply { text = "Ligar"; setOnClickListener { toggle() } }
        root.addView(button)
        status = TextView(this).apply {
            text = "Desligado"
            textSize = 20f
            gravity = Gravity.CENTER
            setPadding(0, 48, 0, 0)
        }
        root.addView(status)
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun setStatus(s: String) = runOnUiThread { status.text = s }

    private fun toggle() {
        if (on) { stopAll(); return }
        val key = keyField.text.toString().trim()
        if (key.isEmpty()) { setStatus("Cole sua chave primeiro"); return }
        getSharedPreferences("jarvis", MODE_PRIVATE).edit().putString("key", key).apply()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            return
        }
        startAll(key)
    }

    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(code, p, r)
        if (r.isNotEmpty() && r[0] == PackageManager.PERMISSION_GRANTED) toggle()
        else setStatus("Sem permissão de microfone")
    }

    private fun startAll(key: String) {
        val tools = Tools(this)
        val spk = Speaker()
        val g = GeminiLive(
            apiKey = key,
            voice = "Charon",
            systemPrompt = persona,
            tools = Tools.declarations(),
            onAudio = { spk.play(it) },
            onInterrupted = { spk.flush() },
            onToolCall = { n, a -> tools.run(n, a) },
            onStatus = { setStatus(it) },
        )
        speaker = spk
        gemini = g
        mic = Mic { g.sendAudio(it) }.also { it.start() }
        g.connect()
        on = true
        button.text = "Desligar"
    }

    private fun stopAll() {
        mic?.stop(); mic = null
        gemini?.close(); gemini = null
        speaker?.release(); speaker = null
        on = false
        button.text = "Ligar"
        setStatus("Desligado")
    }

    override fun onDestroy() {
        stopAll()
        super.onDestroy()
    }
}
