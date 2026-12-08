/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.library.LibraryCategories.Builtin
import dev.asfakul.yumeiro.library.LibraryCategories.Domain
import dev.asfakul.yumeiro.ui.components.FilterPill
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.theme.DarkOutline
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary

/*
 * r37 item 7: the category tabs over the Library (video) and Reading shelves, the Edit categories sheet and the
 * Set categories sheet (long-press a title). One sheet style (YuSheet), one dialog style (TsukiDialog).
 */

/** The name a person reads for [c] on [domain]: their own name, else the default's. */
fun categoryLabel(domain: Domain, c: LibraryCategories.Category): String = c.name ?: when (c.builtin) {
    Builtin.FAVORITES -> tr(R.string.favorites, "Favorites")
    Builtin.WATCHING -> if (domain == Domain.READING) tr(R.string.reading, "Reading") else tr(R.string.watching, "Watching")
    Builtin.COMPLETED -> tr(R.string.lc_completed, "Completed")
    Builtin.ON_HOLD -> tr(R.string.lc_on_hold, "On Hold")
    Builtin.PLANNING -> if (domain == Domain.READING) tr(R.string.lc_plan_to_read, "Plan to Read") else tr(R.string.lc_plan_to_watch, "Planning to Watch")
    Builtin.DROPPED -> tr(R.string.lc_dropped, "Dropped")
    null -> c.id
}

/** All, then every category with its count, then the edit button. [selected] null = All. */
@Composable
internal fun CategoryTabsRow(
    domain: Domain, data: LibraryCategories.Data, counts: Map<String, Int>, total: Int,
    selected: String?, onSelect: (String?) -> Unit, onEdit: () -> Unit, modifier: Modifier = Modifier,
) {
    val tag = "lib_cat_" + domain.name.lowercase()
    Row(modifier.fillMaxWidth().testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f).testTag("${tag}_tabs"), horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(end = 4.dp)) {
            item("all") { FilterPill("${tr(R.string.all, "All")} · $total", selected == null, { onSelect(null) }, testTag = "${tag}_all") }
            items(data.categories, key = { it.id }) { c ->
                FilterPill("${categoryLabel(domain, c)} · ${counts[c.id] ?: 0}", selected == c.id, { onSelect(c.id) }, testTag = "${tag}_${c.id}")
            }
        }
        IconButton(onClick = onEdit, modifier = Modifier.testTag("${tag}_edit")) {
            Icon(Icons.Default.Edit, tr(R.string.lc_edit_categories, "Edit categories"), tint = TextSecondary)
        }
    }
}

/** Empty state of one category. */
@Composable
internal fun CategoryEmpty(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(vertical = 18.dp).testTag("lib_cat_empty"), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(tr(R.string.lc_empty, "Nothing in this category yet"), color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Text(tr(R.string.lc_empty_hint, "Long-press a title to put it in a category."), color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

private fun problemText(p: LibraryCategories.Problem): String = when (p) {
    LibraryCategories.Problem.BLANK -> ""
    LibraryCategories.Problem.TOO_LONG -> tr(R.string.lc_too_long, "Use up to %1\$d characters", LibraryCategories.MAX_NAME)
    LibraryCategories.Problem.TAKEN -> tr(R.string.lc_taken, "A category with this name already exists")
    LibraryCategories.Problem.TOO_MANY -> tr(R.string.lc_too_many, "You can have up to %1\$d categories of your own", LibraryCategories.MAX_CUSTOM)
}

/** Name dialog for New category and Rename. */
@Composable
private fun CategoryNameDialog(title: String, initial: String, problem: (String) -> LibraryCategories.Problem?, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    val p = problem(name)
    TsukiDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = TextPrimary) },
        text = {
            Column {
                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(LibraryCategories.MAX_NAME + 10) }, singleLine = true,
                    placeholder = { Text(tr(R.string.lc_name, "Category name"), color = TextTertiary) },
                    isError = p != null && p != LibraryCategories.Problem.BLANK,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SpotifyGreen, unfocusedBorderColor = DarkOutline, focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary),
                    modifier = Modifier.fillMaxWidth().testTag("lib_cat_name_input"),
                )
                if (p != null && p != LibraryCategories.Problem.BLANK) Text(problemText(p), color = MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp).testTag("lib_cat_name_problem"))
            }
        },
        confirmButton = {
            TextButton(onClick = { onDone(name.trim()) }, enabled = p == null, modifier = Modifier.testTag("lib_cat_name_ok")) {
                Text(tr(R.string.save, "Save"), color = if (p == null) SpotifyGreen else TextTertiary, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel, "Cancel"), color = TextSecondary) } },
    )
}

/** Edit categories: new, rename, move up / down, delete (own categories only; their titles stay). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun CategoryEditSheet(domain: Domain, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val data by LibraryCategories.Store.state(domain).collectAsState()
    val label = { c: LibraryCategories.Category -> categoryLabel(domain, c) }
    var naming by remember { mutableStateOf<LibraryCategories.Category?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<LibraryCategories.Category?>(null) }
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 20.dp).testTag("lib_cat_edit_sheet")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.lc_edit_categories, "Edit categories"), style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = { creating = true }, modifier = Modifier.testTag("lib_cat_new")) {
                    Icon(Icons.Default.Add, null, tint = SpotifyGreen, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(4.dp))
                    Text(tr(R.string.lc_new, "New category"), color = SpotifyGreen, fontWeight = FontWeight.SemiBold)
                }
            }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                data.categories.forEachIndexed { i, c ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("lib_cat_row_${c.id}"), verticalAlignment = Alignment.CenterVertically) {
                        Text(label(c), color = TextPrimary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        IconButton(onClick = { naming = c }, modifier = Modifier.testTag("lib_cat_rename_${c.id}")) { Icon(Icons.Default.Edit, tr(R.string.rename, "Rename"), tint = TextSecondary) }
                        IconButton(onClick = { LibraryCategories.Store.update(context, domain) { it.move(c.id, -1) } }, enabled = i > 0, modifier = Modifier.testTag("lib_cat_up_${c.id}")) {
                            Icon(Icons.Default.KeyboardArrowUp, tr(R.string.move_up, "Move up"), tint = if (i > 0) TextSecondary else TextTertiary.copy(alpha = 0.4f))
                        }
                        IconButton(onClick = { LibraryCategories.Store.update(context, domain) { it.move(c.id, 1) } }, enabled = i < data.categories.lastIndex, modifier = Modifier.testTag("lib_cat_down_${c.id}")) {
                            Icon(Icons.Default.KeyboardArrowDown, tr(R.string.move_down, "Move down"), tint = if (i < data.categories.lastIndex) TextSecondary else TextTertiary.copy(alpha = 0.4f))
                        }
                        if (c.builtin == null) IconButton(onClick = { deleting = c }, modifier = Modifier.testTag("lib_cat_delete_${c.id}")) { Icon(Icons.Default.Delete, tr(R.string.delete, "Delete"), tint = TextSecondary) }
                        else Spacer(Modifier.width(48.dp))
                    }
                }
            }
        }
    }
    if (creating) CategoryNameDialog(tr(R.string.lc_new, "New category"), "", { data.problem(it, label) }, { creating = false }) { n ->
        LibraryCategories.Store.update(context, domain) { it.create(n, label).first }; creating = false
    }
    naming?.let { c ->
        CategoryNameDialog(tr(R.string.lc_rename, "Rename category"), label(c), { data.problem(it, label, except = c.id) }, { naming = null }) { n ->
            LibraryCategories.Store.update(context, domain) { it.rename(c.id, n, label) }; naming = null
        }
    }
    deleting?.let { c ->
        TsukiDialog(
            onDismissRequest = { deleting = null },
            title = { Text(tr(R.string.lc_delete_q, "Delete “%1\$s”?", label(c)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = TextPrimary) },
            text = { Text(tr(R.string.lc_delete_note, "Its titles stay in your library."), color = TextSecondary) },
            confirmButton = { TextButton(onClick = { LibraryCategories.Store.update(context, domain) { it.delete(c.id) }; deleting = null }, modifier = Modifier.testTag("lib_cat_delete_ok")) { Text(tr(R.string.delete, "Delete"), color = SpotifyGreen, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(tr(R.string.cancel, "Cancel"), color = TextSecondary) } },
            tone = dev.asfakul.yumeiro.ui.components.DialogTone.DANGER,
        )
    }
}

/**
 * Set categories for one title: a check per category, Save. On Video one status default is kept (the last one
 * ticked replaces the other status), Favorites and own categories add up. [onRemove]: Remove from library.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun CategoryPickSheet(domain: Domain, title: String, initial: Set<String>, onDismiss: () -> Unit, onRemove: (() -> Unit)?, onSave: (List<String>) -> Unit) {
    val data by LibraryCategories.Store.state(domain).collectAsState()
    val picked = remember { mutableStateListOf<String>().apply { addAll(data.categories.map { it.id }.filter { it in initial }) } }
    fun toggle(id: String) {
        if (id in picked) { picked.remove(id); return }
        // Video: one status (Watching, Completed, ...) at a time; Favorites and own categories add up.
        if (domain == Domain.VIDEO && Builtin.of(id)?.status != null) picked.removeAll { Builtin.of(it)?.status != null }
        picked.add(id)
    }
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 20.dp).testTag("lib_cat_pick_sheet")) {
            Text(tr(R.string.lc_set, "Set categories"), style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            Text(title, color = TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                data.categories.forEach { c ->
                    val on = c.id in picked
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Checkbox) { toggle(c.id) }.testTag("lib_cat_pick_${c.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(on, { toggle(c.id) }, colors = CheckboxDefaults.colors(checkedColor = SpotifyGreen))
                        Text(categoryLabel(domain, c), color = TextPrimary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onRemove != null) TextButton(onClick = { onRemove(); onDismiss() }, modifier = Modifier.testTag("lib_cat_pick_remove")) {
                    Text(tr(R.string.lc_remove, "Remove from library"), color = TextSecondary)
                }
                Spacer(Modifier.weight(1f))
                // Video: an empty pick would leave the title nowhere; Remove from library says that plainly.
                val ok = domain == Domain.READING || picked.isNotEmpty()
                TextButton(onClick = { onSave(picked.toList()); onDismiss() }, enabled = ok, modifier = Modifier.testTag("lib_cat_pick_save")) {
                    Text(tr(R.string.save, "Save"), color = if (ok) SpotifyGreen else TextTertiary, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/** r37 item 7: Reading's categories (one set for manga and novels), loaded for the current profile. */
@Composable
internal fun readingCategories(): LibraryCategories.Data {
    val context = LocalContext.current
    val profile by dev.asfakul.yumeiro.profiles.Profiles.currentFlow.collectAsState()
    androidx.compose.runtime.LaunchedEffect(profile) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { LibraryCategories.Store.ensureLoaded(context, Domain.READING) } }
    }
    return LibraryCategories.Store.state(Domain.READING).collectAsState().value
}

/** Reading's category tabs over [saved] (keys from [key]); returns the titles in the picked category. */
internal fun <T> androidx.compose.foundation.lazy.LazyListScope.readingCategoryTabs(
    data: LibraryCategories.Data, saved: List<T>, key: (T) -> String, selected: String?, onSelect: (String?) -> Unit, onEdit: () -> Unit,
) {
    val counts = HashMap<String, Int>()
    saved.forEach { e -> data.of(key(e)).forEach { counts[it] = (counts[it] ?: 0) + 1 } }
    item(key = "lib_cat_tabs") { CategoryTabsRow(Domain.READING, data, counts, saved.size, selected, onSelect, onEdit) }
}

/** The picked Reading category when it still exists, else All (null). */
internal fun validCategory(data: LibraryCategories.Data, id: String?): String? = id?.takeIf { i -> data.categories.any { it.id == i } }

/** Reading item keys: manga and novels share one category set, so each key says which it is. */
internal fun mangaCategoryKey(e: dev.asfakul.yumeiro.sources.manga.MangaLibrary.Entry) = "m:" + e.key
internal fun novelCategoryKey(e: dev.asfakul.yumeiro.sources.novel.NovelLibrary.Entry) = "n:" + e.key
