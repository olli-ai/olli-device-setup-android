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
import android.app.AlertDialog
import android.os.Build
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Rect
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import androidx.core.view.WindowCompat
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.chuckerteam.chucker.api.Chucker
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Sample app: walks through the 4 steps of the SDK with Bluetooth or Wifi (device AP).
 *
 * The BLE firmware values are provided by Olli. Put them in the git-ignored `local.properties`
 * (see the "Sample" section of the repository README); the defaults below are
 * fake placeholders, so the BLUETOOTH flow fails with AUTH_FAILED / INVALID_ARGUMENT until they are set.
 */
class MainActivity : ComponentActivity() {

    // mtuSize (517) and packageLength (200) keep the SDK defaults.
    private val bleConfig = OlliBleConfig(
        authPass = BuildConfig.BLE_AUTH_PASS,
        serviceUuid = BuildConfig.BLE_SERVICE_UUID,
        authUuid = BuildConfig.BLE_AUTH_UUID,
        scanWifiUuid = BuildConfig.BLE_SCAN_WIFI_UUID,
    )
    private val connectWifiUuid = BuildConfig.BLE_CONNECT_WIFI_UUID

    private lateinit var binding: ActivityMainBinding
    private var type = OlliConnectionType.BLUETOOTH

    private var afterPermission: (() -> Unit)? = null
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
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
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyWindowInsets()

        binding.sdkVersion.text = "SDK ${OlliDeviceSetup.version}"
        if (savedInstanceState == null) {
            // Defaults from local.properties (see sample-internal/build.gradle.kts).
            binding.prefix.setText(BuildConfig.DEFAULT_DEVICE_PREFIX)
            binding.mqttUrl.setText(BuildConfig.DEFAULT_MQTT_URL)
            binding.accessToken.setText(BuildConfig.DEFAULT_ACCESS_TOKEN)
            binding.refreshToken.setText(BuildConfig.DEFAULT_REFRESH_TOKEN)
            binding.expiresIn.setText(BuildConfig.DEFAULT_EXPIRES_IN)
            binding.tokenType.setText(BuildConfig.DEFAULT_TOKEN_TYPE)
            binding.mqttToken.setText(BuildConfig.DEFAULT_MQTT_TOKEN)
        }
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
            print("Disconnected")
        }
        binding.btnClearLog.setOnClickListener { binding.log.text = "" }
        // SDK log: every stage of every step, so a failure shows exactly where the flow stopped.
        (application as SampleApp).sdkLogSink = ::printSdkLog
        // Chucker UI with the Wifi-mode device requests (debug builds; no-op in release).
        binding.btnHttpInspector.isVisible = BuildConfig.DEBUG
        binding.btnHttpInspector.setOnClickListener { startActivity(Chucker.getLaunchIntent(this)) }

        val saved = savedInstanceState?.getString(KEY_TYPE)?.let(OlliConnectionType::valueOf)
        renderType(saved ?: OlliConnectionType.BLUETOOTH)
        if (savedInstanceState == null) fillDefaultOptions()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_TYPE, type.name)
    }

    /**
     * The loss of the current connection was already shown. A loss is reported twice when a step is
     * running: by its result (DEVICE_DISCONNECTED) and by the connection listener. Reset by every connect.
     */
    private var connectionLostShown = false

    /**
     * Connection events from the SDK (main thread). A loss while a step runs is already reported by
     * that step (DEVICE_DISCONNECTED); here we handle the loss between steps (user choosing a Wifi...).
     */
    private val connectionListener = object : OlliConnectionListener {
        override fun onConnected(deviceName: String, type: OlliConnectionType) {
            print("Connected to $deviceName (${label(type)})")
        }

        override fun onConnectionLost(deviceName: String, type: OlliConnectionType, reason: String) {
            print("Connection to $deviceName lost: $reason")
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
        if (isFinishing) OlliDeviceSetup.disconnect()
        super.onDestroy()
    }

    // ---- Edge-to-edge -----------------------------------------------------------------------------

    /**
     * Pads the content with the system bars + display cutout, and with the keyboard when it is open
     * (the IME inset already includes the navigation bar, so we take the max, not the sum).
     * Always computed from the XML padding so repeated dispatches do not accumulate.
     */
    private fun applyWindowInsets() {
        val content = binding.content
        val base = Rect(content.paddingLeft, content.paddingTop, content.paddingRight, content.paddingBottom)
        ViewCompat.setOnApplyWindowInsetsListener(content) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.setPadding(
                base.left + bars.left,
                base.top + bars.top,
                base.right + bars.right,
                base.bottom + maxOf(bars.bottom, ime.bottom),
            )
            if (insets.isVisible(WindowInsetsCompat.Type.ime())) {
                // Keep the focused field above the keyboard.
                currentFocus?.let { f -> f.post { f.requestRectangleOnScreen(Rect(0, 0, f.width, f.height), false) } }
            }
            insets
        }
    }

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
                    WindowCompat.getInsetsController(window, focused).hide(WindowInsetsCompat.Type.ime())
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    /** The eye buttons keep the keyboard open: they act on the field next to them. */
    private fun isOnPasswordToggle(ev: MotionEvent): Boolean =
        listOf(binding.apPasswordToggle, binding.wifiPasswordToggle).any { v ->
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
            toggle.contentDescription = getString(if (visible) R.string.cd_hide_password else R.string.cd_show_password)
        }
        var visible = false
        render(visible)
        toggle.setOnClickListener {
            visible = !visible
            render(visible)
        }
    }

    // ---- Setup method -----------------------------------------------------------------------------

    private fun selectType(newType: OlliConnectionType) {
        if (newType == type) return
        // A connection belongs to one type: switching closes it and clears the previous results.
        OlliDeviceSetup.disconnect()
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
    }

    private fun label(t: OlliConnectionType) = if (t == OlliConnectionType.BLUETOOTH) "Bluetooth" else "Wifi (AP)"

    // ---- Steps ------------------------------------------------------------------------------------

    private fun step1Scan() {
        val prefix = binding.prefix.text.toString()
        val opts = readOptions(binding.optionsScan, getString(R.string.step1)) ?: return
        runStep(
            action = binding.actionScan, stepName = getString(R.string.step1), loading = R.string.loading_scan,
            before = { binding.devices.removeAllViews() },
            call = { OlliDeviceSetup.scanDevices(prefix, type, timeout = opts.timeout, retryCount = opts.retry) },
        ) { devices ->
            devices.forEach { d ->
                addRow(binding.devices, d.name, "${d.rssi} dBm") { binding.deviceName.setText(d.name) }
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
                .setMessage(getString(R.string.short_timeout_message, timeout, MIN_WIFI_CONNECT_TIMEOUT_MS))
                .setPositiveButton(getString(R.string.short_timeout_use, MIN_WIFI_CONNECT_TIMEOUT_MS)) { _, _ ->
                    binding.optionsConnect.timeout.setText(MIN_WIFI_CONNECT_TIMEOUT_MS.toString())
                    step2Connect()
                }
                .setNegativeButton(R.string.short_timeout_keep) { _, _ -> step2Connect(confirmedShortTimeout = true) }
                .show()
            return
        }
        runStep(
            action = binding.actionConnect, stepName = getString(R.string.step2), loading = R.string.loading_connect,
            call = {
                // disconnect() removes the connection listeners: add ours before every connection.
                OlliDeviceSetup.addConnectionListener(connectionListener)
                connectionLostShown = false
                OlliDeviceSetup.connect(name = name, type = type, password = apPassword, timeout = opts.timeout, retryCount = opts.retry)
            },
        ) { getString(R.string.result_connect, name) }
    }

    private fun step3WifiList() {
        val opts = readOptions(binding.optionsWifiList, getString(R.string.step3)) ?: return
        runStep(
            action = binding.actionWifiList, stepName = getString(R.string.step3), loading = R.string.loading_wifi_list,
            before = { binding.wifiList.removeAllViews() },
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

    private fun step4Setup() {
        val opts = readOptions(binding.optionsSetup, getString(R.string.step4)) ?: return
        val input = OlliSetupInput(
            mqttUrl = binding.mqttUrl.text.toString(),
            ssid = binding.ssid.text.toString(),
            password = binding.wifiPassword.text.toString(),
            accessToken = binding.accessToken.text.toString(),
            timezone = TimeZone.getDefault().id,
            language = Locale.getDefault().toLanguageTag(),
            mqttToken = binding.mqttToken.text.toString(),
            environment = binding.environment.text.toString(),
            dateTime = SimpleDateFormat("yyyy.MM.dd-HH:mm:ss", Locale.US).format(Date()),
            // Optional: empty field = null = not sent to the device.
            refreshToken = binding.refreshToken.text.toString().trim().ifEmpty { null },
            expiresIn = binding.expiresIn.text.toString().trim().toLongOrNull(),
            tokenType = binding.tokenType.text.toString().trim().ifEmpty { null },
        )
        runStep(
            action = binding.actionSetup, stepName = getString(R.string.step4), loading = R.string.loading_setup,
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
        call: suspend () -> OlliResult<T>,
        onSuccess: (T) -> String,
    ) = withPermissions {
        before()
        lifecycleScope.launch {
            setLoading(action, getString(loading))
            print("$stepName…")
            val result = try {
                call()
            } finally {
                setLoading(null, null)
            }
            when (result) {
                is OlliResult.Success -> {
                    val message = onSuccess(result.data)
                    showStatus(action, success = true, message = message)
                    print("$stepName ✓ $message")
                    toast(getString(R.string.toast_success, stepName))
                }
                is OlliResult.Failure -> {
                    val message = getString(R.string.result_failed, result.errorCode, failureText(result))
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
        if (connectionLostShown) return
        connectionLostShown = true
        print("Connection lost during $stepName: back to step 2")
        binding.wifiList.removeAllViews() // listed by a connection that no longer exists
        showStatus(binding.actionConnect, success = false, message = getString(R.string.status_connection_lost, stepName))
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
        val timeout = if (timeoutText.isEmpty()) null else timeoutText.toLongOrNull()?.takeIf { it > 0 }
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
        listOf(binding.optionsScan, binding.optionsConnect, binding.optionsWifiList, binding.optionsSetup).forEach { it.retry.setText("0") }
        listOf(binding.optionsScan, binding.optionsConnect, binding.optionsWifiList, binding.optionsSetup).forEach {
            it.timeout.error = null
            it.retry.error = null
        }
    }

    private val actions: List<ViewStepActionBinding>
        get() = listOf(binding.actionScan, binding.actionConnect, binding.actionWifiList, binding.actionSetup)

    /** [running] = the step in progress (spinner + loading text), or null when nothing runs. */
    /** Step whose button shows the spinner; SDK log lines are mirrored under it as live progress. */
    private var runningAction: ViewStepActionBinding? = null

    private fun setLoading(running: ViewStepActionBinding?, loadingText: String?) {
        runningAction = running
        val busy = running != null
        actions.forEach { a ->
            val isRunning = a === running
            a.button.isEnabled = !busy
            a.button.text = if (isRunning) loadingText else getString(labelOf(a))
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
        OlliErrorCode.PERMISSION_DENIED -> "Missing permission: ${f.message.substringAfter(": ", f.message)}"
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
            else -> f.deviceCode?.let(OlliDeviceErrorCode::message) ?: "The device could not join the Wifi network"
        }
        OlliErrorCode.DEVICE_SERVER_REGISTER_FAILED -> when (f.deviceCode) {
            OlliDeviceErrorCode.SERVER_MISSED_ACCESS_TOKEN -> "Missing access token"
            OlliDeviceErrorCode.SERVER_UNREACHABLE -> "The device cannot reach the server"
            OlliDeviceErrorCode.SERVER_REGISTER_DEVICE_TIMEOUT -> "Server registration timed out"
            else -> f.deviceCode?.let(OlliDeviceErrorCode::message) ?: "The device could not register with the server"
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

    private fun addRow(parent: LinearLayout, title: String, detail: String, onClick: (View) -> Unit) {
        val row = ItemRowBinding.inflate(layoutInflater, parent, false)
        row.title.text = title
        row.detail.text = detail
        row.root.setOnClickListener(onClick)
        parent.addView(row.root)
    }

    /** One Wifi network seen by the device: SSID, lock if secured, signal bars + percentage. */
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
            binding.wifiPassword.requestFocus()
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
        color?.let { text.setSpan(ForegroundColorSpan(it), 0, line.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        binding.log.append(text)
    }

    private val logTime = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private fun printFailure(step: String, f: OlliResult.Failure) =
        print("$step ERROR ${f.errorCode}: ${f.message}${f.deviceCode?.let { " (device $it)" } ?: ""}")

    private companion object {
        const val KEY_TYPE = "type"
        /** Below this, a WIFI connect may time out before Android joins the device AP. */
        const val MIN_WIFI_CONNECT_TIMEOUT_MS = 10_000L
    }
}
