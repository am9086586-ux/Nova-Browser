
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
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.FieldValue

import org.json.JSONArray
import org.json.JSONObject

class MainActivity : Activity() {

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

    private val firestore by lazy {
        FirebaseFirestore.getInstance()
    }

    // =====================================================
    // APP START
    // =====================================================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val savedCode = accessPrefs.getString("access_code", null)

        if (!savedCode.isNullOrBlank()) {
            verifySavedGuestCode(savedCode)
        } else {
            showEntryScreen()
        }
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

            if (bold) {
                setTypeface(null, Typeface.BOLD)
            }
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
    // NOVA ENTRY SCREEN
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
            LinearLayout.LayoutParams(dp(125), dp(125)).apply {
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
            makeText(
                "مرحباً بك في تجربة NOVA",
                14f,
                Color.LTGRAY
            ),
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
    // GUEST CODE DIALOG
    // =====================================================

    private fun showGuestCodeDialog() {

        val codeInput = EditText(this).apply {
            hint = "NOVA-XXXXXXXXXX"
            textSize = 16f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            setSingleLine(true)

            inputType =
                InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS

            setPadding(
                dp(14),
                dp(12),
                dp(14),
                dp(12)
            )

            background = rounded(
                panelColor,
                purple,
                14,
                1
            )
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

            val continueButton = dialog.getButton(
                AlertDialog.BUTTON_POSITIVE
            )

            continueButton.setOnClickListener {

                val code = codeInput.text
                    .toString()
                    .trim()
                    .uppercase()

                if (code.isBlank()) {
                    codeInput.error = "أدخل رمز الدخول"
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

    // =====================================================
    // SAVE DEVICE AND LAST LOGIN
    // =====================================================

    private fun recordDeviceLogin(
        code: String,
        personName: String
    ) {
        val user = firebaseAuth.currentUser ?: return

        val deviceName =
            "${Build.MANUFACTURER} ${Build.MODEL}".take(100)

        val deviceData = hashMapOf(
            "code" to code,
            "personName" to personName,
            "deviceName" to deviceName,
            "lastLoginAt" to FieldValue.serverTimestamp()
        )

        firestore.collection("devices")
            .document(user.uid)
            .set(deviceData)
            .addOnFailureListener { error ->
                Log.e(
                    "NOVA_DEVICE",
                    "Failed to save login: ${error.message}"
                )
            }
    }

    // =====================================================
    // FIREBASE FIRST LOGIN VERIFICATION
    // =====================================================

    private fun verifyGuestCode(
        code: String,
        result: (Boolean, String) -> Unit
    ) {

        fun checkCode() {

            firestore.collection("access_codes")
                .document(code)
                .get(Source.SERVER)
                .addOnSuccessListener { document ->

                    val isActive =
                        document.getBoolean("active") == true

                    if (document.exists() && isActive) {

                        val personName =
                            document.getString("personName")
                                ?: "ضيف NOVA"

                        Toast.makeText(
                            this,
                            "مرحباً $personName",
                            Toast.LENGTH_LONG
                        ).show()

                        recordDeviceLogin(code, personName)

                        result(true, "تم التحقق")

                    } else {
                        result(
                            false,
                            "الرمز غير صحيح أو تم تعطيله"
                        )
                    }
                }
                .addOnFailureListener {
                    result(
                        false,
                        "تعذر التحقق من الرمز. تحقق من الإنترنت."
                    )
                }
        }

        if (firebaseAuth.currentUser != null) {
            checkCode()
        } else {
            firebaseAuth.signInAnonymously()
                .addOnSuccessListener {
                    checkCode()
                }
                .addOnFailureListener {
                    result(
                        false,
                        "تعذر تسجيل الدخول. تحقق من الإنترنت وإعدادات Firebase."
                    )
                }
        }
    }

    // =====================================================
    // VERIFY SAVED CODE WHEN APP STARTS
    // =====================================================

    private fun verifySavedGuestCode(code: String) {

        fun checkCode() {

            firestore.collection("access_codes")
                .document(code)
                .get(Source.SERVER)
                .addOnSuccessListener { document ->

                    val isActive =
                        document.getBoolean("active") == true

                    if (document.exists() && isActive) {

                        val personName =
                            document.getString("personName")
                                ?: "ضيف NOVA"

                        recordDeviceLogin(code, personName)

                        openBrowser()

                    } else {

                        accessPrefs.edit()
                            .remove("access_code")
                            .apply()

                        showEntryScreen()

                        Toast.makeText(
                            this,
                            "الرمز محذوف أو معطل، أدخل رمزاً جديداً",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
                .addOnFailureListener {
                    showSavedCodeRetryScreen(code)
                }
        }

        if (firebaseAuth.currentUser != null) {
            checkCode()
        } else {
            firebaseAuth.signInAnonymously()
                .addOnSuccessListener {
                    checkCode()
                }
                .addOnFailureListener {
                    showSavedCodeRetryScreen(code)
                }
        }
    }

    // =====================================================
    // RETRY SCREEN
    // =====================================================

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
            LinearLayout.LayoutParams(dp(95), dp(95)).apply {
                bottomMargin = dp(20)
            }
        )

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
        buildInterface()
        restoreTabs()
    }

    // =====================================================
    // SAVE AND RESTORE TABS
    // =====================================================

    private fun saveTabs() {

        if (restoringTabs) return

        try {
            val array = JSONArray()

            tabs.forEach { tab ->

                val url = tab.webView.url ?: ""

                val item = JSONObject().apply {
                    put(
                        "url",
                        if (url.startsWith("https://nova.local")) "" else url
                    )
                    put("title", tab.title)
                }

                array.put(item)
            }

            val selectedIndex = tabs.indexOf(currentTab)
                .coerceAtLeast(0)

            tabsPrefs.edit()
                .putString(TABS_KEY, array.toString())
                .putInt(CURRENT_TAB_KEY, selectedIndex)
                .apply()

        } catch (error: Exception) {
            Log.e("NOVA_TABS", "Failed to save tabs", error)
        }
    }

    private fun restoreTabs() {

        val saved = tabsPrefs.getString(TABS_KEY, null)

        if (saved.isNullOrBlank()) {
            addTab()
            return
        }

        restoringTabs = true

        try {
            val array = JSONArray(saved)

            if (array.length() == 0) {
                restoringTabs = false
                addTab()
                return
            }

            for (i in 0 until array.length()) {

                val item = array.optJSONObject(i) ?: continue

                val url = item.optString("url", "")
                val title = item.optString("title", "صفحة جديدة")

                createTab(
                    initialUrl = url,
                    initialTitle = title,
                    selectAfterCreate = false
                )
            }

            if (tabs.isEmpty()) {
                restoringTabs = false
                addTab()
                return
            }

            val savedIndex = tabsPrefs.getInt(CURRENT_TAB_KEY, 0)
            val selectedIndex = savedIndex.coerceIn(0, tabs.lastIndex)

            restoringTabs = false
            selectTab(tabs[selectedIndex])

            Toast.makeText(
                this,
                "تم استرجاع ${tabs.size} تبويب",
                Toast.LENGTH_SHORT
            ).show()

            saveTabs()

        } catch (error: Exception) {

            Log.e("NOVA_TABS", "Failed to restore tabs", error)

            restoringTabs = false

            tabs.forEach {
                it.webView.stopLoading()
                it.webView.destroy()
            }

            tabs.clear()
            tabBar.removeAllViews()
            browserArea.removeAllViews()

            addTab()
        }
    }

    // =====================================================
    // ORIGINAL BROWSER INTERFACE
    // =====================================================

    private fun buildInterface() {

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(backgroundColor)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(8))
        }

        val logo = makeText("Ⓝ", 31f, purple, true)

        logo.isClickable = true
        logo.isFocusable = true

        logo.setOnClickListener {
            startActivity(
                Intent(
                    this@MainActivity,
                    AdminActivity::class.java
                )
            )
        }

        header.addView(
            logo,
            LinearLayout.LayoutParams(dp(48), dp(48))
        )

        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        brand.addView(
            makeText("NOVA BROWSER", 18f, Color.WHITE, true)
        )

        brand.addView(
            makeText("متصفح سريع وآمن", 11f, purple)
        )

        header.addView(
            brand,
            LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        )

        val appsButton = makeButton("▦") {
            showApps()
        }

        header.addView(
            appsButton,
            LinearLayout.LayoutParams(dp(48), dp(46))
        )

        val tabsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(5), dp(8), dp(5))
        }

        val addTabButton = makeButton("+") {
            addTab()
        }

        tabsRow.addView(
            addTabButton,
            LinearLayout.LayoutParams(dp(48), dp(44))
        )

        tabBar = tabsRow

        val tabScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabsRow)
        }

        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(7), dp(12), dp(7))
        }

        val infoButton = makeButton("ⓘ") {
            AlertDialog.Builder(this@MainActivity)
                .setTitle("NOVA BROWSER")
                .setMessage(
                    "متصفح NOVA يعمل بمحرك Android WebView."
                )
                .setPositiveButton("حسناً", null)
                .show()
        }

        address = EditText(this).apply {
            hint = "ابحث أو اكتب عنواناً"
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            setSingleLine(true)

            inputType =
                InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_VARIATION_URI

            imeOptions = EditorInfo.IME_ACTION_GO
            setPadding(dp(12), 0, dp(12), 0)

            background = rounded(
                Color.rgb(15, 11, 24),
                purple,
                22,
                2
            )

            setOnEditorActionListener { _, actionId, _ ->
                if (
                    actionId == EditorInfo.IME_ACTION_GO ||
                    actionId == EditorInfo.IME_ACTION_DONE
                ) {
                    openAddress()
                    true
                } else {
                    false
                }
            }
        }

        val searchButton = makeButton("⌕") {
            openAddress()
        }

        searchRow.addView(
            infoButton,
            LinearLayout.LayoutParams(dp(45), dp(48))
        )

        searchRow.addView(
            address,
            LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                setMargins(dp(7), 0, dp(7), 0)
            }
        )

        searchRow.addView(
            searchButton,
            LinearLayout.LayoutParams(dp(48), dp(48))
        )

        browserArea = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            clipChildren = true
        }

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = rounded(
                Color.rgb(13, 9, 22),
                purple,
                30,
                2
            )
            setPadding(dp(5), dp(5), dp(5), dp(5))
        }

        val menuButton = makeButton("⋮") {
            showMenu(root)
        }

        tabCounter = makeText("1", 15f, purple, true)

        tabCounter.background = rounded(
            panelColor,
            purple,
            20,
            1
        )

        tabCounter.setPadding(
            dp(12), dp(10), dp(12), dp(10)
        )

        tabCounter.setOnClickListener {
            showTabs()
        }

        val homeButton = makeButton("⌂") {
            loadHomePage()
        }

        val backButton = makeButton("‹") {
            currentTab?.webView?.let {
                if (it.canGoBack()) it.goBack()
            }
        }

        val forwardButton = makeButton("›") {
            currentTab?.webView?.let {
                if (it.canGoForward()) it.goForward()
            }
        }

        val refreshButton = makeButton("↻") {
            currentTab?.webView?.reload()
        }

        listOf(
            menuButton,
            tabCounter,
            homeButton,
            backButton,
            forwardButton,
            refreshButton
        ).forEach { button ->
            bottom.addView(
                button,
                LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                    setMargins(dp(2), 0, dp(2), 0)
                }
            )
        }

        root.addView(header)

        root.addView(
            tabScroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(55)
            )
        )

        root.addView(searchRow)

        root.addView(
            browserArea,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        root.addView(
            bottom,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(60)
            ).apply {
                setMargins(dp(10), dp(5), dp(10), dp(9))
            }
        )

        setContentView(root)
    }

    // =====================================================
    // TABS
    // =====================================================

    private fun addTab() {
        createTab(
            initialUrl = "",
            initialTitle = "صفحة جديدة",
            selectAfterCreate = true
        )
    }

    private fun createTab(
        initialUrl: String,
        initialTitle: String,
        selectAfterCreate: Boolean
    ) {

        val id = nextId++
        val webView = WebView(this)

        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.allowFileAccess = false
        webView.settings.allowContentAccess = false
        webView.settings.setSupportZoom(true)
        webView.settings.builtInZoomControls = true
        webView.settings.displayZoomControls = false

        webView.visibility = View.GONE

        val tab = BrowserTab(
            id = id,
            webView = webView,
            title = initialTitle
        )

        tabs.add(tab)

        webView.webViewClient = object : WebViewClient() {

            override fun onPageFinished(
                view: WebView?,
                url: String?
            ) {
                if (view == null || url == null) return

                if (view == currentTab?.webView) {

                    if (!url.startsWith("https://nova.local")) {
                        address.setText(url)

                        val pageTitle =
                            view.title?.takeIf { it.isNotBlank() }
                                ?: Uri.parse(url).host
                                ?: "موقع"

                        tab.title = pageTitle
                        addToHistory(pageTitle, url)

                    } else {
                        address.setText("")
                        tab.title = "الرئيسية"
                    }
                } else {
                    val pageTitle =
                        view.title?.takeIf { it.isNotBlank() }

                    if (pageTitle != null) {
                        tab.title = pageTitle
                    }
                }

                updateTabLabel(tab)
                saveTabs()
            }
        }

        webView.webChromeClient = object : WebChromeClient() {

            override fun onReceivedTitle(
                view: WebView?,
                title: String?
            ) {
                val safeTitle =
                    title?.takeIf { it.isNotBlank() }

                if (safeTitle != null) {
                    tab.title = safeTitle
                    updateTabLabel(tab)
                    saveTabs()
                }
            }
        }

        addTabView(tab)

        // إضافة WebView مرة واحدة فقط
        browserArea.addView(
            webView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        if (selectAfterCreate) {
            selectTab(tab)
        }

        if (initialUrl.isBlank()) {
            loadHomePage(tab)
        } else {
            webView.loadUrl(initialUrl)
        }

        updateCounter()
        enableSwipe(webView)

        if (!restoringTabs) {
            saveTabs()
        }
    }

    private fun addTabView(tab: BrowserTab) {

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = rounded(panelColor, purple, 22, 1)
            setPadding(dp(7), 0, dp(7), 0)
            tag = tab.id
        }

        val title = makeText(
            "🌐 ${tab.title.take(13)}",
            12f,
            Color.WHITE,
            true
        )

        title.maxLines = 1

        title.setOnClickListener {
            selectTab(tab)
        }

        val close = makeText(
            "×",
            20f,
            purple,
            true
        )

        close.setPadding(dp(5), 0, dp(5), 0)

        close.setOnClickListener {
            closeTab(tab)
        }

        container.addView(title)
        container.addView(close)

        tabBar.addView(
            container,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(40)
            ).apply {
                setMargins(dp(4), 0, dp(4), 0)
            }
        )
    }

    private fun updateTabLabel(tab: BrowserTab) {

        val container =
            tabBar.findViewWithTag<View>(tab.id) as? LinearLayout
                ?: return

        val title = container.getChildAt(0) as? TextView
            ?: return

        title.text = "🌐 " + tab.title.take(13)
    }

    // =====================================================
    // FAST TAB SWITCHING
    // =====================================================

    private fun selectTab(tab: BrowserTab) {

        if (!tabs.contains(tab)) return

        currentTab = tab

        tabs.forEach { item ->

            if (item == tab) {
                item.webView.visibility = View.VISIBLE
                item.webView.onResume()
            } else {
                item.webView.visibility = View.GONE
                item.webView.onPause()
            }
        }

        address.setText(
            if (tab.webView.url?.startsWith("https://nova.local") == true) {
                ""
            } else {
                tab.webView.url ?: ""
            }
        )

        updateCounter()
        saveTabs()
    }

    private fun closeTab(tab: BrowserTab) {

        if (tabs.size <= 1) {
            Toast.makeText(
                this,
                "يجب إبقاء تبويب واحد على الأقل",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val index = tabs.indexOf(tab)

        if (index == -1) return

        val wasCurrent = currentTab == tab

        val tabView =
            tabBar.findViewWithTag<View>(tab.id)

        if (tabView != null) {
            tabBar.removeView(tabView)
        }

        browserArea.removeView(tab.webView)

        tab.webView.stopLoading()
        tab.webView.onPause()
        tab.webView.destroy()

        tabs.remove(tab)

        if (wasCurrent) {
            currentTab = null
            val newIndex = index.coerceAtMost(tabs.lastIndex)
            selectTab(tabs[newIndex])
        } else {
            saveTabs()
        }

        updateCounter()
    }

    private fun updateCounter() {
        if (::tabCounter.isInitialized) {
            tabCounter.text = tabs.size.toString()
        }
    }

    // =====================================================
    // SEARCH
    // =====================================================

    private fun openAddress() {

        val text = address.text.toString().trim()

        if (text.isEmpty()) return

        val url = if (
            text.startsWith("https://") ||
            text.startsWith("http://")
        ) {
            text
        } else if (
            text.contains(".") &&
            !text.contains(" ")
        ) {
            "https://$text"
        } else {
            "https://www.google.com/search?q=${Uri.encode(text)}"
        }

        currentTab?.webView?.loadUrl(url)
    }

    // =====================================================
    // HOME PAGE
    // =====================================================

    private fun loadHomePage() {
        currentTab?.let {
            loadHomePage(it)
        }
    }

    private fun loadHomePage(tab: BrowserTab) {

        val html = """
            <!DOCTYPE html>
            <html dir="rtl" lang="ar">
            <head>
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <meta charset="UTF-8">
            <style>
                * { box-sizing: border-box; }
                body {
                    margin: 0;
                    padding: 25px 17px;
                    background: radial-gradient(
                        ellipse at top,
                        #281044 0%,
                        #10091c 40%,
                        #05040a 100%
                    );
                    color: white;
                    font-family: sans-serif;
                    text-align: center;
                }
                .logo {
                    margin: 35px auto 12px;
                    width: 105px;
                    height: 105px;
                    border: 3px solid #a941ff;
                    border-radius: 50%;
                    display: flex;
                    align-items: center;
                    justify-content: center;
                    font-size: 65px;
                    font-weight: bold;
                    color: #d6a0ff;
                    box-shadow: 0 0 20px #a941ff,
                    inset 0 0 20px #7520b8;
                }
                h1 {
                    font-size: 25px;
                    margin: 12px 0 5px;
                }
                .sub {
                    color: #c99aff;
                    font-size: 14px;
                }
                .search {
                    margin: 32px 0 25px;
                    padding: 20px 15px;
                    border: 1px solid #a941ff;
                    border-radius: 22px;
                    background: rgba(25,14,40,.8);
                    box-shadow: 0 0 15px rgba(169,65,255,.35);
                }
                .google {
                    font-size: 28px;
                    font-weight: bold;
                }
                .google span:nth-child(1) {color:#4285F4}
                .google span:nth-child(2) {color:#EA4335}
                .google span:nth-child(3) {color:#FBBC05}
                .google span:nth-child(4) {color:#4285F4}
                .google span:nth-child(5) {color:#34A853}
                .google span:nth-child(6) {color:#EA4335}
                .hint {
                    color: #d7c4e8;
                    font-size: 13px;
                    line-height: 1.8;
                }
                h3 {
                    text-align: right;
                    margin: 30px 0 14px;
                }
                .sites {
                    display: flex;
                    justify-content: space-between;
                    gap: 8px;
                }
                .site {
                    text-decoration: none;
                    color: white;
                    flex: 1;
                    background: #100b19;
                    border: 1px solid #8d35d0;
                    border-radius: 15px;
                    padding: 13px 2px;
                    box-shadow: 0 0 10px rgba(169,65,255,.2);
                    font-size: 12px;
                }
                .ico {
                    display: block;
                    font-size: 25px;
                    margin-bottom: 8px;
                }
                .extra {
                    display: block;
                    margin-top: 13px;
                    padding: 15px;
                    border: 1px solid #8d35d0;
                    border-radius: 15px;
                    color: white;
                    text-decoration: none;
                    background: #100b19;
                }
            </style>
            </head>
            <body>
                <div class="logo">N</div>
                <h1>NOVA BROWSER</h1>
                <div class="sub">متصفح سريع وآمن</div>

                <div class="search">
                    <div class="google">
                        <span>G</span><span>o</span><span>o</span><span>g</span><span>l</span><span>e</span>
                    </div>
                    <h3 style="text-align:center">
                        ابدأ من شريط العنوان
                    </h3>
                    <div class="hint">
                        اكتب كلمة للبحث في Google أو أدخل عنوان موقع لفتحه مباشرة
                    </div>
                </div>

                <h3>وصول سريع ⚡</h3>

                <div class="sites">
                    <a class="site" href="https://www.facebook.com">
                        <span class="ico">📘</span>Facebook
                    </a>
                    <a class="site" href="https://x.com">
                        <span class="ico">𝕏</span>X
                    </a>
                    <a class="site" href="https://www.youtube.com">
                        <span class="ico">▶️</span>YouTube
                    </a>
                    <a class="site" href="https://www.google.com">
                        <span class="ico">🔎</span>Google
                    </a>
                </div>

                <a class="extra" href="https://fcms.cbl.gov.ly/">
                    🛡️ زيارة رابط الاختبار المؤقت
                </a>
            </body>
            </html>
        """.trimIndent()

        tab.webView.loadDataWithBaseURL(
            "https://nova.local/",
            html,
            "text/html",
            "UTF-8",
            null
        )
    }

    // =====================================================
    // HISTORY
    // =====================================================

    private fun addToHistory(title: String, url: String) {

        if (
            url.isBlank() ||
            url.startsWith("https://nova.local")
        ) {
            return
        }

        if (history.lastOrNull()?.second != url) {
            history.add(title to url)

            if (history.size > 100) {
                history.removeAt(0)
            }
        }
    }

    private fun showHistory() {

        if (history.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("السجل")
                .setMessage(
                    "لا توجد زيارات حديثة في هذه الجلسة."
                )
                .setPositiveButton("حسناً", null)
                .show()
            return
        }

        val reversedHistory = history.asReversed()

        val entries = reversedHistory.map {
            "${it.first}\n${it.second}"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("مكتبة الأخيرة")
            .setItems(entries) { _, which ->
                currentTab?.webView?.loadUrl(
                    reversedHistory[which].second
                )
            }
            .setNeutralButton("مسح السجل") { _, _ ->
                history.clear()

                Toast.makeText(
                    this,
                    "تم مسح سجل هذه الجلسة",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    // =====================================================
    // APPS
    // =====================================================

    private fun showApps() {

        val sites = arrayOf(
            "Google",
            "YouTube",
            "X",
            "Facebook"
        )

        val urls = arrayOf(
            "https://www.google.com",
            "https://www.youtube.com",
            "https://x.com",
            "https://www.facebook.com"
        )

        AlertDialog.Builder(this)
            .setTitle("تطبيقات ومواقع")
            .setItems(sites) { _, which ->
                currentTab?.webView?.loadUrl(urls[which])
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    // =====================================================
    // MENU
    // =====================================================

    private fun showMenu(anchor: View) {

        val popup = PopupMenu(this, anchor)

        popup.menu.add("مكتبة الأخيرة")
        popup.menu.add("الصفحة الرئيسية")
        popup.menu.add("تبويب جديد")
        popup.menu.add("إغلاق التبويب الحالي")
        popup.menu.add("زيارة رابط الاختبار المؤقت")

        popup.setOnMenuItemClickListener { item ->

            when (item.title.toString()) {

                "مكتبة الأخيرة" -> showHistory()

                "الصفحة الرئيسية" -> loadHomePage()

                "تبويب جديد" -> addTab()

                "إغلاق التبويب الحالي" -> {
                    currentTab?.let { tab ->
                        closeTab(tab)
                    }
                }

                "زيارة رابط الاختبار المؤقت" -> {
                    currentTab?.webView?.loadUrl(
                        "https://fcms.cbl.gov.ly/"
                    )
                }
            }

            true
        }

        popup.show()
    }

    // =====================================================
    // TABS LIST
    // =====================================================

    private fun showTabs() {

        val names = tabs.map {
            "تبويب ${it.id} - ${it.title}"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("التبويبات المفتوحة (${tabs.size})")
            .setItems(names) { _, which ->
                selectTab(tabs[which])
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    // =====================================================
    // SWIPE NAVIGATION
    // =====================================================

    private fun enableSwipe(webView: WebView) {

        var startX = 0f
        var startY = 0f

        webView.setOnTouchListener { _, event ->

            when (event.action) {

                MotionEvent.ACTION_DOWN -> {
                    startX = event.x
                    startY = event.y
                }

                MotionEvent.ACTION_UP -> {
                    val dx = event.x - startX
                    val dy = event.y - startY

                    if (
                        abs(dx) > dp(110) &&
                        abs(dx) > abs(dy) * 1.5f
                    ) {
                        if (
                            dx > 0 &&
                            webView.canGoBack()
                        ) {
                            webView.goBack()

                        } else if (
                            dx < 0 &&
                            webView.canGoForward()
                        ) {
                            webView.goForward()
                        }
                    }
                }
            }

            false
        }
    }

    // =====================================================
    // SAVE WHEN APP GOES TO BACKGROUND
    // =====================================================

    override fun onPause() {
        saveTabs()

        tabs.forEach {
            it.webView.onPause()
        }

        super.onPause()
    }

    override fun onResume() {
        super.onResume()

        currentTab?.webView?.onResume()
    }

    override fun onStop() {
        saveTabs()
        super.onStop()
    }

    // =====================================================
    // CLEANUP
    // =====================================================

    override fun onDestroy() {

        saveTabs()

        tabs.forEach {
            it.webView.stopLoading()
            it.webView.onPause()
            it.webView.destroy()
        }

        tabs.clear()

        super.onDestroy()
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {

        val webView = currentTab?.webView

        if (webView != null && webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }
}
