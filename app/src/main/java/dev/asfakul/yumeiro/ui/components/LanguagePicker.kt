/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.WorldLanguages
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import java.util.Locale

/** Code the picker returns for its "All languages" row (only shown when [LanguagePickerDialog]'s allLabel is set). */
const val PICK_ALL_LANGUAGES = "all"

/**
 * R28 item 51: pick a language without knowing its code. Search by name (app language or English), native
 * name, code or country, or browse By country (India → Hindi, Bengali, Tamil, Telugu, Kannada, …). Every row is
 * a plain clickable, so it works with touch and the TV remote. [allowed] limits the list (an engine's languages);
 * [allLabel] adds an "All languages" row on top.
 *
 * Test tags: lang_picker, lang_picker_search, lang_picker_tab_lang, lang_picker_tab_country, lang_country_XX,
 * lang_picker_back, lang_pick_<code>.
 */
@Composable
fun LanguagePickerDialog(
    title: String,
    selected: String?,
    onDismiss: () -> Unit,
    allowed: Set<String>? = null,
    allLabel: String? = null,
    onPick: (String) -> Unit,
) {
    val display = LocalConfiguration.current.locales[0] ?: Locale.ROOT
    var query by rememberSaveable { mutableStateOf("") }
    var byCountry by rememberSaveable { mutableStateOf(false) }
    var country by rememberSaveable { mutableStateOf<String?>(null) }
    val all = remember(display, allowed) { WorldLanguages.all(display).filter { allowed == null || it.code in allowed } }
    val countries = remember(display, allowed) {
        WorldLanguages.countries(display).map { c -> c.copy(languages = c.languages.filter { allowed == null || it in allowed }) }
            .filter { it.languages.isNotEmpty() }
    }
    val byCode = remember(all) { all.associateBy { it.code } }

    TsukiDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("lang_picker"),
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    query, { query = it; country = null }, singleLine = true,
                    placeholder = { Text(tr(R.string.lp_search, "Search languages or countries"), maxLines = 1) },
                    modifier = Modifier.fillMaxWidth().testTag("lang_picker_search"),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!byCountry, { byCountry = false; country = null }, { Text(tr(R.string.lp_languages, "Languages")) },
                        modifier = Modifier.testTag("lang_picker_tab_lang"))
                    FilterChip(byCountry, { byCountry = true; country = null }, { Text(tr(R.string.lp_by_country, "By country")) },
                        modifier = Modifier.testTag("lang_picker_tab_country"))
                }
                val q = query.trim()
                val openCountry = country?.let { cc -> countries.firstOrNull { it.code == cc } }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp).testTag("lang_picker_list")) {
                    when {
                        openCountry != null -> {
                            item(key = "back") {
                                Row(Modifier.fillMaxWidth().clickable { country = null }.padding(vertical = 10.dp, horizontal = 4.dp).testTag("lang_picker_back"),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = TextSecondary)
                                    Text(openCountry.name, color = TextPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
                                }
                            }
                            items(openCountry.languages.mapNotNull { byCode[it] }, key = { "c_" + it.code }) { l -> LangRow(l, selected, onPick) }
                        }
                        byCountry -> {
                            val shown = if (q.isEmpty()) countries else countries.filter { c ->
                                c.name.contains(q, ignoreCase = true) || c.code.equals(q, ignoreCase = true) ||
                                    Locale("", c.code).getDisplayCountry(Locale.ENGLISH).contains(q, ignoreCase = true)
                            }
                            if (shown.isEmpty()) item(key = "none") { NoMatch(q) }
                            items(shown, key = { "k_" + it.code }) { c ->
                                Column(Modifier.fillMaxWidth().clickable { country = c.code }.padding(vertical = 10.dp, horizontal = 4.dp).testTag("lang_country_${c.code}")) {
                                    Text(c.name, color = TextPrimary, fontSize = 15.sp)
                                    Text(c.languages.mapNotNull { byCode[it]?.name }.joinToString(", "), color = TextTertiary, fontSize = 12.sp,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        else -> {
                            if (allLabel != null && q.isEmpty()) item(key = "all") {
                                Row(Modifier.fillMaxWidth().clickable { onPick(PICK_ALL_LANGUAGES) }.padding(vertical = 10.dp, horizontal = 4.dp)
                                    .testTag("lang_pick_$PICK_ALL_LANGUAGES"), verticalAlignment = Alignment.CenterVertically) {
                                    Text(allLabel, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                    if (selected == PICK_ALL_LANGUAGES) Icon(Icons.Default.Check, null, tint = SpotifyGreen)
                                }
                            }
                            val shown = if (q.isEmpty()) all else WorldLanguages.search(q, display, allowed)
                            if (shown.isEmpty()) item(key = "none") { NoMatch(q) }
                            items(shown, key = { "l_" + it.code }) { l -> LangRow(l, selected, onPick) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel, "Cancel")) } },
    )
}

@Composable
private fun NoMatch(q: String) {
    Text(tr(R.string.lp_no_match, "No language matches \u201c%1\$s\u201d", q), color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
}

@Composable
private fun LangRow(l: WorldLanguages.Language, selected: String?, onPick: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onPick(l.code) }.padding(vertical = 10.dp, horizontal = 4.dp).testTag("lang_pick_${l.code}"),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(l.name, color = TextPrimary, fontSize = 15.sp, fontWeight = if (l.code == selected) FontWeight.SemiBold else FontWeight.Normal)
            if (l.native.isNotBlank() && !l.native.equals(l.name, ignoreCase = true)) Text(l.native, color = TextTertiary, fontSize = 12.sp)
        }
        Text(l.code, color = TextTertiary, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 6.dp))
        if (l.code == selected) Icon(Icons.Default.Check, tr(R.string.selected, "Selected"), tint = SpotifyGreen)
    }
}

/**
 * R28 item 51: pick a country (for the subtitle search filter: a country stands for all its languages).
 * Returns null for [anyLabel]'s row. Test tags: country_picker, country_picker_search, country_pick_XX, country_pick_any.
 */
@Composable
fun CountryPickerDialog(title: String, selected: String?, anyLabel: String, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    val display = LocalConfiguration.current.locales[0] ?: Locale.ROOT
    var query by rememberSaveable { mutableStateOf("") }
    val countries = remember(display) { WorldLanguages.countries(display) }
    TsukiDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("country_picker"),
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(query, { query = it }, singleLine = true,
                    placeholder = { Text(tr(R.string.lp_search_country, "Search countries"), maxLines = 1) },
                    modifier = Modifier.fillMaxWidth().testTag("country_picker_search"))
                val q = query.trim()
                val shown = if (q.isEmpty()) countries else countries.filter { c ->
                    c.name.contains(q, ignoreCase = true) || c.code.equals(q, ignoreCase = true) ||
                        Locale("", c.code).getDisplayCountry(Locale.ENGLISH).contains(q, ignoreCase = true)
                }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                    if (q.isEmpty()) item(key = "any") {
                        Row(Modifier.fillMaxWidth().clickable { onPick(null) }.padding(vertical = 10.dp, horizontal = 4.dp).testTag("country_pick_any"),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(anyLabel, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            if (selected == null) Icon(Icons.Default.Check, null, tint = SpotifyGreen)
                        }
                    }
                    items(shown, key = { it.code }) { c ->
                        Row(Modifier.fillMaxWidth().clickable { onPick(c.code) }.padding(vertical = 10.dp, horizontal = 4.dp).testTag("country_pick_${c.code}"),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(c.name, color = TextPrimary, fontSize = 15.sp, fontWeight = if (c.code == selected) FontWeight.SemiBold else FontWeight.Normal)
                                Text(c.languages.joinToString(", ") { WorldLanguages.name(it, display) }, color = TextTertiary, fontSize = 12.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (c.code == selected) Icon(Icons.Default.Check, null, tint = SpotifyGreen)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel, "Cancel")) } },
    )
}
