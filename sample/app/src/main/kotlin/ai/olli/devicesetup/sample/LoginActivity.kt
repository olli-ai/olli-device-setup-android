package ai.olli.devicesetup.sample

import ai.olli.devicesetup.sample.auth.AuthApi
import ai.olli.devicesetup.sample.auth.AuthException
import ai.olli.devicesetup.sample.auth.AuthSession
import ai.olli.devicesetup.sample.auth.FakeAuthApi
import ai.olli.devicesetup.sample.auth.GoogleSignIn
import ai.olli.devicesetup.sample.auth.SessionStore
import ai.olli.devicesetup.sample.databinding.ActivityLoginBinding
import ai.olli.devicesetup.sample.net.DebugNotifications
import ai.olli.devicesetup.sample.ui.attachClearButton
import ai.olli.devicesetup.sample.ui.fitAboveKeyboard
import ai.olli.devicesetup.sample.ui.updateClearButton
import android.graphics.Color
import android.graphics.Rect
import android.os.Bundle
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.util.Patterns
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
 * Launcher screen: log in with email + password or with Google, then the organization code screen.
 * A saved session skips this screen. The tokens of the session are filled in step 4.
 */
class LoginActivity : ComponentActivity() {

    private lateinit var binding: ActivityLoginBinding
    private val api: AuthApi by lazy { AuthApi.create(this) }
    private lateinit var sessionStore: SessionStore
    private var loginJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sessionStore = SessionStore(this)
        if (sessionStore.load() != null) {
            AppRoute.go(this) // logged in: organization code screen, or Main
            return
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyWindowInsets()
        setupPasswordToggle()
        binding.email.attachClearButton(binding.emailClear)
        binding.password.attachClearButton(binding.passwordClear)

        binding.fakeNote.isVisible = api is FakeAuthApi
        binding.btnLogin.setOnClickListener { loginWithEmail() }
        binding.password.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) { loginWithEmail(); true } else false
        }
        // Google login is temporarily disabled: GOOGLE_LOGIN_ENABLED brings it back.
        binding.googleDivider.isVisible = GOOGLE_LOGIN_ENABLED
        binding.btnGoogle.isVisible = GOOGLE_LOGIN_ENABLED
        if (GOOGLE_LOGIN_ENABLED) binding.btnGoogle.setOnClickListener { loginWithGoogle() }
        setLoading(false)
        DebugNotifications.requestIfNeeded(this)
    }

    // ---- Login --------------------------------------------------------------------------------------

    private fun loginWithEmail() {
        if (loginJob?.isActive == true) return
        val email = binding.email.text.toString().trim()
        val password = binding.password.text.toString()
        binding.email.error = null
        binding.password.error = null
        when {
            !Patterns.EMAIL_ADDRESS.matcher(email).matches() -> {
                binding.email.error = getString(R.string.error_email_invalid)
                binding.email.requestFocus()
                return
            }
            password.length < MIN_PASSWORD_LENGTH -> {
                binding.password.error = getString(R.string.error_password_short)
                binding.password.requestFocus()
                return
            }
        }
        hideKeyboard()
        runLogin { api.loginWithEmail(email, password) }
    }

    private fun loginWithGoogle() {
        if (loginJob?.isActive == true) return
        hideKeyboard()
        val clientId = BuildConfig.GOOGLE_WEB_CLIENT_ID
        if (clientId.isBlank()) {
            if (api is FakeAuthApi) {
                // No Google Cloud project yet: lets the flow be tried with the simulated API.
                Toast.makeText(this, R.string.google_simulated, Toast.LENGTH_SHORT).show()
                runLogin { api.loginWithGoogle(FAKE_GOOGLE_ID_TOKEN) }
            } else {
                showError(getString(R.string.error_google_client_id))
            }
            return
        }
        runLogin {
            val idToken = GoogleSignIn(this, clientId).requestIdToken()
            if (idToken == null) {
                // The user closed the account picker: not an error.
                Toast.makeText(this, R.string.login_google_cancelled, Toast.LENGTH_SHORT).show()
                return@runLogin null
            }
            api.loginWithGoogle(idToken)
        }
    }

    /** Runs one login attempt: loading state, error message, then saves the session and opens Main. */
    private fun runLogin(block: suspend () -> AuthSession?) {
        showError(null)
        setLoading(true)
        loginJob = lifecycleScope.launch {
            try {
                val session = block() ?: return@launch
                sessionStore.save(session)
                Toast.makeText(this@LoginActivity, R.string.login_success, Toast.LENGTH_SHORT).show()
                AppRoute.go(this@LoginActivity)
            } catch (e: CancellationException) {
                throw e // screen closed during the login
            } catch (e: Exception) {
                // AuthException carries a message for the user; anything else (Credential Manager,
                // Play services...) must not crash the screen either.
                val reason = (e as? AuthException)?.message ?: e.message ?: e.javaClass.simpleName
                Toast.makeText(this@LoginActivity, R.string.login_failed, Toast.LENGTH_SHORT).show()
                showError(getString(R.string.login_failed_detail, reason))
            } finally {
                setLoading(false)
            }
        }
    }

    // ---- UI state -----------------------------------------------------------------------------------

    private fun setLoading(loading: Boolean) {
        if (!::binding.isInitialized) return
        binding.loading.isVisible = loading
        listOf(binding.email, binding.password, binding.passwordToggle, binding.btnLogin, binding.btnGoogle)
            .forEach { it.isEnabled = !loading }
        binding.btnGoogle.alpha = if (loading) 0.6f else 1f
        binding.email.updateClearButton(binding.emailClear)
        binding.password.updateClearButton(binding.passwordClear)
    }

    private fun showError(message: String?) {
        binding.error.text = message
        binding.error.isVisible = !message.isNullOrBlank()
    }

    // ---- Edge-to-edge and keyboard -----------------------------------------------------------------

    /** Padding for the system bars and the keyboard; the form scrolls above the keyboard. */
    private fun applyWindowInsets() = binding.scroll.fitAboveKeyboard(this)

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && ::binding.isInitialized) {
            val focused = currentFocus
            if (focused is EditText) {
                val r = Rect()
                val t = Rect()
                focused.getGlobalVisibleRect(r)
                binding.passwordToggle.getGlobalVisibleRect(t)
                val c = Rect().also { binding.passwordClear.getGlobalVisibleRect(it) }
                val x = ev.rawX.toInt()
                val y = ev.rawY.toInt()
                if (!r.contains(x, y) && !t.contains(x, y) && !c.contains(x, y)) hideKeyboard()
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun hideKeyboard() {
        val focused = currentFocus ?: return
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(focused.windowToken, 0)
        focused.clearFocus()
    }

    private fun setupPasswordToggle() {
        val field = binding.password
        val toggle = binding.passwordToggle
        var visible = false
        fun render() {
            val selection = field.selectionEnd
            field.transformationMethod =
                if (visible) HideReturnsTransformationMethod.getInstance() else PasswordTransformationMethod.getInstance()
            if (selection >= 0) field.setSelection(selection.coerceAtMost(field.length()))
            toggle.setImageResource(if (visible) R.drawable.ic_visibility_off else R.drawable.ic_visibility)
            toggle.contentDescription = getString(if (visible) R.string.cd_hide_password else R.string.cd_show_password)
        }
        render()
        toggle.setOnClickListener { visible = !visible; render() }
    }

    private companion object {
        const val MIN_PASSWORD_LENGTH = 6
        /** Temporarily off: the Google button and the "or" divider are hidden. */
        const val GOOGLE_LOGIN_ENABLED = false
        const val FAKE_GOOGLE_ID_TOKEN = "fake-google-id-token"
    }
}
