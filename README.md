# 🏥 Swasthya Sahayak AI

**Offline-first AI clinical decision-support for India's 1 million ASHA health workers.**

Built for [Microsoft AI Unlocked Hackathon](https://microsoft.acehacker.com/aiunlocked/) · IIM Bangalore · Team: Product Geeks

---

## The Problem

India's frontline ASHA workers serve **600M+ rural patients** with **zero AI tools, zero internet, and zero patient memory**. Every visit starts from scratch. Critical cases go undetected. Outbreaks spread unchecked.

## What We Built

A **three-layer intelligence stack** that works from zero-connectivity villages to cloud-connected supervisors:

| Layer | Where | What |
|-------|-------|------|
| **Rule Engine** | On-device, offline, <50ms | WHO-IMNCI protocol triage → RED / ORANGE / GREEN |
| **MedGemma AI** | Cloud API (Gemma-3-27b) | Medical Q&A, triage explanations, RAG over health docs |
| **Supervisor Dashboard** | Web browser | Outbreak radar, patient heatmap, doctor photo review |

---

## Features (End-to-End)

### 📱 Android App (Kotlin)
- **Voice-first patient registration** — speak name, age, gender, village in Hindi/Kannada/Telugu/English; auto-fills form
- **Multilingual symptom checklist** — 23 symptoms across 7 categories, fully translated in 4 languages
- **Hindi Devanagari voice matching** — "बच्चों को बुखार और सर दर्द" auto-checks fever + headache + child <5
- **Offline triage engine** — WHO-IMNCI protocol rules, <50ms, works at zero signal
- **Confidence scores** — every triage shows RED/ORANGE/GREEN with confidence %; uncertain cases flagged for nurse review
- **Patient memory** — returning patients show last triage, risk level, pregnancy status, overdue vaccinations, village
- **ASHABot Q&A** — tap 💬 to ask medical questions by voice/text; answers from MedGemma + RAG in selected language
- **Stigma-safe private mode** — sensitive symptoms (pregnancy, discharge, bleeding) show patient-facing screen
- **Photo capture** — photograph rashes, pallor, swelling; photos sync to doctor review queue
- **Automatic sync** — WorkManager pushes visits to backend when connectivity returns
- **Language selector** — page-level Hindi/Kannada/Telugu/English; changes symptoms, prompts, triage labels, voice

### 🖥️ Supervisor Dashboard (Web)
- **Live stats** — Total visits, Urgent referrals, PHC visits, Home care counts
- **AI pattern insight** — MedGemma-generated 2-sentence trend analysis from recent records
- **Recent field visits table** — patient, village, triage badge, confidence, symptoms
- **Patient heatmap** — Leaflet map with per-village circles sized by patient density
- **Outbreak radar** — auto-clusters cases by condition + village in 72h window
- **Doctor review panel** — login-protected; review photos, submit diagnosis + severity + action notes
- **Photo review queue** — pending photos with triage context; doctor confirms or re-triages

### 🧠 AI / RAG / MedGemma
- **TF-IDF RAG** — 15 NHM/WHO health documents, 132 chunks, zero-infra (scikit-learn, no FAISS)
- **MedGemma** — Google's Gemma-3-27b-it as first-choice medical AI via Gemini API
- **Multi-provider fallback** — MedGemma → Groq → Azure OpenAI → OpenAI → Gemini
- **Language-enforced responses** — answers are ENTIRELY in the requested language (no mixing)
- **24h answer caching** — repeat questions served from cache
- **RAG source citations** — every answer shows which health doc it came from

### 🔧 Protocol Engine
- **11 YAML protocols** — pneumonia, diarrhea, pregnancy danger, malaria, anemia, UTI, etc.
- **Compiled to JSON** — loaded in Android and Python evaluator
- **Weighted scoring** — each symptom has a weight; total → confidence → triage decision
- **Auditable** — every rule traceable to WHO-IMNCI or NHM guideline

---

## Repo Structure

```
android-app/          Kotlin Android app (offline triage + voice + sync)
  app/src/main/java/  MainActivity, TriageEngine, SyncWorker, SeedData
  app/src/main/res/   Layouts, drawables, colors
backend/              FastAPI backend (dashboard + AI + sync)
  main.py             All routes + embedded supervisor dashboard HTML
  rag.py              TF-IDF retrieval over health docs
  health_docs/        15 NHM/WHO markdown documents
protocol-engine/      YAML protocols → compiled JSON → triage rules
  protocols/          11 disease protocol YAML files
  evaluator.py        Python rule evaluator
tests/                Automated test suites
  test_rag.py         RAG + MedGemma + integration tests (29 tests)
  test_e2e.py         End-to-end API tests
deployment/           Docker Compose + Azure Bicep IaC
docs/                 Architecture, API spec, triage rules, demo scenario
.env.example          Credential template (never commit .env)
```

---

## Getting Started (First-Time Setup)

### Prerequisites
- **Python 3.10+** (for backend)
- **Android Studio** (for app) with JDK 17
- **ADB** (comes with Android Studio SDK)
- A physical Android phone OR emulator (API 26+)

### Step 1: Clone the repo
```bash
git clone https://github.com/your-org/swasthya-sahayak-ai.git
cd swasthya-sahayak-ai
```

### Step 2: Set up environment
```bash
cp .env.example .env
```
Edit `.env` and add your API key:
```env
GEMINI_API_KEY=your-google-ai-studio-key
MEDGEMMA_ENABLED=true
MEDGEMMA_MODEL=gemma-3-27b-it
GEMINI_MODEL=gemini-2.5-flash-lite
```
Get a free Gemini API key at: https://aistudio.google.com/app/apikey

Optional (for full Azure stack):
```env
AZURE_OPENAI_ENDPOINT=https://your-resource.openai.azure.com/
AZURE_OPENAI_KEY=your-key
AZURE_STORAGE_CONNECTION_STRING=your-connection-string
GROQ_API_KEY=gsk_your-groq-key
```

### Step 3: Start the backend
```bash
cd backend
pip install -r requirements.txt
cd ..
python -m uvicorn backend.main:app --host 0.0.0.0 --port 8080
```
Or on Windows:
```powershell
cd backend
pip install -r requirements.txt
python -m uvicorn main:app --host 0.0.0.0 --port 8080
```

Verify: Open http://localhost:8080 — you should see the Supervisor Dashboard.

### Step 4: Build the Android app
1. Open `android-app/` in Android Studio
2. Edit `android-app/local.properties`:
   ```properties
   backendUrl=http\://10.0.2.2\:8080
   ```
   For a physical device, use your PC's local IP:
   ```properties
   backendUrl=http\://192.168.x.x\:8080
   ```
   Or use ADB reverse (recommended for physical device):
   ```properties
   backendUrl=http\://127.0.0.1\:8080
   ```
3. Build → Make Project (or `./gradlew assembleDebug`)
4. Install on device

### Step 5: Connect physical device
```bash
adb install -r android-app/app/build/outputs/apk/debug/app-debug.apk
adb reverse tcp:8080 tcp:8080
adb shell am start -n com.swasthya.sahayak/.MainActivity
```

### Step 6: Run tests
```bash
# RAG + MedGemma unit tests (no backend needed):
python tests/test_rag.py

# Full integration tests (backend must be running):
python tests/test_rag.py --integration

# All tests:
python tests/run_all_tests.py
```

---

## How It Works

### Patient Flow (ASHA Worker)
```
1. Open app → Select language (Hindi/Kannada/Telugu/English)
2. Tap "new patient" or select returning patient
3. Voice registration: Name → Age → Gender → Pregnant? → Village
4. Speak symptoms: "बच्चे को बुखार और तेज सांस है"
   → Auto-checks: fever ✓, fast_breathing ✓, age_under_5 ✓
5. Tap EVALUATE → Triage: 🚨 URGENT REFERRAL (85%)
6. Tap 🔊 Listen → Hindi audio explanation
7. Tap 💬 ASHABot → Ask follow-up: "क्या करना चाहिए?"
   → MedGemma answers in Hindi with protocol citations
8. Record syncs to backend → appears on supervisor dashboard
```

### Supervisor Flow (PHC Doctor)
```
1. Open http://localhost:8080 in browser
2. See: 7 visits, 4 urgent, 2 PHC, 1 home care
3. AI insight: "Potential respiratory cluster in Rampur..."
4. Map shows: Rampur (3 patients), Sitapur (2), Varanasi (1)
5. Click 🩺 Doctor → Login (admin/admin)
6. Review photo queue → Confirm diagnosis → Action notes
7. Outbreak radar: auto-alerts for village clusters
```

---

## API Reference

| Endpoint | Method | Description |
|----------|--------|-------------|
| `/` | GET | Supervisor dashboard (HTML) |
| `/health` | GET | Service status + RAG + MedGemma info |
| `/sync-record` | POST | Receive visit from Android app |
| `/records` | GET | All synced visits (JSON array) |
| `/cases-summary` | GET | Stats + AI pattern insight |
| `/ask-knowledge` | POST | Q&A with RAG + MedGemma |
| `/rag-stats` | GET | Health doc corpus stats |
| `/outbreak-radar` | GET | 72h village cluster analysis |
| `/photo-review-queue` | GET | Pending photo reviews |
| `/photo-diagnosis` | POST | Doctor submits photo diagnosis |

---

## Tech Stack

| Component | Technology |
|-----------|------------|
| Android App | Kotlin, Room SQLite, WorkManager, CameraX |
| Voice Input | Android SpeechRecognizer (on-device STT) |
| Triage Engine | Custom rule engine (YAML → JSON), <50ms |
| Backend | FastAPI (Python 3.12), uvicorn |
| Medical AI | MedGemma (Gemma-3-27b-it) via Google GenAI SDK |
| RAG | TF-IDF (scikit-learn), 15 NHM/WHO health docs |
| Dashboard | Embedded HTML/JS/CSS in FastAPI, Leaflet.js maps |
| Storage | In-memory (demo) / Azure Blob Storage (production) |
| Sync | Android WorkManager, OkHttp |
| Deployment | Docker, Azure Container Apps, Bicep IaC |

---

## Azure Credentials (Optional — for full cloud deployment)

| Credential | Where in Azure Portal |
|---|---|
| `AZURE_STORAGE_CONNECTION_STRING` | Storage Account → Access keys |
| `AZURE_OPENAI_ENDPOINT` | Azure OpenAI → Keys and Endpoint |
| `AZURE_OPENAI_KEY` | Same page, Key 1 |
| `AZURE_SPEECH_KEY` | AI Speech → Keys and Endpoint (for Android `local.properties`) |

---

## Future Roadmap

### Phase 2 — On-Device AI (Post-Hackathon)
- [ ] MedGemma 4B INT4 on-device via llama.cpp JNI — fully offline medical reasoning
- [ ] On-device triage explanations without cloud dependency
- [ ] Dynamic follow-up questions based on symptom combinations

### Phase 3 — Scale & Integration
- [ ] ABDM (Ayushman Bharat Digital Mission) health record integration
- [ ] ABHA ID linking for national patient registry
- [ ] Aadhaar-based OTP login for ASHA workers
- [ ] ANM/CHO role support with elevated permissions

### Phase 4 — Advanced Intelligence
- [ ] FAISS/pgvector embedding-based RAG replacing TF-IDF
- [ ] Fine-tuned MedGemma on Indian public health protocols
- [ ] Photo AI — on-device skin condition classification (trained on doctor-reviewed images)
- [ ] Predictive risk scoring using longitudinal patient history
- [ ] Automatic ASHA performance analytics

### Phase 5 — National Deployment
- [ ] Multi-state rollout (Karnataka, UP, Bihar pilot)
- [ ] State-level outbreak surveillance dashboard
- [ ] Integration with NHM supply chain (ORS, antibiotics stock tracking)
- [ ] Community health scorecard per village
- [ ] WhatsApp bot bridge for ASHAs without smartphones

---

## Team

**Product Geeks** — Microsoft AI Unlocked Hackathon, IIM Bangalore

---

## License

This project is built for the Microsoft AI Unlocked hackathon. See LICENSE for details.

---

> *"300M+ at-risk patients depend on ASHA workers who have no AI decision support, no patient memory, and no tool that works where there is zero internet. We built that tool."*
