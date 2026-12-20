package br.com.clashcoachai

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

class MainActivity : ComponentActivity() {
    private val captureLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK && result.data != null) {
                val service = Intent(this, CaptureOverlayService::class.java).apply {
                    putExtra(CaptureOverlayService.EXTRA_RESULT_CODE, result.resultCode)
                    putExtra(CaptureOverlayService.EXTRA_DATA, result.data)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(service)
                else startService(service)
                status.text = "Captura autorizada. Painel iniciado."
            } else {
                status.text = "Captura não autorizada."
            }
        }

    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 48, 36, 36)
        }
        val title = TextView(this).apply {
            text = "CLASH COACH AI"
            textSize = 26f
        }
        status = TextView(this).apply {
            text = "Versão 0.1.0 — protótipo de captura e painel"
            textSize = 16f
            setPadding(0, 24, 0, 24)
        }
        val overlayButton = Button(this).apply {
            text = "1. Autorizar janela flutuante"
            setOnClickListener {
                if (Settings.canDrawOverlays(this@MainActivity)) {
                    status.text = "Permissão de janela flutuante já concedida."
                } else {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                    startActivity(intent)
                }
            }
        }
        val startButton = Button(this).apply {
            text = "2. Iniciar captura e painel"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    status.text = "Primeiro autorize a janela flutuante."
                    return@setOnClickListener
                }
                val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                captureLauncher.launch(manager.createScreenCaptureIntent())
            }
        }
        val stopButton = Button(this).apply {
            text = "Parar treinador"
            setOnClickListener {
                stopService(Intent(this@MainActivity, CaptureOverlayService::class.java))
                status.text = "Treinador parado."
            }
        }
        val note = TextView(this).apply {
            text = "Este protótipo não controla o jogo. A captura só começa após sua autorização explícita. O reconhecimento automático das cartas e tropas será desenvolvido na próxima etapa."
            textSize = 14f
            setPadding(0, 28, 0, 0)
        }
        layout.addView(title)
        layout.addView(status)
        layout.addView(overlayButton)
        layout.addView(startButton)
        layout.addView(stopButton)
        layout.addView(note)
        setContentView(layout)
    }
}
