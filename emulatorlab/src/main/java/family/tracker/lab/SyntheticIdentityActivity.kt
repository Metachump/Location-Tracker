package family.tracker.lab

import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.*
import androidx.activity.ComponentActivity
import family.tracker.core.IdentityPresentation
import java.util.UUID

/** No provider SDK, account fields, network call, credential persistence or sharing controls. */
class SyntheticIdentityActivity : ComponentActivity() {
    private lateinit var root: LinearLayout
    private lateinit var status: TextView
    private lateinit var pins: TextView
    private lateinit var run: EditText
    private lateinit var role: Spinner
    private lateinit var ownerRole: Spinner
    private lateinit var scope: EditText
    private lateinit var authority: EditText
    private lateinit var fingerprint: EditText
    private lateinit var prepare: Button
    private lateinit var reopen: Button
    private lateinit var review: Button
    private lateinit var begin: Button
    private lateinit var complete: Button
    private var flow: SyntheticIdentityFlow? = null
    private var ticket: String? = null
    private var reviewed = false
    private var foreground = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 40, 32, 48)
            isSaveFromParentEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
        setContentView(ScrollView(this).apply { isSaveEnabled = false; addView(root) })
        label("Synthetic sign-in", 24f)
        label("Offline emulator only. Airplane mode on, Location off. All roles, approvals and sign-in responses are fictional. Never enter a real account or credential.")
        run = field("Fictional run ID (32 hex)")
        role = roles()
        prepare = button("Prepare new fictional device") {
            if (run.text.isBlank()) run.setText(UUID.randomUUID().toString().replace("-", ""))
            action {
                check(flow == null)
                flow = SyntheticIdentityFlow.create(this, run.text.toString(), selected(role))
                showPins()
                status.text = "Prepared · Awaiting independent simulated owner review"
            }
        }
        reopen = button("Open committed fictional device") {
            action {
                check(flow == null)
                flow = SyntheticIdentityFlow.reopen(this, run.text.toString(), selected(role))
                showPins()
                status.text = "Signed metadata verified · Sign in again"
            }
        }
        pins = label("No reviewed metadata")
        label("Simulated owner / operator review: independently compare the full role, scope, authority fingerprint and device fingerprint. This on-device fixture is not real owner authentication.")
        ownerRole = roles()
        scope = field("Reviewed fictional scope")
        authority = field("Reviewed authority fingerprint")
        fingerprint = field("Reviewed device fingerprint")
        review = button("Confirm simulated owner review") {
            reviewed = false
            action {
                val current = checkNotNull(flow)
                current.review(selected(ownerRole), scope.text.toString(), authority.text.toString(),
                    fingerprint.text.toString())
                reviewed = true
                status.text = "Owner review matched · Ready for fictional sign-in"
            }
            clearReview()
        }
        begin = button("Start fictional sign-in") {
            action {
                ticket = checkNotNull(flow).begin()
                reviewed = false
                status.text = "Waiting for simulated identity response"
            }
        }
        complete = button("Return fictional sign-in response") {
            action {
                val current = checkNotNull(flow)
                current.complete(checkNotNull(ticket))
                ticket = null
                status.text = "Synthetic identity accepted · Sharing off"
            }
        }
        button("Cancel / sign out") {
            cancel("Signed out · Sharing off")
        }
        status = label("Not signed in · Sharing off")
        refresh()
    }

    private fun label(value: String, size: Float = 16f) = TextView(this).apply {
        text = value; textSize = size; isSaveEnabled = false; root.addView(this)
    }

    private fun field(hintText: String) = EditText(this).apply {
        hint = hintText
        setSingleLine(true)
        isSaveEnabled = false
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        root.addView(this)
    }

    private fun roles() = Spinner(this).apply {
        adapter = ArrayAdapter(this@SyntheticIdentityActivity, android.R.layout.simple_spinner_dropdown_item,
            listOf("Select fictional role", "Alice", "Bob"))
        isSaveEnabled = false
        root.addView(this)
    }

    private fun selected(spinner: Spinner): IdentityPresentation.Role = when (spinner.selectedItemPosition) {
        1 -> IdentityPresentation.Role.ALICE
        2 -> IdentityPresentation.Role.BOB
        else -> error("Select a fictional role")
    }

    private fun button(title: String, click: () -> Unit) = Button(this).apply {
        text = title
        isSaveEnabled = false
        setOnClickListener { click() }
        root.addView(this)
    }

    private fun showPins() {
        val current = checkNotNull(flow)
        pins.text = "Role: ${current.role.name}\nScope: ${current.scope}\nAuthority: ${current.authorityFingerprint}\nDevice: ${current.deviceFingerprint}"
    }

    private fun clearReview() {
        ownerRole.setSelection(0)
        scope.text.clear()
        authority.text.clear()
        fingerprint.text.clear()
    }

    private fun action(operation: () -> Unit) {
        try {
            check(foreground && hasWindowFocus() && SyntheticIdentityFlow.offline(this))
            operation()
        } catch (_: Exception) {
            flow?.cancel()
            reviewed = false
            ticket = null
            status.text = "Fictional operation denied · Sharing off"
        }
        refresh()
    }

    private fun cancel(message: String) {
        flow?.cancel()
        ticket = null
        reviewed = false
        clearReview()
        status.text = message
        refresh()
    }

    private fun refresh() {
        val safe = foreground && SyntheticIdentityFlow.offline(this)
        val current = flow
        val waiting = ticket != null
        val enrolled = current?.isEnrolled() == true
        val signedIn = current?.isSignedIn() == true
        prepare.isEnabled = safe && current == null
        reopen.isEnabled = prepare.isEnabled
        run.isEnabled = current == null
        role.isEnabled = current == null
        review.isEnabled = safe && current != null && !enrolled && !waiting && !signedIn
        ownerRole.isEnabled = review.isEnabled
        scope.isEnabled = review.isEnabled
        authority.isEnabled = review.isEnabled
        fingerprint.isEnabled = review.isEnabled
        begin.isEnabled = safe && current != null && !waiting && !signedIn && (enrolled || reviewed)
        complete.isEnabled = safe && waiting
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        if (!SyntheticIdentityFlow.offline(this)) status.text = "Requires offline emulator with airplane mode on and Location off"
        refresh()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus && ::status.isInitialized && (reviewed || ticket != null || flow?.isSignedIn() == true)) {
            cancel("Focus lost · Signed out · Sharing off")
        }
    }

    override fun onPause() {
        foreground = false
        cancel("Paused · Signed out · Sharing off")
        super.onPause()
    }
}
