package com.example.testloginapp

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.testloginapp.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnLogin.setOnClickListener {
            val username = binding.etUsername.text?.toString()?.trim() ?: ""
            val password = binding.etPassword.text?.toString() ?: ""

            if (username.isEmpty() || password.isEmpty()) {
                binding.tvResult.text = "❌ Vui lòng nhập đầy đủ username và password"
                binding.tvResult.setTextColor(0xFFD32F2F.toInt())
            } else {
                binding.tvResult.text = "✅ Login thành công!\nUser: $username"
                binding.tvResult.setTextColor(0xFF2E7D32.toInt())
                Toast.makeText(this, "Autofill test passed! ✅", Toast.LENGTH_LONG).show()
            }
        }
    }
}
