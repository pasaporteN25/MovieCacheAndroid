package io.github.pasaporten25.movieinbox.shell

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.net.http.SslCertificate
import android.net.http.SslError
import android.os.Build
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.graphics.toColorInt
import io.github.pasaporten25.movieinbox.BuildConfig
import io.github.pasaporten25.movieinbox.instance.InstanceAddress
import io.github.pasaporten25.movieinbox.instance.InstanceConfig
import io.github.pasaporten25.movieinbox.tls.SpkiPin
import io.github.pasaporten25.movieinbox.tls.TlsDecision
import io.github.pasaporten25.movieinbox.tls.TlsProblem
import io.github.pasaporten25.movieinbox.tls.TlsRefusal
import java.io.ByteArrayInputStream
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

/** Why the shell covers the web with a native screen. */
sealed interface ShellProblem {
    data class Network(val description: String) : ShellProblem
    data class Tls(val refusal: TlsRefusal) : ShellProblem
}

/** What the WebView needs from the activity. */
interface ShellHost {
    fun onProblem(problem: ShellProblem)
    fun openExternally(uri: Uri)
    fun chooseFiles(callback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams): Boolean
}

/** `MovieInboxAndroid/<versionName>`: lets the server tell the app from a browser. */
const val USER_AGENT_PRODUCT = "MovieInboxAndroid"

fun shellUserAgent(context: Context): String =
    "${WebSettings.getDefaultUserAgent(context)} $USER_AGENT_PRODUCT/${BuildConfig.VERSION_NAME}"

@SuppressLint("SetJavaScriptEnabled") // The web is a JS application; it is the whole point.
fun createShellWebView(context: Context, config: InstanceConfig, host: ShellHost): WebView {
    val webView = WebView(context)
    webView.setBackgroundColor(WEB_BACKGROUND.toColorInt())
    with(webView.settings) {
        javaScriptEnabled = true
        domStorageEnabled = true
        userAgentString = shellUserAgent(context)
        // The shell shows one origin over the network; nothing local is ever loaded.
        allowFileAccess = false
        allowContentAccess = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        setSupportMultipleWindows(false)
        javaScriptCanOpenWindowsAutomatically = false
    }
    CookieManager.getInstance().apply {
        setAcceptCookie(true)
        setAcceptThirdPartyCookies(webView, false)
    }
    WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
    webView.webViewClient = ShellWebViewClient(config, host)
    webView.webChromeClient = object : WebChromeClient() {
        override fun onShowFileChooser(
            webView: WebView,
            filePathCallback: ValueCallback<Array<Uri>>,
            fileChooserParams: FileChooserParams,
        ): Boolean = host.chooseFiles(filePathCallback, fileChooserParams)
    }
    return webView
}

/** Matches the web's own background (`core.css`), so insets and loads do not flash white. */
const val WEB_BACKGROUND = "#080A18"

private class ShellWebViewClient(
    private val config: InstanceConfig,
    private val host: ShellHost,
) : WebViewClient() {
    private val instance: InstanceAddress = config.address

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val url = request.url
        if (instance.owns(url.toString())) return false
        // Another origin -- IMDb, Wikipedia, FilmAffinity -- belongs in the browser,
        // never inside the shell that holds the instance's session.
        when (url.scheme?.lowercase()) {
            "http", "https", "mailto", "tel" -> host.openExternally(url)
            // `intent:`, `javascript:`, `file:` and the rest are dropped on purpose.
            else -> Unit
        }
        return true
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (!request.isForMainFrame) return
        host.onProblem(ShellProblem.Network(error.description?.toString().orEmpty()))
    }

    /**
     * Invariant 5. The handler proceeds only when [SpkiPin.decide] says so: the error is
     * nothing but an untrusted issuer, on the instance's own origin, and the presented key
     * matches the stored pin. Every other case cancels, and the instance's own failures
     * are explained on a native screen.
     */
    @SuppressLint("WebViewClientOnReceivedSslError") // Proceeds only on a verified pin.
    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        val isInstance = instance.owns(error.url.orEmpty())
        val decision = SpkiPin.decide(
            storedPin = config.pin,
            presentedSpki = error.certificate?.subjectPublicKeyInfo(),
            problems = error.problems(),
            isInstanceOrigin = isInstance,
        )
        when (decision) {
            TlsDecision.Proceed -> handler.proceed()
            is TlsDecision.Cancel -> {
                handler.cancel()
                // A broken certificate on someone else's image is not the instance failing.
                if (isInstance) host.onProblem(ShellProblem.Tls(decision.reason))
            }
        }
    }
}

private fun SslError.problems(): Set<TlsProblem> = buildSet {
    if (hasError(SslError.SSL_UNTRUSTED)) add(TlsProblem.UNTRUSTED)
    if (hasError(SslError.SSL_IDMISMATCH)) add(TlsProblem.HOSTNAME_MISMATCH)
    if (hasError(SslError.SSL_EXPIRED)) add(TlsProblem.EXPIRED)
    if (hasError(SslError.SSL_NOTYETVALID)) add(TlsProblem.NOT_YET_VALID)
    if (hasError(SslError.SSL_DATE_INVALID)) add(TlsProblem.DATE_INVALID)
    if (hasError(SslError.SSL_INVALID)) add(TlsProblem.INVALID)
}

/** DER SubjectPublicKeyInfo of the presented leaf certificate, or null if unreadable. */
private fun SslCertificate.subjectPublicKeyInfo(): ByteArray? {
    val certificate: X509Certificate? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        x509Certificate
    } else {
        // Before API 29 the platform exposes the DER bytes only through saveState().
        SslCertificate.saveState(this).getByteArray("x509-certificate")?.let { der ->
            runCatching {
                CertificateFactory.getInstance("X.509")
                    .generateCertificate(ByteArrayInputStream(der)) as X509Certificate
            }.getOrNull()
        }
    }
    return certificate?.publicKey?.encoded
}
