package com.ejemplo.comedor

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import java.util.Locale
import kotlin.system.exitProcess
class MainActivity : AppCompatActivity() {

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

    private val uiReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == "COMEDOR_ESTADO_VOZ") {
                tvEstadoVoz.text = intent.getStringExtra("estado") ?: ""
            } else if (intent?.action == "COMEDOR_REFRESCAR_UI") {
                sincronizarDesdePrefs()
            }
        }
    }

class MainActivity : AppCompatActivity() {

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

    private val uiReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == "COMEDOR_ESTADO_VOZ") {
                tvEstadoVoz.text = intent.getStringExtra("estado") ?: ""
            } else if (intent?.action == "COMEDOR_REFRESCAR_UI") {
                sincronizarDesdePrefs()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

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

        configurarControles()

        val filter = IntentFilter().apply {
            addAction("COMEDOR_ESTADO_VOZ")
            addAction("COMEDOR_REFRESCAR_UI")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(uiReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(uiReceiver, filter)
        }

        solicitarPermisosYArrancar()
    }

    private fun configurarControles() {
        val prefs = getSharedPreferences("ComedorDB", Context.MODE_PRIVATE)
        var velocidadVoz = prefs.getFloat("velocidad_voz", 1.0f)
        var pausaMs = prefs.getLong("pausa_ms", 300L)

        val tvVelocidad = findViewById<TextView>(R.id.tvVelocidad)
        val sbVelocidad = findViewById<SeekBar>(R.id.sbVelocidad)
        val tvPausa = findViewById<TextView>(R.id.tvPausa)
        val sbPausa = findViewById<SeekBar>(R.id.sbPausa)

        sbVelocidad.progress = ((velocidadVoz - 0.5f) * 10).toInt().coerceIn(0, 15)
        tvVelocidad.text = "Velocidad voz: ${String.format(Locale.US, "%.1f", velocidadVoz)}x"
        sbVelocidad.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                velocidadVoz = 0.5f + (p * 0.1f)
                tvVelocidad.text = "Velocidad voz: ${String.format(Locale.US, "%.1f", velocidadVoz)}x"
                prefs.edit().putFloat("velocidad_voz", velocidadVoz).apply()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        sbPausa.progress = ((pausaMs - 100L) / 100L).toInt().coerceIn(0, 15)
        tvPausa.text = "Pausa entre nombres: ${String.format(Locale.US, "%.1f", pausaMs / 1000.0)}s"
        sbPausa.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                pausaMs = 100L + (p * 100L)
                tvPausa.text = "Pausa entre nombres: ${String.format(Locale.US, "%.1f", pausaMs / 1000.0)}s"
                prefs.edit().putLong("pausa_ms", pausaMs).apply()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        spNivel1.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, opcionesNivel1)
        adapterNivel2 = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listaNivel2)
        spNivel2.adapter = adapterNivel2
        adapterMesas = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listaMesas)
        spMesas.adapter = adapterMesas
        adapterPersonas = ArrayAdapter(this, android.R.layout.simple_list_item_1, listaPersonas)
        lvPersonas.adapter = adapterPersonas

        spNivel1.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p3: Long) {
                prefs.edit().putString("SEL_N1", opcionesNivel1[pos]).apply()
                cargarOpcionesNivel2()
            }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        spNivel2.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p3: Long) {
                if (pos in listaNivel2.indices) {
                    prefs.edit().putString("SEL_N2", listaNivel2[pos]).apply()
                }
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
            val n1 = spNivel1.selectedItem?.toString() ?: return@setOnClickListener
            guardarEnListaPrefs("N2_$n1", nueva)
            etNuevoNivel2.text.clear()
            cargarOpcionesNivel2(seleccionar = nueva)
            recargarServicioGramatica()
        }

        btnDelNivel2.setOnClickListener {
            if (listaNivel2.isEmpty()) return@setOnClickListener
            val n1 = spNivel1.selectedItem?.toString() ?: return@setOnClickListener
            val pos = spNivel2.selectedItemPosition
            if (pos in listaNivel2.indices) {
                borrarDeListaPrefs("N2_$n1", listaNivel2[pos])
                cargarOpcionesNivel2()
                recargarServicioGramatica()
            }
        }

        btnAddMesa.setOnClickListener {
            if (listaNivel2.isEmpty()) return@setOnClickListener
            val numMesa = etNuevaMesa.text.toString().trim()
            if (numMesa.isEmpty()) return@setOnClickListener
            val n1 = spNivel1.selectedItem?.toString() ?: return@setOnClickListener
            val posN2 = spNivel2.selectedItemPosition
            if (posN2 in listaNivel2.indices) {
                val etiqueta = "MESA $numMesa"
                guardarEnListaPrefs("MESAS_${n1}_${listaNivel2[posN2]}", etiqueta)
                etNuevaMesa.text.clear()
                cargarMesas(seleccionar = etiqueta)
            }
        }

        btnDelMesa.setOnClickListener {
            if (listaMesas.isEmpty() || listaNivel2.isEmpty()) return@setOnClickListener
            val n1 = spNivel1.selectedItem?.toString() ?: return@setOnClickListener
            val posN2 = spNivel2.selectedItemPosition
            val posMesa = spMesas.selectedItemPosition
            if (posN2 in listaNivel2.indices && posMesa in listaMesas.indices) {
                borrarDeListaPrefs("MESAS_${n1}_${listaNivel2[posN2]}", listaMesas[posMesa])
                cargarMesas()
            }
        }

        btnAddPersona.setOnClickListener {
            if (listaMesas.isEmpty() || listaNivel2.isEmpty()) return@setOnClickListener
            val persona = etNuevaPersona.text.toString().trim()
            if (persona.isEmpty()) return@setOnClickListener
            val n1 = spNivel1.selectedItem?.toString() ?: return@setOnClickListener
            val posN2 = spNivel2.selectedItemPosition
            val posMesa = spMesas.selectedItemPosition
            if (posN2 in listaNivel2.indices && posMesa in listaMesas.indices) {
                guardarEnListaPrefs("PERS_${n1}_${listaNivel2[posN2]}_${listaMesas[posMesa]}", persona)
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
            if (posN2 in listaNivel2.indices && posMesa in listaMesas.indices) {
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
        }

        btnSalir.setOnClickListener {
            stopService(Intent(this, ComedorVozService::class.java))
            finishAndRemoveTask()
            Handler(Looper.getMainLooper()).postDelayed({ exitProcess(0) }, 250)
        }

        cargarOpcionesNivel2()
    }

    private fun sincronizarDesdePrefs() {
        val prefs = getSharedPreferences("ComedorDB", Context.MODE_PRIVATE)
        val n1 = prefs.getString("SEL_N1", "DESAYUNO") ?: "DESAYUNO"
        val n2 = prefs.getString("SEL_N2", "") ?: ""
        val mesa = prefs.getString("SEL_MESA", "") ?: ""

        val idxN1 = opcionesNivel1.indexOf(n1)
        if (idxN1 >= 0 && spNivel1.selectedItemPosition != idxN1) spNivel1.setSelection(idxN1)
        cargarOpcionesNivel2(seleccionar = n2)
        if (mesa.isNotEmpty()) cargarMesas(seleccionar = mesa)
    }

    private fun obtenerListaPrefs(clave: String): MutableList<String> {
        val json = getSharedPreferences("ComedorDB", Context.MODE_PRIVATE).getString(clave, "[]") ?: "[]"
        val arr = JSONArray(json)
        val res = mutableListOf<String>()
        for (i in 0 until arr.length()) res.add(arr.getString(i))
        return res
    }

    private fun guardarEnListaPrefs(clave: String, valor: String) {
        val lista = obtenerListaPrefs(clave)
        if (!lista.contains(valor)) {
            lista.add(valor)
            getSharedPreferences("ComedorDB", Context.MODE_PRIVATE)
                .edit().putString(clave, JSONArray(lista).toString()).apply()
        }
    }

    private fun borrarDeListaPrefs(clave: String, valor: String) {
        val lista = obtenerListaPrefs(clave)
        lista.remove(valor)
        getSharedPreferences("ComedorDB", Context.MODE_PRIVATE)
            .edit().putString(clave, JSONArray(lista).toString()).apply()
    }

    private fun cargarOpcionesNivel2(seleccionar: String? = null) {
        val n1 = spNivel1.selectedItem?.toString() ?: return
        listaNivel2.clear()
        listaNivel2.addAll(obtenerListaPrefs("N2_$n1"))
        adapterNivel2.notifyDataSetChanged()
        val prefs = getSharedPreferences("ComedorDB", Context.MODE_PRIVATE)
        if (listaNivel2.isNotEmpty()) {
            val idx = if (seleccionar != null) listaNivel2.indexOf(seleccionar).coerceAtLeast(0) else 0
            spNivel2.setSelection(idx)
            prefs.edit().putString("SEL_N2", listaNivel2[idx]).apply()
        } else {
            prefs.edit().putString("SEL_N2", "").apply()
        }
        cargarMesas()
    }

    private fun cargarMesas(seleccionar: String? = null) {
        listaMesas.clear()
        val posN2 = spNivel2.selectedItemPosition
        if (listaNivel2.isNotEmpty() && posN2 in listaNivel2.indices) {
            val n1 = spNivel1.selectedItem?.toString() ?: return
            listaMesas.addAll(obtenerListaPrefs("MESAS_${n1}_${listaNivel2[posN2]}"))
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
            listaPersonas.addAll(obtenerListaPrefs("PERS_${n1}_${listaNivel2[posN2]}_${listaMesas[posMesa]}"))
        }
        adapterPersonas.notifyDataSetChanged()
    }

    private fun solicitarPermisosYArrancar() {
        val permisos = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permisos.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permisos.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        val faltantes = permisos.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (faltantes.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, faltantes.toTypedArray(), 200)
        } else {
            arrancarServicio()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 200 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            arrancarServicio()
        }
    }

    private fun arrancarServicio() {
        ContextCompat.startForegroundService(this, Intent(this, ComedorVozService::class.java))
    }

    private fun recargarServicioGramatica() {
        val intent = Intent(this, ComedorVozService::class.java)
        intent.action = "RECARGAR_GRAMATICA"
        ContextCompat.startForegroundService(this, intent)
    }

    override fun onDestroy() {
        try { unregisterReceiver(uiReceiver) } catch (e: Exception) {}
        super.onDestroy()
    }
}


