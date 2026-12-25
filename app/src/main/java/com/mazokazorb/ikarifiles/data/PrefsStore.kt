package com.mazokazorb.ikarifiles.data

import android.content.Context
import android.os.Environment
import com.mazokazorb.ikarifiles.model.AppLang
import com.mazokazorb.ikarifiles.model.AppThemeMode
import com.mazokazorb.ikarifiles.model.FtpConfig
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

class PrefsStore(context: Context) {
    private val prefs = context.getSharedPreferences("ikarifiles_prefs", Context.MODE_PRIVATE)

    var themeMode: AppThemeMode
        get() = AppThemeMode.entries.find { it.id == prefs.getString("theme", "dark") } ?: AppThemeMode.DARK
        set(value) = prefs.edit().putString("theme", value.id).apply()

    var language: AppLang
        get() = AppLang.entries.find { it.id == prefs.getString("lang", "pt") } ?: AppLang.PT
        set(value) = prefs.edit().putString("lang", value.id).apply()

    var showHiddenFiles: Boolean
        get() = prefs.getBoolean("show_hidden", false)
        set(value) = prefs.edit().putBoolean("show_hidden", value).apply()

    var onboardingDone: Boolean
        get() = prefs.getBoolean("onboarding_done", false)
        set(value) = prefs.edit().putBoolean("onboarding_done", value).apply()

    var ftpConfig: FtpConfig
        get() {
            val savedPass = prefs.getString("ftp_pass", null) ?: randomPassword().also {
                prefs.edit().putString("ftp_pass", it).apply()
            }
            val savedUser = prefs.getString("ftp_user", null) ?: DEFAULT_FTP_USER
            return FtpConfig(
                port = prefs.getInt("ftp_port", 2121),
                anonymous = prefs.getBoolean("ftp_anon", false),
                username = savedUser,
                password = savedPass,
                rootPath = prefs.getString("ftp_root", Environment.getExternalStorageDirectory().absolutePath)
                    ?: Environment.getExternalStorageDirectory().absolutePath,
                readOnly = prefs.getBoolean("ftp_readonly", false)
            )
        }
        set(value) {
            prefs.edit()
                .putInt("ftp_port", value.port.coerceIn(1024, 65535))
                .putBoolean("ftp_anon", value.anonymous)
                .putString("ftp_user", value.username.ifBlank { DEFAULT_FTP_USER })
                .putString("ftp_pass", value.password.ifBlank { randomPassword() })
                .putString("ftp_root", value.rootPath)
                .putBoolean("ftp_readonly", value.readOnly)
                .apply()
        }

    fun regenerateFtpPassword(): FtpConfig {
        val updated = ftpConfig.copy(password = randomPassword())
        ftpConfig = updated
        return updated
    }

    var favorites: Set<String>
        get() = prefs.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet("favorites", value).apply()

    fun toggleFavorite(path: String): Set<String> {
        val cur = favorites.toMutableSet()
        if (!cur.add(path)) cur.remove(path)
        favorites = cur
        return cur
    }

    // Color tags per file path
    var fileTags: Map<String, String>
        get() {
            val raw = prefs.getString("file_tags", "{}") ?: "{}"
            return runCatching {
                val obj = JSONObject(raw)
                buildMap {
                    obj.keys().forEach { k -> put(k, obj.getString(k)) }
                }
            }.getOrDefault(emptyMap())
        }
        set(value) {
            val obj = JSONObject()
            value.forEach { (k, v) -> obj.put(k, v) }
            prefs.edit().putString("file_tags", obj.toString()).apply()
        }

    fun setFileTag(path: String, tagId: String?) {
        val cur = fileTags.toMutableMap()
        if (tagId == null) cur.remove(path) else cur[path] = tagId
        fileTags = cur
    }

    // Vault PIN (stored as simple SHA-256 hash)
    var vaultPinHash: String?
        get() = prefs.getString("vault_pin_hash", null)
        set(value) = prefs.edit().putString("vault_pin_hash", value).apply()

    // Liked audio tracks
    var likedTracks: Set<String>
        get() = prefs.getStringSet("liked_tracks", emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet("liked_tracks", value).apply()

    fun toggleLikedTrack(path: String): Set<String> {
        val cur = likedTracks.toMutableSet()
        if (!cur.add(path)) cur.remove(path)
        likedTracks = cur
        return cur
    }

    // Video bookmarks / custom chapters
    fun getVideoBookmarks(path: String): List<Pair<Long, String>> {
        val raw = prefs.getString("vbm_${path.hashCode()}", "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                o.getLong("ms") to o.getString("title")
            }.sortedBy { it.first }
        }.getOrDefault(emptyList())
    }

    fun saveVideoBookmarks(path: String, list: List<Pair<Long, String>>) {
        val arr = JSONArray()
        list.sortedBy { it.first }.forEach { (ms, title) ->
            arr.put(JSONObject().apply {
                put("ms", ms)
                put("title", title)
            })
        }
        prefs.edit().putString("vbm_${path.hashCode()}", arr.toString()).apply()
    }

    fun getVideoPosition(path: String): Long = prefs.getLong("vpos_${path.hashCode()}", 0L)

    fun saveVideoPosition(path: String, posMs: Long) {
        prefs.edit().putLong("vpos_${path.hashCode()}", posMs).apply()
    }

    var recentFtpUrls: List<String>
        get() {
            val raw = prefs.getString("recent_ftp", "[]") ?: "[]"
            return runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).map { arr.getString(it) }
            }.getOrDefault(emptyList())
        }
        set(value) {
            val arr = JSONArray()
            value.distinct().take(10).forEach { arr.put(it) }
            prefs.edit().putString("recent_ftp", arr.toString()).apply()
        }

    fun addRecentFtp(url: String) {
        if (url.isBlank()) return
        recentFtpUrls = listOf(url) + recentFtpUrls.filterNot { it == url }
    }

    var savedFtpRemotes: List<com.mazokazorb.ikarifiles.ftp.FtpConnectionParams>
        get() {
            val raw = prefs.getString("saved_ftp_remotes", "[]") ?: "[]"
            return runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    com.mazokazorb.ikarifiles.ftp.FtpConnectionParams(
                        host = o.optString("host", ""),
                        port = o.optInt("port", 21),
                        username = o.optString("username", DEFAULT_FTP_USER),
                        password = o.optString("password", ""),
                        useFtps = o.optBoolean("useFtps", false),
                        anonymous = o.optBoolean("anonymous", false),
                        passiveMode = o.optBoolean("passiveMode", true),
                        charset = o.optString("charset", "UTF-8"),
                        initialPath = o.optString("initialPath", "/"),
                        label = o.optString("label", "")
                    )
                }.filter { it.host.isNotBlank() }
            }.getOrDefault(emptyList())
        }
        set(value) {
            val arr = JSONArray()
            value.filter { it.host.isNotBlank() }.forEach { p ->
                arr.put(JSONObject().apply {
                    put("host", p.host)
                    put("port", p.port)
                    put("username", p.username)
                    put("password", p.password)
                    put("useFtps", p.useFtps)
                    put("anonymous", p.anonymous)
                    put("passiveMode", p.passiveMode)
                    put("charset", p.charset)
                    put("initialPath", p.initialPath)
                    put("label", p.label)
                })
            }
            prefs.edit().putString("saved_ftp_remotes", arr.toString()).apply()
        }

    fun upsertFtpRemote(params: com.mazokazorb.ikarifiles.ftp.FtpConnectionParams, editIndex: Int? = null) {
        val list = savedFtpRemotes.toMutableList()
        if (editIndex != null && editIndex in list.indices) {
            list[editIndex] = params
        } else {
            val existing = list.indexOfFirst { it.host == params.host && it.port == params.port }
            if (existing >= 0) list[existing] = params else list.add(0, params)
        }
        savedFtpRemotes = list
    }

    fun removeFtpRemote(index: Int) {
        val list = savedFtpRemotes.toMutableList()
        if (index in list.indices) {
            list.removeAt(index)
            savedFtpRemotes = list
        }
    }

    fun exportBackupJson(): String {
        val obj = JSONObject()
        obj.put("theme", themeMode.id)
        obj.put("lang", language.id)
        obj.put("showHidden", showHiddenFiles)
        val ftp = ftpConfig
        obj.put("ftp", JSONObject().apply {
            put("port", ftp.port)
            put("anonymous", ftp.anonymous)
            put("username", ftp.username)
            put("password", ftp.password)
            put("rootPath", ftp.rootPath)
            put("readOnly", ftp.readOnly)
        })
        obj.put("favorites", JSONArray(favorites.toList()))
        obj.put("pinnedFolders", JSONArray(pinnedFolders.toList()))
        obj.put("tvDensityLarge", tvDensityLarge)
        obj.put("showTvKeyHints", showTvKeyHints)
        obj.put("ftpSpeedLimitKbps", ftpSpeedLimitKbps)
        obj.put("fileTags", JSONObject(fileTags))
        obj.put("likedTracks", JSONArray(likedTracks.toList()))
        obj.put("recentFtp", JSONArray(recentFtpUrls))
        obj.put("savedFtpRemotes", JSONArray(prefs.getString("saved_ftp_remotes", "[]") ?: "[]"))
return obj.toString(2)
    }

    fun importBackupJson(json: String): Boolean {
        return runCatching {
            val obj = JSONObject(json)
            if (obj.has("theme")) {
                themeMode = AppThemeMode.entries.find { it.id == obj.getString("theme") } ?: themeMode
            }
            if (obj.has("lang")) {
                language = AppLang.entries.find { it.id == obj.getString("lang") } ?: language
            }
            if (obj.has("showHidden")) {
                showHiddenFiles = obj.getBoolean("showHidden")
            }
            if (obj.has("ftp")) {
                val f = obj.getJSONObject("ftp")
                ftpConfig = FtpConfig(
                    port = f.optInt("port", 2121),
                    anonymous = f.optBoolean("anonymous", false),
                    username = f.optString("username", DEFAULT_FTP_USER),
                    password = f.optString("password", randomPassword()),
                    rootPath = f.optString("rootPath", ftpConfig.rootPath),
                    readOnly = f.optBoolean("readOnly", false)
                )
            }
            if (obj.has("favorites")) {
                val arr = obj.getJSONArray("favorites")
                favorites = (0 until arr.length()).map { arr.getString(it) }.toSet()
            }
            if (obj.has("pinnedFolders")) {
                val arr = obj.getJSONArray("pinnedFolders")
                pinnedFolders = (0 until arr.length()).map { arr.getString(it) }.toSet()
            }
            if (obj.has("tvDensityLarge")) tvDensityLarge = obj.getBoolean("tvDensityLarge")
            if (obj.has("showTvKeyHints")) showTvKeyHints = obj.getBoolean("showTvKeyHints")
            if (obj.has("ftpSpeedLimitKbps")) ftpSpeedLimitKbps = obj.getInt("ftpSpeedLimitKbps")
            if (obj.has("fileTags")) {
                val t = obj.getJSONObject("fileTags")
                fileTags = buildMap { t.keys().forEach { k -> put(k, t.getString(k)) } }
            }
            if (obj.has("likedTracks")) {
                val arr = obj.getJSONArray("likedTracks")
                likedTracks = (0 until arr.length()).map { arr.getString(it) }.toSet()
            }
            if (obj.has("recentFtp")) {
                val arr = obj.getJSONArray("recentFtp")
                recentFtpUrls = (0 until arr.length()).map { arr.getString(it) }
            }
            if (obj.has("savedFtpRemotes")) {
                val arr = obj.getJSONArray("savedFtpRemotes")
                prefs.edit().putString("saved_ftp_remotes", arr.toString()).apply()
            }
true
        }.getOrDefault(false)
    }

    var lastExplorerPath: String
        get() = prefs.getString("last_explorer_path", "") ?: ""
        set(value) = prefs.edit().putString("last_explorer_path", value).apply()

    // Pinned folders on HomeScreen (#10)
    var pinnedFolders: Set<String>
        get() = prefs.getStringSet("pinned_folders", emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet("pinned_folders", value).apply()

    fun togglePinnedFolder(path: String): Set<String> {
        val cur = pinnedFolders.toMutableSet()
        if (!cur.add(path)) cur.remove(path)
        pinnedFolders = cur
        return cur
    }

    // TV density & remote shortcut hint bar (#11, #12)
    var tvDensityLarge: Boolean
        get() = prefs.getBoolean("tv_density_large", false)
        set(value) = prefs.edit().putBoolean("tv_density_large", value).apply()

    var showTvKeyHints: Boolean
        get() = prefs.getBoolean("show_tv_key_hints", false)
        set(value) = prefs.edit().putBoolean("show_tv_key_hints", value).apply()

    // FTP speed limit & transfer history (#17, #19)
    var ftpSpeedLimitKbps: Int
        get() = prefs.getInt("ftp_speed_limit_kbps", 0)
        set(value) = prefs.edit().putInt("ftp_speed_limit_kbps", value.coerceAtLeast(0)).apply()

    var ftpTransferLogJson: String
        get() = prefs.getString("ftp_transfer_log", "[]") ?: "[]"
        set(value) = prefs.edit().putString("ftp_transfer_log", value).apply()

    // Audio playback speed & skip silence (#22)
    var audioPlaybackSpeed: Float
        get() = prefs.getFloat("audio_playback_speed", 1f)
        set(value) = prefs.edit().putFloat("audio_playback_speed", value.coerceIn(0.5f, 2.0f)).apply()

    var audioSkipSilence: Boolean
        get() = prefs.getBoolean("audio_skip_silence", false)
        set(value) = prefs.edit().putBoolean("audio_skip_silence", value).apply()

    // PDF page bookmarks (#24)
    fun getPdfBookmarks(path: String): Set<Int> {
        val raw = prefs.getStringSet("pdf_bm_${path.hashCode()}", emptySet()) ?: emptySet()
        return raw.mapNotNull { it.toIntOrNull() }.toSet()
    }

    fun togglePdfBookmark(path: String, pageIndex: Int): Set<Int> {
        val cur = getPdfBookmarks(path).toMutableSet()
        if (!cur.add(pageIndex)) cur.remove(pageIndex)
        prefs.edit().putStringSet("pdf_bm_${path.hashCode()}", cur.map { it.toString() }.toSet()).apply()
        return cur
    }

    // EPUB typography preferences (#25)
    var epubLineHeight: Float
        get() = prefs.getFloat("epub_line_height", 1.62f)
        set(value) = prefs.edit().putFloat("epub_line_height", value.coerceIn(1.3f, 2.0f)).apply()

    var epubMarginDp: Int
        get() = prefs.getInt("epub_margin_dp", 22)
        set(value) = prefs.edit().putInt("epub_margin_dp", value.coerceIn(12, 44)).apply()

    var epubJustify: Boolean
        get() = prefs.getBoolean("epub_justify", false)
        set(value) = prefs.edit().putBoolean("epub_justify", value).apply()

    // TextEditor line numbers toggle (#28)
    var textEditorLineNumbers: Boolean
        get() = prefs.getBoolean("te_line_numbers", true)
        set(value) = prefs.edit().putBoolean("te_line_numbers", value).apply()

    companion object {
        const val DEFAULT_FTP_USER = "USER"
        private const val CHARS = "abcdefghjkmnpqrstuvwxyz23456789"
        fun randomPassword(len: Int = 8): String =
            (1..len).map { CHARS[Random.nextInt(CHARS.length)] }.joinToString("")
    }

    var subFontSizeSp: Float
        get() = prefs.getFloat("sub_font_size_sp", 18f)
        set(v) = prefs.edit().putFloat("sub_font_size_sp", v.coerceIn(12f, 32f)).apply()

    var subBgStyle: Int
        get() = prefs.getInt("sub_bg_style", 1) // 0=Shadow, 1=Translucent Box, 2=Solid Box
        set(v) = prefs.edit().putInt("sub_bg_style", v.coerceIn(0, 2)).apply()

    var subTextColor: Int
        get() = prefs.getInt("sub_text_color", 0) // 0=White, 1=Yellow, 2=Cyan, 3=Green
        set(v) = prefs.edit().putInt("sub_text_color", v.coerceIn(0, 3)).apply()

    var subBottomPadding: Float
        get() = prefs.getFloat("sub_bottom_padding", 0.08f)
        set(v) = prefs.edit().putFloat("sub_bottom_padding", v.coerceIn(0.02f, 0.40f)).apply()

    var recentSearchQueries: List<String>
        get() {
            val raw = prefs.getString("recent_search_queries", "") ?: ""
            return raw.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.take(6)
        }
        set(value) {
            val clean = value.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(6)
            prefs.edit().putString("recent_search_queries", clean.joinToString("\n")).apply()
        }

    fun addRecentSearchQuery(query: String): List<String> {
        val trimmed = query.trim()
        if (trimmed.length < 2) return recentSearchQueries
        val updated = (listOf(trimmed) + recentSearchQueries.filterNot { it.equals(trimmed, ignoreCase = true) }).take(6)
        recentSearchQueries = updated
        return updated
    }
}
