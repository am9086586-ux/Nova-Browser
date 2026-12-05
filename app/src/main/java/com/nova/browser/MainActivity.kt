
package com.nova.browser

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.view.Gravity
import android.graphics.Color
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebChromeClient
import android.widget.*
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

class MainActivity : Activity() {

    data class BrowserTab(
        val id: Int,
        val webView: WebView
    )

    private val tabs = mutableListOf<BrowserTab>()
    private var currentTab: BrowserTab? = null
    private var nextId = 1

    private lateinit var root: LinearLayout
    private lateinit var tabBar: LinearLayout
    private lateinit var address: EditText
    private lateinit var browserArea: FrameLayout

    private var tabCounter: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildInterface()
        addTab()
    }

    private fun roundedBackground(
        color: Int,
        strokeColor: Int = Color.TRANSPARENT
    ): android.graphics.drawable.Drawable {
        return android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = 22f
            setColor(color)
            if (strokeColor != Color.TRANSPARENT) {
                setStroke(2, strokeColor)
            }
        }
    }

    private fun styledButton(
        label: String,
        accent: Boolean = false,
        onClick: () -> Unit
    ): Button {
        return Button(this).apply {
            text = label
            textSize = 13f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundedBackground(
                if (accent) Color.rgb(119, 54, 210)
                else Color.rgb(39, 31, 61),
                if (accent) Color.rgb(178, 112, 255)
                else Color.rgb(77, 57, 112)
            )
            setPadding(10, 2, 10, 2)
            setOnClickListener { onClick() }
        }
    }

    private fun buildInterface() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(11, 8, 22))
            setPadding(8, 6, 8, 6)
        }

        val brandRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 4, 4, 8)
        }

        val logo = TextView(this).apply {
            text = "N"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.rgb(72, 27, 132))
                setStroke(3, Color.rgb(176, 100, 255))
            }
        }

        brandRow.addView(logo, LinearLayout.LayoutParams(42, 42))

        val brand = TextView(this).apply {
            text = "  NOVA  BROWSER"
            textSize = 17f
            setTextColor(Color.rgb(220, 197, 255))
            setTypeface(null, android.graphics.Typeface.BOLD)
        }

        brandRow.addView(brand, LinearLayout.LayoutParams(0, 42, 1f))

        tabCounter = TextView(this).apply {
            text = "1 تبويب"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = roundedBackground(
                Color.rgb(45, 27, 72),
                Color.rgb(139, 79, 211)
            )
            setPadding(12, 0, 12, 0)
        }

        brandRow.addView(
            tabCounter,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                36
            )
        )

        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(3, 5, 3, 5)
            background = roundedBackground(
                Color.rgb(24, 18, 39),
                Color.rgb(75, 50, 111)
            )
        }

        address = EditText(this).apply {
            hint = "اكتب عنوان الموقع أو ابحث"
            setSingleLine(true)
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(166, 150, 188))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = 18f
                setColor(Color.rgb(32, 25, 49))
            }
            setPadding(14, 0, 14, 0)
        }

        val go = styledButton("فتح", true) {
            openAddress()
        }

        toolbar.addView(address, LinearLayout.LayoutParams(0, 48, 1f))
        toolbar.addView(
            go,
            LinearLayout.LayoutParams(64, 48).apply {
                setMargins(5, 0, 0, 0)
            }
        )

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 8)
        }

        val back = styledButton("‹ رجوع") {
            currentTab?.webView?.let {
                if (it.canGoBack()) it.goBack()
            }
        }

        val forward = styledButton("تقدم ›") {
            currentTab?.webView?.let {
                if (it.canGoForward()) it.goForward()
            }
        }

        val refresh = styledButton("⟳ تحديث", true) {
            currentTab?.webView?.reload()
        }

        val newTab = styledButton("+ تبويب") {
            addTab()
        }

        listOf(back, forward, refresh, newTab).forEach { button ->
            controls.addView(
                button,
                LinearLayout.LayoutParams(0, 44, 1f).apply {
                    setMargins(3, 0, 3, 0)
                }
            )
        }

        tabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(3, 4, 3, 4)
            setBackgroundColor(Color.rgb(18, 13, 30))
        }

        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            background = roundedBackground(
                Color.rgb(18, 13, 30),
                Color.rgb(57, 39, 82)
            )
            addView(tabBar)
        }

        browserArea = FrameLayout(this)

        root.addView(brandRow)
        root.addView(toolbar)
        root.addView(controls)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                46
            ).apply {
                setMargins(0, 2, 0, 6)
            }
        )

        root.addView(
            browserArea,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        setContentView(root)
    }

    private fun addTab() {
        val id = nextId++
        val webView = WebView(this)

        if (WebViewFeature.isFeatureSupported(
                WebViewFeature.MULTI_PROFILE
            )
        ) {
            try {
                WebViewCompat.setProfile(
                    webView,
                    "nova_profile_$id"
                )
            } catch (e: Exception) {
                Toast.makeText(
                    this,
                    "تعذر إنشاء ملف مستقل لهذا التبويب",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.allowFileAccess = false
        webView.settings.allowContentAccess = false

        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(
                view: WebView?,
                url: String?
            ) {
                if (view == currentTab?.webView) {
                    address.setText(url ?: "")
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(
                view: WebView?,
                progress: Int
            ) {
                if (view == currentTab?.webView) {
                    title = "NOVA BROWSER - $progress%"
                }
            }
        }

        val tab = BrowserTab(id, webView)
        tabs.add(tab)
        updateTabCounter()

        val tabButton = Button(this).apply {
            text = "● $id"
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.rgb(231, 211, 255))
            background = roundedBackground(
                Color.rgb(42, 27, 62),
                Color.rgb(109, 69, 154)
            )
            setPadding(16, 0, 16, 0)

            setOnClickListener {
                selectTab(tab)
            }

            setOnLongClickListener {
                closeTab(tab)
                true
            }
        }

        tabBar.addView(
            tabButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                38
            ).apply {
                setMargins(3, 0, 3, 0)
            }
        )

        updateTabCounter()
        webView.tag = tabButton

        selectTab(tab)
        webView.loadUrl("https://www.google.com")
    }

    private fun selectTab(tab: BrowserTab) {
        currentTab = tab
        browserArea.removeAllViews()

        (tab.webView.parent as? ViewGroup)?.removeView(tab.webView)

        browserArea.addView(
            tab.webView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        address.setText(tab.webView.url ?: "")
        updateTabCounter()

        tabs.forEach { item ->
            (item.webView.tag as? Button)?.apply {
                background = roundedBackground(
                    if (item == tab) Color.rgb(104, 48, 164)
                    else Color.rgb(42, 27, 62),
                    if (item == tab) Color.rgb(198, 142, 255)
                    else Color.rgb(109, 69, 154)
                )
            }
        }
    }

    private fun updateTabCounter() {
        tabCounter?.text = "${tabs.size} تبويب"
    }

    private fun closeTab(tab: BrowserTab) {
        if (tabs.size <= 1) {
            Toast.makeText(
                this,
                "لازم يكون عندك تبويب واحد على الأقل",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val index = tabs.indexOf(tab)
        val wasCurrent = currentTab == tab

        browserArea.removeView(tab.webView)
        tabBar.removeView(tab.webView.tag as? android.view.View)

        tab.webView.stopLoading()
        tab.webView.destroy()
        tabs.remove(tab)
        updateTabCounter()

        if (wasCurrent) {
            val newIndex = (index - 1).coerceAtLeast(0)
            selectTab(tabs[newIndex])
        }
    }

    private fun openAddress() {
        var url = address.text.toString().trim()

        if (url.isEmpty()) return

        if (!url.startsWith("http://") &&
            !url.startsWith("https://")
        ) {
            url = if (url.contains(".") && !url.contains(" ")) {
                "https://$url"
            } else {
                "https://www.google.com/search?q=${Uri.encode(url)}"
            }
        }

        currentTab?.webView?.loadUrl(url)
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
