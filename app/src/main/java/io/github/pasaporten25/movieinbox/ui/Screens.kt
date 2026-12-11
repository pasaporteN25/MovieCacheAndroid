package io.github.pasaporten25.movieinbox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.pasaporten25.movieinbox.R
import io.github.pasaporten25.movieinbox.instance.AddressProblem
import io.github.pasaporten25.movieinbox.instance.AddressResult
import io.github.pasaporten25.movieinbox.instance.InstanceAddress
import io.github.pasaporten25.movieinbox.instance.InstanceConfig
import io.github.pasaporten25.movieinbox.shell.ShellProblem
import io.github.pasaporten25.movieinbox.tls.PinFormat
import io.github.pasaporten25.movieinbox.tls.SpkiPin
import io.github.pasaporten25.movieinbox.tls.TlsProblem
import io.github.pasaporten25.movieinbox.tls.TlsRefusal

/** The web's palette (`tokens.css`): the native screens must not look like another app. */
val WebBackground = Color(0xFF080A18)
private val Paper = Color(0xFF11152A)
private val Ink = Color(0xFFF5F3FF)
private val Cyan = Color(0xFF22D8E5)
private val Pink = Color(0xFFFF3EA5)
val WarningAmber = Color(0xFFFFC857)

@Composable
fun MovieInboxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Cyan,
            onPrimary = WebBackground,
            secondary = Pink,
            background = WebBackground,
            onBackground = Ink,
            surface = Paper,
            onSurface = Ink,
        ),
        content = content,
    )
}

@Composable
fun SetupScreen(
    current: InstanceConfig?,
    onSave: (InstanceConfig) -> Unit,
    onCancel: (() -> Unit)?,
) {
    var address by rememberSaveable { mutableStateOf(current?.address?.origin.orEmpty()) }
    var pin by rememberSaveable { mutableStateOf(current?.pin.orEmpty()) }
    var addressError by rememberSaveable { mutableStateOf<Int?>(null) }
    var pinError by rememberSaveable { mutableStateOf<Int?>(null) }
    val parsed = InstanceAddress.parse(address)

    fun submit() {
        val result = InstanceAddress.parse(address)
        val pinFormat = SpkiPin.parse(pin)
        addressError = (result as? AddressResult.Invalid)?.problem?.message()
        pinError = if (pinFormat == PinFormat.Invalid) R.string.pin_invalid else null
        if (result is AddressResult.Valid && pinFormat != PinFormat.Invalid) {
            onSave(InstanceConfig(result.address, (pinFormat as? PinFormat.Valid)?.pin.orEmpty()))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WebBackground)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(modifier = Modifier.widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.labelLarge, color = Cyan)
            Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.setup_intro), style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(
                value = address,
                onValueChange = { address = it; addressError = null },
                label = { Text(stringResource(R.string.setup_address_label)) },
                placeholder = { Text(stringResource(R.string.setup_address_hint)) },
                isError = addressError != null,
                supportingText = addressError?.let { { Text(stringResource(it)) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            if ((parsed as? AddressResult.Valid)?.address?.isCleartext == true) {
                Text(
                    stringResource(R.string.setup_cleartext_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = WarningAmber,
                )
            }
            OutlinedTextField(
                value = pin,
                onValueChange = { pin = it; pinError = null },
                label = { Text(stringResource(R.string.setup_pin_label)) },
                isError = pinError != null,
                supportingText = { Text(stringResource(pinError ?: R.string.setup_pin_help)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = ::submit) { Text(stringResource(R.string.setup_connect)) }
                if (onCancel != null) {
                    TextButton(onClick = onCancel) { Text(stringResource(R.string.setup_cancel)) }
                }
            }
        }
    }
}

private fun AddressProblem.message(): Int = when (this) {
    AddressProblem.EMPTY -> R.string.address_empty
    AddressProblem.MALFORMED -> R.string.address_malformed
    AddressProblem.MISSING_SCHEME -> R.string.address_missing_scheme
    AddressProblem.UNSUPPORTED_SCHEME -> R.string.address_unsupported_scheme
    AddressProblem.CREDENTIALS -> R.string.address_credentials
    AddressProblem.PATH -> R.string.address_path
}

/** Full-screen native explanation, in place of the WebView's own error page. */
@Composable
fun ProblemScreen(
    problem: ShellProblem,
    origin: String,
    onRetry: () -> Unit,
    onChangeInstance: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(WebBackground)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(modifier = Modifier.widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            when (problem) {
                is ShellProblem.Network -> {
                    Text(stringResource(R.string.problem_network_title), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.problem_network_body, origin))
                    if (problem.description.isNotBlank()) {
                        Text(
                            stringResource(R.string.problem_network_detail, problem.description),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                is ShellProblem.Tls -> {
                    Text(
                        stringResource(R.string.problem_tls_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = Pink,
                    )
                    Text(tlsMessage(problem.refusal))
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onRetry) { Text(stringResource(R.string.problem_retry)) }
                TextButton(onClick = onChangeInstance) { Text(stringResource(R.string.change_instance)) }
            }
        }
    }
}

@Composable
private fun tlsMessage(refusal: TlsRefusal): String = when (refusal) {
    TlsRefusal.NoPin -> stringResource(R.string.tls_no_pin)
    TlsRefusal.InvalidPin -> stringResource(R.string.tls_invalid_pin)
    TlsRefusal.NoCertificate -> stringResource(R.string.tls_no_certificate)
    TlsRefusal.NotInstanceOrigin -> stringResource(R.string.tls_not_instance)
    is TlsRefusal.Mismatch -> stringResource(R.string.tls_mismatch, refusal.presentedPin)
    is TlsRefusal.CertificateProblem -> stringResource(
        R.string.tls_certificate_problem,
        refusal.problems.map { stringResource(it.label()) }.joinToString(", "),
    )
}

private fun TlsProblem.label(): Int = when (this) {
    TlsProblem.UNTRUSTED -> R.string.tls_problem_untrusted
    TlsProblem.HOSTNAME_MISMATCH -> R.string.tls_problem_hostname
    TlsProblem.EXPIRED -> R.string.tls_problem_expired
    TlsProblem.NOT_YET_VALID -> R.string.tls_problem_not_yet_valid
    TlsProblem.DATE_INVALID -> R.string.tls_problem_date_invalid
    TlsProblem.INVALID -> R.string.tls_problem_invalid
}

/** Shown above the web for as long as the instance is plain http. */
@Composable
fun CleartextBanner(onChangeInstance: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(WarningAmber)
            .padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.cleartext_banner),
            color = WebBackground,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onChangeInstance) {
            Text(stringResource(R.string.change_instance), color = WebBackground, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Preview
@Composable
private fun SetupPreview() {
    MovieInboxTheme { SetupScreen(current = null, onSave = {}, onCancel = null) }
}

@Preview
@Composable
private fun ProblemPreview() {
    MovieInboxTheme {
        ProblemScreen(
            problem = ShellProblem.Tls(TlsRefusal.Mismatch("F8vo74MFdMBlfc3rAORbve09MS+A4TvZGHEhVA7vVWs=")),
            origin = "https://192.168.0.34:8765",
            onRetry = {},
            onChangeInstance = {},
        )
    }
}
