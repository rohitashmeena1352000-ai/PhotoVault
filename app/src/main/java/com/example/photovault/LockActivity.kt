package com.example.photovault

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.AnimationUtils
import android.widget.Button
import android.widget.GridLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat

class LockActivity : AppCompatActivity() {

    private var enteredPin = ""
    private lateinit var dots: List<View>
    private lateinit var tvError: TextView
    private lateinit var tvLockout: TextView
    private lateinit var pinKeypad: GridLayout
    private val handler = Handler(Looper.getMainLooper())
    private var biometricPrompt: BiometricPrompt? = null
    private var isBiometricShown = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_lock)

        CryptoHelper.initialize(this)

        tvError = findViewById(R.id.tvError)
        tvLockout = findViewById(R.id.tvLockout)
        pinKeypad = findViewById(R.id.pinKeypad)

        dots = listOf(
            findViewById(R.id.dot1), findViewById(R.id.dot2),
            findViewById(R.id.dot3), findViewById(R.id.dot4)
        )

        val buttons = mapOf(
            R.id.btn0 to "0", R.id.btn1 to "1", R.id.btn2 to "2",
            R.id.btn3 to "3", R.id.btn4 to "4", R.id.btn5 to "5",
            R.id.btn6 to "6", R.id.btn7 to "7", R.id.btn8 to "8",
            R.id.btn9 to "9"
        )

        buttons.forEach { (id, digit) ->
            findViewById<Button>(id).setOnClickListener { addDigit(digit) }
        }

        findViewById<Button>(R.id.btnDelete).setOnClickListener { deleteDigit() }
        findViewById<Button>(R.id.btnBiometric).setOnClickListener { showBiometric() }

        if (!PinManager.isPinSet(this)) {
            startActivity(Intent(this, SetupPinActivity::class.java))
            finish()
        } else {
            checkLockout()
        }
    }

    override fun onResume() {
        super.onResume()
        showBiometric()
    }

    private fun checkLockout() {
        val remaining = PinManager.getLockoutRemainingMs(this)
        if (remaining > 0) {
            pinKeypad.alpha = 0.5f
            // Disable all child buttons in the GridLayout
            for (i in 0 until pinKeypad.childCount) {
                pinKeypad.getChildAt(i).isEnabled = false
            }
            tvLockout.text = "Too many attempts. Try again in ${formatLockoutTime(remaining)}"
            tvLockout.visibility = View.VISIBLE
            // Reset entered PIN during lockout
            enteredPin = ""
            updateDots()
            handler.postDelayed({ checkLockout() }, 1000)
        } else {
            pinKeypad.alpha = 1f
            for (i in 0 until pinKeypad.childCount) {
                pinKeypad.getChildAt(i).isEnabled = true
            }
            tvLockout.visibility = View.GONE
        }
    }

    private fun formatLockoutTime(ms: Long): String {
        val minutes = ms / 60000
        val seconds = (ms % 60000) / 1000
        return if (minutes > 0) "${minutes}m ${seconds}s" else "${seconds}s"
    }

    private fun addDigit(digit: String) {
        if (enteredPin.length >= 4) return
        enteredPin += digit
        updateDots()
        if (enteredPin.length == 4) checkPin()
    }

    private fun deleteDigit() {
        if (enteredPin.isNotEmpty()) {
            enteredPin = enteredPin.dropLast(1)
            updateDots()
        }
    }

    private fun updateDots() {
        dots.forEachIndexed { i, dot ->
            val filled = i < enteredPin.length
            dot.background = ContextCompat.getDrawable(this,
                if (filled) R.drawable.pin_dot_filled else R.drawable.pin_dot_empty)
            if (filled) {
                dot.animate().scaleX(1.2f).scaleY(1.2f).setDuration(100).start()
            }
        }
    }

    private fun checkPin() {
        if (PinManager.verifyPin(this, enteredPin)) {
            openMain()
        } else {
            tvError.text = "Wrong PIN. Try again."
            tvError.visibility = View.VISIBLE
            shakeError()
            enteredPin = ""
            updateDots()
            checkLockout()
        }
    }

    private fun shakeError() {
        val shake = AnimationUtils.loadAnimation(this, R.anim.shake)
        tvError.startAnimation(shake)
    }

    private fun showBiometric() {
        if (isBiometricShown) return
        
        val biometricManager = BiometricManager.from(this)
        val canAuthenticate = biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK)
        
        if (canAuthenticate != BiometricManager.BIOMETRIC_SUCCESS) return

        val executor = ContextCompat.getMainExecutor(this)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                isBiometricShown = false
                openMain()
            }
            override fun onAuthenticationFailed() {
                isBiometricShown = false
                tvError.text = "Biometric not recognized. Use PIN."
                tvError.visibility = View.VISIBLE
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                isBiometricShown = false
                if (errorCode != BiometricPrompt.ERROR_USER_CANCELED && errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
                    tvError.text = errString
                    tvError.visibility = View.VISIBLE
                }
            }
        }

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Vault")
            .setSubtitle("Use your fingerprint or face")
            .setNegativeButtonText("Use PIN")
            .setConfirmationRequired(false)
            .build()

        val prompt = BiometricPrompt(this, executor, callback)
        biometricPrompt = prompt
        prompt.authenticate(promptInfo)
        isBiometricShown = true
    }

    private fun openMain() {
        handler.removeCallbacksAndMessages(null)
        startActivity(Intent(this, MainActivity::class.java))
        overridePendingTransition(R.anim.fade_in, R.anim.fade_out)
        finish()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacksAndMessages(null)
        biometricPrompt?.cancelAuthentication()
        isBiometricShown = false
    }
}