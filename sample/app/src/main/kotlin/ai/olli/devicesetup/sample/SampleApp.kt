package ai.olli.devicesetup.sample

import ai.olli.devicesetup.OlliConfig
import ai.olli.devicesetup.OlliDeviceSetup
import android.app.Application

class SampleApp : Application() {
    override fun onCreate() {
        super.onCreate()
        OlliDeviceSetup.init(this, OlliConfig.Builder().debug(true).build())
    }
}
