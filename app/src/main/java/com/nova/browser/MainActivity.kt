package com.nova.browser

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.inputmethod.EditorInfo
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

class MainActivity : Activity() {

    data class BrowserTab(val id: Int, val webView: WebView, var isHome: Boolean = true)

    private val tabs = mutableListOf<BrowserTab>()
    private var currentTab: BrowserTab? = null
    private var nextId = 1

    private lateinit var root: LinearLayout
    private lateinit var tabBar: LinearLayout
    private lateinit var address: EditText
    private lateinit var browserArea: FrameLayout
    private lateinit var tabCount: TextView

    private val bg = Color.rgb(5, 3, 12)
    private val panel = Color.rgb(15, 8, 29)
    private val purple = Color.rgb(135, 35, 255)
    private val lightPurple = Color.rgb(190, 125, 255)
    private val textColor = Color.rgb(238, 225, 255)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = Color.rgb(8, 5, 17)
        window.decorView.systemUiVisibility = 0
        buildInterface()
        addTab()
    }

    private fun rounded(color: Int, stroke: Int = Color.TRANSPARENT, radius: Float = 24f): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(color)
            if (stroke != Color.TRANSPARENT) setStroke(dp(1.5f), stroke)
        }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private fun label(text: String, size: Float, color: Int = textColor, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
            if (bold) setTypeface(null, Typeface.BOLD)
        }

    private fun makeButton(text: String, width: Int = 48, onClick: () -> Unit): TextView =
        label(text, 22f, lightPurple, true).apply {
            background = rounded(panel, purple, dp(18f).toFloat())
            setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(dp(width.toFloat()), dp(48f)).apply {
                setMargins(dp(3f), 0, dp(3f), 0)
            }
        }

    private fun buildInterface() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(dp(8f), dp(5f), dp(8f), dp(6f))
        }

        // Top tab strip: add tab, scrollable tabs, and app grid/menu.
        val topTabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topTabs.addView(makeButton("+", 42) { addTab() })

        tabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val tabsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabBar)
        }
        topTabs.addView(tabsScroll, LinearLayout.LayoutParams(0, dp(52f), 1f))
        topTabs.addView(makeButton("▦", 48) { showMenu() })

        // Rounded address/search field.
        val addressRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(panel, purple, dp(28f).toFloat())
            setPadding(dp(8f), dp(3f), dp(8f), dp(3f))
        }
        addressRow.addView(label("ⓘ", 20f, lightPurple), LinearLayout.LayoutParams(dp(38f), dp(48f)))
        address = EditText(this).apply {
            hint = "ابحث أو اكتب عنواناً"
            setHintTextColor(Color.rgb(168, 145, 200))
            setTextColor(Color.WHITE)
            textSize = 15f
            singleLine = true
            imeOptions = EditorInfo.IME_ACTION_GO
            background = null
            setPadding(dp(5f), 0, dp(5f), 0)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO) { openAddress(); true } else false
            }
        }
        addressRow.addView(address, LinearLayout.LayoutParams(0, dp(48f), 1f))
        addressRow.addView(label("⌕", 30f, lightPurple), LinearLayout.LayoutParams(dp(38f), dp(48f)))
        addressRow.setOnClickListener { address.requestFocus() }

        browserArea = FrameLayout(this).apply { setBackgroundColor(bg) }

        // Persistent bottom navigation dock.
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(12, 5, 24), purple, dp(32f).toFloat())
            setPadding(dp(5f), dp(5f), dp(5f), dp(5f))
        }
        bottom.addView(makeButton("⋮", 42) { showMenu() })
        tabCount = label("1", 19f, Color.WHITE, true).apply {
            background = rounded(Color.rgb(35, 12, 64), lightPurple, dp(14f).toFloat())
            layoutParams = LinearLayout.LayoutParams(dp(50f), dp(48f)).apply { setMargins(dp(8f), 0, dp(8f), 0) }
            setOnClickListener { showTabPicker() }
        }
        bottom.addView(tabCount)
        bottom.addView(makeButton("⌂", 50) { goHome() })
        bottom.addView(makeButton("←", 50) { goBack() })
        bottom.addView(makeButton("→", 50) { goForward() })

        root.addView(topTabs, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52f)))
        root.addView(addressRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(54f)).apply {
            setMargins(0, dp(7f), 0, dp(5f))
        })
        root.addView(browserArea, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(bottom, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(62f)).apply {
            setMargins(0, dp(5f), 0, 0)
        })
        setContentView(root)
    }

    private fun addTab() {
        val id = nextId++
        val webView = WebView(this)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            try { WebViewCompat.setProfile(webView, "nova_profile_$id") } catch (_: Exception) { }
        }
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.allowFileAccess = false
        webView.settings.allowContentAccess = false
        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                if (url != null && !url.startsWith("https://nova.local/") && !url.startsWith("data:")) {
                    tabs.firstOrNull { it.webView == view }?.let { tab ->
                        tab.isHome = false
                        (tab.webView.tag as? LinearLayout)?.let { chip ->
                            (chip.getChildAt(0) as? TextView)?.text = Uri.parse(url).host ?: "موقع"
                        }
                    }
                }
                if (view == currentTab?.webView && currentTab?.isHome != true && url != null && !url.startsWith("data:")) {
                    address.setText(url)
                }
            }
            override fun onPageFinished(view: WebView?, url: String?) {
                if (view == currentTab?.webView && currentTab?.isHome != true) address.setText(url ?: "")
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, progress: Int) {
                if (view == currentTab?.webView) title = "NOVA BROWSER • $progress%"
            }
        }

        val tab = BrowserTab(id, webView)
        tabs.add(tab)
        val tabChip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = rounded(panel, purple, dp(24f).toFloat())
            setPadding(dp(10f), 0, dp(7f), 0)
        }
        val tabTitle = label(if (tab.isHome) "🌐 الصفحة الرئيسية" else "Google", 12f)
        val close = label("×", 19f, lightPurple, true).apply {
            setPadding(dp(6f), 0, dp(3f), 0)
            setOnClickListener { closeTab(tab) }
        }
        tabChip.addView(tabTitle)
        tabChip.addView(close)
        tabChip.tag = tab
        tabChip.setOnClickListener { selectTab(tab) }
        tabBar.addView(tabChip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40f)).apply {
            setMargins(dp(3f), dp(4f), dp(3f), dp(4f))
        })
        webView.tag = tabChip
        selectTab(tab)
        showHome(tab)
    }

    private fun selectTab(tab: BrowserTab) {
        currentTab = tab
        browserArea.removeAllViews()
        (tab.webView.parent as? ViewGroup)?.removeView(tab.webView)
        browserArea.addView(tab.webView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        address.setText(if (tab.isHome) "" else tab.webView.url ?: "")
        tabCount.text = tabs.size.toString()
        tabs.forEach { item ->
            (item.webView.tag as? View)?.background = rounded(
                if (item == tab) Color.rgb(32, 10, 58) else panel,
                if (item == tab) lightPurple else purple,
                dp(24f).toFloat()
            )
        }
    }

    private fun showHome(tab: BrowserTab = currentTab ?: return) {
        tab.isHome = true
        (tab.webView.tag as? LinearLayout)?.let { chip ->
            (chip.getChildAt(0) as? TextView)?.text = "🌐 الصفحة الرئيسية"
        }
        if (tab == currentTab) address.setText("")
        tab.webView.loadDataWithBaseURL("https://nova.local/", homeHtml(), "text/html", "UTF-8", null)
    }

    private fun goHome() = showHome()

    private fun openAddress() {
        val raw = address.text.toString().trim()
        if (raw.isBlank()) { goHome(); return }
        val url = when {
            raw.startsWith("https://") || raw.startsWith("http://") -> raw
            raw.contains('.') && !raw.contains(' ') -> "https://$raw"
            else -> "https://www.google.com/search?q=${Uri.encode(raw)}"
        }
        currentTab?.let { tab ->
            tab.isHome = false
            (tab.webView.tag as? LinearLayout)?.let { (it.getChildAt(0) as? TextView)?.text = Uri.parse(url).host ?: "موقع" }
            tab.webView.loadUrl(url)
        }
    }

    private fun goBack() {
        currentTab?.webView?.let { if (it.canGoBack()) it.goBack() else goHome() }
    }

    private fun goForward() {
        currentTab?.webView?.let { if (it.canGoForward()) it.goForward() }
    }

    private fun closeTab(tab: BrowserTab) {
        if (tabs.size <= 1) {
            Toast.makeText(this, "لازم يكون عندك تبويب واحد على الأقل", Toast.LENGTH_SHORT).show()
            return
        }
        val index = tabs.indexOf(tab)
        val isCurrent = currentTab == tab
        browserArea.removeView(tab.webView)
        tabBar.removeView(tab.webView.tag as? View)
        tab.webView.stopLoading()
        tab.webView.destroy()
        tabs.remove(tab)
        tabCount.text = tabs.size.toString()
        if (isCurrent) selectTab(tabs[(index - 1).coerceAtLeast(0)])
    }

    private fun showTabPicker() {
        val names = tabs.map { "تبويب ${it.id}${if (it == currentTab) " • الحالي" else ""}" }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle("التبويبات المفتوحة")
            .setItems(names) { _, which -> selectTab(tabs[which]) }
            .setPositiveButton("تبويب جديد") { _, _ -> addTab() }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    private fun showMenu() {
        val items = arrayOf("تبويب جديد", "الصفحة الرئيسية", "إعادة تحميل", "المكتبة الأخيرة", "الإعدادات")
        android.app.AlertDialog.Builder(this)
            .setTitle("NOVA BROWSER")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> addTab()
                    1 -> goHome()
                    2 -> currentTab?.webView?.reload()
                    3 -> Toast.makeText(this, "المكتبة الأخيرة ستتوفر في تحديث لاحق", Toast.LENGTH_SHORT).show()
                    4 -> Toast.makeText(this, "إعدادات NOVA", Toast.LENGTH_SHORT).show()
                }
            }.show()
    }

    private fun homeHtml(): String = """
<!doctype html><html lang="ar" dir="rtl"><head><meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1">
<meta charset="utf-8"><style>
*{box-sizing:border-box}body{margin:0;background:#05030c;color:#eee1ff;font-family:Arial,sans-serif;overflow-x:hidden}
body:before{content:'';position:fixed;inset:0;background:radial-gradient(ellipse at 50% 34%,#26005d 0,transparent 48%),radial-gradient(ellipse at 10% 60%,#170044 0,transparent 40%),radial-gradient(ellipse at 90% 52%,#190044 0,transparent 40%);z-index:-1}
.wrap{padding:12px 14px 22px;text-align:center}.logo{margin:30px auto 8px;width:130px;height:130px;position:relative;display:flex;align-items:center;justify-content:center;font-size:92px;font-weight:900;font-style:italic;color:#6c16ff;text-shadow:0 0 12px #8c31ff,0 0 35px #6200ff}
.logo:after{content:'';position:absolute;width:150px;height:45px;border:5px solid #a94cff;border-radius:50%;transform:rotate(-28deg);box-shadow:0 0 15px #8c24ff;}
.brand{font-size:36px;font-weight:bold;letter-spacing:-1px;margin:0}.brand span{color:#b300ff;text-shadow:0 0 14px #9000ff}.subtitle{font-size:18px;color:#c8b4ef;margin:6px 0 28px}
.searchcard{border:1px solid #9a35ff;border-radius:25px;padding:16px 15px;box-shadow:0 0 15px #5e00a8,inset 0 0 16px #24004b;display:flex;gap:12px;align-items:center;text-align:right;margin:0 0 28px;background:linear-gradient(135deg,#130820,#08040f)}
.g{font-size:42px;font-weight:bold;background:conic-gradient(#4285f4 0 25%,#34a853 25% 45%,#fbbc05 45% 65%,#ea4335 65% 82%,#4285f4 82%);-webkit-background-clip:text;color:transparent}.hint{font-size:17px;font-weight:bold}.small{font-size:14px;color:#bda5e8;line-height:1.7;margin-top:5px}
.section{text-align:right;font-size:19px;font-weight:bold;margin:20px 2px 12px;color:#d9c6ff}.shortcuts{display:grid;grid-template-columns:repeat(4,1fr);gap:10px}.shortcut{color:#e7d7ff;text-decoration:none;font-size:12px}.tile{height:78px;border:1px solid #a13bff;border-radius:20px;background:linear-gradient(145deg,#190b2c,#07030e);box-shadow:0 0 10px #4d008b;display:flex;align-items:center;justify-content:center;margin-bottom:7px;font-size:37px;font-weight:bold}.yt{color:#ff1717}.x{color:white}.fb{color:#1877f2}.rowcard{display:flex;align-items:center;justify-content:space-between;border:1px solid #8f2aff;border-radius:23px;padding:14px 16px;margin:14px 0;background:linear-gradient(110deg,#170927,#08040e);box-shadow:0 0 10px #480080;font-size:16px}.rowcard .ico{font-size:25px;color:#b45cff}.rowcard .arrow{font-size:27px;color:#a94cff}
</style></head><body><div class="wrap">
<div class="logo">N</div><h1 class="brand"><span>NOVA</span> BROWSER</h1><div class="subtitle">متصفح سريع وآمن</div>
<a href="https://www.google.com" style="text-decoration:none;color:inherit"><div class="searchcard"><div class="g">G</div><div style="flex:1"><div class="hint">ابدأ من شريط العنوان</div><div class="small">اكتب كلمة للبحث في Google أو أدخل عنوان موقع لفتحه مباشرة.</div></div><div style="font-size:28px;color:#b45cff">⌕</div></div></a>
<div class="section">⚡ وصول سريع</div><div class="shortcuts">
<a class="shortcut" href="https://www.google.com"><div class="tile"><span class="g">G</span></div>Google</a>
<a class="shortcut" href="https://www.youtube.com"><div class="tile yt">▶</div>YouTube</a>
<a class="shortcut" href="https://x.com"><div class="tile x">𝕏</div>X</a>
<a class="shortcut" href="https://www.facebook.com"><div class="tile fb">f</div>Facebook</a></div>
<a href="https://www.google.com" style="text-decoration:none;color:inherit"><div class="rowcard"><span class="ico">▤◷</span><span>مكتبة الأخيرة</span><span class="arrow">›</span></div></a>
<a href="https://www.google.com" style="text-decoration:none;color:inherit"><div class="rowcard"><span class="ico">⬟</span><span>زيارة رابط الاختيار الموقت</span><span class="arrow">›</span></div></a>
</div></body></html>
""".trimIndent()

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        val webView = currentTab?.webView
        if (webView != null && webView.canGoBack() && currentTab?.isHome != true) webView.goBack()
        else if (currentTab?.isHome != true) goHome()
        else super.onBackPressed()
    }
}
