package ai.olli.devicesetup.sample

import ai.olli.devicesetup.OlliConnectionListener
import ai.olli.devicesetup.OlliConnectionType
import ai.olli.devicesetup.OlliDeviceErrorCode
import ai.olli.devicesetup.OlliDeviceSetup
import ai.olli.devicesetup.OlliErrorCode
import ai.olli.devicesetup.OlliLogEntry
import ai.olli.devicesetup.OlliLogLevel
import ai.olli.devicesetup.OlliResult
import ai.olli.devicesetup.model.OlliBleConfig
import ai.olli.devicesetup.model.OlliSetupInput
import ai.olli.devicesetup.model.OlliWifiNetwork
import ai.olli.devicesetup.sample.databinding.ActivityMainBinding
import ai.olli.devicesetup.sample.databinding.ItemRowBinding
import ai.olli.devicesetup.sample.databinding.ItemWifiBinding
import ai.olli.devicesetup.sample.databinding.ViewStepActionBinding
import ai.olli.devicesetup.sample.databinding.ViewStepOptionsBinding
import ai.olli.devicesetup.sample.net.DebugNotifications
import ai.olli.devicesetup.sample.net.Redact
import ai.olli.devicesetup.sample.onboarding.OnboardingApi
import ai.olli.devicesetup.sample.onboarding.OnboardingData
import ai.olli.devicesetup.sample.onboarding.OnboardingException
import ai.olli.devicesetup.sample.onboarding.OnboardingRequest
import ai.olli.devicesetup.sample.onboarding.OnboardingStore
import ai.olli.devicesetup.sample.org.OrganizationStore
import ai.olli.devicesetup.sample.ui.attachClearButton
import ai.olli.devicesetup.sample.ui.fitAboveKeyboard
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.text.style.ForegroundColorSpan
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.chuckerteam.chucker.api.Chucker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.time.Duration.Companion.milliseconds

/**
 * Sample app: walks through the 4 steps of the SDK with Bluetooth or Wi-Fi (device AP).
 *
 * Opened after login, organization code and device onboarding (see [AppRoute]): the device prefix
 * and the BLE credentials come from the organization, the step 4 tokens and MQTT values from the
 * onboarding.
 */
class MainActivity : ComponentActivity() {

    /** The validated organization (OrganizationActivity): device prefix and Bluetooth credentials. */
    private val organization by lazy { OrganizationStore(this).load() }

    /** The device onboarding result (OnboardingActivity): the step 4 tokens and MQTT values. */
    /** Replaced when another device is picked in step 1 ([onboardSelectedDevice]). */
    private var onboarding: OnboardingData? = null

    /** The token refresh loop ([watchOnboardingExpiry]), restarted after a new onboarding. */
    private var expiryWatch: Job? = null

    /** The onboarding call for a device picked in step 1, cancelled when another one is picked. */
    private var onboardJob: Job? = null

    // mtuSize (517) and packageLength (200) keep the SDK defaults.
    private val bleConfig by lazy {
        val c = organization!!.config
        OlliBleConfig(
            authPass = c.authPass.orEmpty(),
            serviceUuid = c.serviceUuid.orEmpty(),
            authUuid = c.authUuid.orEmpty(),
            scanWifiUuid = c.scanWifiUuid.orEmpty(),
            aesKey = c.aesKey.orEmpty(),
            aesIv = c.aesIv.orEmpty(),
        )
    }
    private val connectWifiUuid by lazy { organization!!.config.connectWifiUuid.orEmpty() }

    private lateinit var binding: ActivityMainBinding
    private var type = OlliConnectionType.BLUETOOTH

    private var afterPermission: (() -> Unit)? = null
    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
            val denied = granted.filterValues { !it }.keys
            if (denied.isEmpty()) afterPermission?.invoke() else print("Permission denied: $denied")
            afterPermission = null
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Light background: dark system bar icons in both light and dark system themes, no scrim.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        if (AppRoute.screenFor(this) != MainActivity::class.java) {
            // Logged out, or no organization code yet.
            AppRoute.go(this)
            return
        }
        onboarding = OnboardingStore(this).load()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyWindowInsets()
        // Saved session skips the login screen: ask here too (debug, for the Chucker notification).
        DebugNotifications.requestIfNeeded(this)

        binding.sdkVersion.text = "SDK ${OlliDeviceSetup.version}"
        if (savedInstanceState == null) {
            // The organization code is the device name prefix.
            organization?.code?.let(binding.prefix::setText)
            // Step 2: the serial created by the onboarding is the device name "<ORG_CODE>-<device id>".
            onboarding?.deviceSerialNumber?.takeIf { it.isNotBlank() }
                ?.let(binding.deviceName::setText)
            // Step 4 values from the device onboarding (OnboardingActivity).
            onboarding?.let(::renderOnboarding)
            // Editable, with defaults.
            binding.language.setText(DEFAULT_LANGUAGE)
            binding.timezone.setText(TimeZone.getDefault().id)
            binding.dateTime.setText(nowDateTime())
        }
        renderAccount()
        binding.btnLogout.setOnClickListener { confirmLogout() }
        watchOnboardingExpiry()
        renderBleInfo()
        binding.btnResetOptions.setOnClickListener {
            fillDefaultOptions()
            print("Timeouts and retries reset to the SDK defaults")
        }
        binding.modeBle.setOnClickListener { selectType(OlliConnectionType.BLUETOOTH) }
        binding.modeWifi.setOnClickListener { selectType(OlliConnectionType.WIFI) }
        binding.actionScan.button.setOnClickListener { step1Scan() }
        binding.actionConnect.button.setOnClickListener { step2Connect() }
        binding.actionWifiList.button.setOnClickListener { step3WifiList() }
        binding.actionSetup.button.setOnClickListener { step4Setup() }
        setLoading(null, null)
        binding.btnDisconnect.setOnClickListener {
            OlliDeviceSetup.disconnect()
            connected = false
            print("Disconnected")
        }
        binding.btnClearLog.setOnClickListener { binding.log.text = "" }
        binding.btnShareLog.setOnClickListener { LogShare.share(this, binding.log.text) }
        // SDK log: every stage of every step, so a failure shows exactly where the flow stopped.
        (application as SampleApp).sdkLogSink = ::printSdkLog
        (application as SampleApp).deviceTrafficSink = ::print
        // Chucker UI with the Wifi-mode device requests (debug builds; no-op in release).
        binding.btnHttpInspector.isVisible = BuildConfig.DEBUG
        binding.btnHttpInspector.setOnClickListener { startActivity(Chucker.getLaunchIntent(this)) }

        val saved = savedInstanceState?.getString(KEY_TYPE)?.let(OlliConnectionType::valueOf)
        renderType(saved ?: OlliConnectionType.BLUETOOTH)
        if (savedInstanceState == null) fillDefaultOptions()
        // Rotation...: the SDK keeps the connection, keep the button states.
        connected = savedInstanceState?.getBoolean(KEY_CONNECTED) == true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_TYPE, type.name)
        outState.putBoolean(KEY_CONNECTED, connected)
    }

    /**
     * The loss of the current connection was already shown. A loss is reported twice when a step is
     * running: by its result (DEVICE_DISCONNECTED) and by the connection listener. Reset by every connect.
     */
    private var connectionLostShown = false

    /**
     * The app is connected to a device (step 2 succeeded, no loss / disconnect since). Not connected:
     * "Connect" enabled, steps 3-4 disabled. Connected: "Connect" disabled, steps 3-4 enabled.
     */
    private var connected = false
        set(value) {
            field = value
            if (::binding.isInitialized) setLoading(runningAction, null)
        }

    /**
     * Connection events from the SDK (main thread). A loss while a step runs is already reported by
     * that step (DEVICE_DISCONNECTED); here we handle the loss between steps (user choosing a Wi-Fi...).
     */
    private val connectionListener = object : OlliConnectionListener {
        override fun onConnected(deviceName: String, type: OlliConnectionType) {
            print("Connected to $deviceName (${label(type)})")
        }

        override fun onConnectionLost(
            deviceName: String,
            type: OlliConnectionType,
            reason: String
        ) {
            print("Connection to $deviceName lost: $reason")
            connected = false
            if (runningAction == null) {
                onConnectionLost(
                    getString(R.string.step_idle),
                    OlliResult.Failure(OlliErrorCode.DEVICE_DISCONNECTED, reason)
                )
            }
        }
    }

    override fun onDestroy() {
        OlliDeviceSetup.removeConnectionListener(connectionListener)
        val app = application as SampleApp
        if (app.sdkLogSink == ::printSdkLog) app.sdkLogSink = null
        if (app.deviceTrafficSink == ::print) app.deviceTrafficSink = null
        if (isFinishing) OlliDeviceSetup.disconnect()
        super.onDestroy()
    }

    // ---- Login session -----------------------------------------------------------------------------

    private fun confirmLogout() {
        AlertDialog.Builder(this)
            .setTitle(R.string.logout_title)
            .setMessage(R.string.logout_message)
            .setPositiveButton(R.string.action_logout) { _, _ -> logout() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun logout() = Session.logout(this)

    /**
     * Keeps the device tokens valid: [REFRESH_BEFORE_EXPIRY_MS] before expires_at the app gets new ones (v1/device-tokens/refresh),
     * saves them and updates step 4 (access token, refresh token, expires at). Runs while the screen
     * is visible, so an expiry passed in the background is refreshed when the app comes back.
     * Network / server error: retried after [REFRESH_RETRY_MS]. Refresh token refused: the user
     * onboards again.
     */
    private fun watchOnboardingExpiry() {
        expiryWatch?.cancel()
        expiryWatch = lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                val store = OnboardingStore(this@MainActivity)
                val api = OnboardingApi(this@MainActivity)
                while (true) {
                    val expiry = store.expiryMillis() ?: return@repeatOnLifecycle
                    // A little before expires_at, so step 4 never sends a token about to expire.
                    delay(
                        (expiry - REFRESH_BEFORE_EXPIRY_MS - System.currentTimeMillis()).coerceAtLeast(
                            0
                        ).milliseconds
                    )
                    val current = store.load() ?: return@repeatOnLifecycle
                    val applicationId = current.applicationId
                    val refreshToken = current.refreshToken
                    if (applicationId.isNullOrBlank() || refreshToken.isNullOrBlank()) {
                        onTokensRejected(store, "no application id / refresh token to refresh with")
                        return@repeatOnLifecycle
                    }
                    print("Device access token expires soon: refreshing…")
                    try {
                        val updated =
                            store.updateTokens(api.refreshTokens(applicationId, refreshToken))
                                ?: return@repeatOnLifecycle
                        updated.accessToken?.let(binding.accessToken::setText)
                        updated.refreshToken?.let(binding.refreshToken::setText)
                        binding.expiresAt.setText(updated.expiresAt.orEmpty())
                        print("Device tokens refreshed, expire at ${updated.expiresAt ?: "?"}")
                        Toast.makeText(
                            this@MainActivity,
                            R.string.tokens_refreshed,
                            Toast.LENGTH_SHORT
                        ).show()
                    } catch (e: OnboardingException) {
                        if (e.rejected) {
                            onTokensRejected(store, e.message.orEmpty())
                            return@repeatOnLifecycle
                        }
                        print("${e.message}; retry in ${REFRESH_RETRY_MS / 1000} s")
                        delay(REFRESH_RETRY_MS)
                    }
                }
            }
        }
    }

    /** Account line: the user and the onboarded device serial. */
    private fun renderAccount() {
        binding.account.text = listOfNotNull(
            Session.accountLabel(this),
            onboarding?.deviceSerialNumber?.let { getString(R.string.device_serial, it) },
        ).joinToString("\n")
        binding.account.isVisible = binding.account.text.isNotEmpty()
    }

    /** Step 4 fields filled from an onboarding result. */
    private fun renderOnboarding(o: OnboardingData) {
        o.mqtt?.url?.takeIf { it.isNotBlank() }?.let(binding.mqttUrl::setText)
        binding.accessToken.setText(o.accessToken.orEmpty())
        binding.refreshToken.setText(o.refreshToken.orEmpty())
        binding.expiresAt.setText(o.expiresAt.orEmpty())
        binding.voiceUrl.setText(o.voiceUrl.orEmpty())
        o.deviceSerialNumber?.let(binding.serialNumber::setText)
        o.applicationId?.let(binding.applicationId::setText)
        o.mqtt?.token?.let(binding.mqttToken::setText)
        o.mqtt?.environment?.takeIf { it.isNotBlank() }?.let(binding.environment::setText)
    }

    /**
     * Step 1: a device other than the onboarded one is picked. Its name is "<ORG_CODE>-<device id>",
     * so the device is onboarded again (same application, end user and persona) and the new
     * [OnboardingData] replaces the saved one. On failure the previous onboarding is kept.
     */
    private fun onboardSelectedDevice(name: String) {
        val current = onboarding ?: return
        if (name == current.deviceSerialNumber) {
            onboardJob?.cancel()
            return
        }
        val orgCode = organization?.code ?: return
        val deviceId = name.removePrefix("$orgCode-")
        val applicationId = current.applicationId
        val endUserId = current.endUserId
        if (applicationId.isNullOrBlank() || endUserId.isNullOrBlank() || deviceId.isBlank()) {
            print("Cannot onboard $name: no application id / end user id saved")
            return
        }
        val request = OnboardingRequest(endUserId, deviceId, current.personaCode?.takeIf { it.isNotBlank() })
        onboardJob?.cancel()
        onboardJob = lifecycleScope.launch {
            print("Onboarding $name → org=$orgCode applicationId=$applicationId endUserId=$endUserId deviceId=$deviceId personaCode=${request.personaCode}")
            try {
                val data = OnboardingApi(this@MainActivity).onboard(orgCode, applicationId, request)
                OnboardingStore(this@MainActivity).save(data)
                onboarding = data
                renderOnboarding(data)
                renderAccount()
                watchOnboardingExpiry()
                print("Onboarded ${data.deviceSerialNumber}: tokens expire at ${data.expiresAt ?: "?"}")
                toast(getString(R.string.onb_success, data.deviceSerialNumber ?: name))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = e.message ?: e.javaClass.simpleName
                print("Onboarding $name failed: $reason (keeping ${current.deviceSerialNumber})")
                toast(getString(R.string.onb_failed_detail, reason))
            }
        }
    }

    /** The refresh token is refused: the onboarding is removed and the user onboards again. */
    private fun onTokensRejected(store: OnboardingStore, reason: String) {
        print("Cannot refresh the device tokens: $reason")
        store.expire()
        OlliDeviceSetup.disconnect()
        Toast.makeText(this, R.string.onb_expired, Toast.LENGTH_LONG).show()
        AppRoute.go(this)
    }

    // ---- Bluetooth credentials (step 2) -------------------------------------------------------------

    /** The organization's BLE values, shown in step 2 when Bluetooth is selected, with "Copy all". */
    private fun renderBleInfo() {
        val org = organization ?: return
        val c = org.config
        val rows = listOf(
            R.string.ble_auth_pass to c.authPass,
            R.string.ble_service_uuid to c.serviceUuid,
            R.string.ble_scan_wifi_uuid to c.scanWifiUuid,
            R.string.ble_auth_uuid to c.authUuid,
            R.string.ble_connect_wifi_uuid to c.connectWifiUuid,
            R.string.ble_aes_key to c.aesKey,
            R.string.ble_aes_iv to c.aesIv,
        ).map { (label, value) -> getString(label) to value.orEmpty() }
        binding.bleInfoTitle.text = getString(R.string.ble_info_title, org.code)
        binding.bleInfoValues.text = rows.joinToString("\n") { (k, v) -> "$k: $v" }
        binding.btnCopyBle.setOnClickListener {
            val text =
                "organization_code: ${org.code}\n" + rows.joinToString("\n") { (k, v) -> "$k: $v" }
            getSystemService(ClipboardManager::class.java).setPrimaryClip(
                ClipData.newPlainText(
                    "BLE credentials",
                    text
                )
            )
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
        }
    }

    // ---- Edge-to-edge -----------------------------------------------------------------------------

    /**
     * Pads the ScrollView with the system bars, cutout and keyboard, so its viewport ends above the
     * keyboard and the focused field (e.g. the Wi-Fi password after picking a network) is scrolled
     * into view. Same as the form screens ([fitAboveKeyboard]).
     */
    private fun applyWindowInsets() = binding.scroll.fitAboveKeyboard(this)

    // ---- Keyboard and password fields -----------------------------------------------------------

    /** Tapping outside the focused text field closes the keyboard and clears the focus. */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            val focused = currentFocus
            if (focused is EditText) {
                val r = Rect()
                focused.getGlobalVisibleRect(r)
                if (!r.contains(ev.rawX.toInt(), ev.rawY.toInt()) && !isOnPasswordToggle(ev)) {
                    focused.clearFocus()
                    WindowCompat.getInsetsController(window, focused)
                        .hide(WindowInsetsCompat.Type.ime())
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    /** The eye, clear and copy buttons keep the keyboard open: they act on the field next to them. */
    private fun isOnPasswordToggle(ev: MotionEvent): Boolean =
        (listOf(binding.apPasswordToggle, binding.wifiPasswordToggle) + fieldButtons).any { v ->
            val r = Rect()
            v.isShown && v.getGlobalVisibleRect(r) && r.contains(ev.rawX.toInt(), ev.rawY.toInt())
        }

    /** Eye button: shows / hides the password, keeping the cursor position. */
    private fun setupPasswordToggle(field: EditText, toggle: ImageButton) {
        fun render(visible: Boolean) {
            val selection = field.selectionEnd
            field.transformationMethod =
                if (visible) HideReturnsTransformationMethod.getInstance() else PasswordTransformationMethod.getInstance()
            if (selection >= 0) field.setSelection(selection.coerceAtMost(field.length()))
            toggle.setImageResource(if (visible) R.drawable.ic_visibility_off else R.drawable.ic_visibility)
            toggle.contentDescription =
                getString(if (visible) R.string.cd_hide_password else R.string.cd_show_password)
        }

        var visible = false
        render(visible)
        toggle.setOnClickListener {
            visible = !visible
            render(visible)
        }
    }

    // ---- Clear and copy buttons -------------------------------------------------------------------

    /** Clear button of every text field (except timeouts / retries: "Reset" restores them). */
    private val clearButtons by lazy {
        with(binding) {
            listOf(
                prefix to prefixClear, deviceName to deviceNameClear, apPassword to apPasswordClear,
                ssid to ssidClear, wifiPassword to wifiPasswordClear,
                language to languageClear, timezone to timezoneClear, dateTime to dateTimeClear,
            )
        }
    }

    /** Copy button of every step 4 field. */
    private val copyButtons by lazy {
        with(binding) {
            listOf(
                ssid to ssidCopy,
                wifiPassword to wifiPasswordCopy,
                mqttUrl to mqttUrlCopy,
                accessToken to accessTokenCopy,
                refreshToken to refreshTokenCopy,
                expiresAt to expiresAtCopy,
                voiceUrl to voiceUrlCopy,
                serialNumber to serialNumberCopy,
                applicationId to applicationIdCopy,
                mqttToken to mqttTokenCopy,
                environment to environmentCopy,
                language to languageCopy,
                timezone to timezoneCopy,
                dateTime to dateTimeCopy,
            )
        }
    }

    private val fieldButtons by lazy { clearButtons.map { it.second } + copyButtons.map { it.second } }

    private fun setupFieldButtons() {
        // Wi-Fi SSID / password (step 4): the clear button is always shown.
        val alwaysShown = setOf(binding.ssid, binding.wifiPassword)
        clearButtons.forEach { (field, button) ->
            field.attachClearButton(
                button,
                alwaysVisible = field in alwaysShown
            )
        }
        copyButtons.forEach { (field, button) -> button.setOnClickListener { copyField(field) } }
    }

    /** Copies the field's text; the toast names the field (its title). Passwords are marked sensitive. */
    private fun copyField(field: EditText) {
        // Name in the toast: the field's title ("<id>Label"), else its hint.
        val labelId = resources.getIdentifier(
            resources.getResourceEntryName(field.id) + "Label",
            "id",
            packageName
        )
        val name = (findViewById<android.widget.TextView>(labelId)?.text ?: field.hint)?.toString()
            .orEmpty()
        val text = field.text.toString()
        if (text.isEmpty()) {
            Toast.makeText(this, getString(R.string.copy_empty, name), Toast.LENGTH_SHORT).show()
            return
        }
        val clip = ClipData.newPlainText(name, text)
        if (field === binding.wifiPassword && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Android 13+: the system copy preview hides the value.
            clip.description.extras = android.os.PersistableBundle().apply {
                putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        Toast.makeText(this, getString(R.string.copied_field, name), Toast.LENGTH_SHORT).show()
    }

    // ---- Setup method -----------------------------------------------------------------------------

    private fun selectType(newType: OlliConnectionType) {
        if (newType == type) return
        // A connection belongs to one type: switching closes it and clears the previous results.
        OlliDeviceSetup.disconnect()
        connected = false
        binding.devices.removeAllViews()
        binding.wifiList.removeAllViews()
        actions.forEach { it.status.isVisible = false }
        renderType(newType)
        fillDefaultOptions(onlyTypeDependent = true)
        print("Setup method: ${label(newType)}")
    }

    private fun renderType(newType: OlliConnectionType) {
        type = newType
        val ble = newType == OlliConnectionType.BLUETOOTH
        binding.modeBle.isSelected = ble
        binding.modeWifi.isSelected = !ble
        binding.modeNote.isVisible = ble
        binding.apPasswordGroup.isVisible = !ble
        binding.bleInfo.isVisible = ble && organization != null
    }

    private fun label(t: OlliConnectionType) =
        if (t == OlliConnectionType.BLUETOOTH) "Bluetooth" else "Wifi (AP)"

    // ---- Steps ------------------------------------------------------------------------------------

    private fun step1Scan() {
        val prefix = binding.prefix.text.toString()
        val opts = readOptions(binding.optionsScan, getString(R.string.step1)) ?: return
        runStep(
            action = binding.actionScan,
            stepName = getString(R.string.step1),
            loading = R.string.loading_scan,
            before = { binding.devices.removeAllViews() },
            sent = listOf(
                "call" to "scanDevices", "prefix" to prefix, "type" to type,
                "timeout" to (opts.timeout ?: "SDK default"), "retryCount" to opts.retry,
            ),
            received = { devices ->
                listOf("devices = ${devices.size}") + devices.map { d ->
                    "- name=${d.name} serial=${d.serial} type=${d.type} rssi=${d.rssi} dBm address=${d.address}"
                }
            },
            call = {
                OlliDeviceSetup.scanDevices(
                    prefix,
                    type,
                    timeout = opts.timeout,
                    retryCount = opts.retry
                )
            },
        ) { devices ->
            devices.forEach { d ->
                addRow(
                    binding.devices,
                    d.name,
                    "${d.rssi} dBm"
                ) {
                    binding.deviceName.setText(d.name)
                    onboardSelectedDevice(d.name)
                }
            }
            if (devices.isEmpty()) getString(R.string.result_scan_empty)
            else getString(R.string.result_scan_found, devices.size)
        }
    }

    private fun step2Connect(confirmedShortTimeout: Boolean = false) {
        val name = binding.deviceName.text.toString()
        val apPassword = binding.apPassword.text.toString()
        val opts = readOptions(binding.optionsConnect, getString(R.string.step2)) ?: return
        val timeout = opts.timeout
        if (type == OlliConnectionType.WIFI && timeout != null && timeout < MIN_WIFI_CONNECT_TIMEOUT_MS && !confirmedShortTimeout) {
            // Joining the device AP (after the user approves the system dialog) takes several seconds.
            AlertDialog.Builder(this)
                .setTitle(R.string.short_timeout_title)
                .setMessage(
                    getString(
                        R.string.short_timeout_message,
                        timeout,
                        MIN_WIFI_CONNECT_TIMEOUT_MS
                    )
                )
                .setPositiveButton(
                    getString(
                        R.string.short_timeout_use,
                        MIN_WIFI_CONNECT_TIMEOUT_MS
                    )
                ) { _, _ ->
                    binding.optionsConnect.timeout.setText(MIN_WIFI_CONNECT_TIMEOUT_MS.toString())
                    step2Connect()
                }
                .setNegativeButton(R.string.short_timeout_keep) { _, _ ->
                    step2Connect(
                        confirmedShortTimeout = true
                    )
                }
                .show()
            return
        }
        runStep(
            action = binding.actionConnect,
            stepName = getString(R.string.step2),
            loading = R.string.loading_connect,
            sent = listOf(
                "call" to "connect", "name" to name, "type" to type,
                "password" to if (type == OlliConnectionType.WIFI) Redact.secret(apPassword) else "(not used with BLUETOOTH)",
                "timeout" to (opts.timeout ?: "SDK default"), "retryCount" to opts.retry,
            ),
            received = { listOf("connected to $name") },
            call = {
                // disconnect() removes the connection listeners: add ours before every connection.
                OlliDeviceSetup.addConnectionListener(connectionListener)
                connectionLostShown = false
                connected = false
                OlliDeviceSetup.connect(
                    name = name,
                    type = type,
                    password = apPassword,
                    timeout = opts.timeout,
                    retryCount = opts.retry
                )
            },
        ) {
            connected = true
            // Step 4 serial number: the device actually connected ("<PREFIX>-<serial>").
            binding.serialNumber.setText(name)
            getString(R.string.result_connect, name)
        }
    }

    private fun step3WifiList() {
        val opts = readOptions(binding.optionsWifiList, getString(R.string.step3)) ?: return
        runStep(
            action = binding.actionWifiList,
            stepName = getString(R.string.step3),
            loading = R.string.loading_wifi_list,
            before = { binding.wifiList.removeAllViews() },
            sent = listOf(
                "call" to "getWifiList", "type" to type,
                "timeout" to (opts.timeout ?: "SDK default"), "retryCount" to opts.retry,
            ) + bleConfigLog(),
            received = { networks ->
                listOf("networks = ${networks.size}") + networks.map { n ->
                    "- ssid=${n.ssid} rssi=${n.rssi ?: "?"} security=${n.security ?: "?"}"
                }
            },
            call = {
                OlliDeviceSetup.getWifiList(
                    type = type,
                    timeout = opts.timeout,
                    retryCount = opts.retry,
                    bleConfig = bleConfig.takeIf { type == OlliConnectionType.BLUETOOTH },
                )
            },
        ) { networks ->
            networks.sortedByDescending { signalPercent(it.rssi) ?: -1 }.forEach(::addWifiRow)
            getString(R.string.result_wifi_list, networks.size)
        }
    }

    /** Setup finished: the result in a dialog, then the screen goes back to its initial state. */
    private fun onSetupDone(deviceId: String?, serialNumber: String?) {
        resetToInitialState()
        AlertDialog.Builder(this)
            .setTitle(R.string.setup_done_title)
            .setMessage(
                getString(
                    R.string.setup_done_message,
                    deviceId ?: "?",
                    serialNumber ?: "?"
                )
            )
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    /**
     * The screen as when it was opened, ready for the next device: the connection is closed, lists
     * and step results cleared, fields back to their defaults (onboarding values, organization
     * prefix, en-us, current time...), timeouts / retries reset. The Log box is kept.
     */
    private fun resetToInitialState() {
        OlliDeviceSetup.disconnect()
        onboardJob?.cancel()
        connected = false
        connectionLostShown = false
        binding.devices.removeAllViews()
        binding.wifiList.removeAllViews()
        actions.forEach { it.status.isVisible = false }
        currentFocus?.clearFocus()

        organization?.code?.let(binding.prefix::setText)
        val serial = onboarding?.deviceSerialNumber.orEmpty()
        binding.deviceName.setText(serial)
        binding.apPassword.setText(DEFAULT_AP_PASSWORD)
        binding.ssid.setText("")
        binding.wifiPassword.setText("")
        binding.serialNumber.setText(serial)
        binding.language.setText(DEFAULT_LANGUAGE)
        binding.timezone.setText(TimeZone.getDefault().id)
        binding.dateTime.setText(nowDateTime())
        fillDefaultOptions() // timeouts / retries, password fields hidden again

        print("Setup finished: screen reset for the next device")
        binding.scroll.post { binding.scroll.smoothScrollTo(0, 0) }
    }

    /** BLE values passed with a BLUETOOTH step (auth pass and AES key / IV hidden). */
    private fun bleConfigLog(): List<Pair<String, Any?>> =
        if (type != OlliConnectionType.BLUETOOTH) listOf("bleConfig" to "null (WIFI)")
        else listOf(
            "bleConfig.authPass" to Redact.secret(bleConfig.authPass),
            "bleConfig.serviceUuid" to bleConfig.serviceUuid,
            "bleConfig.authUuid" to bleConfig.authUuid,
            "bleConfig.scanWifiUuid" to bleConfig.scanWifiUuid,
            "bleConfig.aesKey" to Redact.secret(bleConfig.aesKey),
            "bleConfig.aesIv" to Redact.secret(bleConfig.aesIv),
            "bleConfig.mtuSize" to bleConfig.mtuSize,
            "bleConfig.packageLength" to bleConfig.packageLength,
        )

    /** Every OlliSetupInput value sent to the device in step 4 (password and tokens hidden). */
    private fun setupInputLog(i: OlliSetupInput): List<Pair<String, Any?>> = listOf(
        "input.ssid" to i.ssid,
        "input.password" to Redact.secret(i.password),
        "input.mqttUrl" to i.mqttUrl,
        "input.mqttToken" to Redact.secret(i.mqttToken),
        "input.accessToken" to Redact.secret(i.accessToken),
        "input.refreshToken" to i.refreshToken?.let(Redact::secret),
        "input.expiresAt" to i.expiresAt,
        "input.environment" to i.environment,
        "input.timezone" to i.timezone,
        "input.language" to i.language,
        "input.dateTime" to i.dateTime,
        "input.voiceUrl" to i.voiceUrl,
        "input.serialNumber" to i.serialNumber,
        "input.applicationId" to i.applicationId,
        "input.streamUrl" to (i.streamUrl ?: "null (not sent)"),
    )

    /** Device date time format of step 4. */
    private fun nowDateTime(): String =
        SimpleDateFormat("yyyy.MM.dd-HH:mm:ss", Locale.US).format(Date())

    /** Trimmed text, or null when empty. */
    private fun EditText.optional(): String? =
        text.toString().trim().ifEmpty { null }

    private fun step4Setup() {
        val opts = readOptions(binding.optionsSetup, getString(R.string.step4)) ?: return
        // Local organization (sample.localOrg.code in local.properties): only the required values.
        val localOrgCode = BuildConfig.LOCAL_ORG_CODE
        val isLocalOrg =
            localOrgCode.isNotBlank() && organization?.code.equals(localOrgCode, ignoreCase = true)
        val input = if (isLocalOrg) {
            OlliSetupInput(
                mqttUrl = binding.mqttUrl.text.toString(),
                ssid = binding.ssid.text.toString(),
                password = binding.wifiPassword.text.toString(),
                accessToken = binding.accessToken.text.toString(),
                timezone = binding.timezone.optional() ?: TimeZone.getDefault().id,
                language = binding.language.optional() ?: DEFAULT_LANGUAGE,
                mqttToken = BuildConfig.LOCAL_MQTT_TOKEN.ifBlank { binding.mqttToken.text.toString() },
                environment = binding.environment.text.toString(),
                dateTime = binding.dateTime.optional() ?: nowDateTime(),
                streamUrl = binding.mqttUrl.text.toString()
            )
        } else {
            OlliSetupInput(
                mqttUrl = binding.mqttUrl.text.toString(),
                ssid = binding.ssid.text.toString(),
                password = binding.wifiPassword.text.toString(),
                accessToken = binding.accessToken.text.toString(),
                timezone = binding.timezone.optional() ?: TimeZone.getDefault().id,
                language = binding.language.optional() ?: DEFAULT_LANGUAGE,
                mqttToken = binding.mqttToken.text.toString(),
                environment = binding.environment.text.toString(),
                dateTime = binding.dateTime.optional() ?: nowDateTime(),
                // Optional: empty field = null = not sent to the device.
                refreshToken = binding.refreshToken.optional(),
                expiresAt = binding.expiresAt.optional(),
                voiceUrl = binding.voiceUrl.optional(),
                serialNumber = binding.serialNumber.optional(),
                applicationId = binding.applicationId.optional(),
            )
        }
        runStep(
            action = binding.actionSetup,
            stepName = getString(R.string.step4),
            loading = R.string.loading_setup,
            sent = listOf(
                "call" to "setupDevice", "type" to type,
                "timeout" to (opts.timeout ?: "SDK default"), "retryCount" to opts.retry,
                "connectWifiUuid" to (connectWifiUuid.takeIf { type == OlliConnectionType.BLUETOOTH }
                    ?: "null"),
            ) + setupInputLog(input),
            received = { r ->
                listOf(
                    "deviceId = ${r.deviceId}",
                    "serialNumber = ${r.serialNumber}"
                )
            },
            afterSuccess = { r -> onSetupDone(r.deviceId, r.serialNumber) },
            call = {
                OlliDeviceSetup.setupDevice(
                    input = input,
                    type = type,
                    timeout = opts.timeout,
                    retryCount = opts.retry,
                    connectWifiUuid = connectWifiUuid.takeIf { type == OlliConnectionType.BLUETOOTH },
                )
            },
        ) { result -> getString(R.string.result_setup, result.deviceId, result.serialNumber) }
    }

    /**
     * Runs one SDK step: asks for permissions, shows the loading state (spinner in the button, other
     * actions disabled), then hides it and reports success or failure (status line + toast + log).
     */
    private fun <T> runStep(
        action: ViewStepActionBinding,
        stepName: String,
        loading: Int,
        before: () -> Unit = {},
        sent: List<Pair<String, Any?>> = emptyList(),
        received: (T) -> List<String> = { emptyList() },
        call: suspend () -> OlliResult<T>,
        afterSuccess: (T) -> Unit = {},
        onSuccess: (T) -> String,
    ) = withPermissions {
        before()
        lifecycleScope.launch {
            setLoading(action, getString(loading))
            print("$stepName…")
            // What the app passes to the SDK (secrets already hidden by the caller).
            if (sent.isNotEmpty()) print("→ App sends:\n" + sent.joinToString("\n") { (k, v) -> "   $k = $v" })
            val result = try {
                call()
            } finally {
                setLoading(null, null)
            }
            when (result) {
                is OlliResult.Success -> {
                    // What the SDK returned to the app.
                    val details = received(result.data)
                    print("← App receives: OK" + details.joinToString("") { "\n   $it" })
                    val message = onSuccess(result.data)
                    showStatus(action, success = true, message = message)
                    print("$stepName ✓ $message")
                    toast(getString(R.string.toast_success, stepName))
                    afterSuccess(result.data)
                }

                is OlliResult.Failure -> {
                    val message =
                        getString(R.string.result_failed, result.errorCode, failureText(result))
                    showStatus(action, success = false, message = message)
                    printFailure(stepName, result)
                    if (result.errorCode == OlliErrorCode.DEVICE_DISCONNECTED) {
                        onConnectionLost(stepName, result)
                    } else {
                        toast(getString(R.string.toast_failed, stepName))
                    }
                }
            }
        }
    }

    /**
     * The device connection dropped before the setup finished (the SDK already closed it):
     * explain it, then bring the user back to step 2. Results of steps 3-4 are no longer valid.
     */
    private fun onConnectionLost(stepName: String, f: OlliResult.Failure) {
        connected = false
        if (connectionLostShown) return
        connectionLostShown = true
        print("Connection lost during $stepName: back to step 2")
        binding.wifiList.removeAllViews() // listed by a connection that no longer exists
        showStatus(
            binding.actionConnect,
            success = false,
            message = getString(R.string.status_connection_lost, stepName)
        )
        binding.scroll.post { binding.scroll.smoothScrollTo(0, binding.cardConnect.top) }
        AlertDialog.Builder(this)
            .setTitle(R.string.lost_title)
            .setMessage(getString(R.string.lost_message, stepName, failureText(f)))
            .setPositiveButton(R.string.lost_reconnect) { _, _ -> step2Connect() }
            .setNegativeButton(R.string.lost_later, null)
            .show()
    }

    // ---- Timeouts and retries ---------------------------------------------------------------------

    private class StepOptions(val timeout: Long?, val retry: Int)

    /** Empty timeout = SDK default. Shows an error and returns null when a value is invalid. */
    private fun readOptions(options: ViewStepOptionsBinding, stepName: String): StepOptions? {
        val timeoutText = options.timeout.text.toString().trim()
        val retryText = options.retry.text.toString().trim()
        val timeout =
            if (timeoutText.isEmpty()) null else timeoutText.toLongOrNull()?.takeIf { it > 0 }
        val retry = if (retryText.isEmpty()) 0 else retryText.toIntOrNull()?.takeIf { it >= 0 }
        if ((timeoutText.isNotEmpty() && timeout == null) || retry == null) {
            val error = getString(R.string.error_bad_option, stepName)
            (if (retry == null) options.retry else options.timeout).error = error
            toast(error)
            return null
        }
        return StepOptions(timeout, retry)
    }

    /**
     * SDK default timeouts (OlliDeviceSetup KDoc / internal Defaults) and retryCount 0.
     * Scan and connect timeouts depend on the setup method, so they are refreshed when it changes.
     */
    private fun fillDefaultOptions(onlyTypeDependent: Boolean = false) {
        val ble = type == OlliConnectionType.BLUETOOTH
        setupPasswordToggle(binding.apPassword, binding.apPasswordToggle)
        setupPasswordToggle(binding.wifiPassword, binding.wifiPasswordToggle)
        setupFieldButtons()
        binding.optionsScan.timeout.setText(if (ble) "5000" else "15000")
        binding.optionsConnect.timeout.setText(
            when {
                ble -> "10000"
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> "10000"
                else -> "50000" // Android 10 and lower join the AP more slowly
            }
        )
        if (onlyTypeDependent) return
        binding.optionsWifiList.timeout.setText("10000")
        binding.optionsSetup.timeout.setText("60000")
        listOf(
            binding.optionsScan,
            binding.optionsConnect,
            binding.optionsWifiList,
            binding.optionsSetup
        ).forEach { it.retry.setText("0") }
        listOf(
            binding.optionsScan,
            binding.optionsConnect,
            binding.optionsWifiList,
            binding.optionsSetup
        ).forEach {
            it.timeout.error = null
            it.retry.error = null
        }
    }

    private val actions: List<ViewStepActionBinding>
        get() = listOf(
            binding.actionScan,
            binding.actionConnect,
            binding.actionWifiList,
            binding.actionSetup
        )

    /** [running] = the step in progress (spinner + loading text), or null when nothing runs. */
    /** Step whose button shows the spinner; SDK log lines are mirrored under it as live progress. */
    private var runningAction: ViewStepActionBinding? = null

    private fun setLoading(running: ViewStepActionBinding?, loadingText: String?) {
        runningAction = running
        val busy = running != null
        actions.forEach { a ->
            val isRunning = a === running
            a.button.isEnabled = !busy && when (a) {
                binding.actionConnect -> !connected
                binding.actionWifiList, binding.actionSetup -> connected
                else -> true // scan
            }
            a.button.text = if (isRunning) loadingText ?: a.button.text else getString(labelOf(a))
            a.progress.isVisible = isRunning
            a.progressText.isVisible = false
            if (isRunning) a.status.isVisible = false
        }
        // The method cannot change while a step runs; "Disconnect" stays enabled to cancel it.
        binding.modeBle.isEnabled = !busy
        binding.modeWifi.isEnabled = !busy
        binding.modeBle.alpha = if (busy) 0.5f else 1f
        binding.modeWifi.alpha = if (busy) 0.5f else 1f
    }

    private fun labelOf(a: ViewStepActionBinding): Int = when (a) {
        binding.actionScan -> R.string.action_scan
        binding.actionConnect -> R.string.action_connect
        binding.actionWifiList -> R.string.action_wifi_list
        else -> R.string.action_setup
    }

    private fun showStatus(action: ViewStepActionBinding, success: Boolean, message: String) {
        action.status.apply {
            isVisible = true
            text = message
            setTextColor(getColor(if (success) R.color.success else R.color.error))
            setBackgroundResource(if (success) R.drawable.status_success_bg else R.drawable.status_error_bg)
            setCompoundDrawablesRelativeWithIntrinsicBounds(
                if (success) R.drawable.ic_status_success else R.drawable.ic_status_error, 0, 0, 0,
            )
        }
    }

    /** Short explanation for the most common errors, SDK message otherwise. */
    private fun failureText(f: OlliResult.Failure): String = when (f.errorCode) {
        OlliErrorCode.BUSY -> "Another operation is running"
        OlliErrorCode.NOT_CONNECTED -> "Not connected to a device (do step 2 first)"
        OlliErrorCode.DEVICE_DISCONNECTED ->
            if (type == OlliConnectionType.BLUETOOTH) "The device dropped the Bluetooth connection (out of range, rebooted or Bluetooth off)"
            else "The phone left the device Wifi (device AP off or rebooted, Wifi off, or Android switched network)"

        OlliErrorCode.CANCELLED -> "Cancelled"
        OlliErrorCode.PERMISSION_DENIED -> "Missing permission: ${
            f.message.substringAfter(
                ": ",
                f.message
            )
        }"

        OlliErrorCode.BLUETOOTH_DISABLED -> "Bluetooth is off"
        OlliErrorCode.WIFI_DISABLED -> "Wifi is off"
        OlliErrorCode.LOCATION_DISABLED -> "Location is off"
        OlliErrorCode.DEVICE_NOT_FOUND -> "No device with this name"
        OlliErrorCode.CONNECT_REJECTED -> "The system Wifi dialog was closed without connecting (cancelled, or the phone could not join the device AP). Try again"
        OlliErrorCode.CONNECT_TIMEOUT, OlliErrorCode.WIFI_LIST_TIMEOUT, OlliErrorCode.SETUP_TIMEOUT -> "Timed out"
        OlliErrorCode.AUTH_FAILED -> "BLE authentication with the device failed"
        OlliErrorCode.DEVICE_WIFI_CONNECT_FAILED -> when (f.deviceCode) {
            OlliDeviceErrorCode.WIFI_WRONG_PASSWORD -> "Wrong Wifi password"
            OlliDeviceErrorCode.WIFI_NOT_FOUND -> "The device cannot find the Wifi network"
            OlliDeviceErrorCode.WIFI_CONNECT_INTERNET_FAILED -> "The Wifi network has no internet"
            else -> f.deviceCode?.let(OlliDeviceErrorCode::message)
                ?: "The device could not join the Wifi network"
        }

        OlliErrorCode.DEVICE_SERVER_REGISTER_FAILED -> when (f.deviceCode) {
            OlliDeviceErrorCode.SERVER_MISSED_ACCESS_TOKEN -> "Missing access token"
            OlliDeviceErrorCode.SERVER_UNREACHABLE -> "The device cannot reach the server"
            OlliDeviceErrorCode.SERVER_REGISTER_DEVICE_TIMEOUT -> "Server registration timed out"
            else -> f.deviceCode?.let(OlliDeviceErrorCode::message)
                ?: "The device could not register with the server"
        }

        else -> f.message
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private fun withPermissions(action: () -> Unit) {
        val needed = OlliDeviceSetup.requiredPermissions(type)
        if (needed.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) {
            action()
        } else {
            afterPermission = action
            permissionLauncher.launch(needed)
        }
    }

    // ---- UI helpers -------------------------------------------------------------------------------

    private fun addRow(
        parent: LinearLayout,
        title: String,
        detail: String,
        onClick: (View) -> Unit
    ) {
        val row = ItemRowBinding.inflate(layoutInflater, parent, false)
        row.title.text = title
        row.detail.text = detail
        row.root.setOnClickListener(onClick)
        parent.addView(row.root)
    }

    /** One Wi-Fi network seen by the device: SSID, lock if secured, signal bars + percentage. */
    /**
     * Focuses [field] (cursor at the end) and opens the keyboard; the insets listener then scrolls
     * the field above the keyboard. Posted: the tap that triggered it must finish first.
     */
    private fun focusWithKeyboard(field: EditText) {
        field.post {
            field.requestFocus()
            field.setSelection(field.length())
            WindowCompat.getInsetsController(window, field).show(WindowInsetsCompat.Type.ime())
        }
    }

    private fun addWifiRow(wifi: OlliWifiNetwork) {
        val row = ItemWifiBinding.inflate(layoutInflater, binding.wifiList, false)
        row.ssid.text = wifi.ssid
        row.lock.isVisible = wifi.isSecured
        val percent = signalPercent(wifi.rssi)
        row.signalIcon.isVisible = percent != null
        if (percent != null) {
            row.signalIcon.setImageLevel(signalBars(percent))
            row.signalText.text = getString(R.string.signal_percent, percent)
            row.root.contentDescription = "${wifi.ssid}, ${getString(R.string.cd_signal, percent)}"
        } else {
            row.signalText.text = getString(R.string.signal_unknown)
        }
        row.root.setOnClickListener {
            binding.ssid.setText(wifi.ssid)
            focusWithKeyboard(binding.wifiPassword)
        }
        binding.wifiList.addView(row.root)
    }

    /**
     * Signal reported by the device firmware (field `signal`) as a 0..100 percentage, like the
     * reference app. Negative values are treated as dBm and converted (-100 dBm = 0 %, -50 dBm = 100 %).
     */
    private fun signalPercent(signal: Int?): Int? = when {
        signal == null -> null
        signal < 0 -> ((signal + 100) * 2).coerceIn(0, 100)
        else -> signal.coerceIn(0, 100)
    }

    /** 1..4 bars, thresholds (0-25, 26-50, 51-75, 76-100). */
    private fun signalBars(percent: Int): Int = when (percent) {
        in 0..25 -> 1
        in 26..50 -> 2
        in 51..75 -> 3
        else -> 4
    }

    private fun print(line: String) {
        binding.log.append(line + "\n")
    }

    /** `14:18:40.502 I [CONNECT] message`, WARN in orange and ERROR in red. */
    private fun printSdkLog(entry: OlliLogEntry) {
        // Live progress under the running step: milestones, retries, system dialog, warnings.
        runningAction?.let { action ->
            val retrying = entry.message.startsWith("Attempt ")
            if (entry.level != OlliLogLevel.DEBUG || retrying || entry.message.contains("System Wifi dialog")) {
                action.progressText.isVisible = true
                action.progressText.text = entry.message
                action.progressText.setTextColor(
                    getColor(if (entry.level == OlliLogLevel.WARN || entry.level == OlliLogLevel.ERROR) R.color.warn_text else R.color.text_secondary)
                )
            }
        }
        val line = "${logTime.format(Date(entry.timeMillis))} ${entry.level.name.first()}" +
                "${entry.step?.let { " [$it]" } ?: ""} ${entry.message}"
        val color = when (entry.level) {
            OlliLogLevel.WARN -> getColor(R.color.log_warn)
            OlliLogLevel.ERROR -> getColor(R.color.log_error)
            OlliLogLevel.INFO -> getColor(R.color.log_info)
            OlliLogLevel.DEBUG -> null
        }
        val text = SpannableString(line + "\n")
        color?.let {
            text.setSpan(
                ForegroundColorSpan(it),
                0,
                line.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        binding.log.append(text)
    }

    private val logTime = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private fun printFailure(step: String, f: OlliResult.Failure) {
        print(
            "← App receives: FAILURE\n" +
                    "   errorCode = ${f.errorCode}\n" +
                    "   message = ${f.message}" +
                    (f.deviceCode?.let { "\n   deviceCode = $it" } ?: "")
        )
        print("$step ERROR ${f.errorCode}: ${f.message}${f.deviceCode?.let { " (device $it)" } ?: ""}")
    }

    private companion object {
        const val KEY_TYPE = "type"
        const val KEY_CONNECTED = "connected"

        /** Device access point password (layout default of the field). */
        const val DEFAULT_AP_PASSWORD = "password"
        const val DEFAULT_LANGUAGE = "en-us"
        const val REFRESH_RETRY_MS = 30_000L
        const val REFRESH_BEFORE_EXPIRY_MS = 60_000L

        /** Below this, a WI-FI connect may time out before Android joins the device AP. */
        const val MIN_WIFI_CONNECT_TIMEOUT_MS = 10_000L
    }
}
