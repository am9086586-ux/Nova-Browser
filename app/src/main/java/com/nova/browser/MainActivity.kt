package com.nova.browser

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import android.text.InputType
import android.util.Log
import kotlin.math.abs

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException

import org.json.JSONArray
import org.json.JSONObject

class MainActivity : Activity() {

    // =====================================================
    // DATA
    // =====================================================

    private data class BrowserTab(
        val id: Int,
        val webView: WebView,
        var title: String = "صفحة جديدة"
    )

    private val tabs = mutableListOf<BrowserTab>()
    private val history = mutableListOf<Pair<String, String>>()

    private var currentTab: BrowserTab? = null
    private var nextId = 1
    private var restoringTabs = false

    private lateinit var root: LinearLayout
    private lateinit var tabBar: LinearLayout
    private lateinit var address: EditText
    private lateinit var browserArea: FrameLayout
    private lateinit var tabCounter: TextView

    private var automationButton: TextView? = null

    private val purple = Color.rgb(166, 65, 255)
    private val backgroundColor = Color.rgb(7, 5, 14)
    private val panelColor = Color.rgb(20, 15, 32)

    private val accessPrefs by lazy {
        getSharedPreferences("nova_access", MODE_PRIVATE)
    }

    private val tabsPrefs by lazy {
        getSharedPreferences("nova_browser_tabs", MODE_PRIVATE)
    }

    private val TABS_KEY = "saved_tabs"
    private val CURRENT_TAB_KEY = "current_tab"

    private val firebaseAuth by lazy {
        FirebaseAuth.getInstance()
    }

    private val functions by lazy {
        FirebaseFunctions.getInstance("europe-west1")
    }

    // =====================================================
    // APP STATUS / UPDATE
    // =====================================================

    private var appStatusChecked = false
    private var statusCheckInProgress = false

    private var forceUpdateUrl = ""
    private var minimumVersionCode = 0

    private fun getCurrentVersionCode(): Long {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageManager
                    .getPackageInfo(packageName, 0)
                    .longVersionCode
            } else {
                @Suppress("DEPRECATION")
                packageManager
                    .getPackageInfo(packageName, 0)
                    .versionCode.toLong()
            }
        } catch (error: Exception) {
            Log.e("NOVA_STATUS", "Version read failed", error)
            0L
        }
    }

    private fun checkAppStatus() {

        if (statusCheckInProgress || isFinishing || isDestroyed) {
            return
        }

        statusCheckInProgress = true
        showStatusLoadingScreen()

        functions
            .getHttpsCallable("getAppStatus")
            .call()
            .addOnSuccessListener { task ->

                statusCheckInProgress = false

                val data = task.data as? Map<*, *>

                if (data == null) {
                    showStatusErrorScreen()
                    return@addOnSuccessListener
                }

                val maintenanceEnabled =
                    data["maintenanceEnabled"] as? Boolean ?: false

                val maintenanceMessage =
                    data["maintenanceMessage"] as? String
                        ?: "التطبيق تحت الصيانة حالياً."

                val forceUpdateEnabled =
                    data["forceUpdateEnabled"] as? Boolean ?: false

                minimumVersionCode =
                    (data["latestVersionCode"] as? Number)
                        ?.toInt() ?: 0

                val updateMessage =
                    data["updateMessage"] as? String
                        ?: "يرجى تحديث التطبيق للمتابعة."

                forceUpdateUrl =
                    data["downloadUrl"] as? String ?: ""

                if (maintenanceEnabled) {
                    appStatusChecked = false
                    showMaintenanceScreen(maintenanceMessage)
                    return@addOnSuccessListener
                }

                if (
                    forceUpdateEnabled &&
                    getCurrentVersionCode() < minimumVersionCode
                ) {
                    appStatusChecked = false
                    showForceUpdateScreen(updateMessage)
                    return@addOnSuccessListener
                }

                appStatusChecked = true

                val savedCode =
                    accessPrefs.getString("access_code", null)

                if (!savedCode.isNullOrBlank()) {
                    verifySavedGuestCode(savedCode)
                } else {
                    showEntryScreen()
                }
            }
            .addOnFailureListener { error ->

                statusCheckInProgress = false
                appStatusChecked = false

                Log.e(
                    "NOVA_STATUS",
                    "Status check failed",
                    error
                )

                showStatusErrorScreen()
            }
    }

    private fun showStatusLoadingScreen() {

        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(25), dp(25), dp(25), dp(25))
            setBackgroundColor(backgroundColor)
        }

        screen.addView(
            makeText("N", 65f, purple, true)
        )

        screen.addView(
            makeText("NOVA BROWSER", 25f, Color.WHITE, true)
        )

        screen.addView(
            makeText(
                "جارٍ التحقق من حالة التطبيق...",
                15f,
                Color.LTGRAY
            )
        )

        val progress = ProgressBar(this)

        screen.addView(
            progress,
            LinearLayout.LayoutParams(dp(45), dp(45)).apply {
                topMargin = dp(20)
            }
        )

        setContentView(screen)
    }

    private fun showMaintenanceScreen(message: String) {

        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(25), dp(25), dp(25), dp(25))
            setBackgroundColor(backgroundColor)
        }

        screen.addView(makeText("N", 65f, purple, true))

        screen.addView(
            makeText(
                "NOVA BROWSER",
                25f,
                Color.WHITE,
                true
            )
        )

        screen.addView(
            makeText(
                "التطبيق تحت الصيانة",
                21f,
                purple,
                true
            )
        )

        screen.addView(
            makeText(message, 15f, Color.LTGRAY)
        )

        screen.addView(
            makeButton("إعادة المحاولة") {
                checkAppStatus()
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(55)
            ).apply {
                topMargin = dp(25)
            }
        )

        setContentView(screen)
    }

    private fun showForceUpdateScreen(message: String) {

        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(25), dp(25), dp(25), dp(25))
            setBackgroundColor(backgroundColor)
        }

        screen.addView(makeText("N", 65f, purple, true))

        screen.addView(
            makeText(
                "NOVA BROWSER",
                25f,
                Color.WHITE,
                true
            )
        )

        screen.addView(
            makeText(
                "تحديث إجباري مطلوب",
                21f,
                purple,
                true
            )
        )

        screen.addView(
            makeText(message, 15f, Color.LTGRAY)
        )

        screen.addView(
            makeButton("تحديث التطبيق") {

                try {
                    val uri = Uri.parse(forceUpdateUrl)

                    if (
                        uri.scheme != "https" ||
                        uri.host.isNullOrBlank()
                    ) {
                        Toast.makeText(
                            this,
                            "رابط التحديث غير صالح",
                            Toast.LENGTH_LONG
                        ).show()

                        return@makeButton
                    }

                    startActivity(
                        Intent(Intent.ACTION_VIEW, uri)
                    )

                } catch (error: Exception) {
                    Toast.makeText(
                        this,
                        "تعذر فتح رابط التحديث",
                        Toast.LENGTH_LONG
                    ).show()
                }
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(55)
            ).apply {
                topMargin = dp(25)
            }
        )

        screen.addView(
            makeButton("إعادة التحقق") {
                checkAppStatus()
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(50)
            ).apply {
                topMargin = dp(12)
            }
        )

        setContentView(screen)
    }

    private fun showStatusErrorScreen() {

        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(25), dp(25), dp(25), dp(25))
            setBackgroundColor(backgroundColor)
        }

        screen.addView(makeText("N", 65f, purple, true))

        screen.addView(
            makeText(
                "تعذر الاتصال بالخادم",
                21f,
                Color.WHITE,
                true
            )
        )

        screen.addView(
            makeText(
                "تحقق من اتصال الإنترنت وحاول مرة أخرى.",
                14f,
                Color.LTGRAY
            )
        )

        screen.addView(
            makeButton("إعادة المحاولة") {
                checkAppStatus()
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(55)
            ).apply {
                topMargin = dp(25)
            }
        )

        setContentView(screen)
    }

    // =====================================================
    // AUTOMATION DATA
    // =====================================================

    private val automationHandler = Handler(Looper.getMainLooper())

    private val automationJobs = mutableMapOf<Int, Runnable>()
    private val automationStages = mutableMapOf<Int, Int>()
    private val automationStageAttempts = mutableMapOf<Int, Int>()

    private val automationRecoveryAttempts = mutableMapOf<Int, Int>()

    private val automationWaitingList = mutableSetOf<Int>()

    private val AUTOMATION_URL = "https://fcms.cbl.gov.ly/"
    private val AUTOMATION_COMPANY = "علو الشواهق"

    private val AUTOMATION_INTERVAL = 1000L
    private val WAITING_LIST_INTERVAL = 1000L

    private val MAX_STAGE_ATTEMPTS = 25
    private val MAX_RELOAD_ATTEMPTS = 3

    // =====================================================
    // APP START
    // =====================================================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        checkAppStatus()
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun rounded(
        color: Int,
        strokeColor: Int = purple,
        radius: Int = 18,
        strokeWidth: Int = 1
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(strokeWidth), strokeColor)
        }
    }

    private fun makeText(
        value: String,
        size: Float,
        color: Int = Color.WHITE,
        bold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
            if (bold) setTypeface(null, Typeface.BOLD)
        }
    }

    private fun makeButton(
        label: String,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = label
            textSize = 19f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(13), dp(11), dp(13), dp(11))
            background = rounded(panelColor)
            isClickable = true
            isFocusable = true

            setOnClickListener {
                animate()
                    .scaleX(0.94f)
                    .scaleY(0.94f)
                    .setDuration(80)
                    .withEndAction {
                        animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(100)
                            .start()
                    }
                    .start()

                onClick()
            }
        }
    }

    // =====================================================
    // ENTRY SCREEN
    // =====================================================

    private fun showEntryScreen() {

        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(20), dp(24), dp(25))
            setBackgroundColor(backgroundColor)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val topRow = FrameLayout(this)

        val hiddenAdminButton = TextView(this).apply {
            text = "N"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(purple)
            gravity = Gravity.CENTER
            background = rounded(panelColor, purple, 18, 1)
            isClickable = true
            isFocusable = true

            setOnClickListener {
                startActivity(
                    Intent(
                        this@MainActivity,
                        AdminActivity::class.java
                    )
                )
            }
        }

        val adminParams = FrameLayout.LayoutParams(
            dp(42),
            dp(42)
        )

        adminParams.gravity = Gravity.TOP or Gravity.END
        topRow.addView(hiddenAdminButton, adminParams)

        screen.addView(
            topRow,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(55)
            )
        )

        val logo = TextView(this).apply {
            text = "N"
            textSize = 66f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = rounded(
                Color.rgb(48, 22, 73),
                purple,
                100,
                2
            )
        }

        screen.addView(
            logo,
            LinearLayout.LayoutParams(
                dp(125),
                dp(125)
            ).apply {
                gravity = Gravity.CENTER
                topMargin = dp(35)
                bottomMargin = dp(20)
            }
        )

        screen.addView(
            makeText("NOVA BROWSER", 27f, Color.WHITE, true),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(45)
            )
        )

        screen.addView(
            makeText("متصفح سريع وآمن", 15f, purple),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(35)
            )
        )

        screen.addView(
            makeText("مرحباً بك في تجربة NOVA", 14f, Color.LTGRAY),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(45)
            )
        )

        val guestButton = makeButton("دخول كضيف") {
            showGuestCodeDialog()
        }

        guestButton.background = rounded(
            Color.rgb(105, 39, 160),
            purple,
            18,
            2
        )

        screen.addView(
            guestButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(58)
            ).apply {
                topMargin = dp(25)
            }
        )

        screen.addView(
            makeText(
                "يتطلب دخول الضيف رمز NOVA صالحاً",
                12f,
                Color.LTGRAY
            ),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(40)
            )
        )

        screen.addView(
            makeText(
                "NOVA BROWSER • 1.0",
                11f,
                Color.rgb(130, 110, 150)
            ),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(35)
            )
        )

        setContentView(screen)
    }

    // =====================================================
    // GUEST CODE
    // =====================================================

    private fun showGuestCodeDialog() {

        val codeInput = EditText(this).apply {
            hint = "رمز NOVA (24 خانة)"
            textSize = 16f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            setSingleLine(true)

            inputType =
                InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS

            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(panelColor, purple, 14, 1)
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), dp(5))

            addView(
                codeInput,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(55)
                )
            )
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("دخول كضيف")
            .setMessage("أدخل رمز الدخول الذي استلمته")
            .setView(container)
            .setPositiveButton("متابعة", null)
            .setNegativeButton("إلغاء", null)
            .create()

        dialog.setOnShowListener {

            val continueButton =
                dialog.getButton(AlertDialog.BUTTON_POSITIVE)

            continueButton.setOnClickListener {

                val code = codeInput.text.toString()
                    .trim()
                    .uppercase()

                if (!code.matches(Regex("^[A-F0-9]{24}$"))) {
                    codeInput.error =
                        "الرمز يجب أن يتكون من 24 خانة"
                    return@setOnClickListener
                }

                continueButton.isEnabled = false
                continueButton.text = "جاري التحقق..."

                verifyGuestCode(code) { success, message ->

                    if (success) {

                        accessPrefs.edit()
                            .putString("access_code", code)
                            .apply()

                        dialog.dismiss()
                        openBrowser()

                    } else {

                        continueButton.isEnabled = true
                        continueButton.text = "متابعة"

                        Toast.makeText(
                            this,
                            message,
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }

        dialog.show()
    }

    private fun activateGuestCode(
        code: String,
        result: (Boolean, String, Boolean) -> Unit
    ) {

        if (!code.matches(Regex("^[A-F0-9]{24}$"))) {
            result(
                false,
                "رمز الدخول غير صحيح",
                false
            )
            return
        }

        if (!appStatusChecked) {
            result(
                false,
                "يجب التحقق من حالة التطبيق أولاً",
                true
            )
            return
        }

        fun callActivation() {

            val deviceName =
                "${Build.MANUFACTURER} ${Build.MODEL}".take(100)

            val data = hashMapOf(
                "code" to code,
                "deviceName" to deviceName,
                "versionCode" to getCurrentVersionCode().toInt()
            )

            functions
                .getHttpsCallable("activateCode")
                .call(data)
                .addOnSuccessListener { task ->

                    val response = task.data as? Map<*, *>

                    val success =
                        response?.get("success") != false

                    if (success) {

                        val personName =
                            response?.get("personName") as? String
                                ?: "ضيف NOVA"

                        Toast.makeText(
                            this,
                            "مرحباً $personName",
                            Toast.LENGTH_LONG
                        ).show()

                        result(
                            true,
                            "تم التحقق بنجاح",
                            false
                        )

                    } else {

                        val message =
                            response?.get("message") as? String
                                ?: "الرمز غير صحيح أو تم تعطيله"

                        result(
                            false,
                            message,
                            false
                        )
                    }
                }
                .addOnFailureListener { error ->

                    val retryable: Boolean
                    val message: String

                    if (error is FirebaseFunctionsException) {

                        retryable = when (error.code) {
                            FirebaseFunctionsException.Code.UNAVAILABLE,
                            FirebaseFunctionsException.Code.DEADLINE_EXCEEDED,
                            FirebaseFunctionsException.Code.INTERNAL,
                            FirebaseFunctionsException.Code.UNKNOWN -> true

                            else -> false
                        }

                        message = when (error.code) {

                            FirebaseFunctionsException.Code.UNAUTHENTICATED ->
                                "تعذر التحقق من هوية الجهاز"

                            FirebaseFunctionsException.Code.PERMISSION_DENIED ->
                                "هذا الرمز مرتبط بجهاز آخر أو غير مسموح باستخدامه"

                            FirebaseFunctionsException.Code.NOT_FOUND ->
                                "الرمز غير موجود"

                            FirebaseFunctionsException.Code.FAILED_PRECONDITION ->
                                "الرمز غير صالح أو التطبيق في وضع الصيانة أو يحتاج تحديثاً"

                            FirebaseFunctionsException.Code.RESOURCE_EXHAUSTED ->
                                "تم تجاوز عدد المحاولات المسموح بها"

                            FirebaseFunctionsException.Code.UNAVAILABLE,
                            FirebaseFunctionsException.Code.DEADLINE_EXCEEDED ->
                                "تعذر الاتصال بالخادم. تحقق من الإنترنت"

                            else ->
                                "حدث خطأ أثناء التحقق من الرمز"
                        }

                        Log.e(
                            "NOVA_ACCESS",
                            "Activation failed: ${error.code}",
                            error
                        )

                    } else {

                        retryable = true
                        message =
                            "تعذر الاتصال بالخادم. تحقق من الإنترنت"

                        Log.e(
                            "NOVA_ACCESS",
                            "Activation failed",
                            error
                        )
                    }

                    result(
                        false,
                        message,
                        retryable
                    )
                }
        }

        if (firebaseAuth.currentUser != null) {
            callActivation()
        } else {
            firebaseAuth.signInAnonymously()
                .addOnSuccessListener {
                    callActivation()
                }
                .addOnFailureListener { error ->

                    Log.e(
                        "NOVA_ACCESS",
                        "Anonymous sign-in failed",
                        error
                    )

                    result(
                        false,
                        "تعذر تسجيل الدخول. تحقق من الإنترنت",
                        true
                    )
                }
        }
    }

    private fun verifyGuestCode(
        code: String,
        result: (Boolean, String) -> Unit
    ) {
        activateGuestCode(code) { success, message, _ ->
            result(success, message)
        }
    }

    private fun verifySavedGuestCode(code: String) {

        activateGuestCode(code) { success, message, retryable ->

            if (success) {
                openBrowser()
                return@activateGuestCode
            }

            if (retryable) {
                showSavedCodeRetryScreen(code)
                return@activateGuestCode
            }

            accessPrefs.edit()
                .remove("access_code")
                .apply()

            showEntryScreen()

            Toast.makeText(
                this,
                message,
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun showSavedCodeRetryScreen(code: String) {

        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(25), dp(25), dp(25), dp(25))
            setBackgroundColor(backgroundColor)
        }

        val logo = TextView(this).apply {
            text = "N"
            textSize = 50f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = rounded(
                Color.rgb(48, 22, 73),
                purple,
                100,
                2
            )
        }

        screen.addView(
            logo,
            LinearLayout.LayoutParams(
                dp(95),
                dp(95)
            ).apply {
                bottomMargin = dp(20)
            }
        )

        screen.addView(
            makeText("NOVA BROWSER", 25f, Color.WHITE, true)
        )

        screen.addView(
            makeText(
                "تعذر الاتصال للتحقق من رمزك المحفوظ",
                15f,
                Color.LTGRAY
            )
        )

        screen.addView(
            makeText(
                "رمزك محفوظ ولن تحتاج إلى إدخاله من جديد",
                13f,
                purple
            )
        )

        screen.addView(
            makeButton("إعادة المحاولة") {
                verifySavedGuestCode(code)
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(55)
            ).apply {
                topMargin = dp(22)
            }
        )

        setContentView(screen)
    }

    // =====================================================
    // OPEN BROWSER
    // =====================================================

    private fun openBrowser() {

        if (!appStatusChecked) {
            checkAppStatus()
            return
        }

        buildInterface()
        restoreTabs()
    }
        // حفظ التبويبات
    private fun saveTabs() {
        try {
            val jsonArray = org.json.JSONArray()

            for (tab in tabs) {
                val item = org.json.JSONObject()
                item.put("url", tab.url)
                item.put("title", tab.title)
                jsonArray.put(item)
            }

            prefs.edit()
                .putString("tabs_data", jsonArray.toString())
                .putInt("selected_tab", selectedTabIndex)
                .apply()

        } catch (e: Exception) {
            android.util.Log.e("NOVA", "Save tabs error", e)
        }
    }

    // استرجاع التبويبات
    private fun restoreTabs() {
        try {
            val saved = prefs.getString("tabs_data", null)

            if (saved.isNullOrEmpty()) {
                addTab()
                return
            }

            val jsonArray = org.json.JSONArray(saved)

            if (jsonArray.length() == 0) {
                addTab()
                return
            }

            tabs.clear()
            tabViews.clear()

            for (i in 0 until jsonArray.length()) {
                val item = jsonArray.getJSONObject(i)

                val url = item.optString("url", "")
                val title = item.optString("title", "صفحة جديدة")

                createTab(url, title)
            }

            val savedIndex = prefs.getInt("selected_tab", 0)
            selectTab(savedIndex.coerceIn(0, tabs.size - 1))

        } catch (e: Exception) {
            android.util.Log.e("NOVA", "Restore tabs error", e)
            tabs.clear()
            tabViews.clear()
            addTab()
        }
    }

    // بناء واجهة المتصفح
    private fun buildInterface() {
        val root = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(15, 18, 27))
        }

        val topBar = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(Color.rgb(23, 28, 40))
        }

        val backButton = makeButton("‹")
        val forwardButton = makeButton("›")
        val refreshButton = makeButton("↻")
        val homeButton = makeButton("⌂")
        val tabsButton = makeButton("▣")
        val menuButton = makeButton("⋮")

        backButton.setOnClickListener {
            currentWebView?.let {
                if (it.canGoBack()) it.goBack()
            }
        }

        forwardButton.setOnClickListener {
            currentWebView?.let {
                if (it.canGoForward()) it.goForward()
            }
        }

        refreshButton.setOnClickListener {
            currentWebView?.reload()
        }

        homeButton.setOnClickListener {
            loadHomePage()
        }

        tabsButton.setOnClickListener {
            showTabs()
        }

        menuButton.setOnClickListener {
            showMenu()
        }

        topBar.addView(backButton)
        topBar.addView(forwardButton)
        topBar.addView(refreshButton)
        topBar.addView(homeButton)

        addressInput = android.widget.EditText(this).apply {
            hint = "ابحث أو أدخل عنوان الموقع"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            textSize = 14f
            singleLine = true
            setPadding(dp(10), 0, dp(10), 0)
            background = rounded(Color.rgb(38, 44, 58), 18)
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_GO) {
                    openAddress()
                    true
                } else {
                    false
                }
            }
        }

        topBar.addView(
            addressInput,
            android.widget.LinearLayout.LayoutParams(0, dp(42), 1f)
        )

        topBar.addView(tabsButton)
        topBar.addView(menuButton)

        tabContainer = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            setBackgroundColor(Color.rgb(19, 23, 34))
        }

        browserContainer = android.widget.FrameLayout(this).apply {
            setBackgroundColor(Color.WHITE)
        }

        root.addView(topBar)
        root.addView(
            tabContainer,
            android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                dp(42)
            )
        )

        root.addView(
            browserContainer,
            android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        setContentView(root)

        addTab()
    }

    // إضافة تبويب
    private fun addTab() {
        createTab("", "صفحة جديدة")
        selectTab(tabs.size - 1)
    }

    // إنشاء تبويب
    private fun createTab(url: String, title: String) {
        val webView = android.webkit.WebView(this)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadsImagesAutomatically = true
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
        }

        webView.webViewClient = object : android.webkit.WebViewClient() {
            override fun onPageStarted(
                view: android.webkit.WebView?,
                url: String?,
                favicon: android.graphics.Bitmap?
            ) {
                super.onPageStarted(view, url, favicon)

                if (view == currentWebView) {
                    addressInput?.setText(url ?: "")
                }
            }

            override fun onPageFinished(
                view: android.webkit.WebView?,
                url: String?
            ) {
                super.onPageFinished(view, url)

                val index = tabs.indexOfFirst { it.webView == view }

                if (index != -1) {
                    tabs[index].url = url ?: ""
                    tabs[index].title = view?.title ?: "صفحة جديدة"
                    updateTabLabel(index)
                    saveTabs()
                }

                if (view == currentWebView) {
                    addressInput?.setText(url ?: "")
                }
            }

            override fun shouldOverrideUrlLoading(
                view: android.webkit.WebView?,
                request: android.webkit.WebResourceRequest?
            ): Boolean {
                return false
            }
        }

        webView.webChromeClient = object : android.webkit.WebChromeClient() {
            override fun onReceivedTitle(
                view: android.webkit.WebView?,
                title: String?
            ) {
                super.onReceivedTitle(view, title)

                val index = tabs.indexOfFirst { it.webView == view }

                if (index != -1) {
                    tabs[index].title = title ?: "صفحة جديدة"
                    updateTabLabel(index)
                }
            }
        }

        val tab = BrowserTab(
            webView = webView,
            url = url,
            title = title
        )

        tabs.add(tab)

        if (url.isNotBlank()) {
            webView.loadUrl(url)
        } else {
            webView.loadDataWithBaseURL(
                null,
                homePageHtml(),
                "text/html",
                "UTF-8",
                null
            )
        }

        addTabView(tabs.size - 1)
    }

    // إضافة شكل التبويب
    private fun addTabView(index: Int) {
        val tabButton = android.widget.TextView(this).apply {
            text = "صفحة ${index + 1}"
            textSize = 12f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = rounded(Color.rgb(38, 44, 58), 12)

            setOnClickListener {
                selectTab(index)
            }

            setOnLongClickListener {
                closeTab(index)
                true
            }
        }

        tabViews.add(tabButton)

        tabContainer?.addView(
            tabButton,
            android.widget.LinearLayout.LayoutParams(
                dp(100),
                dp(38)
            ).apply {
                setMargins(dp(3), dp(2), dp(3), dp(2))
            }
        )
    }

    // تحديث اسم التبويب
    private fun updateTabLabel(index: Int) {
        if (index !in tabs.indices) return
        if (index !in tabViews.indices) return

        val title = tabs[index].title
        tabViews[index].text = title.take(13)
    }

    // اختيار تبويب
    private fun selectTab(index: Int) {
        if (index !in tabs.indices) return

        selectedTabIndex = index
        currentWebView = tabs[index].webView

        browserContainer?.removeAllViews()

        currentWebView?.let { webView ->
            (webView.parent as? android.view.ViewGroup)?.removeView(webView)

            browserContainer?.addView(
                webView,
                android.widget.FrameLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT
                )
            )

            addressInput?.setText(tabs[index].url)
        }

        tabs.forEachIndexed { i, _ ->
            if (i < tabViews.size) {
                tabViews[i].setBackground(
                    rounded(
                        if (i == index) Color.rgb(0, 110, 190)
                        else Color.rgb(38, 44, 58),
                        12
                    )
                )
            }
        }

        updateCounter()
        saveTabs()
    }

    // إغلاق تبويب
    private fun closeTab(index: Int) {
        if (index !in tabs.indices) return

        tabs[index].webView.stopLoading()
        tabs[index].webView.destroy()

        tabs.removeAt(index)

        if (index < tabViews.size) {
            tabContainer?.removeView(tabViews[index])
            tabViews.removeAt(index)
        }

        if (tabs.isEmpty()) {
            addTab()
            return
        }

        val nextIndex = when {
            selectedTabIndex > index -> selectedTabIndex - 1
            selectedTabIndex == index -> (index - 1).coerceAtLeast(0)
            else -> selectedTabIndex
        }

        selectTab(nextIndex.coerceIn(0, tabs.size - 1))
    }

    // تحديث عداد التبويبات
    private fun updateCounter() {
        // يتم تحديث عدد التبويبات عند تغييرها
        saveTabs()
    }

    // فتح عنوان أو بحث
    private fun openAddress() {
        val value = addressInput?.text?.toString()?.trim() ?: return

        if (value.isBlank()) return

        val url = when {
            value.startsWith("https://") || value.startsWith("http://") -> value
            value.contains(".") && !value.contains(" ") -> "https://$value"
            else -> "https://www.google.com/search?q=" +
                    android.net.Uri.encode(value)
        }

        currentWebView?.loadUrl(url)
    }

    // الصفحة الرئيسية
    private fun loadHomePage() {
        currentWebView?.loadDataWithBaseURL(
            null,
            homePageHtml(),
            "text/html",
            "UTF-8",
            null
        )
    }

    private fun homePageHtml(): String {
        return """
            <!DOCTYPE html>
            <html lang="ar" dir="rtl">
            <head>
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <meta charset="UTF-8">
            <style>
                body {
                    margin: 0;
                    background: #0f121b;
                    color: white;
                    font-family: sans-serif;
                    text-align: center;
                }
                .container {
                    padding: 50px 20px;
                }
                h1 {
                    color: #29a8ff;
                    font-size: 34px;
                }
                p {
                    color: #b9c2d0;
                }
                .card {
                    margin: 30px auto;
                    padding: 20px;
                    max-width: 400px;
                    background: #20283a;
                    border-radius: 18px;
                }
            </style>
            </head>
            <body>
                <div class="container">
                    <h1>NOVA BROWSER</h1>
                    <p>مرحباً بك في متصفح نوفا</p>
                    <div class="card">
                        <h3>تصفح الإنترنت</h3>
                        <p>اكتب عنوان الموقع في شريط البحث بالأعلى</p>
                    </div>
                </div>
            </body>
            </html>
        """.trimIndent()
    }

    // إضافة إلى السجل
    private fun addToHistory(url: String, title: String) {
        try {
            val history = prefs.getString("browser_history", "[]") ?: "[]"
            val array = org.json.JSONArray(history)

            val item = org.json.JSONObject()
            item.put("url", url)
            item.put("title", title)
            item.put("time", System.currentTimeMillis())

            array.put(item)

            prefs.edit()
                .putString("browser_history", array.toString())
                .apply()

        } catch (e: Exception) {
            android.util.Log.e("NOVA", "History error", e)
        }
    }

    // عرض السجل
    private fun showHistory() {
        val history = prefs.getString("browser_history", "[]") ?: "[]"
        val array = org.json.JSONArray(history)

        val items = ArrayList<String>()
        val urls = ArrayList<String>()

        for (i in array.length() - 1 downTo 0) {
            val item = array.getJSONObject(i)
            val title = item.optString("title", "صفحة")
            val url = item.optString("url", "")

            items.add("$title\n$url")
            urls.add(url)
        }

        val adapter = android.widget.ArrayAdapter(
            this,
            android.R.layout.simple_list_item_1,
            items
        )

        val list = android.widget.ListView(this).apply {
            this.adapter = adapter
        }

        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle("سجل التصفح")
            .setView(list)
            .setNegativeButton("إغلاق", null)
            .create()

        list.setOnItemClickListener { _, _, position, _ ->
            currentWebView?.loadUrl(urls[position])
            dialog.dismiss()
        }

        dialog.show()
    }

    // التطبيقات
    private fun showApps() {
        val options = arrayOf(
            "سجل التصفح",
            "التبويبات",
            "الصفحة الرئيسية"
        )

        android.app.AlertDialog.Builder(this)
            .setTitle("التطبيقات")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showHistory()
                    1 -> showTabs()
                    2 -> loadHomePage()
                }
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    // القائمة الرئيسية
    private fun showMenu() {
        val options = arrayOf(
            "الصفحة الرئيسية",
            "سجل التصفح",
            "التبويبات",
            "التطبيقات",
            "الأتمتة"
        )

        android.app.AlertDialog.Builder(this)
            .setTitle("NOVA BROWSER")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> loadHomePage()
                    1 -> showHistory()
                    2 -> showTabs()
                    3 -> showApps()
                    4 -> showAutomationMenu()
                }
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    // عرض التبويبات
    private fun showTabs() {
        val items = ArrayList<String>()

        tabs.forEachIndexed { index, tab ->
            items.add("${index + 1}. ${tab.title}")
        }

        items.add("＋ تبويب جديد")

        android.app.AlertDialog.Builder(this)
            .setTitle("التبويبات المفتوحة")
            .setItems(items.toTypedArray()) { _, which ->
                if (which == tabs.size) {
                    addTab()
                } else {
                    selectTab(which)
                }
            }
            .setNegativeButton("إغلاق", null)
        .show()
    }
        // قائمة الأتمتة
    private fun showAutomationMenu() {
        val options = arrayOf(
            "بدء الأتمتة",
            "إيقاف الأتمتة",
            "إيقاف جميع العمليات"
        )

        android.app.AlertDialog.Builder(this)
            .setTitle("NOVA Automation")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> startAutomation()
                    1 -> stopAutomation()
                    2 -> stopAllAutomation()
                }
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    // رسالة الأتمتة
    private fun showAutomationMessage(message: String) {
        if (isFinishing) return

        runOnUiThread {
            android.app.AlertDialog.Builder(this)
                .setTitle("NOVA Automation")
                .setMessage(message)
                .setPositiveButton("حسناً", null)
                .show()
        }
    }

    // بدء الأتمتة
    private fun startAutomation() {
        if (automationRunning) {
            showAutomationMessage("الأتمتة تعمل بالفعل.")
            return
        }

        val targetUrl = "https://fcms.cbl.gov.ly/"

        automationRunning = true

        currentWebView?.loadUrl(targetUrl)

        showAutomationMessage(
            "تم فتح موقع الخدمة. أكمل الخطوات يدوياً وتأكد من البيانات قبل أي إرسال."
        )
    }

    // جدولة الأتمتة
    private fun scheduleAutomation() {
        if (!automationRunning) return

        automationHandler.postDelayed({
            if (automationRunning) {
                runAutomationStep()
            }
        }, 1500)
    }

    // خطوة الأتمتة
    private fun runAutomationStep() {
        if (!automationRunning) return

        val webView = currentWebView ?: return

        webView.evaluateJavascript(
            """
            (function() {
                return JSON.stringify({
                    url: location.href,
                    title: document.title
                });
            })();
            """.trimIndent()
        ) { result ->
            if (!automationRunning) return@evaluateJavascript

            handleAutomationResult(result ?: "")
        }
    }

    // سكربت الأتمتة
    private fun buildAutomationScript(): String {
        return """
            (function() {
                return JSON.stringify({
                    url: location.href,
                    title: document.title
                });
            })();
        """.trimIndent()
    }

    // التعامل مع نتيجة الأتمتة
    private fun handleAutomationResult(result: String) {
        if (!automationRunning) return

        if (
            result.contains("captcha", ignoreCase = true) ||
            result.contains("تحقق", ignoreCase = true) ||
            result.contains("confirm", ignoreCase = true)
        ) {
            stopAutomation()
            showAutomationMessage(
                "توقف النظام عند خطوة التحقق. أكمل التحقق بنفسك."
            )
            return
        }

        showAutomationMessage("تمت قراءة حالة الصفحة.")
        stopAutomation()
    }

    // إيقاف الأتمتة
    private fun stopAutomation() {
        automationRunning = false
        automationHandler.removeCallbacksAndMessages(null)
    }

    // إيقاف جميع عمليات الأتمتة
    private fun stopAllAutomation() {
        stopAutomation()
        showAutomationMessage("تم إيقاف جميع عمليات الأتمتة.")
    }

    // تفعيل التمرير
    private fun enableSwipe() {
        currentWebView?.setOnTouchListener { view, event ->
            if (event.action == android.view.MotionEvent.ACTION_UP) {
                view.performClick()
            }
            false
        }
    }

    // حفظ الحالة عند إيقاف النشاط
    override fun onPause() {
        saveTabs()
        super.onPause()
    }

    // استئناف النشاط
    override fun onResume() {
        super.onResume()

        if (appStatusChecked && !maintenanceMode) {
            currentWebView?.onResume()
        }
    }

    // إيقاف النشاط
    override fun onStop() {
        currentWebView?.onPause()
        super.onStop()
    }

    // تنظيف الموارد
    override fun onDestroy() {
        stopAllAutomation()

        tabs.forEach {
            try {
                it.webView.stopLoading()
                it.webView.destroy()
            } catch (_: Exception) {
            }
        }

        tabs.clear()
        tabViews.clear()

        super.onDestroy()
    }

    // زر الرجوع
    override fun onBackPressed() {
        val webView = currentWebView

        if (webView != null && webView.canGoBack()) {
            webView.goBack()
        } else if (tabs.size > 1) {
            closeTab(selectedTabIndex)
        } else {
            super.onBackPressed()
        }
    }
}
