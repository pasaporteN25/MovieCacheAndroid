package io.github.pasaporten25.movieinbox

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import io.github.pasaporten25.movieinbox.instance.InstanceConfig
import io.github.pasaporten25.movieinbox.instance.InstanceSettings
import io.github.pasaporten25.movieinbox.shell.ShellHost
import io.github.pasaporten25.movieinbox.shell.ShellProblem
import io.github.pasaporten25.movieinbox.shell.createShellWebView
import io.github.pasaporten25.movieinbox.ui.CleartextBanner
import io.github.pasaporten25.movieinbox.ui.MovieInboxTheme
import io.github.pasaporten25.movieinbox.ui.ProblemScreen
import io.github.pasaporten25.movieinbox.ui.SetupScreen
import io.github.pasaporten25.movieinbox.ui.WebBackground

/**
 * [H0] The shell: a native screen to say which instance, then the instance's own web,
 * full screen. Later phases replace web routes with native screens one at a time
 * (`docs/briefs/android-client-v4-hybrid.md`).
 *
 * The WebView belongs to the activity, not to the composition, and the activity handles
 * rotation itself (`configChanges`), so turning the phone keeps the page, the scroll and
 * any half-typed form. After a process death the back-forward list is restored from the
 * saved state.
 */
class MainActivity : ComponentActivity(), ShellHost {
    private lateinit var settings: InstanceSettings
    private var config by mutableStateOf<InstanceConfig?>(null)
    private var problem by mutableStateOf<ShellProblem?>(null)
    private var editing by mutableStateOf(false)

    // State, so replacing it after a change of instance swaps the view on screen.
    private var webView by mutableStateOf<WebView?>(null)
    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null

    private val fileChooser = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
        pendingFileCallback?.onReceiveValue(if (result.resultCode == Activity.RESULT_OK) uris else null)
        pendingFileCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The web is dark-only, so the system bar icons are always light.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        settings = InstanceSettings(this)
        config = settings.load()
        config?.let { openShell(it, savedInstanceState?.getBundle(STATE_WEBVIEW)) }

        setContent {
            MovieInboxTheme {
                val current = config
                if (current == null || editing) {
                    SetupScreen(
                        current = current,
                        onSave = ::saveInstance,
                        onCancel = if (current != null) ({ editing = false }) else null,
                    )
                    if (editing) BackHandler { editing = false }
                } else {
                    Shell(current)
                }
            }
        }
    }

    @Composable
    private fun Shell(current: InstanceConfig) {
        var askExit by rememberSaveable { mutableStateOf(false) }
        BackHandler {
            val view = webView
            if (problem == null && view != null && view.canGoBack()) view.goBack() else askExit = true
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(WebBackground)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            if (current.address.isCleartext) CleartextBanner(onChangeInstance = { editing = true })
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                webView?.let { view ->
                    key(view) {
                        AndroidView(
                            factory = { view.also { (it.parent as? ViewGroup)?.removeView(it) } },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                problem?.let {
                    ProblemScreen(
                        problem = it,
                        origin = current.address.origin,
                        onRetry = ::retry,
                        onChangeInstance = { editing = true },
                    )
                }
            }
        }
        if (askExit) {
            AlertDialog(
                onDismissRequest = { askExit = false },
                title = { Text(stringResource(R.string.exit_title)) },
                confirmButton = { TextButton(onClick = { finish() }) { Text(stringResource(R.string.exit_confirm)) } },
                dismissButton = {
                    Row {
                        TextButton(onClick = { askExit = false; editing = true }) {
                            Text(stringResource(R.string.change_instance))
                        }
                        TextButton(onClick = { askExit = false }) { Text(stringResource(R.string.exit_cancel)) }
                    }
                },
            )
        }
    }

    private fun saveInstance(next: InstanceConfig) {
        val changed = next != config
        settings.save(next)
        config = next
        editing = false
        if (changed || webView == null) openShell(next, restoredState = null)
    }

    private fun openShell(next: InstanceConfig, restoredState: Bundle?) {
        webView?.destroyQuietly()
        problem = null
        val view = createShellWebView(this, next, this)
        webView = view
        if (restoredState == null || view.restoreState(restoredState) == null) {
            view.loadUrl(next.address.startUrl)
        }
    }

    private fun retry() {
        val view = webView ?: return
        val current = config ?: return
        problem = null
        // The failed URL may be the browser's error page; start over from the instance.
        val url = view.url
        if (url != null && current.address.owns(url)) view.reload() else view.loadUrl(current.address.startUrl)
    }

    override fun onProblem(problem: ShellProblem) {
        // A TLS refusal is followed by a generic load failure; keep the precise reason.
        if (this.problem is ShellProblem.Tls && problem is ShellProblem.Network) return
        this.problem = problem
    }

    override fun openExternally(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.no_app_for_link, Toast.LENGTH_SHORT).show()
        }
    }

    override fun chooseFiles(
        callback: ValueCallback<Array<Uri>>,
        params: WebChromeClient.FileChooserParams,
    ): Boolean {
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = callback
        return try {
            fileChooser.launch(params.createIntent())
            true
        } catch (_: ActivityNotFoundException) {
            pendingFileCallback = null
            false
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView?.let { view -> outState.putBundle(STATE_WEBVIEW, Bundle().also { view.saveState(it) }) }
    }

    override fun onPause() {
        super.onPause()
        // Persist the session cookie now, not whenever the WebView gets around to it.
        CookieManager.getInstance().flush()
    }

    override fun onDestroy() {
        webView?.destroyQuietly()
        webView = null
        super.onDestroy()
    }

    private fun WebView.destroyQuietly() {
        (parent as? ViewGroup)?.removeView(this)
        stopLoading()
        destroy()
    }

    private companion object {
        const val STATE_WEBVIEW = "webview"
    }
}
