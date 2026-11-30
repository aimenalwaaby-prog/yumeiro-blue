/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.upcoming

import dev.asfakul.yumeiro.sources.hub.GenreCatalog
import dev.asfakul.yumeiro.sources.hub.HubDiscover
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * R28 item 48 (owner: "the entire filter system is worst… web series across all countries, anime by dub/sub/country,
 * movies by dub/sub/country, India's many industries (Bollywood, Kannada, Tamil, Telugu…), and no genre"). The whole
 * Upcoming filter state in one value, pure and unit-tested:
 *
 *  - [Type]: series, web series (streaming channels), movies, anime.
 *  - Where: schedule country (any ISO country), film industry (country of origin + original language), original
 *    language (any ISO 639-1 code).
 *  - What: genres (several, all must match), status (premieres / new episodes), platform or channel, audio (sub /
 *    dub, from what your own sources say), only titles your sources already have.
 *  - When: a window (a week … three months) and one day; sort by date, popularity or title.
 *
 * Server-side filters ([hubQuery]) go to Yumeiro Cloud's TMDB Discover, so the choice really changes what is fetched
 * (not just what is hidden); every filter then also runs on the result ([apply]), so each source behaves the same.
 * Options are built from what is loaded ([options]): a filter with nothing to choose is not offered. The state is
 * saved per profile ([encode] / [decode]).
 */
object UpcomingQuery {
    private val PAGE_PARAM = Regex("&?page=\\d+")
    enum class Type(val label: String) { SERIES("Series"), WEB("Web series"), MOVIES("Movies"), ANIME("Anime") }
    enum class Audio(val label: String) { ANY("Any audio"), SUB("Subbed"), DUB("Dubbed") }
    enum class Status(val label: String) { ANY("Everything"), PREMIERES("Premieres and new seasons"), EPISODES("New episodes") }
    enum class Sort(val label: String) { DATE("Release date"), POPULAR("Most popular"), TITLE("Title A-Z") }
    enum class Window(val days: Int, val label: String) { WEEK(7, "Next 7 days"), TWO_WEEKS(14, "Next 2 weeks"), MONTH(30, "Next 30 days"), TWO_MONTHS(60, "Next 2 months"), THREE_MONTHS(90, "Next 3 months") }

    /** A film or TV industry: where it is made and in which language (Telugu films are Indian films in Telugu). */
    data class Industry(val id: String, val name: String, val origin: String, val lang: String)

    /** Industries offered first; any other country / language pair is reachable through Country + Language. */
    val INDUSTRIES = listOf(
        Industry("bollywood", "Bollywood (Hindi)", "IN", "hi"),
        Industry("tollywood", "Tollywood (Telugu)", "IN", "te"),
        Industry("kollywood", "Kollywood (Tamil)", "IN", "ta"),
        Industry("sandalwood", "Sandalwood (Kannada)", "IN", "kn"),
        Industry("mollywood", "Mollywood (Malayalam)", "IN", "ml"),
        Industry("bengali_in", "Bengali (India)", "IN", "bn"),
        Industry("marathi", "Marathi", "IN", "mr"),
        Industry("punjabi", "Pollywood (Punjabi)", "IN", "pa"),
        Industry("gujarati", "Dhollywood (Gujarati)", "IN", "gu"),
        Industry("odia", "Ollywood (Odia)", "IN", "or"),
        Industry("assamese", "Assamese", "IN", "as"),
        Industry("dhallywood", "Dhallywood (Bangladesh)", "BD", "bn"),
        Industry("lollywood", "Lollywood (Pakistan, Urdu)", "PK", "ur"),
        Industry("nepali", "Nepali", "NP", "ne"),
        Industry("sinhala", "Sinhala (Sri Lanka)", "LK", "si"),
        Industry("hollywood", "Hollywood", "US", "en"),
        Industry("british", "British", "GB", "en"),
        Industry("korean", "Korean", "KR", "ko"),
        Industry("japanese", "Japanese", "JP", "ja"),
        Industry("chinese", "Chinese (Mainland)", "CN", "zh"),
        Industry("hongkong", "Hong Kong (Cantonese)", "HK", "cn"),
        Industry("taiwanese", "Taiwanese", "TW", "zh"),
        Industry("thai", "Thai", "TH", "th"),
        Industry("filipino", "Filipino", "PH", "tl"),
        Industry("indonesian", "Indonesian", "ID", "id"),
        Industry("turkish", "Turkish", "TR", "tr"),
        Industry("egyptian", "Egyptian (Arabic)", "EG", "ar"),
        Industry("iranian", "Iranian (Persian)", "IR", "fa"),
        Industry("nollywood", "Nollywood (Nigeria)", "NG", "en"),
        Industry("spanish", "Spanish", "ES", "es"),
        Industry("mexican", "Mexican", "MX", "es"),
        Industry("brazilian", "Brazilian", "BR", "pt"),
        Industry("french", "French", "FR", "fr"),
        Industry("german", "German", "DE", "de"),
        Industry("italian", "Italian", "IT", "it"),
        Industry("russian", "Russian", "RU", "ru"),
    )

    fun industry(id: String?): Industry? = id?.let { i -> INDUSTRIES.firstOrNull { it.id == i } }

    data class Query(
        val type: Type = Type.SERIES,
        val country: String? = null,
        val industry: String? = null,
        val lang: String? = null,
        val genres: Set<String> = emptySet(),
        val status: Status = Status.ANY,
        val audio: Audio = Audio.ANY,
        val network: String? = null,
        /** A streaming service id on Yumeiro Cloud (TMDB watch provider), with the region it is for. */
        val provider: Int? = null,
        val providerName: String? = null,
        val onSources: Boolean = false,
        val window: Window = Window.TWO_MONTHS,
        val day: LocalDate? = null,
        val sort: Sort = Sort.DATE,
        val text: String = "",
    ) {
        val kind: Upcoming.Kind get() = when (type) { Type.SERIES, Type.WEB -> Upcoming.Kind.SERIES; Type.MOVIES -> Upcoming.Kind.MOVIES; Type.ANIME -> Upcoming.Kind.ANIME }
        /** Country of origin the list is about (an industry's country wins). */
        val origin: String? get() = industry(industry)?.origin ?: country?.takeIf { it.length == 2 }
        /** Original language the list is about (an industry's language wins). */
        val language: String? get() = industry(industry)?.lang ?: lang
    }

    /** Filters that are on (search text, sort and the default window are not counted). */
    fun activeCount(q: Query): Int = listOf(
        q.country != null, q.industry != null, q.lang != null, q.status != Status.ANY, q.audio != Audio.ANY,
        q.network != null, q.provider != null, q.onSources, q.window != Window.TWO_MONTHS, q.day != null,
    ).count { it } + q.genres.size

    /** TMDB genre ids of [genres] for [kind] (\"movie\" / \"tv\"), max 3; names without an id are matched locally. */
    fun genreIds(genres: Set<String>, kind: String): List<Int> = genres.mapNotNull { g ->
        GenreCatalog.match(g)?.let { if (kind == "movie") it.movie else it.tv }
    }.distinct().take(3)

    /** Themes and anime tags (no genre id for [kind]) go as TMDB keywords. */
    fun keywordIds(genres: Set<String>, kind: String): List<Int> = genres.mapNotNull { g ->
        GenreCatalog.match(g)?.takeIf { (if (kind == "movie") it.movie else it.tv) == null }?.keyword
    }.distinct().take(3)

    /** True when the server can do part of the work, so the list must come from Yumeiro Cloud. */
    fun wantsHub(q: Query): Boolean = q.type != Type.WEB && q.country != TvmazeSchedule.STREAMING &&
        (q.origin != null || q.language != null || q.provider != null)

    /**
     * True when [q] asks for more than the plain per-country list ([UpcomingHub.plan] already covers that): an
     * industry, a language or a platform, or genres within a place. Then the list is asked for with every filter.
     */
    fun wantsQuery(q: Query): Boolean = wantsHub(q) && (q.industry != null || q.lang != null || q.provider != null || q.genres.isNotEmpty())

    /** The Yumeiro Cloud Discover query for [q] (upcoming window), or null when it isn't one. */
    fun hubQuery(q: Query): HubDiscover.Query? {
        if (!wantsHub(q)) return null
        val kind = if (q.type == Type.MOVIES) "movie" else "tv"
        return HubDiscover.Query(
            kind, HubDiscover.Sort.UPCOMING,
            genres = genreIds(q.genres, kind),
            providers = listOfNotNull(q.provider),
            region = if (q.provider != null) (q.origin ?: q.country?.takeIf { it.length == 2 }) else null,
            origin = q.origin,
            lang = if (q.type == Type.ANIME) null else q.language,
            anime = q.type == Type.ANIME,
            keywords = keywordIds(q.genres, kind),
        )
    }

    /** Stable cache key of a hub query (the request path without the page). */
    fun hubKey(h: HubDiscover.Query): String = HubDiscover.path(h, 1).substringAfter('?').replace(PAGE_PARAM, "").hashCode().toUInt().toString(16)

    /** The schedule key the per-place lists are loaded for: web series by country ("WEB_IN"), else origin or country. */
    fun scheduleSource(q: Query): String? = when {
        q.type == Type.WEB -> TvmazeSchedule.webKey(q.country)
        else -> q.origin ?: q.country
    }

    data class Options(
        val genres: List<String>,
        val languages: List<String>,
        val countries: List<String>,
        val networks: List<String>,
        val days: List<LocalDate>,
        val hasAudio: Boolean,
        val hasStatus: Boolean,
        val onSources: Int,
    )

    /**
     * What can be chosen in [list]: genres (most common first, then every catalog genre of the type when the
     * server can filter by genre), languages, channel countries, networks, days; audio when any entry has it.
     */
    fun options(list: List<Upcoming.Entry>, type: Type, hubOn: Boolean): Options {
        val seenGenres = UpcomingFilter.options(list).genres
        val catalog = if (!hubOn) emptyList() else GenreCatalog.forKind(when (type) {
            Type.MOVIES -> GenreCatalog.Kind.MOVIE; Type.ANIME -> GenreCatalog.Kind.ANIME; else -> GenreCatalog.Kind.TV
        }).map { it.name }
        return Options(
            genres = (seenGenres + catalog).distinctBy { it.lowercase() },
            languages = byCount(list.mapNotNull { it.lang }),
            countries = byCount(list.mapNotNull { it.country?.trim()?.uppercase()?.takeIf { c -> c.length == 2 } }),
            networks = byCount(list.mapNotNull { it.network?.trim()?.takeIf { n -> n.isNotEmpty() } }),
            days = list.map { it.day }.distinct().sorted(),
            hasAudio = list.any { it.audio.isNotEmpty() },
            hasStatus = list.any { it.firstEpisode != null },
            onSources = list.count { it.onSources > 0 },
        )
    }

    private fun byCount(values: List<String>): List<String> =
        values.groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
            .map { it.key }

    /** "Sci-Fi" and "Science Fiction", "drama" and "Drama" are the same genre. */
    fun sameGenre(a: String, b: String): Boolean = a.trim().equals(b.trim(), ignoreCase = true) ||
        GenreCatalog.match(a)?.key?.let { it == GenreCatalog.match(b)?.key } == true

    /** A premiere: a first episode (a new show or a new season), or a film. */
    fun isPremiere(e: Upcoming.Entry): Boolean = e.firstEpisode == null || e.firstEpisode == 1

    /** Every filter of [q] on [list] (all must match), then the sort. */
    fun apply(list: List<Upcoming.Entry>, q: Query, today: LocalDate): List<Upcoming.Entry> {
        val text = UpcomingFilter.fold(q.text)
        val end = today.plusDays(q.window.days.toLong())
        val ind = industry(q.industry)
        val wantGenres = q.genres.toList()
        val out = list.filter { e ->
            (text.isEmpty() || UpcomingFilter.fold(e.title).contains(text)) &&
                e.day.isBefore(end) && (q.day == null || e.day == q.day) &&
                wantGenres.all { w -> e.genres.any { g -> sameGenre(g, w) } } &&
                // Country / language / industry: an entry that states it must match; one that doesn't is kept only
                // when the list was fetched for exactly that place (hub / schedule lists carry it on every entry).
                (q.country == null || q.country == TvmazeSchedule.STREAMING || e.country == null || e.country.equals(q.country, true) || ind != null) &&
                (ind == null || ((e.country == null || e.country.equals(ind.origin, true)) && (e.lang == null || e.lang == ind.lang))) &&
                (q.lang == null || ind != null || e.lang == null || e.lang == q.lang) &&
                (q.network == null || e.network.equals(q.network, true)) &&
                (q.audio == Audio.ANY || q.audio.name in e.audio) &&
                (q.status == Status.ANY || (q.status == Status.PREMIERES) == isPremiere(e)) &&
                (!q.onSources || e.onSources > 0)
        }
        return when (q.sort) {
            Sort.DATE -> out.sortedWith(compareBy<Upcoming.Entry> { it.day }.thenBy { it.time }.thenBy { if (it.rank > 0) it.rank else Int.MAX_VALUE }.thenBy { it.title })
            Sort.POPULAR -> out.sortedWith(compareBy<Upcoming.Entry> { if (it.rank > 0) it.rank else Int.MAX_VALUE }.thenBy { it.day })
            Sort.TITLE -> out.sortedBy { UpcomingFilter.fold(it.title) }
        }
    }

    /** Original-language name for an ISO 639-1 code ("te" → "Telugu"), in the phone's language. */
    fun languageName(code: String, locale: java.util.Locale = java.util.Locale.getDefault()): String =
        if (code == "cn") "Cantonese" else java.util.Locale(code).getDisplayLanguage(locale).takeIf { it.isNotBlank() && it != code } ?: code

    /** Every ISO 639-1 language, offered ones first; [text] narrows by name or code. */
    fun languages(offered: List<String>, text: String, locale: java.util.Locale = java.util.Locale.getDefault()): List<String> {
        val q = UpcomingFilter.fold(text)
        val all = (offered + COMMON_LANGS + java.util.Locale.getISOLanguages().toList()).distinct()
        return if (q.isEmpty()) (offered + COMMON_LANGS).distinct()
        else all.filter { it == q || UpcomingFilter.fold(languageName(it, locale)).contains(q) }.take(30)
    }

    /** Languages most asked for (India's industries, Asia, Europe); shown before the search. */
    val COMMON_LANGS = listOf("en", "hi", "te", "ta", "kn", "ml", "bn", "mr", "pa", "gu", "ur", "ja", "ko", "zh", "th", "tr", "es", "fr", "de", "it", "pt", "ru", "ar", "id", "tl", "fa")

    /** English language names (TVmaze writes "Telugu", "Hindi") → ISO 639-1. */
    fun langCode(name: String?): String? {
        val n = name?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        if (n.length == 2 && n.all { it in 'a'..'z' }) return n
        return LANG_BY_NAME[n]
    }

    private val LANG_BY_NAME: Map<String, String> by lazy {
        java.util.Locale.getISOLanguages().associateBy { java.util.Locale(it).getDisplayLanguage(java.util.Locale.ENGLISH).lowercase() } +
            mapOf("chinese" to "zh", "mandarin" to "zh", "cantonese" to "cn", "filipino" to "tl", "tagalog" to "tl", "persian" to "fa")
    }

    // region saved state (per profile)

    fun encode(q: Query): String = JSONObject().apply {
        put("type", q.type.name)
        q.country?.let { put("country", it) }
        q.industry?.let { put("industry", it) }
        q.lang?.let { put("lang", it) }
        if (q.genres.isNotEmpty()) put("genres", JSONArray(q.genres.toList()))
        put("status", q.status.name); put("audio", q.audio.name)
        q.network?.let { put("network", it) }
        q.provider?.let { put("provider", it); put("providerName", q.providerName ?: "") }
        put("onSources", q.onSources); put("window", q.window.name); put("sort", q.sort.name)
    }.toString()

    fun decode(s: String?): Query? = runCatching {
        val o = JSONObject(s ?: return null)
        fun str(k: String) = o.optString(k, "").takeIf { it.isNotBlank() }
        Query(
            type = str("type")?.let { t -> Type.entries.firstOrNull { it.name == t } } ?: Type.SERIES,
            country = str("country")?.takeIf { it == TvmazeSchedule.STREAMING || (it.length == 2 && it.all { c -> c in 'A'..'Z' }) },
            industry = str("industry")?.takeIf { industry(it) != null },
            lang = str("lang")?.takeIf { it.length == 2 },
            genres = o.optJSONArray("genres")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).takeIf(String::isNotBlank) }.toSet() }.orEmpty(),
            status = str("status")?.let { v -> Status.entries.firstOrNull { it.name == v } } ?: Status.ANY,
            audio = str("audio")?.let { v -> Audio.entries.firstOrNull { it.name == v } } ?: Audio.ANY,
            network = str("network"),
            provider = o.optInt("provider", 0).takeIf { it > 0 },
            providerName = str("providerName"),
            onSources = o.optBoolean("onSources", false),
            window = str("window")?.let { v -> Window.entries.firstOrNull { it.name == v } } ?: Window.TWO_MONTHS,
            sort = str("sort")?.let { v -> Sort.entries.firstOrNull { it.name == v } } ?: Sort.DATE,
        )
    }.getOrNull()

    // endregion
}
