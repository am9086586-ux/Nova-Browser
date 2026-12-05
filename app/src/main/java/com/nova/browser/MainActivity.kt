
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildInterface()
        addTab()
    }

    private fun buildInterface() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(15, 20, 35))
        }

        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(6, 8, 6, 8)
        }

        address = EditText(this).apply {
            hint = "اكتب عنوان الموقع أو ابحث"
            setSingleLine(true)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            setBackgroundColor(Color.rgb(35, 45, 65))
        }

        val go = Button(this).apply {
            text = "اذهب"
            setOnClickListener { openAddress() }
        }

        toolbar.addView(
            address,
            LinearLayout.LayoutParams(0, 55, 1f)
        )
        toolbar.addView(go)

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val back = Button(this).apply {
            text = "رجوع"
            setOnClickListener {
                currentTab?.webView?.let {
                    if (it.canGoBack()) it.goBack()
                }
            }
        }

        val forward = Button(this).apply {
            text = "تقدم"
            setOnClickListener {
                currentTab?.webView?.let {
                    if (it.canGoForward()) it.goForward()
                }
            }
        }

        val refresh = Button(this).apply {
            text = "تحديث"
            setOnClickListener {
                currentTab?.webView?.reload()
            }
        }

        val newTab = Button(this).apply {
            text = "+ تبويب"
            setOnClickListener { addTab() }
        }

        controls.addView(back)
        controls.addView(forward)
        controls.addView(refresh)
        controls.addView(newTab)

        tabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.rgb(25, 32, 50))
        }

        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabBar)
        }

        browserArea = FrameLayout(this)

        root.addView(toolbar)
        root.addView(controls)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                48
            )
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

        val tabButton = Button(this).apply {
            text = "تبويب $id"
            textSize = 12f
            setOnClickListener { selectTab(tab) }
            setOnLongClickListener {
                closeTab(tab)
                true
            }
        }

        tabBar.addView(tabButton)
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
