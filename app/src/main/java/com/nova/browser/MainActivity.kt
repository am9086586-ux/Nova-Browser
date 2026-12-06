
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
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import android.text.InputType
import android.text.TextUtils

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

class MainActivity : Activity() {

    // =====================================================
    // DATA
    // =====================================================

    private data class BrowserTab(
        val id: Int,
        val webView: WebView,
        var url: String = "",
        var title: String = "صفحة جديدة"
    )

    private val tabs = mutableListOf<BrowserTab>()
    private val tabViews = mutableListOf<TextView>()

    private var currentTab: BrowserTab? = null
    private var selectedTabIndex = 0
    private var nextId = 1

    private var restoringTabs = false
    private var automationRunning = false
    private var maintenanceMode = false

    private lateinit var root: LinearLayout
    private lateinit var tabBar: LinearLayout
    private lateinit var address: EditText
    private lateinit var browserArea: FrameLayout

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

    private val currentWebView: WebView?
        get() = currentTab?.webView

    // =====================================================
    // APP STATUS
    // =====================================================

    private var appStatusChecked = false
    private var statusCheckInProgress = false

    private var forceUpdateUrl = ""
    private var minimumVersionCode = 0L

    private fun getCurrentVersionCode(): Long {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageManager.getPackageInfo(packageName, 0).longVersionCode
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
                    .versionCode.toLong()
            }
        } catch (error: Exception) {
            Log.e("NOVA_STATUS", "Version read failed", error)
            0L
        }
    }

    // =====================================================
    // OFFLINE ACCESS
    // =====================================================

    private fun canUseOfflineAccess(): Boolean {
        val code = accessPrefs.getString("guest_code", null)
        val activated = accessPrefs.getBoolean("guest_activated", false)

        return activated && !code.isNullOrBlank()
    }

    private fun continueOffline() {
        if (isFinishing || isDestroyed) return

        statusCheckInProgress = false
        appStatusChecked = true
        maintenanceMode = false

        if (canUseOfflineAccess()) {
            Toast.makeText(
                this,
                "الخادم غير متاح حالياً. تم فتح النسخة المحفوظة دون اتصال.",
                Toast.LENGTH_LONG
            ).show()

            openBrowser()
        } else {
            appStatusChecked = false

            showStatusErrorScreen(
                "لا يوجد تفعيل سابق محفوظ. اتصل بالإنترنت لإكمال التفعيل."
            )
        }
    }

    private fun isTemporaryServerFailure(error: Exception): Boolean {
        if (error !is FirebaseFunctionsException) {
            return true
        }

        return when (error.code) {
            FirebaseFunctionsException.Code.UNAVAILABLE,
            FirebaseFunctionsException.Code.DEADLINE_EXCEEDED,
            FirebaseFunctionsException.Code.INTERNAL,
            FirebaseFunctionsException.Code.UNKNOWN,
            FirebaseFunctionsException.Code.CANCELLED -> true

            else -> false
        }
    }

    // =====================================================
    // FIREBASE AUTH + APP STATUS
    // =====================================================

    private fun checkAppStatus() {

        if (statusCheckInProgress || isFinishing || isDestroyed) {
            return
        }

        statusCheckInProgress = true
        showStatusLoadingScreen()

        fun requestStatus() {

            if (isFinishing || isDestroyed) {
                statusCheckInProgress = false
                return
            }

            functions
                .getHttpsCallable("getAppStatus")
                .call()
                .addOnSuccessListener { result ->

                    if (isFinishing || isDestroyed) return@addOnSuccessListener

                    statusCheckInProgress = false

                    val data = result.data as? Map<*, *>

                    if (data == null) {
                        continueOffline()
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
                        (data["latestVersionCode"] as? Number)?.toLong() ?: 0L

                    val updateMessage =
                        data["updateMessage"] as? String
                            ?: "يرجى تحديث التطبيق للمتابعة."

                    forceUpdateUrl =
                        data["downloadUrl"] as? String ?: ""

                    if (maintenanceEnabled) {
                        appStatusChecked = false
                        maintenanceMode = true
                        showMaintenanceScreen(maintenanceMessage)
                        return@addOnSuccessListener
                    }

                    maintenanceMode = false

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
                        accessPrefs.getString("guest_code", null)

                    if (!savedCode.isNullOrBlank()) {
                        verifySavedGuestCode()
                    } else {
                        showEntryScreen()
                    }
                }
                .addOnFailureListener { error ->

                    if (isFinishing || isDestroyed) return@addOnFailureListener

                    Log.e("NOVA_STATUS", "getAppStatus failed", error)

                    statusCheckInProgress = false

                    continueOffline()
                }
        }

        val user = try {
            firebaseAuth.currentUser
        } catch (e: Exception) {
            null
        }

        if (user != null) {
            requestStatus()
        } else {
            try {
                firebaseAuth.signInAnonymously()
                    .addOnSuccessListener {
                        requestStatus()
                    }
                    .addOnFailureListener { error ->

                        if (isFinishing || isDestroyed) return@addOnFailureListener

                        Log.e("NOVA_AUTH", "Anonymous sign-in failed", error)

                        statusCheckInProgress = false
                        continueOffline()
                    }
            } catch (error: Exception) {
                Log.e("NOVA_AUTH", "Auth error", error)
                statusCheckInProgress = false
                continueOffline()
            }
        }
    }

    // =====================================================
    // STATUS SCREENS
    // =====================================================

    private fun showStatusLoadingScreen() {

        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(25), dp(25), dp(25), dp(25))
            setBackgroundColor(backgroundColor)
        }

        screen.addView(makeText("N", 65f, purple, true))
        screen.addView(makeText("NOVA BROWSER", 25f, Color.WHITE, true))
        screen.addView(
            makeText("جارٍ التحقق من حالة التطبيق...", 15f, Color.LTGRAY)
        )

        screen.addView(
            ProgressBar(this),
            LinearLayout.LayoutParams(dp(45), dp(45)).apply {
                topMargin = dp(20)
            }
        )

        setContentView(screen)
    }

    private fun showMaintenanceScreen(message: String) {

        maintenanceMode = true

        val screen = statusScreen()

        screen.addView(
            makeText("التطبيق تحت الصيانة", 21f, purple, true)
        )

        screen.addView(makeText(message, 15f, Color.LTGRAY))

        screen.addView(
            makeButton("إعادة المحاولة") {
                checkAppStatus()
            },
            buttonParams(55, 25)
        )

        setContentView(screen)
    }

    private fun showForceUpdateScreen(message: String) {

        val screen = statusScreen()

        screen.addView(
            makeText("تحديث إجباري مطلوب", 21f, purple, true)
        )

        screen.addView(makeText(message, 15f, Color.LTGRAY))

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

                    startActivity(Intent(Intent.ACTION_VIEW, uri))

                } catch (error: Exception) {
                    Toast.makeText(
                        this,
                        "تعذر فتح رابط التحديث",
                        Toast.LENGTH_LONG
                    ).show()
                }
            },
            buttonParams(55, 25)
        )

        screen.addView(
            makeButton("إعادة التحقق") {
                checkAppStatus()
            },
            buttonParams(50, 12)
        )

        setContentView(screen)
    }

    private fun showStatusErrorScreen(details: String = "") {

        val screen = statusScreen()

        screen.addView(
            makeText("تعذر الاتصال بالخادم", 21f, Color.WHITE, true)
        )

        screen.addView(
            makeText(
                "تحقق من اتصال الإنترنت وحاول مرة أخرى.",
                14f,
                Color.LTGRAY
            )
        )

        if (details.isNotBlank()) {
            val errorText = makeText(
                details,
                12f,
                Color.rgb(255, 150, 150)
            )

            errorText.setPadding(dp(8), dp(15), dp(8), dp(15))
            screen.addView(errorText)
        }

        screen.addView(
            makeButton("إعادة المحاولة") {
                checkAppStatus()
            },
            buttonParams(55, 25)
        )

        setContentView(screen)
    }

    private fun statusScreen(): LinearLayout {

        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(25), dp(25), dp(25), dp(25))
            setBackgroundColor(backgroundColor)
        }

        screen.addView(makeText("N", 65f, purple, true))
        screen.addView(makeText("NOVA BROWSER", 25f, Color.WHITE, true))

        return screen
    }

    // =====================================================
    // APP START / HELPERS
    // =====================================================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(backgroundColor)
        }

        setContentView(root)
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
        onClick: () -> Unit = {}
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

            setOnClickListener { onClick() }
        }
    }

    private fun buttonParams(
        height: Int,
        top: Int
    ): LinearLayout.LayoutParams {

        return LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(height)
        ).apply {
            topMargin = dp(top)
        }
    }

    // =====================================================
    // ENTRY / GUEST CODE
    // =====================================================

    private fun showEntryScreen() {

        root.removeAllViews()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }

        val logo = makeText("NOVA BROWSER", 30f, Color.WHITE, true)
        val subtitle = makeText("متصفحك الذكي والآمن", 15f, Color.LTGRAY)

        val enterButton = makeButton("الدخول إلى المتصفح") {
            if (accessPrefs.getString("guest_code", null).isNullOrBlank()) {
                showGuestCodeDialog()
            } else {
                verifySavedGuestCode()
            }
        }

        val codeButton = makeButton("إدخال رمز جديد") {
            showGuestCodeDialog()
        }

        container.addView(
            logo,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(60)
            )
        )

        container.addView(
            subtitle,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(45)
            )
        )

        container.addView(enterButton, buttonParams(52, 35))
        container.addView(codeButton, buttonParams(52, 14))

        root.addView(
            container,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        setContentView(root)
    }

    private fun showGuestCodeDialog() {

        val input = EditText(this).apply {
            hint = "أدخل رمز الدخول"
            setSingleLine(true)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            inputType = InputType.TYPE_CLASS_TEXT
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(12), dp(22), dp(4))

            addView(
                input,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(52)
                )
            )
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("تفعيل NOVA BROWSER")
            .setMessage("أدخل رمز الدخول للمتابعة")
            .setView(layout)
            .setPositiveButton("تفعيل", null)
            .setNegativeButton("إلغاء", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener {

                    val code = input.text.toString().trim()

                    if (code.isBlank()) {
                        input.error = "أدخل الرمز أولاً"
                        return@setOnClickListener
                    }

                    activateGuestCode(code)
                    dialog.dismiss()
                }
        }

        dialog.show()
    }

    private fun activateGuestCode(code: String) {

        if (!appStatusChecked) {
            Toast.makeText(
                this,
                "يرجى الانتظار حتى يتم التحقق من حالة التطبيق",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        verifyGuestCode(code)
    }

    // =====================================================
    // VERIFY GUEST CODE
    // =====================================================

    private fun verifyGuestCode(code: String) {

        if (isFinishing || isDestroyed) return

        if (firebaseAuth.currentUser == null) {

            firebaseAuth.signInAnonymously()
                .addOnSuccessListener {
                    if (!isFinishing && !isDestroyed) {
                        verifyGuestCode(code)
                    }
                }
                .addOnFailureListener { error ->

                    Log.e("NOVA_AUTH", "Guest authentication failed", error)

                    if (canUseOfflineAccess()) {
                        continueOffline()
                    } else {
                        Toast.makeText(
                            this,
                            "تعذر تسجيل الدخول: " +
                                (error.localizedMessage ?: "خطأ غير معروف"),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }

            return
        }

        val loading = AlertDialog.Builder(this)
            .setTitle("جاري التحقق")
            .setMessage("يرجى الانتظار...")
            .setCancelable(false)
            .create()

        loading.show()

        val data = hashMapOf<String, Any>(
            "code" to code,
            "deviceName" to "${Build.MANUFACTURER} ${Build.MODEL}"
        )

        functions
            .getHttpsCallable("activateCode")
            .call(data)
            .addOnSuccessListener { result ->

                if (isFinishing || isDestroyed) {
                    loading.dismiss()
                    return@addOnSuccessListener
                }

                loading.dismiss()

                val response = result.data as? Map<*, *>
                val success = response?.get("success") as? Boolean ?: false

                if (success) {

                    accessPrefs.edit()
                        .putString("guest_code", code)
                        .putBoolean("guest_activated", true)
                        .apply()

                    Toast.makeText(
                        this,
                        "تم تفعيل الدخول بنجاح",
                        Toast.LENGTH_SHORT
                    ).show()

                    appStatusChecked = true
                    openBrowser()

                } else {

                    val message =
                        response?.get("message")?.toString()
                            ?: "رمز الدخول غير صالح"

                    Toast.makeText(
                        this,
                        message,
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            .addOnFailureListener { error ->

                if (isFinishing || isDestroyed) {
                    loading.dismiss()
                    return@addOnFailureListener
                }

                loading.dismiss()

                Log.e("NOVA_CODE", "Code verification failed", error)

                if (
                    isTemporaryServerFailure(error) &&
                    canUseOfflineAccess() &&
                    code == accessPrefs.getString("guest_code", null)
                ) {
                    continueOffline()
                    return@addOnFailureListener
                }

                val message = when (error) {

                    is FirebaseFunctionsException -> {
                        when (error.code) {

                            FirebaseFunctionsException.Code.INVALID_ARGUMENT ->
                                "بيانات الرمز غير صحيحة"

                            FirebaseFunctionsException.Code.PERMISSION_DENIED ->
                                "هذا الرمز غير مسموح باستخدامه"

                            FirebaseFunctionsException.Code.NOT_FOUND ->
                                "رمز الدخول أو الدالة غير موجودة"

                            FirebaseFunctionsException.Code.UNAUTHENTICATED ->
                                "تعذر التحقق من جلسة الدخول"

                            FirebaseFunctionsException.Code.RESOURCE_EXHAUSTED ->
                                "تم تجاوز عدد المحاولات المسموح"

                            FirebaseFunctionsException.Code.UNAVAILABLE ->
                                "خدمة Firebase غير متاحة حالياً"

                            else ->
                                error.message ?: "تعذر التحقق من الرمز"
                        }
                    }

                    else ->
                        error.localizedMessage ?: "حدث خطأ أثناء التفعيل"
                }

                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }
    }

    private fun verifySavedGuestCode() {

        val savedCode = accessPrefs.getString("guest_code", null)

        if (savedCode.isNullOrBlank()) {
            showGuestCodeDialog()
            return
        }

        if (!appStatusChecked) {
            continueOffline()
            return
        }

        verifyGuestCode(savedCode)
    }

    private fun showSavedCodeRetryScreen() {

        root.removeAllViews()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }

        container.addView(
            makeText("تعذر التحقق من رمز الدخول", 20f, Color.WHITE, true),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(70)
            )
        )

        container.addView(
            makeButton("إعادة المحاولة") {
                verifySavedGuestCode()
            },
            buttonParams(52, 20)
        )

        container.addView(
            makeButton("إدخال رمز آخر") {
                showGuestCodeDialog()
            },
            buttonParams(52, 12)
        )

        root.addView(
            container,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        setContentView(root)
    }

    // =====================================================
    // OPEN BROWSER
    // =====================================================

    private fun openBrowser() {

        if (!appStatusChecked) {
            checkAppStatus()
            return
        }

        val savedCode = accessPrefs.getString("guest_code", null)

        if (savedCode.isNullOrBlank()) {
            showEntryScreen()
            return
        }

        buildInterface()

        if (tabs.isEmpty()) {
            restoreTabs()
        }

        if (tabs.isEmpty()) {
            addTab()
        }

        updateCounter()
    }

    // =====================================================
    // SAVE / RESTORE TABS
    // =====================================================

    private fun saveTabs() {

        if (restoringTabs) return

        try {
            val jsonArray = JSONArray()

            tabs.forEach { tab ->
                val item = JSONObject()
                item.put("url", tab.url)
                item.put("title", tab.title)
                jsonArray.put(item)
            }

            tabsPrefs.edit()
                .putString(TABS_KEY, jsonArray.toString())
                .putInt(CURRENT_TAB_KEY, selectedTabIndex)
                .apply()

        } catch (e: Exception) {
            Log.e("NOVA_BROWSER", "Save tabs error", e)
        }
    }

    private fun restoreTabs() {

        if (tabs.isNotEmpty()) return

        restoringTabs = true

        try {
            val saved = tabsPrefs.getString(TABS_KEY, null)
            val savedIndex = tabsPrefs.getInt(CURRENT_TAB_KEY, 0)

            if (!saved.isNullOrBlank()) {

                val array = JSONArray(saved)

                for (i in 0 until array.length()) {

                    val item = array.optJSONObject(i) ?: continue

                    val url = item.optString("url", "")
                    val title = item.optString("title", "صفحة جديدة")

                    createTab(url, title)
                }
            }

            if (tabs.isEmpty()) {
                createTab()
            }

            selectedTabIndex = savedIndex.coerceIn(0, tabs.lastIndex)

        } catch (e: Exception) {

            Log.e("NOVA_BROWSER", "Restore tabs error", e)

            if (tabs.isEmpty()) createTab()

            selectedTabIndex = 0

        } finally {
            restoringTabs = false
        }

        selectTab(selectedTabIndex)
    }

    // =====================================================
    // BUILD BROWSER INTERFACE
    // =====================================================

    private fun buildInterface() {

        root.removeAllViews()
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.rgb(18, 20, 27))

        val addressBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setBackgroundColor(Color.rgb(29, 32, 42))
        }

        val homeButton = makeButton("⌂") {
            loadHomePage()
        }

        homeButton.layoutParams = LinearLayout.LayoutParams(dp(42), dp(44))

        address = EditText(this).apply {

            hint = "ابحث أو أدخل عنوان الموقع"
            setSingleLine(true)
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            setPadding(dp(12), 0, dp(12), 0)

            setBackground(
                rounded(Color.rgb(45, 49, 61), radius = 12)
            )

            imeOptions = EditorInfo.IME_ACTION_GO

            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO) {
                    openAddress()
                    true
                } else {
                    false
                }
            }
        }

        address.layoutParams = LinearLayout.LayoutParams(
            0,
            dp(44),
            1f
        ).apply {
            marginStart = dp(7)
            marginEnd = dp(7)
        }

        val goButton = makeButton("اذهب") {
            openAddress()
        }

        goButton.layoutParams = LinearLayout.LayoutParams(dp(55), dp(44))

        addressBar.addView(homeButton)
        addressBar.addView(address)
        addressBar.addView(goButton)

        root.addView(
            addressBar,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(58)
            )
        )

        tabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(5), dp(4), dp(5), dp(4))
            setBackgroundColor(Color.rgb(23, 25, 33))
        }

        root.addView(
            tabBar,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(45)
            )
        )

        browserArea = FrameLayout(this).apply {
            setBackgroundColor(Color.WHITE)
        }

        root.addView(
            browserArea,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(5), dp(5), dp(5), dp(5))
            setBackgroundColor(Color.rgb(29, 32, 42))
        }

        val backButton = makeButton("‹") {
            currentWebView?.let {
                if (it.canGoBack()) it.goBack()
            }
        }

        val forwardButton = makeButton("›") {
            currentWebView?.let {
                if (it.canGoForward()) it.goForward()
            }
        }

        val refreshButton = makeButton("⟳") {
            currentWebView?.reload()
        }

        val tabsButton = makeButton("التبويبات") {
            showTabs()
        }

        val menuButton = makeButton("القائمة") {
            showMenu()
        }

        listOf(
            backButton,
            forwardButton,
            refreshButton,
            tabsButton,
            menuButton
        ).forEach { button ->
            bottomBar.addView(
                button,
                LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                    marginStart = dp(2)
                    marginEnd = dp(2)
                }
            )
        }

        root.addView(
            bottomBar,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(58)
            )
        )

        if (tabs.isNotEmpty()) {
            selectTab(selectedTabIndex.coerceIn(0, tabs.lastIndex))
        }

        setContentView(root)
    }

    // =====================================================
    // CREATE TAB
    // =====================================================

    private fun createTab(
        url: String = "",
        title: String = "صفحة جديدة"
    ) {

        val webView = WebView(this)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadsImagesAutomatically = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            allowFileAccess = false
            allowContentAccess = true
        }

        webView.setBackgroundColor(Color.WHITE)

        val tab = BrowserTab(
            id = nextId++,
            webView = webView,
            url = url,
            title = title
        )

        webView.webViewClient = object : WebViewClient() {

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {

                val target = request?.url?.toString() ?: return false

                return when {
                    target.startsWith("http://") ||
                    target.startsWith("https://") -> false

                    else -> true
                }
            }

            override fun onPageStarted(
                view: WebView?,
                url: String?,
                favicon: android.graphics.Bitmap?
            ) {
                super.onPageStarted(view, url, favicon)

                if (currentTab?.id == tab.id && ::address.isInitialized) {
                    address.setText(url ?: "")
                }
            }

            override fun onPageFinished(
                view: WebView?,
                url: String?
            ) {

                super.onPageFinished(view, url)

                tab.url = url ?: tab.url

                tab.title = view?.title?.takeIf {
                    it.isNotBlank()
                } ?: tab.title

                updateTabLabel(tab)

                if (currentTab?.id == tab.id && ::address.isInitialized) {
                    address.setText(tab.url)
                }

                if (!url.isNullOrBlank()) {
                    addToHistory(url, tab.title)
                }

                saveTabs()
            }
        }

        webView.webChromeClient = WebChromeClient()

        tabs.add(tab)

        val tabView = TextView(this).apply {

            text = tab.title
            textSize = 12f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(5), dp(10), dp(5))

            setBackground(
                rounded(Color.rgb(45, 49, 61), radius = 8)
            )

            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END

            setOnClickListener {
                val index = tabs.indexOfFirst { it.id == tab.id }
                if (index >= 0) selectTab(index)
            }

            setOnLongClickListener {
                val index = tabs.indexOfFirst { it.id == tab.id }
                if (index >= 0) closeTab(index)
                true
            }
        }

        tabViews.add(tabView)

        if (::tabBar.isInitialized) {
            tabBar.addView(
                tabView,
                LinearLayout.LayoutParams(dp(125), dp(35)).apply {
                    marginStart = dp(3)
                    marginEnd = dp(3)
                }
            )
        }

        if (url.isNotBlank()) {
            webView.loadUrl(url)
        }

        updateCounter()
    }

    // =====================================================
    // SELECT TAB
    // =====================================================

    private fun selectTab(index: Int) {

        if (index !in tabs.indices) return
        if (!::browserArea.isInitialized) return

        selectedTabIndex = index
        currentTab = tabs[index]

        browserArea.removeAllViews()

        val selectedWebView = currentTab?.webView ?: return

        (selectedWebView.parent as? ViewGroup)?.removeView(selectedWebView)

        browserArea.addView(
            selectedWebView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        if (::address.isInitialized) {
            address.setText(currentTab?.url ?: "")
        }

        tabViews.forEachIndexed { i, view ->
            view.setBackground(
                rounded(
                    if (i == index) {
                        Color.rgb(40, 110, 190)
                    } else {
                        Color.rgb(45, 49, 61)
                    },
                    radius = 8
                )
            )
        }

        updateCounter()
        saveTabs()
    }

    // =====================================================
    // CLOSE TAB
    // =====================================================

    private fun closeTab(index: Int) {

        if (index !in tabs.indices) return

        val removedTab = tabs.removeAt(index)

        try {
            automationJobs.remove(removedTab.id)?.let {
                automationHandler.removeCallbacks(it)
            }

            automationWaitingList.remove(removedTab.id)

            (removedTab.webView.parent as? ViewGroup)?.removeView(
                removedTab.webView
            )

            removedTab.webView.stopLoading()
            removedTab.webView.loadUrl("about:blank")
            removedTab.webView.clearHistory()
            removedTab.webView.destroy()

        } catch (e: Exception) {
            Log.e("NOVA_BROWSER", "Close tab error", e)
        }

        if (index < tabViews.size) {
            tabBar.removeView(tabViews[index])
            tabViews.removeAt(index)
        }

        if (tabs.isEmpty()) {
            currentTab = null
            selectedTabIndex = 0
            createTab()
            selectTab(0)
            return
        }

        selectedTabIndex = when {
            index < selectedTabIndex -> selectedTabIndex - 1
            index == selectedTabIndex -> index.coerceAtMost(tabs.lastIndex)
            else -> selectedTabIndex
        }

        selectTab(selectedTabIndex)
        updateCounter()
        saveTabs()
    }

    // =====================================================
    // ADD TAB
    // =====================================================

    private fun addTab(
        url: String = "",
        title: String = "صفحة جديدة"
    ) {
        createTab(url, title)
        selectTab(tabs.lastIndex)
        updateCounter()
        saveTabs()
    }

    // =====================================================
    // UPDATE TAB LABEL
    // =====================================================

    private fun updateTabLabel(tab: BrowserTab) {

        val index = tabs.indexOfFirst { it.id == tab.id }

        if (index !in tabViews.indices) return

        tabViews[index].text = tab.title.ifBlank { "صفحة جديدة" }
    }

    private fun updateCounter() {

        if (!::tabBar.isInitialized) return

        tabViews.forEachIndexed { index, view ->
            view.alpha = if (index == selectedTabIndex) 1f else 0.7f
        }
    }

    // =====================================================
    // ADDRESS / SEARCH
    // =====================================================

    private fun openAddress() {

        val query = address.text.toString().trim()

        if (query.isBlank()) return

        val target = when {

            query.startsWith("https://") ||
            query.startsWith("http://") -> query

            query.contains(".") &&
            !query.contains(" ") -> "https://$query"

            else ->
                "https://www.google.com/search?q=" + Uri.encode(query)
        }

        currentWebView?.loadUrl(target) ?: addTab(target)
    }

    // =====================================================
    // HOME PAGE
    // =====================================================

    private fun loadHomePage() {

        currentWebView?.loadDataWithBaseURL(
            "https://www.google.com/",
            homePageHtml(),
            "text/html",
            "UTF-8",
            null
        ) ?: addTab()
    }

    private fun homePageHtml(): String {

        return """
            <!DOCTYPE html>
            <html>
            <head>
                <meta name="viewport"
                      content="width=device-width, initial-scale=1.0">
                <meta charset="UTF-8">
                <style>
                    body {
                        margin: 0;
                        padding: 35px 20px;
                        background: #12141b;
                        color: white;
                        font-family: Arial, sans-serif;
                        text-align: center;
                    }
                    h1 {
                        margin-top: 65px;
                        font-size: 34px;
                        color: #42a5f5;
                    }
                    p {
                        color: #bbbbbb;
                        font-size: 15px;
                    }
                    .search {
                        margin-top: 35px;
                        padding: 15px;
                        background: #252936;
                        border-radius: 14px;
                        color: #dddddd;
                    }
                </style>
            </head>
            <body>
                <h1>NOVA BROWSER</h1>
                <p>مرحباً بك في متصفح NOVA</p>
                <div class="search">
                    اكتب عنوان الموقع في شريط البحث بالأعلى
                </div>
            </body>
            </html>
        """.trimIndent()
    }

    // =====================================================
    // BROWSING HISTORY
    // =====================================================

    private fun addToHistory(url: String, title: String) {

        if (
            url.isBlank() ||
            url == "about:blank" ||
            url.startsWith("data:")
        ) return

        try {
            val historyPrefs = getSharedPreferences(
                "nova_browser_history",
                MODE_PRIVATE
            )

            val oldHistory = historyPrefs.getString("history", "[]") ?: "[]"
            val array = JSONArray(oldHistory)

            val item = JSONObject().apply {
                put("url", url)
                put("title", title)
                put("time", System.currentTimeMillis())
            }

            val updated = JSONArray()
            updated.put(item)

            for (i in 0 until array.length()) {
                val oldItem = array.optJSONObject(i) ?: continue

                if (oldItem.optString("url") != url) {
                    updated.put(oldItem)
                }

                if (updated.length() >= 100) break
            }

            historyPrefs.edit()
                .putString("history", updated.toString())
                .apply()

        } catch (e: Exception) {
            Log.e("NOVA_BROWSER", "History error", e)
        }
    }

    private fun showHistory() {

        val historyPrefs = getSharedPreferences(
            "nova_browser_history",
            MODE_PRIVATE
        )

        val saved = historyPrefs.getString("history", "[]")

        val array = try {
            JSONArray(saved)
        } catch (e: Exception) {
            JSONArray()
        }

        if (array.length() == 0) {
            AlertDialog.Builder(this)
                .setTitle("سجل التصفح")
                .setMessage("لا توجد مواقع في السجل حتى الآن")
                .setPositiveButton("إغلاق", null)
                .show()
            return
        }

        val entries = ArrayList<String>()
        val urls = ArrayList<String>()

        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue

            val title = item.optString("title", "موقع")
            val url = item.optString("url", "")

            entries.add("$title\n$url")
            urls.add(url)
        }

        AlertDialog.Builder(this)
            .setTitle("سجل التصفح")
            .setItems(entries.toTypedArray()) { _, which ->
                if (which in urls.indices) {
                    currentWebView?.loadUrl(urls[which]) ?: addTab(urls[which])
                }
            }
            .setNeutralButton("مسح السجل") { _, _ ->
                AlertDialog.Builder(this)
                    .setTitle("مسح السجل")
                    .setMessage("هل تريد حذف سجل التصفح بالكامل؟")
                    .setPositiveButton("مسح") { _, _ ->
                        historyPrefs.edit().remove("history").apply()

                        Toast.makeText(
                            this,
                            "تم مسح السجل",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .setNegativeButton("إلغاء", null)
                    .show()
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    // =====================================================
    // APPS / WEBSITES
    // =====================================================

    private val AUTOMATION_URL = "https://fcms.cbl.gov.ly/"
    private val AUTOMATION_COMPANY = "علو الشواهق"

    private fun showApps() {

        val apps = arrayOf(
            "Google",
            "YouTube",
            "Facebook",
            "FCMS"
        )

        val urls = arrayOf(
            "https://www.google.com",
            "https://www.youtube.com",
            "https://www.facebook.com",
            AUTOMATION_URL
        )

        AlertDialog.Builder(this)
            .setTitle("التطبيقات والمواقع")
            .setItems(apps) { _, which ->
                if (which in urls.indices) {
                    currentWebView?.loadUrl(urls[which]) ?: addTab(urls[which])
                }
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    // =====================================================
    // MAIN MENU
    // =====================================================

    private fun showMenu() {

        val options = arrayOf(
            "تبويب جديد",
            "الصفحة الرئيسية",
            "سجل التصفح",
            "التطبيقات والمواقع",
            "تحديث الصفحة",
            "إدارة التبويبات",
            "أتمتة FCMS",
            "إيقاف الأتمتة"
        )

        AlertDialog.Builder(this)
            .setTitle("NOVA BROWSER")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> addTab()
                    1 -> loadHomePage()
                    2 -> showHistory()
                    3 -> showApps()
                    4 -> currentWebView?.reload()
                    5 -> showTabs()
                    6 -> startAutomation()
                    7 -> stopAllAutomation()
                }
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    // =====================================================
    // TAB MANAGEMENT
    // =====================================================

    private fun showTabs() {

        if (tabs.isEmpty()) {
            addTab()
            return
        }

        val labels = tabs.mapIndexed { index, tab ->
            val selected = if (index == selectedTabIndex) " ✓" else ""
            "${tab.title.ifBlank { "صفحة جديدة" }}$selected"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("التبويبات المفتوحة (${tabs.size})")
            .setItems(labels) { _, which ->
                selectTab(which)
            }
            .setPositiveButton("تبويب جديد") { _, _ ->
                addTab()
            }
            .setNeutralButton("إغلاق تبويب حالي") { _, _ ->
                closeTab(selectedTabIndex)
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    // =====================================================
    // FCMS AUTOMATION
    // =====================================================

    private val automationHandler = Handler(Looper.getMainLooper())

    private val automationJobs = mutableMapOf<Int, Runnable>()
    private val automationWaitingList = mutableSetOf<Int>()

    private val AUTOMATION_INTERVAL = 1000L
    private val WAITING_LIST_INTERVAL = 500L

    private fun startAutomation() {

        val webView = currentWebView

        if (webView == null) {
            addTab(AUTOMATION_URL)
            return
        }

        if (automationRunning) {
            Toast.makeText(
                this,
                "الأتمتة تعمل بالفعل",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        automationRunning = true

        webView.loadUrl(AUTOMATION_URL)

        Toast.makeText(
            this,
            "تم فتح FCMS. أكمل الخطوات يدوياً داخل الموقع",
            Toast.LENGTH_LONG
        ).show()

        val tabId = currentTab?.id ?: return

        val job = object : Runnable {

            override fun run() {

                if (!automationRunning || isFinishing || isDestroyed) return

                if (tabs.none { it.id == tabId }) {
                    automationJobs.remove(tabId)
                    return
                }

                runAutomationStep(tabId)

                if (automationRunning && !isFinishing && !isDestroyed) {
                    val interval = if (
                        automationWaitingList.contains(tabId)
                    ) {
                        WAITING_LIST_INTERVAL
                    } else {
                        AUTOMATION_INTERVAL
                    }

                    automationHandler.postDelayed(this, interval)
                }
            }
        }

        automationJobs[tabId] = job
        automationHandler.postDelayed(job, AUTOMATION_INTERVAL)
    }

    private fun isWaitingListMessage(text: String): Boolean {

        val normalized = text
            .lowercase()
            .replace("ـ", "")
            .replace("\n", " ")
            .replace(Regex("\\s+"), " ")

        return normalized.contains("أنت الآن مسجل في قائمة الانتظار") ||
            normalized.contains("انت الان مسجل في قائمة الانتظار") ||
            normalized.contains("مسجل في قائمة الانتظار") ||
            normalized.contains("تم تسجيلك في قائمة الانتظار") ||
            normalized.contains("قائمة الانتظار") ||
            normalized.contains("waiting list") ||
            normalized.contains("you are now on the waiting list")
    }

    // =====================================================
    // FIXED AUTOMATION STEP
    // =====================================================

    private fun runAutomationStep(tabId: Int) {

        // فحص حالة Activity بدلاً من WebView.isDestroyed
        if (isFinishing || isDestroyed) return

        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        val webView = tab.webView

        webView.evaluateJavascript(
            """
            (function() {
                return JSON.stringify({
                    url: window.location.href,
                    title: document.title,
                    text: (document.body ? document.body.innerText : '').substring(0, 5000)
                });
            })();
            """.trimIndent()
        ) { result ->

            if (
                !automationRunning ||
                isFinishing ||
                isDestroyed ||
                tabs.none { it.id == tabId }
            ) return@evaluateJavascript

            try {

                val decoded = JSONTokener(result).nextValue() as? String
                    ?: return@evaluateJavascript

                val page = JSONObject(decoded)

                val url = page.optString("url")
                val title = page.optString("title")
                val text = page.optString("text")

                val pageContent = "$title $text".lowercase()

                // مراقبة قائمة الانتظار فقط
                if (isWaitingListMessage(pageContent)) {

                    val wasAlreadyWaiting =
                        automationWaitingList.contains(tabId)

                    automationWaitingList.add(tabId)

                    if (!wasAlreadyWaiting) {
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed) {
                                Toast.makeText(
                                    this,
                                    "تم رصد قائمة الانتظار. المراقبة مستمرة دون أي نقر أو تحديث.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }

                    tab.url = url
                    tab.title = title.ifBlank { tab.title }
                    updateTabLabel(tab)
                    saveTabs()

                    return@evaluateJavascript
                }

                // إذا اختفت رسالة قائمة الانتظار نوقف المراقبة
                if (automationWaitingList.contains(tabId)) {

                    automationWaitingList.remove(tabId)
                    stopAllAutomation(false)

                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            AlertDialog.Builder(this)
                                .setTitle("تغيّرت حالة صفحة FCMS")
                                .setMessage(
                                    "لم تعد رسالة قائمة الانتظار ظاهرة. " +
                                        "أوقفت المراقبة الآلية. راجع الصفحة وأكمل الخطوات بنفسك."
                                )
                                .setPositiveButton("حسناً", null)
                                .show()
                        }
                    }

                    return@evaluateJavascript
                }

                // التوقف عند طلب تحقق أو تأكيد يدوي
                val verificationRequired =
                    pageContent.contains("captcha") ||
                    pageContent.contains("تحقق") ||
                    pageContent.contains("رمز التحقق") ||
                    pageContent.contains("confirmation") ||
                    pageContent.contains("confirm") ||
                    pageContent.contains("تأكيد")

                if (verificationRequired) {

                    stopAllAutomation(false)

                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            AlertDialog.Builder(this)
                                .setTitle("يلزم تدخل يدوي")
                                .setMessage(
                                    "الموقع يتطلب تحققاً أو تأكيداً. " +
                                        "أوقفت المراقبة الآلية، ويمكنك متابعة الخطوات بنفسك."
                                )
                                .setPositiveButton("حسناً", null)
                                .show()
                        }
                    }

                    return@evaluateJavascript
                }

                tab.url = url
                tab.title = title.ifBlank { tab.title }

                updateTabLabel(tab)
                saveTabs()

            } catch (e: Exception) {
                Log.e("NOVA_BROWSER", "Automation read error", e)
            }
        }
    }

    private fun stopAllAutomation(showMessage: Boolean = true) {

        automationRunning = false

        automationJobs.values.forEach {
            automationHandler.removeCallbacks(it)
        }

        automationJobs.clear()
        automationWaitingList.clear()

        if (showMessage && !isFinishing && !isDestroyed) {
            Toast.makeText(
                this,
                "تم إيقاف الأتمتة",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // =====================================================
    // ACTIVITY LIFECYCLE
    // =====================================================

    override fun onPause() {
        saveTabs()
        currentWebView?.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()

        if (appStatusChecked && !maintenanceMode) {
            currentWebView?.onResume()
        }
    }

    override fun onStop() {
        currentWebView?.onPause()
        super.onStop()
    }

    override fun onDestroy() {

        stopAllAutomation(false)
        automationHandler.removeCallbacksAndMessages(null)

        tabs.forEach { tab ->
            try {
                (tab.webView.parent as? ViewGroup)?.removeView(tab.webView)
                tab.webView.stopLoading()
                tab.webView.destroy()
            } catch (e: Exception) {
                Log.e("NOVA_BROWSER", "Destroy WebView error", e)
            }
        }

        tabs.clear()
        tabViews.clear()

        super.onDestroy()
    }

    // =====================================================
    // BACK BUTTON
    // =====================================================

    @Suppress("DEPRECATION")
    override fun onBackPressed() {

        val webView = currentWebView

        when {
            webView?.canGoBack() == true -> webView.goBack()
            tabs.size > 1 -> closeTab(selectedTabIndex)
            else -> super.onBackPressed()
        }
    }
}
