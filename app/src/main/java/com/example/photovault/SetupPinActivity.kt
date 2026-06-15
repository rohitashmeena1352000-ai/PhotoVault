package com.example.photovault

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.animation.AnimationUtils
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.textfield.TextInputLayout

class SetupPinActivity : AppCompatActivity() {

    private lateinit var tvStep: TextView
    private lateinit var etPin: EditText
    private lateinit var etConfirmPin: EditText
    private lateinit var tilConfirmPin: TextInputLayout
    private lateinit var btnNext: Button
    private lateinit var tvError: TextView
    private var firstPin = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_setup_pin)

        tvStep = findViewById(R.id.tvStep)
        etPin = findViewById(R.id.etPin)
        etConfirmPin = findViewById(R.id.etConfirmPin)
        tilConfirmPin = findViewById(R.id.tilConfirmPin)
        btnNext = findViewById(R.id.btnNext)
        tvError = findViewById(R.id.tvError)

        etPin.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                validateInput()
            }
        })

        etConfirmPin.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                validateInput()
            }
        })

        btnNext.setOnClickListener { onNextClick() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (firstPin.isEmpty()) {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                } else {
                    firstPin = ""
                    tvStep.text = "Create PIN"
                    etPin.text.clear()
                    etConfirmPin.text.clear()
                    tilConfirmPin.visibility = View.GONE
                    etPin.hint = "Enter PIN (min 4 digits)"
                    btnNext.text = "Next"
                    tvError.visibility = View.GONE
                }
            }
        })
    }

    private fun validateInput() {
        val pin = etPin.text.toString()
        val isValid = if (firstPin.isEmpty()) {
            // Step 1: only need 4+ digits
            pin.length >= 4
        } else {
            // Step 2: confirm must match the FIRST pin entered
            val confirm = etConfirmPin.text.toString()
            pin.length >= 4 && pin == firstPin
        }
        btnNext.isEnabled = isValid
        btnNext.alpha = if (isValid) 1f else 0.5f
    }

    private fun onNextClick() {
        val pin = etPin.text.toString()
        if (firstPin.isEmpty()) {
            // Step 1: store the PIN, show confirm field
            firstPin = pin
            tvStep.text = "Confirm PIN"
            etPin.text.clear()
            tilConfirmPin.visibility = View.VISIBLE  // Show the PARENT TextInputLayout
            etPin.hint = "Re-enter PIN"
            btnNext.text = "Create"
            tvError.visibility = View.GONE
        } else {
            // Step 2: verify confirm matches firstPin (already validated)
            PinManager.setPin(this, firstPin)
            Toast.makeText(this, "PIN created successfully!", Toast.LENGTH_SHORT).show()
            startActivity(Intent(this, MainActivity::class.java))
            overridePendingTransition(R.anim.fade_in, R.anim.fade_out)
            finish()
        }
    }
}