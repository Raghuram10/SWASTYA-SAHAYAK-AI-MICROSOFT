package com.swasthya.sahayak

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Vaccination Tracker — India National Immunisation Schedule (RCH 2024).
 * Shows per-patient vaccination status: done / due / overdue / not yet.
 */
class VaccinationActivity : AppCompatActivity() {

    // India NIS schedule: (vaccine name, age description, due_at_months)
    private val SCHEDULE = listOf(
        Triple("BCG", "Birth", 0),
        Triple("OPV-0", "Birth", 0),
        Triple("HepB Birth Dose", "Birth", 0),
        Triple("OPV-1", "6 Weeks", 1),
        Triple("Pentavalent-1", "6 Weeks", 1),
        Triple("PCV-1", "6 Weeks", 1),
        Triple("RVV-1", "6 Weeks", 1),
        Triple("OPV-2", "10 Weeks", 2),
        Triple("Pentavalent-2", "10 Weeks", 2),
        Triple("PCV-2", "10 Weeks", 2),
        Triple("RVV-2", "10 Weeks", 2),
        Triple("OPV-3", "14 Weeks", 3),
        Triple("Pentavalent-3", "14 Weeks", 3),
        Triple("PCV-3", "14 Weeks", 3),
        Triple("IPV", "14 Weeks", 3),
        Triple("MR-1", "9-12 Months", 9),
        Triple("JE-1", "9-12 Months", 9),
        Triple("Vitamin A (1st)", "9 Months", 9),
        Triple("DPT Booster-1", "16-24 Months", 16),
        Triple("OPV Booster", "16-24 Months", 16),
        Triple("MR-2", "16-24 Months", 16),
        Triple("JE-2", "16-24 Months", 16),
        Triple("Vitamin A (2nd)", "16 Months", 16),
        Triple("DPT Booster-2", "5-6 Years", 60),
    )

    private var currentPatientId: String = ""
    private var currentPatientName: String = ""
    private var patientAgeMonths: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        currentPatientId = intent.getStringExtra("patient_id") ?: ""
        currentPatientName = intent.getStringExtra("patient_name") ?: "Unknown"
        patientAgeMonths = intent.getIntExtra("age_months", 0)

        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(Color.parseColor("#EEF2FF"))
        }

        // Header
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#1565C0"))
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, (40 * resources.displayMetrics.density).toInt(), pad, pad)
            addView(TextView(this@VaccinationActivity).apply {
                text = "💉 Vaccination Tracker"
                textSize = 22f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
            })
            addView(TextView(this@VaccinationActivity).apply {
                text = "$currentPatientName · ${patientAgeMonths} months old"
                textSize = 14f
                setTextColor(Color.parseColor("#B3D4FF"))
                setPadding(0, (4 * resources.displayMetrics.density).toInt(), 0, 0)
            })
        })

        // Legend
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            val pad = (12 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
            gravity = android.view.Gravity.CENTER
            addView(makeChip("✅ Done", "#2E7D32"))
            addView(makeChip("🟠 Due", "#E65100"))
            addView(makeChip("🔴 Overdue", "#C62828"))
            addView(makeChip("— Not yet", "#9E9E9E"))
        })

        // Vaccination list
        val listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(listContainer)

        scroll.addView(root)
        setContentView(scroll)

        // Load vaccine status
        lifecycleScope.launch {
            val dao = VisitDatabase.get(this@VaccinationActivity).patientDao()
            val allVax = dao.getAllVaccinations(currentPatientId)
            val doneNames = allVax.filter { it.administeredAtMillis != null }.map { it.vaccineName }.toSet()

            for ((name, ageLabel, dueMonth) in SCHEDULE) {
                val isDone = doneNames.contains(name)
                val isDue = !isDone && patientAgeMonths >= dueMonth && patientAgeMonths < dueMonth + 3
                val isOverdue = !isDone && patientAgeMonths >= dueMonth + 3
                val notYet = !isDone && patientAgeMonths < dueMonth

                val status = when {
                    isDone -> "✅"
                    isOverdue -> "🔴"
                    isDue -> "🟠"
                    else -> "—"
                }
                val statusColor = when {
                    isDone -> "#2E7D32"
                    isOverdue -> "#C62828"
                    isDue -> "#E65100"
                    else -> "#9E9E9E"
                }
                val statusText = when {
                    isDone -> "Done"
                    isOverdue -> "OVERDUE"
                    isDue -> "DUE NOW"
                    else -> "Not yet"
                }

                val row = LinearLayout(this@VaccinationActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    setBackgroundColor(Color.WHITE)
                    val padH = (16 * resources.displayMetrics.density).toInt()
                    val padV = (14 * resources.displayMetrics.density).toInt()
                    setPadding(padH, padV, padH, padV)
                    val params = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    params.bottomMargin = (2 * resources.displayMetrics.density).toInt()
                    layoutParams = params

                    // If due/overdue → tappable to mark as done
                    if (isDue || isOverdue) {
                        setOnClickListener { markAsDone(name, listContainer) }
                    }
                }

                row.addView(TextView(this@VaccinationActivity).apply {
                    text = status
                    textSize = 18f
                    setPadding(0, 0, (12 * resources.displayMetrics.density).toInt(), 0)
                })

                val textCol = LinearLayout(this@VaccinationActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                textCol.addView(TextView(this@VaccinationActivity).apply {
                    text = name
                    textSize = 15f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.parseColor("#212121"))
                })
                textCol.addView(TextView(this@VaccinationActivity).apply {
                    text = ageLabel
                    textSize = 12f
                    setTextColor(Color.parseColor("#616161"))
                })
                row.addView(textCol)

                row.addView(TextView(this@VaccinationActivity).apply {
                    text = statusText
                    textSize = 12f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.parseColor(statusColor))
                })

                listContainer.addView(row)
            }
        }
    }

    private fun makeChip(text: String, color: String): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 11f
            setTextColor(Color.parseColor(color))
            setPadding(
                (8 * resources.displayMetrics.density).toInt(),
                (4 * resources.displayMetrics.density).toInt(),
                (8 * resources.displayMetrics.density).toInt(),
                (4 * resources.displayMetrics.density).toInt()
            )
        }
    }

    private fun markAsDone(vaccineName: String, container: LinearLayout) {
        val builder = android.app.AlertDialog.Builder(this)
        builder.setTitle("Mark $vaccineName as administered?")
        builder.setMessage("This will record the vaccine as given today.")
        builder.setPositiveButton("✓ Mark Done") { _, _ ->
            lifecycleScope.launch {
                val dao = VisitDatabase.get(this@VaccinationActivity).patientDao()
                dao.insertVaccination(Vaccination(
                    id = UUID.randomUUID().toString(),
                    patientId = currentPatientId,
                    vaccineName = vaccineName,
                    administeredAtMillis = System.currentTimeMillis(),
                    isDue = false,
                    isOverdue = false
                ))
                Toast.makeText(this@VaccinationActivity, "$vaccineName marked as done", Toast.LENGTH_SHORT).show()
                recreate() // Refresh the view
            }
        }
        builder.setNegativeButton("Cancel", null)
        builder.show()
    }
}
