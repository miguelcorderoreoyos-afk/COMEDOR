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
import kotlin.system.exitProcess 
class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener, RecognitionListener {

    private lateinit var tvEstadoVoz: TextView
    private lateinit var btnSalir: Button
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
    private var escuchaPausada = false
    private var velocidadVoz = 1.0f
    private var pausaEntreItemsMs = 300L
    private val colaHabla = ArrayDeque<Pair<String, Int>>()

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
        configurarAudioYTTS()
        configurarSelectoresYBotones()
        solicitarPermisos()
    }

    private fun enlazarVistas() {
        tvEstadoVoz = findViewById(R.id.tvEstadoVoz)
        btnSalir = findViewById(R.id.btnSalir)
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
        val prefs = getSharedPreferences("ComedorDB", Context.MODE_PRIVATE)
        velocidadVoz = prefs.getFloat("velocidad_voz", 1.0f)
        pausaEntreItemsMs = prefs.getLong("pausa_ms", 300L)

        val tvVelocidad = findViewById<TextView>(R.id.tvVelocidad)
        val sbVelocidad = findViewById<SeekBar>(R.id.sbVelocidad)
        val tvPausa = findViewById<TextView>(R.id.tvPausa)
        val sbPausa = findViewById<SeekBar>(R.id.sbPausa)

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
                iniciarEscuchaConGramatica()
            }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        spNivel2.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p3: Long) {
                cargarMesas()
                actualizarBannerVoz()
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
            val n1 = spNivel1.selectedItem?.toString() ?: return@setOnClickListener
            guardarEnListaPrefs("N2_$n1", nueva)
            etNuevoNivel2.text.clear()
            cargarOpcionesNivel2(seleccionar = nueva)
            iniciarEscuchaConGramatica()
        }

        btnDelNivel2.setOnClickListener {
            if (listaNivel2.isEmpty()) return@setOnClickListener
            val n1 = spNivel1.selectedItem?.toString() ?: return@setOnClickListener
            val pos = spNivel2.selectedItemPosition
            if (pos in listaNivel2.indices) {
                val n2 = listaNivel2[pos]
                borrarDeListaPrefs("N2_$n1", n2)
                cargarOpcionesNivel2()
                iniciarEscuchaConGramatica()
                Toast.makeText(this, "Opción $n2 eliminada", Toast.LENGTH_SHORT).show()
            }
        }
        btnAddMesa.setOnClickListener {
            if (listaNivel2.isEmpty()) {
                Toast.makeText(this, "Primero añade una opción en Nivel 2", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val numMesa = etNuevaMesa.text.toString().trim()
            if (numMesa.isEmpty()) return@setOnClickListener
            val n1 = spNivel1.selectedItem?.toString() ?: return@setOnClickListener
            val posN2 = spNivel2.selectedItemPosition
            if (posN2 !in listaNivel2.indices) return@setOnClickListener
            val n2 = listaNivel2[posN2]
            val etiquetaMesa = "MESA $numMesa"
            guardarEnListaPrefs("MESAS_${n1}_$n2", etiquetaMesa)
            etNuevaMesa.text.clear()
            cargarMesas(seleccionar = etiquetaMesa)
        }

        btnDelMesa.setOnClickListener {
            if (listaMesas.isEmpty() || listaNivel2.isEmpty()) return@setOnClickListener
            val n1 = spNivel1.selectedItem?.toString() ?: return@setOnClickListener
            val posN2 = spNivel2.selectedItemPosition
            val posMesa = spMesas.selectedItemPosition
            if (posN2 in listaNivel2.indices && posMesa in listaMesas.indices) {
                val n2 = listaNivel2[posN2]
                val mesa = listaMesas[posMesa]
                borrarDeListaPrefs("MESAS_${n1}_$n2", mesa)
                cargarMesas()
                Toast.makeText(this, "$mesa eliminada", Toast.LENGTH_SHORT).show()
            }
        }

        btnAddPersona.setOnClickListener {
            if (listaMesas.isEmpty() || listaNivel2.isEmpty()) {
                Toast.makeText(this, "Primero añade una mesa", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val persona = etNuevaPersona.text.toString().trim()
            if (persona.isEmpty()) return@setOnClickListener
            val n1 = spNivel1.selectedItem?.toString() ?: return@setOnClickListener
            val posN2 = spNivel2.selectedItemPosition
            val posMesa = spMesas.selectedItemPosition
            if (posN2 in listaNivel2.indices && posMesa in listaMesas.indices) {
                val n2 = listaNivel2[posN2]
                val mesa = listaMesas[posMesa]
                guardarEnListaPrefs("PERS_${n1}_${n2}_$mesa", persona)
                etNuevaPersona.text.clear()
                cargarPersonas()
            }
        }

        lvPersonas.setOnItemClickListener { _, _, position, _ ->
            if (position !in listaPersonas.indices) return@setOnItemClickListener
            val persona = listaPersonas[position]
            val n1 = spNivel1.selectedItem?.toString() ?: return@setOnItemClickListener
            val posN2 = spNivel2.selectedItemPosition
            val posMesa = spMesas.selectedItemPosition
            if (posN2 !in listaNivel2.indices || posMesa !in listaMesas.indices) return@setOnItemClickListener
            val n2 = listaNivel2[posN2]
            val mesa = listaMesas[posMesa]

            AlertDialog.Builder(this)
                .setTitle("Quitar persona")
                .setMessage("¿Quitar a $persona de $mesa?")
                .setPositiveButton("Sí") { _, _ ->
                    borrarDeListaPrefs("PERS_${n1}_${n2}_$mesa", persona)
                    cargarPersonas()
                }
                .setNegativeButton("No", null)
                .show()
        }

        btnSalir.setOnClickListener {
            cerrarAppPorCompleto()
        }

        cargarOpcionesNivel2()
    }
    private fun cerrarAppPorCompleto() {
        colaHabla.clear()
        try {
            speechService?.stop()
            speechService?.shutdown()
            speechService = null
        } catch (e: Exception) { e.printStackTrace() }
        try {
            if (::tts.isInitialized) {
                tts.stop()
                tts.shutdown()
            }
        } catch (e: Exception) { e.printStackTrace() }
        finishAndRemoveTask()
        Handler(Looper.getMainLooper()).postDelayed({
            exitProcess(0)
        }, 200)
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
        val n1 = spNivel1.selectedItem?.toString() ?: return
        listaNivel2.clear()
        listaNivel2.addAll(obtenerListaPrefs("N2_$n1"))
        adapterNivel2.notifyDataSetChanged()
        if (listaNivel2.isNotEmpty()) {
            val idx = if (seleccionar != null) listaNivel2.indexOf(seleccionar).coerceAtLeast(0) else 0
            spNivel2.setSelection(idx)
        }
        cargarMesas()
        actualizarBannerVoz()
    }

    private fun cargarMesas(seleccionar: String? = null) {
        listaMesas.clear()
        val posN2 = spNivel2.selectedItemPosition
        if (listaNivel2.isNotEmpty() && posN2 in listaNivel2.indices) {
            val n1 = spNivel1.selectedItem?.toString() ?: return
            val n2 = listaNivel2[posN2]
            listaMesas.addAll(obtenerListaPrefs("MESAS_${n1}_$n2"))
        }
        adapterMesas.notifyDataSetChanged()
        if (listaMesas.isNotEmpty()) {
            val idx = if (seleccionar != null) listaMesas.indexOf(seleccionar).coerceAtLeast(0) else 0
            spMesas.setSelection(idx)
        }
        cargarPersonas()
    }

    private fun cargarPersonas() {
        listaPersonas.clear()
        val posN2 = spNivel2.selectedItemPosition
        val posMesa = spMesas.selectedItemPosition
        if (listaNivel2.isNotEmpty() && listaMesas.isNotEmpty() && posN2 in listaNivel2.indices && posMesa in listaMesas.indices) {
            val n1 = spNivel1.selectedItem?.toString() ?: return
            val n2 = listaNivel2[posN2]
            val mesa = listaMesas[posMesa]
            listaPersonas.addAll(obtenerListaPrefs("PERS_${n1}_${n2}_$mesa"))
        }
        adapterPersonas.notifyDataSetChanged()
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
            runOnUiThread { actualizarBannerVoz() }
        } catch (e: Exception) {
            e.printStackTrace()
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

        runOnUiThread { actualizarBannerVoz("Escuchado: \"$texto\"") }

        if (cmd.contains("nivel 1") || cmd.contains("nivel uno") || cmd.contains("nivel 2") || cmd.contains("nivel dos")) {
            val esNivel2 = cmd.contains("nivel 2") || cmd.contains("nivel dos")
            if (!esNivel2) {
                for ((index, opcion) in opcionesNivel1.withIndex()) {
                    if (cmd.contains(normalizarTexto(opcion))) {
                        runOnUiThread {
                            spNivel1.setSelection(index)
                            cargarOpcionesNivel2()
                        }
                        hablarUnico("Nivel 1, $opcion")
                        return
                    }
                }
            } else {
                val buscado = cmd.substringAfter("nivel 2").substringAfter("nivel dos").trim()
                if (buscado.isNotEmpty()) {
                    for ((index, opcionN2) in listaNivel2.withIndex()) {
                        val normOp = normalizarTexto(opcionN2)
                        if (buscado.contains(normOp) || normOp.contains(buscado)) {
                            runOnUiThread {
                                spNivel2.setSelection(index)
                                cargarMesas()
                            }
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
                val n1 = spNivel1.selectedItem?.toString() ?: return
                val posN2 = spNivel2.selectedItemPosition
                if (listaNivel2.isEmpty() || posN2 !in listaNivel2.indices) {
                    hablarUnico("Selecciona primero una opción del nivel 2")
                    return
                }
                val n2 = listaNivel2[posN2]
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
                    hablarUnico("Mesa $numeroMesa vacía para $n2")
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
            runOnUiThread { actualizarBannerVoz() }
            return
        }

        val (texto, tipoTono) = colaHabla.removeFirst()

        if (texto.isEmpty()) {
            toneGenerator?.startTone(tipoTono, 250)
            Handler(Looper.getMainLooper()).postDelayed({
                procesarSiguienteDeCola()
            }, 300)
            return
        }

        runOnUiThread { actualizarBannerVoz("Diciendo: $texto") }
        toneGenerator?.startTone(tipoTono, 160)

        Handler(Looper.getMainLooper()).postDelayed({
            val params = Bundle()
            params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "ItemComedor")
            tts.speak(texto, TextToSpeech.QUEUE_FLUSH, params, "ItemComedor")
        }, pausaEntreItemsMs)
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
        val match = Regex("\\d+").find(procesado)
        return match?.value
    }

    private fun actualizarBannerVoz(extra: String? = null) {
        val n1 = if (::spNivel1.isInitialized && spNivel1.selectedItem != null) spNivel1.selectedItem.toString() else ""
        val posN2 = if (::spNivel2.isInitialized) spNivel2.selectedItemPosition else -1
        val n2 = if (listaNivel2.isNotEmpty() && posN2 in listaNivel2.indices) listaNivel2[posN2] else "Sin Nivel 2"
        val estadoBase = if (escuchaPausada) "EN PAUSA (Di 'Seguir escucha')" else (extra ?: "Escuchando...")
        tvEstadoVoz.text = "ACTIVO: $n1 > $n2\n$estadoBase"
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = Locale("es", "ES")
            tts.setSpeechRate(velocidadVoz)
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    Handler(Looper.getMainLooper()).post {
                        procesarSiguienteDeCola()
                    }
                }
                override fun onError(utteranceId: String?) {
                    Handler(Looper.getMainLooper()).post {
                        procesarSiguienteDeCola()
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
                iniciarEscuchaConGramatica()
            },
            { exception ->
                tvEstadoVoz.text = "ERROR MODELO: ${exception.message}"
            }
        )
    }

    override fun onPartialResult(hypothesis: String?) {}
    override fun onFinalResult(hypothesis: String?) { onResult(hypothesis) }
    override fun onError(exception: Exception?) { if (!estaHablando) iniciarEscuchaConGramatica() }
    override fun onTimeout() { if (!estaHablando) iniciarEscuchaConGramatica() }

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
            audioManager.stopBluetoothSco()
            audioManager.mode = AudioManager.MODE_NORMAL
        } catch (e: Exception) {}
        super.onDestroy()
    }
}
