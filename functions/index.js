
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
import android.view.ViewGroup
import android.widget.*
import android.text.InputType

import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.functions.FirebaseFunctions

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AdminActivity : Activity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var functions: FirebaseFunctions

    private lateinit var codesContainer: LinearLayout
    private lateinit var statsContainer: LinearLayout
    private lateinit var maintenanceText: TextView
    private lateinit var updateText: TextView

    // Maintenance settings
    private var maintenanceEnabled = false
    private var maintenanceMessage =
        "التطبيق تحت الصيانة، حاول لاحقاً."

    // Force update settings
    private var forceUpdateEnabled = false
    private var latestVersionCode = 1
    private var latestVersionName = "1.0.0"
    private var downloadUrl = ""
    private var updateMessage =
        "يرجى تحديث التطبيق للمتابعة."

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
        private const val REGION = "europe-west1"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        auth = FirebaseAuth.getInstance()
        functions = FirebaseFunctions.getInstance(REGION)

        val user = auth.currentUser

        if (
            user != null &&
            user.email.equals(ADMIN_EMAIL, ignoreCase = true) &&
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

    // =================================================
    // LOGIN SCREEN
    // =================================================

    private fun showLoginScreen() {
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
            makeText("لوحة التحكم والإدارة", 15f, mutedColor)
        )

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(20), dp(18), dp(20))
            background = rounded(cardColor, 20)
        }

        card.addView(
            makeText("تسجيل دخول المسؤول", 19f, Color.WHITE, true)
        )

        card.addView(
            makeText(
                "هذه المنطقة مخصصة لمسؤول NOVA فقط",
                13f,
                mutedColor
            )
        )

        card.addView(
            makeButton("الدخول باستخدام Google", purple) {
                startGoogleLogin()
            },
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
            makeText("NOVA BROWSER • ADMIN PANEL", 11f, mutedColor)
        )

        setContentView(root)
    }

    // =================================================
    // GOOGLE LOGIN
    // =================================================

    private fun googleOptions(): GoogleSignInOptions {
        return GoogleSignInOptions.Builder(
            GoogleSignInOptions.DEFAULT_SIGN_IN
        )
            .requestEmail()
            .requestIdToken(
                getString(R.string.default_web_client_id)
            )
            .build()
    }

    private fun startGoogleLogin() {
        try {
            val client = GoogleSignIn.getClient(
                this,
                googleOptions()
            )

            client.signOut().addOnCompleteListener {
                if (isFinishing || isDestroyed) return@addOnCompleteListener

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

        if (data == null) {
            showMessage("لم تصل بيانات Google.")
            return
        }

        try {
            val task =
                GoogleSignIn.getSignedInAccountFromIntent(data)

            val account = task.getResult(ApiException::class.java)
            val idToken = account.idToken

            if (idToken.isNullOrBlank()) {
                showMessage("رمز Google فارغ. راجع إعدادات OAuth.")
                return
            }

            val credential =
                GoogleAuthProvider.getCredential(idToken, null)

            auth.signInWithCredential(credential)
                .addOnCompleteListener { result ->

                    if (isFinishing || isDestroyed) return@addOnCompleteListener

                    if (!result.isSuccessful) {
                        showMessage(
                            "خطأ Firebase: ${result.exception?.message}"
                        )
                        return@addOnCompleteListener
                    }

                    val user = auth.currentUser

                    if (
                        user?.email.equals(
                            ADMIN_EMAIL,
                            ignoreCase = true
                        ) &&
                        user?.isEmailVerified == true
                    ) {
                        showAdminScreen()
                    } else {
                        val email = user?.email ?: "غير معروف"
                        auth.signOut()

                        showMessage(
                            "هذا الحساب غير مصرح له: $email"
                        )

                        showLoginScreen()
                    }
                }

        } catch (e: ApiException) {
            showMessage(
                "خطأ Google رقم ${e.statusCode}: ${e.status.statusMessage}"
            )
        } catch (e: Exception) {
            showMessage("خطأ: ${e.message}")
        }
    }

    // =================================================
    // ADMIN SCREEN
    // =================================================

    private fun showAdminScreen() {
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

        // MAINTENANCE CARD

        val maintenanceCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(cardColor, 17)
        }

        maintenanceCard.addView(
            makeText(
                "وضع صيانة التطبيق",
                17f,
                Color.WHITE,
                true,
                Gravity.START
            )
        )

        maintenanceText = makeText(
            "جاري تحميل حالة الصيانة...",
            13f,
            orangeColor,
            true,
            Gravity.START
        )

        maintenanceCard.addView(maintenanceText)

        maintenanceCard.addView(
            makeButton("تغيير وضع الصيانة", Color.rgb(95, 65, 145)) {
                showMaintenanceDialog()
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(45)
            ).apply {
                topMargin = dp(8)
            }
        )

        root.addView(
            maintenanceCard,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(12)
            }
        )

        // FORCE UPDATE CARD

        val updateCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(cardColor, 17)
        }

        updateCard.addView(
            makeText(
                "التحديث الإجباري",
                17f,
                Color.WHITE,
                true,
                Gravity.START
            )
        )

        updateText = makeText(
            "جاري تحميل حالة التحديث...",
            13f,
            orangeColor,
            true,
            Gravity.START
        )

        updateCard.addView(updateText)

        updateCard.addView(
            makeButton("إعدادات التحديث", Color.rgb(75, 65, 145)) {
                showForceUpdateDialog()
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(45)
            ).apply {
                topMargin = dp(8)
            }
        )

        root.addView(
            updateCard,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(12)
            }
        )

        // CREATE ACCESS CODE

        root.addView(
            makeButton("+ إنشاء رمز دخول جديد", purple) {
                createAccessCode()
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(53)
            ).apply {
                topMargin = dp(12)
                bottomMargin = dp(12)
            }
        )

        // REFRESH DATA

        root.addView(
            makeButton("تحديث البيانات", Color.rgb(65, 65, 100)) {
                loadAccessCodes()
                loadAppStatus()
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(45)
            ).apply {
                bottomMargin = dp(12)
            }
        )

        val scroll = ScrollView(this).apply {
            isFillViewport = true
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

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
        scroll.addView(content)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        root.addView(
            makeButton("تسجيل الخروج", Color.rgb(75, 35, 55)) {
                auth.signOut()

                GoogleSignIn.getClient(
                    this,
                    googleOptions()
                ).signOut().addOnCompleteListener {
                    if (!isFinishing && !isDestroyed) {
                        showLoginScreen()
                    }
                }
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(48)
            ).apply {
                topMargin = dp(12)
            }
        )

        setContentView(root)

        loadAccessCodes()
        loadAppStatus()
    }

    // =================================================
    // CALLABLE FUNCTION HELPER
    // =================================================

    private fun callFunction(
        name: String,
        data: Map<String, Any> = emptyMap(),
        onFailure: (() -> Unit)? = null,
        onSuccess: (Map<*, *>) -> Unit
    ) {
        functions
            .getHttpsCallable(name)
            .call(data)
            .addOnSuccessListener { result ->

                if (isFinishing || isDestroyed) return@addOnSuccessListener

                val response = result.data as? Map<*, *>

                if (response == null) {
                    showMessage("استجابة غير صحيحة من السيرفر.")
                    onFailure?.invoke()
                } else {
                    onSuccess(response)
                }
            }
            .addOnFailureListener { error ->

                if (isFinishing || isDestroyed) return@addOnFailureListener

                showMessage(
                    "خطأ في $name: ${error.message}"
                )

                onFailure?.invoke()
            }
    }

    // =================================================
    // STATISTICS
    // =================================================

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

        card.addView(makeText(number, 23f, color, true))
        card.addView(makeText(title, 12f, mutedColor))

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

    // =================================================
    // CREATE ACCESS CODE
    // =================================================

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
            val button =
                dialog.getButton(AlertDialog.BUTTON_POSITIVE)

            button.setOnClickListener {

                val personName =
                    nameInput.text.toString().trim()

                if (personName.isBlank()) {
                    showMessage("اكتب اسم الشخص أولاً")
                    return@setOnClickListener
                }

                button.isEnabled = false
                button.text = "جاري الإنشاء..."

                callFunction(
                    "createAccessCode",
                    mapOf("personName" to personName),
                    onFailure = {
                        if (dialog.isShowing) {
                            button.isEnabled = true
                            button.text = "إنشاء"
                        }
                    }
                ) { response ->

                    val code = response["code"] as? String

                    if (code.isNullOrBlank()) {
                        button.isEnabled = true
                        button.text = "إنشاء"
                        showMessage("السيرفر لم يرجع رمزاً.")
                        return@callFunction
                    }

                    dialog.dismiss()
                    showCreatedCode(code, personName)
                    loadAccessCodes()
                }
            }
        }

        dialog.show()
    }

    private fun showCreatedCode(
        code: String,
        personName: String
    ) {
        AlertDialog.Builder(this)
            .setTitle("تم إنشاء الرمز")
            .setMessage(
                "الاسم: $personName\n\n" +
                    "رمز الدخول:\n$code\n\n" +
                    "احتفظ بالرمز وأرسله لصاحبه.\n" +
                    "لن تتمكن من استرجاعه من القائمة لاحقاً."
            )
            .setPositiveButton("نسخ الرمز") { _, _ ->
                copyCode(code)
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    // =================================================
    // LOAD ACCESS CODES
    // =================================================

    private fun loadAccessCodes() {
        if (!::codesContainer.isInitialized) return

        codesContainer.removeAllViews()

        codesContainer.addView(
            makeText(
                "جاري تحميل الرموز...",
                14f,
                mutedColor
            )
        )

        callFunction("listAccessCodes") { response ->

            if (!::codesContainer.isInitialized) return@callFunction

            codesContainer.removeAllViews()

            val codes = response["codes"] as? List<*>
                ?: emptyList<Any>()

            val documents = codes.mapNotNull {
                it as? Map<*, *>
            }

            val total = documents.size

            val activeCount = documents.count {
                it["active"] == true
            }

            updateStats(
                total,
                activeCount,
                total - activeCount
            )

            if (documents.isEmpty()) {
                codesContainer.addView(
                    makeText(
                        "لا توجد رموز دخول حالياً",
                        15f,
                        mutedColor
                    )
                )
                return@callFunction
            }

            for (document in documents) {
                addCodeRow(document)
            }
        }
    }

    // =================================================
    // ACCESS CODE CARD
    // =================================================

    private fun addCodeRow(document: Map<*, *>) {

        val code = document["code"] as? String ?: ""
        val codeId = document["id"] as? String ?: ""

        val personName =
            document["personName"] as? String ?: "بدون اسم"

        val active = document["active"] == true
        val uid = document["uid"] as? String

        val createdAt =
            (document["createdAt"] as? Number)?.toLong()

        val activatedAt =
            (document["activatedAt"] as? Number)?.toLong()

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

        card.addView(
            makeText(
                if (code.isNotBlank()) {
                    code
                } else {
                    "الرمز مخفي للحماية — تم عرضه عند الإنشاء"
                },
                13f,
                lightPurple,
                true,
                Gravity.START
            )
        )

        card.addView(
            makeText(
                if (active) "● مفعّل" else "● معطّل",
                13f,
                if (active) greenColor else redColor,
                true,
                Gravity.START
            )
        )

        card.addView(
            makeText(
                if (uid.isNullOrBlank()) {
                    "الجهاز: لم يتم ربطه بعد"
                } else {
                    "الجهاز: مرتبط بجهاز واحد"
                },
                12f,
                mutedColor,
                false,
                Gravity.START
            )
        )

        if (createdAt != null) {
            card.addView(
                makeText(
                    "تاريخ الإنشاء: ${formatDate(createdAt)}",
                    12f,
                    mutedColor,
                    false,
                    Gravity.START
                )
            )
        }

        if (activatedAt != null) {
            card.addView(
                makeText(
                    "تاريخ الربط: ${formatDate(activatedAt)}",
                    12f,
                    mutedColor,
                    false,
                    Gravity.START
                )
            )
        }

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val copyButton = makeButton(
            "نسخ",
            Color.rgb(75, 55, 130)
        ) {
            if (code.isNotBlank()) {
                copyCode(code)
            } else {
                showMessage(
                    "هذا الرمز لا يمكن استرجاعه. استخدم الرمز الذي تم نسخه عند إنشائه."
                )
            }
        }

        if (code.isBlank()) {
            copyButton.alpha = 0.55f
        }

        val toggleButton = makeButton(
            if (active) "تعطيل" else "تفعيل",
            if (active) Color.rgb(135, 75, 55)
            else Color.rgb(35, 120, 85)
        ) {
            changeCodeStatus(codeId, code, !active)
        }

        val logsButton = makeButton(
            "السجل",
            Color.rgb(65, 80, 130)
        ) {
            loadCodeLogs(codeId, code, personName)
        }

        val deleteButton = makeButton(
            "حذف",
            Color.rgb(135, 40, 60)
        ) {
            confirmDeleteCode(codeId, code, personName)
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
        buttons.addView(logsButton, buttonParams)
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

    // =================================================
    // CODE FUNCTION ARGUMENT
    // =================================================

    private fun codeArguments(
        codeId: String,
        code: String
    ): Map<String, Any> {
        return if (codeId.matches(Regex("^[a-fA-F0-9]{64}$"))) {
            mapOf("codeId" to codeId)
        } else {
            mapOf("code" to code)
        }
    }

    // =================================================
    // CHANGE CODE STATUS
    // =================================================

    private fun changeCodeStatus(
        codeId: String,
        code: String,
        active: Boolean
    ) {
        val data = HashMap(codeArguments(codeId, code))
        data["active"] = active

        callFunction(
            "setCodeStatus",
            data
        ) {
            showMessage(
                if (active) "تم تفعيل الرمز"
                else "تم تعطيل الرمز"
            )

            loadAccessCodes()
        }
    }

    // =================================================
    // DELETE CODE
    // =================================================

    private fun confirmDeleteCode(
        codeId: String,
        code: String,
        personName: String
    ) {
        AlertDialog.Builder(this)
            .setTitle("حذف الرمز")
            .setMessage(
                "هل تريد حذف رمز $personName وسجل دخوله نهائياً؟"
            )
            .setPositiveButton("حذف") { _, _ ->

                callFunction(
                    "deleteAccessCode",
                    codeArguments(codeId, code)
                ) {
                    showMessage("تم حذف الرمز وسجل دخوله")
                    loadAccessCodes()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    // =================================================
    // LOGIN LOGS
    // =================================================

    private fun loadCodeLogs(
        codeId: String,
        code: String,
        personName: String
    ) {
        showMessage("جاري تحميل سجل الدخول...")

        callFunction(
            "getCodeLoginLogs",
            codeArguments(codeId, code)
        ) { response ->

            val logs = response["logs"] as? List<*>
                ?: emptyList<Any>()

            val builder = StringBuilder()

            builder.append("صاحب الرمز: ")
                .append(personName)
                .append("\n")
                .append("عدد مرات الدخول: ")
                .append(logs.size)
                .append("\n\n")

            if (logs.isEmpty()) {
                builder.append("لا توجد عمليات دخول مسجلة.")
            } else {
                logs.forEachIndexed { index, item ->

                    val log = item as? Map<*, *>
                        ?: return@forEachIndexed

                    val deviceName =
                        log["deviceName"] as? String
                            ?: "جهاز غير معروف"

                    val name =
                        log["personName"] as? String
                            ?: personName

                    val uid =
                        log["uid"] as? String
                            ?: "غير معروف"

                    val time =
                        (log["loggedAt"] as? Number)?.toLong()

                    builder.append("الدخول رقم ")
                        .append(index + 1)
                        .append("\n")

                    builder.append("الاسم: ")
                        .append(name)
                        .append("\n")

                    builder.append("الجهاز: ")
                        .append(deviceName)
                        .append("\n")

                    builder.append("UID: ")
                        .append(uid)
                        .append("\n")

                    builder.append("التاريخ: ")
                        .append(
                            if (time != null) formatDate(time)
                            else "غير متوفر"
                        )
                        .append("\n\n")
                }
            }

            val textView = TextView(this).apply {
                text = builder.toString()
                textSize = 13f
                setTextColor(Color.WHITE)
                setPadding(dp(16), dp(12), dp(16), dp(12))
            }

            val scroll = ScrollView(this).apply {
                addView(textView)
            }

            AlertDialog.Builder(this)
                .setTitle("سجل الدخول")
                .setView(scroll)
                .setPositiveButton("إغلاق", null)
                .show()
        }
    }

    // =================================================
    // MAINTENANCE
    // =================================================

    private fun loadAppStatus() {
        callFunction("getAppStatus") { response ->

            maintenanceEnabled =
                response["maintenanceEnabled"] == true

            maintenanceMessage =
                response["maintenanceMessage"] as? String
                    ?: "التطبيق تحت الصيانة، حاول لاحقاً."

            forceUpdateEnabled =
                response["forceUpdateEnabled"] == true

            latestVersionCode =
                (response["latestVersionCode"] as? Number)
                    ?.toInt() ?: 1

            latestVersionName =
                response["latestVersionName"] as? String
                    ?: "1.0.0"

            downloadUrl =
                response["downloadUrl"] as? String ?: ""

            updateMessage =
                response["updateMessage"] as? String
                    ?: "يرجى تحديث التطبيق للمتابعة."

            updateMaintenanceText()
            updateForceUpdateText()
        }
    }

    private fun updateMaintenanceText() {
        if (!::maintenanceText.isInitialized) return

        maintenanceText.text =
            if (maintenanceEnabled) {
                "● الصيانة مفعّلة"
            } else {
                "● التطبيق يعمل بشكل طبيعي"
            }

        maintenanceText.setTextColor(
            if (maintenanceEnabled) redColor
            else greenColor
        )
    }

    private fun showMaintenanceDialog() {
        val messageInput = EditText(this).apply {
            hint = "رسالة الصيانة"
            setText(maintenanceMessage)
            setTextColor(Color.WHITE)
            setHintTextColor(mutedColor)
            background = rounded(cardColor, 12)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle(
                if (maintenanceEnabled) {
                    "إيقاف وضع الصيانة"
                } else {
                    "تشغيل وضع الصيانة"
                }
            )
            .setMessage(
                "الحالة الحالية: ${
                    if (maintenanceEnabled) "مفعّلة" else "متوقفة"
                }"
            )
            .setView(messageInput)
            .setPositiveButton("حفظ", null)
            .setNegativeButton("إلغاء", null)
            .create()

        dialog.setOnShowListener {
            val button =
                dialog.getButton(AlertDialog.BUTTON_POSITIVE)

            button.setOnClickListener {

                val newMessage =
                    messageInput.text.toString().trim()

                val newStatus = !maintenanceEnabled

                button.isEnabled = false
                button.text = "جاري الحفظ..."

                callFunction(
                    "setMaintenanceMode",
                    mapOf(
                        "enabled" to newStatus,
                        "message" to newMessage
                    ),
                    onFailure = {
                        if (dialog.isShowing) {
                            button.isEnabled = true
                            button.text = "حفظ"
                        }
                    }
                ) {
                    dialog.dismiss()

                    showMessage(
                        if (newStatus) {
                            "تم تشغيل الصيانة"
                        } else {
                            "تم إيقاف الصيانة"
                        }
                    )

                    loadAppStatus()
                }
            }
        }

        dialog.show()
    }

    // =================================================
    // FORCE UPDATE
    // =================================================

    private fun updateForceUpdateText() {
        if (!::updateText.isInitialized) return

        updateText.text = if (forceUpdateEnabled) {
            "● التحديث الإجباري مفعّل\n" +
                "الإصدار المطلوب: $latestVersionName\n" +
                "رقم الإصدار: $latestVersionCode"
        } else {
            "● التحديث الإجباري متوقف\n" +
                "آخر إصدار محدد: $latestVersionName"
        }

        updateText.setTextColor(
            if (forceUpdateEnabled) orangeColor
            else greenColor
        )
    }

    private fun showForceUpdateDialog() {

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
        }

        fun createField(
            hintText: String,
            value: String,
            number: Boolean = false
        ): EditText {
            return EditText(this).apply {
                hint = hintText
                setText(value)
                textSize = 14f
                setSingleLine(true)
                setTextColor(Color.WHITE)
                setHintTextColor(mutedColor)
                background = rounded(cardColor, 12)
                setPadding(dp(12), dp(10), dp(12), dp(10))

                if (number) {
                    inputType = InputType.TYPE_CLASS_NUMBER
                }

                container.addView(
                    this,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(50)
                    ).apply {
                        bottomMargin = dp(9)
                    }
                )
            }
        }

        val versionCodeInput = createField(
            "رقم الإصدار مثل 2",
            latestVersionCode.toString(),
            true
        )

        val versionNameInput = createField(
            "اسم الإصدار مثل 1.1.0",
            latestVersionName
        )

        val urlInput = createField(
            "رابط تحميل التطبيق HTTPS",
            downloadUrl
        )

        val messageInput = createField(
            "رسالة التحديث",
            updateMessage
        )

        val dialog = AlertDialog.Builder(this)
            .setTitle("إعدادات التحديث الإجباري")
            .setView(container)
            .setPositiveButton("حفظ وتفعيل", null)
            .setNeutralButton("إيقاف التحديث", null)
            .setNegativeButton("إلغاء", null)
            .create()

        dialog.setOnShowListener {

            val enableButton =
                dialog.getButton(AlertDialog.BUTTON_POSITIVE)

            val disableButton =
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL)

            enableButton.setOnClickListener {
                saveForceUpdateSettings(
                    true,
                    versionCodeInput.text.toString(),
                    versionNameInput.text.toString(),
                    urlInput.text.toString(),
                    messageInput.text.toString(),
                    enableButton,
                    disableButton,
                    dialog
                )
            }

            disableButton.setOnClickListener {
                saveForceUpdateSettings(
                    false,
                    versionCodeInput.text.toString(),
                    versionNameInput.text.toString(),
                    urlInput.text.toString(),
                    messageInput.text.toString(),
                    enableButton,
                    disableButton,
                    dialog
                )
            }
        }

        dialog.show()
    }

    private fun saveForceUpdateSettings(
        enabled: Boolean,
        versionCodeValue: String,
        versionNameValue: String,
        urlValue: String,
        messageValue: String,
        enableButton: Button,
        disableButton: Button,
        dialog: AlertDialog
    ) {
        val versionCode = versionCodeValue.trim().toIntOrNull()
        val versionName = versionNameValue.trim()
        val url = urlValue.trim()
        val message = messageValue.trim()

        if (versionCode == null || versionCode < 1) {
            showMessage("رقم الإصدار غير صحيح")
            return
        }

        if (versionName.isBlank() || versionName.length > 30) {
            showMessage("اسم الإصدار غير صحيح")
            return
        }

        if (
            !url.startsWith("https://", ignoreCase = true) ||
            url.length > 2048
        ) {
            showMessage("يجب إدخال رابط تحميل HTTPS صحيح")
            return
        }

        enableButton.isEnabled = false
        disableButton.isEnabled = false

        callFunction(
            "setForceUpdate",
            mapOf(
                "enabled" to enabled,
                "versionCode" to versionCode,
                "versionName" to versionName,
                "downloadUrl" to url,
                "message" to message
            ),
            onFailure = {
                if (dialog.isShowing) {
                    enableButton.isEnabled = true
                    disableButton.isEnabled = true
                }
            }
        ) {

            forceUpdateEnabled = enabled
            latestVersionCode = versionCode
            latestVersionName = versionName
            downloadUrl = url
            updateMessage = message

            updateForceUpdateText()

            dialog.dismiss()

            showMessage(
                if (enabled) {
                    "تم تفعيل التحديث الإجباري"
                } else {
                    "تم إيقاف التحديث الإجباري"
                }
            )
        }
    }

    // =================================================
    // CLIPBOARD
    // =================================================

    private fun copyCode(code: String) {
        if (code.isBlank()) {
            showMessage("لا يوجد رمز قابل للنسخ.")
            return
        }

        val clipboard =
            getSystemService(Context.CLIPBOARD_SERVICE)
                as ClipboardManager

        clipboard.setPrimaryClip(
            ClipData.newPlainText("NOVA Code", code)
        )

        showMessage("تم نسخ الرمز")
    }

    // =================================================
    // DATE FORMAT
    // =================================================

    private fun formatDate(milliseconds: Long): String {
        return SimpleDateFormat(
            "yyyy-MM-dd  HH:mm:ss",
            Locale.getDefault()
        ).format(Date(milliseconds))
    }

    // =================================================
    // MESSAGE
    // =================================================

    private fun showMessage(message: String) {
        if (isFinishing || isDestroyed) return

        Toast.makeText(
            this,
            message,
            Toast.LENGTH_LONG
        ).show()
    }
}
