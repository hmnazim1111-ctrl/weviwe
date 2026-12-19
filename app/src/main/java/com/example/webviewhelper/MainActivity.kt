package com.example.webviewhelper

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.webviewhelper.databinding.ActivityMainBinding
import com.example.webviewhelper.databinding.DialogSheetsBinding
import com.example.webviewhelper.sheets.GoogleSheetsManager
import com.example.webviewhelper.sheets.SheetsUrlParser
import com.example.webviewhelper.util.CookieHelper
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    // Google Sheets API এর অস্থায়ী OAuth অ্যাক্সেস টোকেন (শুধু মেমোরিতে রাখা হয়)
    private var sheetsAccessToken: String? = null
    private var authorizedScope: String? = null
    private var activeAuthStatusView: TextView? = null

    private val authorizationLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.data == null) {
            updateAuthStatus("অনুমোদন বাতিল করা হয়েছে।")
            return@registerForActivityResult
        }
        try {
            val authResult = Identity.getAuthorizationClient(this)
                .getAuthorizationResultFromIntent(result.data)
            val token = authResult.accessToken
            if (!token.isNullOrBlank()) {
                sheetsAccessToken = token
                updateAuthStatus("অনুমোদিত ($authorizedScope)")
            } else {
                updateAuthStatus("অ্যাক্সেস টোকেন পাওয়া যায়নি।")
            }
        } catch (e: ApiException) {
            sheetsAccessToken = null
            updateAuthStatus("অনুমোদন ব্যর্থ (কোড: ${e.statusCode})")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupWebView()
        setupControls()
        setupBackNavigation()

        val startUrl = getString(R.string.default_start_url)
        binding.etUrl.setText(startUrl)
        loadSafeUrl(startUrl)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        // প্রয়োজন হলে নির্দিষ্ট সাইটের লগইনের জন্য true করা যেতে পারে
        cookieManager.setAcceptThirdPartyCookies(binding.webView, false)

        binding.webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            builtInZoomControls = true
            displayZoomControls = false
        }

        binding.webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                binding.progressBar.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
                binding.progressBar.progress = newProgress
            }
        }

        binding.webView.webViewClient = object : WebViewClient() {
            /**
             * গুরুত্বপূর্ণ:
             * - return false -> লিঙ্কটি এই WebView এর ভেতরেই লোড হবে।
             * - return true  -> লিঙ্কটি ব্লক/নিজে হ্যান্ডেল করা হবে (বাইরের অ্যাপে রিডাইরেক্ট ঠেকানোর জন্য)।
             */
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val uri = request.url
                val scheme = uri.scheme?.lowercase().orEmpty()

                if (scheme == "https") {
                    // HTTPS লিঙ্ক অ্যাপের ভেতরেই রাখি
                    return false
                }

                // intent://, market://, fb://, instagram://, tel:, mailto:, http:// ইত্যাদি ব্লক করি
                binding.tvStatus.text = "বাইরের বা অনিরাপদ রিডাইরেক্ট ব্লক করা হয়েছে ($scheme)"
                Toast.makeText(
                    this@MainActivity,
                    "বাইরের অ্যাপে রিডাইরেক্ট অনুমোদিত নয়",
                    Toast.LENGTH_SHORT
                ).show()
                return true
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (!url.isNullOrBlank()) {
                    binding.etUrl.setText(url)
                    val snapshot = CookieHelper.readCookiesForUrl(url)
                    val count = snapshot?.entries?.size ?: 0
                    binding.tvStatus.text = "লোড সম্পন্ন • কুকি পাওয়া গেছে: $count টি"
                }
            }
        }
    }

    private fun setupControls() {
        binding.btnGo.setOnClickListener {
            loadSafeUrl(binding.etUrl.text?.toString().orEmpty())
        }

        binding.etUrl.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                loadSafeUrl(binding.etUrl.text?.toString().orEmpty())
                true
            } else {
                false
            }
        }

        binding.btnReload.setOnClickListener {
            binding.webView.reload()
        }

        binding.btnCopyCookies.setOnClickListener {
            showCopyCookiesDialog()
        }

        binding.btnClearCookies.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("সেশন ক্লিয়ার করবেন?")
                .setMessage("WebView-এর সব কুকি ও সেশন মুছে ফেলা হবে।")
                .setNegativeButton("বাতিল", null)
                .setPositiveButton("ক্লিয়ার করুন") { _, _ ->
                    CookieHelper.clearAllCookies {
                        binding.webView.clearCache(true)
                        binding.webView.reload()
                        binding.tvStatus.text = "সব কুকি মুছে ফেলা হয়েছে।"
                    }
                }
                .show()
        }

        binding.btnGoogleSheets.setOnClickListener {
            showGoogleSheetsDialog()
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.webView.canGoBack()) {
                    binding.webView.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    private fun loadSafeUrl(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return

        val normalized = if (trimmed.startsWith("https://", ignoreCase = true)) {
            trimmed
        } else if (trimmed.startsWith("http://", ignoreCase = true)) {
            "https://" + trimmed.removePrefix("http://").removePrefix("HTTP://")
        } else {
            "https://$trimmed"
        }

        binding.etUrl.setText(normalized)
        binding.webView.loadUrl(normalized)
    }

    private fun showCopyCookiesDialog() {
        val currentUrl = binding.webView.url
        val snapshot = CookieHelper.readCookiesForUrl(currentUrl)
        if (snapshot == null || snapshot.entries.isEmpty()) {
            Toast.makeText(this, "বর্তমান পেজে কোনো কুকি পাওয়া যায়নি।", Toast.LENGTH_SHORT).show()
            return
        }

        val sessionOnly = snapshot.formatSessionOrTokenOnly()
        val options = mutableListOf("সব কুকি কপি করুন (${snapshot.entries.size} টি)")
        if (sessionOnly.isNotBlank()) {
            options.add("শুধু সেশন/টোকেন কুকি কপি করুন (${snapshot.sessionOrTokenEntries.size} টি)")
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("কুকি ও টোকেন কপি")
            .setMessage("সতর্কতা: কুকি/টোকেন সংবেদনশীল। কেবল নিজের ডিবাগিং বা অনুমোদিত কাজে ব্যবহার করুন।")
            .setItems(options.toTypedArray()) { _, which ->
                val textToCopy = if (which == 0) snapshot.rawCookieHeader else sessionOnly
                val label = if (which == 0) "WebView Cookies" else "WebView Session Tokens"
                CookieHelper.copySensitiveText(this, label, textToCopy)
                Toast.makeText(this, "ক্লিপবোর্ডে কপি হয়েছে", Toast.LENGTH_SHORT).show()
                binding.tvStatus.text = "ক্লিপবোর্ডে কপি সম্পন্ন ($label)"
            }
            .setNegativeButton("বাতিল", null)
            .show()
    }

    private fun showGoogleSheetsDialog() {
        val dialogBinding = DialogSheetsBinding.inflate(layoutInflater)
        activeAuthStatusView = dialogBinding.tvAuthStatus

        if (!sheetsAccessToken.isNullOrBlank()) {
            dialogBinding.tvAuthStatus.text = "অনুমোদিত ($authorizedScope)"
        }

        dialogBinding.btnAuthorize.setOnClickListener {
            val selectedScope = if (dialogBinding.rbEdit.isChecked) {
                GoogleSheetsManager.SCOPE_READ_WRITE
            } else {
                GoogleSheetsManager.SCOPE_READ_ONLY
            }
            requestSheetsAuthorization(selectedScope)
        }

        dialogBinding.btnReadSheet.setOnClickListener {
            val token = sheetsAccessToken
            val spreadsheetId = SheetsUrlParser.extractSpreadsheetId(
                dialogBinding.etSheetUrl.text?.toString().orEmpty()
            )
            val range = dialogBinding.etSheetRange.text?.toString().orEmpty().trim()

            when {
                token.isNullOrBlank() -> dialogBinding.tvSheetResult.text = "প্রথমে Google সাইন-ইন ও অনুমতি নিন।"
                spreadsheetId.isNullOrBlank() -> dialogBinding.tvSheetResult.text = "সঠিক Google Sheet লিঙ্ক দিন।"
                range.isEmpty() -> dialogBinding.tvSheetResult.text = "সঠিক রেঞ্জ লিখুন (যেমন: Sheet1!A1:C5)।"
                else -> {
                    dialogBinding.tvSheetResult.text = "লোড হচ্ছে..."
                    lifecycleScope.launch {
                        val result = GoogleSheetsManager.readRange(token, spreadsheetId, range)
                        dialogBinding.tvSheetResult.text = result.fold(
                            onSuccess = { it },
                            onFailure = { it.message ?: "পড়তে ব্যর্থ হয়েছে।" }
                        )
                    }
                }
            }
        }

        dialogBinding.btnWriteSheet.setOnClickListener {
            val token = sheetsAccessToken
            val spreadsheetId = SheetsUrlParser.extractSpreadsheetId(
                dialogBinding.etSheetUrl.text?.toString().orEmpty()
            )
            val range = dialogBinding.etSheetRange.text?.toString().orEmpty().trim()
            val value = dialogBinding.etCellValue.text?.toString().orEmpty()

            when {
                token.isNullOrBlank() -> dialogBinding.tvSheetResult.text = "প্রথমে Google সাইন-ইন ও এডিট অনুমতি নিন।"
                authorizedScope != GoogleSheetsManager.SCOPE_READ_WRITE -> {
                    dialogBinding.tvSheetResult.text = "এডিট করতে 'এডিট (Read & Write)' সিলেক্ট করে পুনরায় অনুমতি নিন।"
                }
                spreadsheetId.isNullOrBlank() -> dialogBinding.tvSheetResult.text = "সঠিক Google Sheet লিঙ্ক দিন।"
                range.isEmpty() -> dialogBinding.tvSheetResult.text = "সঠিক সেল রেঞ্জ লিখুন (যেমন: Sheet1!A1)।"
                else -> {
                    dialogBinding.tvSheetResult.text = "আপডেট হচ্ছে..."
                    lifecycleScope.launch {
                        val result = GoogleSheetsManager.writeSingleValue(token, spreadsheetId, range, value)
                        dialogBinding.tvSheetResult.text = result.fold(
                            onSuccess = { it },
                            onFailure = { it.message ?: "আপডেট ব্যর্থ হয়েছে।" }
                        )
                    }
                }
            }
        }

        val dialog: AlertDialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.sheets_dialog_title)
            .setView(dialogBinding.root)
            .setPositiveButton("বন্ধ করুন", null)
            .create()

        dialog.setOnDismissListener {
            activeAuthStatusView = null
        }
        dialog.show()
    }

    private fun requestSheetsAuthorization(scope: String) {
        authorizedScope = scope
        sheetsAccessToken = null
        updateAuthStatus("অনুমতি যাচাই করা হচ্ছে...")

        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(scope)))
            .build()

        Identity.getAuthorizationClient(this)
            .authorize(request)
            .addOnSuccessListener { result ->
                if (result.hasResolution()) {
                    val pendingIntent = result.pendingIntent
                    if (pendingIntent != null) {
                        val intentSenderRequest = IntentSenderRequest.Builder(
                            pendingIntent.intentSender
                        ).build()
                        authorizationLauncher.launch(intentSenderRequest)
                    } else {
                        updateAuthStatus("অনুমোদন পপ-আপ খোলা যায়নি।")
                    }
                } else {
                    val token = result.accessToken
                    if (!token.isNullOrBlank()) {
                        sheetsAccessToken = token
                        updateAuthStatus("অনুমোদিত ($scope)")
                    } else {
                        updateAuthStatus("অ্যাক্সেস টোকেন পাওয়া যায়নি।")
                    }
                }
            }
            .addOnFailureListener { e ->
                updateAuthStatus("অনুমোদন ব্যর্থ: ${e.message ?: "অজানা ত্রুটি"}")
            }
    }

    private fun updateAuthStatus(message: String) {
        activeAuthStatusView?.text = message
        binding.tvStatus.text = message
    }

    override fun onDestroy() {
        activeAuthStatusView = null
        binding.webView.stopLoading()
        binding.webView.destroy()
        super.onDestroy()
    }
}
