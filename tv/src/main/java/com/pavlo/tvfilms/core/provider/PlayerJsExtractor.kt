package com.pavlo.tvfilms.core.provider

import android.util.Base64
import android.util.Log
import com.pavlo.tvfilms.data.remote.dto.OmssSubtitleDto
import com.pavlo.tvfilms.data.remote.dto.StreamSourceDto
import com.pavlo.tvfilms.data.remote.dto.StreamSourceProviderDto
import com.pavlo.tvfilms.data.remote.dto.StreamSourceStudioDto
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.util.regex.Pattern
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

object PlayerJsExtractor {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val SEASON_RE = Pattern.compile(
        "(?:^|[^\\p{L}\\p{N}])(?:season|сезон|s)\\s*0*(\\d+)|(\\d+)\\s*(?:-?(?:й|ий|ій)?\\s*)?(?:season|сезон)",
        Pattern.CASE_INSENSITIVE
    )

    private val EPISODE_PATTERNS = listOf(
        Pattern.compile("(?:\\bs\\s*\\d+\\s*e|\\d+\\s*[- ]?e)\\s*0*(\\d+)", Pattern.CASE_INSENSITIVE),
        Pattern.compile(
            "(?:^|[^\\p{L}\\p{N}])(?:episode|серія|серiя|серия|епізод|ep|e)\\s*#?\\s*0*(\\d+)",
            Pattern.CASE_INSENSITIVE
        ),
        Pattern.compile(
            "(\\d+)\\s*(?:-?(?:а|я|тя)?\\s*)?(?:серія|серiя|серия|епізод|episode|ep)",
            Pattern.CASE_INSENSITIVE
        ),
        Pattern.compile("(?:^|\\b)\\d+\\s*[xх]\\s*0*(\\d+)", Pattern.CASE_INSENSITIVE),
        Pattern.compile("\\b\\d+\\s*[- ]?e\\s*0*(\\d+)", Pattern.CASE_INSENSITIVE),
        Pattern.compile("(?:^|\\s)#\\s*0*(\\d+)(?:\\s|$)", Pattern.CASE_INSENSITIVE)
    )
    private val PLAYERJS_FILE_SOURCE_RE = Pattern.compile("(?:\\{([^}]+)\\})?\\s*(https?://[^,\\s()]+)")
    private val TORTUGA_SIGNED_URL_RE =
        Pattern.compile("https?://[^/\\s\"'()]+/t/[A-Za-z0-9_-]+/([A-Za-z0-9_-]+)/[^\\s\"'()]+")

    fun unescapePlayerjsSlashes(value: String): String {
        return value.replace("\\/", "/")
    }

    fun extractQuotedFileValue(html: String): String? {
        val pattern = Pattern.compile("file\\s*:\\s*(['\"])((?:\\\\.|(?!\\1).)*)\\1", Pattern.DOTALL)
        val matcher = pattern.matcher(html)
        if (matcher.find()) {
            return matcher.group(2)
        }
        return null
    }

    fun extractFileValueDeep(html: String): String? {
        if (html.isEmpty()) return null
        val headerMatch = Pattern.compile("file\\s*:\\s*").matcher(html)
        if (!headerMatch.find()) return null

        val startIndex = headerMatch.end()
        val afterFile = html.substring(startIndex).trim()
        if (afterFile.isEmpty()) return null

        val firstChar = afterFile[0]
        if (firstChar == '[' || firstChar == '{') {
            val closeChar = if (firstChar == '[') ']' else '}'
            var depth = 0
            var inString = false
            var escaped = false

            for (i in afterFile.indices) {
                val ch = afterFile[i]
                if (escaped) {
                    escaped = false
                    continue
                }
                if (ch == '\\') {
                    escaped = true
                    continue
                }
                if (ch == '"' && !escaped) {
                    inString = !inString
                    continue
                }
                if (!inString) {
                    if (ch == firstChar) depth++
                    if (ch == closeChar) {
                        depth--
                        if (depth == 0) {
                            return afterFile.substring(0, i + 1)
                        }
                    }
                }
            }
        } else if (firstChar == '\'' || firstChar == '"') {
            var escaped = false
            for (i in 1 until afterFile.length) {
                val ch = afterFile[i]
                if (escaped) {
                    escaped = false
                    continue
                }
                if (ch == '\\') {
                    escaped = true
                    continue
                }
                if (ch == firstChar) {
                    return afterFile.substring(1, i)
                }
            }
        }
        return null
    }

    fun parsePlayerjsSubtitles(subInput: String?): List<OmssSubtitleDto> {
        if (subInput.isNullOrBlank()) return emptyList()
        val cleaned = unescapePlayerjsSlashes(subInput).trim()
        if (cleaned.isEmpty()) return emptyList()

        val subs = mutableListOf<OmssSubtitleDto>()
        val regex = Pattern.compile("(?:\\[(.*?)\\])?(https?://[^,\\s]+)")
        val matcher = regex.matcher(cleaned)

        var index = 0
        while (matcher.find()) {
            val rawLabel = matcher.group(1)?.trim() ?: "Default"
            val url = matcher.group(2)?.trim() ?: continue

            val labelLower = rawLabel.lowercase()
            val lang = when {
                labelLower.contains("en") || labelLower.contains("англ") || labelLower.contains("english") -> "en"
                labelLower.contains("ua") || labelLower.contains("укр") || labelLower.contains("ukrainian") -> "uk"
                labelLower.contains("pl") || labelLower.contains("польськ") -> "pl"
                labelLower.contains("de") || labelLower.contains("німецьк") -> "de"
                labelLower.contains("fr") || labelLower.contains("французьк") -> "fr"
                labelLower.contains("es") || labelLower.contains("іспанськ") -> "es"
                labelLower.contains("ja") || labelLower.contains("японськ") -> "ja"
                else -> "uk"
            }

            val format = when {
                url.endsWith(".vtt", ignoreCase = true) -> "vtt"
                url.endsWith(".ass", ignoreCase = true) || url.endsWith(".ssa", ignoreCase = true) -> "ass"
                else -> "srt"
            }

            subs.add(
                OmssSubtitleDto(
                    id = "sub_$index",
                    label = rawLabel,
                    language = lang,
                    format = format,
                    url = url
                )
            )
            index++
        }
        return subs
    }

    /**
     * XOR decode for Tortuga payload:
     * First byte = key k. xorKey = (k + i * 7 + 13) % 256.
     */
    fun decodeTortugaPayload(encoded: String?): String? {
        if (encoded.isNullOrBlank()) return null
        val payload = encoded.trim()
        if (payload.startsWith("http://") || payload.startsWith("https://")) return payload

        fun tryDecodeBytes(bytes: ByteArray): String? {
            if (bytes.size < 2) return null
            val keyByte = bytes[0].toInt() and 0xFF
            val out = ByteArray(bytes.size - 1)
            for (i in out.indices) {
                val xorK = (keyByte + i * 7 + 13) % 256
                out[i] = ((bytes[i + 1].toInt() and 0xFF) xor xorK).toByte()
            }
            return String(out, Charsets.UTF_8)
        }

        runCatching {
            val bytes = Base64.decode(payload, Base64.DEFAULT)
            val decoded = tryDecodeBytes(bytes)
            if (!decoded.isNullOrEmpty() && (decoded.startsWith("http") || decoded.startsWith("[") || decoded.startsWith("{"))) {
                return decoded
            }
        }

        if (payload.endsWith("==")) {
            runCatching {
                val bytes = Base64.decode(payload.dropLast(2), Base64.DEFAULT)
                val decoded = tryDecodeBytes(bytes)
                if (!decoded.isNullOrEmpty()) return decoded
            }
        }
        return null
    }

    /**
     * PlayerJS payload decode handling #2 prefix or obfuscated strings
     */
    fun decodePlayerJsPayload(raw: String): String {
        var str = unescapePlayerjsSlashes(raw.trim())
        if (str.startsWith("#2")) {
            str = str.substring(2)
            runCatching {
                val bytes = Base64.decode(str, Base64.DEFAULT)
                return String(bytes, Charsets.UTF_8)
            }
        }
        decodeTortugaPayload(str)?.let { return it }
        return str
    }

    fun parsePlayerHtmlPayload(
        html: String,
        defaultTitle: String,
        providerName: String,
        targetSeason: Int? = null,
        targetEpisode: Int? = null,
        headers: Map<String, String>? = null,
        normalizeUrl: (String) -> String = { it },
        balancerName: String? = null
    ): List<StreamSourceDto> {
        val raw = extractQuotedFileValue(html) ?: extractFileValueDeep(html) ?: run {
            Log.w(TAG, "playerjs_payload_missing provider=$providerName")
            return emptyList()
        }
        val decoded = decodePlayerJsPayload(raw)

        if (decoded.startsWith("http://") || decoded.startsWith("https://")) {
            val finalUrl = normalizeUrl(decoded)
            if (finalUrl.toHttpUrlOrNull() == null) {
                Log.w(TAG, "playerjs_direct_invalid_url provider=$providerName")
                return emptyList()
            }
            val subs = extractPlayerjsCommonSubtitles(html, normalizeUrl)
            return listOf(
                StreamSourceDto(
                    id = "$providerName-main",
                    quality = "1080p",
                    url = finalUrl,
                    headers = headers,
                    voice = defaultTitle,
                    audioTracks = listOf(defaultTitle),
                    studio = StreamSourceStudioDto(name = defaultTitle),
                    provider = StreamSourceProviderDto(id = providerName.lowercase(), name = providerName),
                    balancer = StreamBalancer.normalize(balancerName) ?: StreamBalancer.detect(finalUrl),
                    season = targetSeason,
                    episode = targetEpisode,
                    type = "hls"
                )
            )
                .also {
                    Log.d(
                        TAG,
                        "playerjs_parse provider=$providerName rawStreams=1 accepted=1 " +
                            "targetSeason=$targetSeason targetEpisode=$targetEpisode"
                    )
                }
        }

        if (runCatching { json.parseToJsonElement(decoded) }.isFailure) {
            val fileSources = parsePlayerJsFileString(
                decoded = decoded,
                defaultTitle = defaultTitle,
                providerName = providerName,
                headers = headers,
                normalizeUrl = normalizeUrl,
                balancerName = balancerName
            )
            Log.d(
                TAG,
                "playerjs_parse provider=$providerName rawStreams=${fileSources.size} " +
                    "accepted=${fileSources.size} targetSeason=$targetSeason targetEpisode=$targetEpisode"
            )
            if (fileSources.isNotEmpty()) return fileSources
            Log.w(TAG, "playerjs_file_unparsed provider=$providerName")
            return emptyList()
        }

        return parsePlayerJsTree(
            jsonStr = decoded,
            defaultTitle = defaultTitle,
            providerName = providerName,
            targetSeason = targetSeason,
            targetEpisode = targetEpisode,
            headers = headers,
            normalizeUrl = normalizeUrl,
            balancerName = balancerName
        )
    }

    suspend fun extractAshdiPlayerUrl(
        playerUrl: String,
        sourcePageUrl: String,
        defaultTitle: String,
        providerName: String,
        client: OkHttpClient,
        targetSeason: Int? = null,
        targetEpisode: Int? = null,
        headers: Map<String, String>? = null
    ): List<StreamSourceDto> {
        val normalizedUrl = normalizeAshdiUrl(playerUrl)
        val parsedUrl = normalizedUrl.toHttpUrlOrNull()
        if (parsedUrl == null || !isAshdiUrl(normalizedUrl)) {
            Log.w(
                TAG,
                "cdn_balancer_rejected provider=$providerName cdn=ashdi reason=invalid_or_non_ashdi_url"
            )
            return emptyList()
        }

        Log.d(
            TAG,
            "cdn_balancer_found provider=$providerName cdn=ashdi sourceUrl=${safeUrlForLog(sourcePageUrl)} " +
                "balancerUrl=${safeUrlForLog(normalizedUrl)}"
        )
        val sources = if (parsedUrl.encodedPath.endsWith(".m3u8", ignoreCase = true)) {
            directFrameSource(
                url = normalizedUrl,
                defaultTitle = defaultTitle,
                providerName = providerName,
                headers = cdnStreamHeaders(true, sourcePageUrl, headers),
                balancerName = "Ashdi"
            )
        } else {
            fetchAndParseCdnFrame(
                frameUrl = normalizedUrl,
                pageUrl = sourcePageUrl,
                isAshdi = true,
                defaultTitle = defaultTitle,
                providerName = providerName,
                client = client,
                targetSeason = targetSeason,
                targetEpisode = targetEpisode,
                headers = headers
            )
        }
        Log.d(
            TAG,
            "cdn_balancer_result provider=$providerName cdn=ashdi parsed=${sources.size} " +
                "accepted=${sources.size} m3u8=${sources.count(::isM3u8Url)} " +
                "targetSeason=$targetSeason targetEpisode=$targetEpisode"
        )
        return sources
    }

    suspend fun extractTortugaPlayerUrl(
        playerUrl: String,
        sourcePageUrl: String,
        defaultTitle: String,
        providerName: String,
        client: OkHttpClient,
        targetSeason: Int? = null,
        targetEpisode: Int? = null,
        headers: Map<String, String>? = null
    ): List<StreamSourceDto> {
        val parsedUrl = playerUrl.toHttpUrlOrNull()
        if (parsedUrl == null || !parsedUrl.host.contains("tortuga", ignoreCase = true)) {
            Log.w(
                TAG,
                "cdn_balancer_rejected provider=$providerName cdn=tortuga reason=invalid_or_non_tortuga_url"
            )
            return emptyList()
        }

        Log.d(
            TAG,
            "cdn_balancer_found provider=$providerName cdn=tortuga sourceUrl=${safeUrlForLog(sourcePageUrl)} " +
                "balancerUrl=${safeUrlForLog(playerUrl)}"
        )
        val sources = if (parsedUrl.encodedPath.endsWith(".m3u8", ignoreCase = true)) {
            directFrameSource(
                url = playerUrl,
                defaultTitle = defaultTitle,
                providerName = providerName,
                headers = cdnStreamHeaders(false, sourcePageUrl, headers),
                balancerName = "Tortuga"
            )
        } else {
            fetchAndParseCdnFrame(
                frameUrl = playerUrl,
                pageUrl = sourcePageUrl,
                isAshdi = false,
                defaultTitle = defaultTitle,
                providerName = providerName,
                client = client,
                targetSeason = targetSeason,
                targetEpisode = targetEpisode,
                headers = headers
            )
        }
        Log.d(
            TAG,
            "cdn_balancer_result provider=$providerName cdn=tortuga parsed=${sources.size} " +
                "accepted=${sources.size} m3u8=${sources.count(::isM3u8Url)} " +
                "targetSeason=$targetSeason targetEpisode=$targetEpisode"
        )
        return sources
    }

    suspend fun parsePlayerHtmlPayloadWithCdnEmbeds(
        html: String,
        pageUrl: String,
        defaultTitle: String,
        providerName: String,
        client: OkHttpClient,
        targetSeason: Int? = null,
        targetEpisode: Int? = null,
        headers: Map<String, String>? = null
    ): List<StreamSourceDto> {
        val sources = parsePlayerHtmlPayload(
            html = html,
            defaultTitle = defaultTitle,
            providerName = providerName,
            targetSeason = targetSeason,
            targetEpisode = targetEpisode,
            headers = headers
        ).toMutableList()

        var scannedAttributes = 0
        var ashdiFound = 0
        var tortugaFound = 0
        val iframePattern = Pattern.compile(
            "<(?:iframe|a|source|video)\\b[^>]*?" +
                "(?:src|data-src|data-url|data-embed|data-iframe|href)\\s*=\\s*(['\"])(.*?)\\1",
            Pattern.CASE_INSENSITIVE or Pattern.DOTALL
        )
        val matcher = iframePattern.matcher(html)
        val visitedFrames = mutableSetOf<String>()

        while (matcher.find()) {
            scannedAttributes++
            val rawUrl = matcher.group(2)?.replace("&amp;", "&")?.trim().orEmpty()
            val frameUrl = resolveFrameUrl(pageUrl, rawUrl) ?: continue
            if (!visitedFrames.add(frameUrl)) continue

            val host = frameUrl.toHttpUrlOrNull()?.host?.lowercase().orEmpty()
            val isAshdi = isAshdiUrl(frameUrl)
            val isTortuga = host.contains("tortuga")
            if (!isAshdi && !isTortuga) continue
            if (isAshdi) ashdiFound++ else tortugaFound++

            val normalizedFrameUrl = if (isAshdi) normalizeAshdiUrl(frameUrl) else frameUrl
            Log.d(
                TAG,
                "cdn_balancer_found provider=$providerName cdn=${if (isAshdi) "ashdi" else "tortuga"} " +
                    "sourceUrl=${safeUrlForLog(pageUrl)} balancerUrl=${safeUrlForLog(normalizedFrameUrl)}"
            )
            val frameSources = if (normalizedFrameUrl.contains(".m3u8", ignoreCase = true)) {
                directFrameSource(
                    url = normalizedFrameUrl,
                    defaultTitle = if (isAshdi) "Ashdi" else "Tortuga",
                    providerName = providerName,
                    headers = cdnStreamHeaders(isAshdi, pageUrl, headers),
                    balancerName = if (isAshdi) "Ashdi" else "Tortuga"
                )
            } else {
                fetchAndParseCdnFrame(
                    frameUrl = normalizedFrameUrl,
                    pageUrl = pageUrl,
                    isAshdi = isAshdi,
                    defaultTitle = if (isAshdi) "Ashdi" else "Tortuga",
                    providerName = providerName,
                    client = client,
                    targetSeason = targetSeason,
                    targetEpisode = targetEpisode,
                    headers = headers
                )
            }
            Log.d(
                TAG,
                "cdn_balancer_result provider=$providerName cdn=${if (isAshdi) "ashdi" else "tortuga"} " +
                    "parsed=${frameSources.size} accepted=${frameSources.size} " +
                    "m3u8=${frameSources.count(::isM3u8Url)} " +
                    "targetSeason=$targetSeason targetEpisode=$targetEpisode"
            )
            sources.addAll(frameSources)
        }

        val deduplicated = sources.distinctBy { source ->
            listOf(
                source.url,
                source.balancer.orEmpty(),
                source.voice.orEmpty(),
                source.studio?.name.orEmpty(),
                source.audioTracks.joinToString("|")
            ).joinToString("::")
        }
        Log.d(
            TAG,
            "cdn_source_page provider=$providerName url=${safeUrlForLog(pageUrl)} status=loaded " +
                "htmlChars=${html.length} attributes=$scannedAttributes ashdiFound=$ashdiFound " +
                "tortugaFound=$tortugaFound streamsBeforeDedup=${sources.size} afterDedup=${deduplicated.size}"
        )
        return deduplicated
    }

    private fun parsePlayerJsFileString(
        decoded: String,
        defaultTitle: String,
        providerName: String,
        headers: Map<String, String>?,
        normalizeUrl: (String) -> String,
        balancerName: String?
    ): List<StreamSourceDto> {
        val sources = mutableListOf<StreamSourceDto>()
        val matcher = PLAYERJS_FILE_SOURCE_RE.matcher(decoded)
        while (matcher.find()) {
            val url = normalizeUrl(matcher.group(2)?.trim().orEmpty())
            if (url.toHttpUrlOrNull() == null || isSubtitleUrl(url)) continue
            val voice = matcher.group(1)?.trim()?.takeIf { it.isNotBlank() } ?: defaultTitle
            sources += StreamSourceDto(
                id = "$providerName-file-${sources.size}",
                quality = "1080p",
                url = url,
                headers = headers,
                voice = voice,
                audioTracks = listOf(voice),
                studio = StreamSourceStudioDto(name = voice),
                provider = StreamSourceProviderDto(id = providerName.lowercase(), name = providerName),
                balancer = StreamBalancer.normalize(balancerName) ?: StreamBalancer.detect(url),
                type = "hls"
            )
        }
        return sources
    }

    private fun directFrameSource(
        url: String,
        defaultTitle: String,
        providerName: String,
        headers: Map<String, String>,
        balancerName: String? = null
    ): List<StreamSourceDto> {
        if (url.toHttpUrlOrNull() == null) return emptyList()
        return listOf(
            StreamSourceDto(
                id = "$providerName-cdn-${defaultTitle.lowercase()}",
                quality = "1080p",
                url = url,
                headers = headers,
                voice = defaultTitle,
                audioTracks = listOf(defaultTitle),
                studio = StreamSourceStudioDto(name = defaultTitle),
                provider = StreamSourceProviderDto(id = providerName.lowercase(), name = providerName),
                balancer = StreamBalancer.normalize(balancerName) ?: StreamBalancer.detect(url),
                type = "hls"
            )
        )
    }

    private fun fetchAndParseCdnFrame(
        frameUrl: String,
        pageUrl: String,
        isAshdi: Boolean,
        defaultTitle: String,
        providerName: String,
        client: OkHttpClient,
        targetSeason: Int?,
        targetEpisode: Int?,
        headers: Map<String, String>?
    ): List<StreamSourceDto> {
        val streamHeaders = cdnStreamHeaders(isAshdi, pageUrl, headers)
        val requestHeaders = headers.orEmpty().toMutableMap().apply {
            put("Referer", pageUrl.ifBlank { if (isAshdi) ASHDI_REFERER else TORTUGA_REFERER })
            if (!isAshdi) put("Origin", originFor(pageUrl))
            putIfAbsent("User-Agent", DEFAULT_USER_AGENT)
        }
        val requestBuilder = Request.Builder().url(frameUrl)
        requestHeaders.forEach { (key, value) -> requestBuilder.header(key, value) }
        Log.d(
            TAG,
            "cdn_balancer_request provider=$providerName cdn=${if (isAshdi) "ashdi" else "tortuga"} " +
                "url=${safeUrlForLog(frameUrl)} referer=${safeUrlForLog(requestHeaders["Referer"].orEmpty())}"
        )

        return try {
            client.newCall(requestBuilder.build()).execute().use { response ->
                Log.d(
                    TAG,
                    "cdn_balancer_http provider=$providerName cdn=${if (isAshdi) "ashdi" else "tortuga"} " +
                        "status=${response.code} url=${safeUrlForLog(response.request.url.toString())}"
                )
                if (!response.isSuccessful) {
                    Log.w(
                        TAG,
                        "cdn_balancer_http_error provider=$providerName cdn=${if (isAshdi) "ashdi" else "tortuga"} " +
                            "status=${response.code} host=${response.request.url.host}"
                    )
                    return emptyList()
                }
                val frameHtml = response.body?.string() ?: return emptyList()
                Log.d(
                    TAG,
                    "cdn_balancer_page provider=$providerName cdn=${if (isAshdi) "ashdi" else "tortuga"} " +
                        "status=loaded htmlChars=${frameHtml.length}"
                )
                val tortugaFbu = if (isAshdi) emptyMap() else extractTortugaFbuMap(frameHtml)
                val normalizeUrl: (String) -> String = if (isAshdi) {
                    ::normalizeAshdiUrl
                } else {
                    { url -> normalizeTortugaUrl(url, tortugaFbu) }
                }

                parsePlayerHtmlPayload(
                    html = frameHtml,
                    defaultTitle = defaultTitle,
                    providerName = providerName,
                    targetSeason = targetSeason,
                    targetEpisode = targetEpisode,
                    headers = streamHeaders,
                    normalizeUrl = normalizeUrl,
                    balancerName = if (isAshdi) "Ashdi" else "Tortuga"
                )
            }
        } catch (error: Exception) {
            Log.w(
                TAG,
                "cdn_balancer_error provider=$providerName cdn=${if (isAshdi) "ashdi" else "tortuga"} " +
                    "error=${error.javaClass.simpleName}"
            )
            emptyList()
        }
    }

    private fun extractTortugaFbuMap(html: String): Map<String, String> {
        val matcher = Pattern.compile("fbu\\s*:\\s*['\"]([A-Za-z0-9+/=]+)['\"]").matcher(html)
        if (!matcher.find()) return emptyMap()
        val decoded = decodeTortugaPayload(matcher.group(1)) ?: return emptyMap()
        val root = runCatching { json.parseToJsonElement(decoded) as? JsonObject }.getOrNull()
            ?: return emptyMap()
        return root.mapNotNull { (hash, value) ->
            val url = (value as? JsonPrimitive)?.contentOrNull
            if (url?.startsWith("http://") == true || url?.startsWith("https://") == true) {
                hash to url
            } else {
                null
            }
        }.toMap()
    }

    private fun normalizeTortugaUrl(url: String, fbu: Map<String, String>): String {
        val matcher = TORTUGA_SIGNED_URL_RE.matcher(url)
        if (!matcher.find()) return url
        val hash = matcher.group(1) ?: return ""
        val canonicalUrl = fbu[hash] ?: return ""
        return matcher.replaceFirst(java.util.regex.Matcher.quoteReplacement(canonicalUrl))
    }

    private fun normalizeAshdiUrl(url: String): String {
        val corrected = url.replace("0yql3tj", "oyql3tj", ignoreCase = true)
        val parsed = corrected.toHttpUrlOrNull() ?: return corrected
        return parsed.newBuilder().removeAllQueryParameters("geoblock").build().toString()
    }

    private fun isAshdiUrl(value: String): Boolean {
        val host = value.toHttpUrlOrNull()?.host?.lowercase().orEmpty()
        return host.contains("ashdi") || value.contains("0yql3tj", ignoreCase = true) ||
            value.contains("oyql3tj", ignoreCase = true)
    }

    private fun safeUrlForLog(value: String): String {
        val url = value.toHttpUrlOrNull() ?: return value.substringBefore('?')
        return "${url.scheme}://${url.host}${url.encodedPath}"
    }

    private fun isM3u8Url(value: StreamSourceDto): Boolean =
        value.url.contains(".m3u8", ignoreCase = true)

    private fun cdnStreamHeaders(
        isAshdi: Boolean,
        pageUrl: String,
        headers: Map<String, String>?
    ): Map<String, String> = headers.orEmpty().toMutableMap().apply {
        put("Referer", if (isAshdi) ASHDI_REFERER else pageUrl.ifBlank { TORTUGA_REFERER })
        if (!isAshdi) put("Origin", originFor(pageUrl))
        putIfAbsent("User-Agent", DEFAULT_USER_AGENT)
    }

    private fun originFor(pageUrl: String): String =
        pageUrl.toHttpUrlOrNull()?.let { "${it.scheme}://${it.host}" } ?: TORTUGA_ORIGIN

    private fun resolveFrameUrl(pageUrl: String, rawUrl: String): String? {
        if (rawUrl.isBlank()) return null
        if (rawUrl.startsWith("//")) return "https:$rawUrl"
        if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) return rawUrl
        return pageUrl.toHttpUrlOrNull()?.resolve(rawUrl)?.toString()
    }

    fun extractPlayerjsCommonSubtitles(
        html: String,
        normalizeUrl: (String) -> String = { it }
    ): List<OmssSubtitleDto> {
        val subMatch = Pattern.compile("subtitle\\s*:\\s*['\"]([^'\"]+)['\"]").matcher(html)
        if (subMatch.find()) {
            return parsePlayerjsSubtitles(subMatch.group(1))
        }
        return emptyList()
    }

    fun parsePlayerJsTree(
        jsonStr: String,
        defaultTitle: String,
        providerName: String,
        targetSeason: Int? = null,
        targetEpisode: Int? = null,
        headers: Map<String, String>? = null,
        normalizeUrl: (String) -> String = { it },
        balancerName: String? = null
    ): List<StreamSourceDto> {
        val cleanJson = jsonStr.replace("\\'", "'").replace("\\\"", "\"")
        val rootElement = try {
            json.parseToJsonElement(cleanJson)
        } catch (error: Exception) {
            Log.w(TAG, "tree_parse_error provider=$providerName error=${error.javaClass.simpleName}")
            return emptyList()
        }

        val sources = mutableListOf<StreamSourceDto>()
        var candidates = 0
        var rawStreams = 0
        var invalidUrls = 0
        var subtitleUrls = 0
        var seasonMismatches = 0
        var episodeMismatches = 0
        var unnumberedMatches = 0

        fun walk(
            element: JsonElement,
            currentDub: String?,
            currentSeason: Int?,
            currentEpisode: Int?
        ) {
            when (element) {
                is JsonArray -> {
                    for (item in element) {
                        walk(item, currentDub, currentSeason, currentEpisode)
                    }
                }
                is JsonObject -> {
                    val titleStr = (element["title"] as? JsonPrimitive)?.contentOrNull?.trim()
                        ?: (element["name"] as? JsonPrimitive)?.contentOrNull?.trim()
                        ?: ""
                    var s = currentSeason
                    var e = currentEpisode
                    var dub = currentDub

                    val sMatcher = SEASON_RE.matcher(titleStr)
                    val hasSeasonMatch = sMatcher.find()
                    if (hasSeasonMatch) {
                        val valStr = sMatcher.group(1) ?: sMatcher.group(2)
                        valStr?.toIntOrNull()?.let { s = it }
                    }

                    var episodeMatch: java.util.regex.Matcher? = null
                    for (pattern in EPISODE_PATTERNS) {
                        val matcher = pattern.matcher(titleStr)
                        if (matcher.find()) {
                            episodeMatch = matcher
                            matcher.group(1)?.toIntOrNull()?.let { e = it }
                            break
                        }
                    }

                    var cleanDub = titleStr
                    if (hasSeasonMatch) {
                        sMatcher.group(0)?.let { cleanDub = cleanDub.replace(it, "") }
                    }
                    episodeMatch?.group(0)?.let { cleanDub = cleanDub.replace(it, "") }
                    cleanDub = cleanDub.replace(Regex("[()\\[\\]]"), "").trim().trim('-', '.', ' ')
                    if (cleanDub.isNotEmpty() && !cleanDub.matches(Regex("\\d+"))) {
                        dub = cleanDub
                    }

                    val fileStr = (element["file"] as? JsonPrimitive)?.contentOrNull
                    if (!fileStr.isNullOrBlank()) {
                        candidates++
                        val fileDecoded = decodePlayerJsPayload(fileStr)
                        val fileMatcher = PLAYERJS_FILE_SOURCE_RE.matcher(fileDecoded)
                        var foundFileUrl = false
                        while (fileMatcher.find()) {
                            foundFileUrl = true
                            rawStreams++
                            val parsedVoice = fileMatcher.group(1)?.trim()?.takeIf { it.isNotBlank() }
                            val finalUrl = normalizeUrl(fileMatcher.group(2)?.trim().orEmpty())
                            if (finalUrl.toHttpUrlOrNull() == null) {
                                invalidUrls++
                            } else if (isSubtitleUrl(finalUrl)) {
                                subtitleUrls++
                            } else if (targetSeason != null && s != null && s != targetSeason) {
                                seasonMismatches++
                            } else if (targetEpisode != null && e != null && e != targetEpisode) {
                                episodeMismatches++
                            } else {
                                if ((targetSeason != null && s == null) || (targetEpisode != null && e == null)) {
                                    unnumberedMatches++
                                }
                                val voiceName = parsedVoice ?: dub ?: titleStr.ifBlank { defaultTitle }
                                sources.add(
                                    StreamSourceDto(
                                        id = "$providerName-${sources.size}",
                                        quality = "1080p",
                                        url = finalUrl,
                                        headers = headers,
                                        voice = voiceName,
                                        audioTracks = listOf(voiceName),
                                        studio = StreamSourceStudioDto(name = voiceName),
                                        provider = StreamSourceProviderDto(id = providerName.lowercase(), name = providerName),
                                        balancer = StreamBalancer.normalize(balancerName)
                                            ?: StreamBalancer.detect(finalUrl),
                                        season = s,
                                        episode = e,
                                        type = "hls"
                                    )
                                )
                            }
                        }
                        if (!foundFileUrl) invalidUrls++
                    }

                    element["folder"]?.let { folder ->
                        walk(folder, dub, s, e)
                    }
                }
                else -> {}
            }
        }

        walk(rootElement, null, null, null)
        Log.d(
            TAG,
            "tree_result provider=$providerName candidates=$candidates rawStreams=$rawStreams " +
                "accepted=${sources.size} m3u8=${sources.count(::isM3u8Url)} " +
                "invalidUrl=$invalidUrls subtitleUrl=$subtitleUrls " +
                "seasonMismatch=$seasonMismatches episodeMismatch=$episodeMismatches " +
                "unnumberedFallback=$unnumberedMatches targetSeason=$targetSeason targetEpisode=$targetEpisode"
        )
        return sources
    }

    private fun isSubtitleUrl(value: String): Boolean {
        val path = value.toHttpUrlOrNull()?.encodedPath?.lowercase() ?: return false
        return path.contains("/subtitle/") ||
            path.endsWith(".vtt") ||
            path.endsWith(".srt") ||
            path.endsWith(".ass") ||
            path.endsWith(".ssa")
    }

    private const val TAG = "PlayerJsExtractor"
    private const val ASHDI_REFERER = "https://ashdi.vip/"
    private const val TORTUGA_REFERER = "https://uaserials.com/"
    private const val TORTUGA_ORIGIN = "https://uaserials.com"
    private const val DEFAULT_USER_AGENT = "UAFilms-TV/1.0"
}
