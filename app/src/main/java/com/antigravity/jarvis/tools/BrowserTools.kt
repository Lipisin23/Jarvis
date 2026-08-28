package com.antigravity.jarvis.tools

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.antigravity.jarvis.service.JarvisAccessibilityService
import java.net.URLEncoder

class BrowserTools(private val context: Context) {

    fun openBrowser(
        queryOrUrl: String? = null,
        browser: String? = null,
        incognito: Boolean = false
    ): String {
        val b = browser?.trim()?.lowercase() ?: ""
        val query = queryOrUrl?.trim() ?: ""

        val isUrl = query.startsWith("http://") || query.startsWith("https://") || query.contains(".ru") || query.contains(".com") || query.contains(".org")
        val finalUrl = if (query.isNotBlank()) {
            if (isUrl) {
                if (!query.startsWith("http://") && !query.startsWith("https://")) "https://$query" else query
            } else {
                "https://www.google.com/search?q=" + URLEncoder.encode(query, "UTF-8")
            }
        } else {
            ""
        }

        return when {
            b.contains("opera") || b.contains("опера") || b.contains("gx") -> {
                openOpera(finalUrl, query, incognito)
            }
            b.contains("chrome") || b.contains("хром") -> {
                openChrome(finalUrl, query, incognito)
            }
            b.contains("яндекс") || b.contains("yandex") -> {
                openYandexBrowser(finalUrl, query, incognito)
            }
            b.contains("firefox") || b.contains("фаерфокс") || b.contains("мозила") -> {
                openFirefox(finalUrl, query, incognito)
            }
            else -> {
                // Check if Opera is installed by default, else Chrome
                if (isPackageInstalled("com.opera.browser") || isPackageInstalled("com.opera.gx")) {
                    openOpera(finalUrl, query, incognito)
                } else if (isPackageInstalled("com.android.chrome")) {
                    openChrome(finalUrl, query, incognito)
                } else {
                    fallbackGeneralBrowser(finalUrl)
                }
            }
        }
    }

    private fun openOpera(url: String, rawQuery: String, incognito: Boolean): String {
        val pm = context.packageManager
        val operaPkg = when {
            isPackageInstalled("com.opera.browser") -> "com.opera.browser"
            isPackageInstalled("com.opera.gx") -> "com.opera.gx"
            isPackageInstalled("com.opera.mini.native") -> "com.opera.mini.native"
            else -> null
        }

        if (operaPkg == null) {
            return openChrome(url, rawQuery, incognito)
        }

        return try {
            val launchIntent = pm.getLaunchIntentForPackage(operaPkg) ?: Intent(Intent.ACTION_MAIN).apply {
                `package` = operaPkg
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)

            // Execute state-verified incognito & search automation
            val service = JarvisAccessibilityService.instance
            if (service != null && (incognito || rawQuery.isNotBlank())) {
                service.openOperaIncognitoAndSearch(if (rawQuery.isNotBlank()) rawQuery else null)
            }

            val modeText = if (incognito) " в режиме инкогнито" else ""
            val queryText = if (rawQuery.isNotBlank()) " по запросу «$rawQuery»" else ""
            "Открываю Opera$modeText$queryText"
        } catch (e: Exception) {
            "Не удалось открыть Opera: ${e.message}"
        }
    }

    private fun openChrome(url: String, rawQuery: String, incognito: Boolean): String {
        val pkg = "com.android.chrome"
        return try {
            val pm = context.packageManager
            val launchIntent = pm.getLaunchIntentForPackage(pkg) ?: Intent(Intent.ACTION_MAIN).apply {
                `package` = pkg
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)

            val service = JarvisAccessibilityService.instance
            if (service != null && (incognito || rawQuery.isNotBlank())) {
                service.openChromeIncognitoAndSearch(if (rawQuery.isNotBlank()) rawQuery else null)
            }

            val modeText = if (incognito) " в режиме инкогнито" else ""
            val queryText = if (rawQuery.isNotBlank()) " по запросу «$rawQuery»" else ""
            "Открываю Chrome$modeText$queryText"
        } catch (_: Exception) {
            fallbackGeneralBrowser(url)
        }
    }

    private fun openYandexBrowser(url: String, rawQuery: String, incognito: Boolean): String {
        val pkg = "com.yandex.browser"
        return try {
            val pm = context.packageManager
            val launchIntent = pm.getLaunchIntentForPackage(pkg) ?: Intent(Intent.ACTION_MAIN).apply {
                `package` = pkg
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)

            val service = JarvisAccessibilityService.instance
            if (service != null && (incognito || rawQuery.isNotBlank())) {
                service.openYandexIncognitoAndSearch(if (rawQuery.isNotBlank()) rawQuery else null)
            }

            val modeText = if (incognito) " в режиме инкогнито" else ""
            "Открываю Яндекс Браузер$modeText"
        } catch (_: Exception) {
            fallbackGeneralBrowser(url)
        }
    }

    private fun openFirefox(url: String, rawQuery: String, incognito: Boolean): String {
        val pkg = "org.mozilla.firefox"
        return try {
            val pm = context.packageManager
            val launchIntent = pm.getLaunchIntentForPackage(pkg) ?: Intent(Intent.ACTION_MAIN).apply {
                `package` = pkg
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (incognito) {
                launchIntent.putExtra("private_browsing_mode", true)
            }
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)

            val modeText = if (incognito) " в приватном режиме" else ""
            "Открываю Firefox$modeText"
        } catch (_: Exception) {
            fallbackGeneralBrowser(url)
        }
    }

    private fun fallbackGeneralBrowser(url: String): String {
        return try {
            val finalUrl = if (url.isNotBlank()) url else "https://www.google.com"
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(finalUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            "Открываю браузер"
        } catch (e: Exception) {
            "Не удалось открыть браузер: ${e.message}"
        }
    }

    private fun isPackageInstalled(packageName: String): Boolean {
        return try {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        } catch (_: Exception) {
            false
        }
    }
}
