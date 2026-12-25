package com.ejemplo.comedor

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.View
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import java.text.Normalizer
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener, RecognitionListener {

    private lateinit var tvEstadoVoz: TextView
    private lateinit var btnSalir: Button
    private lateinit var tvVelocidad: TextView
    private lateinit var sbVelocidad: SeekBar
    private lateinit var tvPausa: TextView
    private lateinit var sbPausa: SeekBar
    private lateinit var spNivel1: Spinner
    private lateinit var etNuevoNivel2: EditText
    private lateinit var btnAddNivel2: Button
    private lateinit var btnDelNivel2: Button
    private lateinit var spNivel2: Spinner
    private lateinit var etNuevaMesa: EditText
    private lateinit var btnAddMesa: Button
    private lateinit var btnDelMesa: Button
    private lateinit var spMesas: Spinner
    private lateinit var etNuevaPersona: EditText
    private lateinit var btnAddPersona: Button
    private lateinit var lvPersonas: ListView

    private val opcionesNivel1 = listOf("DESAYUNO", "COMIDA", "MERIENDA", "CENA")
    private val listaNivel2 = mutableListOf<String>()
    private val listaMesas = mutableListOf<String>()
    private val listaPersonas = mutableListOf<String>()

    private lateinit var adapterNivel2: ArrayAdapter<String>
    private lateinit var adapterMesas: ArrayAdapter<String>
    private lateinit var adapterPersonas: ArrayAdapter<String>

    private var model: Model? = null
    private var speechService: SpeechService? = null
    private lateinit var tts: TextToSpeech
    private lateinit var audioManager: AudioManager
    private var toneGenerator: ToneGenerator? = null
    private var estaHablando = false

    private val colaHabla = ArrayDeque<String>()
    private var pitidoFinalPendiente = false

    private var velocidadVoz = 1.0f
    private var pausaEntreItemsMs = 300L

    private val audioReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            configurarEnrutamientoAudio()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_main)

        enlazarVistas()
        configurarControlesAudio()
        configurarAudioYTTS()
        configurarSelectoresYBotones()
        solicitarPermisos()
    }

    private fun enlazarVistas() {
        tvEstadoVoz = findViewById(R.id.tvEstadoVoz)
        btnSalir = findViewById(R.id.btnSalir)
        tvVelocidad = findViewById(R.id.tvVelocidad)
        sbVelocidad = findViewById(R.id.sbVelocidad)
        tvPausa = findViewById(R.id.tvPausa)
        sbPausa = findViewById(R.id.sbPausa)
        spNivel1 = findViewById(R.id.spNivel1)
        etNuevoNivel2 = findViewById(R.id.etNuevoNivel2)
        btnAddNivel2 = findViewById(R.id.btnAddNivel2)
        btnDelNivel2 = findViewById(R.id.btnDelNivel2)
        spNivel2 = findViewById(R.id.spNivel2)
        etNuevaMesa = findViewById(R.id.etNuevaMesa)
        btnAddMesa = findViewById(R.id.btnAddMesa)
        btnDelMesa = findViewById(R.id.btnDelMesa)
        spMesas = findViewById(R.id.spMesas)
        etNuevaPersona = findViewById(R.id.etNuevaPersona)
        btnAddPersona = findViewById(R.id.btnAddPersona)
        lvPersonas = findViewById(R.id.lvPersonas)
    }

    private fun configurarControlesAudio() {
        val prefs = getSharedPreferences("ComedorDB", Context.MODE_PRIVATE)
        velocidadVoz = prefs.getFloat("velocidad_voz", 1.0f)
        pausaEntreItemsMs = prefs.getLong("pausa_ms", 300L)

        sbVelocidad.progress = ((velocidadVoz - 0.5f) * 10).toInt().coerceIn(0, 15)
        tvVelocidad.text = "Velocidad voz: ${String.format(Locale.US, "%.1f", velocidadVoz)}x"

        sbVelocidad.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                velocidadVoz = 0.5f + (progress * 0.1f)
                tvVelocidad.text = "Velocidad voz: ${String.format(Locale.US, "%.1f", velocidadVoz)}x"
                if (::tts.isInitialized) tts.setSpeechRate(velocidadVoz)
                prefs.edit().putFloat("velocidad_voz", velocidadVoz).apply()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        sbPausa.progress = ((pausaEntreItemsMs - 100L) / 100L).toInt().coerceIn(0, 15)
        tvPausa.text = "Pausa entre nombres: ${String.format(Locale.US, "%.1f", pausaEntreItemsMs / 1000.0)}s"

        sbPausa.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                pausaEntreItemsMs = 100L + (progress * 100L)
                tvPausa.text = "Pausa entre nombres: ${String.format(Locale.US, "%.1f", pausaEntreItemsMs / 1000.0)}s"
                prefs.edit().putLong("pausa_ms", pausaEntreItemsMs).apply()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
    }

    private fun configurarAudioYTTS() {
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val filter = IntentFilter().apply {
            addAction(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED)
            addAction(Intent.ACTION_HEADSET_PLUG)
        }
        registerReceiver(audioReceiver, filter)
        configurarEnrutamientoAudio()

        toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, 100)
        tts = TextToSpeech(this, this)
    }

    private fun configurarSelectoresYBotones() {
        val adapterN1 = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, opcionesNivel1)
        spNivel1.adapter = adapterN1

        adapterNivel2 = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listaNivel2)
        spNivel2.adapter = adapterNivel2

        adapterMesas = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listaMesas)
        spMesas.adapter = adapterMesas

        adapterPersonas = ArrayAdapter(this, android.R.layout.simple_list_item_1, listaPersonas)
        lvPersonas.adapter = adapterPersonas

        spNivel1.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p3: Long) {
                cargarOpcionesNivel2()
            }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        spNivel2.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p3: Long) {
                cargarMesas()
            }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        spMesas.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p3: Long) {
                cargarPersonas()
            }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        btnAddNivel2.setOnClickListener {
            val nueva = etNuevoNivel2.text.toString().trim().uppercase()
            if (nueva.isEmpty()) return@setOnClickListener
            val n1 = spNivel1.selectedItem.toString()
            guardarEnListaPrefs("N2_$n1", nueva)
            etNuevoNivel2.text.clear()
            cargarOpcionesNivel2(seleccionar = nueva)
        }

        btnDelNivel2.setOnClickListener {
            if (listaNivel2.isEmpty()) return@setOnClickListener
            val n1 = spNivel1.selectedItem.toString()
            val n2 = spNivel2.selectedItem.toString()
            borrarDeListaPrefs("N2_$n1", n2)
            cargarOpcionesNivel2()
        }

        btnAddMesa.setOnClickListener {
            if (listaNivel2.isEmpty()) {
                Toast.makeText(this, "Primero añade una opción en Nivel 2", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val numMesa = etNuevaMesa.text.toString().trim()
            if (numMesa.isEmpty()) return@setOnClickListener
            val n1 = spNivel1.selectedItem.toString()
            val n2 = spNivel2.selectedItem.toString()
            val etiquetaMesa = "MESA $numMesa"
            guardarEnListaPrefs("MESAS_${n1}_$n2", etiquetaMesa)
            etNuevaMesa.text.clear()
            cargarMesas(seleccionar = etiquetaMesa)
        }

        btnDelMesa.setOnClickListener {
            if (listaMesas.isEmpty()) return@setOnClickListener
            val n1 = spNivel1.selectedItem.toString()
            val n2 = spNivel2.selectedItem.toString()
            val mesa = spMesas.selectedItem.toString()
            borrarDeListaPrefs("MESAS_${n1}_$n2", mesa)
            cargarMesas()
        }

        btnAddPersona.setOnClickListener {
            if (listaMesas.isEmpty()) {
                Toast.makeText(this, "Primero añade una mesa", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val persona = etNuevaPersona.text.toString().trim()
            if (persona.isEmpty()) return@setOnClickListener
            val n1 = spNivel1.selectedItem.toString()
            val n2 = spNivel2.selectedItem.toString()
            val mesa = spMesas.selectedItem.toString()
            guardarEnListaPrefs("PERS_${n1}_${n2}_$mesa", persona)
            etNuevaPersona.text.clear()
            cargarPersonas()
        }

        lvPersonas.setOnItemClickListener { _, _, position, _ ->
            val persona = listaPersonas[position]
            val n1 = spNivel1.selectedItem.toString()
            val n2 = spNivel2.selectedItem.toString()
            val mesa = spMesas.selectedItem.toString()
            AlertDialog.Builder(this)
                .setTitle("Quitar elemento")
                .setMessage("¿Quitar a $persona de $mesa?")
                .setPositiveButton("Sí") { _, _ ->
                    borrarDeListaPrefs("PERS_${n1}_${n2}_$mesa", persona)
                    cargarPersonas()
                }
                .setNegativeButton("No", null)
                .show()
        }

        btnSalir.setOnClickListener { finishAndRemoveTask() }
        cargarOpcionesNivel2()
    }

    private fun obtenerListaPrefs(clave: String): MutableList<String> {
        val prefs = getSharedPreferences("ComedorDB", Context.MODE_PRIVATE)
        val json = prefs.getString(clave, "[]") ?: "[]"
        val arr = JSONArray(json)
        val res = mutableListOf<String>()
        for (i in 0 until arr.length()) res.add(arr.getString(i))
        return res
    }

    private fun guardarEnListaPrefs(clave: String, valor: String) {
        val lista = obtenerListaPrefs(clave)
        if (!lista.contains(valor)) {
            lista.add(valor)
            val arr = JSONArray(lista)
            getSharedPreferences("ComedorDB", Context.MODE_PRIVATE)
                .edit().putString(clave, arr.toString()).apply()
        }
    }

    private fun borrarDeListaPrefs(clave: String, valor: String) {
        val lista = obtenerListaPrefs(clave)
        lista.remove(valor)
        val arr = JSONArray(lista)
        getSharedPreferences("ComedorDB", Context.MODE_PRIVATE)
            .edit().putString(clave, arr.toString()).apply()
    }

    private fun cargarOpcionesNivel2(seleccionar: String? = null) {
        val n1 = spNivel1.selectedItem.toString()
        listaNivel2.clear()
        listaNivel2.addAll(obtenerListaPrefs("N2_$n1"))
        adapterNivel2.notifyDataSetChanged()
        if (seleccionar != null) {
            val idx = listaNivel2.indexOf(seleccionar)
            if (idx >= 0) spNivel2.setSelection(idx)
        }
        cargarMesas()
    }

    private fun cargarMesas(seleccionar: String? = null) {
        listaMesas.clear()
        if (listaNivel2.isNotEmpty() && spNivel2.selectedItem != null) {
            val n1 = spNivel1.selectedItem.toString()
            val n2 = spNivel2.selectedItem.toString()
            listaMesas.addAll(obtenerListaPrefs("MESAS_${n1}_$n2"))
        }
        adapterMesas.notifyDataSetChanged()
        if (seleccionar != null) {
            val idx = listaMesas.indexOf(seleccionar)
            if (idx >= 0) spMesas.setSelection(idx)
        }
        cargarPersonas()
    }

    private fun cargarPersonas() {
        listaPersonas.clear()
        if (listaNivel2.isNotEmpty() && listaMesas.isNotEmpty() && spMesas.selectedItem != null) {
            val n1 = spNivel1.selectedItem.toString()
            val n2 = spNivel2.selectedItem.toString()
            val mesa = spMesas.selectedItem.toString()
            listaPersonas.addAll(obtenerListaPrefs("PERS_${n1}_${n2}_$mesa"))
        }
        adapterPersonas.notifyDataSetChanged()
    }

    override fun onResult(hypothesis: String?) {
        if (estaHablando || hypothesis.isNullOrEmpty()) return
        val texto = JSONObject(hypothesis).optString("text", "")
        if (texto.isEmpty()) return

        val cmd = normalizarTexto(texto)
        runOnUiThread { actualizarBannerVoz("Escuchado: \"$texto\"") }

        if (cmd.contains("nivel 1") || cmd.contains("nivel uno")) {
            for ((index, opcion) in opcionesNivel1.withIndex()) {
                if (cmd.contains(normalizarTexto(opcion))) {
                    runOnUiThread {
                        spNivel1.setSelection(index)
                        cargarOpcionesNivel2()
                    }
                    hablarSecuencia(listOf("Nivel 1, $opcion"), conPitidoFinal = false)
                    return
                }
            }
        }

        if (cmd.contains("nivel 2") || cmd.contains("nivel dos")) {
            val buscado = cmd.substringAfter("nivel 2").substringAfter("nivel dos").trim()
            if (buscado.isNotEmpty()) {
                for ((index, opcionN2) in listaNivel2.withIndex()) {
                    val normOp = normalizarTexto(opcionN2)
                    if (buscado.contains(normOp) || normOp.contains(buscado)) {
                        runOnUiThread {
                            spNivel2.setSelection(index)
                            cargarMesas()
                        }
                        hablarSecuencia(listOf("Nivel 2, $opcionN2"), conPitidoFinal = false)
                        return
                    }
                }
                hablarSecuencia(listOf("No encuentro $buscado en el nivel 2"), conPitidoFinal = false)
                return
            }
        }

        if (cmd.contains("mesa")) {
            val numeroMesa = extraerNumeroMesa(cmd)
            if (numeroMesa != null) {
                val n1 = spNivel1.selectedItem.toString()
                if (listaNivel2.isEmpty() || spNivel2.selectedItem == null) {
                    hablarSecuencia(listOf("Selecciona primero una opción del nivel 2"), conPitidoFinal = false)
                    return
                }
                val n2 = spNivel2.selectedItem.toString()
                val etiquetaMesa = "MESA $numeroMesa"

                val idxMesa = listaMesas.indexOf(etiquetaMesa)
                if (idxMesa >= 0) {
                    runOnUiThread {
                        spMesas.setSelection(idxMesa)
                        cargarPersonas()
                    }
                }

                val personas = obtenerListaPrefs("PERS_${n1}_${n2}_$etiquetaMesa")
                if (personas.isEmpty()) {
                    hablarSecuencia(listOf("Mesa $numeroMesa, vacía para $n2 en $n1"), conPitidoFinal = true)
                } else {
                    val secuencia = mutableListOf("Mesa $numeroMesa")
                    secuencia.addAll(personas)
                    hablarSecuencia(secuencia, conPitidoFinal = true)
                }
            }
        }
    }

    private fun extraerNumeroMesa(texto: String): String? {
        val mapaNumeros = mapOf(
            "uno" to "1", "una" to "1", "dos" to "2", "tres" to "3",
            "cuatro" to "4", "cinco" to "5", "seis" to "6", "siete" to "7",
            "ocho" to "8", "nueve" to "9", "diez" to "10", "once" to "11",
            "doce" to "12", "trece" to "13", "catorce" to "14", "quince" to "15",
            "veinte" to "20", "treinta" to "30"
        )
        var procesado = texto
        for ((palabra, digito) in mapaNumeros) {
            procesado = procesado.replace(Regex("\\b$palabra\\b"), digito)
        }
        val match = Regex("\\d+").find(procesado)
        return match?.value
    }

    private fun actualizarBannerVoz(extra: String = "") {
        val n1 = if (::spNivel1.isInitialized && spNivel1.selectedItem != null) spNivel1.selectedItem.toString() else ""
        val n2 = if (listaNivel2.isNotEmpty() && spNivel2.selectedItem != null) spNivel2.selectedItem.toString() else "Sin Nivel 2"
        tvEstadoVoz.text = "ACTIVO: $n1 > $n2\n$extra"
    }

    private fun hablarSecuencia(items: List<String>, conPitidoFinal: Boolean) {
        estaHablando = true
        speechService?.setPause(true)
        colaHabla.clear()
        colaHabla.addAll(items)
        pitidoFinalPendiente = conPitidoFinal
        procesarSiguienteDeCola()
    }

    private fun procesarSiguienteDeCola() {
        if (colaHabla.isEmpty()) {
            if (pitidoFinalPendiente) {
                pitidoFinalPendiente = false
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_ACK, 300)
                Handler(Looper.getMainLooper()).postDelayed({
                    finalizarHabla()
                }, 400)
            } else {
                finalizarHabla()
            }
            return
        }

        val siguienteTexto = colaHabla.removeFirst()
        runOnUiThread { actualizarBannerVoz("Diciendo: $siguienteTexto") }

        toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, 160)
        Handler(Looper.getMainLooper()).postDelayed({
            val params = Bundle()
            params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "ItemComedor")
            tts.setSpeechRate(velocidadVoz)
            tts.speak(siguienteTexto, TextToSpeech.QUEUE_FLUSH, params, "ItemComedor")
        }, pausaEntreItemsMs)
    }

    private fun finalizarHabla() {
        estaHablando = false
        speechService?.setPause(false)
        runOnUiThread { actualizarBannerVoz("Escuchando...") }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = Locale("es", "ES")
            tts.setSpeechRate(velocidadVoz)
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    estaHablando = true
                    speechService?.setPause(true)
                }

                override fun onDone(utteranceId: String?) {
                    Handler(Looper.getMainLooper()).post {
                        procesarSiguienteDeCola()
                    }
                }

                override fun onError(utteranceId: String?) {
                    Handler(Looper.getMainLooper()).post {
                        finalizarHabla()
                    }
                }
            })
        }
    }

    private fun solicitarPermisos() {
        val permisos = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permisos.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        val faltantes = permisos.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (faltantes.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, faltantes.toTypedArray(), 200)
        } else {
            cargarModeloVosk()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 200 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            cargarModeloVosk()
        }
    }

    private fun cargarModeloVosk() {
        StorageService.unpack(this, "model-es", "model",
            { modeloCargado ->
                this.model = modeloCargado
                iniciarEscucha()
            },
            { exception ->
                tvEstadoVoz.text = "ERROR MODELO: ${exception.message}"
            }
        )
    }

    private fun iniciarEscucha() {
        val modeloActual = model ?: return
        speechService?.stop()
        speechService?.shutdown()
        val recognizer = Recognizer(modeloActual, 16000.0f)
        speechService = SpeechService(recognizer, 16000.0f)
        speechService?.startListening(this)
        runOnUiThread { actualizarBannerVoz("Escuchando...") }
    }

    override fun onPartialResult(hypothesis: String?) {}
    override fun onFinalResult(hypothesis: String?) { onResult(hypothesis) }
    override fun onError(exception: Exception?) { if (!estaHablando) iniciarEscucha() }
    override fun onTimeout() { if (!estaHablando) iniciarEscucha() }

    @Suppress("DEPRECATION")
    private fun configurarEnrutamientoAudio() {
        val dispositivos = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val hayBluetooth = dispositivos.any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
        }
        val hayCable = dispositivos.any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        if (hayBluetooth) {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            audioManager.isSpeakerphoneOn = false
            audioManager.startBluetoothSco()
            audioManager.isBluetoothScoOn = true
        } else if (hayCable) {
            audioManager.stopBluetoothSco()
            audioManager.isBluetoothScoOn = false
            audioManager.mode = AudioManager.MODE_NORMAL
            audioManager.isSpeakerphoneOn = false
        } else {
            audioManager.stopBluetoothSco()
            audioManager.isBluetoothScoOn = false
            audioManager.mode = AudioManager.MODE_NORMAL
            audioManager.isSpeakerphoneOn = true
        }
    }

    private fun normalizarTexto(texto: String): String {
        val temp = Normalizer.normalize(texto.lowercase(Locale.getDefault()), Normalizer.Form.NFD)
        return Regex("\\p{InCombiningDiacriticalMarks}+").replace(temp, "").trim()
    }

    @Suppress("DEPRECATION")
    override fun onDestroy() {
        unregisterReceiver(audioReceiver)
        speechService?.stop()
        speechService?.shutdown()
        if (::tts.isInitialized) {
            tts.stop()
            tts.shutdown()
        }
        toneGenerator?.release()
        audioManager.stopBluetoothSco()
        audioManager.mode = AudioManager.MODE_NORMAL
        super.onDestroy()
    }
}
