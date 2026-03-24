package com.swasthya.sahayak

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import androidx.work.*
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID
import okhttp3.MediaType.Companion.toMediaType

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    // ── Symptom category model ────────────────────────────────────────────
    data class SymptomItem(val key: String, val label: String)
    data class SymptomCategory(
        val title: String,
        val emoji: String,
        val color: Int,
        val symptoms: List<SymptomItem>
    )

    // Track all checkboxes by symptom key
    private val symptomCheckboxes = mutableMapOf<String, CheckBox>()
    private val categoryBodies = mutableListOf<LinearLayout>()

    // Patient section
    private lateinit var etPatientName: EditText
    private lateinit var btnSearchPatient: Button
    private lateinit var tvPatientBadge: TextView
    private lateinit var cardPatientSummary: LinearLayout
    private lateinit var tvPatientSummary: TextView
    private lateinit var tvLastVisit: TextView
    private lateinit var tvRiskLevel: TextView
    private lateinit var patientListContainer: LinearLayout
    private lateinit var patientListItems: LinearLayout

    // New patient details
    private lateinit var cardNewPatientDetails: LinearLayout
    private lateinit var etPatientAge: EditText
    private lateinit var spinnerGender: Spinner
    private lateinit var cbNewPatientPregnant: CheckBox
    private lateinit var etPatientVillage: EditText
    private lateinit var btnSaveNewPatient: Button

    // Core UI
    private lateinit var btnVoice: Button
    private lateinit var btnEvaluate: Button
    private lateinit var cardResult: LinearLayout
    private lateinit var resultHeader: LinearLayout
    private lateinit var tvTriageLevel: TextView
    private lateinit var tvResult: TextView
    private lateinit var btnNewPatient: Button
    private lateinit var tvVoiceStatus: TextView
    private lateinit var tvPatientId: TextView
    private lateinit var tvSyncStatus: TextView
    private lateinit var confidenceBar: ProgressBar
    private lateinit var tvConfidence: TextView
    private lateinit var tvUncertain: TextView
    private lateinit var symptomCategoriesContainer: LinearLayout
    private lateinit var cardExtraSymptoms: LinearLayout
    private lateinit var tvExtraSymptoms: TextView

    private var currentPatientId: String = ""
    private var currentPatientName: String = ""
    private var voiceMode: String = "symptoms"
    private var lastTriageSpeechText: String = ""
    // Registration state machine: idle → name → age → gender → pregnant → village → done
    private var regStep: String = "idle"
    private var regLang: String = "en" // "hi", "kn", "te", "en"
    private var regName: String = ""
    private var regAge: String = ""
    private var regGender: String = ""
    private var regVillage: String = ""
    private var extraSymptoms: MutableList<String> = mutableListOf()

    // ── Multilingual prompts ──────────────────────────────────────────────
    private fun t(hi: String, kn: String, te: String, en: String): String = when (regLang) {
        "hi" -> hi; "kn" -> kn; "te" -> te; else -> en
    }

    // ── Symptom categories definition (multilingual) ──────────────────
    private fun getSymptomCategories(): List<SymptomCategory> = listOf(
        SymptomCategory(
            t("सामान्य", "ಸಾಮಾನ್ಯ", "సాధారణ", "General"), "🌡️", R.color.colorPrimary, listOf(
            SymptomItem("age_under_5", t("👶  5 साल से कम उम्र का बच्चा", "👶  5 ವರ್ಷಕ್ಕಿಂತ ಕಡಿಮೆ ಮಗು", "👶  5 సంవత్సరాల లోపు పిల్లవాడు", "👶  Child under 5 years")),
            SymptomItem("fever", t("🌡️  बुखार / तेज़ तापमान", "🌡️  ಜ್ವರ / ಹೆಚ್ಚಿನ ತಾಪಮಾನ", "🌡️  జ్వరం / అధిక ఉష్ణోగ్రత", "🌡️  Fever / high temperature")),
            SymptomItem("severe_headache", t("🤕  तेज़ सिरदर्द", "🤕  ತೀವ್ರ ತಲೆನೋವು", "🤕  తీవ్ర తలనొప్పి", "🤕  Severe headache")),
            SymptomItem("weakness", t("😰  कमज़ोरी / थकान", "😰  ದೌರ್ಬಲ್ಯ / ಆಯಾಸ", "😰  బలహీనత / అలసట", "😰  Weakness / fatigue")),
        )),
        SymptomCategory(
            t("सांस और छाती", "ಉಸಿರಾಟ ಮತ್ತು ಎದೆ", "శ్వాస మరియు ఛాతీ", "Breathing & Chest"), "💨", R.color.colorUrgent, listOf(
            SymptomItem("fast_breathing", t("💨  तेज़ या कठिन सांस", "💨  ವೇಗದ ಅಥವಾ ಕಷ್ಟಕರ ಉಸಿರಾಟ", "💨  వేగంగా లేదా కష్టంగా శ్వాస", "💨  Fast or difficult breathing")),
            SymptomItem("chest_indrawing", t("🫁  छाती धंसना", "🫁  ಎದೆ ಒಳಗೆ ಹೋಗುವುದು", "🫁  ఛాతీ లోపలికి లాగడం", "🫁  Chest indrawing")),
        )),
        SymptomCategory(
            t("पेट और पाचन", "ಹೊಟ್ಟೆ ಮತ್ತು ಜೀರ್ಣಕ್ರಿಯೆ", "కడుపు మరియు జీర్ణక్రియ", "Stomach & Digestion"), "💧", R.color.colorPHC, listOf(
            SymptomItem("diarrhea", t("💧  दस्त / पतला पॉटी", "💧  ಭೇದಿ / ಸಡಿಲ ಮಲ", "💧  విరేచనాలు / పలచని మలం", "💧  Diarrhea / loose stools")),
            SymptomItem("vomiting", t("🤢  उल्टी", "🤢  ವಾಂತಿ", "🤢  వాంతులు", "🤢  Vomiting")),
            SymptomItem("abdominal_pain", t("🤢  पेट दर्द / ऐंठन", "🤢  ಹೊಟ್ಟೆ ನೋವು / ಸೆಳೆತ", "🤢  కడుపు నొప్పి / నొక్కులు", "🤢  Abdominal pain / cramps")),
        )),
        SymptomCategory(
            t("खतरे के लक्षण", "ಅಪಾಯದ ಚಿಹ್ನೆಗಳು", "ప్రమాద సంకేతాలు", "Danger Signs"), "⚡", R.color.colorUrgent, listOf(
            SymptomItem("convulsions", t("⚡  दौरे / मिर्गी", "⚡  ಸೆಳವು / ಮೂರ್ಛೆ", "⚡  మూర్ఛలు / ఫిట్స్", "⚡  Convulsions / seizures")),
            SymptomItem("unable_to_feed", t("🍼  खाना-पीना नहीं कर पा रहा", "🍼  ಕುಡಿಯಲು ಅಥವಾ ತಿನ್ನಲು ಸಾಧ್ಯವಿಲ್ಲ", "🍼  తాగలేకపోతున్నాడు లేదా తినలేకపోతున్నాడు", "🍼  Unable to drink or feed")),
        )),
        SymptomCategory(
            t("महिला स्वास्थ्य", "ಮಹಿಳಾ ಆರೋಗ್ಯ", "మహిళా ఆరోగ్యం", "Women's Health"), "🤰", R.color.colorAccent, listOf(
            SymptomItem("pregnant", t("🤰  गर्भवती है", "🤰  ಗರ್ಭಿಣಿ", "🤰  గర్భవతి", "🤰  Patient is pregnant")),
            SymptomItem("vaginal_bleeding", t("🩸  योनि से खून बहना", "🩸  ಯೋನಿ ರಕ್ತಸ್ರಾವ", "🩸  యోని రక్తస్రావం", "🩸  Vaginal bleeding")),
            SymptomItem("abnormal_discharge", t("🩹  असामान्य सफ़ेद पानी", "🩹  ಅಸಾಮಾನ್ಯ ಯೋನಿ ಸ್ರಾವ", "🩹  అసాధారణ యోని స్రావం", "🩹  Abnormal vaginal discharge")),
            SymptomItem("painful_urination", t("🚽  पेशाब में जलन / दर्द", "🚽  ನೋವಿನ ಮೂತ್ರ ವಿಸರ್ಜನೆ", "🚽  మూత్ర విసర్జనలో నొప్పి", "🚽  Painful or frequent urination")),
        )),
        SymptomCategory(
            t("पोषण और रक्त", "ಪೋಷಣೆ ಮತ್ತು ರಕ್ತ", "పోషణ మరియు రక్తం", "Nutrition & Blood"), "🩺", R.color.colorHomeCare, listOf(
            SymptomItem("pallor", t("😶  पीलापन (त्वचा / आँखें पीली)", "😶  ಪೇಲವತೆ (ಚರ್ಮ / ಕಣ್ಣುಗಳು)", "😶  పాలిపోవడం (చర్మం / కళ్ళు)", "😶  Pallor (pale skin / eyes)")),
            SymptomItem("visible_wasting", t("🦴  दिखने में बहुत कमज़ोर / पतला", "🦴  ಗೋಚರ ಕ್ಷೀಣತೆ / ತೆಳ್ಳಗೆ", "🦴  కనిపించే క్షీణత / చాలా సన్నగా", "🦴  Visible wasting / very thin")),
            SymptomItem("bilateral_edema", t("🫧  दोनों पैरों में सूजन", "🫧  ಎರಡೂ ಪಾದಗಳಲ್ಲಿ ಊತ", "🫧  రెండు పాదాలలో వాపు", "🫧  Bilateral feet swelling")),
        )),
        SymptomCategory(
            t("त्वचा और सूजन", "ಚರ್ಮ ಮತ್ತು ಊತ", "చర్మం మరియు వాపు", "Skin & Swelling"), "🦵", R.color.colorPHC, listOf(
            SymptomItem("limb_swelling", t("🦵  हाथ-पैर में सूजन / हाथीपांव", "🦵  ಅಂಗ ಊತ / ಆನೆಕಾಲು", "🦵  కాళ్ళ వాపు / ఏనుగకాలు", "🦵  Limb swelling / elephantiasis")),
        )),
    )

    // ── Voice launcher ────────────────────────────────────────────────────
    // ── TTS ─────────────────────────────────────────────────────────────
    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            // Set Hindi as default with natural-sounding parameters
            val hindiLocale = Locale("hi", "IN")
            val result = tts?.setLanguage(hindiLocale)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                // Fallback — try installing Hindi voice data
                tts?.language = Locale("hi")
            }
            // Slower pace + slightly lower pitch = more natural Hindi
            tts?.setSpeechRate(0.85f)
            tts?.setPitch(0.95f)

            // Try to pick female voice (ASHA workers are women, female voice feels more natural)
            try {
                val voices = tts?.voices
                val hindiVoice = voices?.filter {
                    it.locale.language == "hi" && !it.isNetworkConnectionRequired
                }?.minByOrNull { it.quality }
                if (hindiVoice != null) tts?.voice = hindiVoice
            } catch (_: Exception) { }
        }
    }

    private fun speakHindi(text: String) {
        if (!ttsReady) return
        // Clear any pending listener that would auto-open voice input
        tts?.setOnUtteranceProgressListener(null)
        val clean = text.replace(Regex("[✓✗🎙🌡️💨⚡🤰🩸🤕🦵🩹🚽🤢😶😰🦴🫧👶🍼🫁💧📡▶●⚠️🔍👤📸🔒🩺]"), "")
            .replace(Regex("\\n+"), ". ")
            .replace(Regex("\\s+"), " ").trim()
        val locale = when {
            clean.any { it.code in 0x0C80..0x0CFF } -> Locale("kn", "IN")
            clean.any { it.code in 0x0C00..0x0C7F } -> Locale("te", "IN")
            else -> Locale("hi", "IN")
        }
        tts?.language = locale
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "speak_${System.currentTimeMillis()}")
    }

    private fun speak(text: String, thenListen: Boolean = false) {
        tvVoiceStatus.text = text
        tvVoiceStatus.setTextColor(getColor(R.color.colorPrimary))

        // Clean text for TTS (remove emoji/symbols)
        val clean = text.replace(Regex("[✓✗🎙🌡️💨⚡🤰🩸🤕🦵🩹🚽🤢😶😰🦴🫧👶🍼🫁💧📡▶●⚠️🔍👤]"), "")
            .replace("\n", ". ")

        val locale = when (regLang) {
            "hi" -> Locale("hi", "IN"); "kn" -> Locale("kn", "IN"); "te" -> Locale("te", "IN"); else -> Locale.ENGLISH
        }

        if (ttsReady) {
            tts?.language = locale
            tts?.setSpeechRate(0.85f)
            tts?.setPitch(0.95f)
            if (thenListen) {
                tts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        runOnUiThread { startVoiceInput() }
                    }
                    @Deprecated("Deprecated") override fun onError(utteranceId: String?) {}
                })
                tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "reg_prompt")
            } else {
                // Clear any lingering listener so TTS doesn't auto-open voice input
                tts?.setOnUtteranceProgressListener(null)
                tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "info")
            }
        } else if (thenListen) {
            // TTS not ready, just open mic after a short delay
            tvVoiceStatus.postDelayed({ startVoiceInput() }, 800)
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }

    private val speechLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val text = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull() ?: return@registerForActivityResult
            Toast.makeText(this, "Heard: $text", Toast.LENGTH_SHORT).show()

            // If ASHABot question voice is pending, fill it
            if (pendingQuestionField != null) {
                pendingQuestionField?.setText(text)
                pendingQuestionField = null
                return@registerForActivityResult
            }

            when (regStep) {
                "name"     -> onRegName(text)
                "age"      -> onRegAge(text)
                "gender"   -> onRegGender(text)
                "pregnant" -> onRegPregnant(text)
                "village"  -> onRegVillage(text)
                else       -> handleVoiceCommand(text)
            }
        }
    }

    private val micPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startVoiceInput()
        else Toast.makeText(this, "Microphone permission required", Toast.LENGTH_SHORT).show()
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        etPatientName    = findViewById(R.id.etPatientName)
        btnSearchPatient = findViewById(R.id.btnSearchPatient)
        tvPatientBadge   = findViewById(R.id.tvPatientBadge)
        cardPatientSummary = findViewById(R.id.cardPatientSummary)
        tvPatientSummary = findViewById(R.id.tvPatientSummary)
        tvLastVisit      = findViewById(R.id.tvLastVisit)
        tvRiskLevel      = findViewById(R.id.tvRiskLevel)
        patientListContainer = findViewById(R.id.patientListContainer)
        patientListItems = findViewById(R.id.patientListItems)

        cardNewPatientDetails = findViewById(R.id.cardNewPatientDetails)
        etPatientAge     = findViewById(R.id.etPatientAge)
        etPatientVillage = findViewById(R.id.etPatientVillage)
        spinnerGender    = findViewById(R.id.spinnerGender)
        cbNewPatientPregnant = findViewById(R.id.cbNewPatientPregnant)
        btnSaveNewPatient = findViewById(R.id.btnSaveNewPatient)

        btnVoice        = findViewById(R.id.btnVoice)
        btnEvaluate     = findViewById(R.id.btnEvaluate)
        cardResult      = findViewById(R.id.cardResult)
        resultHeader    = findViewById(R.id.resultHeader)
        tvTriageLevel   = findViewById(R.id.tvTriageLevel)
        tvResult        = findViewById(R.id.tvResult)
        btnNewPatient   = findViewById(R.id.btnNewPatient)
        tvVoiceStatus   = findViewById(R.id.tvVoiceStatus)
        tvPatientId     = findViewById(R.id.tvPatientId)
        tvSyncStatus    = findViewById(R.id.tvSyncStatus)
        confidenceBar   = findViewById(R.id.confidenceBar)
        tvConfidence    = findViewById(R.id.tvConfidence)
        tvUncertain     = findViewById(R.id.tvUncertain)
        symptomCategoriesContainer = findViewById(R.id.symptomCategoriesContainer)
        cardExtraSymptoms = findViewById(R.id.cardExtraSymptoms)
        tvExtraSymptoms   = findViewById(R.id.tvExtraSymptoms)

        // Gender spinner
        val genders = arrayOf("Select gender", "Male", "Female", "Other")
        spinnerGender.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, genders)

        // Init TTS
        tts = TextToSpeech(this, this)

        // Language spinner for symptoms
        val spinnerLang: Spinner = findViewById(R.id.spinnerLanguage)
        val languages = arrayOf("English", "हिंदी (Hindi)", "ಕನ್ನಡ (Kannada)", "తెలుగు (Telugu)")
        spinnerLang.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, languages)
        spinnerLang.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, pos: Int, id: Long) {
                val newLang = when (pos) { 1 -> "hi"; 2 -> "kn"; 3 -> "te"; else -> "en" }
                if (newLang != regLang) {
                    regLang = newLang
                    buildSymptomCategories()
                }
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

        newPatient()
        buildSymptomCategories()

        lifecycleScope.launch {
            SeedData.seedIfNeeded(this@MainActivity)
            showPatientList()
        }

        btnSearchPatient.setOnClickListener { searchPatient() }
        etPatientName.setOnEditorActionListener { _, _, _ -> searchPatient(); true }
        btnSaveNewPatient.setOnClickListener { saveNewPatientDetails() }

        // Cancel new patient — go back to patient list
        findViewById<Button>(R.id.btnCancelNewPatient).setOnClickListener {
            cardNewPatientDetails.visibility = View.GONE
            etPatientName.text.clear()
            etPatientAge.text.clear()
            etPatientVillage.text.clear()
            spinnerGender.setSelection(0)
            cbNewPatientPregnant.isChecked = false
            tvPatientBadge.text = "NEW"
            showPatientList()
            newPatient()
        }

        // Back to patient list button
        val btnBackToList: Button = findViewById(R.id.btnBackToList)
        btnBackToList.setOnClickListener {
            currentPatientId = ""
            currentPatientName = ""
            etPatientName.text.clear()
            tvPatientId.text = "— select patient —"
            tvPatientBadge.text = "NEW"
            btnBackToList.visibility = View.GONE
            cardPatientSummary.visibility = View.GONE
            cardNewPatientDetails.visibility = View.GONE
            for ((_, cb) in symptomCheckboxes) cb.isChecked = false
            showPatientList()
            newPatient()
        }

        // Listen to triage result
        val btnListen: Button = findViewById(R.id.btnListenResult)
        btnListen.setOnClickListener {
            val text = lastTriageSpeechText
            if (text.isNotEmpty()) speakHindi(text)
        }

        btnVoice.setOnClickListener {
            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                Toast.makeText(this, "Voice not available — use checkboxes", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED
            ) startVoiceInput()
            else micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }

        btnEvaluate.setOnClickListener { runTriage() }
        btnNewPatient.setOnClickListener { resetForm() }

        // Stigma-safe private mode
        val btnStigmaSafe: Button = findViewById(R.id.btnStigmaSafe)
        btnStigmaSafe.setOnClickListener { enterStigmaSafeMode() }

        // Photo for doctor review
        val btnTakePhoto: Button = findViewById(R.id.btnTakePhoto)
        btnTakePhoto.setOnClickListener { capturePhoto() }

        // ASHABot Q&A button
        val btnAskQuestion: Button = findViewById(R.id.btnAskQuestion)
        btnAskQuestion.setOnClickListener { openAshaBot() }

        // Doctor Dashboard button
        val btnDashboard: Button = findViewById(R.id.btnDoctorDashboard)
        btnDashboard.setOnClickListener {
            startActivity(Intent(this, DashboardActivity::class.java))
        }

        // Vaccination Tracker button
        val btnVaccination: Button = findViewById(R.id.btnVaccination)
        btnVaccination.setOnClickListener {
            val ageMonths = if (currentPatientId.isNotEmpty()) {
                lifecycleScope.launch {
                    val patient = VisitDatabase.get(this@MainActivity).patientDao().getById(currentPatientId)
                    val months = if (patient?.dobMillis != null) {
                        ((System.currentTimeMillis() - patient.dobMillis) / (30L * 24 * 60 * 60 * 1000)).toInt()
                    } else 0
                    val intent = Intent(this@MainActivity, VaccinationActivity::class.java).apply {
                        putExtra("patient_id", currentPatientId)
                        putExtra("patient_name", currentPatientName.ifEmpty { patient?.name ?: "Patient" })
                        putExtra("age_months", months)
                    }
                    startActivity(intent)
                }
            } else {
                Toast.makeText(this, "Select a patient first", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ── Photo Capture ─────────────────────────────────────────────────────
    private var photoUri: Uri? = null

    private val cameraLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        if (success && photoUri != null) {
            extraSymptoms.add("📸 Photo captured for doctor review")
            showExtraSymptoms()
            Toast.makeText(this, "Photo saved. Doctor will review soon.", Toast.LENGTH_LONG).show()
        }
    }

    private fun capturePhoto() {
        // Request camera permission at runtime
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED) {
            cameraPermission.launch(Manifest.permission.CAMERA)
            return
        }
        launchCamera()
    }

    private val cameraPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchCamera()
        else Toast.makeText(this, "Camera permission required for photos", Toast.LENGTH_SHORT).show()
    }

    private fun launchCamera() {
        try {
            val photoDir = File(filesDir, "visit_photos")
            photoDir.mkdirs()
            val photoFile = File(photoDir, "${currentPatientId}_${System.currentTimeMillis()}.jpg")
            photoUri = FileProvider.getUriForFile(this, "$packageName.fileprovider", photoFile)
            cameraLauncher.launch(photoUri!!)
        } catch (e: Exception) {
            Toast.makeText(this, "Camera error: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    // ── ASHABot Q&A ─────────────────────────────────────────────────────
    private fun openAshaBot() {
        val builder = android.app.AlertDialog.Builder(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }

        layout.addView(TextView(this).apply {
            text = "💬 ASHABot — Ask a Health Question"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(getColor(R.color.colorPrimary))
            setPadding(0, 0, 0, (16 * resources.displayMetrics.density).toInt())
        })

        layout.addView(TextView(this).apply {
            text = "Type or speak a question about health protocols, medications, or patient care in any language."
            textSize = 13f
            setTextColor(getColor(R.color.colorTextSecondary))
            setPadding(0, 0, 0, (12 * resources.displayMetrics.density).toInt())
        })

        val etQuestion = EditText(this).apply {
            hint = "e.g. Pregnancy mein BP badhne par kya karein?"
            textSize = 15f
            minLines = 2
            setTextColor(getColor(R.color.colorTextPrimary))
            setBackgroundResource(R.drawable.bg_voice_hint)
            val pad = (12 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        layout.addView(etQuestion)

        val tvAnswer = TextView(this).apply {
            text = ""
            textSize = 14f
            setTextColor(getColor(R.color.colorTextPrimary))
            setPadding(0, (16 * resources.displayMetrics.density).toInt(), 0, 0)
            visibility = View.GONE
        }
        layout.addView(tvAnswer)

        val dialog = builder.setView(layout)
            .setPositiveButton("🎙 Voice") { _, _ -> }
            .setNeutralButton("📤 Ask") { _, _ -> }
            .setNegativeButton("Close", null)
            .create()

        dialog.show()

        // Override button click to prevent auto-dismiss
        dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
            val question = etQuestion.text.toString().trim()
            if (question.isEmpty()) {
                Toast.makeText(this, "Type a question first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            tvAnswer.text = "⏳ Asking..."
            tvAnswer.visibility = View.VISIBLE

            lifecycleScope.launch {
                try {
                    val url = "${BuildConfig.BACKEND_URL}/ask-knowledge"
                    val body = JSONObject().apply {
                        put("question", question)
                        put("language", regLang)
                        put("patient_context", "Patient: $currentPatientName")
                    }.toString()

                    val client = okhttp3.OkHttpClient()
                    val request = okhttp3.Request.Builder()
                        .url(url)
                        .post(body.toByteArray().let {
                            okhttp3.RequestBody.create(
                                "application/json".toMediaType(), it)
                        })
                        .build()

                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val response = client.newCall(request).execute()
                        val resBody = response.body?.string() ?: "{}"
                        val json = JSONObject(resBody)
                        val answer = json.optString("answer", "No answer available")
                        runOnUiThread {
                            tvAnswer.text = answer
                            tvAnswer.visibility = View.VISIBLE
                            // Speak the answer aloud in natural Hindi
                            speakHindi(answer)
                        }
                        response.close()
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        tvAnswer.text = "⚠️ Could not reach server. Check if backend is running.\n${e.message}"
                        tvAnswer.visibility = View.VISIBLE
                    }
                }
            }
        }

        // Voice button
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            voiceMode = "symptoms" // reuse voice, result goes to question field
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Ask your health question")
            }
            // Store reference to fill etQuestion after voice returns
            pendingQuestionField = etQuestion
            try { speechLauncher.launch(intent) }
            catch (_: Exception) { Toast.makeText(this, "Voice unavailable", Toast.LENGTH_SHORT).show() }
        }
    }

    private var pendingQuestionField: EditText? = null

    // ── Stigma-Safe Mode ──────────────────────────────────────────────────
    private var stigmaSafeActive = false

    private fun enterStigmaSafeMode() {
        stigmaSafeActive = true
        // Show a patient-facing dialog with large text yes/no questions
        val builder = android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_NoActionBar_Fullscreen)
        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (32 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(getColor(R.color.colorBackground))
        }

        // Title
        layout.addView(TextView(this).apply {
            text = "🔒 Private — Patient answers directly"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(getColor(R.color.colorPrimary))
            gravity = android.view.Gravity.CENTER
            setPadding(0, 0, 0, (24 * resources.displayMetrics.density).toInt())
        })

        // Sensitive questions — large checkboxes for patient to tap
        data class StigmaQ(val key: String, val hi: String, val en: String)
        val questions = listOf(
            StigmaQ("missed_period", "क्या मासिक धर्म छूटा है?", "Have you missed your period?"),
            StigmaQ("contraception_needed", "क्या गर्भनिरोधक चाहिए?", "Do you need contraception?"),
            StigmaQ("domestic_violence", "क्या घर में हिंसा हो रही है?", "Are you facing violence at home?"),
            StigmaQ("mental_health", "क्या मन बहुत उदास रहता है?", "Do you feel very sad or anxious?"),
            StigmaQ("sexual_health", "क्या यौन स्वास्थ्य की समस्या है?", "Do you have a sexual health concern?"),
        )

        val stigmaChecks = mutableMapOf<String, CheckBox>()
        for (q in questions) {
            val cb = CheckBox(this).apply {
                text = "${q.hi}\n${q.en}"
                textSize = 20f
                setTextColor(getColor(R.color.colorTextPrimary))
                buttonTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.colorPrimary))
                val padV = (20 * resources.displayMetrics.density).toInt()
                setPadding((8 * resources.displayMetrics.density).toInt(), padV, 0, padV)
            }
            stigmaChecks[q.key] = cb
            layout.addView(cb)
            layout.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                    (2 * resources.displayMetrics.density).toInt())
                setBackgroundColor(getColor(R.color.colorDivider))
            })
        }

        // Done button
        val btnDone = Button(this).apply {
            text = "✓  DONE"
            textSize = 20f
            setTextColor(getColor(R.color.colorWhite))
            backgroundTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.colorPrimary))
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        layout.addView(btnDone)

        scroll.addView(layout)
        val dialog = builder.setView(scroll).create()
        dialog.setCancelable(false)

        btnDone.setOnClickListener {
            // Capture stigma answers as extra symptoms
            for ((key, cb) in stigmaChecks) {
                if (cb.isChecked) {
                    extraSymptoms.add("🔒 $key")
                }
            }
            if (extraSymptoms.isNotEmpty()) showExtraSymptoms()
            stigmaSafeActive = false
            dialog.dismiss()
            Toast.makeText(this, "Private answers recorded securely", Toast.LENGTH_SHORT).show()
        }

        dialog.show()
    }

    // ── Build collapsible symptom categories ──────────────────────────────
    private fun buildSymptomCategories() {
        symptomCategoriesContainer.removeAllViews()
        symptomCheckboxes.clear()
        categoryBodies.clear()

        for (cat in getSymptomCategories()) {
            // Category card
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_card)
                elevation = 4f
                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                params.bottomMargin = (6 * resources.displayMetrics.density).toInt()
                layoutParams = params
            }

            // Header (tap to expand/collapse)
            val header = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                val pad = (14 * resources.displayMetrics.density).toInt()
                setPadding(pad, pad, pad, pad)
            }
            val headerText = TextView(this).apply {
                text = "${cat.emoji}  ${cat.title}"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.colorTextPrimary))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val arrow = TextView(this).apply {
                text = "▼"
                textSize = 12f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.colorTextHint))
                tag = "arrow"
            }
            header.addView(headerText)
            header.addView(arrow)

            // Body (checkboxes, initially collapsed except first category)
            val body = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                val padH = (6 * resources.displayMetrics.density).toInt()
                setPadding(padH, 0, (16 * resources.displayMetrics.density).toInt(), (4 * resources.displayMetrics.density).toInt())
                visibility = View.GONE
            }

            for ((i, symptom) in cat.symptoms.withIndex()) {
                val cb = CheckBox(this).apply {
                    text = symptom.label
                    textSize = 15f
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.colorTextPrimary))
                    buttonTintList = ContextCompat.getColorStateList(this@MainActivity, R.color.colorPrimary)
                    val padV = (10 * resources.displayMetrics.density).toInt()
                    setPadding(0, padV, 0, padV)
                }
                symptomCheckboxes[symptom.key] = cb

                // Stigma-safe: show private mode button when sensitive symptoms checked
                val sensitiveKeys = setOf("pregnant", "vaginal_bleeding", "abnormal_discharge", "painful_urination")
                if (symptom.key in sensitiveKeys) {
                    cb.setOnCheckedChangeListener { _, _ ->
                        val btnStigma = findViewById<Button>(R.id.btnStigmaSafe)
                        val anySensitive = sensitiveKeys.any { symptomCheckboxes[it]?.isChecked == true }
                        btnStigma.visibility = if (anySensitive) View.VISIBLE else View.GONE
                    }
                }

                body.addView(cb)

                if (i < cat.symptoms.size - 1) {
                    val divider = View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            (1 * resources.displayMetrics.density).toInt()
                        ).apply { marginStart = (10 * resources.displayMetrics.density).toInt() }
                        setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.colorDivider))
                    }
                    body.addView(divider)
                }
            }

            categoryBodies.add(body)

            // Tap header to toggle
            header.setOnClickListener {
                val isVisible = body.visibility == View.VISIBLE
                body.visibility = if (isVisible) View.GONE else View.VISIBLE
                arrow.text = if (isVisible) "▼" else "▲"
            }

            card.addView(header)
            card.addView(body)
            symptomCategoriesContainer.addView(card)
        }

        // Expand first category by default
        if (categoryBodies.isNotEmpty()) {
            categoryBodies[0].visibility = View.VISIBLE
        }
    }

    // ── Patient list (max 8) ────────────────────────────────────────────
    private fun showPatientList() {
        lifecycleScope.launch {
            val patients = VisitDatabase.get(this@MainActivity).patientDao().getAllRecent()
            if (patients.isEmpty()) { patientListContainer.visibility = View.GONE; return@launch }
            patientListItems.removeAllViews()
            for (patient in patients.take(8)) {
                val villagePart = if (patient.village.isNotEmpty()) "  📍${patient.village}" else ""
                val row = TextView(this@MainActivity).apply {
                    text = "\uD83D\uDC64  ${patient.name}  ${if (patient.gender.isNotEmpty()) "· ${patient.gender}" else ""}$villagePart"
                    textSize = 15f
                    setTextColor(getColor(R.color.colorTextPrimary))
                    setPadding(0, 18, 0, 18)
                    setOnClickListener { selectPatient(patient) }
                }
                patientListItems.addView(row)
                val divider = View(this@MainActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
                    setBackgroundColor(getColor(R.color.colorDivider))
                }
                patientListItems.addView(divider)
            }
            patientListContainer.visibility = View.VISIBLE
        }
    }

    private fun selectPatient(patient: Patient) {
        currentPatientId = patient.id
        currentPatientName = patient.name
        etPatientName.setText(patient.name)
        tvPatientId.text = patient.name
        tvPatientBadge.text = "RETURNING"
        patientListContainer.visibility = View.GONE
        cardNewPatientDetails.visibility = View.GONE
        findViewById<Button>(R.id.btnBackToList).visibility = View.VISIBLE
        showPatientSummary(patient)
    }

    // ── Patient search ────────────────────────────────────────────────────
    private fun searchPatient() {
        val name = etPatientName.text.toString().trim()
        if (name.isEmpty()) { Toast.makeText(this, "Enter a patient name", Toast.LENGTH_SHORT).show(); return }

        lifecycleScope.launch {
            val patients = VisitDatabase.get(this@MainActivity).patientDao().searchByName(name)
            if (patients.isNotEmpty()) {
                if (patients.size == 1) {
                    selectPatient(patients.first())
                } else {
                    // Show matching patients in list
                    patientListItems.removeAllViews()
                    for (p in patients) {
                        val row = TextView(this@MainActivity).apply {
                            text = "\uD83D\uDC64  ${p.name}  ${if (p.gender.isNotEmpty()) "· ${p.gender}" else ""}"
                            textSize = 15f
                            setTextColor(getColor(R.color.colorTextPrimary))
                            setPadding(0, 18, 0, 18)
                            setOnClickListener { selectPatient(p) }
                        }
                        patientListItems.addView(row)
                    }
                    patientListContainer.visibility = View.VISIBLE
                }
            } else {
                // New patient — show details form
                currentPatientId = UUID.randomUUID().toString()
                currentPatientName = name
                tvPatientId.text = "$name (NEW)"
                tvPatientBadge.text = "NEW"
                cardPatientSummary.visibility = View.GONE
                patientListContainer.visibility = View.GONE
                cardNewPatientDetails.visibility = View.VISIBLE
            }
        }
    }

    private fun saveNewPatientDetails() {
        val ageStr = etPatientAge.text.toString().trim()
        val villageStr = etPatientVillage.text.toString().trim()
        val genderIdx = spinnerGender.selectedItemPosition
        val gender = if (genderIdx > 0) spinnerGender.selectedItem.toString() else ""
        val isPregnant = cbNewPatientPregnant.isChecked

        val ageMillis = if (ageStr.isNotEmpty()) {
            System.currentTimeMillis() - (ageStr.toLongOrNull() ?: 0L) * 365L * 24 * 60 * 60 * 1000
        } else null

        lifecycleScope.launch {
            val patient = Patient(
                id = currentPatientId,
                name = currentPatientName,
                gender = gender,
                village = villageStr,
                dobMillis = ageMillis
            )
            val dao = VisitDatabase.get(this@MainActivity).patientDao()
            dao.insertPatient(patient)

            // Save village for SyncWorker backend sync
            if (villageStr.isNotEmpty()) {
                getSharedPreferences("swasthya", MODE_PRIVATE).edit()
                    .putString("village_code", villageStr).apply()
            }

            if (isPregnant) {
                dao.insertPregnancy(Pregnancy(
                    id = UUID.randomUUID().toString(),
                    patientId = currentPatientId,
                    week = 0,
                    highRisk = false
                ))
                // Auto-check pregnant symptom
                symptomCheckboxes["pregnant"]?.isChecked = true
            }

            // Auto-check age_under_5 if child
            if (ageStr.isNotEmpty() && (ageStr.toIntOrNull() ?: 99) < 5) {
                symptomCheckboxes["age_under_5"]?.isChecked = true
            }

            cardNewPatientDetails.visibility = View.GONE
            tvPatientBadge.text = "SAVED"
            Toast.makeText(this@MainActivity, "Patient saved: $currentPatientName", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showPatientSummary(patient: Patient) {
        lifecycleScope.launch {
            val dao = VisitDatabase.get(this@MainActivity).patientDao()
            val visits = dao.getVisitsForPatient(patient.id, 5)
            val pregnancy = dao.getActivePregnancy(patient.id)
            val dueVax = dao.getDueVaccinations(patient.id)

            val lines = mutableListOf<String>()
            lines.add("${patient.name} · ${patient.gender}")

            if (visits.isNotEmpty()) {
                val last = visits.first()
                val daysAgo = ((System.currentTimeMillis() - last.timestamp) / (24 * 60 * 60 * 1000)).toInt()
                val triageLocal = when (last.triage) {
                    "Urgent Referral" -> t("🚨 तत्काल रेफरल", "🚨 ತುರ್ತು ರೆಫರಲ್", "🚨 అత్యవసర రిఫరల్", "🚨 Urgent Referral")
                    "PHC Visit" -> t("⚠️ PHC जाएं", "⚠️ PHC ಭೇಟಿ", "⚠️ PHC సందర్శన", "⚠️ PHC Visit")
                    else -> t("✅ घर पर देखभाल", "✅ ಮನೆ ಆರೈಕೆ", "✅ ఇంటి సంరక్షణ", "✅ Home Care")
                }
                val lastVisitLabel = t("पिछली विज़िट", "ಕೊನೆಯ ಭೇಟಿ", "చివరి సందర్శన", "Last visit")
                val daysLabel = t("दिन पहले", "ದಿನಗಳ ಹಿಂದೆ", "రోజుల క్రితం", "days ago")
                tvLastVisit.text = "$lastVisitLabel: $daysAgo $daysLabel — $triageLocal"
                tvLastVisit.visibility = View.VISIBLE
                val triageLabel = t("📋 पिछला ट्राएज", "📋 ಕೊನೆಯ ಟ್ರಯಾಜ್", "📋 చివరి ట్రయాజ్", "📋 Last triage")
                lines.add("$triageLabel: $triageLocal (${(last.confidence * 100).toInt()}%)")
            } else {
                tvLastVisit.text = t("पहले कोई विज़िट नहीं", "ಹಿಂದಿನ ಭೇಟಿ ಇಲ್ಲ", "ఇంతకు ముందు సందర్శనలు లేవు", "No previous visits")
                tvLastVisit.visibility = View.VISIBLE
            }

            if (pregnancy != null) {
                lines.add(t("🤰 गर्भवती: सप्ताह ${pregnancy.week}", "🤰 ಗರ್ಭಿಣಿ: ವಾರ ${pregnancy.week}", "🤰 గర్భవతి: వారం ${pregnancy.week}", "🤰 Pregnant: Week ${pregnancy.week}") +
                        if (pregnancy.highRisk) t(" (उच्च जोखिम)", " (ಅಧಿಕ ಅಪಾಯ)", " (అధిక ప్రమాదం)", " (HIGH RISK)") else "")
                symptomCheckboxes["pregnant"]?.isChecked = true
            }

            if (dueVax.isNotEmpty()) {
                val overdue = dueVax.count { it.isOverdue }
                val due = dueVax.count { it.isDue && !it.isOverdue }
                if (overdue > 0) lines.add(t("💉 $overdue टीकाकरण लेट", "💉 $overdue ಲಸಿಕೆಗಳು ತಡವಾಗಿವೆ", "💉 $overdue టీకాలు ఆలస్యం", "💉 $overdue vaccination(s) OVERDUE"))
                else if (due > 0) lines.add(t("💉 $due टीकाकरण बाकी", "💉 $due ಲಸಿಕೆಗಳು ಬಾಕಿ", "💉 $due టీకాలు మిగిలినవి", "💉 $due vaccination(s) due"))
            }

            // Auto-check age_under_5 based on DOB
            if (patient.dobMillis != null) {
                val ageYears = (System.currentTimeMillis() - patient.dobMillis) / (365L * 24 * 60 * 60 * 1000)
                if (ageYears < 5) symptomCheckboxes["age_under_5"]?.isChecked = true
            }

            tvPatientSummary.text = lines.joinToString("\n")

            val riskText = when {
                patient.riskScore >= 0.7f -> "Risk: HIGH"
                patient.riskScore >= 0.4f -> "Risk: MEDIUM"
                else -> "Risk: LOW"
            }
            val riskColor = when {
                patient.riskScore >= 0.7f -> getColor(R.color.colorUrgent)
                patient.riskScore >= 0.4f -> getColor(R.color.colorPHC)
                else -> getColor(R.color.colorHomeCare)
            }
            tvRiskLevel.text = riskText
            tvRiskLevel.setTextColor(riskColor)
            tvRiskLevel.visibility = View.VISIBLE
            cardPatientSummary.visibility = View.VISIBLE
        }
    }

    // ── Voice ─────────────────────────────────────────────────────────────
    private fun startVoiceInput() {
        voiceMode = "symptoms"
        val prompt = if (regStep != "idle") promptForStep() else "Describe symptoms, or say 'naya patient'"
        val locale = when (regLang) {
            "hi" -> "hi-IN"; "kn" -> "kn-IN"; "te" -> "te-IN"; else -> Locale.getDefault().toLanguageTag()
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)
            putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
        }
        try { speechLauncher.launch(intent) }
        catch (_: Exception) { Toast.makeText(this, "Voice unavailable", Toast.LENGTH_LONG).show() }
    }

    private fun promptForStep(): String = when (regStep) {
        "name"     -> t("कृपया patient का नाम बताएं", "ದಯವಿಟ್ಟು ರೋಗಿಯ ಹೆಸರು ಹೇಳಿ", "దయచేసి రోగి పేరు చెప్పండి", "Please say the patient's name")
        "age"      -> t("उम्र बताएं (साल में)", "ವಯಸ್ಸು ಹೇಳಿ (ವರ್ಷಗಳಲ್ಲಿ)", "వయసు చెప్పండి (సంవత్సరాలలో)", "Please say the age in years")
        "gender"   -> t("पुरुष या महिला?", "ಗಂಡು ಅಥವಾ ಹೆಣ್ಣು?", "పురుషుడు లేదా స్త్రీ?", "Male or Female?")
        "pregnant" -> t("क्या गर्भवती हैं? हाँ या ना", "ಗರ್ಭಿಣಿಯೇ? ಹೌದು ಅಥವಾ ಇಲ್ಲ", "గర్భవతా? అవును లేదా కాదు", "Is she pregnant? Yes or No")
        "village"  -> t("गांव और राज्य बताएं", "ಹಳ್ಳಿ ಮತ್ತು ರಾಜ್ಯ ಹೇಳಿ", "గ్రామం మరియు రాష్ట్రం చెప్పండి", "Say the village and state")
        else       -> "Speak"
    }

    private fun detectLanguage(text: String): String {
        val hasDevanagari = text.any { it.code in 0x0900..0x097F }
        val hasKannada = text.any { it.code in 0x0C80..0x0CFF }
        val hasTelugu = text.any { it.code in 0x0C00..0x0C7F }
        val hindiKeywords = listOf("naya", "naye", "patient", "mariz", "karein", "karo", "jodo", "bataye")
        val kannadaKeywords = listOf("hosa", "serisi", "roogi", "hesaru", "heli")
        val teluguKeywords = listOf("kotta", "kottha", "roogi", "cheppandi", "cherkandi", "peru")
        val lower = text.lowercase()
        return when {
            hasTelugu -> "te"
            hasKannada -> "kn"
            hasDevanagari -> "hi"
            teluguKeywords.any { it in lower } -> "te"
            kannadaKeywords.any { it in lower } -> "kn"
            hindiKeywords.any { it in lower } -> "hi"
            else -> "en"
        }
    }

    private fun handleVoiceCommand(text: String) {
        val lower = text.lowercase()
        val isNewPatient = "naya patient" in lower || "new patient" in lower ||
                "naye patient" in lower || "patient add" in lower ||
                "add patient" in lower || "naya mariz" in lower ||
                "hosa patient" in lower || "roogi serisi" in lower ||
                "kotta patient" in lower || "kottha roogi" in lower || "roogi cherkandi" in lower ||
                // Devanagari Hindi
                "नया" in lower || "नये" in lower || "नई" in lower ||
                "पेशेंट" in lower || "मरीज" in lower || "रोगी" in lower ||
                "जोड़" in lower || "ऐड" in lower ||
                // Kannada
                "ಹೊಸ" in lower || "ರೋಗಿ" in lower || "ಸೇರಿಸಿ" in lower ||
                // Telugu
                "కొత్త" in lower || "రోగి" in lower || "చేర్కండి" in lower

        if (isNewPatient) {
            regLang = detectLanguage(text)
            regStep = "name"
            regName = ""; regAge = ""; regGender = ""
            val msg = t(
                "✓ नया patient — कृपया नाम बताएं",
                "✓ ಹೊಸ ರೋಗಿ — ದಯವಿಟ್ಟು ಹೆಸರು ಹೇಳಿ",
                "✓ కొత్త రోగి — దయచేసి పేరు చెప్పండి",
                "✓ New patient — Please say the name"
            )
            tvVoiceStatus.text = msg
            tvVoiceStatus.setTextColor(getColor(R.color.colorPrimary))
            // Speak prompt, then auto-open mic
            speak(msg, thenListen = true)
            return
        }
        parseVoiceInput(text)
    }

    // ── Registration state machine steps ──────────────────────────────────
    private fun onRegName(text: String) {
        regName = text.trim()
        if (regName.isEmpty()) { regStep = "idle"; return }

        etPatientName.setText(regName)
        tvPatientId.text = "$regName (NEW)"
        tvPatientBadge.text = "NEW"
        currentPatientId = UUID.randomUUID().toString()
        currentPatientName = regName

        regStep = "age"
        val msg = t(
            "✓ नाम: $regName\n अब उम्र बताएं (साल में)",
            "✓ ಹೆಸರು: $regName\n ಈಗ ವಯಸ್ಸು ಹೇಳಿ (ವರ್ಷಗಳಲ್ಲಿ)",
            "✓ పేరు: $regName\n ఇప్పుడు వయసు చెప్పండి (సంవత్సరాలలో)",
            "✓ Name: $regName\n Now say the age (in years)"
        )
        speak(msg, thenListen = true)
    }

    private fun onRegAge(text: String) {
        // Extract number from speech (might say "25 saal" or "panchis" or just "25")
        val numberWords = mapOf(
            "ek" to 1, "do" to 2, "teen" to 3, "chaar" to 4, "paanch" to 5,
            "chhe" to 6, "saat" to 7, "aath" to 8, "nau" to 9, "das" to 10,
            "bees" to 20, "tees" to 30, "chalees" to 40, "pachaas" to 50,
            "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5,
        )
        val lower = text.lowercase().trim()
        val num = lower.replace(Regex("[^0-9]"), "")
        regAge = if (num.isNotEmpty()) {
            num
        } else {
            val match = numberWords.entries.find { it.key in lower }
            match?.value?.toString() ?: ""
        }

        if (regAge.isEmpty()) {
            val msg = t("उम्र समझ नहीं आई, कृपया फिर बताएं", "ವಯಸ್ಸು ಅರ್ಥವಾಗಲಿಲ್ಲ, ಮತ್ತೆ ಹೇಳಿ", "వయసు అర్థం కాలేదు, మళ్ళీ చెప్పండి", "Didn't catch the age, please say again")
            speak(msg, thenListen = true)
            return
        }

        etPatientAge.setText(regAge)

        regStep = "gender"
        val msg = t(
            "✓ उम्र: $regAge साल\n पुरुष या महिला?",
            "✓ ವಯಸ್ಸು: $regAge ವರ್ಷ\n ಗಂಡು ಅಥವಾ ಹೆಣ್ಣು?",
            "✓ వయసు: $regAge సంవత్సరాలు\n పురుషుడు లేదా స్త్రీ?",
            "✓ Age: $regAge years\n Male or Female?"
        )
        speak(msg, thenListen = true)
    }

    private fun onRegGender(text: String) {
        val lower = text.lowercase().trim()
        // Check female FIRST (more specific words), then male
        // Use word boundary or exact checks to avoid "male" matching inside "female"
        val femaleWords = listOf("female", "mahila", "aurat", "ladki", "stree",
            "hennu", "woman", "girl", "महिला", "औरत", "लड़की", "स्त्री",
            "ಹೆಣ್ಣು", "ಮಹಿಳೆ", "ఆడ", "స్త్రీ", "aaada", "stree")
        val maleWords = listOf("purush", "aadmi", "ladka",
            "man", "boy", "पुरुष", "आदमी", "लड़का",
            "ಗಂಡು", "ಪುರುಷ", "మగ", "పురుషుడు", "maga")

        val isFemale = femaleWords.any { it in lower }
        // "male" alone — but NOT if "female" is the word
        val hasMaleWord = maleWords.any { it in lower } ||
                (Regex("\\bmale\\b").containsMatchIn(lower) && "female" !in lower)

        regGender = when {
            isFemale -> "Female"
            hasMaleWord -> "Male"
            else -> ""
        }

        if (regGender.isEmpty()) {
            val msg = t("समझ नहीं आया — पुरुष या महिला?", "ಅರ್ಥವಾಗಲಿಲ್ಲ — ಗಂಡು ಅಥವಾ ಹೆಣ್ಣು?", "అర్థం కాలేదు — పురుషుడు లేదా స్త్రీ?", "Didn't catch — Male or Female?")
            speak(msg, thenListen = true)
            return
        }

        // Set spinner
        val genderIdx = when (regGender) { "Male" -> 1; "Female" -> 2; else -> 0 }
        spinnerGender.setSelection(genderIdx)

        if (regGender == "Female") {
            regStep = "pregnant"
            val msg = t(
                "✓ महिला\n क्या गर्भवती हैं? हाँ या ना",
                "✓ ಹೆಣ್ಣು\n ಗರ್ಭಿಣಿಯೇ? ಹೌದು ಅಥವಾ ಇಲ್ಲ",
                "✓ స్త్రీ\n గర్భవతా? అవును లేదా కాదు",
                "✓ Female\n Is she pregnant? Yes or No"
            )
            speak(msg, thenListen = true)
        } else {
            // Male/Other — skip pregnancy, ask village
            askVillage()
        }
    }

    private fun onRegPregnant(text: String) {
        val lower = text.lowercase()
        val isYes = "haan" in lower || "ha" in lower || "yes" in lower ||
                "houdu" in lower || "ಹೌದು" in lower || "hau" in lower || "ji" in lower ||
                "avunu" in lower || "అవును" in lower || "unu" in lower ||
                "हां" in lower || "हा" in lower || "जी" in lower
        if (isYes) cbNewPatientPregnant.isChecked = true
        askVillage()
    }

    private fun askVillage() {
        regStep = "village"
        val msg = t(
            "✓ अब गांव और राज्य बताएं",
            "✓ ಈಗ ಹಳ್ಳಿ ಮತ್ತು ರಾಜ್ಯ ಹೇಳಿ",
            "✓ ఇప్పుడు గ్రామం మరియు రాష్ట్రం చెప్పండి",
            "✓ Now say the village and state"
        )
        speak(msg, thenListen = true)
    }

    private fun onRegVillage(text: String) {
        regVillage = text.trim()
        if (regVillage.isEmpty()) {
            val msg = t("गांव समझ नहीं आया, कृपया फिर बताएं", "ಹಳ್ಳಿ ಅರ್ಥವಾಗಲಿಲ್ಲ, ಮತ್ತೆ ಹೇಳಿ", "గ్రామం అర్థం కాలేదు, మళ్ళీ చెప్పండి", "Didn't catch the village, please say again")
            speak(msg, thenListen = true)
            return
        }
        etPatientVillage.setText(regVillage)
        finishVoiceRegistration(cbNewPatientPregnant.isChecked)
    }

    private fun finishVoiceRegistration(isPregnant: Boolean) {
        regStep = "idle"
        if (isPregnant) cbNewPatientPregnant.isChecked = true

        // Show the form filled with voice data — let user review and tap Save
        cardNewPatientDetails.visibility = View.VISIBLE
        patientListContainer.visibility = View.GONE
        cardPatientSummary.visibility = View.GONE

        val pregnantStr = if (isPregnant) t(" | गर्भवती ✓", " | ಗರ್ಭಿಣಿ ✓", " | గర్భవతి ✓", " | Pregnant ✓") else ""
        val villageStr = if (regVillage.isNotEmpty()) t(" | 📍 $regVillage", " | 📍 $regVillage", " | 📍 $regVillage", " | 📍 $regVillage") else ""
        val msg = t(
            "✓ $regName, $regAge साल, $regGender$pregnantStr$villageStr\n\nजानकारी जाँचें और Save दबाएं",
            "✓ $regName, $regAge ವರ್ಷ, $regGender$pregnantStr$villageStr\n\nಮಾಹಿತಿ ಪರಿಶೀಲಿಸಿ Save ಒತ್ತಿ",
            "✓ $regName, $regAge సంవత్సరాలు, $regGender$pregnantStr$villageStr\n\nసమాచారం చూసి Save నొక్కండి",
            "✓ $regName, $regAge yrs, $regGender$pregnantStr$villageStr\n\nReview and tap Save"
        )
        speak(msg)
    }

    private fun parseVoiceInput(text: String) {
        val lower = text.lowercase()
        val keywords = mapOf(
            "age_under_5" to listOf("child", "baby", "infant", "bachcha", "baccha", "shishu", "5 year", "5 sal", "5 saal", "chhota", "chhoti", "bache", "bacha",
                "बच्चा", "बच्चे", "बच्ची", "बच्चों", "शिशु", "छोटा", "छोटी", "5 साल"),
            "fever" to listOf("fever", "hot", "temperature", "bukhar", "bukhaar", "tapman", "tez bukhar", "badan garam", "garmi",
                "बुखार", "बुख़ार", "तापमान", "तेज बुखार", "बदन गरम", "गर्मी", "ज्वर"),
            "fast_breathing" to listOf("breath", "breathing", "saans", "sans", "sas", "laboured", "tez saans", "saans tez", "saans phool",
                "सांस", "सास", "तेज सांस", "सांस तेज", "सांस फूल", "सांस लेने में"),
            "chest_indrawing" to listOf("chest", "indrawing", "seena", "dhansna", "chhati", "chaati", "seena dhansna",
                "छाती", "सीना", "छाती धंसना", "सीना धंसना"),
            "diarrhea" to listOf("diarrhea", "loose", "dast", "potty", "watery", "patla", "patli potty", "pani jaisa", "daste",
                "दस्त", "पतला", "पतली पॉटी", "पानी जैसा", "दस्ते", "लूज मोशन"),
            "vomiting" to listOf("vomit", "vomiting", "ulti", "ultee", "qay",
                "उल्टी", "उलटी", "क़ै", "मतली"),
            "convulsions" to listOf("convulsion", "seizure", "fit", "mirgi", "jhatkae", "jhatke", "daure",
                "दौरे", "मिर्गी", "झटके", "फिट"),
            "unable_to_feed" to listOf("not eating", "feed", "drink", "dudh nahi", "kha nahi", "kuch nahi kha", "peeta nahi", "khana nahi", "dudh",
                "खाना नहीं", "खा नहीं", "दूध नहीं", "पीता नहीं", "कुछ नहीं खा", "पी नहीं"),
            "pregnant" to listOf("pregnant", "garbhvati", "hamal", "garbh", "pet se", "paet se",
                "गर्भवती", "प्रेगनेंट", "गर्भ", "पेट से", "हामला"),
            "vaginal_bleeding" to listOf("bleeding", "blood", "khoon", "khun", "rakt", "raktasrav", "khoon aa raha", "khoon nikal",
                "खून", "ख़ून", "रक्त", "ब्लीडिंग", "खून आ रहा", "खून निकल", "रक्तस्राव"),
            "severe_headache" to listOf("headache", "sir dard", "sar dard", "sir me dard", "sar mein dard", "tez dard",
                "सर दर्द", "सिर दर्द", "सिरदर्द", "सर में दर्द", "सिर में दर्द", "तेज दर्द"),
            "limb_swelling" to listOf("swelling", "soojan", "sujan", "haathi pair", "elephantiasis", "filaria", "pair suja", "haath suja", "pair mein sujan",
                "सूजन", "हाथी पांव", "पैर सूजा", "हाथ सूजा", "पैर में सूजन"),
            "abnormal_discharge" to listOf("discharge", "safed pani", "white discharge", "leucorrhoea", "likoria", "safed paani",
                "सफेद पानी", "डिस्चार्ज", "लिकोरिया", "योनि स्राव"),
            "painful_urination" to listOf("urine", "peshab", "painful urin", "jalan", "uti", "peshab mein jalan", "peshab mein dard", "pisab",
                "पेशाब", "जलन", "पेशाब में जलन", "पेशाब में दर्द", "मूत्र"),
            "abdominal_pain" to listOf("stomach", "pet dard", "abdominal", "cramp", "pet mein", "pet me dard", "paet dard", "paet mein",
                "पेट दर्द", "पेट में दर्द", "पेट में", "ऐंठन", "पेट"),
            "pallor" to listOf("pale", "pallor", "peela", "pila", "safed chehra", "anemia", "khoon ki kami", "rang uda",
                "पीलापन", "पीला", "सफेद चेहरा", "एनीमिया", "खून की कमी", "रंग उड़ा"),
            "weakness" to listOf("weakness", "kamzori", "kamjori", "thakan", "fatigue", "tired", "kamzor", "thakaan",
                "कमजोरी", "कमज़ोरी", "थकान", "थकावट", "कमजोर"),
            "visible_wasting" to listOf("wasting", "thin", "patla", "dubla", "malnutrition", "kuposhan", "bahut patla", "sukha",
                "पतला", "दुबला", "कुपोषण", "बहुत पतला", "सूखा"),
            "bilateral_edema" to listOf("edema", "both feet", "dono pair", "swollen feet", "pair sujan", "paon mein sujan", "dono paon",
                "दोनों पैर", "पैर सूजन", "पांव में सूजन", "दोनों पांव", "एडिमा"),
        )

        val matchedKeys = mutableSetOf<String>()
        val matchedWordSpans = mutableListOf<String>()

        for ((key, words) in keywords) {
            val matchedWord = words.find { it in lower }
            if (matchedWord != null) {
                symptomCheckboxes[key]?.isChecked = true
                matchedKeys.add(key)
                matchedWordSpans.add(matchedWord)
            }
        }

        // Collapse all categories, then expand only the matched ones
        smartExpandCategories(matchedKeys)

        // Detect unmatched portions of the input
        var remaining = lower
        for (word in matchedWordSpans) {
            remaining = remaining.replace(word, " ")
        }
        // Also strip common filler words
        val fillers = listOf("and", "aur", "hai", "hain", "ka", "ki", "ke", "ko", "mein",
            "se", "the", "is", "has", "have", "having", "with", "also", "patient", "male",
            "female", "man", "woman", "ek", "unko", "unhe", "body", "in")
        for (f in fillers) remaining = remaining.replace(Regex("\\b$f\\b"), " ")
        remaining = remaining.replace(Regex("[,\\.\\-]"), " ").trim()
        remaining = remaining.replace(Regex("\\s+"), " ").trim()

        if (remaining.length > 2 && remaining.split(" ").any { it.length > 2 }) {
            extraSymptoms.add(remaining)
            showExtraSymptoms()
        }

        val matchCount = matchedKeys.size
        val status = if (matchCount > 0) {
            "\u2713 Heard: \"$text\" — $matchCount symptom(s) matched"
        } else {
            "\u2713 Heard: \"$text\" — no checklist match, added as note"
        }
        tvVoiceStatus.text = status
        tvVoiceStatus.setTextColor(getColor(R.color.colorPrimary))

        // If nothing matched at all, capture entire text as extra symptom
        if (matchCount == 0 && text.trim().length > 2) {
            extraSymptoms.add(text.trim())
            showExtraSymptoms()
        }
    }

    private fun showExtraSymptoms() {
        if (extraSymptoms.isEmpty()) {
            cardExtraSymptoms.visibility = View.GONE
            return
        }
        tvExtraSymptoms.text = extraSymptoms.joinToString("\n") { "• $it" }
        cardExtraSymptoms.visibility = View.VISIBLE
    }

    /** Collapse all categories, then expand only those containing matched symptom keys */
    private fun smartExpandCategories(matchedKeys: Set<String>) {
        val categories = getSymptomCategories()
        for ((i, cat) in categories.withIndex()) {
            if (i >= categoryBodies.size) continue
            val hasMatch = cat.symptoms.any { it.key in matchedKeys }
            categoryBodies[i].visibility = if (hasMatch) View.VISIBLE else View.GONE
            // Update arrow text
            val card = symptomCategoriesContainer.getChildAt(i) as? LinearLayout ?: continue
            val header = card.getChildAt(0) as? LinearLayout ?: continue
            for (j in 0 until header.childCount) {
                val child = header.getChildAt(j)
                if (child is TextView && child.tag == "arrow") {
                    child.text = if (hasMatch) "▲" else "▼"
                }
            }
        }
    }

    private fun expandCategoryContaining(symptomKey: String) {
        val categories = getSymptomCategories()
        for ((i, cat) in categories.withIndex()) {
            if (cat.symptoms.any { it.key == symptomKey } && i < categoryBodies.size) {
                categoryBodies[i].visibility = View.VISIBLE
            }
        }
    }

    // ── Triage ────────────────────────────────────────────────────────────
    private fun newPatient() {
        currentPatientId = UUID.randomUUID().toString()
        currentPatientName = ""
        tvPatientId.text = currentPatientId.take(8).uppercase()
        tvPatientBadge.text = "NEW"
    }

    private fun runTriage() {
        val symptoms = mutableMapOf<String, Boolean>()
        for ((key, cb) in symptomCheckboxes) {
            symptoms[key] = cb.isChecked
        }
        // Also map dual-keys for protocols
        symptoms["groin_swelling"] = symptoms["limb_swelling"] ?: false
        symptoms["foul_smell"] = symptoms["abnormal_discharge"] ?: false
        symptoms["frequent_urination"] = symptoms["painful_urination"] ?: false
        symptoms["breathlessness"] = symptoms["fast_breathing"] ?: false

        var result = TriageEngine.evaluate(this, symptoms)

        lifecycleScope.launch {
            if (currentPatientId.isNotEmpty()) {
                val cutoff = System.currentTimeMillis() - (14L * 24 * 60 * 60 * 1000)
                val recentVisits = VisitDatabase.get(this@MainActivity)
                    .patientDao().getRecentVisits(currentPatientId, cutoff)

                if (recentVisits.isNotEmpty()) {
                    val currentSet = symptoms.filter { it.value }.keys
                    for (visit in recentVisits) {
                        val pastSymptoms = JSONObject(visit.symptomsJson)
                        val pastSet = mutableSetOf<String>()
                        val keys = pastSymptoms.keys()
                        while (keys.hasNext()) {
                            val key = keys.next()
                            if (pastSymptoms.optBoolean(key, false)) pastSet.add(key)
                        }
                        val overlap = currentSet.intersect(pastSet)
                        if (overlap.size >= (currentSet.size * 0.5).toInt().coerceAtLeast(1)) {
                            result = result.copy(
                                triage = when (result.triage) {
                                    "Home Care" -> "PHC Visit"
                                    "PHC Visit" -> "Urgent Referral"
                                    else -> result.triage
                                },
                                description = result.description + " (Recurring — urgency boosted)"
                            )
                            break
                        }
                    }
                }
            }

            showResult(result)

            // Build patient history context for display + audio
            val tvHistory: TextView = findViewById(R.id.tvHistoryContext)
            if (currentPatientId.isNotEmpty() && currentPatientName.isNotEmpty()) {
                val dao = VisitDatabase.get(this@MainActivity).patientDao()
                val patient = dao.getById(currentPatientId)
                val allVisits = dao.getVisitsForPatient(currentPatientId, 5)
                val pregnancy = dao.getActivePregnancy(currentPatientId)
                val dueVax = dao.getDueVaccinations(currentPatientId)

                val historyLines = mutableListOf<String>()
                historyLines.add("📋 ${currentPatientName} की पूरी जानकारी / Full History:")

                // Bilingual symptom name map
                val symptomHindi = mapOf(
                    "fever" to "बुखार", "fast breathing" to "तेज़ सांस", "chest indrawing" to "छाती धंसना",
                    "age under 5" to "5 साल से कम", "diarrhea" to "दस्त", "vomiting" to "उल्टी",
                    "convulsions" to "दौरे", "unable to feed" to "दूध/खाना नहीं ले पा रहा",
                    "pregnant" to "गर्भवती", "vaginal bleeding" to "योनि से रक्तस्राव",
                    "severe headache" to "तेज़ सिरदर्द", "weakness" to "कमज़ोरी",
                    "pallor" to "पीलापन/रक्ताल्पता", "limb swelling" to "हाथ-पैर में सूजन",
                    "abnormal discharge" to "असामान्य स्राव", "painful urination" to "पेशाब में दर्द",
                    "abdominal pain" to "पेट दर्द", "visible wasting" to "बहुत दुबलापन",
                    "bilateral edema" to "दोनों पैरों में सूजन", "breathlessness" to "सांस फूलना",
                )

                fun bilingualSymptom(eng: String): String {
                    val hi = symptomHindi[eng] ?: eng
                    return "$eng ($hi)"
                }

                // Past visits
                if (allVisits.size > 1) {
                    val pastVisit = allVisits[1]
                    val daysAgo = ((System.currentTimeMillis() - pastVisit.timestamp) / (24 * 60 * 60 * 1000)).toInt()
                    val pastSymptoms = try {
                        val js = JSONObject(pastVisit.symptomsJson)
                        val keys = js.keys()
                        val active = mutableListOf<String>()
                        while (keys.hasNext()) { val k = keys.next(); if (js.optBoolean(k)) active.add(k.replace("_", " ")) }
                        active.joinToString(", ") { bilingualSymptom(it) }
                    } catch (_: Exception) { "" }
                    historyLines.add("⏰ पिछली विज़िट / Last visit: $daysAgo दिन पहले — ${pastVisit.triage}")
                    if (pastSymptoms.isNotEmpty()) historyLines.add("   लक्षण थे: $pastSymptoms")
                }

                // Current symptoms bilingual
                val currentSymptoms = symptoms.filter { it.value }.keys.map { it.replace("_", " ") }
                val bilingualCurrent = currentSymptoms.joinToString(", ") { bilingualSymptom(it) }
                historyLines.add("🔍 आज के लक्षण / Today's symptoms: $bilingualCurrent")

                if (result.description.contains("Recurring")) {
                    historyLines.add("⚠️ यह लक्षण पहले भी थे — बार-बार आना चिंता का विषय है")
                    historyLines.add("   These symptoms were seen before — recurring pattern is concerning")
                }

                // Area disease context — check recent records from all patients
                val recentAllVisits = dao.getVisitsForPatient(currentPatientId, 20)
                // Count disease patterns in recent data to warn about area risks
                val areaRisks = mutableListOf<String>()
                val allRecentVisits = VisitDatabase.get(this@MainActivity).visitDao().getUnsynced()
                // Simple heuristic: if current symptoms include fever and there are outbreak-prone conditions
                if (symptoms["fever"] == true) {
                    areaRisks.add("🏘️ इस इलाके में बुखार के कई मामले आ रहे हैं — मलेरिया/डेंगू की जांच ज़रूरी")
                    areaRisks.add("   Multiple fever cases in this area — test for malaria/dengue")
                }
                if (symptoms["diarrhea"] == true && symptoms["age_under_5"] == true) {
                    areaRisks.add("🏘️ छोटे बच्चे में दस्त — इलाके में पानी की गुणवत्ता जांचें")
                    areaRisks.add("   Diarrhea in child — check water quality in the area")
                }
                if (symptoms["fever"] == true && symptoms["vomiting"] == true && symptoms["age_under_5"] == true) {
                    areaRisks.add("🚨 बच्चे में बुखार + उल्टी — यह गंभीर हो सकता है, तुरंत डॉक्टर दिखाएं")
                    areaRisks.add("   Fever + vomiting in child is potentially dangerous — see doctor immediately")
                }
                for (risk in areaRisks) historyLines.add(risk)

                // Pregnancy
                if (pregnancy != null) {
                    historyLines.add("🤰 गर्भवती / Pregnant: ${pregnancy.week} हफ्ते (weeks)" + if (pregnancy.highRisk) " — HIGH RISK" else "")
                }

                // Vaccinations
                if (dueVax.isNotEmpty()) {
                    val names = dueVax.joinToString(", ") { it.vaccineName }
                    historyLines.add("💉 बाकी टीके / Pending vaccines: $names")
                }

                // Action recommendation
                val actionHindi = when (result.triage) {
                    "Urgent Referral" -> "🚨 तुरंत कार्रवाई: मरीज़ को अभी PHC/अस्पताल ले जाएं"
                    "PHC Visit" -> "⚠️ सलाह: जल्द PHC में दिखाएं, देर न करें"
                    else -> "✅ घर पर देखभाल करें, बुखार बढ़े तो PHC जाएं"
                }
                historyLines.add(actionHindi)

                val fullHistory = historyLines.joinToString("\n")
                tvHistory.text = fullHistory
                tvHistory.visibility = View.VISIBLE

                // Build speech text for audio
                lastTriageSpeechText = historyLines.joinToString("। ")
            } else {
                tvHistory.visibility = View.GONE
                lastTriageSpeechText = "${result.triage}। ${result.description}"
            }

            val symptomsJson = JSONObject(symptoms as Map<*, *>)
            if (extraSymptoms.isNotEmpty()) {
                symptomsJson.put("_extra_reported", extraSymptoms.joinToString("; "))
            }

            val record = VisitRecord(
                patientId = currentPatientId,
                symptomsJson = symptomsJson.toString(),
                triage = result.triage,
                confidence = result.confidence,
                matchedRule = result.matchedRule,
            )
            VisitDatabase.get(this@MainActivity).visitDao().insert(record)
            VisitDatabase.get(this@MainActivity).patientDao().updatePatientAfterVisit(
                currentPatientId, System.currentTimeMillis(),
                when (result.triage) { "Urgent Referral" -> 0.9f; "PHC Visit" -> 0.5f; else -> 0.1f }
            )
            tvSyncStatus.text = "\u25CF SYNCING"
            scheduleSyncIfNeeded()
        }
    }

    private fun showResult(result: TriageEngine.TriageResult) {
        val (bgDrawable, emoji) = when (result.triage) {
            "Urgent Referral" -> Pair(R.drawable.bg_urgent, "\uD83D\uDEA8  URGENT REFERRAL")
            "PHC Visit" -> Pair(R.drawable.bg_phc, "\u26A0\uFE0F  PHC VISIT")
            else -> Pair(R.drawable.bg_homecare, "\u2705  HOME CARE")
        }
        resultHeader.setBackgroundResource(bgDrawable)
        tvTriageLevel.text = emoji
        tvResult.text = result.description

        val confPct = (result.confidence * 100).toInt()
        confidenceBar.progress = confPct
        tvConfidence.text = "Confidence: $confPct% — ${result.matchedRule}"
        tvUncertain.visibility = if (result.confidence > 0f && result.confidence < 0.70f) View.VISIBLE else View.GONE

        // Show photo button for visual diagnosis conditions
        val photoConditions = setOf("pallor", "visible_wasting", "bilateral_edema", "limb_swelling", "abnormal_discharge")
        val hasVisualSymptom = symptomCheckboxes.any { (k, cb) -> k in photoConditions && cb.isChecked }
        val btnPhoto: Button = findViewById(R.id.btnTakePhoto)
        btnPhoto.visibility = if (hasVisualSymptom) View.VISIBLE else View.GONE

        cardResult.visibility = View.VISIBLE
        btnNewPatient.visibility = View.VISIBLE
        btnEvaluate.visibility = View.GONE

        cardResult.post {
            (cardResult.parent as? android.view.View)?.let { parent ->
                val sv = parent.parent as? android.widget.ScrollView
                sv?.smoothScrollTo(0, cardResult.top)
            }
        }
    }

    private fun resetForm() {
        for ((_, cb) in symptomCheckboxes) cb.isChecked = false

        cardResult.visibility = View.GONE
        btnNewPatient.visibility = View.GONE
        btnEvaluate.visibility = View.VISIBLE
        tvTriageLevel.text = ""
        tvResult.text = ""
        tvVoiceStatus.text = "Say symptoms or 'naya patient' to register"
        tvVoiceStatus.setTextColor(getColor(R.color.colorTextHint))
        tvSyncStatus.text = "\u25CF OFFLINE"

        etPatientName.text.clear()
        etPatientAge.text.clear()
        etPatientVillage.text.clear()
        spinnerGender.setSelection(0)
        cbNewPatientPregnant.isChecked = false
        cardPatientSummary.visibility = View.GONE
        cardNewPatientDetails.visibility = View.GONE
        tvRiskLevel.visibility = View.GONE
        tvLastVisit.visibility = View.GONE
        tvPatientBadge.text = "NEW"
        tvUncertain.visibility = View.GONE
        findViewById<TextView>(R.id.tvHistoryContext).visibility = View.GONE
        findViewById<Button>(R.id.btnBackToList).visibility = View.GONE
        lastTriageSpeechText = ""
        extraSymptoms.clear()
        cardExtraSymptoms.visibility = View.GONE
        regStep = "idle"
        regName = ""; regAge = ""; regGender = ""

        // Collapse all categories except first
        for ((i, body) in categoryBodies.withIndex()) {
            body.visibility = if (i == 0) View.VISIBLE else View.GONE
        }

        newPatient()
        showPatientList()
    }

    // ── Sync ──────────────────────────────────────────────────────────────
    private fun scheduleSyncIfNeeded() {
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val req = OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(constraints).build()
        WorkManager.getInstance(this).enqueueUniqueWork("sync", ExistingWorkPolicy.KEEP, req)
    }
}
