/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.sites

import dev.asfakul.yumeiro.ui.theme.pageBackground
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton as OutlinedButton
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import dev.asfakul.yumeiro.online.telegram.td.TgQr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import dev.asfakul.yumeiro.online.telegram.td.TgCounts
import dev.asfakul.yumeiro.online.telegram.td.TgMe
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.online.telegram.td.TdEngine
import dev.asfakul.yumeiro.online.telegram.td.TgAccounts
import dev.asfakul.yumeiro.online.telegram.td.TgAuth
import dev.asfakul.yumeiro.online.telegram.td.TgAuthState
import dev.asfakul.yumeiro.online.telegram.td.TgChat
import dev.asfakul.yumeiro.online.telegram.td.TgLibrary
import dev.asfakul.yumeiro.online.telegram.td.TgSession
import dev.asfakul.yumeiro.online.telegram.td.TgVideo
import dev.asfakul.yumeiro.stream.StreamFormat
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import kotlinx.coroutines.launch
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * F-02 (ADR-052), rebuilt in r31 §11: signing in to Telegram, and only that. Two ways in: scan a QR code with
 * Telegram on a phone (the TV's way, no typing) or the phone number and code. Every step has its own Back:
 * code → phone, QR → back out, phone → Telegram page. Once signed in [onSignedIn] runs and the Telegram page
 * shows the account (Home, Chats). Paste and autofill work in every field (WCAG 2.2 3.3.8).
 */
@Composable
fun TelegramAccountScreen(onBack: () -> Unit, onSignedIn: () -> Unit = onBack, preferQr: Boolean = false) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    var session by remember { mutableStateOf<TgSession?>(null) }
    var startFailed by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    val engine by TdEngine.state.collectAsState()
    // "qr" or "phone": the way the user picked. A QR sign-in left for the phone number starts over (restarting).
    var method by rememberSaveable { mutableStateOf(if (preferQr) "qr" else "phone") }
    var restarting by remember { mutableStateOf(false) }
    // OWN-3: the user's own API ID / hash (my.telegram.org), asked first when the build has none.
    var keysForm by remember { mutableStateOf(dev.asfakul.yumeiro.online.telegram.td.TgAccounts.needsKeys(context)) }
    val keyScope = rememberCoroutineScope()
    if (keysForm) {
        TelegramKeysStep(
            onBack = { if (dev.asfakul.yumeiro.online.telegram.td.TgAccounts.needsKeys(context)) onBack() else keysForm = false },
            onSaved = { keyScope.launch { dev.asfakul.yumeiro.online.telegram.td.TgAccounts.keysChanged(context); session = null; keysForm = false; attempt++ } },
        )
        return
    }

    LaunchedEffect(attempt) {
        startFailed = null
        val s = runCatching { TgAccounts.session(context) }.getOrNull()
        if (s == null) startFailed = (TdEngine.state.value as? TdEngine.State.Failed)?.message
            ?: tr(R.string.telegram_could_not_start_on_this, "Telegram could not start on this device.") else session = s
    }

    Column(Modifier.fillMaxSize().pageBackground().testTag("tg_account")) {
        val s = session
        if (s == null) {
            SubPageHeader(title = tr(R.string.sign_in_to_telegram, "Sign in to Telegram"), subtitle = tr(R.string.getting_ready, "Getting ready"), onBack = onBack)
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                when {
                    startFailed != null -> {
                        Text(startFailed!!, color = p.textSecondary, fontSize = 14.sp, modifier = Modifier.testTag("tg_start_error"))
                        TextButton(onClick = { attempt++ }, modifier = Modifier.testTag("tg_start_retry")) { Text(stringResource(R.string.try_again)) }
                    }
                    engine is TdEngine.State.Downloading -> {
                        val d = engine as TdEngine.State.Downloading
                        Text(stringResource(R.string.downloading_telegram_support_once_about_mb, d.total / 1_000_000), color = p.textPrimary, fontSize = 14.sp)
                        LinearProgressIndicator(
                            progress = { if (d.total > 0) d.done.toFloat() / d.total else 0f },
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag("tg_engine_progress"),
                        )
                    }
                    else -> dev.asfakul.yumeiro.ui.components.YuLoader(Modifier.testTag("tg_starting"), size = 48.dp, label = "Starting Telegram")
                }
            }
            BackHandler { onBack() }
            return@Column
        }
        val state by s.state.collectAsState()
        val editingPhone by s.editingPhone.collectAsState()
        LaunchedEffect(state) {
            if (state is TgAuthState.Ready) onSignedIn()
            // A left QR sign-in closes TDLib; open a fresh one, which starts at the phone question.
            if (state is TgAuthState.Closed && restarting) { restarting = false; session = null; attempt++ }
        }
        // The way the user picked drives TDLib: QR asks for a login link, phone leaves a QR code that is up.
        LaunchedEffect(state is TgAuthState.WaitPhone || state is TgAuthState.WaitCode, state is TgAuthState.WaitQr, method) {
            when {
                method == "qr" && (state is TgAuthState.WaitPhone || (state is TgAuthState.WaitCode && !editingPhone)) -> s.requestQr()
                method == "phone" && state is TgAuthState.WaitQr && !restarting -> { restarting = true; if (!s.restartSignIn()) restarting = false }
            }
        }
        when {
            state is TgAuthState.Ready -> dev.asfakul.yumeiro.ui.components.YuLoader(Modifier.fillMaxWidth().padding(48.dp).testTag("tg_signed_in"), size = 48.dp, label = "Signed in")
            state is TgAuthState.WaitQr && method == "qr" -> QrStep(s, state as TgAuthState.WaitQr, onBack, onPhone = { method = "phone" })
            method == "qr" && (state is TgAuthState.WaitPhone || state is TgAuthState.WaitCode || state is TgAuthState.Starting) -> {
                SubPageHeader(title = tr(R.string.sign_in_to_telegram, "Sign in to Telegram"), subtitle = tr(R.string.scan_with_telegram, "Scan with Telegram"), onBack = onBack)
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val error by s.error.collectAsState()
                    if (error == null) dev.asfakul.yumeiro.ui.components.YuLoader(Modifier.testTag("tg_qr_waiting"), size = 48.dp, label = "Getting a code")
                    ErrorLine(s)
                    TextButton(onClick = { s.clearError(); method = "phone" }, modifier = Modifier.heightIn(min = 48.dp).testTag("tg_qr_phone")) { Text(tr(R.string.use_phone_number_instead, "Use the phone number instead")) }
                }
            }
            method == "phone" && (state is TgAuthState.WaitQr || restarting) -> {
                SubPageHeader(title = tr(R.string.sign_in_to_telegram, "Sign in to Telegram"), subtitle = tr(R.string.getting_ready, "Getting ready"), onBack = onBack)
                dev.asfakul.yumeiro.ui.components.YuLoader(Modifier.fillMaxWidth().padding(48.dp).testTag("tg_starting"), size = 48.dp, label = "Starting Telegram")
                BackHandler { onBack() }
            }
            state is TgAuthState.WaitPhone -> PhoneStep(s, onBack, onOwnKeys = { keysForm = true }, onQr = { method = "qr" })
            editingPhone && state is TgAuthState.WaitCode -> PhoneStep(s, onBack = { s.cancelPhoneEdit() })
            else -> {
                val title = tr(R.string.sign_in_to_telegram, "Sign in to Telegram")
                SubPageHeader(title = title, subtitle = tr(R.string.your_account_stays_on_this_phone, "Your account stays on this phone"), onBack = onBack)
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                    when (val st = state) {
                        is TgAuthState.WaitCode -> CodeStep(s, st)
                        is TgAuthState.WaitPassword -> PasswordStep(s, st)
                        is TgAuthState.WaitRegistration -> RegisterStep(s, st)
                        is TgAuthState.Unsupported -> Text(
                            stringResource(R.string.this_sign_in_step_isnt_supported, st.step),
                            color = p.textSecondary, fontSize = 14.sp, modifier = Modifier.testTag("tg_unsupported"),
                        )
                        TgAuthState.LoggingOut -> Text(stringResource(R.string.signing_out), color = p.textSecondary, modifier = Modifier.testTag("tg_logging_out"))
                        TgAuthState.Closed -> {
                            Text(stringResource(R.string.telegram_closed), color = p.textSecondary)
                            TextButton(onClick = { session = null; attempt++ }, modifier = Modifier.testTag("tg_reopen")) { Text(stringResource(R.string.open_again)) }
                        }
                        else -> dev.asfakul.yumeiro.ui.components.YuLoader(Modifier.testTag("tg_starting"), size = 48.dp, label = "Starting Telegram")
                    }
                }
                // Back on the code step returns to the phone step; elsewhere it leaves (sign-in resumes next time).
                BackHandler {
                    if (state is TgAuthState.WaitCode) s.backToPhone() else onBack()
                }
            }
        }
    }
}

/**
 * r31 §11: the QR sign-in. TDLib renews the link while the code is up, so the picture follows [TgAuthState.WaitQr].
 * Dark modules on white with a quiet zone, the size a phone camera reads from a sofa on a TV.
 */
@Composable
private fun QrStep(s: TgSession, st: TgAuthState.WaitQr, onBack: () -> Unit, onPhone: () -> Unit) {
    val p = LocalMtPalette.current
    val tv = dev.asfakul.yumeiro.ui.tv.LocalTvMode.current
    val qr = remember(st.link) { TgQr.bitmap(st.link, 512)?.asImageBitmap() }
    SubPageHeader(title = tr(R.string.sign_in_to_telegram, "Sign in to Telegram"), subtitle = tr(R.string.scan_with_telegram, "Scan with Telegram"), onBack = onBack)
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(if (tv) 300.dp else 248.dp).clip(yuRound(24)).background(Color.White).padding(14.dp)
                .semantics { contentDescription = tr(R.string.telegram_sign_in_code, "Telegram sign-in code") }.testTag("tg_qr_code"),
            contentAlignment = Alignment.Center,
        ) {
            if (qr != null) androidx.compose.foundation.Image(qr, null, modifier = Modifier.fillMaxSize(), filterQuality = androidx.compose.ui.graphics.FilterQuality.None)
            Box(Modifier.size(52.dp).clip(yuRound(26)).background(Color.White).padding(4.dp), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_brand_telegram), null, tint = TelegramBlue, modifier = Modifier.fillMaxSize().clip(yuRound(22)).background(Color.White))
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(tr(R.string.scan_this_code_with_telegram, "Scan this code with Telegram"), color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        TgQr.steps().forEachIndexed { i, line ->
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.Top) {
                Box(Modifier.size(24.dp).clip(yuRound(12)).background(p.accent.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                    Text("${i + 1}", color = p.accentBright, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                Spacer(Modifier.width(10.dp))
                Text(line, color = p.textSecondary, fontSize = 14.sp, modifier = Modifier.weight(1f))
            }
        }
        ErrorLine(s)
        TextButton(onClick = onPhone, modifier = Modifier.padding(top = 12.dp).heightIn(min = 48.dp).testTag("tg_qr_phone")) {
            Text(tr(R.string.use_phone_number_instead, "Use the phone number instead"))
        }
    }
    BackHandler { onBack() }
}

@Composable
private fun ErrorLine(s: TgSession) {
    val error by s.error.collectAsState()
    error?.let { Text(it, color = androidx.compose.material3.MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp).testTag("tg_error")) }
}

@Composable
private fun SubmitButton(label: String, s: TgSession, enabled: Boolean, tag: String, onClick: suspend () -> Unit) {
    val busy by s.busy.collectAsState()
    val scope = rememberCoroutineScope()
    Button(
        onClick = { scope.launch { onClick() } }, enabled = enabled && !busy,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 12.dp).testTag(tag),
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text(label)
    }
}

@Composable
private fun PhoneStep(s: TgSession, onBack: () -> Unit, onOwnKeys: (() -> Unit)? = null, onQr: (() -> Unit)? = null) {
    val p = LocalMtPalette.current
    var phone by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    SubPageHeader(title = tr(R.string.sign_in_to_telegram, "Sign in to Telegram"), subtitle = tr(R.string.your_account_stays_on_this_phone, "Your account stays on this phone"), onBack = onBack)
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(stringResource(R.string.phone_number), color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Text(stringResource(R.string.with_the_country_code_for_example), color = p.textSecondary, fontSize = 13.sp)
        OutlinedTextField(
            value = phone, onValueChange = { phone = it; s.clearError() }, singleLine = true,
            label = { Text(stringResource(R.string.phone_number)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { scope.launch { s.submitPhone(phone) } }),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).semantics { contentType = ContentType.PhoneNumber }.testTag("tg_phone"),
        )
        ErrorLine(s)
        SubmitButton(tr(R.string.send_code, "Send code"), s, TgAuth.normalizePhone(phone) != null, "tg_phone_go") { s.submitPhone(phone) }
        Text(
            stringResource(R.string.yumeiro_signs_in_with_telegrams_official),
            color = p.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 16.dp),
        )
        if (onQr != null) OutlinedButton(onClick = onQr, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 8.dp).testTag("tg_use_qr")) {
            Icon(Icons.Default.QrCode2, null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(tr(R.string.scan_a_qr_code_instead, "Scan a QR code instead"))
        }
        if (onOwnKeys != null) TextButton(onClick = onOwnKeys, modifier = Modifier.padding(top = 4.dp).testTag("tg_own_keys")) {
            Text(if (dev.asfakul.yumeiro.online.telegram.td.TgKeys.hasOwn(LocalContext.current)) tr(R.string.change_your_api_id_and_hash, "Change your API ID and hash") else tr(R.string.use_your_own_api_id_and, "Use your own API ID and hash"))
        }
    }
    BackHandler { onBack() }
}

@Composable
private fun CodeStep(s: TgSession, st: TgAuthState.WaitCode) {
    val p = LocalMtPalette.current
    var code by rememberSaveable(st.phone) { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val where = when (st.kind) {
        "Telegram app" -> tr(R.string.in_your_telegram_app, "in your Telegram app")
        "SMS" -> tr(R.string.by_sms, "by SMS")
        "call" -> tr(R.string.by_a_phone_call, "by a phone call")
        "Fragment" -> tr(R.string.on_fragment_com, "on fragment.com")
        else -> tr(R.string.to_you, "to you")
    }
    Text(stringResource(R.string.code_sent_to, where, st.phone), color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.testTag("tg_code_where"))
    OutlinedTextField(
        value = code, onValueChange = { code = TgAuth.normalizeCode(it).take(12); s.clearError() }, singleLine = true,
        label = { Text(if (st.length > 0) "${st.length}-digit code" else tr(R.string.code, "Code")) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { scope.launch { s.submitCode(code) } }),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).semantics { contentType = ContentType.SmsOtpCode }.testTag("tg_code"),
    )
    ErrorLine(s)
    SubmitButton(tr(R.string.sign_in, "Sign in"), s, code.isNotEmpty(), "tg_code_go") { s.submitCode(code) }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = { s.backToPhone() }, modifier = Modifier.heightIn(min = 48.dp).testTag("tg_change_phone")) { Text(stringResource(R.string.change_number)) }
        if (st.next != null) TextButton(onClick = { scope.launch { s.resendCode() } }, modifier = Modifier.heightIn(min = 48.dp).testTag("tg_resend")) { Text(stringResource(R.string.send_again)) }
    }
}

@Composable
private fun PasswordStep(s: TgSession, st: TgAuthState.WaitPassword) {
    val p = LocalMtPalette.current
    var pass by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    Text(stringResource(R.string.two_step_verification_password), color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    if (st.hint.isNotBlank()) Text(stringResource(R.string.hint, st.hint), color = p.textSecondary, fontSize = 13.sp, modifier = Modifier.testTag("tg_pass_hint"))
    OutlinedTextField(
        value = pass, onValueChange = { pass = it; s.clearError() }, singleLine = true,
        label = { Text(stringResource(R.string.password)) }, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { scope.launch { s.submitPassword(pass) } }),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).semantics { contentType = ContentType.Password }.testTag("tg_password"),
    )
    ErrorLine(s)
    SubmitButton(tr(R.string.sign_in, "Sign in"), s, pass.isNotEmpty(), "tg_password_go") { s.submitPassword(pass) }
    Text(stringResource(R.string.forgot_it_reset_it_in_the), color = p.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
}

@Composable
private fun RegisterStep(s: TgSession, st: TgAuthState.WaitRegistration) {
    val p = LocalMtPalette.current
    var first by rememberSaveable { mutableStateOf("") }
    var last by rememberSaveable { mutableStateOf("") }
    Text(stringResource(R.string.this_number_has_no_telegram_account), color = p.textPrimary, fontSize = 14.sp)
    OutlinedTextField(first, { first = it; s.clearError() }, singleLine = true, label = { Text(stringResource(R.string.first_name)) },
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).semantics { contentType = ContentType.PersonFirstName }.testTag("tg_first"))
    OutlinedTextField(last, { last = it }, singleLine = true, label = { Text(stringResource(R.string.last_name_optional)) },
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).semantics { contentType = ContentType.PersonLastName }.testTag("tg_last"))
    if (st.termsText.isNotBlank()) Text(st.termsText.take(600), color = p.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
    ErrorLine(s)
    SubmitButton(tr(R.string.create_account, "Create account"), s, first.isNotBlank(), "tg_register_go") { s.register(first, last) }
}

/**
 * OWN-3: the user's own Telegram API ID and API hash (my.telegram.org -> API development tools), like Hikari.
 * Saving them signs every profile out of Telegram on this phone (the old login belongs to the old keys).
 */
@Composable
private fun TelegramKeysStep(onBack: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    var id by rememberSaveable { mutableStateOf("") }
    var hash by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val hasOwn = remember { dev.asfakul.yumeiro.online.telegram.td.TgKeys.hasOwn(context) }
    val hasBuild = remember { dev.asfakul.yumeiro.online.telegram.td.TgKeys.build() != null }
    Column(Modifier.fillMaxSize().pageBackground().testTag("tg_keys")) {
        SubPageHeader(title = tr(R.string.telegram_api_keys, "Telegram API keys"), subtitle = tr(R.string.from_my_telegram_org, "From my.telegram.org"), onBack = onBack)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text(
                tr(R.string.telegram_asks_every_app_for_its, "Telegram asks every app for its own keys. Get yours in a minute: sign in at my.telegram.org, open ") +
                    tr(R.string.api_development_tools_create_an_app, "\"API development tools\", create an app (any name), then copy the App api_id and App api_hash here."),
                color = p.textSecondary, fontSize = 13.sp,
            )
            TextButton(onClick = { runCatching { uri.openUri("https://my.telegram.org/apps") } }, modifier = Modifier.testTag("tg_keys_site")) { Text(stringResource(R.string.open_my_telegram_org)) }
            OutlinedTextField(
                value = id, onValueChange = { id = it.filter { c -> c.isDigit() }.take(10); error = null }, singleLine = true,
                label = { Text(stringResource(R.string.api_id)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("tg_keys_id"),
            )
            OutlinedTextField(
                value = hash, onValueChange = { hash = it.trim().take(32); error = null }, singleLine = true,
                label = { Text(stringResource(R.string.api_hash)) },
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("tg_keys_hash"),
            )
            error?.let { Text(it, color = androidx.compose.material3.MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp).testTag("tg_keys_error")) }
            Button(
                onClick = {
                    val e = dev.asfakul.yumeiro.online.telegram.td.TgKeys.save(context, id, hash)
                    if (e != null) error = e else onSaved()
                },
                enabled = id.isNotEmpty() && hash.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 12.dp).testTag("tg_keys_save"),
            ) { Text(stringResource(R.string.save_and_sign_in)) }
            if (hasOwn && hasBuild) TextButton(onClick = {
                dev.asfakul.yumeiro.online.telegram.td.TgKeys.clear(context); onSaved()
            }, modifier = Modifier.testTag("tg_keys_reset")) { Text(stringResource(R.string.use_yumeiros_keys_again)) }
            Text(
                tr(R.string.the_hash_is_kept_encrypted_on, "The hash is kept encrypted on this phone and never leaves it except to Telegram. Saving new keys signs ") +
                    "every profile out of Telegram on this phone.",
                color = p.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
    BackHandler { onBack() }
}
