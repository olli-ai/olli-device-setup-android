package ai.olli.devicesetup.sample

import ai.olli.devicesetup.OlliConnectionType
import ai.olli.devicesetup.OlliDeviceSetup
import ai.olli.devicesetup.OlliResult
import ai.olli.devicesetup.model.OlliBleConfig
import ai.olli.devicesetup.model.OlliSetupInput
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Sample app: walks through the 4 steps of the Olli Device Setup SDK.
 * Replace the BLE values below with the ones Olli provides for your device model.
 */
class MainActivity : ComponentActivity() {

    private val bleConfig = OlliBleConfig(
        mtuSize = 517,                                            // ARG_MTU_SIZE
        authPass = "<provided by Olli>",                          // ARG_AUTH_PASS
        serviceUuid = "00000000-0000-0000-0000-000000000000",     // SERVICE_UUID (provided by Olli)
        authUuid = "00000000-0000-0000-0000-000000000000",        // AUTH_UUID
        packageLength = 200,                                      // ARG_PACKAGE_LENGTH
        scanWifiUuid = "00000000-0000-0000-0000-000000000000",    // SCAN_WIFI_UUID
    )
    private val connectWifiUuid = "00000000-0000-0000-0000-000000000000" // CONNECT_WIFI_UUID

    private lateinit var root: LinearLayout
    private lateinit var typeGroup: RadioGroup
    private lateinit var prefix: EditText
    private lateinit var deviceName: EditText
    private lateinit var devices: LinearLayout
    private lateinit var wifiList: LinearLayout
    private lateinit var ssid: EditText
    private lateinit var wifiPassword: EditText
    private lateinit var mqttUrl: EditText
    private lateinit var accessToken: EditText
    private lateinit var mqttToken: EditText
    private lateinit var environment: EditText
    private lateinit var log: TextView

    private val type: OlliConnectionType
        get() = if (typeGroup.checkedRadioButtonId == ID_WIFI) OlliConnectionType.WIFI else OlliConnectionType.BLUETOOTH

    private var afterPermission: (() -> Unit)? = null
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val denied = granted.filterValues { !it }.keys
        if (denied.isEmpty()) afterPermission?.invoke() else print("Permission denied: $denied")
        afterPermission = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        print("SDK ${OlliDeviceSetup.version}")
    }

    override fun onDestroy() {
        if (isFinishing) OlliDeviceSetup.disconnect()
        super.onDestroy()
    }

    // ---- Steps ----------------------------------------------------------------------------------

    private fun step1Scan() = withPermissions {
        devices.removeAllViews()
        lifecycleScope.launch {
            print("[1] scanDevices(${prefix.text}, $type)…")
            when (val r = OlliDeviceSetup.scanDevices(prefix.text.toString(), type)) {
                is OlliResult.Success -> {
                    print("[1] found ${r.data.size} device(s)")
                    r.data.forEach { d ->
                        devices.addView(button("${d.name}  (${d.rssi} dBm)") { deviceName.setText(d.name) })
                    }
                }
                is OlliResult.Failure -> printFailure("[1]", r)
            }
        }
    }

    private fun step2Connect() = withPermissions {
        lifecycleScope.launch {
            val name = deviceName.text.toString()
            print("[2] connect($name, $type)…")
            when (val r = OlliDeviceSetup.connect(name, type, retryCount = 2)) {
                is OlliResult.Success -> print("[2] connected")
                is OlliResult.Failure -> printFailure("[2]", r)
            }
        }
    }

    private fun step3WifiList() = withPermissions {
        wifiList.removeAllViews()
        lifecycleScope.launch {
            print("[3] getWifiList($type)…")
            val r = OlliDeviceSetup.getWifiList(type, retryCount = 2, bleConfig = bleConfig.takeIf { type == OlliConnectionType.BLUETOOTH })
            when (r) {
                is OlliResult.Success -> {
                    print("[3] ${r.data.size} network(s)")
                    r.data.forEach { w ->
                        val label = "${w.ssid}  ${w.rssi ?: "?"}  ${if (w.isSecured) "🔒" else ""}"
                        wifiList.addView(button(label) { ssid.setText(w.ssid) })
                    }
                }
                is OlliResult.Failure -> printFailure("[3]", r)
            }
        }
    }

    private fun step4Setup() = withPermissions {
        lifecycleScope.launch {
            val tz = TimeZone.getDefault().id
            val input = OlliSetupInput(
                mqttUrl = mqttUrl.text.toString(),
                ssid = ssid.text.toString(),
                password = wifiPassword.text.toString(),
                accessToken = accessToken.text.toString(),
                timezone = tz,
                language = Locale.getDefault().toLanguageTag(),
                mqttToken = mqttToken.text.toString(),
                environment = environment.text.toString(),
                dateTime = SimpleDateFormat("yyyy.MM.dd-HH:mm:ss", Locale.US).format(Date()),
            )
            print("[4] setupDevice(ssid=${input.ssid}, $type)…")
            val r = OlliDeviceSetup.setupDevice(
                input, type, timeout = 100_000,
                connectWifiUuid = connectWifiUuid.takeIf { type == OlliConnectionType.BLUETOOTH },
            )
            when (r) {
                is OlliResult.Success -> print("[4] DONE deviceId=${r.data.deviceId} serialNumber=${r.data.serialNumber}")
                is OlliResult.Failure -> printFailure("[4]", r)
            }
        }
    }

    private fun withPermissions(action: () -> Unit) {
        val needed = OlliDeviceSetup.requiredPermissions(type)
        if (needed.all { checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED }) {
            action()
        } else {
            afterPermission = action
            permissionLauncher.launch(needed)
        }
    }

    // ---- UI -------------------------------------------------------------------------------------

    private fun buildUi() {
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 48, 32, 48) }
        typeGroup = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
            addView(RadioButton(context).apply { id = ID_BLE; text = "Bluetooth" })
            addView(RadioButton(context).apply { id = ID_WIFI; text = "Wifi (AP)" })
            check(ID_BLE)
        }
        root.addView(typeGroup)

        title("1. Scan")
        prefix = field("Prefix", "HMT")
        root.addView(button("Scan devices") { step1Scan() })
        devices = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(devices)

        title("2. Connect")
        deviceName = field("Device name (pick above or type)", "")
        root.addView(button("Connect") { step2Connect() })

        title("3. Wifi list")
        root.addView(button("Get Wifi list") { step3WifiList() })
        wifiList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(wifiList)

        title("4. Setup")
        ssid = field("SSID", "")
        wifiPassword = field("Wifi password", "", password = true)
        mqttUrl = field("MQTT url", "")
        accessToken = field("Access token", "")
        mqttToken = field("MQTT token", "")
        environment = field("Environment", "staging")
        root.addView(button("Setup device") { step4Setup() })
        root.addView(button("Disconnect") { OlliDeviceSetup.disconnect(); print("disconnected") })

        log = TextView(this).apply { typeface = Typeface.MONOSPACE; setPadding(0, 32, 0, 0) }
        root.addView(log)
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun title(text: String) = root.addView(TextView(this).apply {
        this.text = text
        textSize = 18f
        setTypeface(typeface, Typeface.BOLD)
        setPadding(0, 32, 0, 8)
    })

    private fun field(hint: String, value: String, password: Boolean = false) = EditText(this).apply {
        this.hint = hint
        setText(value)
        if (password) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
    }.also { root.addView(it) }

    private fun button(text: String, onClick: (View) -> Unit) = Button(this).apply {
        this.text = text
        isAllCaps = false
        setOnClickListener(onClick)
    }

    private fun print(line: String) {
        log.append(line + "\n")
    }

    private fun printFailure(step: String, f: OlliResult.Failure) =
        print("$step ERROR ${f.errorCode}: ${f.message}${f.deviceCode?.let { " (device $it)" } ?: ""}")

    private companion object {
        const val ID_BLE = 1
        const val ID_WIFI = 2
    }
}
