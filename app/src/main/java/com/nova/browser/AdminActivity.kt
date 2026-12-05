
package com.nova.browser

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.*
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import java.security.SecureRandom

class AdminActivity : Activity() {

    private lateinit var auth: FirebaseAuth
    private val db = FirebaseFirestore.getInstance()
    private lateinit var codesContainer: LinearLayout
    private var codesListener: ListenerRegistration? = null

    companion object {
        private const val REQUEST_GOOGLE_SIGN_IN = 1001
        private const val ADMIN_EMAIL = "am9086586@gmail.com"
    }

    private val random = SecureRandom()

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

    private fun showLoginScreen() {
        val layout = createLayout()

        layout.addView(makeText("NOVA ADMIN", 28f))
        layout.addView(makeText("تسجيل دخول المسؤول", 17f))

        val loginButton = Button(this).apply {
            text = "تسجيل الدخول باستخدام Google"
            setOnClickListener {
                startGoogleLogin()
            }
        }

        layout.addView(loginButton)
        setContentView(layout)
    }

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

        if (data == null) {
            showMessage("لم تصل نتيجة Google")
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

    private fun showAdminScreen() {
        codesListener?.remove()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP
            setPadding(25, 25, 25, 25)
            setBackgroundColor(0xFF07050E.toInt())
        }

        root.addView(makeText("NOVA ADMIN", 28f))
        root.addView(makeText(ADMIN_EMAIL, 14f))
        root.addView(makeText("إدارة رموز الدخول", 21f))

        val addButton = Button(this).apply {
            text = "إنشاء رمز دخول جديد"
            setOnClickListener {
                createAccessCode()
            }
        }

        root.addView(addButton)

        val scroll = ScrollView(this)

        codesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        scroll.addView(codesContainer)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        val logoutButton = Button(this).apply {
            text = "تسجيل الخروج"

            setOnClickListener {
                codesListener?.remove()
                auth.signOut()

                GoogleSignIn.getClient(
                    this@AdminActivity,
                    GoogleSignInOptions.Builder(
                        GoogleSignInOptions.DEFAULT_SIGN_IN
                    ).build()
                ).signOut()

                showLoginScreen()
            }
        }

        root.addView(logoutButton)

        setContentView(root)

        loadAccessCodes()
    }

    private fun generateAccessCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

        val value = (1..10).map {
            chars[random.nextInt(chars.length)]
        }.joinToString("")

        return "NOVA-$value"
    }

    // إنشاء رمز مع اسم الشخص
    private fun createAccessCode() {

        val nameInput = EditText(this).apply {
            hint = "اكتب اسم الشخص"
            setSingleLine(true)
            textSize = 16f
        }

        AlertDialog.Builder(this)
            .setTitle("إنشاء رمز دخول")
            .setMessage("اكتب اسم صاحب الرمز")
            .setView(nameInput)
            .setPositiveButton("إنشاء") { _, _ ->

                val personName =
                    nameInput.text.toString().trim()

                if (personName.isBlank()) {
                    showMessage("اكتب اسم الشخص أولاً")
                    return@setPositiveButton
                }

                val code = generateAccessCode()

                val data = hashMapOf(
                    "code" to code,
                    "personName" to personName,
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp()
                )

                db.collection("access_codes")
                    .document(code)
                    .set(data)
                    .addOnSuccessListener {
                        showMessage(
                            "تم إنشاء رمز $personName"
                        )
                    }
                    .addOnFailureListener {
                        showMessage(
                            "فشل إنشاء الرمز: ${it.message}"
                        )
                    }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    // تحميل الرموز من Firestore
    private fun loadAccessCodes() {

        codesListener = db.collection("access_codes")
            .addSnapshotListener { snapshot, error ->

                if (error != null) {
                    showMessage(
                        "خطأ تحميل الرموز: ${error.message}"
                    )
                    return@addSnapshotListener
                }

                codesContainer.removeAllViews()

                if (snapshot == null || snapshot.isEmpty) {
                    codesContainer.addView(
                        makeText(
                            "لا توجد رموز دخول حالياً",
                            16f
                        )
                    )
                    return@addSnapshotListener
                }

                for (document in snapshot.documents) {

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

    // عرض بطاقة الرمز
    private fun addCodeRow(
        documentId: String,
        code: String,
        active: Boolean,
        personName: String
    ) {

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(10, 15, 10, 15)
        }

        row.addView(
            makeText(personName, 19f)
        )

        row.addView(
            makeText(code, 17f)
        )

        val status = makeText(
            if (active) "الحالة: مفعّل"
            else "الحالة: معطّل",
            14f
        )

        row.addView(status)

        val toggleButton = Button(this).apply {
            text = if (active) {
                "تعطيل الرمز"
            } else {
                "تفعيل الرمز"
            }

            setOnClickListener {

                db.collection("access_codes")
                    .document(documentId)
                    .update("active", !active)
                    .addOnFailureListener {
                        showMessage("تعذر تغيير الحالة")
                    }
            }
        }

        val deleteButton = Button(this).apply {
            text = "حذف الرمز"

            setOnClickListener {

                AlertDialog.Builder(this@AdminActivity)
                    .setTitle("حذف الرمز")
                    .setMessage(
                        "هل تريد حذف رمز $personName؟"
                    )
                    .setPositiveButton("حذف") { _, _ ->

                        db.collection("access_codes")
                            .document(documentId)
                            .delete()
                            .addOnSuccessListener {
                                showMessage("تم حذف الرمز")
                            }
                            .addOnFailureListener {
                                showMessage("تعذر حذف الرمز")
                            }
                    }
                    .setNegativeButton("إلغاء", null)
                    .show()
            }
        }

        row.addView(toggleButton)
        row.addView(deleteButton)

        val divider = View(this).apply {
            setBackgroundColor(0xFF673AB7.toInt())
        }

        codesContainer.addView(row)

        codesContainer.addView(
            divider,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                2
            )
        )
    }

    private fun createLayout(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(35, 35, 35, 35)
            setBackgroundColor(0xFF07050E.toInt())
        }
    }

    private fun makeText(
        value: String,
        size: Float
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(10, 15, 10, 15)
        }
    }

    private fun showMessage(message: String) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_LONG
        ).show()
    }

    override fun onDestroy() {
        codesListener?.remove()
        super.onDestroy()
    }
}
