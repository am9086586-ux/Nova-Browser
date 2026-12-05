
package com.nova.browser

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider

class AdminActivity : Activity() {

    private lateinit var auth: FirebaseAuth

    companion object {
        private const val REQUEST_GOOGLE_SIGN_IN = 1001
        private const val ADMIN_EMAIL = "am9086586@gmail.com"
    }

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
            showMessage("خطأ في بدء Google: ${e.message}")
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
            showMessage("لم تصل نتيجة Google. الرمز: $resultCode")
            return
        }

        try {
            val task = GoogleSignIn.getSignedInAccountFromIntent(data)

            val account = task.getResult(ApiException::class.java)

            val idToken = account.idToken

            if (idToken.isNullOrBlank()) {
                showMessage("رمز Google فارغ. راجع Web Client ID")
                return
            }

            val credential =
                GoogleAuthProvider.getCredential(idToken, null)

            auth.signInWithCredential(credential)
                .addOnCompleteListener { result ->

                    if (!result.isSuccessful) {
                        val error = result.exception?.message
                            ?: "خطأ غير معروف"

                        showMessage("خطأ Firebase: $error")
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
            showMessage(
                "خطأ Google رقم ${e.statusCode}: ${e.status.message}"
            )
        } catch (e: Exception) {
            showMessage("خطأ: ${e.message}")
        }
    }

    private fun showAdminScreen() {
        val layout = createLayout()

        layout.addView(makeText("NOVA ADMIN", 27f))
        layout.addView(
            makeText("تم تسجيل دخول الأدمن بنجاح", 18f)
        )
        layout.addView(makeText(ADMIN_EMAIL, 14f))

        val logoutButton = Button(this).apply {
            text = "تسجيل الخروج"

            setOnClickListener {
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

        layout.addView(logoutButton)
        setContentView(layout)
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
}
