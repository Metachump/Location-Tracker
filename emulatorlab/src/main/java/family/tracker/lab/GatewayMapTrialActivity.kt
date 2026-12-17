package family.tracker.lab

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import family.tracker.core.LabReading

/** Non-exported, instrumentation-only projection of authenticated fictional gateway reports. */
class GatewayMapTrialActivity : ComponentActivity() {
    private val rows = mutableStateOf(emptyList<LabReading>())
    private val sharing = mutableStateOf(false)
    @Volatile internal var stopped = false
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(ComposeView(this).apply {
            setContent {
                MaterialTheme {
                    PairedFamilyMap(rows.value, sharing.value) {
                        stopped = true
                        rows.value = emptyList()
                        sharing.value = false
                    }
                }
            }
        })
    }
    internal fun render(readings: List<LabReading>, enabled: Boolean) {
        if (!stopped) {
            rows.value = readings
            sharing.value = enabled
        }
    }
    internal fun displayedRows(): List<LabReading> = rows.value
}
