
package com.nova.browser

import android.app.Activity
import android.os.Bundle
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
import android.content.Intent

class AdminActivity : Activity() {

    private lateinit var auth: FirebaseAuth

    private val googleLauncher =
        registerForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
        ) { result ->

            if (result.resultCode != RESULT_OK) {
                showMessage("تم إلغاء تسجيل الدخول")
                return@registerForActivityResult
            }

            val task = GoogleSignIn.getSignedInAccountFromIntent(
                result.data
            )

            try {
                val account = task.getResult(ApiException::class.java)
                val idToken = account.idToken

                if (idToken == null) {
                    showMessage("تعذر الحصول على رمز Google")
                    return@registerForActivityResult
                }

                val credential =
                    GoogleAuthProvider.getCredential(idToken, null)

                auth.signInWithCredential(credential)
                    .addOnCompleteListener { login ->

                        if (!login.isSuccessful) {
                            showMessage("فشل تسجيل الدخول")
                            return@addOnCompleteListener
                        }

                        val user = auth.currentUser

                        if (
                            user?.email == "am9086586@gmail.com" &&
                            user.isEmailVerified
                        ) {
                            showAdminScreen()
                        } else {
                            auth.signOut()
                            showMessage("هذا الحساب ليس حساب الأدمن")
                        }
                    }

            } catch (e: ApiException) {
                showMessage("تعذر تسجيل الدخول باستخدام Google")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        auth = FirebaseAuth.getInstance()

        val user = auth.currentUser

        if (
            user?.email == "am9086586@gmail.com" &&
            user.isEmailVerified
        ) {
            showAdminScreen()
        } else {
            showLoginScreen()
        }
    }

    private fun showLoginScreen() {
        val layout = createLayout()

        val title = TextView(this).apply {
            text = "NOVA ADMIN"
            textSize = 27f
            setTextColor(0xFFA641FF.toInt())
            gravity = Gravity.CENTER
        }

        val button = Button(this).apply {
            text = "تسجيل الدخول بحساب Google"
            setOnClickListener {
                startGoogleLogin()
            }
        }

        layout.addView(title)
        layout.addView(button)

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

            googleLauncher.launch(client.signInIntent)

        } catch (e: Exception) {
            showMessage("تعذر إعداد تسجيل الدخول: ${e.message}")
        }
    }

    private fun showAdminScreen() {
        val layout = createLayout()

        val title = TextView(this).apply {
            text = "لوحة تحكم NOVA"
            textSize = 25f
            setTextColor(0xFFA641FF.toInt())
            gravity = Gravity.CENTER
        }

        val account = TextView(this).apply {
            text = "تم تسجيل دخول الأدمن"
            textSize = 17f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
        }

        val logout = Button(this).apply {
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

        layout.addView(title)
        layout.addView(account)
        layout.addView(logout)

        setContentView(layout)
    }

    private fun createLayout(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(30, 30, 30, 30)
            setBackgroundColor(0xFF07050E.toInt())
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
