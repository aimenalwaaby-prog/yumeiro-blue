/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.intel

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.SentimentNeutral
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.intel.TasteSignals
import dev.asfakul.yumeiro.ui.components.FilterPill
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The icon of each rating (same everywhere the rating is asked). */
internal fun TasteSignals.Feedback.icon(): ImageVector = when (this) {
    TasteSignals.Feedback.LOVED -> Icons.Default.Favorite
    TasteSignals.Feedback.LIKED -> Icons.Default.ThumbUp
    TasteSignals.Feedback.OKAY -> Icons.Default.SentimentNeutral
    TasteSignals.Feedback.NOT_FOR_ME -> Icons.Default.ThumbDown
}

/** r32 item 21: the filled icon of a picked rating (the player's Like segment shows it once a rating is set). */
internal fun ratingIcon(f: TasteSignals.Feedback): ImageVector = f.icon()

/**
 * B20: "Loved it / Liked it / It was okay / Not for me" on a title page. Tapping the chosen one again clears it.
 * The rating is this profile's own and only shapes its For You picks (and its AI context when AI is set up).
 * Nothing is saved while incognito is on, and the row says so.
 */
@Composable
fun TasteFeedbackRow(ref: TasteSignals.Ref?, modifier: Modifier = Modifier) {
    if (ref == null || ref.adult) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val version by TasteSignals.version.collectAsState()
    val incognito by dev.asfakul.yumeiro.security.Privacy.incognito.collectAsState()
    var current by remember(ref.key) { mutableStateOf<TasteSignals.Feedback?>(null) }
    LaunchedEffect(ref.key, version) {
        current = withContext(Dispatchers.IO) { TasteSignals.get(context, ref.key)?.feedback }
    }
    Column(modifier.testTag("taste_feedback")) {
        Text(stringResource(R.string.tf_how_was_it), color = TextSecondary, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TasteSignals.Feedback.entries.forEach { f ->
                FilterPill(
                    label = f.label, selected = current == f, icon = f.icon(), testTag = "taste_fb_${f.code}",
                    onClick = {
                        if (incognito) return@FilterPill
                        val next = if (current == f) null else f
                        current = next
                        scope.launch(Dispatchers.IO) { TasteSignals.setFeedback(context, ref, next) }
                    },
                )
            }
        }
        Text(
            if (incognito) tr(R.string.incognito_is_on_ratings_arent_saved, "Incognito is on: ratings aren't saved.") else tr(R.string.fy_profile_only, "Only this profile's picks use it."),
            color = TextTertiary, fontSize = 11.sp, modifier = Modifier.testTag("taste_feedback_note"),
        )
    }
}

/**
 * R28 item 13: the rating no longer sits on the title page as a full row. The page has one small "Rate" pill
 * (showing the rating once given) that opens [TasteFeedbackSheet] on demand.
 */
@Composable
fun TasteRateButton(ref: TasteSignals.Ref?, modifier: Modifier = Modifier) {
    if (ref == null || ref.adult) return
    val context = LocalContext.current
    val version by TasteSignals.version.collectAsState()
    var current by remember(ref.key) { mutableStateOf<TasteSignals.Feedback?>(null) }
    var open by remember(ref.key) { mutableStateOf(false) }
    LaunchedEffect(ref.key, version) { current = withContext(Dispatchers.IO) { TasteSignals.get(context, ref.key)?.feedback } }
    FilterPill(
        label = current?.label ?: tr(R.string.rate, "Rate"), selected = current != null, icon = current?.icon() ?: Icons.Default.ThumbUp,
        testTag = "taste_rate_button", modifier = modifier, onClick = { open = true },
    )
    if (open) TasteFeedbackSheet(ref, title = null) { open = false }
}

/** R28 item 13: "How was it?" as a modal bottom sheet (on demand from the title page, or after finishing a title). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TasteFeedbackSheet(ref: TasteSignals.Ref, title: String?, onDismiss: () -> Unit) {
    val p = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current
    dev.asfakul.yumeiro.ui.components.YuSheet(
        onDismissRequest = onDismiss, containerColor = p.surfaceContainerHigh,
        dragHandle = dev.asfakul.yumeiro.ui.components.sheetDragHandle(), modifier = Modifier.testTag("taste_feedback_sheet"),
    ) {
        TasteFeedbackBody(ref, title, Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp), onPicked = onDismiss)
    }
}

/** The "How was it?" picks: in the sheet above, and inline in the player's Rate tab (r31 §10). */
@Composable
fun TasteFeedbackBody(ref: TasteSignals.Ref, title: String?, modifier: Modifier = Modifier, onPicked: () -> Unit = {}, onChange: (TasteSignals.Feedback?) -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val p = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current
    val incognito by dev.asfakul.yumeiro.security.Privacy.incognito.collectAsState()
    var current by remember(ref.key) { mutableStateOf<TasteSignals.Feedback?>(null) }
    LaunchedEffect(ref.key) { current = withContext(Dispatchers.IO) { TasteSignals.get(context, ref.key)?.feedback } }
        Column(
            modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title ?: stringResource(R.string.tf_how_was_it), style = dev.asfakul.yumeiro.ui.theme.SectionTitleStyle, color = p.textPrimary, maxLines = 2)
            if (title != null) Text(stringResource(R.string.tf_how_was_it), color = TextSecondary, fontSize = 13.sp)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TasteSignals.Feedback.entries.forEach { f ->
                    FilterPill(
                        label = f.label, selected = current == f, icon = f.icon(), testTag = "taste_fb_${f.code}",
                        onClick = {
                            if (incognito) return@FilterPill
                            val next = if (current == f) null else f
                            current = next
                            onChange(next)
                            scope.launch(Dispatchers.IO) { TasteSignals.setFeedback(context, ref, next) }
                            if (next != null) onPicked()
                        },
                    )
                }
            }
            Text(
                if (incognito) tr(R.string.incognito_is_on_ratings_arent_saved, "Incognito is on: ratings aren't saved.") else tr(R.string.fy_profile_only, "Only this profile's picks use it."),
                color = TextTertiary, fontSize = 11.sp, modifier = Modifier.testTag("taste_feedback_note"),
            )
        }
}

/**
 * R28 item 13: after a title is finished (first completion, not rated, not asked) and the player has closed,
 * "How was it?" opens once as a modal. "Not now" (dismiss) counts as asked, so it never nags.
 */
@Composable
fun FinishedRatingHost(playerOpen: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val key by TasteSignals.finished.collectAsState()
    var entry by remember { mutableStateOf<TasteSignals.Entry?>(null) }
    LaunchedEffect(key, playerOpen) {
        val k = key
        entry = if (k == null || playerOpen) null else withContext(Dispatchers.IO) {
            TasteSignals.get(context, k)?.takeIf { it.feedback == null && it.promptedAt == 0L }
        }
        if (k != null && !playerOpen && entry == null) TasteSignals.clearFinished()
    }
    val e = entry ?: return
    val ref = remember(e.key) { TasteSignals.Ref(e.key, e.category, e.title, e.cover, e.year, e.ids) }
    TasteFeedbackSheet(ref, title = stringResource(R.string.tf_you_finished, e.title)) {
        entry = null
        TasteSignals.clearFinished()
        scope.launch(Dispatchers.IO) { TasteSignals.prompted(context, ref) }
    }
}
