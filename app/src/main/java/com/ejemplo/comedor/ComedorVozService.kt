package com.ejemplo.comedor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import java.text.Normalizer
import java.util.Locale
class ComedorVozService : Service(), TextToSpeech.OnInitListener, RecognitionListener {

    private var model: Model? = null
    private var speechService: SpeechService? = null
    private lateinit var tts: TextToSpeech
    private lateinit var audioManager: AudioManager
    private var toneGenerator: ToneGenerator? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var estaHablando = false
    private var escuchaPausada = false
    private var usaBluetooth = false
    private val colaHabla = ArrayDeque<Pair<String, Int>>()

    private val opcionesNivel1 = listOf("DESAYUNO", "COMIDA", "MERIENDA", "CENA")
    private var nivel1Actual = "DESAYUNO"
    private var nivel2Actual = ""

    private val audioReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            configurarEnrutamientoAudio()
        }
    }
    override fun onCreate() {
        super.onCreate()
        iniciarNotificacion("Iniciando micrófono...")

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Comedor::VozWakeLock")
        wakeLock?.acquire(12 * 60 * 60 * 1000L)

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val filter = IntentFilter().apply {
            addAction(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED)
            addAction(Intent.ACTION_HEADSET_PLUG)
        }
        registerReceiver(audioReceiver, filter)

        configurarEnrutamientoAudio()
        tts = TextToSpeech(this, this)
        cargarModeloVosk()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = getSharedPreferences("ComedorDB", Context.MODE_PRIVATE)
        nivel1Actual = prefs.getString("SEL_N1", "DESAYUNO") ?: "DESAYUNO"
        nivel2Actual = prefs.getString("SEL_N2", "") ?: ""

        if (intent?.action == "RECARGAR_GRAMATICA" && model != null) {
            iniciarEscuchaConGramatica()
        }
        return START_STICKY
    }
    @Suppress("DEPRECATION")
    private fun configurarEnrutamientoAudio() {
        val dispositivos = audioManager.getDevices(AudioManager.GET_DEVICES_ALL)
        val btDevice = dispositivos.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
        }
        val wiredDevice = dispositivos.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }

        toneGenerator?.release()

        if (btDevice != null) {
            usaBluetooth = true
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            audioManager.isSpeakerphoneOn = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.setCommunicationDevice(btDevice)
            } else {
                audioManager.startBluetoothSco()
                audioManager.isBluetoothScoOn = true
            }
            toneGenerator = ToneGenerator(AudioManager.STREAM_VOICE_CALL, 100)
        } else if (wiredDevice != null) {
            usaBluetooth = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                audioManager.stopBluetoothSco()
                audioManager.isBluetoothScoOn = false
            }
            audioManager.mode = AudioManager.MODE_NORMAL
            audioManager.isSpeakerphoneOn = false
            toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, 100)
        } else {
            usaBluetooth = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                audioManager.stopBluetoothSco()
                audioManager.isBluetoothScoOn = false
            }
            audioManager.mode = AudioManager.MODE_NORMAL
            audioManager.isSpeakerphoneOn = true
            toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, 100)
        }
    }
    private fun obtenerListaPrefs(clave: String): MutableList<String> {
        val prefs = getSharedPreferences("ComedorDB", Context.MODE_PRIVATE)
        val json = prefs.getString(clave, "[]") ?: "[]"
        val arr = JSONArray(json)
        val res = mutableListOf<String>()
        for (i in 0 until arr.length()) res.add(arr.getString(i))
        return res
    }

    private fun cargarModeloVosk() {
        StorageService.unpack(this, "model-es", "model",
            { modeloCargado ->
                this.model = modeloCargado
                iniciarEscuchaConGramatica()
            },
            { exception ->
                enviarEstadoUI("ERROR MODELO: ${exception.message}")
            }
        )
    }
    private fun iniciarEscuchaConGramatica() {
        val modeloActual = model ?: return
        try {
            speechService?.stop()
            speechService?.shutdown()

            val vocabulario = JSONArray()
            val palabrasBase = listOf(
                "parar", "seguir", "escucha",
                "nivel", "uno", "dos", "desayuno", "comida", "merienda", "cena",
                "mesa", "numero", "tres", "cuatro", "cinco", "seis", "siete",
                "ocho", "nueve", "diez", "once", "doce", "trece", "catorce",
                "quince", "dieciseis", "diecisiete", "dieciocho", "diecinueve",
                "veinte", "veintiuno", "veintidos", "veintitres", "veinticuatro", "veinticinco"
            )
            for (p in palabrasBase) vocabulario.put(p)

            for (n1 in opcionesNivel1) {
                for (op in obtenerListaPrefs("N2_$n1")) {
                    val norm = normalizarTexto(op)
                    if (norm.isNotEmpty()) {
                        vocabulario.put(norm)
                        for (parte in norm.split(" ")) {
                            if (parte.isNotBlank()) vocabulario.put(parte)
                        }
                    }
                }
            }
            vocabulario.put("[unk]")

            val recognizer = Recognizer(modeloActual, 16000.0f, vocabulario.toString())
            speechService = SpeechService(recognizer, 16000.0f)
            speechService?.startListening(this)
            actualizarNotificacionYUI()
        } catch (e: Exception) {
            enviarEstadoUI("ERROR MICRO: ${e.message}")
        }
    }
    override fun onResult(hypothesis: String?) {
        if (estaHablando || hypothesis.isNullOrEmpty()) return
        val texto = JSONObject(hypothesis).optString("text", "")
        if (texto.isEmpty() || texto == "[unk]") return

        val cmd = normalizarTexto(texto)

        if (cmd.contains("parar escucha")) {
            if (!escuchaPausada) {
                escuchaPausada = true
                hablarUnico("Escucha pausada", ToneGenerator.TONE_PROP_NACK)
            }
            return
        }

        if (cmd.contains("seguir escucha")) {
            if (escuchaPausada) {
                escuchaPausada = false
                hablarUnico("Escucha activada", ToneGenerator.TONE_PROP_ACK)
            }
            return
        }

        if (escuchaPausada) return

        val prefs = getSharedPreferences("ComedorDB", Context.MODE_PRIVATE)
        nivel1Actual = prefs.getString("SEL_N1", "DESAYUNO") ?: "DESAYUNO"
        nivel2Actual = prefs.getString("SEL_N2", "") ?: ""
        if (cmd.contains("nivel 1") || cmd.contains("nivel uno") || cmd.contains("nivel 2") || cmd.contains("nivel dos")) {
            val esNivel2 = cmd.contains("nivel 2") || cmd.contains("nivel dos")
            if (!esNivel2) {
                for (opcion in opcionesNivel1) {
                    if (cmd.contains(normalizarTexto(opcion))) {
                        nivel1Actual = opcion
                        val listaN2 = obtenerListaPrefs("N2_$nivel1Actual")
                        nivel2Actual = if (listaN2.isNotEmpty()) listaN2[0] else ""
                        prefs.edit().putString("SEL_N1", nivel1Actual).putString("SEL_N2", nivel2Actual).apply()
                        notificarCambioUI()
                        hablarUnico("Nivel 1, $opcion")
                        return
                    }
                }
            } else {
                val buscado = cmd.substringAfter("nivel 2").substringAfter("nivel dos").trim()
                val listaN2 = obtenerListaPrefs("N2_$nivel1Actual")
                if (buscado.isNotEmpty()) {
                    for (opcionN2 in listaN2) {
                        val normOp = normalizarTexto(opcionN2)
                        if (buscado.contains(normOp) || normOp.contains(buscado)) {
                            nivel2Actual = opcionN2
                            prefs.edit().putString("SEL_N2", nivel2Actual).apply()
                            notificarCambioUI()
                            hablarUnico("Nivel 2, $opcionN2")
                            return
                        }
                    }
                    hablarUnico("No encuentro $buscado en nivel 2")
                    return
                }
            }
        }
        if (cmd.contains("mesa")) {
            val numeroMesa = extraerNumeroMesa(cmd)
            if (numeroMesa != null) {
                if (nivel2Actual.isEmpty()) {
                    hablarUnico("Selecciona primero una opción del nivel 2")
                    return
                }
                val etiquetaMesa = "MESA $numeroMesa"
                prefs.edit().putString("SEL_MESA", etiquetaMesa).apply()
                notificarCambioUI()

                val personas = obtenerListaPrefs("PERS_${nivel1Actual}_${nivel2Actual}_$etiquetaMesa")
                if (personas.isEmpty()) {
                    hablarUnico("Mesa $numeroMesa vacía para $nivel2Actual")
                } else {
                    hablarListaConPitidos("Mesa $numeroMesa", personas)
                }
            }
        }
    }

    private fun hablarUnico(mensaje: String, tono: Int = ToneGenerator.TONE_PROP_ACK) {
        colaHabla.clear()
        colaHabla.add(Pair(mensaje, tono))
        iniciarColaHabla()
    }

    private fun hablarListaConPitidos(cabeceraMesa: String, personas: List<String>) {
        colaHabla.clear()
        colaHabla.add(Pair(cabeceraMesa, ToneGenerator.TONE_PROP_BEEP))
        for (persona in personas) {
            colaHabla.add(Pair(persona, ToneGenerator.TONE_PROP_BEEP))
        }
        colaHabla.add(Pair("", ToneGenerator.TONE_PROP_ACK))
        iniciarColaHabla()
    }
    private fun iniciarColaHabla() {
        estaHablando = true
        speechService?.setPause(true)
        procesarSiguienteDeCola()
    }

    private fun procesarSiguienteDeCola() {
        if (colaHabla.isEmpty()) {
            estaHablando = false
            speechService?.setPause(false)
            actualizarNotificacionYUI()
            return
        }

        val prefs = getSharedPreferences("ComedorDB", Context.MODE_PRIVATE)
        val velocidad = prefs.getFloat("velocidad_voz", 1.0f)
        val pausaMs = prefs.getLong("pausa_ms", 300L)
        if (::tts.isInitialized) tts.setSpeechRate(velocidad)

        val (texto, tipoTono) = colaHabla.removeFirst()

        if (texto.isEmpty()) {
            toneGenerator?.startTone(tipoTono, 250)
            Handler(Looper.getMainLooper()).postDelayed({ procesarSiguienteDeCola() }, 300)
            return
        }

        toneGenerator?.startTone(tipoTono, 160)
        Handler(Looper.getMainLooper()).postDelayed({
            val params = Bundle()
            params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "ItemComedor")
            if (usaBluetooth) {
                params.putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_VOICE_CALL)
            }
            tts.speak(texto, TextToSpeech.QUEUE_FLUSH, params, "ItemComedor")
        }, pausaMs)
    }
    private fun extraerNumeroMesa(texto: String): String? {
        val mapaNumeros = mapOf(
            "uno" to "1", "una" to "1", "dos" to "2", "tres" to "3",
            "cuatro" to "4", "cinco" to "5", "seis" to "6", "siete" to "7",
            "ocho" to "8", "nueve" to "9", "diez" to "10", "once" to "11",
            "doce" to "12", "trece" to "13", "catorce" to "14", "quince" to "15",
            "dieciseis" to "16", "diecisiete" to "17", "dieciocho" to "18", "diecinueve" to "19",
            "veinte" to "20", "veintiuno" to "21", "veintidos" to "22", "veintitres" to "23",
            "veinticuatro" to "24", "veinticinco" to "25"
        )
        var procesado = texto
        for ((palabra, digito) in mapaNumeros) {
            procesado = procesado.replace(Regex("\\b$palabra\\b"), digito)
        }
        return Regex("\\d+").find(procesado)?.value
    }

    private fun normalizarTexto(texto: String): String {
        val temp = Normalizer.normalize(texto.lowercase(Locale.getDefault()), Normalizer.Form.NFD)
        return Regex("\\p{InCombiningDiacriticalMarks}+").replace(temp, "").trim()
    }

    private fun actualizarNotificacionYUI() {
        val estado = if (escuchaPausada) "EN PAUSA (Di 'Seguir escucha')" else "Escuchando ($nivel1Actual > $nivel2Actual)"
        iniciarNotificacion(estado)
        enviarEstadoUI("ACTIVO: $nivel1Actual > $nivel2Actual\n$estado")
    }

     private fun enviarEstadoUI(texto: String) {
        val i = Intent("COMEDOR_ESTADO_VOZ")
        i.setPackage(packageName)
        i.putExtra("estado", texto)
        sendBroadcast(i)
    }

    private fun notificarCambioUI() {
        val i = Intent("COMEDOR_REFRESCAR_UI")
        i.setPackage(packageName)
        sendBroadcast(i)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = Locale("es", "ES")
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    Handler(Looper.getMainLooper()).post { procesarSiguienteDeCola() }
                }
                override fun onError(utteranceId: String?) {
                    Handler(Looper.getMainLooper()).post { procesarSiguienteDeCola() }
                }
            })
        }
    }

    override fun onPartialResult(hypothesis: String?) {}
    override fun onFinalResult(hypothesis: String?) { onResult(hypothesis) }
    override fun onError(exception: Exception?) { if (!estaHablando) iniciarEscuchaConGramatica() }
    override fun onTimeout() { if (!estaHablando) iniciarEscuchaConGramatica() }

    private fun iniciarNotificacion(texto: String) {
        val channelId = "canal_comedor_voz"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Escucha Comedor", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("COMEDOR Activo")
            .setContentText(texto)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()
        startForeground(1, notification)
    }

    @Suppress("DEPRECATION")
    override fun onDestroy() {
        colaHabla.clear()
        try { unregisterReceiver(audioReceiver) } catch (e: Exception) {}
        try {
            speechService?.stop()
            speechService?.shutdown()
        } catch (e: Exception) {}
        try {
            if (::tts.isInitialized) {
                tts.stop()
                tts.shutdown()
            }
        } catch (e: Exception) {}
        try { toneGenerator?.release() } catch (e: Exception) {}
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                audioManager.stopBluetoothSco()
                audioManager.isBluetoothScoOn = false
            }
            audioManager.mode = AudioManager.MODE_NORMAL
        } catch (e: Exception) {}
        try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (e: Exception) {}
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
