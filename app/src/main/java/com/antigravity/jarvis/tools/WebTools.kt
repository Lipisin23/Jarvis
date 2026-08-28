package com.antigravity.jarvis.tools

import android.content.Context
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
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
class WebTools(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                if (hostname.equals("localhost", ignoreCase = true) || hostname.endsWith(".local", ignoreCase = true)) {
                    throw UnknownHostException("Local network addresses are not allowed")
                }
                val addresses = Dns.SYSTEM.lookup(hostname)
                if (addresses.isEmpty() || addresses.any(::isForbiddenAddress)) {
                    throw UnknownHostException("Private or reserved network addresses are not allowed")
                }
                return addresses
            }
        })
        .build()

    private val userAgent = "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Mobile Safari/537.36"

    /**
     * Searches the web headlessly in the background. Works without opening GUI browser and when screen is locked.
     */
    suspend fun searchWebHeadless(query: String, maxResults: Int = 4): String = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return@withContext "Запрос для поиска пуст."

        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")

        // 1. First try DuckDuckGo HTML Search
        try {
            val searchUrl = "https://html.duckduckgo.com/html/?q=$encoded"
            val request = Request.Builder()
                .url(searchUrl)
                .header("User-Agent", userAgent)
                .header("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
                .build()

            val response = httpClient.newCall(request).execute()
            val html = response.body?.string() ?: ""

            if (html.isNotBlank()) {
                val doc = Jsoup.parse(html)
                val results = doc.select(".result")
                val extracted = mutableListOf<String>()

                for (el in results) {
                    val title = el.select(".result__title a").text().trim()
                    val snippet = el.select(".result__snippet").text().trim()
                    val rawUrl = el.select(".result__url").text().trim()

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

        // 2. Fallback to DuckDuckGo Instant Answer API
        try {
            val apiUrl = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1"
            val req = Request.Builder().url(apiUrl).header("User-Agent", userAgent).build()
            val res = httpClient.newCall(req).execute()
            val json = res.body?.string() ?: ""
            val obj = JsonParser.parseString(json).asJsonObject

            val abstractText = obj.get("AbstractText")?.asString ?: ""
            val heading = obj.get("Heading")?.asString ?: ""

            if (abstractText.isNotBlank()) {
                return@withContext "=== ИНФОРМАЦИЯ ИЗ СЕТИ ($heading) ===\n$abstractText"
            }
        } catch (_: Exception) {}

        // 3. Fallback to Wikipedia API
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

            val html = httpClient.newCall(request).execute().use { response ->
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

    /**
     * Fetches instant encyclopedic summary from Wikipedia in Russian without ads
     */
    suspend fun getWikipediaSummary(topic: String): String = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(topic.trim(), "UTF-8")
        val wikiUrl = "https://ru.wikipedia.org/api/rest_v1/page/summary/$encoded"

        return@withContext try {
            val request = Request.Builder()
                .url(wikiUrl)
                .header("User-Agent", userAgent)
                .build()

            val response = httpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                return@withContext "Статья «$topic» в Википедии не найдена."
            }

            val json = response.body?.string() ?: ""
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

    suspend fun getQuickWeather(city: String): String = withContext(Dispatchers.IO) {
        return@withContext try {
            val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(city, "UTF-8")}&count=1&language=ru&format=json"
            val geoRequest = Request.Builder().url(geoUrl).build()
            val geoResponse = httpClient.newCall(geoRequest).execute()
            val geoJson = geoResponse.body?.string() ?: ""
            val geoObj = JsonParser.parseString(geoJson).asJsonObject

            val results = geoObj.getAsJsonArray("results")
            if (results == null || results.size() == 0) {
                return@withContext "Город $city не найден."
            }

            val firstResult = results.get(0).asJsonObject
            val lat = firstResult.get("latitude").asDouble
            val lon = firstResult.get("longitude").asDouble
            val cityName = firstResult.get("name").asString

            val weatherUrl = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m&wind_speed_unit=ms"
            val weatherRequest = Request.Builder().url(weatherUrl).build()
            val weatherResponse = httpClient.newCall(weatherRequest).execute()
            val weatherJson = weatherResponse.body?.string() ?: ""
            val weatherObj = JsonParser.parseString(weatherJson).asJsonObject
            val current = weatherObj.getAsJsonObject("current")

            val temp = current.get("temperature_2m").asDouble
            val apparentTemp = current.get("apparent_temperature").asDouble
            val humidity = current.get("relative_humidity_2m").asInt
            val windSpeed = current.get("wind_speed_10m").asDouble
            val code = current.get("weather_code").asInt
            val weatherCondition = interpretWmoWeatherCode(code)

            "В городе $cityName сейчас $temp°C ($weatherCondition), ощущается как $apparentTemp°C. Ветер $windSpeed м/с, влажность $humidity%."
        } catch (e: Exception) {
            "Не удалось получить погоду для $city."
        }
    }

    private fun interpretWmoWeatherCode(code: Int): String {
        return when (code) {
            0 -> "ясно"
            1, 2, 3 -> "переменная облачность"
            45, 48 -> "туман"
            51, 53, 55 -> "морось"
            61, 63, 65 -> "дождь"
            71, 73, 75 -> "снегопад"
            77 -> "снежные зерна"
            80, 81, 82 -> "ливень"
            85, 86 -> "метель"
            95, 96, 99 -> "гроза"
            else -> "облачно"
        }
    }

    private companion object {
        const val MAX_PAGE_BYTES = 512 * 1024
    }
}
