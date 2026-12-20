package com.example.password_manager_app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.example.password_manager_app.R
import com.example.password_manager_app.databinding.BottomSheetPasswordGeneratorBinding
import com.example.password_manager_app.utils.PasswordGenerator
import com.example.password_manager_app.utils.PasswordStrength
import com.example.password_manager_app.utils.PasswordStrengthEvaluator
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class PasswordGeneratorBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetPasswordGeneratorBinding? = null
    private val binding get() = _binding!!

    var onPasswordSelected: ((String) -> Unit)? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetPasswordGeneratorBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        regenerate()

        binding.sliderLength.addOnChangeListener { _, _, _ ->
            updateLengthLabel()
            regenerate()
        }

        listOf(binding.cbUppercase, binding.cbLowercase, binding.cbDigits, binding.cbSpecial)
            .forEach { it.setOnCheckedChangeListener { _, _ -> regenerate() } }

        binding.btnRegenerate.setOnClickListener { regenerate() }

        binding.btnCopyGenerated.setOnClickListener {
            val pwd = binding.etGeneratedPassword.text?.toString() ?: return@setOnClickListener
            if (pwd.isNotEmpty()) {
                copyToClipboard(pwd)
                Toast.makeText(requireContext(), getString(R.string.password_copied), Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnUsePassword.setOnClickListener {
            val pwd = binding.etGeneratedPassword.text?.toString()
            if (!pwd.isNullOrEmpty()) {
                onPasswordSelected?.invoke(pwd)
                dismiss()
            }
        }
    }

    private fun updateLengthLabel() {
        val len = binding.sliderLength.value.toInt()
        binding.tvLengthLabel.text = getString(R.string.length_label, len)
    }

    private fun regenerate() {
        val length     = binding.sliderLength.value.toInt()
        val useUpper   = binding.cbUppercase.isChecked
        val useLower   = binding.cbLowercase.isChecked
        val useDigits  = binding.cbDigits.isChecked
        val useSpecial = binding.cbSpecial.isChecked

        updateLengthLabel()

        val poolCount = listOf(useUpper, useLower, useDigits, useSpecial).count { it }
        val password = PasswordGenerator.generate(length, useUpper, useLower, useDigits, useSpecial)
        if (password == null) {
            binding.etGeneratedPassword.setText("")
            val msg = if (poolCount == 0) {
                getString(R.string.select_one_type)
            } else {
                getString(R.string.length_too_short, poolCount)
            }
            Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
            return
        }

        binding.etGeneratedPassword.setText(password)
        updateStrengthIndicator(password)
    }

    private fun updateStrengthIndicator(password: String) {
        val strength = PasswordStrengthEvaluator.evaluate(password)
        val (progress, colorRes, labelRes) = when (strength) {
            PasswordStrength.WEAK   -> Triple(33,  R.color.strength_weak,   R.string.strength_weak)
            PasswordStrength.MEDIUM -> Triple(66,  R.color.strength_medium, R.string.strength_medium)
            PasswordStrength.STRONG -> Triple(100, R.color.strength_strong, R.string.strength_strong)
        }

        val color = ContextCompat.getColor(requireContext(), colorRes)
        binding.progressStrength.setIndicatorColor(color)
        binding.progressStrength.setProgressCompat(progress, true)

        binding.tvStrengthLabel.text = getString(labelRes)
        binding.tvStrengthLabel.setTextColor(color)
    }

    private fun copyToClipboard(text: String) {
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("generated_password", text))
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "PasswordGeneratorBottomSheet"
    }
}
