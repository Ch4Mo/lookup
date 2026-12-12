package com.lookup.skyguide.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class Photo(
    val thumbUrl: String,
    val fullUrl: String,
    val title: String,
    val credit: String,
    val source: String,
    val pageUrl: String?
)

data class WikiSummary(
    val title: String,
    val extract: String,
    val description: String?,
    val pageUrl: String,
    val thumbnail: String?,
    val lang: String
)

data class ObjectDetails(
    val summary: WikiSummary?,
    val photos: List<Photo>,
    val networkError: Boolean
)

/** Clients réseau : Wikipédia (texte + images Commons) et NASA Image and Video Library. */
class Remote(cacheDir: File) {
    constructor(ctx: Context) : this(File(ctx.cacheDir, "http"))

    val client: OkHttpClient = OkHttpClient.Builder()
        .cache(Cache(cacheDir, 20L * 1024 * 1024))
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val req = chain.request()
            val api = req.url.host == "images-api.nasa.gov" || req.url.encodedPath.contains("/api/rest_v1/")
            chain.proceed(
                req.newBuilder()
                    .header("User-Agent", "SkyGuide/1.0 (Android astronomy app; open-source)")
                    .apply { if (api) header("Accept", "application/json") }
                    .build()
            )
        }
        // Réponses d'API : on force un cache de 12 h pour fonctionner aussi hors-ligne après un premier chargement.
        .addNetworkInterceptor { chain ->
            val r = chain.proceed(chain.request())
            val api = chain.request().url.host == "images-api.nasa.gov" || chain.request().url.encodedPath.contains("/api/rest_v1/")
            if (api) r.newBuilder().removeHeader("Pragma").header("Cache-Control", "public, max-age=43200").build() else r
        }
        .build()

    private val memory = HashMap<String, ObjectDetails>()

    class NetworkException(cause: Throwable) : Exception(cause)

    /** Journal optionnel (tests / debug). */
    var debugLog: ((String) -> Unit)? = null

    /** GET JSON ; une nouvelle tentative sur 429/503 ; null si 404/réponse inutilisable ; exception si réseau indisponible. */
    private fun get(url: String): JSONObject? {
        var attempt = 0
        while (true) {
            try {
                client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    debugLog?.invoke("HTTP ${r.code} ${url.take(110)}")
                    when {
                        r.isSuccessful -> return try { JSONObject(r.body?.string() ?: return null) } catch (e: Exception) { null }
                        (r.code == 429 || r.code == 503) && attempt == 0 -> {
                            val wait = r.header("Retry-After")?.toLongOrNull()?.coerceIn(1, 3) ?: 2
                            Thread.sleep(wait * 1000)
                        }
                        r.code == 429 || r.code == 503 || r.code >= 500 -> throw NetworkException(java.io.IOException("HTTP ${r.code}"))
                        else -> return null
                    }
                }
            } catch (e: NetworkException) {
                throw e
            } catch (e: java.io.IOException) {
                debugLog?.invoke("IOException ${e}  <- ${url.take(110)}")
                throw NetworkException(e)
            }
            attempt++
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s.replace(' ', '_'), "UTF-8").replace("+", "%20")

    private val ASTRO_WORDS = Regex(
        "astronom|trou noir|black hole|quasar|étoile|galaxie|nébuleuse|amas|constellation|planète|satellite|soleil|lune|magnitude|ciel|messier|ngc|star|galaxy|nebula|cluster|planet|moon|sun|sky",
        RegexOption.IGNORE_CASE
    )

    /**
     * Une seule requête pour tous les titres candidats (API MediaWiki « query ») : extrait d'introduction,
     * description courte, image principale ; les redirections sont résolues et les pages d'homonymie écartées.
     */
    private fun summary(lang: String, titles: List<String>): WikiSummary? {
        if (titles.isEmpty()) return null
        val url = "https://$lang.wikipedia.org/w/api.php".toHttpUrl().newBuilder()
            .addQueryParameter("action", "query").addQueryParameter("format", "json").addQueryParameter("formatversion", "2")
            .addQueryParameter("redirects", "1").addQueryParameter("prop", "extracts|pageprops|pageimages|description")
            .addQueryParameter("exintro", "1").addQueryParameter("explaintext", "1").addQueryParameter("exlimit", "max")
            .addQueryParameter("piprop", "original|thumbnail").addQueryParameter("pithumbsize", "1000")
            .addQueryParameter("ppprop", "disambiguation")
            .addQueryParameter("titles", titles.take(20).joinToString("|"))
            .build().toString()
        val q = get(url)?.optJSONObject("query") ?: return null
        val pages = q.optJSONArray("pages") ?: return null
        val norm = HashMap<String, String>()
        for (key in listOf("normalized", "redirects")) {
            val a = q.optJSONArray(key) ?: continue
            for (i in 0 until a.length()) a.getJSONObject(i).let { norm[it.getString("from")] = it.getString("to") }
        }
        val byTitle = HashMap<String, JSONObject>()
        for (i in 0 until pages.length()) pages.getJSONObject(i).let { byTitle[it.optString("title")] = it }
        for (t in titles) {
            var cur = t
            repeat(3) { norm[cur]?.let { n -> cur = n } }
            val page = byTitle[cur] ?: continue
            if (page.optBoolean("missing") || page.optJSONObject("pageprops")?.has("disambiguation") == true) continue
            val extract = page.optString("extract").trim()
            if (extract.length < 40) continue
            val desc = page.optString("description").ifBlank { null }
            if (!ASTRO_WORDS.containsMatchIn(extract.take(600) + " " + desc.orEmpty())) continue
            val title = page.optString("title", t)
            return WikiSummary(
                title = title, extract = extract, description = desc,
                pageUrl = "https://$lang.wikipedia.org/wiki/${enc(title)}",
                thumbnail = page.optJSONObject("original")?.optString("source")?.ifBlank { null }
                    ?: page.optJSONObject("thumbnail")?.optString("source"),
                lang = lang
            )
        }
        return null
    }

    private val BAD_FILE = Regex("map|chart|location|symbol|icon|logo|flag|commons|diagram|stub|sky\\.?chart|carte|locator|iau|ruler|wiktionary|question|edit|arrow|\\.svg", RegexOption.IGNORE_CASE)
    private val IMG_EXT = Regex("\\.(jpe?g|png|tiff?|webp)$", RegexOption.IGNORE_CASE)

    /** Nom du fichier Commons à partir d'une URL upload.wikimedia.org / thumb.wikimedia.org. */
    private fun commonsFileName(url: String): String? {
        val path = url.substringBefore('?').substringAfter("wikimedia.org/")
        val parts = path.split('/')
        val name = if (parts.contains("thumb")) parts.getOrNull(parts.size - 2) else parts.lastOrNull()
        return name?.takeIf { it.contains('.') }?.let { java.net.URLDecoder.decode(it, "UTF-8") }
    }

    private fun commonsPhoto(name: String, caption: String?, thumb: String): Photo {
        val bare = name.substringBeforeLast('.').replace('_', ' ')
        return Photo(
            thumbUrl = thumb,
            fullUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/${enc(name)}?width=1600",
            title = caption ?: bare,
            credit = "Wikimedia Commons (auteur et licence sur la page du fichier)",
            source = "Wikimedia Commons",
            pageUrl = "https://commons.wikimedia.org/wiki/File:${enc(name)}"
        )
    }

    private fun commonsImages(lang: String, title: String, limit: Int = 12): List<Photo> {
        val j = get("https://$lang.wikipedia.org/api/rest_v1/page/media-list/${enc(title)}") ?: return emptyList()
        val items = j.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<Photo>()
        for (i in 0 until items.length()) {
            val it = items.getJSONObject(i)
            if (it.optString("type") != "image") continue
            val name = it.optString("title").substringAfter(':').replace(' ', '_')
            if (!IMG_EXT.containsMatchIn(name) || BAD_FILE.containsMatchIn(name)) continue
            val srcset = it.optJSONArray("srcset")
            var thumb = srcset?.optJSONObject(srcset.length() - 1)?.optString("src") ?: continue
            if (thumb.startsWith("//")) thumb = "https:$thumb"
            out += commonsPhoto(name, it.optJSONObject("caption")?.optString("text")?.ifBlank { null }, thumb)
            if (out.size >= limit) break
        }
        return out
    }

    private val GENERIC = setOf("star", "planet", "constellation", "the", "of", "and")
    private val JUNK = Regex(
        "artemis|rollout|launch|rocket|spacecraft|capsule|astronaut|crew|ksc-|shuttle|station|splashdown|hurricane|history of|mission control|engine|test|orion (mpcv|heat|service)|parachute|simulat|lander|rover|ceremony|portrait|building|facility",
        RegexOption.IGNORE_CASE
    )

    private fun nasaImages(query: String, allowWeak: Boolean, limit: Int = 12): List<Photo> {
        val url = "https://images-api.nasa.gov/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", query).addQueryParameter("media_type", "image").addQueryParameter("page_size", "50")
            .build().toString()
        val j = get(url) ?: return emptyList()
        val items = j.optJSONObject("collection")?.optJSONArray("items") ?: return emptyList()
        val words = query.lowercase().split(' ').filter { it.length > 1 && it !in GENERIC }
        // les désignations « M13 » / « NGC 6205 » : on compare sans espaces
        val designation = Regex("^(m|ngc|ic)\\s?\\d+$", RegexOption.IGNORE_CASE).matches(query.trim())
        fun norm(x: String) = x.lowercase().replace(" ", "")
        val scored = ArrayList<Pair<Int, Photo>>()
        for (i in 0 until items.length()) {
            val it = items.getJSONObject(i)
            val data = it.optJSONArray("data")?.optJSONObject(0) ?: continue
            val title = data.optString("title")
            val desc = data.optString("description")
            val tl = title.lowercase()
            val hay = (title + " " + desc).lowercase()
            var score = when {
                designation -> {
                    val rx = Regex("(?<![a-z0-9])" + Regex.escape(norm(query)) + "(?!\\d)")
                    if (rx.containsMatchIn(norm(title))) 3 else if (rx.containsMatchIn(norm(hay))) 1 else 0
                }
                words.isNotEmpty() && words.all { w -> tl.contains(w) } -> 3
                words.isNotEmpty() && words.all { w -> hay.contains(w) } -> 1
                else -> 0
            }
            if (score == 0) continue
            if (JUNK.containsMatchIn(title + " " + desc.take(120))) score -= 3
            if (score <= 0) continue
            val href = it.optJSONArray("links")?.optJSONObject(0)?.optString("href")?.takeIf { h -> h.isNotBlank() } ?: continue
            val full = href.replace("~thumb", "~large").replace("~small", "~large").replace("~medium", "~large")
            val credit = listOfNotNull(
                data.optString("photographer").ifBlank { null },
                data.optString("secondary_creator").ifBlank { null },
                data.optString("center").ifBlank { null }?.let { c -> "NASA/$c" } ?: "NASA"
            ).joinToString(" · ")
            val id = data.optString("nasa_id")
            scored += score to Photo(
                thumbUrl = href.replace("http://", "https://"), fullUrl = full.replace("http://", "https://"),
                title = title, credit = credit, source = "NASA Image and Video Library",
                pageUrl = "https://images.nasa.gov/details/${enc(id)}"
            )
        }
        val strong = scored.filter { it.first >= 3 }
        val pick = if (strong.size >= 4 || !allowWeak) strong else strong + scored.filter { it.first in 1..2 }
        return pick.map { it.second }.take(limit)
    }

    suspend fun details(obj: SkyObject): ObjectDetails = withContext(Dispatchers.IO) {
        memory[obj.id]?.let { return@withContext it }
        var network = false
        fun <T> safe(block: () -> T): T? = try { block() } catch (e: NetworkException) { network = true; null } catch (e: Exception) { null }

        coroutineScope {
            val nasaJobs = obj.nasaQueries.take(3).map { q -> async { safe { nasaImages(q, obj.type != ObjType.STAR) } ?: emptyList() } }
            val sum = safe { summary("fr", obj.wikiTitles) ?: summary("en", obj.wikiTitles) }
            val wikiPhotos = sum?.let { s -> safe { commonsImages(s.lang, s.title) } } ?: emptyList()
            val lead = sum?.thumbnail?.let { src ->
                val name = commonsFileName(src)
                if (name == null || BAD_FILE.containsMatchIn(name) || !IMG_EXT.containsMatchIn(name)) null
                else {
                    val thumb = src.replace("http://", "https://").let { u -> if (u.contains("/thumb/")) u.replace(Regex("/\\d+px-"), "/1000px-") else u }
                    commonsPhoto(name, sum.title, thumb).copy(credit = "Wikipédia / Wikimedia Commons")
                }
            }
            val nasa = nasaJobs.flatMap { it.await() }
            val key = { p: Photo -> (commonsFileName(p.thumbUrl) ?: p.thumbUrl.substringAfterLast('/')).lowercase().replace(Regex("^\\d+px-"), "") }
            val all = (listOfNotNull(lead) + nasa + wikiPhotos).distinctBy(key)
            val res = ObjectDetails(sum, all, network && (sum == null || all.isEmpty()))
            if (!network) memory[obj.id] = res
            res
        }
    }
}
