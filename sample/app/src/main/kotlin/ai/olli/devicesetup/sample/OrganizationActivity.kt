package ai.olli.devicesetup.sample

import ai.olli.devicesetup.sample.databinding.ActivityOrganizationBinding
import ai.olli.devicesetup.sample.ui.attachClearButton
import ai.olli.devicesetup.sample.ui.fitAboveKeyboard
import ai.olli.devicesetup.sample.ui.updateClearButton
import ai.olli.devicesetup.sample.org.OrganizationApi
import ai.olli.devicesetup.sample.org.OrganizationException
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
 * After login: the user enters the organization code (also the device name prefix). The app gets the
 * organization's BLE values with it, saves them and opens the device onboarding screen. Shown again on every launch
 * until a code is validated.
 */
class OrganizationActivity : ComponentActivity() {

    private lateinit var binding: ActivityOrganizationBinding
    private val api by lazy { OrganizationApi(this) }
    private val store by lazy { OrganizationStore(this) }
    private var job: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (AppRoute.screenFor(this) != OrganizationActivity::class.java) {
            AppRoute.go(this)
            return
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        binding = ActivityOrganizationBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyWindowInsets()

        binding.account.text = Session.accountLabel(this)
        binding.orgCode.attachClearButton(binding.orgCodeClear)
        binding.btnContinue.setOnClickListener { submit() }
        binding.orgCode.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) { submit(); true } else false
        }
        binding.btnLogout.setOnClickListener { Session.logout(this) }
        setLoading(false)
    }

    private fun submit() {
        if (job?.isActive == true) return
        val code = binding.orgCode.text.toString().trim()
        binding.orgCode.error = null
        if (code.isEmpty()) {
            binding.orgCode.error = getString(R.string.error_org_empty)
            binding.orgCode.requestFocus()
            return
        }
        hideKeyboard()
        showError(null)
        setLoading(true)
        job = lifecycleScope.launch {
            try {
                val org = api.fetchDeviceSetup(code)
                store.save(org)
                Toast.makeText(this@OrganizationActivity, R.string.org_success, Toast.LENGTH_SHORT).show()
                AppRoute.go(this@OrganizationActivity)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val network = (e as? OrganizationException)?.reason == OrganizationException.Reason.NETWORK
                val message = if (network) getString(R.string.error_org_network, e.message.orEmpty())
                else getString(R.string.error_org_invalid)
                Toast.makeText(this@OrganizationActivity, message, Toast.LENGTH_SHORT).show()
                showError(message)
            } finally {
                setLoading(false)
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        binding.loading.isVisible = loading
        binding.orgCode.isEnabled = !loading
        binding.btnContinue.isEnabled = !loading
        binding.btnLogout.isEnabled = !loading
        binding.orgCode.updateClearButton(binding.orgCodeClear)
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
}
