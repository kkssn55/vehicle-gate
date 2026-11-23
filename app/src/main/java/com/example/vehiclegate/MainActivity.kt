package com.example.vehiclegate

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.util.Size
import android.widget.*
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

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private lateinit var previewView: PreviewView
    private lateinit var status: TextView
    private lateinit var result: TextView
    private lateinit var tts: TextToSpeech
    private val executor = Executors.newSingleThreadExecutor()
    private val recognizer = TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
    private val registered = mutableMapOf<String, String>()
    private var lastSpoken = ""
    private var lastDetectedAt = 0L

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCamera() else status.text = "카메라 권한이 필요합니다."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        // Sample entries; app UI allows adding entries during this session.
        registered["12가3456"] = "홍길동 / 방문 차량"
        registered["123가4567"] = "관리 차량"

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(18,18,18,18) }
        val title = TextView(this).apply { text = "차량번호 인식 출입관리"; textSize = 24f }
        previewView = PreviewView(this).apply { layoutParams = LinearLayout.LayoutParams(-1, 0, 3f) }
        status = TextView(this).apply { text = "카메라 준비"; textSize = 18f }
        result = TextView(this).apply { text = "인식 결과가 여기에 표시됩니다."; textSize = 20f }
        val numberInput = EditText(this).apply { hint = "등록할 번호 (예: 12가3456)" }
        val infoInput = EditText(this).apply { hint = "차량 정보 (예: 홍길동 방문 차량)" }
        val addButton = Button(this).apply { text = "차량 등록" }
        addButton.setOnClickListener {
            val plate = normalize(numberInput.text.toString())
            val info = infoInput.text.toString().trim()
            if (plate.isBlank() || info.isBlank()) Toast.makeText(this, "번호와 정보를 입력하세요.", Toast.LENGTH_SHORT).show()
            else { registered[plate] = info; Toast.makeText(this, "$plate 등록 완료 (앱 실행 중 저장)", Toast.LENGTH_SHORT).show(); numberInput.text.clear(); infoInput.text.clear() }
        }
        root.addView(title); root.addView(previewView); root.addView(status); root.addView(result)
        root.addView(numberInput); root.addView(infoInput); root.addView(addButton)
        setContentView(root)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera()
        else permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    override fun onInit(code: Int) { if (code == TextToSpeech.SUCCESS) tts.language = Locale.KOREAN }

    @androidx.annotation.OptIn(ExperimentalGetImage::class)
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
                        runOnUiThread { result.text = "인식 번호: $plate" }
                        val now = System.currentTimeMillis()
                        if (plate != lastSpoken || now-lastDetectedAt > 6000) {
                            lastSpoken = plate; lastDetectedAt = now
                            val info = registered[plate]
                            if (info != null) { runOnUiThread { status.text = "등록 차량"; }; speak("차량 정보. $info") }
                            else { runOnUiThread { status.text = "미등록 차량"; }; speak("비 등록 차량") }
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

    private fun normalize(s: String) = s.replace("\\s".toRegex(), "").replace("[^0-9가-힣]".toRegex(), "")
    private fun speak(text: String) { runOnUiThread { tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "plate_voice") } }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
        recognizer.close()
        tts.stop(); tts.shutdown()
    }
}
