package com.antigravity.jarvis.tools

import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import org.jsoup.Jsoup
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.UnknownHostException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Headless Internal Web Surfing & Search Engine.
 * Operates 100% in the background, even when screen is locked or in pocket.
 */
class WebTools {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(false)
        .build()

    /** Arbitrary pages still reject explicit local/private hosts and redirects. */
    private val pageHttpClient = httpClient.newBuilder()
        .addNetworkInterceptor { chain ->
            val host = chain.request().url.host
            if (isForbiddenLiteralHost(host)) {
                throw UnknownHostException("Local network addresses are not allowed")
            }
            chain.proceed(chain.request())
        }
        .build()

    private val userAgent = "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Mobile Safari/537.36"

    /**
     * Searches the web headlessly in the background. Works without opening GUI browser and when screen is locked.
     */
    suspend fun searchWebHeadless(query: String, maxResults: Int = 4): String = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return@withContext "Запрос для поиска пуст."

        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")

        // 1. First try DuckDuckGo Lite (Extremely fast, no JS, robust for background queries)
        try {
            val formBody = okhttp3.FormBody.Builder()
                .add("q", cleanQuery)
                .add("kl", "ru-ru")
                .build()

            val request = Request.Builder()
                .url("https://lite.duckduckgo.com/lite/")
                .header("User-Agent", userAgent)
                .header("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
                .post(formBody)
                .build()

            val html = httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) "" else response.body?.string().orEmpty()
            }

            if (html.isNotBlank()) {
                val doc = Jsoup.parse(html, "https://lite.duckduckgo.com/lite/")
                val snippets = doc.select(".result-snippet")
                val links = doc.select(".result-link")
                val extracted = mutableListOf<String>()

                for (i in 0 until minOf(snippets.size, links.size)) {
                    val title = links[i].text().trim()
                    val snippet = snippets[i].text().trim()
                    val rawUrl = normalizeSearchResultUrl(links[i].attr("abs:href"))

                    if (title.isNotBlank() && snippet.isNotBlank()) {
                        extracted.add("• $title ($rawUrl)\n  $snippet")
                        if (extracted.size >= maxResults) break
                    }
                }

                if (extracted.isNotEmpty()) {
                    return@withContext "=== РЕЗУЛЬТАТЫ ПОИСКА В ИНТЕРНЕТЕ ($cleanQuery) ===\n" + extracted.joinToString("\n\n")
                }
            }
        } catch (_: Exception) {}

        // 2. Fallback to DuckDuckGo HTML Search
        try {
            val searchUrl = "https://html.duckduckgo.com/html/?q=$encoded"
            val request = Request.Builder()
                .url(searchUrl)
                .header("User-Agent", userAgent)
                .header("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
                .build()

            val html = httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) "" else response.body?.string().orEmpty()
            }

            if (html.isNotBlank()) {
                val doc = Jsoup.parse(html, "https://html.duckduckgo.com/html/")
                val results = doc.select(".result")
                val extracted = mutableListOf<String>()

                for (el in results) {
                    val title = el.select(".result__title a").text().trim()
                    val snippet = el.select(".result__snippet").text().trim()
                    val resultLink = el.selectFirst(".result__title a")
                    val rawUrl = normalizeSearchResultUrl(resultLink?.attr("abs:href").orEmpty())

                    if (title.isNotBlank() && snippet.isNotBlank()) {
                        extracted.add("• $title ($rawUrl)\n  $snippet")
                        if (extracted.size >= maxResults) break
                    }
                }

                if (extracted.isNotEmpty()) {
                    return@withContext "=== РЕЗУЛЬТАТЫ ПОИСКА В ИНТЕРНЕТЕ ($cleanQuery) ===\n" + extracted.joinToString("\n\n")
                }
            }
        } catch (_: Exception) {}

        // 3. Independent fallback: Wikipedia full-text search (not an exact-title lookup).
        // This remains useful when DuckDuckGo changes its HTML or rate-limits the device.
        val wikipediaSearch = searchWikipedia(cleanQuery, maxResults)
        if (wikipediaSearch != null) return@withContext wikipediaSearch

        // 4. Fallback to DuckDuckGo Instant Answer API
        try {
            val apiUrl = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1"
            val req = Request.Builder().url(apiUrl).header("User-Agent", userAgent).build()
            val json = httpClient.newCall(req).execute().use { response ->
                if (!response.isSuccessful) "" else response.body?.string().orEmpty()
            }
            if (json.isBlank()) throw IllegalStateException("Пустой ответ поискового сервиса")
            val obj = JsonParser.parseString(json).asJsonObject

            val abstractText = obj.get("AbstractText")?.asString ?: ""
            val heading = obj.get("Heading")?.asString ?: ""

            if (abstractText.isNotBlank()) {
                return@withContext "=== ИНФОРМАЦИЯ ИЗ СЕТИ ($heading) ===\n$abstractText"
            }
        } catch (_: Exception) {}

        // 5. Last chance: exact Wikipedia summary.
        val wikiSummary = getWikipediaSummary(cleanQuery)
        if (!wikiSummary.contains("не найдена", ignoreCase = true)) {
            return@withContext wikiSummary
        }

        return@withContext "По запросу «$cleanQuery» не удалось получить ответ из фонового поиска. Попробуйте уточнить запрос."
    }

    /**
     * Downloads and parses any web page in background, stripping scripts and layout clutter.
     */
    suspend fun fetchWebPageHeadless(url: String, maxLength: Int = 2500): String = withContext(Dispatchers.IO) {
        var cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
            cleanUrl = "https://$cleanUrl"
        }

        val parsedUrl = cleanUrl.toHttpUrlOrNull()
            ?: return@withContext "Некорректный адрес страницы."
        if (parsedUrl.scheme != "https") {
            return@withContext "Разрешена загрузка только защищённых HTTPS-страниц."
        }

        return@withContext try {
            val request = Request.Builder()
                .url(parsedUrl)
                .header("User-Agent", userAgent)
                .header("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
                .build()

            val html = pageHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext "Страница вернула ошибку HTTP ${response.code}."
                }

                val body = response.body ?: return@withContext "Страница не вернула содержимое."
                val mimeType = body.contentType()?.let { "${it.type}/${it.subtype}" }.orEmpty()
                val isReadable = mimeType.isBlank() || mimeType.startsWith("text/") ||
                        mimeType == "application/xhtml+xml"
                if (!isReadable) {
                    return@withContext "Страница имеет неподдерживаемый тип содержимого: $mimeType."
                }
                readBodyLimited(body, MAX_PAGE_BYTES)
            }

            if (html.isBlank()) {
                return@withContext "Страница $parsedUrl пуста или не вернула содержимое."
            }

            val doc = Jsoup.parse(html, parsedUrl.toString())
            // Remove non-content elements
            doc.select("script, style, nav, header, footer, noscript, iframe, svg, form, aside, .ad, .advertisement, .cookie-banner, .popup").remove()

            val title = doc.title().trim()
            val bodyText = doc.body().text().replace(Regex("\\s+"), " ").trim()

            val truncated = if (bodyText.length > maxLength) {
                bodyText.substring(0, maxLength) + "...\n[Текст сокращен]"
            } else {
                bodyText
            }

            "=== СОДЕРЖИМОЕ СТРАНИЦЫ: $title ===\nURL: $parsedUrl\n\n$truncated"
        } catch (e: Exception) {
            "Не удалось безопасно загрузить страницу: ${e.message}"
        }
    }

    private fun readBodyLimited(body: ResponseBody, maxBytes: Int): String {
        body.byteStream().use { input ->
            val output = ByteArrayOutputStream(minOf(maxBytes, 16 * 1024))
            val buffer = ByteArray(8 * 1024)
            var total = 0
            while (total < maxBytes) {
                val read = input.read(buffer, 0, minOf(buffer.size, maxBytes - total))
                if (read <= 0) break
                output.write(buffer, 0, read)
                total += read
            }
            return output.toString(Charsets.UTF_8.name())
        }
    }

    private fun isForbiddenAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
            address.isSiteLocalAddress || address.isMulticastAddress
        ) {
            return true
        }

        val bytes = address.address.map { it.toInt() and 0xFF }
        if (bytes.size == 4) {
            val first = bytes[0]
            val second = bytes[1]
            return first == 0 || first == 10 || first == 127 ||
                    (first == 100 && second in 64..127) ||
                    (first == 169 && second == 254) ||
                    (first == 172 && second in 16..31) ||
                    (first == 192 && second == 168) || first >= 224
        }

        // IPv6 unique-local addresses fc00::/7.
        return bytes.size == 16 && (bytes[0] and 0xFE) == 0xFC
    }

    private fun isForbiddenLiteralHost(host: String): Boolean {
        if (host.equals("localhost", ignoreCase = true) || host.endsWith(".local", ignoreCase = true)) {
            return true
        }
        val isIpv4Literal = Regex("^(?:\\d{1,3}\\.){3}\\d{1,3}$").matches(host)
        val isIpv6Literal = host.contains(':')
        if (!isIpv4Literal && !isIpv6Literal) return false
        return try {
            isForbiddenAddress(InetAddress.getByName(host))
        } catch (_: Exception) {
            true
        }
    }

    /**
     * Fetches instant encyclopedic summary from Wikipedia in Russian without ads
     */
    suspend fun getWikipediaSummary(topic: String): String = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(topic.trim(), "UTF-8").replace("+", "%20")
        val wikiUrl = "https://ru.wikipedia.org/api/rest_v1/page/summary/$encoded"

        return@withContext try {
            val request = Request.Builder()
                .url(wikiUrl)
                .header("User-Agent", userAgent)
                .build()

            val json = httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext "Статья «$topic» в Википедии не найдена."
                }
                response.body?.string().orEmpty()
            }
            val obj = JsonParser.parseString(json).asJsonObject

            val title = obj.get("title")?.asString ?: topic
            val extract = obj.get("extract")?.asString ?: ""
            val desc = obj.get("description")?.asString ?: ""

            if (extract.isNotBlank()) {
                val descStr = if (desc.isNotBlank()) " ($desc)" else ""
                "=== ВИКИПЕДИЯ: $title$descStr ===\n$extract"
            } else {
                "Статья «$topic» в Википедии не содержит описания."
            }
        } catch (e: Exception) {
            "Не удалось получить статью из Википедии: ${e.message}"
        }
    }

    private fun searchWikipedia(query: String, maxResults: Int): String? {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://ru.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encoded&utf8=1&format=json&srlimit=${maxResults.coerceIn(1, 6)}"
            val request = Request.Builder().url(url).header("User-Agent", userAgent).build()
            val json = httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body?.string().orEmpty()
            }
            if (json.isBlank()) return null

            val results = JsonParser.parseString(json).asJsonObject
                .getAsJsonObject("query")
                ?.getAsJsonArray("search")
                ?: return null
            val extracted = results.mapNotNull { item ->
                val obj = item.asJsonObject
                val title = obj.get("title")?.asString?.trim().orEmpty()
                val snippetHtml = obj.get("snippet")?.asString.orEmpty()
                val snippet = Jsoup.parse(snippetHtml).text().trim()
                if (title.isBlank() || snippet.isBlank()) return@mapNotNull null
                val articlePath = URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("+", "%20")
                "• $title (https://ru.wikipedia.org/wiki/$articlePath)\n  $snippet"
            }
            extracted.takeIf { it.isNotEmpty() }?.let {
                "=== РЕЗУЛЬТАТЫ ПОИСКА В ВИКИПЕДИИ ($query) ===\n" + it.joinToString("\n\n")
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getQuickWeather(city: String): String = withContext(Dispatchers.IO) {
        val clean = city.trim()
            .replace(Regex("^(?:погода|узнай погоду|скажи погоду|какая погода|прогноз погоды|прогноз)\\s*(?:в|во|на|для)?\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^(?:в\\s+городе|во|в|г\\.?|город)\\s+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*(?:сегодня|завтра|сейчас|на улице|на день|на неделю)$", RegexOption.IGNORE_CASE), "")
            .trim(' ', ',', '.', '!', '?')

        var lat: Double? = null
        var lon: Double? = null
        var resolvedCityName = clean

        val isAutoLocation = clean.isBlank() || clean.lowercase() in setOf(
            "мой город", "здесь", "на улице", "сегодня", "сейчас", "погода", "текущий город", "тут", "за окном"
        )

        // 1. Auto-detect user's location via IP Geolocation if city is omitted or generic
        if (isAutoLocation) {
            try {
                val ipRequest = Request.Builder()
                    .url("https://ipwho.is/?lang=ru&fields=success,city,latitude,longitude,country")
                    .header("User-Agent", userAgent)
                    .build()
                val ipJson = httpClient.newCall(ipRequest).execute().use { response ->
                    if (!response.isSuccessful) "" else response.body?.string().orEmpty()
                }
                val ipObj = JsonParser.parseString(ipJson).asJsonObject
                if (ipObj.get("success")?.asBoolean == true) {
                    lat = ipObj.get("latitude")?.asDouble
                    lon = ipObj.get("longitude")?.asDouble
                    resolvedCityName = ipObj.get("city")?.asString ?: "Текущее местоположение"
                }
            } catch (_: Exception) {}
        }

        // 2. Geocode specified city
        if (lat == null || lon == null) {
            val normalizedQuery = when (clean.lowercase()) {
                "питер", "спб", "санкт петербург" -> "Санкт-Петербург"
                "мск" -> "Москва"
                "екб" -> "Екатеринбург"
                "новосиб" -> "Новосибирск"
                "нижний" -> "Нижний Новгород"
                "ростов" -> "Ростов-на-Дону"
                else -> clean
            }

            val candidates = cleanCityQuery(normalizedQuery)
            for (candidate in candidates) {
                try {
                    val encoded = URLEncoder.encode(candidate, "UTF-8")
                    val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=ru&format=json"
                    val geoRequest = Request.Builder().url(geoUrl).header("User-Agent", userAgent).build()
                    val geoJson = httpClient.newCall(geoRequest).execute().use { response ->
                        if (!response.isSuccessful) "" else response.body?.string().orEmpty()
                    }
                    if (geoJson.isBlank()) continue
                    val geoObj = JsonParser.parseString(geoJson).asJsonObject
                    val results = geoObj.getAsJsonArray("results")
                    if (results != null && results.size() > 0) {
                        val first = results.get(0).asJsonObject
                        lat = first.get("latitude").asDouble
                        lon = first.get("longitude").asDouble
                        resolvedCityName = first.get("name").asString
                        break
                    }
                } catch (_: Exception) {}
            }
        }

        // 3. Query Open-Meteo with full details & next-day forecast
        if (lat != null && lon != null) {
            try {
                val weatherUrl = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max&wind_speed_unit=ms&timezone=auto"
                val weatherRequest = Request.Builder().url(weatherUrl).header("User-Agent", userAgent).build()
                val weatherJson = httpClient.newCall(weatherRequest).execute().use { response ->
                    if (!response.isSuccessful) "" else response.body?.string().orEmpty()
                }
                if (weatherJson.isBlank()) throw IllegalStateException("Пустой ответ сервиса погоды")
                val weatherObj = JsonParser.parseString(weatherJson).asJsonObject
                val current = weatherObj.getAsJsonObject("current")

                if (current != null) {
                    val temp = current.get("temperature_2m").asDouble.let { if (it > 0) "+${Math.round(it)}" else "${Math.round(it)}" }
                    val apparentTemp = current.get("apparent_temperature").asDouble.let { if (it > 0) "+${Math.round(it)}" else "${Math.round(it)}" }
                    val humidity = current.get("relative_humidity_2m").asInt
                    val windSpeed = current.get("wind_speed_10m").asDouble
                    val code = current.get("weather_code").asInt
                    val weatherCondition = interpretWmoWeatherCode(code)

                    val daily = weatherObj.getAsJsonObject("daily")
                    val maxTemp = daily?.getAsJsonArray("temperature_2m_max")?.get(0)?.asDouble?.let { if (it > 0) "+${Math.round(it)}" else "${Math.round(it)}" }
                    val minTemp = daily?.getAsJsonArray("temperature_2m_min")?.get(0)?.asDouble?.let { if (it > 0) "+${Math.round(it)}" else "${Math.round(it)}" }
                    val precipProb = daily?.getAsJsonArray("precipitation_probability_max")?.get(0)?.asInt

                    val forecastInfo = if (minTemp != null && maxTemp != null) {
                        " Сегодня от $minTemp°C до $maxTemp°C."
                    } else ""

                    val precipInfo = when {
                        precipProb != null && precipProb > 40 -> " Высокая вероятность осадков ($precipProb%)."
                        precipProb != null && precipProb > 15 -> " Возможны небольшие осадки ($precipProb%)."
                        else -> " Без существенных осадков."
                    }

                    // Tomorrow forecast
                    val tomorrowMax = daily?.getAsJsonArray("temperature_2m_max")?.let { if (it.size() > 1) it.get(1).asDouble else null }?.let { if (it > 0) "+${Math.round(it)}" else "${Math.round(it)}" }
                    val tomorrowMin = daily?.getAsJsonArray("temperature_2m_min")?.let { if (it.size() > 1) it.get(1).asDouble else null }?.let { if (it > 0) "+${Math.round(it)}" else "${Math.round(it)}" }
                    val tomorrowCode = daily?.getAsJsonArray("weather_code")?.let { if (it.size() > 1) it.get(1).asInt else null }
                    val tomorrowCondition = tomorrowCode?.let { interpretWmoWeatherCode(it) }

                    val tomorrowInfo = if (tomorrowMin != null && tomorrowMax != null && tomorrowCondition != null) {
                        " Завтра: $tomorrowCondition, от $tomorrowMin°C до $tomorrowMax°C."
                    } else ""

                    return@withContext "В городе $resolvedCityName сейчас $temp°C ($weatherCondition), ощущается как $apparentTemp°C.$forecastInfo$precipInfo Ветер $windSpeed м/с, влажность $humidity%.$tomorrowInfo"
                }
            } catch (_: Exception) {}
        }

        // 4. Fallback to wttr.in
        try {
            val queryTarget = if (clean.isNotBlank()) URLEncoder.encode(clean, "UTF-8") else ""
            val wttrUrl = if (queryTarget.isNotBlank()) "https://wttr.in/$queryTarget?m&format=%l:+%C,+%t+(ощущается+%f),+ветер+%w,+влажность+%h&lang=ru"
                          else "https://wttr.in/?m&format=%l:+%C,+%t+(ощущается+%f),+ветер+%w,+влажность+%h&lang=ru"
            val wttrRequest = Request.Builder()
                .url(wttrUrl)
                .header("User-Agent", "curl/7.68.0")
                .build()
            val wttrText = httpClient.newCall(wttrRequest).execute().use { response ->
                if (!response.isSuccessful) "" else response.body?.string()?.trim().orEmpty()
            }
            if (wttrText.isNotBlank() && !wttrText.contains("Unknown location") && !wttrText.contains("404")) {
                return@withContext "Погода: $wttrText"
            }
        } catch (_: Exception) {}

        return@withContext "Не удалось получить данные погодных сервисов для «$city». Проверьте интернет или уточните название населённого пункта."
    }

    private fun cleanCityQuery(rawCity: String): List<String> {
        val clean = rawCity.trim()
            .replace(Regex("^(?:погода|узнай погоду|скажи погоду|какая погода)\\s*(?:в|во|на)?\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^(?:в\\s+городе|во|в|г\\.?|город)\\s+", RegexOption.IGNORE_CASE), "")
            .trim(' ', ',', '.', '!', '?')

        if (clean.isBlank()) return listOf("Москва")

        val candidates = linkedSetOf<String>()
        candidates.add(clean)

        // Russian case declension normalization heuristics
        if (clean.endsWith("е", ignoreCase = true)) {
            candidates.add(clean.dropLast(1) + "а") // Москве -> Москва, Самаре -> Самара
            candidates.add(clean.dropLast(1))       // Питере -> Питер, Минске -> Минск, Париже -> Париж
            candidates.add(clean.dropLast(1) + "ь")
        }
        if (clean.endsWith("и", ignoreCase = true)) {
            candidates.add(clean.dropLast(1) + "ь") // Казани -> Казань, Перми -> Пермь
            candidates.add(clean.dropLast(1) + "я")
            candidates.add(clean.dropLast(1) + "а")
        }
        if (clean.endsWith("ом", ignoreCase = true) || clean.endsWith("ем", ignoreCase = true)) {
            val stem = clean.dropLast(2)
            if (clean.endsWith("ом", ignoreCase = true)) {
                // Russian instrumental adjective -> possible neuter/masculine nominative forms.
                candidates.add(stem + "ое")
                candidates.add(stem + "ый")
            } else {
                candidates.add(stem + "ее")
                candidates.add(stem + "ий")
            }
            candidates.add(stem)
        }
        if (clean.endsWith("у", ignoreCase = true) || clean.endsWith("ю", ignoreCase = true)) {
            candidates.add(clean.dropLast(1) + "а")
        }
        return candidates.toList()
    }

    private fun interpretWmoWeatherCode(code: Int): String {
        return when (code) {
            0 -> "ясно"
            1, 2, 3 -> "переменная облачность"
            45, 48 -> "туман"
            51, 53, 55 -> "небольшой дождь"
            61, 63, 65 -> "дождь"
            71, 73, 75 -> "снегопад"
            77 -> "снег"
            80, 81, 82 -> "ливень"
            85, 86 -> "метель"
            95, 96, 99 -> "гроза"
            else -> "облачно"
        }
    }

    private fun normalizeSearchResultUrl(rawUrl: String): String {
        val parsed = rawUrl.trim().toHttpUrlOrNull() ?: return rawUrl.trim()
        val redirectedTarget = if (parsed.host.endsWith("duckduckgo.com", ignoreCase = true)) {
            parsed.queryParameter("uddg")?.toHttpUrlOrNull()
        } else {
            null
        }
        return (redirectedTarget ?: parsed).toString()
    }

    private companion object {
        const val MAX_PAGE_BYTES = 512 * 1024
    }
}
