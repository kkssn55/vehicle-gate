package com.example.vehiclegate

import android.app.AlertDialog
import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.util.Size
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import java.util.Locale
import java.util.concurrent.Executors

@androidx.annotation.OptIn(ExperimentalGetImage::class)
class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private lateinit var previewView: PreviewView
    private lateinit var status: TextView
    private lateinit var result: TextView
    private lateinit var tts: TextToSpeech
    private val executor = Executors.newSingleThreadExecutor()
    private val recognizer = TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
    private val registered = mutableMapOf<String, String>()
    private lateinit var prefs: android.content.SharedPreferences
    private val vehicleLogs = mutableListOf<String>()
    private var lastSpoken = ""
    private var lastDetectedAt = 0L

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCamera() else status.text = "카메라 권한이 필요합니다."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        prefs = getSharedPreferences("vehicle_gate_data", MODE_PRIVATE)
        loadSavedVehicles()
        loadLogs()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(12,12,12,12)
            setBackgroundColor(android.graphics.Color.rgb(23,43,69))
        }
        val leftPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -1, 1.45f)
        }
        val rightPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
            setPadding(12,0,0,0)
        }
        val title = TextView(this).apply {
            text = "차량 출입관리\nVehicle Gate System"
            textSize = 23f; setTextColor(android.graphics.Color.WHITE); gravity = android.view.Gravity.CENTER
            setPadding(0,8,0,12)
        }
        previewView = PreviewView(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            setBackgroundColor(android.graphics.Color.BLACK)
        }
        status = TextView(this).apply {
            text = "카메라 준비 중"
            textSize = 18f; setTextColor(android.graphics.Color.WHITE)
            gravity = android.view.Gravity.CENTER; setPadding(12,16,12,16)
        }
        result = TextView(this).apply {
            text = "인식된 차량번호\n--"
            textSize = 26f; setTextColor(android.graphics.Color.rgb(20,20,20))
            gravity = android.view.Gravity.CENTER
            setPadding(16,24,16,24)
            setBackgroundColor(android.graphics.Color.WHITE)
        }
        val numberInput = EditText(this).apply { hint = "차량번호 (예: 12가3456)" }
        val infoInput = EditText(this).apply { hint = "차량 정보 (예: 홍길동 방문 차량)" }
        val addButton = Button(this).apply {
            text = "저장"
            isEnabled = false
            alpha = 0.45f
        }
        val updateSaveButtonState = {
            val plateText = normalize(numberInput.text.toString())
            val infoText = infoInput.text.toString().trim()
            val enabled = plateText.matches(Regex("[0-9]{2,3}[가-힣][0-9]{4}")) && infoText.isNotEmpty()
            addButton.isEnabled = enabled
            addButton.alpha = if (enabled) 1.0f else 0.45f
        }
        val inputWatcher = object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { updateSaveButtonState() }
            override fun afterTextChanged(s: android.text.Editable?) {}
        }
        numberInput.addTextChangedListener(inputWatcher)
        infoInput.addTextChangedListener(inputWatcher)
        addButton.setOnClickListener {
            val plate = normalize(numberInput.text.toString())
            val info = infoInput.text.toString().trim()
            if (plate.isBlank() || info.isBlank()) Toast.makeText(this, "번호와 정보를 입력하세요.", Toast.LENGTH_SHORT).show()
            else if (registered.containsKey(plate)) {
                AlertDialog.Builder(this).setTitle("중복 차량 등록")
                    .setMessage("$plate 차량이 이미 등록되어 있습니다. 기존 정보를 변경하시겠습니까?")
                    .setNegativeButton("취소", null)
                    .setPositiveButton("정보 변경") { _, _ ->
                        registered[plate] = info; saveVehicles(); appendLog(plate, "차량정보 수정", info)
                        Toast.makeText(this, "$plate 정보 변경 완료", Toast.LENGTH_SHORT).show()
                        numberInput.text.clear(); infoInput.text.clear(); updateSaveButtonState()
                    }.show()
            } else {
                registered[plate] = info; saveVehicles(); appendLog(plate, "차량 등록", info)
                Toast.makeText(this, "$plate 등록 완료", Toast.LENGTH_SHORT).show()
                numberInput.text.clear(); infoInput.text.clear(); updateSaveButtonState()
            }
        }
        leftPanel.addView(title)
        leftPanel.addView(previewView)
        leftPanel.addView(status)
        leftPanel.addView(result)
        rightPanel.addView(TextView(this).apply {
            text = "차량 등록 및 관리"
            textSize = 20f; setTextColor(android.graphics.Color.WHITE)
            gravity = android.view.Gravity.CENTER; setPadding(0,8,0,12)
        })
        rightPanel.addView(numberInput)
        rightPanel.addView(infoInput)
        rightPanel.addView(addButton)
        val vehicleListButton = Button(this).apply { text = "등록 차량 목록 · 수정 / 삭제" }
        vehicleListButton.setOnClickListener { showRegisteredVehicles() }
        rightPanel.addView(vehicleListButton)
        val logButton = Button(this).apply { text = "차량 인식 기록 조회" }
        logButton.setOnClickListener { showLogs() }
        rightPanel.addView(logButton)
        root.addView(leftPanel)
        root.addView(rightPanel)
        setContentView(root)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera()
        else permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    override fun onInit(code: Int) { if (code == TextToSpeech.SUCCESS) tts.language = Locale.KOREAN }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            val provider = providerFuture.get()
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
            val analysis = ImageAnalysis.Builder().setTargetResolution(Size(1280,720)).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            analysis.setAnalyzer(executor) { frame ->
                val media = frame.image
                if (media == null) { frame.close(); return@setAnalyzer }
                val image = InputImage.fromMediaImage(media, frame.imageInfo.rotationDegrees)
                recognizer.process(image).addOnSuccessListener { text ->
                    val candidate = text.textBlocks.flatMap { it.lines }.map { normalize(it.text) }
                        .firstOrNull { it.matches(Regex(".*[0-9]{2,3}[가-힣][0-9]{4}.*")) }
                    if (candidate != null) {
                        val plate = Regex("[0-9]{2,3}[가-힣][0-9]{4}").find(candidate)?.value ?: candidate
                        runOnUiThread { result.text = "인식된 차량번호\n$plate" }
                        val now = System.currentTimeMillis()
                        if (plate != lastSpoken || now-lastDetectedAt > 6000) {
                            lastSpoken = plate; lastDetectedAt = now
                            val info = registered[plate]
                            if (info != null) { runOnUiThread { status.text = "등록 차량 · $info"; status.setBackgroundColor(android.graphics.Color.rgb(35,130,70)); }; appendLog(plate, "등록 차량 인식", info); speak("차량 정보. $info") }
                            else { runOnUiThread { status.text = "미등록 차량"; status.setBackgroundColor(android.graphics.Color.rgb(170,45,45)); }; appendLog(plate, "미등록 차량 인식", ""); speak("비 등록 차량") }
                        }
                    }
                }.addOnFailureListener { }.addOnCompleteListener { frame.close() }
            }
            try {
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                status.text = "카메라 작동 중 · 번호판을 화면에 비춰주세요"
            } catch (e: Exception) { status.text = "카메라 실행 실패: ${e.localizedMessage}" }
        }, ContextCompat.getMainExecutor(this))
    }


    private fun showRegisteredVehicles() {
        if (registered.isEmpty()) {
            AlertDialog.Builder(this).setTitle("등록 차량 목록").setMessage("등록된 차량이 없습니다.")
                .setPositiveButton("닫기", null).show()
            return
        }
        val entries = registered.keys.sorted().toTypedArray()
        val adapter = android.widget.ArrayAdapter(this, android.R.layout.simple_list_item_1,
            entries.map { "$it  ·  ${registered[it]}" })
        val list = ListView(this).apply { this.adapter = adapter }
        val dialog = AlertDialog.Builder(this).setTitle("등록 차량 (${registered.size})")
            .setView(list).setNegativeButton("닫기", null).create()
        list.setOnItemClickListener { _, _, position, _ ->
            val plate = entries[position]
            dialog.dismiss()
            showEditVehicleDialog(plate)
        }
        list.setOnItemLongClickListener { _, _, position, _ ->
            val plate = entries[position]
            AlertDialog.Builder(this).setTitle("차량 삭제")
                .setMessage("$plate 차량을 삭제하시겠습니까?")
                .setNegativeButton("취소", null)
                .setPositiveButton("삭제") { _, _ ->
                    registered.remove(plate); saveVehicles(); appendLog(plate, "차량 삭제", "")
                    Toast.makeText(this, "$plate 삭제 완료", Toast.LENGTH_SHORT).show()
                    dialog.dismiss(); showRegisteredVehicles()
                }.show()
            true
        }
        dialog.show()
    }

    private fun showEditVehicleDialog(plate: String) {
        val infoInput = EditText(this).apply { setText(registered[plate] ?: "") ; hint = "차량 정보" }
        AlertDialog.Builder(this).setTitle("차량 정보 수정")
            .setMessage("차량번호: $plate")
            .setView(infoInput)
            .setNegativeButton("취소", null)
            .setNeutralButton("삭제") { _, _ ->
                AlertDialog.Builder(this).setTitle("차량 삭제 확인")
                    .setMessage("$plate 차량을 삭제하시겠습니까?")
                    .setNegativeButton("취소", null)
                    .setPositiveButton("삭제") { _, _ ->
                        registered.remove(plate); saveVehicles(); appendLog(plate, "차량 삭제", "")
                        Toast.makeText(this, "$plate 삭제 완료", Toast.LENGTH_SHORT).show()
                    }.show()
            }
            .setPositiveButton("저장") { _, _ ->
                val info = infoInput.text.toString().trim()
                if (info.isEmpty()) Toast.makeText(this, "차량 정보를 입력하세요.", Toast.LENGTH_SHORT).show()
                else {
                    registered[plate] = info; saveVehicles(); appendLog(plate, "차량정보 수정", info)
                    Toast.makeText(this, "$plate 수정 완료", Toast.LENGTH_SHORT).show()
                }
            }.show()
    }

    private fun saveVehicles() {
        val obj = JSONObject()
        registered.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString("vehicles", obj.toString()).apply()
    }
    private fun loadSavedVehicles() {
        val raw = prefs.getString("vehicles", null) ?: return
        try { val obj = JSONObject(raw); obj.keys().forEach { k -> registered[k] = obj.getString(k) } } catch (_: Exception) { }
    }
    private fun appendLog(plate: String, type: String, info: String) {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.KOREA).format(Date())
        val entry = "$stamp | $type | $plate${if (info.isNotBlank()) " | $info" else ""}"
        vehicleLogs.add(0, entry)
        if (vehicleLogs.size > 500) vehicleLogs.removeAt(vehicleLogs.lastIndex)
        val arr = JSONArray(); vehicleLogs.forEach { arr.put(it) }
        prefs.edit().putString("logs", arr.toString()).apply()
    }
    private fun loadLogs() {
        val raw = prefs.getString("logs", null) ?: return
        try { val arr = JSONArray(raw); for (i in 0 until arr.length()) vehicleLogs.add(arr.getString(i)) } catch (_: Exception) { }
    }
    private fun showLogs() {
        val content = if (vehicleLogs.isEmpty()) "기록이 없습니다." else vehicleLogs.joinToString("\n")
        AlertDialog.Builder(this).setTitle("차량 인식 기록 (최근 500건)").setMessage(content)
            .setPositiveButton("닫기", null).setNegativeButton("기록 삭제") { _, _ ->
                vehicleLogs.clear(); prefs.edit().remove("logs").apply(); Toast.makeText(this, "기록 삭제 완료", Toast.LENGTH_SHORT).show()
            }.show()
    }

    private fun normalize(s: String) = s.replace("\\s".toRegex(), "").replace("[^0-9가-힣]".toRegex(), "")
    private fun speak(text: String) { runOnUiThread { tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "plate_voice") } }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
        recognizer.close()
        tts.stop(); tts.shutdown()
    }
}
