package com.pavlo.tvfilms.core.network

import android.util.LruCache
import android.util.Log
import com.pavlo.tvfilms.domain.model.Comment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import android.text.Html
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CancellationException

class NativeCommentsScraper(
    private val client: OkHttpClient
) {
    private val commentsCache = LruCache<String, Pair<Long, List<Comment>>>(30)

    suspend fun getComments(
        imdbId: String?,
        title: String?,
        originalTitle: String?,
        page: Int = 1
    ): List<Comment> =
        withContext(Dispatchers.IO) {
            val safePage = page.coerceAtLeast(1)
            val cacheKey = "${imdbId.orEmpty()}:${title.orEmpty()}:${originalTitle.orEmpty()}:$safePage"
            val now = System.currentTimeMillis()
            commentsCache.get(cacheKey)?.takeIf { now - it.first < 5 * 60 * 1000 }?.let {
                Log.i(TAG, "Comments cache hit page=$safePage count=${it.second.size}")
                return@withContext it.second
            }

            Log.i(
                TAG,
                "Loading comments page=$safePage imdbId=${imdbId ?: "none"} titlePresent=${!title.isNullOrBlank()} originalTitlePresent=${!originalTitle.isNullOrBlank()}"
            )
            try {
                val newsId = findNewsId(imdbId, title, originalTitle)
                Log.i(TAG, "UaKino search result newsId=${newsId ?: "not found"}")
                val uaKinoComments = if (newsId != null) {
                    val commentsUrl =
                        "https://uakino.best/engine/ajax/controller.php" +
                            "?mod=comments&cstart=$safePage&news_id=$newsId&skin=uakino&massact=disable"
                    val commentsRequest = Request.Builder()
                        .url(commentsUrl)
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.124 Safari/537.36")
                        .header("Accept", "application/json, text/javascript, */*; q=0.01")
                        .header("Accept-Language", "en-US,en;q=0.9")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .header("Referer", "https://uakino.best/")
                        .build()

                    client.newCall(commentsRequest).execute().use { response ->
                        Log.i(TAG, "UaKino comments HTTP ${response.code}")
                        if (!response.isSuccessful) {
                            throw IOException("UaKino comments request failed: HTTP ${response.code}")
                        }
                        val json = JSONObject(response.body?.string().orEmpty())
                        val commentsHtml = json.optString("comments")
                        Log.d(
                            TAG,
                            "UaKino comments payload keys=${json.keys().asSequence().toList()} htmlLength=${commentsHtml.length}"
                        )
                        val parsed = parseComments(commentsHtml)
                        Log.i(TAG, "UaKino comments parsed=${parsed.size} page=$safePage")
                        parsed
                    }
                } else {
                    Log.w(TAG, "No UaKino page matched available titles")
                    emptyList()
                }
                val comments = if (uaKinoComments.isNotEmpty()) {
                    uaKinoComments
                } else {
                    Log.i(TAG, "UaKino returned no comments; trying IMDb fallback")
                    imdbId?.takeIf { it.matches(Regex("^tt\\d+$")) }
                        ?.let { fetchImdbReviews(it, safePage) }
                        .orEmpty()
                }

                commentsCache.put(cacheKey, now to comments)
                Log.i(TAG, "Comments load complete page=$safePage count=${comments.size}")
                comments
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Comments load failed page=$safePage", error)
                throw error
            }
        }

    private fun fetchImdbReviews(imdbId: String, page: Int): List<Comment> {
        val start = ((page.coerceAtLeast(1) - 1) * 10).coerceAtLeast(0)
        val url =
            "https://www.imdb.com/title/$imdbId/reviews/" +
                "?ref_=tt_urv&sort=submissionDate&dir=desc&start=$start"
        val request = Request.Builder()
            .url(url)
            .header("Accept", "text/html,application/xhtml+xml")
            .header("Accept-Language", "uk-UA,uk;q=0.9,en;q=0.8")
            .header("Referer", "https://www.imdb.com/")
            .header("User-Agent", "Mozilla/5.0 (Android 13; Mobile) AppleWebKit/537.36 Chrome/121 Mobile Safari/537.36")
            .build()

        client.newCall(request).execute().use { response ->
            Log.i(TAG, "IMDb reviews HTTP ${response.code} page=$page")
            if (!response.isSuccessful) {
                return emptyList()
            }
            val html = response.body?.string().orEmpty()
            val parsed = parseImdbReviews(html)
            Log.i(TAG, "IMDb reviews parsed=${parsed.size} htmlLength=${html.length}")
            return parsed
        }
    }

    private fun parseImdbReviews(html: String): List<Comment> {
        val comments = mutableListOf<Comment>()
        val cardPattern = Regex(
            """<(?:div|article)\b[^>]*class=["'][^"']*(?:ipc-list-card|review-container)[^"']*["'][^>]*>(.*?)</(?:div|article)>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        cardPattern.findAll(html).forEach { cardMatch ->
            val card = cardMatch.groupValues.getOrNull(1).orEmpty()
            val author = Regex(
                """<(?:a|span)\b[^>]*class=["'][^"']*(?:display-name-link|author)[^"']*["'][^>]*>(.*?)</(?:a|span)>""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
            ).find(card)?.groupValues?.getOrNull(1)?.let(::stripHtml)
                ?.ifBlank { "Глядач" }
                ?: "Глядач"
            val date = findClassContent(card, "review-date")?.let(::stripHtml).orEmpty()
            val text = Regex(
                """<div\b[^>]*class=["'][^"']*(?:text show-more__control|ipc-html-content-inner-div)[^"']*["'][^>]*>(.*?)</div>""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
            ).find(card)?.groupValues?.getOrNull(1)
                ?.replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
                ?.let(::stripHtml)
                .orEmpty()
            if (text.isNotBlank()) {
                comments.add(
                    Comment(
                        author = author,
                        date = date,
                        text = text,
                        avatarUrl = null
                    )
                )
            }
        }
        return comments
    }

    private fun findNewsId(
        imdbId: String?,
        title: String?,
        originalTitle: String?
    ): String? {
        val queries = buildList {
            originalTitle?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
            title?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
            imdbId?.takeIf { it.matches(Regex("^tt\\d+$")) }?.let(::add)
        }.distinctBy { it.lowercase(Locale.ROOT) }

        queries.forEachIndexed { index, query ->
            val queryType = when {
                query == originalTitle?.trim() -> "original-title"
                query == title?.trim() -> "localized-title"
                else -> "imdb"
            }
            Log.i(TAG, "UaKino search attempt=${index + 1}/${queries.size} type=$queryType")
            val form = FormBody.Builder()
                .add("story", query)
                .add("thisUrl", "/ua/")
                .build()
            val request = Request.Builder()
                .url("https://uakino.best/engine/lazydev/dle_search/ajax.php")
                .post(form)
                .header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64; rv:151.0) Gecko/20100101 Firefox/151.0")
                .header("Accept", "*/*")
                .header("Accept-Language", "en-US,en;q=0.9")
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                .header("Origin", "https://uakino.best")
                .header("Referer", "https://uakino.best/ua/")
                .build()

            client.newCall(request).execute().use { response ->
                Log.i(TAG, "UaKino search HTTP ${response.code} type=$queryType")
                if (!response.isSuccessful) return@use
                val responseBody = response.body?.string().orEmpty()
                val json = runCatching {
                    JSONObject(responseBody)
                }.getOrElse { error ->
                    Log.w(TAG, "UaKino search JSON parse failed type=$queryType bodyLength=${responseBody.length}", error)
                    return@use
                }
                val searchHtml = json.optString("content")
                val candidates = Regex(
                    """<a\b[^>]*class=["'][^"']*\bsearch-result-link\b[^"']*["'][^>]*>.*?</a>""",
                    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
                ).findAll(searchHtml).mapNotNull { match ->
                    val anchor = match.value
                    val newsId = Regex(
                        """href=["']https://uakino\.best/(\d+)-[^"']+\.html["']""",
                        RegexOption.IGNORE_CASE
                    ).find(anchor)?.groupValues?.getOrNull(1) ?: return@mapNotNull null
                    SearchCandidate(
                        newsId = newsId,
                        title = findClassContent(anchor, "searchheading")?.let(::stripHtml).orEmpty(),
                        originalTitle = findClassContent(anchor, "search-orig-title")?.let(::stripHtml).orEmpty()
                    )
                }.toList()
                val normalizedQuery = normalizeTitle(query)
                val candidate = candidates
                    .map { result ->
                        val candidateTitles = listOf(result.title, result.originalTitle)
                            .map(::normalizeTitle)
                            .filter(String::isNotEmpty)
                        val score = candidateTitles.maxOfOrNull { candidateTitle ->
                            when {
                                candidateTitle == normalizedQuery -> 100
                                candidateTitle.contains(normalizedQuery) ||
                                    normalizedQuery.contains(candidateTitle) -> 50
                                else -> 0
                            }
                        } ?: 0
                        result to score
                    }
                    .filter { (_, score) -> score > 0 }
                    .maxByOrNull { (_, score) -> score }
                    ?.first
                Log.i(
                    TAG,
                    "UaKino search response type=$queryType resultCount=${candidates.size} contentLength=${searchHtml.length} matched=${candidate?.newsId ?: "not found"}"
                )
                if (candidate != null) {
                    Log.i(
                        TAG,
                        "Matched UaKino page id=${candidate.newsId} title=${candidate.title} originalTitle=${candidate.originalTitle}"
                    )
                    return candidate.newsId
                }
            }
        }
        return null
    }

    private fun normalizeTitle(value: String): String =
        value.lowercase(Locale.ROOT).replace(Regex("""[^\p{L}\p{N}]"""), "")

    private fun parseComments(html: String): List<Comment> {
        if (html.isBlank()) {
            Log.w(TAG, "UaKino comments HTML is blank")
            return emptyList()
        }
        val rootStart = Regex(
            """<ol\b[^>]*class=["'][^"']*comments-tree-list[^"']*["'][^>]*>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).find(html)?.range?.last?.plus(1) ?: run {
            Log.w(TAG, "Comments tree root not found htmlLength=${html.length}")
            return emptyList()
        }
        val root = findMatchingTag(html, rootStart, "ol") ?: run {
            Log.w(TAG, "Comments tree root is malformed htmlLength=${html.length}")
            return emptyList()
        }
        val contentStart = html.lastIndexOf('>', startIndex = rootStart - 1).plus(1)
        val contentEnd = root.second
        val parsed = parseList(html.substring(contentStart, contentEnd))
        Log.d(TAG, "Comments tree parsed roots=${parsed.size}")
        return parsed
    }

    private fun parseList(containerHtml: String): List<Comment> {
        val comments = mutableListOf<Comment>()
        val liRanges = findDirectLiRanges(containerHtml)
        liRanges.forEach { range ->
            val item = containerHtml.substring(range)
            val id = Regex("""id=["']comments-tree-item-(\d+)["']""", RegexOption.IGNORE_CASE)
                .find(item)
                ?.groupValues
                ?.getOrNull(1)
                ?.toLongOrNull()

            val author = Regex(
                """<[^>]+class=["'][^"']*comm-author[^"']*["'][^>]*>(?:<a[^>]*>)?(.*?)</(?:a|[^>]+)>""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
            ).find(item)?.groupValues?.getOrNull(1)
                ?.let(::stripHtml)
                ?.ifBlank { "Гість" }
                ?: "Гість"

            val rating = Regex(
                """<[^>]+class=["'][^"']*comm-rate[^"']*["'][^>]*>.*?<span[^>]*>([^<]+)</span>""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
            ).find(item)?.groupValues?.getOrNull(1)?.trim()?.toIntOrNull() ?: 0

            val text = findClassContent(item, "comm-text")
                ?.replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
                ?.let(::stripHtml)
                .orEmpty()

            val date = findClassContent(item, "comm-date")
                ?.let(::stripHtml)
                .orEmpty()

            val nestedStart = Regex(
                """<ol\b[^>]*class=["'][^"']*comments-tree-list[^"']*["'][^>]*>""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
            ).find(item)
            val replies = if (nestedStart != null) {
                val startAfterTag = nestedStart.range.last + 1
                val end = findMatchingTag(item, startAfterTag, "ol")?.second
                if (end != null) parseList(item.substring(startAfterTag, end)) else emptyList()
            } else {
                emptyList()
            }

            if (text.isNotBlank()) {
                comments.add(
                    Comment(
                        id = id,
                        author = author,
                        date = date,
                        text = text,
                        avatarUrl = null,
                        rating = rating,
                        replies = replies
                    )
                )
            }
        }
        return comments
    }

    private fun findDirectLiRanges(html: String): List<IntRange> {
        val ranges = mutableListOf<IntRange>()
        val tagPattern = Regex(
            """</?li\b[^>]*>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        var liDepth = 0
        var start = -1
        tagPattern.findAll(html).forEach { match ->
            val isClosing = match.value.startsWith("</", ignoreCase = true)
            if (!isClosing) {
                if (liDepth == 0) start = match.range.first
                liDepth++
            } else {
                liDepth--
                if (liDepth == 0 && start >= 0) {
                    val end = match.range.last + 1
                    ranges.add(start until end)
                    start = -1
                }
            }
        }
        return ranges
    }

    private fun findClassContent(html: String, className: String): String? {
        val opening = Regex(
            """<([a-z][a-z0-9]*)\b[^>]*class=["'][^"']*\b${Regex.escape(className)}\b[^"']*["'][^>]*>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).find(html) ?: return null
        val tagName = opening.groupValues[1].lowercase(Locale.ROOT)
        val contentStart = opening.range.last + 1
        val closing = findMatchingTag(html, contentStart, tagName) ?: return null
        return html.substring(contentStart, closing.second)
    }

    private fun findMatchingTag(
        html: String,
        contentStart: Int,
        tagName: String
    ): Pair<Int, Int>? {
        val tagPattern = Regex(
            """</?${Regex.escape(tagName)}\b[^>]*>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        var depth = 1
        var closingStart = -1
        tagPattern.findAll(html, contentStart).forEach { match ->
            val isClosing = match.value.startsWith("</", ignoreCase = true)
            if (isClosing) {
                depth--
                if (depth == 0) {
                    closingStart = match.range.first
                    return Pair(match.range.first, match.range.last + 1)
                }
            } else {
                depth++
            }
        }
        return if (closingStart >= 0) Pair(closingStart, html.length) else null
    }

    private fun stripHtml(html: String): String =
        Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString()
            .replace(Regex("""\u00a0"""), " ")
            .replace(Regex("""[ \t]+\n"""), "\n")
            .trim()

    companion object {
        private const val TAG = "NativeCommentsScraper"
    }

    private data class SearchCandidate(
        val newsId: String,
        val title: String,
        val originalTitle: String
    )
}
