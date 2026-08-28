package com.antigravity.jarvis.tools

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URLEncoder

class NavigationAndMediaTools(private val context: Context) {

    fun openNavigation(destination: String, provider: String? = null): String {
        val dest = destination.trim()
        if (dest.isEmpty()) return "Укажите адрес или место назначения для маршрута."

        val encodedDest = URLEncoder.encode(dest, "UTF-8")
        val prov = provider?.trim()?.lowercase() ?: "yandex"

        return try {
            when {
                prov.contains("яндекс") || prov.contains("yandex") || prov.contains("навигатор") -> {
                    val yandexNaviUri = Uri.parse("yandexnavi://build_route_on_map?lat_to=&lon_to=&text=$encodedDest")
                    val intent = Intent(Intent.ACTION_VIEW, yandexNaviUri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    if (isIntentResolvable(intent)) {
                        context.startActivity(intent)
                        "Прокладываю маршрут до «$dest» в Яндекс Навигаторе"
                    } else {
                        val yandexMapsUri = Uri.parse("yandexmaps://maps.yandex.ru/?text=$encodedDest")
                        val mapsIntent = Intent(Intent.ACTION_VIEW, yandexMapsUri).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        if (isIntentResolvable(mapsIntent)) {
                            context.startActivity(mapsIntent)
                            "Открываю маршрут до «$dest» в Яндекс Картах"
                        } else {
                            fallbackToGoogleMaps(encodedDest, dest)
                        }
                    }
                }
                prov.contains("2gis") || prov.contains("дубльгис") || prov.contains("2гис") -> {
                    val dgisUri = Uri.parse("dgis://2gis.ru/routeSearch/rsType/car/to/$encodedDest")
                    val intent = Intent(Intent.ACTION_VIEW, dgisUri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    if (isIntentResolvable(intent)) {
                        context.startActivity(intent)
                        "Строю маршрут до «$dest» в 2ГИС"
                    } else {
                        fallbackToGoogleMaps(encodedDest, dest)
                    }
                }
                else -> {
                    fallbackToGoogleMaps(encodedDest, dest)
                }
            }
        } catch (e: Exception) {
            "Не удалось построить маршрут: ${e.message}"
        }
    }

    private fun fallbackToGoogleMaps(encodedDest: String, rawDest: String): String {
        val gmapsUri = Uri.parse("google.navigation:q=$encodedDest")
        val intent = Intent(Intent.ACTION_VIEW, gmapsUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (isIntentResolvable(intent)) {
            context.startActivity(intent)
            return "Строю маршрут до «$rawDest» в Google Картах"
        }

        // Web fallback
        val webUri = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$encodedDest")
        val webIntent = Intent(Intent.ACTION_VIEW, webUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(webIntent)
        return "Открываю карты с маршрутом до «$rawDest»"
    }

    fun playMusicQuery(query: String, service: String? = null): String {
        val q = query.trim()
        val s = service?.trim()?.lowercase() ?: "yandex"
        val encoded = URLEncoder.encode(q, "UTF-8")

        return try {
            when {
                s.contains("яндекс") || s.contains("yandex") -> {
                    val uri = Uri.parse("yandexmusic://search?text=$encoded")
                    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    if (isIntentResolvable(intent)) {
                        context.startActivity(intent)
                        "Ищу и включаю «$q» в Яндекс Музыке"
                    } else {
                        fallbackToYoutube(encoded, q)
                    }
                }
                s.contains("vk") || s.contains("вк") -> {
                    val uri = Uri.parse("vk://vk.com/audio?q=$encoded")
                    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    if (isIntentResolvable(intent)) {
                        context.startActivity(intent)
                        "Включаю «$q» в VK Музыке"
                    } else {
                        fallbackToYoutube(encoded, q)
                    }
                }
                s.contains("spotify") || s.contains("спотифай") -> {
                    val uri = Uri.parse("spotify:search:$encoded")
                    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    if (isIntentResolvable(intent)) {
                        context.startActivity(intent)
                        "Включаю «$q» в Spotify"
                    } else {
                        fallbackToYoutube(encoded, q)
                    }
                }
                else -> {
                    fallbackToYoutube(encoded, q)
                }
            }
        } catch (e: Exception) {
            "Не удалось воспроизвести музыку: ${e.message}"
        }
    }

    private fun fallbackToYoutube(encoded: String, rawQuery: String): String {
        val uri = Uri.parse("https://www.youtube.com/results?search_query=$encoded")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return "Включаю «$rawQuery» на YouTube"
    }

    private fun isIntentResolvable(intent: Intent): Boolean {
        return intent.resolveActivity(context.packageManager) != null
    }
}
