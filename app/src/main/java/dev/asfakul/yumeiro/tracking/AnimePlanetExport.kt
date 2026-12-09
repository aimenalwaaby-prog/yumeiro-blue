/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.tracking

import dev.asfakul.yumeiro.tracking.mal.MalTrack

/**
 * r44 N11 (issue #83, "Please add anime planet" for tracking). Anime-Planet has no public API, so no app can
 * sign in to it or send progress (Aniyomi, AnymeX, SkyStream and Zangetsu track MAL / AniList / Simkl / Kitsu
 * and others, none Anime-Planet). What Anime-Planet does take is a MyAnimeList XML list on its import page
 * (anime and manga as separate files). This writes that file from the titles linked to MyAnimeList in
 * Yumeiro: their MAL id, status, score, rewatches and the furthest episode / chapter sent.
 */
object AnimePlanetExport {
    const val IMPORT_PAGE = "https://www.anime-planet.com/users/import_list.php"

    /** Anime (series, films) vs manga (manga and novels: MAL lists light novels as manga). */
    fun linksFor(links: Collection<MalTrack.Link>, manga: Boolean): List<MalTrack.Link> =
        links.filter { it.manga == manga && it.malId > 0 }.sortedBy { it.title.lowercase() }

    private fun status(s: MalTrack.Status?, manga: Boolean): String = when (s) {
        MalTrack.Status.COMPLETED -> "Completed"
        MalTrack.Status.ON_HOLD -> "On-Hold"
        MalTrack.Status.DROPPED -> "Dropped"
        MalTrack.Status.PLANNING -> if (manga) "Plan to Read" else "Plan to Watch"
        MalTrack.Status.WATCHING -> if (manga) "Reading" else "Watching"
        // No status picked yet: something was watched or read means it is in progress, else planned.
        null -> null
    } ?: if (manga) "Reading" else "Watching"

    private fun esc(t: String) = t.replace("]]>", "]]]]><![CDATA[>")

    /** Pure: the MyAnimeList XML export for [links] (already split by [manga]). */
    fun xml(links: List<MalTrack.Link>, manga: Boolean): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\" ?>\n<myanimelist>\n")
        append("  <myinfo>\n    <user_export_type>").append(if (manga) 2 else 1).append("</user_export_type>\n")
        append("    <user_total_").append(if (manga) "manga" else "anime").append(">").append(links.size).append("</user_total_")
            .append(if (manga) "manga" else "anime").append(">\n  </myinfo>\n")
        links.forEach { l ->
            val st = if (l.status == null && l.progress == 0) (if (manga) "Plan to Read" else "Plan to Watch") else status(l.status, manga)
            if (manga) {
                append("  <manga>\n    <manga_mangadb_id>").append(l.malId).append("</manga_mangadb_id>\n")
                append("    <manga_title><![CDATA[").append(esc(l.title)).append("]]></manga_title>\n")
                append("    <my_read_volumes>0</my_read_volumes>\n    <my_read_chapters>").append(l.progress).append("</my_read_chapters>\n")
                append("    <my_score>").append(l.score.coerceIn(0, 10)).append("</my_score>\n")
                append("    <my_status>").append(st).append("</my_status>\n")
                append("    <my_times_read>").append(l.rewatches).append("</my_times_read>\n")
                append("    <update_on_import>1</update_on_import>\n  </manga>\n")
            } else {
                append("  <anime>\n    <series_animedb_id>").append(l.malId).append("</series_animedb_id>\n")
                append("    <series_title><![CDATA[").append(esc(l.title)).append("]]></series_title>\n")
                append("    <my_watched_episodes>").append(l.progress).append("</my_watched_episodes>\n")
                append("    <my_score>").append(l.score.coerceIn(0, 10)).append("</my_score>\n")
                append("    <my_status>").append(st).append("</my_status>\n")
                append("    <my_times_watched>").append(l.rewatches).append("</my_times_watched>\n")
                append("    <update_on_import>1</update_on_import>\n  </anime>\n")
            }
        }
        append("</myanimelist>\n")
    }
}
