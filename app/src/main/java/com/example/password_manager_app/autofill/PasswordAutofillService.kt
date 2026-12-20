package com.example.password_manager_app.autofill

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.InlinePresentation
import android.service.autofill.SaveCallback
import android.service.autofill.SaveInfo
import android.service.autofill.SaveRequest
import android.util.Log
import android.widget.RemoteViews
import android.widget.inline.InlinePresentationSpec
import androidx.annotation.RequiresApi
import androidx.autofill.inline.v1.InlineSuggestionUi
import com.example.password_manager_app.PasswordManagerApp
import com.example.password_manager_app.R
import com.example.password_manager_app.data.local.AppDatabase
import com.example.password_manager_app.data.local.entity.PasswordEntry
import com.example.password_manager_app.ui.AddEditPasswordActivity
import android.view.autofill.AutofillValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PasswordAutofillService : AutofillService(), CoroutineScope {

    private val TAG = "PasswordAutofillService"
    private val job = Job()
    override val coroutineContext = Dispatchers.IO + job

    override fun onDestroy() {
        super.onDestroy()
        job.cancel()
    }

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback
    ) {

        val structure = request.fillContexts.last().structure
        val parsed = AutofillHelper.parseStructure(structure)

        if (parsed.usernameId == null && parsed.passwordId == null) {
            callback.onSuccess(null)
            return
        }

        val packageName = AutofillHelper.extractPackageName(structure)
        val webDomain = parsed.webDomain
        val isPasswordOnly = parsed.usernameId == null && parsed.passwordId != null

        // Lấy InlineSuggestionsRequest từ FillRequest (API 30+)
        // Gboard trên Android 11+ sẽ gửi request này và chỉ hiển thị nếu service trả về InlinePresentation
        val inlineSpecs: List<InlinePresentationSpec>? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                request.inlineSuggestionsRequest?.inlinePresentationSpecs
            } else null

        launch {
            if (cancellationSignal.isCanceled) return@launch

            val userId = com.example.password_manager_app.security.SessionManager.getCurrentUserId(this@PasswordAutofillService)
            if (userId == -1) {
                withContext(Dispatchers.Main) {
                    callback.onSuccess(null)
                }
                return@launch
            }

            val isAdmin = com.example.password_manager_app.security.SessionManager.isAdmin(this@PasswordAutofillService)
            if (isAdmin) {
                withContext(Dispatchers.Main) { callback.onSuccess(null) }
                return@launch
            }

            val db = AppDatabase.getDatabase(this@PasswordAutofillService)

            val byDomain = if (!webDomain.isNullOrBlank())
                db.passwordDao().getByDomain(userId, webDomain)
            else emptyList()

            val byPkg = if (webDomain.isNullOrBlank())
                db.passwordDao().getByPackageName(userId, packageName)
            else emptyList()

            // For password-only pages (split login like Google), also try
            // matching by package name if domain search returned nothing
            val byPkgFallback = if (isPasswordOnly && byDomain.isEmpty() && !webDomain.isNullOrBlank())
                db.passwordDao().getByPackageName(userId, packageName)
            else emptyList()

            val entries: List<PasswordEntry> = (byDomain + byPkg + byPkgFallback).distinctBy { it.id }

            withContext(Dispatchers.Main) {
                if (cancellationSignal.isCanceled) return@withContext

                val responseBuilder = FillResponse.Builder()
                val autofillIds = listOfNotNull(parsed.usernameId, parsed.passwordId).toTypedArray()

                if (entries.isEmpty()) {
                    if (autofillIds.isNotEmpty()) {
                        val saveType = when {
                            parsed.usernameId != null && parsed.passwordId != null ->
                                SaveInfo.SAVE_DATA_TYPE_USERNAME or SaveInfo.SAVE_DATA_TYPE_PASSWORD
                            parsed.passwordId != null -> SaveInfo.SAVE_DATA_TYPE_PASSWORD
                            else -> SaveInfo.SAVE_DATA_TYPE_USERNAME
                        }
                        responseBuilder.setSaveInfo(
                            SaveInfo.Builder(saveType, autofillIds).build()
                        )
                        callback.onSuccess(responseBuilder.build())
                    } else {
                        callback.onSuccess(null)
                    }
                    return@withContext
                }

                val isUnlocked = PasswordManagerApp.cryptoManager.isUnlocked()

                entries.forEachIndexed { index, entry ->
                    val authIntent = Intent(
                        this@PasswordAutofillService,
                        AutofillAuthActivity::class.java
                    ).apply {
                        putExtra(AutofillAuthActivity.EXTRA_ENTRY_IDS, intArrayOf(entry.id))
                        parsed.usernameId?.let {
                            putExtra(AutofillAuthActivity.EXTRA_USERNAME_ID, it)
                        }
                        parsed.passwordId?.let {
                            putExtra(AutofillAuthActivity.EXTRA_PASSWORD_ID, it)
                        }
                    }

                    val pendingIntent = PendingIntent.getActivity(
                        this@PasswordAutofillService,
                        index,
                        authIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                    )

                    // Dropdown presentation (fallback cho API < 30 hoặc IME không hỗ trợ inline)
                    val dropdownPresentation = RemoteViews(
                        this@PasswordAutofillService.packageName,
                        R.layout.autofill_suggestion_item
                    ).apply {
                        setTextViewText(R.id.tv_suggestion_title, entry.title)
                        setTextViewText(R.id.tv_suggestion_username, entry.username)
                    }

                    val datasetBuilder = Dataset.Builder()

                    if (isUnlocked) {
                        // Decrypt and fill directly — no auth round-trip needed.
                        // This is more reliable for filling both fields at once.
                        val plainPassword = try {
                            PasswordManagerApp.cryptoManager.decrypt(entry.encryptedPassword, entry.iv)
                        } catch (e: Exception) {
                            Log.w(TAG, "Failed to decrypt Autofill entry")
                            null
                        }

                        parsed.usernameId?.let {
                            datasetBuilder.setValue(it, AutofillValue.forText(entry.username), dropdownPresentation)
                        }
                        parsed.passwordId?.let {
                            val pwValue = if (plainPassword != null) AutofillValue.forText(plainPassword) else null
                            if (pwValue != null) {
                                datasetBuilder.setValue(it, pwValue, dropdownPresentation)
                            } else {
                                datasetBuilder.setValue(it, null, dropdownPresentation)
                            }
                        }
                    } else {
                        parsed.usernameId?.let {
                            datasetBuilder.setValue(it, null, dropdownPresentation)
                        }
                        parsed.passwordId?.let {
                            datasetBuilder.setValue(it, null, dropdownPresentation)
                        }
                    }

                    // Thêm InlinePresentation để suggestion hiện trong Gboard (Android 11+)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !inlineSpecs.isNullOrEmpty()) {
                        val specIndex = if (index < inlineSpecs.size) index else inlineSpecs.size - 1
                        val spec = inlineSpecs[specIndex]
                        try {
                            val inlinePresentation = buildInlinePresentation(entry, pendingIntent, spec)
                            datasetBuilder.setInlinePresentation(inlinePresentation)
                        } catch (e: Exception) {
                            Log.w(TAG, "Failed to build InlinePresentation")
                        }
                    }

                    if (!isUnlocked) {
                        datasetBuilder.setAuthentication(pendingIntent.intentSender)
                    }
                    responseBuilder.addDataset(datasetBuilder.build())
                }

                if (autofillIds.isNotEmpty()) {
                    val saveType = when {
                        parsed.usernameId != null && parsed.passwordId != null ->
                            SaveInfo.SAVE_DATA_TYPE_USERNAME or SaveInfo.SAVE_DATA_TYPE_PASSWORD
                        parsed.passwordId != null -> SaveInfo.SAVE_DATA_TYPE_PASSWORD
                        else -> SaveInfo.SAVE_DATA_TYPE_USERNAME
                    }
                    responseBuilder.setSaveInfo(
                        SaveInfo.Builder(saveType, autofillIds).build()
                    )
                }

                callback.onSuccess(responseBuilder.build())
            }
        }
    }

    /**
     * Tạo InlinePresentation cho suggestion hiển thị trong Gboard (Android 11+ / API 30+).
     *
     * InlineSuggestionUi.newContentBuilder() dùng Slice API để render chip trong IME.
     * title   = tên entry (ví dụ "TestLoginApp")
     * subtitle = username (ví dụ "testuser@example.com")
     * pendingIntent = trigger authentication khi user tap chip
     */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun buildInlinePresentation(
        entry: PasswordEntry,
        pendingIntent: PendingIntent,
        spec: InlinePresentationSpec
    ): InlinePresentation {
        val slice = InlineSuggestionUi.newContentBuilder(pendingIntent)
            .setTitle(entry.title)
            .setSubtitle(entry.username)
            .setStartIcon(
                android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_lock)
            )
            .build()
            .slice
        return InlinePresentation(slice, spec, /* pinned= */ false)
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        val structure = request.fillContexts.last().structure
        val parsed = AutofillHelper.parseStructure(structure)
        val pkgName = AutofillHelper.extractPackageName(structure)
        val webDomain = parsed.webDomain

        val username = parsed.usernameId?.let {
            AutofillHelper.getNodeValue(structure, it)
        } ?: ""
        val password = parsed.passwordId?.let {
            AutofillHelper.getNodeValue(structure, it)
        } ?: ""

        if (username.isBlank() || password.isBlank()) {
            callback.onSuccess()
            return
        }

        val saveIntent = Intent(this, AddEditPasswordActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(AddEditPasswordActivity.EXTRA_PREFILL_USERNAME, username)
            putExtra(AddEditPasswordActivity.EXTRA_PREFILL_PASSWORD, password)
            putExtra(AddEditPasswordActivity.EXTRA_PREFILL_PACKAGE, pkgName)
            if (!webDomain.isNullOrBlank()) {
                putExtra(AddEditPasswordActivity.EXTRA_PREFILL_DOMAIN, webDomain)
            }
        }
        startActivity(saveIntent)
        callback.onSuccess()
    }
}
