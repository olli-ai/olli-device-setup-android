package ai.olli.devicesetup.sample

import ai.olli.devicesetup.sample.databinding.ActivityOnboardingBinding
import ai.olli.devicesetup.sample.ui.attachClearButton
import ai.olli.devicesetup.sample.ui.fitAboveKeyboard
import ai.olli.devicesetup.sample.ui.updateClearButton
import ai.olli.devicesetup.sample.onboarding.OnboardingApi
import ai.olli.devicesetup.sample.onboarding.OnboardingException
import ai.olli.devicesetup.sample.onboarding.OnboardingRequest
import ai.olli.devicesetup.sample.onboarding.OnboardingStore
import ai.olli.devicesetup.sample.org.OrganizationStore
import android.graphics.Color
import android.graphics.Rect
import android.os.Bundle
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * After the organization code: the user enters Application ID, End User ID, Device ID and
 * (optional) Persona Code; the app onboards the device, saves the result (tokens, MQTT...) and
 * opens [MainActivity]. Shown on every launch until an onboarding succeeds.
 */
class OnboardingActivity : ComponentActivity() {

    private lateinit var binding: ActivityOnboardingBinding
    private val api by lazy { OnboardingApi(this) }
    private var job: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (AppRoute.screenFor(this) != OnboardingActivity::class.java) {
            AppRoute.go(this)
            return
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        binding = ActivityOnboardingBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyWindowInsets()

        val orgCode = OrganizationStore(this).load()!!.code
        binding.account.text = Session.accountLabel(this)
        binding.orgInfo.text = getString(R.string.onb_org, orgCode)
        binding.deviceIdDesc.text = getString(R.string.desc_device_id, orgCode)
        // Clear buttons; "Next" goes to the next field (nextFocusForward), "Done" on the last one submits.
        binding.applicationId.attachClearButton(binding.applicationIdClear)
        binding.endUserId.attachClearButton(binding.endUserIdClear)
        binding.deviceId.attachClearButton(binding.deviceIdClear)
        binding.personaCode.attachClearButton(binding.personaCodeClear)
        binding.btnContinue.setOnClickListener { submit(orgCode) }
        binding.personaCode.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) { submit(orgCode); true } else false
        }
        binding.btnLogout.setOnClickListener { Session.logout(this) }
        setLoading(false)
        // The saved onboarding expired (at launch, or while Main was open): say why.
        if (OnboardingStore(this).consumeExpiredNotice()) {
            showError(getString(R.string.onb_expired))
        }
    }

    private fun submit(orgCode: String) {
        if (job?.isActive == true) return
        val applicationId = binding.applicationId.text.toString().trim()
        val endUserId = binding.endUserId.text.toString().trim()
        val deviceId = binding.deviceId.text.toString().trim()
        val personaCode = binding.personaCode.text.toString().trim().ifEmpty { null }
        val fields = listOf(binding.applicationId, binding.endUserId, binding.deviceId, binding.personaCode)
        fields.forEach { it.error = null }

        // 1. Required fields: every empty one is marked, and the user is told which are missing.
        val missing = listOf(
            binding.applicationId to R.string.name_application_id,
            binding.endUserId to R.string.name_end_user_id,
            binding.deviceId to R.string.name_device_id,
        ).filter { (field, _) -> field.text.isNullOrBlank() }
        if (missing.isNotEmpty()) {
            missing.forEach { (field, _) -> field.error = getString(R.string.error_required) }
            missing.first().first.requestFocus()
            val message = getString(R.string.error_missing_fields, missing.joinToString(", ") { getString(it.second) })
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            showError(message)
            return
        }

        // 2. Format: letters, digits, ".", "_" and "-", at most 64.
        val badFormat = listOf(
            binding.endUserId to endUserId,
            binding.deviceId to deviceId,
            binding.personaCode to personaCode,
        ).firstOrNull { (_, value) -> value != null && !ID_RULE.matches(value) }?.first
        if (badFormat != null) {
            badFormat.error = getString(R.string.error_id_format)
            badFormat.requestFocus()
            return
        }
        hideKeyboard()
        showError(null)
        setLoading(true)
        job = lifecycleScope.launch {
            try {
                val data = api.onboard(orgCode, applicationId, OnboardingRequest(endUserId, deviceId, personaCode))
                OnboardingStore(this@OnboardingActivity).save(data)
                Toast.makeText(
                    this@OnboardingActivity,
                    getString(R.string.onb_success, data.deviceSerialNumber ?: "$orgCode-$deviceId"),
                    Toast.LENGTH_SHORT,
                ).show()
                AppRoute.go(this@OnboardingActivity)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = (e as? OnboardingException)?.message ?: e.message ?: e.javaClass.simpleName
                Toast.makeText(this@OnboardingActivity, R.string.onb_failed, Toast.LENGTH_SHORT).show()
                showError(getString(R.string.onb_failed_detail, reason))
            } finally {
                setLoading(false)
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        binding.loading.isVisible = loading
        listOf(binding.applicationId, binding.endUserId, binding.deviceId, binding.personaCode, binding.btnContinue, binding.btnLogout)
            .forEach { it.isEnabled = !loading }
        binding.applicationId.updateClearButton(binding.applicationIdClear)
        binding.endUserId.updateClearButton(binding.endUserIdClear)
        binding.deviceId.updateClearButton(binding.deviceIdClear)
        binding.personaCode.updateClearButton(binding.personaCodeClear)
    }

    private fun showError(message: String?) {
        binding.error.text = message
        binding.error.isVisible = !message.isNullOrBlank()
    }

    /** Padding for the system bars and the keyboard; the form scrolls above the keyboard. */
    private fun applyWindowInsets() = binding.scroll.fitAboveKeyboard(this)

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            val focused = currentFocus
            if (focused is EditText) {
                val r = Rect()
                focused.getGlobalVisibleRect(r)
                if (!r.contains(ev.rawX.toInt(), ev.rawY.toInt())) hideKeyboard()
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun hideKeyboard() {
        val focused = currentFocus ?: return
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(focused.windowToken, 0)
        focused.clearFocus()
    }

    private companion object {
        /** end_user_id / device_id rule: letters, digits, ".", "_" and "-", at most 64. */
        val ID_RULE = Regex("^[A-Za-z0-9._-]{1,64}$")
    }
}
