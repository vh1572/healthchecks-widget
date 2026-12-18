package io.hcwidget

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.*
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.view.WindowManager
import android.widget.*
import androidx.core.widget.doAfterTextChanged
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import kotlinx.coroutines.*

abstract class Screen : Activity() {
    protected val scope = MainScope()
    protected lateinit var body: LinearLayout
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val pad = (resources.displayMetrics.density * 20).toInt()
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(0xff12211f.toInt())
            if (Build.VERSION.SDK_INT >= 35) {
                ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
                    val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
                    view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                    insets
                }
            }
            addView(body)
        })
    }

    protected fun label(value: String, size: Float = 16f, color: Int = GRAY) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            setPadding(0, 16, 0, 16)
            body.addView(this)
        }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

class Details : Screen() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val p = intent.getStringExtra(PROJECT) ?: return finish()
        val store = Store(this)
        val data = store.snapshot(p) ?: return finish()
        label(store.label(p), 26f, -1)
        val stale = System.currentTimeMillis() - data.time >= STALE
        label(if (stale) "Data is stale" else data.title, 20f, if (stale) GRAY else data.color)
        label("Updated " + java.text.DateFormat.getDateTimeInstance().format(java.util.Date(data.time)))
        data.checks.forEach { label("${it.name}   ·   ${it.state.label}", color = if (stale) GRAY else it.state.color) }
    }
}

class Setup : Screen() {
    private lateinit var key: EditText
    private lateinit var status: TextView
    private lateinit var blocked: Button
    private lateinit var alerts: CheckBox
    private var tested: Snapshot? = null
    private var revision = 0

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        setResult(RESULT_CANCELED, result)
        if (AppWidgetManager.getInstance(this).getAppWidgetInfo(id)?.provider !=
            ComponentName(this, Receiver::class.java)) return finish()

        val store = Store(this)
        val old = store.project(id)
        label("Healthchecks", 28f, GREEN)
        label("Project name")
        val name = EditText(this).apply {
            setText(old?.let(store::label) ?: "Production")
            body.addView(this)
        }
        label("Read-only API key")
        key = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            isSaveEnabled = false
            if (old != null) hint = "Leave blank to keep saved key"
            body.addView(this)
        }
        val row = LinearLayout(this)
        body.addView(row)
        fun button(title: String, parent: LinearLayout = body, click: () -> Unit) =
            Button(this).apply {
                text = title
                setOnClickListener { click() }
                parent.addView(this)
            }
        button("Paste", row) {
            val clip = getSystemService(ClipboardManager::class.java).primaryClip
            importKey(clip?.getItemAt(0)?.text?.toString())
        }
        button("Scan QR code", row) { scan() }
        status = label("Use the key from Healthchecks.io project settings.")
        val test = button("Test connection") {}
        alerts = CheckBox(this).apply {
            text = "Notify when checks aren’t OK"
            isChecked = old?.let(store::alerts) ?: false
            body.addView(this)
        }
        blocked = button("Open notification settings") {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }
        alerts.setOnCheckedChangeListener { _, on ->
            if (on && Build.VERSION.SDK_INT >= 33 && !permitted(notifications(this))) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
            updatePermission()
        }
        label("The project name and alerts apply to every widget using this key.", 14f)
        val save = button(if (old == null) "Add widget" else "Save changes") {}
        save.isEnabled = false
        key.doAfterTextChanged {
            revision++
            tested = null
            save.isEnabled = false
            status.text = "Test the connection to continue."
        }
        fun candidate(): String? = if (key.text.isEmpty() && old != null)
            runCatching { store.key(old) }.getOrNull() else keyInput(key.text.toString())

        test.setOnClickListener {
            val credential = candidate() ?: run {
                status.text = "Enter a read-only API key."
                return@setOnClickListener
            }
            val version = revision
            test.isEnabled = false
            save.isEnabled = false
            status.text = "Connecting…"
            scope.launch {
                val response = withContext(Dispatchers.IO) { runCatching { fetch(credential) } }
                test.isEnabled = true
                if (revision != version) return@launch
                tested = response.getOrNull()
                status.text = when {
                    response.isSuccess -> {
                        val p = projectId(credential)
                        if (p != old && store.widgets(p).isNotEmpty()) {
                            name.setText(store.label(p))
                            alerts.isChecked = store.alerts(p)
                        }
                        val n = response.getOrThrow().checks.size
                        "Connected · $n " + if (n == 1) "check" else "checks"
                    }
                    response.exceptionOrNull() is BadKey -> "Key rejected. Use a read-only key."
                    else -> "Couldn’t load checks. Verify your connection and retry."
                }
                save.isEnabled = response.isSuccess
            }
        }
        save.setOnClickListener {
            val data = tested ?: return@setOnClickListener
            val credential = candidate() ?: return@setOnClickListener
            val p = projectId(credential)
            val title = name.text.toString().trim()
            if (title.isEmpty()) {
                name.error = "Enter a project name"
                return@setOnClickListener
            }
            val enabling = alerts.isChecked && !store.alerts(p)
            try {
                store.configure(id, credential, title, alerts.isChecked)
            } catch (_: Exception) {
                status.text = "Couldn’t securely store the key. Please retry."
                return@setOnClickListener
            }
            if (old != null && old != p) cleanup(this, old)
            val latest = store.snapshot(p)?.takeIf { it.time > data.time } ?: data
            publish(this, p, latest)
            schedule(this, p)
            if (enabling || System.currentTimeMillis() - latest.time > 60000) refresh(this, p)
            save.isEnabled = false
            setResult(RESULT_OK, result)
            scope.launch {
                redraw(this@Setup, p)
                finish()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::blocked.isInitialized) updatePermission()
    }

    private fun updatePermission() {
        blocked.visibility = if (alerts.isChecked && !permitted(notifications(this))) View.VISIBLE else View.GONE
    }

    private fun importKey(value: String?) {
        val valid = keyInput(value)
        if (valid == null) status.text = "Expected a plain-text API key." else key.setText(valid)
    }

    private fun scan() {
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        GmsBarcodeScanning.getClient(this, options).startScan()
            .addOnSuccessListener { importKey(it.rawValue) }
            .addOnFailureListener { status.text = "Scanner unavailable. Paste your key instead." }
    }
}
