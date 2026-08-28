package com.antigravity.jarvis.tools

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock

data class AppItem(
    val name: String,
    val packageName: String,
    val description: String,
    val category: String,
    val aliases: List<String> = emptyList()
)

class AppLauncherTools(private val context: Context) {

    private companion object {
        const val APP_CACHE_TTL_MS = 120_000L
    }

    @Volatile private var cachedApps: List<AppItem>? = null
    @Volatile private var cachedAppsAt = 0L

    private val knownAppDescriptions = mapOf(
        "telegram" to Pair("Мессенджер Telegram для звонков, каналов и переписки", "Мессенджеры"),
        "org.telegram.messenger" to Pair("Мессенджер Telegram", "Мессенджеры"),
        "org.thunderdog.challegram" to Pair("Telegram X быстрый клиент", "Мессенджеры"),
        "whatsapp" to Pair("Мессенджер WhatsApp для сообщений и звонков", "Мессенджеры"),
        "com.whatsapp" to Pair("Мессенджер WhatsApp", "Мессенджеры"),
        "viber" to Pair("Мессенджер Viber", "Мессенджеры"),
        "com.viber.voip" to Pair("Мессенджер Viber для звонков", "Мессенджеры"),
        "vk" to Pair("Социальная сеть и мессенджер ВКонтакте", "Соцсети"),
        "com.vkontakte.android" to Pair("ВКонтакте — соцсеть, музыка, видео и чаты", "Соцсети"),
        "max" to Pair("Мессенджер MAX", "Мессенджеры"),
        "youtube" to Pair("Видеохостинг YouTube для просмотра видео и стримов", "Видео"),
        "com.google.android.youtube" to Pair("Видеохостинг YouTube", "Видео"),
        "яндекс музыка" to Pair("Музыкальный стриминг Яндекс Музыка и подкасты", "Музыка"),
        "ru.yandex.music" to Pair("Яндекс Музыка", "Музыка"),
        "spotify" to Pair("Музыкальный стриминг Spotify", "Музыка"),
        "com.spotify.music" to Pair("Spotify Музыка", "Музыка"),
        "яндекс погода" to Pair("Прогноз погоды от Яндекса с картой осадков", "Погода"),
        "ru.yandex.weatherplugin" to Pair("Яндекс Погода", "Погода"),
        "погода" to Pair("Приложение Погода", "Погода"),
        "яндекс карты" to Pair("Карты и навигация от Яндекса", "Навигация"),
        "ru.yandex.yandexmaps" to Pair("Яндекс Карты и транспорт", "Навигация"),
        "яндекс навигатор" to Pair("Автомобильный навигатор с пробками и камерами", "Навигация"),
        "ru.yandex.yandexnavi" to Pair("Яндекс Навигатор", "Навигация"),
        "2gis" to Pair("2ГИС — офлайн карты, организации, справочник и навигатор", "Навигация"),
        "ru.dublgis.dgismobile" to Pair("2ГИС офлайн карты и справочник", "Навигация"),
        "google maps" to Pair("Google Карты и навигация", "Навигация"),
        "com.google.android.apps.maps" to Pair("Google Карты", "Навигация"),
        "chrome" to Pair("Веб-браузер Google Chrome", "Браузеры"),
        "com.android.chrome" to Pair("Браузер Google Chrome", "Браузеры"),
        "яндекс браузер" to Pair("Яндекс Браузер с голосовым помощником Алиса", "Браузеры"),
        "com.yandex.browser" to Pair("Яндекс Браузер", "Браузеры"),
        "камера" to Pair("Камера для фото и видеосъемки", "Система"),
        "галерея" to Pair("Галерея / Google Фото для просмотра фото и видео", "Медиа"),
        "com.google.android.apps.photos" to Pair("Google Фото", "Медиа"),
        "калькулятор" to Pair("Калькулятор для математических вычислений", "Инструменты"),
        "часы" to Pair("Часы, будильник, секундомер и таймер", "Инструменты"),
        "будильник" to Pair("Будильник", "Инструменты"),
        "настройки" to Pair("Системные настройки телефона", "Система"),
        "сбербанк" to Pair("СберБанк Онлайн — мобильный банк", "Финансы"),
        "ru.sberbankmobile" to Pair("СберБанк Онлайн", "Финансы"),
        "тинькофф" to Pair("Т-Банк (Тинькофф) — мобильный банк", "Финансы"),
        "com.idamob.tinkoff.android" to Pair("Т-Банк (Тинькофф)", "Финансы"),
        "ozon" to Pair("Маркетплейс Ozon", "Покупки"),
        "ru.ozon.app.android" to Pair("Ozon покупки", "Покупки"),
        "wildberries" to Pair("Маркетплейс Wildberries", "Покупки"),
        "ru.wildberries.wbdetaly" to Pair("Wildberries покупки", "Покупки"),
        "яндекс маркет" to Pair("Маркетплейс Яндекс Маркет", "Покупки"),
        "авито" to Pair("Авито — объявления, товары, работа", "Покупки"),
        "com.avito.android" to Pair("Авито объявления", "Покупки"),
        "яндекс го" to Pair("Яндекс Go — такси, доставка, самокаты, еда", "Транспорт"),
        "ru.yandex.taxi" to Pair("Яндекс Go Такси", "Транспорт")
    )

    private val popularAppShortcuts = mapOf(
        "яндекс погода" to listOf("ru.yandex.weatherplugin", "yandex.weather"),
        "погода" to listOf("ru.yandex.weatherplugin", "com.sec.android.daemonapp", "com.google.android.apps.weather"),
        "яндекс музыка" to listOf("ru.yandex.music"),
        "музыка" to listOf("ru.yandex.music", "com.spotify.music", "com.vkontakte.android"),
        "spotify" to listOf("com.spotify.music"),
        "telegram" to listOf("org.telegram.messenger", "org.thunderdog.challegram"),
        "телеграм" to listOf("org.telegram.messenger", "org.thunderdog.challegram"),
        "телега" to listOf("org.telegram.messenger", "org.thunderdog.challegram"),
        "whatsapp" to listOf("com.whatsapp"),
        "ватсап" to listOf("com.whatsapp"),
        "ватсапп" to listOf("com.whatsapp"),
        "viber" to listOf("com.viber.voip"),
        "вайбер" to listOf("com.viber.voip"),
        "вк" to listOf("com.vkontakte.android"),
        "вконтакте" to listOf("com.vkontakte.android"),
        "youtube" to listOf("com.google.android.youtube"),
        "ютуб" to listOf("com.google.android.youtube"),
        "камера" to listOf("com.android.camera", "com.google.android.GoogleCamera", "com.sec.android.app.camera"),
        "галерея" to listOf("com.google.android.apps.photos", "com.sec.android.gallery3d"),
        "фото" to listOf("com.google.android.apps.photos"),
        "карты" to listOf("ru.yandex.yandexmaps", "com.google.android.apps.maps", "ru.dublgis.dgismobile"),
        "яндекс карты" to listOf("ru.yandex.yandexmaps"),
        "2гис" to listOf("ru.dublgis.dgismobile"),
        "двагис" to listOf("ru.dublgis.dgismobile"),
        "яндекс навигатор" to listOf("ru.yandex.yandexnavi"),
        "калькулятор" to listOf("com.google.android.calculator", "com.sec.android.app.popupcalculator"),
        "часы" to listOf("com.google.android.deskclock", "com.sec.android.app.clockpackage"),
        "будильник" to listOf("com.google.android.deskclock", "com.sec.android.app.clockpackage"),
        "настройки" to listOf("com.android.settings"),
        "браузер" to listOf("com.opera.browser", "com.android.chrome", "com.opera.gx", "com.yandex.browser", "org.mozilla.firefox"),
        "хром" to listOf("com.android.chrome"),
        "chrome" to listOf("com.android.chrome"),
        "опера" to listOf("com.opera.browser", "com.opera.gx", "com.opera.mini.native"),
        "opera" to listOf("com.opera.browser", "com.opera.gx", "com.opera.mini.native"),
        "opera gx" to listOf("com.opera.gx", "com.opera.browser")
    )

    fun launchApp(appNameQuery: String): String {
        val query = appNameQuery.trim().lowercase()
        val pm = context.packageManager

        // 1. Check known shortcuts
        popularAppShortcuts[query]?.let { packageList ->
            for (pkg in packageList) {
                val launchIntent = pm.getLaunchIntentForPackage(pkg)
                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launchIntent)
                    return "Открываю $appNameQuery"
                }
            }
        }

        // 2. Search the complete launchable-app catalog using labels, packages,
        // known slang aliases, transliteration and small speech-recognition errors.
        try {
            val ranked = AppNameMatcher.rank(
                query,
                getAllInstalledApps().map {
                    AppMatchCandidate(it.name, it.packageName, it.aliases)
                }
            )
            if (AppNameMatcher.isConfident(ranked)) {
                val best = ranked.first().candidate
                val intent = pm.getLaunchIntentForPackage(best.packageName)
                if (intent != null) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    return "Открываю ${best.name} (распознано из «$appNameQuery»)"
                }
            }

            val suggestions = ranked.take(3)
                .filter { it.confidence >= 0.45 }
                .joinToString(", ") { it.candidate.name }
            return if (suggestions.isNotBlank()) {
                "Приложение «$appNameQuery» не найдено достаточно точно. Близкие варианты: $suggestions. Уточните название."
            } else {
                "Приложение «$appNameQuery» не найдено на устройстве."
            }
        } catch (e: Exception) {
            return "Не удалось открыть приложение: ${e.message}"
        }
    }

    @Synchronized
    fun getAllInstalledApps(forceRefresh: Boolean = false): List<AppItem> {
        val now = SystemClock.elapsedRealtime()
        cachedApps?.let { cached ->
            if (!forceRefresh && now - cachedAppsAt < APP_CACHE_TTL_MS) return cached
        }

        val pm = context.packageManager
        val items = mutableListOf<AppItem>()

        try {
            val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            for (app in apps) {
                // Only user-launchable apps
                if (pm.getLaunchIntentForPackage(app.packageName) == null) continue
                val label = pm.getApplicationLabel(app).toString()
                val pkg = app.packageName
                val lowerLabel = label.lowercase()

                val descPair = knownAppDescriptions[pkg]
                    ?: knownAppDescriptions[lowerLabel]
                    ?: deduceCategoryAndDescription(app, label)

                items.add(
                    AppItem(
                        name = label,
                        packageName = pkg,
                        description = descPair.first,
                        category = descPair.second,
                        aliases = popularAppShortcuts
                            .filterValues { pkg in it }
                            .keys
                            .filterNot { it.equals(label, ignoreCase = true) }
                            .sorted()
                    )
                )
            }
        } catch (_: Exception) {}

        return items.sortedBy { it.name.lowercase() }.also {
            cachedApps = it
            cachedAppsAt = now
        }
    }

    private fun deduceCategoryAndDescription(app: ApplicationInfo, label: String): Pair<String, String> {
        val lower = label.lowercase()
        val pkg = app.packageName.lowercase()

        return when {
            pkg.contains("messenger") || pkg.contains("chat") || lower.contains("чат") || lower.contains("сообщения") ->
                Pair("Приложение для обмена сообщениями ($label)", "Мессенджеры")
            pkg.contains("browser") || lower.contains("браузер") ->
                Pair("Интернет-браузер ($label)", "Браузеры")
            pkg.contains("music") || pkg.contains("audio") || lower.contains("музыка") || lower.contains("плеер") ->
                Pair("Аудио / Музыкальный плеер ($label)", "Музыка")
            pkg.contains("video") || pkg.contains("player") || lower.contains("видео") || lower.contains("фильмы") || lower.contains("кино") ->
                Pair("Видеоплеер / Онлайн-кинотеатр ($label)", "Видео")
            pkg.contains("game") || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && app.category == ApplicationInfo.CATEGORY_GAME) ->
                Pair("Мобильная игра ($label)", "Игры")
            pkg.contains("bank") || lower.contains("банк") || lower.contains("инвестиции") || lower.contains("кошелек") ->
                Pair("Финансовое приложение / Банкинг ($label)", "Финансы")
            pkg.contains("shop") || lower.contains("магазин") || lower.contains("маркет") ->
                Pair("Онлайн-магазин / Маркетплейс ($label)", "Покупки")
            pkg.contains("map") || pkg.contains("navi") || lower.contains("карты") || lower.contains("навигатор") ->
                Pair("Карты и навигация ($label)", "Навигация")
            pkg.contains("camera") || lower.contains("камера") ->
                Pair("Камера для фото и видео ($label)", "Фото и видео")
            pkg.contains("photo") || pkg.contains("gallery") || lower.contains("фото") || lower.contains("галерея") ->
                Pair("Просмотр и управление фотографиями ($label)", "Фото и видео")
            pkg.contains("mail") || lower.contains("почта") || lower.contains("mail") ->
                Pair("Электронная почта ($label)", "Почта")
            pkg.contains("drive") || pkg.contains("cloud") || lower.contains("диск") || lower.contains("облако") ->
                Pair("Облачное хранилище и файлы ($label)", "Файлы")
            pkg.contains("file") || lower.contains("файлы") || lower.contains("проводник") ->
                Pair("Управление файлами на устройстве ($label)", "Файлы")
            pkg.contains("food") || pkg.contains("delivery") || lower.contains("еда") || lower.contains("доставка") ->
                Pair("Заказ еды или доставка ($label)", "Доставка")
            pkg.contains("taxi") || lower.contains("такси") ->
                Pair("Заказ поездок и транспорт ($label)", "Транспорт")
            pkg.contains("fitness") || pkg.contains("health") || lower.contains("здоровье") || lower.contains("фитнес") ->
                Pair("Здоровье, активность или тренировки ($label)", "Здоровье")
            pkg.contains("vpn") || lower.contains("vpn") ->
                Pair("VPN и управление защищённым подключением ($label)", "Сеть")
            pkg.contains("office") || pkg.contains("docs") || lower.contains("документ") || lower.contains("офис") ->
                Pair("Документы и офисная работа ($label)", "Работа")
            app.category == ApplicationInfo.CATEGORY_SOCIAL ->
                Pair("Социальное приложение ($label)", "Соцсети")
            app.category == ApplicationInfo.CATEGORY_PRODUCTIVITY ->
                Pair("Приложение для работы и продуктивности ($label)", "Работа")
            app.category == ApplicationInfo.CATEGORY_NEWS ->
                Pair("Новости и информационные материалы ($label)", "Новости")
            else ->
                Pair("Установленное приложение ($label)", "Разное")
        }
    }

    fun getInstalledAppsFormattedList(categoryFilter: String? = null): String {
        val apps = getAllInstalledApps()
        val filtered = if (categoryFilter.isNullOrBlank()) apps else apps.filter { it.category.contains(categoryFilter, ignoreCase = true) }

        val sb = StringBuilder("Найдено приложений: ${filtered.size}\n\n")
        val grouped = filtered.groupBy { it.category }
        for ((cat, list) in grouped) {
            sb.append("[$cat]\n")
            for (app in list) {
                sb.append("• ${app.name} (${app.packageName}): ${app.description}\n")
            }
            sb.append("\n")
        }
        return sb.toString().trim()
    }

    fun getCompactAppsSummary(): String {
        val apps = getAllInstalledApps()
        return apps.take(40).joinToString(", ") { "${it.name} (${it.category})" }
    }

    fun getFullAppsCatalogForPrompt(): String {
        val apps = getAllInstalledApps()
        if (apps.isEmpty()) return "Запускаемые приложения не найдены."
        return buildString {
            append("Всего запускаемых приложений: ${apps.size}\n")
            apps.forEach { app ->
                append("- ${app.name} | пакет: ${app.packageName} | категория: ${app.category}")
                if (app.aliases.isNotEmpty()) append(" | варианты: ${app.aliases.joinToString(", ")}")
                append(" | назначение: ${app.description}\n")
            }
        }.trim()
    }
}
