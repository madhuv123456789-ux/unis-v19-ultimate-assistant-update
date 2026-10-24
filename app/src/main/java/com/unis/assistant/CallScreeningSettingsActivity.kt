package com.unis.assistant

import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class CallScreeningSettingsActivity : Activity() {
    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var repository: CallScreeningSettingsRepository
    private lateinit var enableSwitch: Switch
    private lateinit var roleStatus: TextView
    private lateinit var lastStatus: TextView
    private lateinit var languageSpinner: Spinner
    private lateinit var allowListInput: android.widget.EditText
    private lateinit var blockListInput: android.widget.EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = CallScreeningSettingsRepository(this)
        buildScreen()
        loadSettings()
    }

    override fun onResume() {
        super.onResume()
        refreshRoleStatus()
        if (::repository.isInitialized) loadSettings()
    }

    override fun onDestroy() {
        activityScope.cancel()
        super.onDestroy()
    }

    private fun buildScreen() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(24), dp(22), dp(24))
        }
        val scroll = ScrollView(this).apply {
            addView(content)
        }
        setContentView(scroll)

        content.addView(text("UNIS call screening", 24f, bold = true))
        content.addView(text(
            "Android lets a selected call-screening app identify a caller and allow, silence, or reject the call.",
            15f
        ), fieldMargins())

        roleStatus = text("", 15f)
        content.addView(roleStatus, fieldMargins())
        content.addView(button("Select UNIS as call-screening app") {
            requestScreeningRole()
        }, fieldMargins())

        enableSwitch = Switch(this).apply {
            text = "Enable local call screening"
            textSize = 16f
            setOnCheckedChangeListener { _, checked ->
                activityScope.launch {
                    repository.setEnabled(checked)
                    refreshRoleStatus()
                }
            }
        }
        content.addView(enableSwitch, fieldMargins())

        content.addView(text("Important Android limitation", 18f, bold = true), fieldMargins())
        content.addView(text(
            "CallScreeningService does not provide the caller's audio and cannot ask the caller questions. " +
                "UNIS cannot locally recognize or classify a caller's spoken reason, and it cannot answer " +
                "a carrier call from this service. Incoming calls are allowed unless their number is in " +
                "your block list. UNIS can announce the visible caller name or number to you.",
            14f
        ), fieldMargins())
        content.addView(text(
            "Microphone permission is not requested here: it would capture sound near your phone, not the remote caller.",
            14f
        ), fieldMargins())

        content.addView(text("Announcement language", 16f, bold = true), fieldMargins())
        languageSpinner = Spinner(this)
        languageSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            listOf("English (US)", "हिन्दी", "తెలుగు", "தமிழ்")
        )
        content.addView(languageSpinner, fieldMargins())

        content.addView(text("Allow-list numbers (one per line)", 16f, bold = true), fieldMargins())
        allowListInput = numberListInput()
        content.addView(allowListInput, fieldMargins())
        content.addView(text("Block-list numbers (one per line)", 16f, bold = true), fieldMargins())
        blockListInput = numberListInput()
        content.addView(blockListInput, fieldMargins())
        content.addView(button("Save local settings") { saveSettings() }, fieldMargins())

        lastStatus = text("Status: Not checked yet.", 14f)
        content.addView(lastStatus, fieldMargins())
    }

    private fun loadSettings() {
        activityScope.launch {
            try {
                val settings = repository.read()
                enableSwitch.setOnCheckedChangeListener(null)
                enableSwitch.isChecked = settings.enabled
                enableSwitch.setOnCheckedChangeListener { _, checked ->
                    activityScope.launch {
                        repository.setEnabled(checked)
                        refreshRoleStatus()
                    }
                }
                languageSpinner.setSelection(
                    CallScreeningSettingsRepository.SUPPORTED_LANGUAGES
                        .indexOf(settings.languageTag).coerceAtLeast(0)
                )
                allowListInput.setText(settings.allowList.joinToString("\n"))
                blockListInput.setText(settings.blockList.joinToString("\n"))
                lastStatus.text = "Latest status: ${settings.lastStatus}"
                refreshRoleStatus()
            } catch (error: Exception) {
                lastStatus.text = "Could not load local call settings: ${error.message.orEmpty()}"
            }
        }
    }

    private fun saveSettings() {
        val languageTag = CallScreeningSettingsRepository.SUPPORTED_LANGUAGES
            .getOrElse(languageSpinner.selectedItemPosition) { "en-US" }
        activityScope.launch {
            try {
                repository.setLanguageTag(languageTag)
                repository.setAllowList(parseNumbers(allowListInput.text.toString()))
                repository.setBlockList(parseNumbers(blockListInput.text.toString()))
                Toast.makeText(this@CallScreeningSettingsActivity, "Local call settings saved.", Toast.LENGTH_SHORT).show()
                loadSettings()
            } catch (error: Exception) {
                lastStatus.text = "Could not save local call settings: ${error.message.orEmpty()}"
            }
        }
    }

    private fun refreshRoleStatus() {
        val held = CallScreeningSettingsRepository.isScreeningRoleHeld(this)
        roleStatus.text = when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ->
                "Call screening requires Android 10 or later."
            held ->
                "Call-screening role: enabled."
            else ->
                "Call-screening role: not selected. UNIS cannot screen calls until you select it above."
        }
    }

    private fun requestScreeningRole() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Toast.makeText(this, "Android 10 or later is required for the screening role.", Toast.LENGTH_LONG).show()
            return
        }
        val roleManager = getSystemService(RoleManager::class.java)
        if (roleManager == null || !roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
            lastStatus.text = "This device does not expose Android's call-screening role."
            startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
            return
        }
        if (roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
            refreshRoleStatus()
            return
        }
        @Suppress("DEPRECATION")
        startActivityForResult(
            roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING),
            REQUEST_SCREENING_ROLE
        )
    }

    @Deprecated("Deprecated by Android; retained for compatibility with minSdk 26.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_SCREENING_ROLE) refreshRoleStatus()
    }

    private fun numberListInput(): android.widget.EditText =
        android.widget.EditText(this).apply {
            hint = "+14155550123"
            minLines = 2
            maxLines = 5
            inputType = android.text.InputType.TYPE_CLASS_PHONE or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

    private fun text(value: String, size: Float, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

    private fun button(label: String, action: () -> Unit) =
        Button(this).apply {
            text = label
            setOnClickListener { action() }
        }

    private fun fieldMargins() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply {
        topMargin = dp(10)
        bottomMargin = dp(8)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun parseNumbers(value: String): Set<String> =
        value.lineSequence()
            .map(String::trim)
            .filter { it.isNotEmpty() }
            .toSet()

    private companion object {
        const val REQUEST_SCREENING_ROLE = 7021
    }
}
