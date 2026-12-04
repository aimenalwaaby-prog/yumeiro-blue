/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.js

import android.content.Context
import android.util.Log
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.js.JsJson.s
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Request
import java.io.File

/**
 * Mangayomi-format JavaScript sources: a repo is an `index.json` list; each entry's
 * `sourceCodeUrl` is a single .js file. Only JavaScript entries (`sourceCodeLanguage` 1) are
 * used; Dart ones need Mangayomi's own interpreter. Anime entries become video sources, manga
 * entries become reader sources, novel entries are read in Novels (R28 item 39).
 */
object JsSources {
    private const val TAG = "JsSources"

    data class Entry(val raw: JsonObject) {
        val id get() = raw.s("id").orEmpty()
        val name get() = raw.s("name").orEmpty()
        val lang get() = raw.s("lang").orEmpty()
        val version get() = raw.s("version").orEmpty()
        val iconUrl get() = raw.s("iconUrl")
        val codeUrl get() = raw.s("sourceCodeUrl").orEmpty()
        val itemType get() = raw.s("itemType")?.toIntOrNull() ?: if (raw.s("isManga") == "false") 1 else 0
        val nsfw get() = raw.s("isNsfw") == "true"
        val isJs get() = raw.s("sourceCodeLanguage") == "1"
        val kindLabel get() = when (itemType) { 0 -> "Manga"; 1 -> "Anime / video"; else -> "Novel" }
    }

    data class State(val repos: List<String> = emptyList(), val installed: List<Entry> = emptyList())

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var started = false
    private lateinit var app: Context
    private val engines = HashMap<String, JsEngine>()

    private fun dir(c: Context) = File(c.filesDir, "js").apply { mkdirs() }

    fun start(context: Context) {
        if (started) return
        started = true
        app = context.applicationContext
        scope.launch {
            runCatching { ensureLoaded(app); publish() }.onFailure { Log.e(TAG, "start", it) }
        }
        // G9-1: a restore brings the lists back without the code; download it again.
        // G9-2: retried with back-off and on reconnect instead of once per process.
        dev.asfakul.yumeiro.backup.RepairRetry.launch(scope, "js") { repairMissing(app) }
    }

    /** Listed sources whose code file is missing (restored without extension files, or deleted). */
    fun missingCode(context: Context): List<Entry> = _state.value.installed.filter { !File(dir(context), "${it.id}.js").isFile }

    /**
     * G9-1: downloads the code of every listed source whose file is missing, with the same check as
     * an install. True when nothing that can be downloaded is missing any more.
     */
    suspend fun repairMissing(context: Context): Boolean = withContext(Dispatchers.IO) {
        ensureLoaded(context)
        val missing = missingCode(context).filter { it.codeUrl.startsWith("http") }
        if (missing.isEmpty()) return@withContext true
        var failed = 0
        for (e in missing) {
            install(context, e).onFailure { Log.w(TAG, "repair ${e.name}: ${it.message}"); failed++ }
        }
        failed == 0
    }

    /*
     * N5-1: before, both files were parsed inside one runCatching, so one damaged file emptied
     * both lists and the next save wiped repos and installed sources; and an add or install that ran
     * before the start-up read finished saved a list without the old entries. Now each file is read
     * on its own through SafeJsonFile (atomic write, .tmp recovery, damaged copy kept as .bad), and
     * every change first waits for the saved lists under one lock.
     */
    private val lock = Any()
    @Volatile private var loaded = false
    private val SCOPE = dev.asfakul.yumeiro.profiles.ProfileScope
    /** F-19-EXT-2: other profiles' repos and sources (on disk, never shown or loaded here). */
    private var otherRepos: List<String> = emptyList()
    private var otherInstalled: List<Entry> = emptyList()

    private fun ensureLoaded(context: Context) = synchronized(lock) {
        if (loaded) return@synchronized
        val d = dir(context)
        val repos = dev.asfakul.yumeiro.data.SafeJsonFile.read(File(d, "repos.json")) { t ->
            (JsJson.json.parseToJsonElement(t) as JsonArray).mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        }.value.orEmpty()
        val installed = dev.asfakul.yumeiro.data.SafeJsonFile.read(File(d, "sources.json")) { t ->
            (JsJson.json.parseToJsonElement(t) as JsonArray).mapNotNull { (it as? JsonObject)?.let(::Entry) }
        }.value.orEmpty()
        // F-19-EXT-2: this profile's repos and sources are shown and loaded; the others' are kept for
        // writing back; a removed profile's are dropped with their code.
        val (myRepos, theirRepos, goneRepos) = SCOPE.splitAll(context, SCOPE.JS_REPOS, repos) { it }
        val (mine, theirs, gone) = SCOPE.splitAll(context, SCOPE.JS_SOURCES, installed.distinctBy { it.id }) { it.id }
        otherRepos = theirRepos; otherInstalled = theirs
        gone.forEach { File(d, "${it.id}.js").delete() }
        // Keep anything a change already put in memory (cannot happen now, but never drop data).
        _state.value = State((myRepos + _state.value.repos).distinct(), (mine + _state.value.installed).distinctBy { it.id })
        loaded = true
        if (goneRepos.isNotEmpty() || gone.isNotEmpty()) save(context)
    }

    private fun change(context: Context, f: (State) -> State) = synchronized(lock) {
        ensureLoaded(context)
        _state.value = f(_state.value)
        save(context)
    }

    @androidx.annotation.VisibleForTesting
    internal fun resetForTests() = synchronized(lock) { started = false; loaded = false; _state.value = State(); otherRepos = emptyList(); otherInstalled = emptyList() }

    fun normalizeRepo(raw: String): String {
        var u = raw.trim()
        if (u.startsWith("mangayomi://")) u = android.net.Uri.parse(u).let { it.getQueryParameter("url") ?: it.getQueryParameter("manga") ?: it.getQueryParameter("anime") } ?: u
        if (!u.startsWith("http")) u = "https://$u"
        return u
    }

    suspend fun addRepo(context: Context, raw: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (!started) start(context)
            val url = normalizeRepo(raw)
            val n = fetchIndex(context, url).size
            require(n > 0) { "That link has no JavaScript sources" }
            change(context) { otherRepos = otherRepos - url; it.copy(repos = (it.repos - url) + url) }
            SCOPE.claim(context, SCOPE.JS_REPOS, url)
            n
        }
    }

    fun removeRepo(context: Context, url: String) {
        val kept = SCOPE.release(context, SCOPE.JS_REPOS, url)
        change(context) { if (kept) otherRepos = otherRepos - url + url; it.copy(repos = it.repos - url) }
    }

    suspend fun fetchIndex(context: Context, url: String): List<Entry> = withContext(Dispatchers.IO) {
        val body = NetworkClient.get(context).newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) error("Repo answered HTTP ${r.code}")
            r.body.string()
        }
        (JsJson.json.parseToJsonElement(body) as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(::Entry) }
            .filter { it.isJs && it.itemType in 0..2 && it.codeUrl.isNotBlank() }
    }

    suspend fun available(context: Context): List<Entry> = withContext(Dispatchers.IO) {
        _state.value.repos.flatMap { runCatching { fetchIndex(context, it) }.getOrDefault(emptyList()) }
            .distinctBy { it.id }.filter { OnlineSettings.adult.value || !it.nsfw }.sortedBy { it.name.lowercase() }
    }

    suspend fun install(context: Context, e: Entry): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val code = NetworkClient.get(context).newCall(Request.Builder().url(e.codeUrl).build()).execute().use { r ->
                if (!r.isSuccessful) error("Download failed (HTTP ${r.code})")
                r.body.string()
            }
            require("DefaultExtension" in code) { "This file isn't a Mangayomi JavaScript source" }
            // R28 item 44: the version being replaced is kept so it can be rolled back.
            val file = File(dir(context), "${e.id}.js")
            _state.value.installed.firstOrNull { it.id == e.id }?.let { old ->
                if (file.isFile && file.readText() != code) runCatching { dev.asfakul.yumeiro.addons.AddonBackups.save(context, BACKUP_CAT, old.id, old.version, old.raw.toString(), file) }
            }
            file.writeText(code)
            synchronized(engines) { engines.remove(e.id)?.close() }
            change(context) { otherInstalled = otherInstalled.filterNot { x -> x.id == e.id }; it.copy(installed = it.installed.filterNot { x -> x.id == e.id } + e) }
            SCOPE.claim(context, SCOPE.JS_SOURCES, e.id)
            publish()
        }
    }

    const val BACKUP_CAT = "mangayomi"

    /** R28 item 43: installed sources whose repository lists a newer version. */
    suspend fun updates(context: Context): List<Pair<Entry, Entry>> = withContext(Dispatchers.IO) { updatesFrom(_state.value.installed, available(context)) }

    /** Pure: installed → newer offer with the same id. Unit-tested. */
    fun updatesFrom(installed: List<Entry>, offered: List<Entry>): List<Pair<Entry, Entry>> {
        val byId = offered.associateBy { it.id }
        return installed.mapNotNull { i -> byId[i.id]?.takeIf { dev.asfakul.yumeiro.addons.AddonVersions.newer(it.version, i.version) }?.let { i to it } }
    }

    fun previous(context: Context, id: String) = dev.asfakul.yumeiro.addons.AddonBackups.read(context, BACKUP_CAT, id)

    /** R28 item 44: puts the kept earlier version back; the current one is kept instead, so this can be undone. */
    suspend fun rollback(context: Context, id: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val saved = previous(context, id) ?: error("No earlier version is kept for this source")
            val old = (JsJson.json.parseToJsonElement(saved.meta) as? JsonObject)?.let(::Entry) ?: error("The kept copy is damaged")
            val current = _state.value.installed.firstOrNull { it.id == id } ?: error("This source isn't installed")
            val file = File(dir(context), "$id.js")
            val code = dev.asfakul.yumeiro.addons.AddonBackups.payload(context, BACKUP_CAT, id).readText()
            runCatching { dev.asfakul.yumeiro.addons.AddonBackups.save(context, BACKUP_CAT, id, current.version, current.raw.toString(), file) }
            file.writeText(code)
            synchronized(engines) { engines.remove(id)?.close() }
            change(context) { it.copy(installed = it.installed.map { x -> if (x.id == id) old else x }) }
            publish()
        }
    }

    /** R28 item 44: forgets what the source saved for itself (its preferences). The code stays. */
    fun clearData(context: Context, id: String) {
        val name = "js_source_$id"
        context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        runCatching { context.deleteSharedPreferences(name) }
        synchronized(engines) { engines.remove(id)?.close() }
    }

    fun sizeOf(context: Context, id: String): Long = File(dir(context), "$id.js").takeIf { it.isFile }?.length() ?: 0L

    fun uninstall(context: Context, id: String) {
        // F-19-EXT-2: another profile still has it: keep its code and entry for that profile.
        val kept = SCOPE.release(context, SCOPE.JS_SOURCES, id)
        if (!kept) File(dir(context), "$id.js").delete()
        synchronized(engines) { engines.remove(id)?.close() }
        change(context) { s ->
            if (kept) s.installed.firstOrNull { x -> x.id == id }?.let { e -> otherInstalled = otherInstalled.filterNot { x -> x.id == id } + e }
            s.copy(installed = s.installed.filterNot { x -> x.id == id })
        }
        publish()
    }

    internal fun appContext(): Context = app

    internal fun engine(e: Entry): JsEngine = synchronized(engines) {
        engines.getOrPut(e.id) { JsEngine(app, e.id, e.raw.toString(), File(dir(app), "${e.id}.js").readText()) }
    }

    private fun save(context: Context) {
        dev.asfakul.yumeiro.data.SafeJsonFile.write(File(dir(context), "repos.json"), JsonArray((_state.value.repos + (otherRepos - _state.value.repos.toSet())).map(::JsonPrimitive)).toString())
        dev.asfakul.yumeiro.data.SafeJsonFile.write(File(dir(context), "sources.json"), JsonArray((_state.value.installed + otherInstalled.filter { o -> _state.value.installed.none { it.id == o.id } }).map { it.raw }).toString())
    }

    private fun publish() {
        val list = _state.value.installed.filter { File(dir(app), "${it.id}.js").isFile }
        val taken = HashSet<String>()
        SourceHub.publishVideo("js", SourceHub.Ecosystem.JAVASCRIPT, list.filter { it.itemType == 1 }
            .map { JsVideoProvider(it, SourceHub.uniqueName(it.name, it.lang, taken).also(taken::add)) })
        SourceHub.publishManga("js", list.filter { it.itemType == 0 }.map { JsMangaProvider(it) })
        // R28 item 39: Mangayomi novel sources are listed in Novels with the other novel sources.
        dev.asfakul.yumeiro.sources.novel.NovelSources.publishExternal("js", list.filter { it.itemType == 2 }.map { JsNovelBackend.pluginOf(it) to JsNovelBackend(it) })
    }
}
