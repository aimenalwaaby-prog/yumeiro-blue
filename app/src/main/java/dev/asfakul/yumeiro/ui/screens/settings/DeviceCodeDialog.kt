/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.components.DialogTone
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.l10n.tr
import kotlinx.coroutines.delay

/**
 * R35 item 3: the Trakt and Simkl "enter this code" window. It had no Cancel button and ignored Back, and the
 * app kept waiting for up to 15 minutes, so a refused sign-in (Trakt: "This app is still in development")
 * left the screen stuck behind it. Now Back, Cancel and the timer all close it and stop the wait.
 */
@Composable
internal fun DeviceCodeDialog(
    service: String,
    userCode: String,
    url: String,
    expiresSec: Int,
    tag: String,
    note: String? = null,
    onOpen: () -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    var left by remember(userCode) { mutableLongStateOf(expiresSec.toLong().coerceAtLeast(0)) }
    LaunchedEffect(userCode) { while (left > 0) { delay(1000); left-- }; onCancel() }
    TsukiDialog(
        tone = DialogTone.INFO,
        onDismissRequest = onCancel,
        modifier = Modifier.testTag("${tag}_code_dialog"),
        title = { Text(tr(R.string.approve_on_service, "Approve on %1\$s", service)) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(tr(R.string.open_on_any_device_and_enter, "Open %1\$s on any device and enter", url), color = TextSecondary)
                Text(userCode, color = TextPrimary, fontSize = 28.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(12.dp).testTag("${tag}_code"))
                LinearProgressIndicator(color = SpotifyGreen, trackColor = GlassFill, modifier = Modifier.fillMaxWidth())
                Text(tr(R.string.code_expires_in, "Code expires in %1\$s", "%d:%02d".format(left / 60, left % 60)),
                    color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                if (note != null) Text(note, color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp).testTag("${tag}_code_note"))
                Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = { copyToClipboard(context, service, userCode) }, modifier = Modifier.testTag("${tag}_code_copy")) {
                        Text(tr(R.string.copy_code, "Copy code"), color = SpotifyGreen)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onOpen, modifier = Modifier.testTag("${tag}_code_open")) { Text(tr(R.string.open_service, "Open %1\$s", service)) } },
        dismissButton = { TextButton(onClick = onCancel, modifier = Modifier.testTag("${tag}_code_cancel")) { Text(tr(R.string.cancel, "Cancel")) } },
    )
}
