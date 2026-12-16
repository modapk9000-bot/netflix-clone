package com.netflixclone.plugins

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.lagradost.cloudstream3.app as csApp
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.dnsoverhttps.DnsOverHttps
import org.conscrypt.Conscrypt
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.security.Security
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

object CloudStreamNetwork {
    private const val PREFS = "nightflix_network_settings"
    private const val KEY_DNS = "dns_provider_v1"
    private const val KEY_JSDELIVR = "jsdelivr_proxy_v1"
    private val GH_RAW = Regex("^https://raw\\.githubusercontent\\.com/([A-Za-z0-9-]+)/([A-Za-z0-9_.-]+)/(.*)$")
    private val gson = Gson()

    val DNS_NAMES = listOf("Off (System DNS)", "Cloudflare (1.1.1.1)", "Google (8.8.8.8)", "AdGuard DNS", "Quad9 DNS")

    var dnsIndex by mutableStateOf(1); private set
    var jsDelivrEnabled by mutableStateOf(true); private set

    private val conscryptInit = AtomicBoolean(false)
    @Volatile private var cachedClient: OkHttpClient? = null

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun repoCacheFile(ctx: Context, repoUrl: String): File {
        val dir = File(ctx.applicationContext.filesDir, "repo_cache").apply { if (!exists()) mkdirs() }
        return File(dir, "repo_${repoUrl.lowercase().hashCode()}.json")
    }

    fun getCachedRepoItems(ctx: Context, repoUrl: String): List<RepoPluginItem> {
        val f = repoCacheFile(ctx, repoUrl); if (!f.exists()) return emptyList()
        return runCatching {
            gson.fromJson<List<RepoPluginItem>>(f.readText(), object : TypeToken<List<RepoPluginItem>>() {}.type) ?: emptyList()
        }.getOrDefault(emptyList())
    }

    fun saveCachedRepoItems(ctx: Context, repoUrl: String, items: List<RepoPluginItem>) {
        runCatching { repoCacheFile(ctx, repoUrl).writeText(gson.toJson(items)) }
    }

    fun deleteCachedRepoItems(ctx: Context, repoUrl: String) {
        runCatching { repoCacheFile(ctx, repoUrl).delete() }
    }

    fun init(context: Context) {
        val ctx = context.applicationContext
        if (conscryptInit.compareAndSet(false, true)) runCatching { Security.insertProviderAt(Conscrypt.newProvider(), 1) }
        val p = prefs(ctx)
        dnsIndex = p.getInt(KEY_DNS, 1).coerceIn(0, DNS_NAMES.lastIndex)
        jsDelivrEnabled = p.getBoolean(KEY_JSDELIVR, true)
        if (cachedClient == null) applyClient(ctx)
    }

    fun setDnsProvider(context: Context, index: Int) {
        dnsIndex = index.coerceIn(0, DNS_NAMES.lastIndex)
        prefs(context).edit().putInt(KEY_DNS, dnsIndex).apply()
        applyClient(context.applicationContext)
    }

    fun setJsDelivrProxy(context: Context, enabled: Boolean) {
        jsDelivrEnabled = enabled
        prefs(context).edit().putBoolean(KEY_JSDELIVR, enabled).apply()
    }

    fun convertRawGitUrl(url: String): String {
        if (!jsDelivrEnabled) return url
        val m = GH_RAW.find(url.trim()) ?: return url
        val (user, repo, rest) = m.destructured
        val slash = rest.indexOf('/'); if (slash <= 0) return url
        return "https://cdn.jsdelivr.net/gh/$user/$repo@${rest.substring(0, slash)}/${rest.substring(slash + 1)}"
    }

    fun getClient(context: Context): OkHttpClient {
        init(context)
        return cachedClient ?: applyClient(context.applicationContext)
    }

    fun clearHttpCache(context: Context) {
        runCatching { File(context.applicationContext.cacheDir, "cs_http_cache").deleteRecursively(); applyClient(context.applicationContext) }
    }

    fun resolveRepoInput(context: Context, raw: String): String? {
        val s = raw.trim(); if (s.isBlank()) return null
        return when {
            s.startsWith("http://", true) || s.startsWith("https://", true) -> s
            s.startsWith("cloudstreamrepo://", true) || s.startsWith("https://cs.repo/", true) -> {
                val inner = s.replace(Regex("^(cloudstreamrepo://|https://cs\\.repo/\\??)", RegexOption.IGNORE_CASE), "")
                if (inner.startsWith("http", true)) inner else "https://$inner"
            }
            s.matches(Regex("^[a-zA-Z0-9!_-]+$")) -> {
                val shortUrl = if (s.startsWith("!")) "https://py.md/${s.removePrefix("!")}" else "https://cutt.ly/$s"
                val noRedir = getClient(context).newBuilder().followRedirects(false).followSslRedirects(false).build()
                runCatching {
                    noRedir.newCall(Request.Builder().url(shortUrl).build()).execute().use { resp ->
                        val loc = resp.header("Location") ?: return@use null
                        if (loc.contains("/404") || loc.trimEnd('/') == "https://cutt.ly" || loc.trimEnd('/') == "https://py.md") null else loc
                    }
                }.getOrNull()
            }
            else -> null
        }
    }

    fun fetchTextWithFallback(context: Context, url: String): String {
        val c = getClient(context)
        fun get(u: String) = c.newCall(Request.Builder().url(u).build()).execute().use { r ->
            if (!r.isSuccessful) throw IllegalStateException("HTTP ${r.code}")
            r.body?.string().orEmpty()
        }
        val primary = convertRawGitUrl(url)
        val first = runCatching { get(primary) }.getOrNull()
        if (!first.isNullOrBlank()) return first
        if (primary != url) return get(url)
        throw IllegalStateException("Failed to fetch $url")
    }

    fun extractRepoItems(context: Context, jsonText: String, visited: MutableSet<String> = HashSet()): List<RepoPluginItem> {
        val items = mutableListOf<RepoPluginItem>(); val t = jsonText.trim()
        fun parseObj(o: JSONObject): RepoPluginItem? {
            val u = o.optString("url").trim(); if (!u.endsWith(".cs3", true)) return null
            val fb = u.substringAfterLast('/').substringBeforeLast('.')
            val n = o.optString("name").ifBlank { o.optString("internalName").ifBlank { fb } }
            val typesArr = o.optJSONArray("tvTypes")
            val types = if (typesArr != null) List(typesArr.length()) { typesArr.optString(it) }.filter { it.isNotBlank() } else emptyList()
            val icon = o.optString("iconUrl").trim().ifBlank { null }?.replace("%size%", "128")
            val lang = o.optString("language").trim().ifBlank { null }
            val size = o.optLong("fileSize", 0L)
            val authArr = o.optJSONArray("authors")
            val authors = if (authArr != null) List(authArr.length()) { authArr.optString(it).trim() }.filter { it.isNotBlank() } else emptyList()
            val repoLink = o.optString("repositoryUrl").trim().ifBlank { null }
            return RepoPluginItem(n, o.optString("description", ""), u, o.optInt("version", 1), o.optInt("status", 1), icon, lang, size, types, authors, repoLink)
        }
        if (t.startsWith("[")) {
            val arr = JSONArray(t)
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { parseObj(it)?.let(items::add) }
        } else if (t.startsWith("{")) {
            val root = JSONObject(t)
            root.optJSONArray("pluginLists")?.let { lists ->
                for (i in 0 until lists.length()) {
                    val u = lists.optString(i).trim()
                    if (u.endsWith(".cs3", true)) items.add(RepoPluginItem(u.substringAfterLast('/').substringBeforeLast('.'), u, u))
                    else if (u.startsWith("http", true) && visited.add(u)) {
                        runCatching { items.addAll(extractRepoItems(context, fetchTextWithFallback(context, u), visited)) }
                    }
                }
            }
            root.optJSONArray("plugins")?.let { arr ->
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { parseObj(it)?.let(items::add) }
            }
        }
        return items.distinctBy { it.url }
    }

    private fun applyClient(ctx: Context): OkHttpClient {
        val bootstrap = OkHttpClient.Builder()
            .addInterceptor { chain ->
                try { chain.proceed(chain.request()) }
                catch (e: IOException) { throw e }
                catch (t: Throwable) { throw IOException(t) }
            }
            .connectionPool(ConnectionPool(12, 5, TimeUnit.MINUTES))
            .connectTimeout(15, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true).followSslRedirects(true)
            .cache(Cache(File(ctx.cacheDir, "cs_http_cache"), 50L * 1024L * 1024L))
            .build()

        val doh = when (dnsIndex) {
            1 -> buildDoh(bootstrap, "https://cloudflare-dns.com/dns-query", listOf("1.1.1.1", "1.0.0.1"))
            2 -> buildDoh(bootstrap, "https://dns.google/dns-query", listOf("8.8.8.8", "8.8.4.4"))
            3 -> buildDoh(bootstrap, "https://dns.adguard.com/dns-query", listOf("94.140.14.140", "94.140.14.141"))
            4 -> buildDoh(bootstrap, "https://dns.quad9.net/dns-query", listOf("9.9.9.9", "149.112.112.112"))
            else -> null
        }

        val finalClient = if (doh != null) bootstrap.newBuilder().dns(doh).build() else bootstrap
        cachedClient = finalClient
        runCatching { csApp.baseClient = finalClient }
        return finalClient
    }

    private fun buildDoh(client: OkHttpClient, url: String, ips: List<String>): DnsOverHttps? = runCatching {
        DnsOverHttps.Builder().client(client).url(url.toHttpUrl()).bootstrapDnsHosts(ips.map { InetAddress.getByName(it) }).build()
    }.getOrNull()
}
