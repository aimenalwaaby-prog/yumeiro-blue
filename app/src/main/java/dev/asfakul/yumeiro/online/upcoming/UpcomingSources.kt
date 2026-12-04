/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.upcoming

import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRow

/**
 * R28 item 48: the Upcoming page also reads your own sources (Yumeiro's own, and the 100+ extensions people add).
 * Nothing is fetched for it: only the home pages your sources already saved on the phone are read.
 *
 *  - Rows an extension calls "Upcoming", "Coming soon", "Schedule", "Next season"… are its own release list:
 *    their titles are shown in a "Coming to your sources" shelf, with the extension's sub / dub marks.
 *  - Every title of every saved page is indexed by its folded name, so a calendar entry your sources already list
 *    is marked (how many sources, sub / dub as they say). That is what the Audio and "On my sources" filters use;
 *    a calendar never says whether an anime is dubbed, your sources do.
 *
 * Pure apart from [collect]'s source reads; unit-tested.
 */
object UpcomingSources {
    private val SOON_ROW = Regex(
        "(upcoming|coming\\s*soon|coming\\s*up|soon|schedule|next\\s*season|not\\s*yet\\s*(aired|released)|pre-?release|premiere|anticipated|今後|予定|放送予定|近日)",
        RegexOption.IGNORE_CASE,
    )
    private val DUB = Regex("\\b(dub|dubbed|dual\\s*audio|hindi\\s*dub|eng(lish)?\\s*dub)\\b", RegexOption.IGNORE_CASE)
    private val SUB = Regex("\\b(sub|subbed|subtitled|esub|eng\\s*sub|softsub|hardsub)\\b", RegexOption.IGNORE_CASE)

    fun isSoonRow(title: String): Boolean = SOON_ROW.containsMatchIn(title)

    /** "SUB" / "DUB" an item says it has: the extension's own dub status first, else its title. */
    fun audioOf(item: OnlineItem): Set<String> {
        val out = HashSet<String>(2)
        item.dub.forEach { d -> if (d.startsWith("Dub", true)) out += "DUB"; if (d.startsWith("Sub", true)) out += "SUB" }
        if (out.isEmpty()) {
            if (DUB.containsMatchIn(item.name)) out += "DUB"
            if (SUB.containsMatchIn(item.name)) out += "SUB"
        }
        return out
    }

    data class Hit(val sources: Set<String>, val audio: Set<String>)

    data class Index(val byTitle: Map<String, Hit>, val soon: List<OnlineItem>, val pages: Int = 0) {
        val size get() = byTitle.size
    }

    /** Folded title without release words ("[Dub]", "(Sub)", "Season 2"), so names from calendars and sources meet. */
    fun key(title: String): String = UpcomingFilter.fold(title.replace(BRACKETS, " ").replace(TAIL, " "))

    private val BRACKETS = Regex("[\\[(（【][^\\])）】]{0,40}[\\])）】]")
    private val TAIL = Regex("\\b(dub(bed)?|sub(bed)?|dual\\s*audio|uncensored|season\\s*\\d+|s\\d{1,2}|part\\s*\\d+|\\d{3,4}p)\\b", RegexOption.IGNORE_CASE)

    /** Pure: the index of [pages] (extension name → its saved rows). At most [maxTitles] titles are kept. */
    fun index(pages: List<Pair<String, List<OnlineRow>>>, maxTitles: Int = 20_000, maxSoon: Int = 60): Index {
        val byTitle = HashMap<String, Hit>()
        val soon = ArrayList<OnlineItem>()
        val soonSeen = HashSet<String>()
        for ((api, rows) in pages) for (row in rows) {
            val isSoon = isSoonRow(row.title)
            for (item in row.items) {
                val k = key(item.name)
                if (k.isEmpty()) continue
                val a = audioOf(item)
                val prev = byTitle[k]
                if (prev != null) byTitle[k] = Hit(prev.sources + api, prev.audio + a)
                else if (byTitle.size < maxTitles) byTitle[k] = Hit(setOf(api), a)
                if (isSoon && soon.size < maxSoon && soonSeen.add(k)) soon += item
            }
        }
        return Index(byTitle, soon, pages.size)
    }

    /** Pure: [list] with what your sources say about each title (source count and sub / dub). */
    fun annotate(list: List<Upcoming.Entry>, index: Index): List<Upcoming.Entry> {
        if (index.byTitle.isEmpty()) return list
        return list.map { e ->
            val hit = index.byTitle[key(e.title)] ?: return@map e
            e.copy(onSources = hit.sources.size, audio = e.audio + hit.audio)
        }
    }

    /** Reads every enabled source's saved home page (no network). Call on Dispatchers.IO. */
    suspend fun collect(): Index {
        val apis = runCatching { dev.asfakul.yumeiro.online.ExtensionManager.providers() }.getOrDefault(emptyList())
        val pages = ArrayList<Pair<String, List<OnlineRow>>>(apis.size)
        for (api in apis.take(400)) {
            val rows = runCatching { dev.asfakul.yumeiro.online.OnlineRepository.feedHome(api) }.getOrNull() ?: continue
            pages += api.name to rows
        }
        return index(pages)
    }
}
