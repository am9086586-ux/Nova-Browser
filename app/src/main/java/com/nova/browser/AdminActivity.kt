
package com.nova.browser

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*

import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.DocumentSnapshot

import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AdminActivity : Activity() {

    private lateinit var auth: FirebaseAuth
    private val db = FirebaseFirestore.getInstance()

    private lateinit var codesContainer: LinearLayout
    private lateinit var statsContainer: LinearLayout
    private lateinit var devicesContainer: LinearLayout

    private var codesListener: ListenerRegistration? = null
    private var devicesListener: ListenerRegistration? = null

    private val random = SecureRandom()

    private var deviceDocuments: List<DocumentSnapshot> = emptyList()
    private var codeStatusMap: Map<String, Boolean> = emptyMap()

    private val backgroundColor = Color.rgb(9, 7, 18)
    private val cardColor = Color.rgb(24, 19, 39)
    private val purple = Color.rgb(116, 76, 220)
    private val lightPurple = Color.rgb(174, 145, 255)
    private val mutedColor = Color.rgb(180, 174, 199)
    private val greenColor = Color.rgb(65, 190, 125)
    private val redColor = Color.rgb(230, 85, 105)
    private val orangeColor = Color.rgb(230, 160, 70)

    companion object {
        private const val REQUEST_GOOGLE_SIGN_IN = 1001
        private const val ADMIN_EMAIL = "am9086586@gmail.com"
    }

    // =====================================================
    // APP START
    // =====================================================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        auth = FirebaseAuth.getInstance()

        val user = auth.currentUser

        if (
            user != null &&
            user.email == ADMIN_EMAIL &&
            user.isEmailVerified
        ) {
            showAdminScreen()
        } else {
            showLoginScreen()
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun rounded(
        color: Int,
        radius: Int,
        strokeColor: Int = Color.TRANSPARENT,
        strokeWidth: Int = 0
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()

            if (strokeWidth > 0) {
                setStroke(dp(strokeWidth), strokeColor)
            }
        }
    }

    private fun makeText(
        value: String,
        size: Float,
        color: Int = Color.WHITE,
        bold: Boolean = false,
        alignment: Int = Gravity.CENTER
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = alignment
            setPadding(dp(5), dp(7), dp(5), dp(7))

            if (bold) {
                setTypeface(null, Typeface.BOLD)
            }
        }
    }

    private fun makeButton(
        label: String,
        color: Int = purple,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = label
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            isClickable = true
            isFocusable = true
            background = rounded(color, 14)
            setPadding(dp(10), dp(12), dp(10), dp(12))
            setOnClickListener { onClick() }
        }
    }

    private fun createRoot(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(22), dp(20), dp(18))
            setBackgroundColor(backgroundColor)
        }
    }

    // =====================================================
    // LOGIN SCREEN
    // =====================================================

    private fun showLoginScreen() {
        codesListener?.remove()
        devicesListener?.remove()

        codesListener = null
        devicesListener = null

        val root = createRoot().apply {
            gravity = Gravity.CENTER
        }

        val logo = TextView(this).apply {
            text = "N"
            textSize = 42f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            background = rounded(purple, 25)
        }

        root.addView(
            logo,
            LinearLayout.LayoutParams(dp(90), dp(90)).apply {
                bottomMargin = dp(20)
            }
        )

        root.addView(
            makeText("NOVA ADMIN", 29f, Color.WHITE, true)
        )

        root.addView(
            makeText(
                "لوحة التحكم والإدارة",
                15f,
                mutedColor
            )
        )

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(20), dp(18), dp(20))
            background = rounded(cardColor, 20)
        }

        card.addView(
            makeText(
                "تسجيل دخول المسؤول",
                19f,
                Color.WHITE,
                true
            )
        )

        card.addView(
            makeText(
                "هذه المنطقة مخصصة لمسؤول NOVA فقط",
                13f,
                mutedColor
            )
        )

        val loginButton = makeButton(
            "الدخول باستخدام Google",
            purple
        ) {
            startGoogleLogin()
        }

        card.addView(
            loginButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(52)
            ).apply {
                topMargin = dp(18)
            }
        )

        root.addView(
            card,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(28)
            }
        )

        root.addView(
            makeText(
                "NOVA BROWSER • ADMIN PANEL",
                11f,
                mutedColor
            )
        )

        setContentView(root)
    }

    // =====================================================
    // GOOGLE LOGIN
    // =====================================================

    private fun startGoogleLogin() {
        try {
            val options = GoogleSignInOptions.Builder(
                GoogleSignInOptions.DEFAULT_SIGN_IN
            )
                .requestEmail()
                .requestIdToken(
                    getString(R.string.default_web_client_id)
                )
                .build()

            val client = GoogleSignIn.getClient(this, options)

            client.signOut().addOnCompleteListener {
                startActivityForResult(
                    client.signInIntent,
                    REQUEST_GOOGLE_SIGN_IN
                )
            }

        } catch (e: Exception) {
            showMessage("خطأ في Google: ${e.message}")
        }
    }

    @Deprecated("Deprecated Android API")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode != REQUEST_GOOGLE_SIGN_IN) return

        if (resultCode != RESULT_OK || data == null) {
            showMessage("لم يكتمل تسجيل الدخول")
            return
        }

        try {
            val task =
                GoogleSignIn.getSignedInAccountFromIntent(data)

            val account = task.getResult(ApiException::class.java)
            val idToken = account.idToken

            if (idToken.isNullOrBlank()) {
                showMessage("رمز Google فارغ")
                return
            }

            val credential =
                GoogleAuthProvider.getCredential(idToken, null)

            auth.signInWithCredential(credential)
                .addOnCompleteListener { result ->

                    if (!result.isSuccessful) {
                        showMessage(
                            "خطأ Firebase: ${result.exception?.message}"
                        )
                        return@addOnCompleteListener
                    }

                    val user = auth.currentUser

                    if (
                        user?.email == ADMIN_EMAIL &&
                        user.isEmailVerified
                    ) {
                        showAdminScreen()
                    } else {
                        auth.signOut()
                        showMessage("هذا الحساب غير مصرح له")
                        showLoginScreen()
                    }
                }

        } catch (e: ApiException) {
            showMessage("خطأ Google رقم ${e.statusCode}")
        } catch (e: Exception) {
            showMessage("خطأ: ${e.message}")
        }
    }

    // =====================================================
    // ADMIN SCREEN
    // =====================================================

    private fun showAdminScreen() {
        codesListener?.remove()
        devicesListener?.remove()

        val root = createRoot()

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(15), dp(16), dp(15))
            background = rounded(cardColor, 20)
        }

        header.addView(
            makeText(
                "NOVA ADMIN",
                26f,
                lightPurple,
                true,
                Gravity.START
            )
        )

        header.addView(
            makeText(
                "لوحة التحكم الرئيسية",
                15f,
                Color.WHITE,
                true,
                Gravity.START
            )
        )

        header.addView(
            makeText(
                ADMIN_EMAIL,
                12f,
                mutedColor,
                false,
                Gravity.START
            )
        )

        root.addView(
            header,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        root.addView(
            makeText(
                "إحصائيات الرموز",
                18f,
                Color.WHITE,
                true,
                Gravity.START
            )
        )

        statsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        root.addView(
            statsContainer,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(105)
            )
        )

        val addButton = makeButton(
            "+ إنشاء رمز دخول جديد",
            purple
        ) {
            createAccessCode()
        }

        root.addView(
            addButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(53)
            ).apply {
                topMargin = dp(12)
                bottomMargin = dp(12)
            }
        )

        val scroll = ScrollView(this).apply {
            isFillViewport = true
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        // رموز الدخول
        content.addView(
            makeText(
                "قائمة رموز الدخول",
                18f,
                Color.WHITE,
                true,
                Gravity.START
            )
        )

        codesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        content.addView(codesContainer)

        // الأجهزة
        content.addView(
            makeText(
                "الأجهزة وآخر دخول",
                20f,
                lightPurple,
                true,
                Gravity.START
            ).apply {
                setPadding(0, dp(22), 0, dp(5))
            }
        )

        content.addView(
            makeText(
                "يعرض هذا القسم الأجهزة التي سجلت دخولاً باستخدام رموز NOVA",
                12f,
                mutedColor,
                false,
                Gravity.START
            )
        )

        devicesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        content.addView(devicesContainer)

        scroll.addView(content)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        val logoutButton = makeButton(
            "تسجيل الخروج",
            Color.rgb(75, 35, 55)
        ) {
            codesListener?.remove()
            devicesListener?.remove()

            codesListener = null
            devicesListener = null

            auth.signOut()

            val options = GoogleSignInOptions.Builder(
                GoogleSignInOptions.DEFAULT_SIGN_IN
            )
                .requestEmail()
                .requestIdToken(
                    getString(R.string.default_web_client_id)
                )
                .build()

            GoogleSignIn.getClient(this, options)
                .signOut()
                .addOnCompleteListener {
                    showLoginScreen()
                }
        }

        root.addView(
            logoutButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(48)
            ).apply {
                topMargin = dp(12)
            }
        )

        setContentView(root)

        loadAccessCodes()
        loadDevices()
    }

    // =====================================================
    // STATISTICS
    // =====================================================

    private fun addStatCard(
        title: String,
        number: String,
        color: Int
    ) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = rounded(cardColor, 15)
            setPadding(dp(5), dp(8), dp(5), dp(8))
        }

        card.addView(
            makeText(number, 23f, color, true)
        )

        card.addView(
            makeText(title, 12f, mutedColor)
        )

        statsContainer.addView(
            card,
            LinearLayout.LayoutParams(0, dp(88), 1f).apply {
                setMargins(dp(3), dp(5), dp(3), dp(5))
            }
        )
    }

    private fun updateStats(
        total: Int,
        active: Int,
        inactive: Int
    ) {
        statsContainer.removeAllViews()

        addStatCard("الإجمالي", total.toString(), lightPurple)
        addStatCard("نشط", active.toString(), greenColor)
        addStatCard("معطّل", inactive.toString(), redColor)
    }

    // =====================================================
    // GENERATE CODE
    // =====================================================

    private fun generateAccessCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

        val value = (1..10).map {
            chars[random.nextInt(chars.length)]
        }.joinToString("")

        return "NOVA-$value"
    }

    // =====================================================
    // CREATE ACCESS CODE
    // =====================================================

    private fun createAccessCode() {
        val nameInput = EditText(this).apply {
            hint = "اسم صاحب الرمز"
            setSingleLine(true)
            textSize = 16f
            setTextColor(Color.WHITE)
            setHintTextColor(mutedColor)
            background = rounded(cardColor, 12)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("إنشاء رمز دخول")
            .setMessage("اكتب اسم الشخص الذي سيستخدم الرمز")
            .setView(nameInput)
            .setPositiveButton("إنشاء", null)
            .setNegativeButton("إلغاء", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener {

                    val personName =
                        nameInput.text.toString().trim()

                    if (personName.isBlank()) {
                        showMessage("اكتب اسم الشخص أولاً")
                        return@setOnClickListener
                    }

                    val code = generateAccessCode()

                    val data = hashMapOf(
                        "code" to code,
                        "personName" to personName,
                        "active" to true,
                        "createdAt" to FieldValue.serverTimestamp()
                    )

                    val createButton =
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE)

                    createButton.isEnabled = false
                    createButton.text = "جاري الإنشاء..."

                    db.collection("access_codes")
                        .document(code)
                        .set(data)
                        .addOnSuccessListener {
                            dialog.dismiss()
                            showMessage("تم إنشاء رمز $personName")
                        }
                        .addOnFailureListener { error ->
                            createButton.isEnabled = true
                            createButton.text = "إنشاء"

                            showMessage(
                                "فشل إنشاء الرمز: ${error.message}"
                            )
                        }
                }
        }

        dialog.show()
    }

    // =====================================================
    // LOAD ACCESS CODES
    // =====================================================

    private fun loadAccessCodes() {
        codesListener?.remove()

        codesListener = db.collection("access_codes")
            .addSnapshotListener { snapshot, error ->

                if (error != null) {
                    showMessage(
                        "خطأ تحميل الرموز: ${error.message}"
                    )
                    return@addSnapshotListener
                }

                if (snapshot == null) return@addSnapshotListener

                codesContainer.removeAllViews()

                val total = snapshot.size()

                val activeCount = snapshot.documents.count {
                    it.getBoolean("active") == true
                }

                val inactiveCount = total - activeCount

                updateStats(
                    total,
                    activeCount,
                    inactiveCount
                )

                // تحديث حالة كل رمز لاستخدامها في قسم الأجهزة
                codeStatusMap = snapshot.documents.associate {
                    document ->
                    document.id to (
                        document.getBoolean("active") == true
                    )
                }

                // تحديث حالة الأجهزة عند تغير الرموز
                renderDeviceRows()

                if (snapshot.isEmpty) {
                    codesContainer.addView(
                        makeText(
                            "لا توجد رموز دخول حالياً",
                            15f,
                            mutedColor
                        )
                    )
                    return@addSnapshotListener
                }

                val documents = snapshot.documents.sortedByDescending {
                    it.getTimestamp("createdAt")?.seconds ?: 0L
                }

                for (document in documents) {
                    val code = document.getString("code")
                        ?: document.id

                    val personName =
                        document.getString("personName")
                            ?: "بدون اسم"

                    val active =
                        document.getBoolean("active") == true

                    addCodeRow(
                        document.id,
                        code,
                        active,
                        personName
                    )
                }
            }
    }

    // =====================================================
    // ACCESS CODE CARD
    // =====================================================

    private fun addCodeRow(
        documentId: String,
        code: String,
        active: Boolean,
        personName: String
    ) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = rounded(
                cardColor,
                17,
                if (active) purple else Color.DKGRAY,
                1
            )
        }

        card.addView(
            makeText(
                personName,
                18f,
                Color.WHITE,
                true,
                Gravity.START
            )
        )

        val codeText = makeText(
            code,
            15f,
            lightPurple,
            true,
            Gravity.START
        )

        card.addView(codeText)

        val status = makeText(
            if (active) "● مفعّل" else "● معطّل",
            13f,
            if (active) greenColor else redColor,
            true,
            Gravity.START
        )

        card.addView(status)

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val copyButton = makeButton(
            "نسخ",
            Color.rgb(75, 55, 130)
        ) {
            val clipboard =
                getSystemService(Context.CLIPBOARD_SERVICE)
                    as ClipboardManager

            clipboard.setPrimaryClip(
                ClipData.newPlainText("NOVA Code", code)
            )

            showMessage("تم نسخ الرمز")
        }

        val toggleButton = makeButton(
            if (active) "تعطيل" else "تفعيل",
            if (active) Color.rgb(135, 75, 55)
            else Color.rgb(35, 120, 85)
        ) {
            db.collection("access_codes")
                .document(documentId)
                .update("active", !active)
                .addOnSuccessListener {
                    showMessage(
                        if (active) "تم تعطيل الرمز"
                        else "تم تفعيل الرمز"
                    )
                }
                .addOnFailureListener { error ->
                    showMessage(
                        "تعذر تغيير حالة الرمز: ${error.message}"
                    )
                }
        }

        val deleteButton = makeButton(
            "حذف",
            Color.rgb(135, 40, 60)
        ) {
            AlertDialog.Builder(this@AdminActivity)
                .setTitle("حذف الرمز")
                .setMessage(
                    "هل تريد حذف رمز $personName نهائياً؟"
                )
                .setPositiveButton("حذف") { _, _ ->
                    db.collection("access_codes")
                        .document(documentId)
                        .delete()
                        .addOnSuccessListener {
                            showMessage("تم حذف الرمز")
                        }
                        .addOnFailureListener { error ->
                            showMessage(
                                "تعذر حذف الرمز: ${error.message}"
                            )
                        }
                }
                .setNegativeButton("إلغاء", null)
                .show()
        }

        val buttonParams = LinearLayout.LayoutParams(
            0,
            dp(43),
            1f
        ).apply {
            setMargins(dp(3), dp(10), dp(3), 0)
        }

        buttons.addView(copyButton, buttonParams)
        buttons.addView(toggleButton, buttonParams)
        buttons.addView(deleteButton, buttonParams)

        card.addView(buttons)

        codesContainer.addView(
            card,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(12)
            }
        )
    }

    // =====================================================
    // LOAD DEVICES
    // =====================================================

    private fun loadDevices() {
        devicesListener?.remove()

        devicesListener = db.collection("devices")
            .addSnapshotListener { snapshot, error ->

                if (error != null) {
                    showMessage(
                        "خطأ تحميل الأجهزة: ${error.message}"
                    )
                    return@addSnapshotListener
                }

                if (snapshot == null) return@addSnapshotListener

                deviceDocuments = snapshot.documents

                renderDeviceRows()
            }
    }

    // =====================================================
    // RENDER DEVICE LIST
    // =====================================================

    private fun renderDeviceRows() {

        if (!::devicesContainer.isInitialized) return

        devicesContainer.removeAllViews()

        if (deviceDocuments.isEmpty()) {
            devicesContainer.addView(
                makeText(
                    "لا توجد أجهزة مسجلة حتى الآن",
                    14f,
                    mutedColor,
                    false,
                    Gravity.START
                )
            )
            return
        }

        val sortedDevices = deviceDocuments.sortedByDescending {
            it.getTimestamp("lastLoginAt")?.seconds ?: 0L
        }

        for (document in sortedDevices) {

            val personName =
                document.getString("personName") ?: "ضيف NOVA"

            val deviceName =
                document.getString("deviceName") ?: "جهاز غير معروف"

            val code =
                document.getString("code") ?: "غير معروف"

            val timestamp =
                document.getTimestamp("lastLoginAt")

            val lastLogin = if (timestamp != null) {
                SimpleDateFormat(
                    "yyyy-MM-dd  HH:mm",
                    Locale.getDefault()
                ).format(timestamp.toDate())
            } else {
                "لم يسجل وقت الدخول بعد"
            }

            val codeStatus = when {
                !codeStatusMap.containsKey(code) ->
                    "الرمز غير موجود"

                codeStatusMap[code] == true ->
                    "الرمز نشط"

                else ->
                    "الرمز معطّل"
            }

            val statusColor = when (codeStatus) {
                "الرمز نشط" -> greenColor
                "الرمز معطّل" -> redColor
                else -> orangeColor
            }

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(13), dp(14), dp(13))
                background = rounded(
                    cardColor,
                    17,
                    purple,
                    1
                )
            }

            card.addView(
                makeText(
                    "👤 $personName",
                    17f,
                    Color.WHITE,
                    true,
                    Gravity.START
                )
            )

            card.addView(
                makeText(
                    "📱 $deviceName",
                    14f,
                    mutedColor,
                    false,
                    Gravity.START
                )
            )

            card.addView(
                makeText(
                    "🔑 $code",
                    14f,
                    lightPurple,
                    true,
                    Gravity.START
                )
            )

            card.addView(
                makeText(
                    "🕒 آخر دخول: $lastLogin",
                    13f,
                    Color.WHITE,
                    false,
                    Gravity.START
                )
            )

            card.addView(
                makeText(
                    "● $codeStatus",
                    13f,
                    statusColor,
                    true,
                    Gravity.START
                )
            )

            devicesContainer.addView(
                card,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(12)
                }
            )
        }
    }

    // =====================================================
    // MESSAGE
    // =====================================================

    private fun showMessage(message: String) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_LONG
        ).show()
    }

    // =====================================================
    // CLEANUP
    // =====================================================

    override fun onDestroy() {
        codesListener?.remove()
        devicesListener?.remove()

        codesListener = null
        devicesListener = null

        super.onDestroy()
    }
}
