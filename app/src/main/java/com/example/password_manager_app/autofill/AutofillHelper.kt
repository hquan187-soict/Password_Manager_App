package com.example.password_manager_app.autofill

import android.app.assist.AssistStructure
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue

object AutofillHelper {

    data class ParsedStructure(
        val usernameId: AutofillId?,
        val passwordId: AutofillId?,
        val webDomain: String?
    )

    /**
     * Internal candidate — track xem field được phát hiện bằng cách nào.
     * hasExplicitHint = true: phát hiện qua autofillHints hoặc htmlInfo (tin cậy cao)
     * hasExplicitHint = false: phát hiện qua idEntry/idResourceName (heuristic, dễ nhầm)
     *
     * Lý do cần thiết: TextInputLayout tạo wrapper view bên trong có idEntry chứa tên field
     * (ví dụ "tilUsername" → chứa "user") và bị phát hiện TRƯỚC TextInputEditText thực sự
     * có autofillHints. Nếu chỉ lấy "first found", ta sẽ lấy wrapper thay vì EditText thật.
     */
    private data class Candidate(val id: AutofillId, val hasExplicitHint: Boolean)

    fun parseStructure(structure: AssistStructure): ParsedStructure {
        var usernameCand: Candidate? = null
        var passwordCand: Candidate? = null
        var webDomain: String? = null

        for (i in 0 until structure.windowNodeCount) {
            val node = structure.getWindowNodeAt(i).rootViewNode
            val result = traverseNodeInternal(node)

            // Cập nhật password: ưu tiên explicit hint hơn heuristic (idEntry)
            val newPwCand = result.passwordCand
            if (newPwCand != null) {
                when {
                    passwordCand == null -> passwordCand = newPwCand
                    !passwordCand!!.hasExplicitHint && newPwCand.hasExplicitHint ->
                        passwordCand = newPwCand
                }
            }

            // Cập nhật username: ưu tiên explicit hint hơn heuristic
            val newCand = result.usernameCand
            if (newCand != null) {
                when {
                    usernameCand == null -> usernameCand = newCand
                    !usernameCand!!.hasExplicitHint && newCand.hasExplicitHint ->
                        usernameCand = newCand
                }
            }

            if (webDomain == null) webDomain = result.webDomain
        }

        val normalizedDomain = webDomain?.removePrefix("www.")?.lowercase()?.trim()
        val usernameId = usernameCand?.id
        val passwordId = passwordCand?.id

        return ParsedStructure(usernameId, passwordId, normalizedDomain)
    }

    // ─── Internal result ──────────────────────────────────────────────────────

    private data class InternalResult(
        val usernameCand: Candidate?,
        val passwordCand: Candidate?,
        val webDomain: String?
    )

    private fun traverseNodeInternal(node: AssistStructure.ViewNode): InternalResult {
        var usernameCand: Candidate? = null
        var passwordCand: Candidate? = null
        var webDomain: String? = node.webDomain?.takeIf { it.isNotBlank() }

        val hints = node.autofillHints
        val inputType = node.inputType

        // --- Detect PASSWORD ---
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        val isTextClass = inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT
        val isPasswordByHtmlName = node.htmlInfo?.tag?.equals("input", ignoreCase = true) == true
                && node.htmlInfo?.attributes?.any {
                    it.first == "name" && it.second.contains("password", ignoreCase = true)
                } == true
        val isPasswordByIdEntry = node.idEntry?.contains("password", ignoreCase = true) == true

        // Explicit = autofillHints or inputType variation or HTML type="password"
        val isPasswordExplicit = hints?.any { it.contains("password", ignoreCase = true) } == true
                || (isTextClass && variation == InputType.TYPE_TEXT_VARIATION_PASSWORD)
                || (isTextClass && variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)
                || (isTextClass && variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                || node.htmlInfo?.attributes?.any { it.first == "type" && it.second == "password" } == true
                || isPasswordByHtmlName

        val isPassword = isPasswordExplicit || isPasswordByIdEntry

        if (!isPassword && node.autofillId != null) {
            // Skip non-editable nodes: display-only elements (e.g. Google's split
            // login shows the email as a read-only div on the password page) should
            // never be treated as autofillable username fields.
            val isHtmlInput = node.htmlInfo?.tag?.equals("input", ignoreCase = true) == true
            val isWebNode = node.webDomain?.isNotBlank() == true || node.htmlInfo != null
            val isEditableNode = if (isWebNode) {
                // For web: only <input> elements are fillable, skip divs/spans/etc.
                // Also skip hidden, disabled, and readonly inputs
                isHtmlInput && node.htmlInfo?.attributes?.none {
                    (it.first == "type" && it.second == "hidden") ||
                            it.first == "disabled" ||
                            it.first == "readonly"
                } != false
            } else {
                // For native: node must be focusable or have a text input type
                node.isFocused || node.isFocusable ||
                        (inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT) ||
                        (inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_NUMBER)
            }

            if (isEditableNode) {
                // Kiểm tra từng nguồn nhận dạng username, theo độ tin cậy giảm dần

                // Nguồn 1 — autofillHints rõ ràng: TIN CẬY CAO
                val hasHintExplicit = hints?.any {
                    it == View.AUTOFILL_HINT_USERNAME ||
                            it == View.AUTOFILL_HINT_EMAIL_ADDRESS ||
                            it.contains("email", ignoreCase = true) ||
                            it.contains("user", ignoreCase = true)
                } == true

                // Nguồn 2 — HTML input type (WebView): TIN CẬY CAO
                val isHtmlEmail = node.htmlInfo?.attributes?.any {
                    it.first == "type" && it.second == "email"
                } == true
                val isHtmlTextWithUserName = node.htmlInfo?.attributes?.any {
                    it.first == "type" && it.second == "text"
                } == true && node.htmlInfo?.attributes?.any {
                    (it.first == "name" || it.first == "id") &&
                            (it.second.contains("user", ignoreCase = true) ||
                                    it.second.contains("email", ignoreCase = true) ||
                                    it.second.contains("login", ignoreCase = true) ||
                                    it.second.contains("identifier", ignoreCase = true))
                } == true
                val hasHintHtml = isHtmlEmail || isHtmlTextWithUserName

                // Nguồn 3 — idEntry/idResourceName heuristic: TIN CẬY THẤP (dễ nhầm container)
                val hasHintIdEntry = node.idEntry?.let {
                    it.contains("user", ignoreCase = true) ||
                            it.contains("email", ignoreCase = true) ||
                            it.contains("login", ignoreCase = true) ||
                            it.contains("username", ignoreCase = true) ||
                            it.contains("identifier", ignoreCase = true)
                } == true

                val isUsername = hasHintExplicit || hasHintHtml || hasHintIdEntry

                if (isUsername) {
                    val explicitHint = hasHintExplicit || hasHintHtml
                    val cand = Candidate(node.autofillId!!, explicitHint)

                    // Chỉ override candidate hiện tại nếu candidate mới TIN CẬY HƠN
                    if (usernameCand == null || (!usernameCand!!.hasExplicitHint && explicitHint)) {
                        usernameCand = cand
                    }
                }
            }
        }

        if (isPassword && node.autofillId != null) {
            val pwCand = Candidate(node.autofillId!!, isPasswordExplicit)
            if (passwordCand == null || (!passwordCand!!.hasExplicitHint && isPasswordExplicit)) {
                passwordCand = pwCand
            }
        }

        // Duyệt các node con
        for (i in 0 until node.childCount) {
            val child = traverseNodeInternal(node.getChildAt(i))

            // Password: ưu tiên explicit hint
            val childPwCand = child.passwordCand
            if (childPwCand != null) {
                when {
                    passwordCand == null -> passwordCand = childPwCand
                    !passwordCand!!.hasExplicitHint && childPwCand.hasExplicitHint ->
                        passwordCand = childPwCand
                }
            }

            // Username: ưu tiên explicit hint
            val childCand = child.usernameCand
            if (childCand != null) {
                when {
                    usernameCand == null -> usernameCand = childCand
                    !usernameCand!!.hasExplicitHint && childCand.hasExplicitHint ->
                        usernameCand = childCand
                }
            }

            if (webDomain == null) webDomain = child.webDomain
        }

        return InternalResult(usernameCand, passwordCand, webDomain)
    }

    // ─── Public helpers ───────────────────────────────────────────────────────

    fun extractPackageName(structure: AssistStructure): String {
        return structure.activityComponent.packageName
    }

    fun getNodeValue(structure: AssistStructure, targetId: AutofillId): String? {
        for (i in 0 until structure.windowNodeCount) {
            val value = findValueInNode(structure.getWindowNodeAt(i).rootViewNode, targetId)
            if (value != null) return value
        }
        return null
    }

    private fun findValueInNode(node: AssistStructure.ViewNode, targetId: AutofillId): String? {
        if (node.autofillId == targetId) {
            return node.autofillValue?.takeIf { it.isText }?.textValue?.toString()
        }
        for (i in 0 until node.childCount) {
            val result = findValueInNode(node.getChildAt(i), targetId)
            if (result != null) return result
        }
        return null
    }
}
