package com.antigravity.jarvis.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

data class ScreenUiElement(
    val index: Int,
    val className: String,
    val text: String,
    val contentDescription: String,
    val viewId: String,
    val bounds: Rect,
    val isClickable: Boolean,
    val isEditable: Boolean,
    val isFocused: Boolean,
    val isScrollable: Boolean
)

class JarvisAccessibilityService : AccessibilityService() {

    companion object {
        private const val MAX_SCREEN_ELEMENTS = 120
        private const val MAX_WEB_ELEMENTS = 35
        private val SENSITIVE_PACKAGE_FRAGMENTS = listOf(
            "bank", "banking", "sber", "tinkoff", "tbank", "alfabank", "vtb",
            "raiffeisen", "gazprombank", "wallet", "crypto", "binance", "bybit"
        )

        var instance: JarvisAccessibilityService? = null
            private set

        fun isRunning(): Boolean = instance != null
    }

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)
    private val nodeIndexCache = ConcurrentHashMap<Int, AccessibilityNodeInfo>()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onDestroy() {
        clearNodeCache()
        serviceScope.cancel()
        instance = null
        super.onDestroy()
    }

    private fun clearNodeCache() {
        nodeIndexCache.values.forEach { node ->
            try {
                @Suppress("DEPRECATION")
                node.recycle()
            } catch (_: Exception) {
                // A stale node may already have been reclaimed by the framework.
            }
        }
        nodeIndexCache.clear()
    }

    /**
     * Inspects the active screen window and returns a rich, structured UI tree
     */
    fun inspectScreen(): String {
        clearNodeCache()
        val root = try { rootInActiveWindow } catch (_: Exception) { null }
            ?: return "Экран недоступен или заблокирован."

        val elements = mutableListOf<ScreenUiElement>()
        var currentIndex = 1

        fun traverse(node: AccessibilityNodeInfo, depth: Int = 0) {
            if (depth > 50 || currentIndex > MAX_SCREEN_ELEMENTS) return
            try {
                val text = node.text?.toString()?.trim() ?: ""
                val desc = node.contentDescription?.toString()?.trim() ?: ""
                val viewId = node.viewIdResourceName?.substringAfter(":id/") ?: ""
                val className = node.className?.toString()?.substringAfterLast(".") ?: "View"
                val bounds = Rect()
                node.getBoundsInScreen(bounds)

                val isClickable = node.isClickable || node.parent?.isClickable == true
                val isEditable = node.isEditable
                val isFocused = node.isFocused
                val isScrollable = node.isScrollable

                if (text.isNotBlank() || desc.isNotBlank() || viewId.isNotBlank() || isClickable || isEditable) {
                    val element = ScreenUiElement(
                        index = currentIndex,
                        className = className,
                        text = text,
                        contentDescription = desc,
                        viewId = viewId,
                        bounds = bounds,
                        isClickable = isClickable,
                        isEditable = isEditable,
                        isFocused = isFocused,
                        isScrollable = isScrollable
                    )
                    elements.add(element)
                    @Suppress("DEPRECATION")
                    val cachedNode = AccessibilityNodeInfo.obtain(node)
                    nodeIndexCache[currentIndex] = cachedNode
                    currentIndex++
                }

                for (i in 0 until node.childCount) {
                    if (currentIndex > MAX_SCREEN_ELEMENTS) break
                    val child = node.getChild(i) ?: continue
                    traverse(child, depth + 1)
                }
            } catch (_: Exception) {}
        }

        traverse(root)

        if (elements.isEmpty()) {
            return "Экран пуст или не содержит доступных элементов интерфейса."
        }

        val sb = StringBuilder("=== СОДЕРЖИМОЕ ЭКРАНА (${elements.size} элементов) ===\n")
        for (el in elements) {
            val flags = mutableListOf<String>()
            if (el.isEditable) flags.add("ВВОД_ТЕКСТА")
            if (el.isClickable) flags.add("КЛИКАБЕЛЬНО")
            if (el.isFocused) flags.add("В_ФОКУСЕ")
            if (el.isScrollable) flags.add("ПРОКРУТКА")

            val flagsStr = if (flags.isNotEmpty()) " [${flags.joinToString(", ")}]" else ""
            val idStr = if (el.viewId.isNotBlank()) " (id: ${el.viewId})" else ""
            val textStr = when {
                el.text.isNotBlank() && el.contentDescription.isNotBlank() -> "\"${el.text}\" (описание: ${el.contentDescription})"
                el.text.isNotBlank() -> "\"${el.text}\""
                el.contentDescription.isNotBlank() -> "(описание: \"${el.contentDescription}\")"
                else -> ""
            }

            sb.append("[${el.index}] <${el.className}> $textStr$idStr$flagsStr\n")
        }
        return sb.toString().trim()
    }

    /**
     * Types text into a specific input field using dual SET_TEXT and PASTE mechanics
     */
    fun typeTextIntoField(textToType: String, targetIdentifier: String? = null, index: Int? = null): String {
        val root = try { rootInActiveWindow } catch (_: Exception) { null }
            ?: return "Не удалось получить доступ к окну приложения"

        var targetNode: AccessibilityNodeInfo? = null

        // 1. By Index
        if (index != null && nodeIndexCache.containsKey(index)) {
            targetNode = nodeIndexCache[index]
            if (try { targetNode?.refresh() } catch (_: Exception) { false } != true) {
                targetNode = null
            }
        }

        // An explicit index refers to the last inspected screen. If it is stale, never
        // silently redirect input to another editable field: that could type into chat,
        // search or a sensitive field the user did not select.
        if (index != null && targetNode == null && targetIdentifier.isNullOrBlank()) {
            return "Поле [$index] устарело. Сначала осмотрите экран заново и выберите актуальный элемент."
        }

        // 2. By Identifier
        if (targetNode == null && !targetIdentifier.isNullOrBlank()) {
            val query = targetIdentifier.lowercase().trim()
            fun search(node: AccessibilityNodeInfo, depth: Int = 0) {
                if (targetNode != null || depth > 40) return
                try {
                    val text = node.text?.toString()?.lowercase() ?: ""
                    val desc = node.contentDescription?.toString()?.lowercase() ?: ""
                    val id = node.viewIdResourceName?.lowercase() ?: ""
                    val isEdit = node.isEditable || node.className?.contains("EditText", ignoreCase = true) == true

                    if (isEdit && (text.contains(query) || desc.contains(query) || id.contains(query))) {
                        targetNode = node
                        return
                    }

                    for (i in 0 until node.childCount) {
                        val child = node.getChild(i) ?: continue
                        search(child, depth + 1)
                    }
                } catch (_: Exception) {}
            }
            search(root)
        }

        // 3. Fallback: find focused input or editable field
        if (targetNode == null) {
            targetNode = try { root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) } catch (_: Exception) { null }
        }

        if (targetNode == null) {
            val editables = mutableListOf<Pair<AccessibilityNodeInfo, Rect>>()
            fun findAllEditable(node: AccessibilityNodeInfo, depth: Int = 0) {
                if (depth > 40) return
                try {
                    if (node.isEditable || node.className?.contains("EditText", ignoreCase = true) == true) {
                        val r = Rect()
                        node.getBoundsInScreen(r)
                        editables.add(Pair(node, r))
                    }
                    for (i in 0 until node.childCount) {
                        val child = node.getChild(i) ?: continue
                        findAllEditable(child, depth + 1)
                    }
                } catch (_: Exception) {}
            }
            findAllEditable(root)

            if (editables.isNotEmpty()) {
                targetNode = editables.first().first
            }
        }

        val node = targetNode

        // Protect only the field that will actually receive the text. A login screen may
        // contain both a normal username/search field and a password field; blocking the
        // whole screen made harmless literal input fail for no reason.
        if (node?.isPassword == true) {
            return "Автоматический ввод в парольное или секретное поле запрещён."
        }

        if (node != null) {
            try {
                node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                node.performAction(AccessibilityNodeInfo.ACTION_CLICK)

                val arguments = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, textToType)
                }
                var success = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)

                if (!success) {
                    val clipboard = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager
                    val previousClip = clipboard?.primaryClip
                    try {
                        val clip = ClipData.newPlainText("Jarvis Text", textToType)
                        clipboard?.setPrimaryClip(clip)
                        success = node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
                    } finally {
                        if (clipboard != null && previousClip != null) {
                            try { clipboard.setPrimaryClip(previousClip) } catch (_: Exception) {}
                        }
                    }
                }

                if (success) {
                    return "Текст «$textToType» успешно введен в поле"
                }
            } catch (_: Exception) {}
        }

        return "Не удалось подтвердить ввод текста: поле устарело или не поддерживает безопасный ввод. Осмотрите экран заново."
    }

    private fun performRelativeTap(refX: Float, refY: Float, refWidth: Float = 1080f, refHeight: Float = 2400f): Boolean {
        val metrics = resources.displayMetrics
        val screenW = metrics.widthPixels.toFloat()
        val screenH = metrics.heightPixels.toFloat()
        val actualX = (refX / refWidth) * screenW
        val actualY = (refY / refHeight) * screenH
        return performTapAt(actualX, actualY)
    }

    /**
     * Types text and sends it in chat
     */
    fun typeAndSendInChat(messageText: String, onFinished: (() -> Unit)? = null) {
        typeTextIntoField(messageText)

        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            var sent = clickSendButton()
            if (!sent) {
                val (w, h) = getScreenDimensions()
                performTapAt(w * 0.93f, h * 0.94f)
            }
            onFinished?.invoke()
        }, 400)
    }

    fun clickSendButton(): Boolean {
        return findAndClickAny("отправить", "send", "send_button", "btn_send")
    }

    /**
     * Finds any matching element from candidates and clicks it
     */
    fun findAndClickAny(vararg candidates: String): Boolean {
        val root = try { rootInActiveWindow } catch (_: Exception) { null } ?: return false

        var targetNode: AccessibilityNodeInfo? = null

        fun search(node: AccessibilityNodeInfo, depth: Int = 0) {
            if (targetNode != null || depth > 40) return
            try {
                val desc = node.contentDescription?.toString()?.lowercase() ?: ""
                val text = node.text?.toString()?.lowercase() ?: ""
                val id = node.viewIdResourceName?.lowercase() ?: ""

                for (cand in candidates) {
                    val c = cand.lowercase().trim()
                    if (text == c || desc == c || id.endsWith(c) || text.contains(c) || desc.contains(c) || id.contains(c)) {
                        targetNode = node
                        return
                    }
                }

                for (i in 0 until node.childCount) {
                    val child = node.getChild(i) ?: continue
                    search(child, depth + 1)
                }
            } catch (_: Exception) {}
        }

        search(root)

        val target = targetNode ?: return false

        var actionClicked = false
        var curr: AccessibilityNodeInfo? = target
        while (curr != null) {
            val parentNode = curr
            if (parentNode.isClickable) {
                actionClicked = parentNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (actionClicked) break
            }
            curr = parentNode.parent
        }

        if (!actionClicked) {
            val bounds = Rect()
            target.getBoundsInScreen(bounds)
            if (bounds.width() > 0 && bounds.height() > 0) {
                return performTapAt(bounds.centerX().toFloat(), bounds.centerY().toFloat())
            }
        }

        return actionClicked
    }

    /**
     * State-Verified Incognito & New Tab Automation for Opera Browser
     */
    fun openOperaIncognitoAndSearch(searchQuery: String?) {
        serviceScope.launch {
            try {
                // Step 0: Dismiss potential lock popups
                findAndClickAny("lock_dialog_yes", "lock_dialog_no", "com.hoffnung:id/lock_dialog_yes")
                delay(300)

                // Step 1: Open Tab Gallery
                var tabsClicked = false
                for (i in 0 until 8) {
                    tabsClicked = findAndClickAny(
                        "com.opera.browser:id/bottom_navigation_bar_tab_count_button",
                        "bottom_navigation_bar_tab_count_button",
                        "tab_menu_tab_count_button",
                        "tabs",
                        "вкладки"
                    )
                    if (tabsClicked) break
                    delay(250)
                }
                if (!tabsClicked) {
                    performRelativeTap(756f, 2202f) // Bottom tab count button
                }

                delay(600) // Wait for tab gallery to open

                // Step 2: Click Incognito tab mode ("Приватные")
                var privateClicked = false
                for (i in 0 until 8) {
                    privateClicked = findAndClickAny(
                        "com.opera.browser:id/tab_gallery_mode_incognito",
                        "tab_gallery_mode_incognito",
                        "приватные",
                        "приватный",
                        "private",
                        "инкогнито"
                    )
                    if (privateClicked) break
                    delay(200)
                }
                if (!privateClicked) {
                    performRelativeTap(421f, 192f) // Top header tab_gallery_mode_incognito
                }

                delay(500) // Wait for incognito mode gallery

                // Step 3: Click Add Tab button
                var newTabClicked = false
                for (i in 0 until 8) {
                    newTabClicked = findAndClickAny(
                        "com.opera.browser:id/tab_menu_add_tab",
                        "tab_menu_add_tab",
                        "добавить вкладку",
                        "новая вкладка",
                        "new_tab_button",
                        "+"
                    )
                    if (newTabClicked) break
                    delay(200)
                }
                if (!newTabClicked) {
                    performRelativeTap(540f, 2184f) // FAB add tab button
                }

                // Step 4: If search query provided, focus omnibar and type
                if (!searchQuery.isNullOrBlank()) {
                    delay(800)
                    val omnibarClicked = findAndClickAny(
                        "com.opera.browser:id/omnibar",
                        "omnibar",
                        "com.opera.browser:id/hint_text",
                        "hint_text",
                        "url_field",
                        "search_box",
                        "поиск или ввод адреса"
                    )
                    if (!omnibarClicked) {
                        performRelativeTap(540f, 216f) // Omnibar search field
                    }

                    delay(400)
                    typeTextIntoField(searchQuery)
                    delay(500)
                    val searchClicked = findAndClickAny(
                        "com.opera.browser:id/suggestion",
                        "com.opera.browser:id/title",
                        "яндекс",
                        "google",
                        "search_button",
                        "поиск",
                        "search",
                        "перейти"
                    )
                    if (!searchClicked) {
                        performRelativeTap(950f, 2350f) // IME Enter / Search keyboard button
                    }
                }
            } catch (_: Throwable) {}
        }
    }

    /**
     * State-Verified Incognito & New Tab Automation for Google Chrome
     */
    fun openChromeIncognitoAndSearch(searchQuery: String?) {
        serviceScope.launch {
            try {
                // Step 1: Wait for Chrome & Click 3-dots menu button
                var menuClicked = false
                for (i in 0 until 10) {
                    menuClicked = findAndClickAny(
                        "com.android.chrome:id/menu_button",
                        "menu_button",
                        "другие параметры",
                        "more options",
                        "настройка и управление google chrome"
                    )
                    if (menuClicked) break
                    delay(300)
                }

                if (!menuClicked) {
                    performRelativeTap(1008f, 192f) // Chrome 3-dots menu button
                }

                delay(600) // Wait for popup menu

                // Step 2: Click "Новая вкладка инкогнито"
                var incognitoClicked = false
                for (i in 0 until 8) {
                    incognitoClicked = findAndClickAny(
                        "com.android.chrome:id/new_incognito_tab_menu_id",
                        "new_incognito_tab_menu_id",
                        "новая вкладка инкогнито",
                        "new incognito tab"
                    )
                    if (incognitoClicked) break
                    delay(200)
                }
                if (!incognitoClicked) {
                    performRelativeTap(675f, 534f) // New Incognito Tab menu entry
                }

                // Step 3: If search query provided, focus url_bar and type
                if (!searchQuery.isNullOrBlank()) {
                    delay(800)
                    val urlClicked = findAndClickAny(
                        "com.android.chrome:id/url_bar",
                        "url_bar",
                        "search_box",
                        "поиск или ввод веб-адреса"
                    )
                    if (!urlClicked) {
                        performRelativeTap(516f, 192f) // Chrome Incognito URL bar
                    }

                    delay(400)
                    typeTextIntoField(searchQuery)
                    delay(400)
                    val searchClicked = findAndClickAny("перейти", "search", "go")
                    if (!searchClicked) {
                        performRelativeTap(950f, 2350f) // IME Enter
                    }
                }
            } catch (_: Throwable) {}
        }
    }

    /**
     * State-Verified Incognito & New Tab Automation for Yandex Browser
     */
    fun openYandexIncognitoAndSearch(searchQuery: String?) {
        serviceScope.launch {
            try {
                delay(700)
                findAndClickAny("вкладки", "tabs", "меню", "menu")
                delay(400)
                findAndClickAny("инкогнито", "режим инкогнито", "incognito")
                delay(400)
                findAndClickAny("новая вкладка", "new tab", "+")
                if (!searchQuery.isNullOrBlank()) {
                    delay(600)
                    typeTextIntoField(searchQuery)
                }
            } catch (_: Throwable) {}
        }
    }

    /**
     * Extracts readable search results, website links, headlines and interactive buttons from browser / webview
     */
    fun getVisibleWebResults(): String {
        val root = try { rootInActiveWindow } catch (_: Exception) { null }
            ?: return "Браузер или экран недоступен."

        clearNodeCache()
        val webResults = mutableListOf<String>()
        val seenTexts = mutableSetOf<String>()
        var currentIndex = 1

        fun traverse(node: AccessibilityNodeInfo, depth: Int = 0) {
            if (depth > 50 || currentIndex > MAX_WEB_ELEMENTS) return
            try {
                val text = node.text?.toString()?.trim() ?: ""
                val desc = node.contentDescription?.toString()?.trim() ?: ""
                val isClickable = node.isClickable || node.parent?.isClickable == true

                val displayLabel = if (text.isNotBlank()) text else desc
                val cleanLabel = displayLabel.replace("\n", " ").trim()

                if (cleanLabel.length >= 2 && !seenTexts.contains(cleanLabel.lowercase())) {
                    val isSystemClutter = cleanLabel.matches(Regex("^[0-9:.]+$")) ||
                            cleanLabel.contains("battery", ignoreCase = true) ||
                            cleanLabel.contains("wifi", ignoreCase = true) ||
                            cleanLabel.contains("volte", ignoreCase = true)

                    if (!isSystemClutter) {
                        seenTexts.add(cleanLabel.lowercase())
                        @Suppress("DEPRECATION")
                        val cachedNode = AccessibilityNodeInfo.obtain(node)
                        nodeIndexCache[currentIndex] = cachedNode
                        val clickTag = if (isClickable) " [КЛИКАБЕЛЬНО / ССЫЛКА]" else ""
                        webResults.add("[$currentIndex] $cleanLabel$clickTag")
                        currentIndex++
                    }
                }

                for (i in 0 until node.childCount) {
                    if (currentIndex > MAX_WEB_ELEMENTS) break
                    val child = node.getChild(i) ?: continue
                    traverse(child, depth + 1)
                }
            } catch (_: Exception) {}
        }

        traverse(root)

        if (webResults.isEmpty()) {
            return "На текущей веб-странице нет видимого текста или ссылок. Попробуйте прокрутить страницу вниз."
        }

        return "=== ВИДИМЫЕ САЙТЫ И ССЫЛКИ НА ЭКРАНЕ ===\n" + webResults.joinToString("\n")
    }

    /**
     * Clicks on an element by index, ordinal ("первый", "второй"), text, content description, or view ID
     */
    fun clickElement(target: String, index: Int? = null): String {
        val root = try { rootInActiveWindow } catch (_: Exception) { null } ?: return "Экран недоступен"

        if (index == null && target.isBlank()) {
            return "Не указано, какой элемент нужно нажать. Сначала осмотрите экран."
        }

        var targetNode: AccessibilityNodeInfo? = null

        // 1. Check explicit index parameter
        if (index != null && nodeIndexCache.containsKey(index)) {
            targetNode = nodeIndexCache[index]
            if (try { targetNode?.refresh() } catch (_: Exception) { false } != true) {
                targetNode = null
            }
        }

        // 2. Parse ordinal Russian numbers or digits from string target
        if (targetNode == null) {
            val lower = target.trim().lowercase()
            val resolvedIndex = when {
                lower.contains("перв") || lower == "1" || lower.startsWith("1 ") -> 1
                lower.contains("втор") || lower == "2" || lower.startsWith("2 ") -> 2
                lower.contains("трет") || lower == "3" || lower.startsWith("3 ") -> 3
                lower.contains("четверт") || lower == "4" || lower.startsWith("4 ") -> 4
                lower.contains("пят") || lower == "5" || lower.startsWith("5 ") -> 5
                lower.contains("шест") || lower == "6" || lower.startsWith("6 ") -> 6
                lower.contains("седьм") || lower == "7" || lower.startsWith("7 ") -> 7
                lower.contains("восьм") || lower == "8" || lower.startsWith("8 ") -> 8
                lower.contains("девят") || lower == "9" || lower.startsWith("9 ") -> 9
                lower.contains("десят") || lower == "10" || lower.startsWith("10 ") -> 10
                else -> lower.toIntOrNull()
            }

            if (resolvedIndex != null && nodeIndexCache.containsKey(resolvedIndex)) {
                targetNode = nodeIndexCache[resolvedIndex]
                if (try { targetNode?.refresh() } catch (_: Exception) { false } != true) {
                    targetNode = null
                }
            }
        }

        // 3. Search tree by text / description substring
        if (targetNode == null) {
            val query = target.trim().lowercase()
            fun search(node: AccessibilityNodeInfo, depth: Int = 0) {
                if (targetNode != null || depth > 50) return
                try {
                    val text = node.text?.toString()?.lowercase() ?: ""
                    val desc = node.contentDescription?.toString()?.lowercase() ?: ""
                    val id = node.viewIdResourceName?.lowercase() ?: ""

                    val textMatches = text.isNotBlank() &&
                            (text == query || text.contains(query) || query.contains(text.take(15)))
                    val descriptionMatches = desc.isNotBlank() && (desc == query || desc.contains(query))
                    val idMatches = id.isNotBlank() && (id.endsWith(query) || id.contains(query))
                    if (query.isNotBlank() && (textMatches || descriptionMatches || idMatches)) {
                        targetNode = node
                        return
                    }

                    for (i in 0 until node.childCount) {
                        val child = node.getChild(i) ?: continue
                        search(child, depth + 1)
                    }
                } catch (_: Exception) {}
            }
            search(root)
        }

        val node = targetNode ?: return "Элемент «$target» не найден на экране. Попробуйте сначала вызвать inspect_screen или get_web_search_results."

        var curr: AccessibilityNodeInfo? = node
        var actionClicked = false
        while (curr != null) {
            val parentNode = curr
            if (parentNode.isClickable) {
                actionClicked = parentNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (actionClicked) break
            }
            curr = parentNode.parent
        }

        if (actionClicked) {
            return "Команда нажатия принята для элемента «$target»"
        }

        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        if (bounds.width() > 0 && bounds.height() > 0) {
            val centerX = bounds.centerX().toFloat()
            val centerY = bounds.centerY().toFloat()
            val tapped = performTapAt(centerX, centerY)
            if (tapped) {
                return "Резервное координатное нажатие отправлено для элемента «$target» ($centerX, $centerY)"
            }
        }

        return "Не удалось отправить нажатие на «$target»"
    }

    /**
     * Finds and clicks a contact in Telegram search results, skipping the search input bar itself
     */
    fun findAndClickTelegramContact(contactName: String): Boolean {
        val root = try { rootInActiveWindow } catch (_: Exception) { null } ?: return false
        val query = contactName.trim().lowercase()

        var contactNode: AccessibilityNodeInfo? = null

        fun search(node: AccessibilityNodeInfo, depth: Int = 0) {
            if (contactNode != null || depth > 40) return
            try {
                val isEdit = node.isEditable || node.className?.contains("EditText", ignoreCase = true) == true
                val text = node.text?.toString()?.lowercase() ?: ""
                val desc = node.contentDescription?.toString()?.lowercase() ?: ""

                if (!isEdit && (text.contains(query) || desc.contains(query))) {
                    contactNode = node
                    return
                }

                for (i in 0 until node.childCount) {
                    val child = node.getChild(i) ?: continue
                    search(child, depth + 1)
                }
            } catch (_: Exception) {}
        }

        search(root)

        val target = contactNode ?: return false

        var curr: AccessibilityNodeInfo? = target
        while (curr != null) {
            val parentNode = curr
            if (parentNode.isClickable) {
                parentNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                break
            }
            curr = parentNode.parent
        }

        val bounds = Rect()
        target.getBoundsInScreen(bounds)
        if (bounds.width() > 0 && bounds.height() > 0) {
            performTapAt(bounds.centerX().toFloat(), bounds.centerY().toFloat())
        }

        return true
    }

    /**
     * Scrolls the screen in a specified direction
     */
    fun scrollScreen(direction: String): String {
        val root = try { rootInActiveWindow } catch (_: Exception) { null } ?: return "Экран недоступен"
        val dir = direction.lowercase().trim()

        val isForward = dir == "down" || dir == "вниз" || dir == "right" || dir == "вправо"
        val action = if (isForward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD

        var scrolled = false
        fun findScrollable(node: AccessibilityNodeInfo, depth: Int = 0) {
            if (scrolled || depth > 40) return
            try {
                if (node.isScrollable) {
                    scrolled = node.performAction(action)
                    if (scrolled) return
                }
                for (i in 0 until node.childCount) {
                    val child = node.getChild(i) ?: continue
                    findScrollable(child, depth + 1)
                }
            } catch (_: Exception) {}
        }
        findScrollable(root)

        if (!scrolled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val (w, h) = getScreenDimensions()
            val startX: Float
            val startY: Float
            val endX: Float
            val endY: Float

            if (isForward) {
                startX = w / 2f
                startY = h * 0.75f
                endX = w / 2f
                endY = h * 0.25f
            } else {
                startX = w / 2f
                startY = h * 0.25f
                endX = w / 2f
                endY = h * 0.75f
            }

            val path = Path().apply {
                moveTo(startX, startY)
                lineTo(endX, endY)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0, 300)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            scrolled = dispatchGesture(gesture, null, null)
        }

        return if (scrolled) "Экран прокручен $dir" else "Не удалось прокрутить экран"
    }

    fun performTapAt(x: Float, y: Float, onComplete: (() -> Unit)? = null): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val path = Path().apply {
                moveTo(x, y)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0, 120)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            return dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    onComplete?.invoke()
                }
            }, null)
        }
        return false
    }

    fun getAutomationBlockReason(actionType: String): String? {
        val root = try { rootInActiveWindow } catch (_: Exception) { null } ?: return null
        val packageName = root.packageName?.toString().orEmpty().lowercase()
        val isTextInput = actionType.lowercase() in setOf("type", "input", "write", "text")
        if (!isTextInput && SENSITIVE_PACKAGE_FRAGMENTS.any(packageName::contains)) {
            return "Автоматизация финансовых приложений заблокирована из соображений безопасности."
        }
        return null
    }

    private fun getScreenDimensions(): Pair<Float, Float> {
        val wm = getSystemService(WINDOW_SERVICE) as? WindowManager
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm?.defaultDisplay?.getMetrics(metrics)
        val w = if (metrics.widthPixels > 0) metrics.widthPixels.toFloat() else 1080f
        val h = if (metrics.heightPixels > 0) metrics.heightPixels.toFloat() else 2400f
        return Pair(w, h)
    }

    fun performGlobalBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun performGlobalHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
    fun performGlobalRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)
    fun performGlobalNotifications(): Boolean = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
    fun performGlobalQuickSettings(): Boolean = performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)

    fun performGlobalLock(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        } else false
    }

    fun performGlobalScreenshot(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
        } else false
    }

    fun performLongPressAt(x: Float, y: Float, durationMs: Long = 1000L): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val path = Path().apply {
                moveTo(x, y)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0, durationMs)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            return dispatchGesture(gesture, null, null)
        }
        return false
    }

    fun longPressElement(target: String, index: Int? = null, durationMs: Long = 1000L): String {
        try { rootInActiveWindow } catch (_: Exception) { null } ?: return "Экран недоступен"
        var targetNode: AccessibilityNodeInfo? = null
        if (index != null && nodeIndexCache.containsKey(index)) {
            targetNode = nodeIndexCache[index]
            if (try { targetNode?.refresh() } catch (_: Exception) { false } != true) {
                targetNode = null
            }
        }
        if (targetNode == null) {
            val parsedIndex = target.toIntOrNull()
            if (parsedIndex != null && nodeIndexCache.containsKey(parsedIndex)) {
                targetNode = nodeIndexCache[parsedIndex]
                if (try { targetNode?.refresh() } catch (_: Exception) { false } != true) {
                    targetNode = null
                }
            }
        }
        val node = targetNode
        if (node != null) {
            val performed = node.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)
            if (performed) return "Выполнено долгое нажатие на «$target»"

            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            if (bounds.width() > 0 && bounds.height() > 0) {
                val cx = bounds.centerX().toFloat()
                val cy = bounds.centerY().toFloat()
                val pressed = performLongPressAt(cx, cy, durationMs)
                if (pressed) return "Выполнено долгое нажатие на «$target» ($cx, $cy)"
            }
        }
        return "Не удалось выполнить долгое нажатие на «$target». Осмотрите экран заново."
    }

    /**
     * Executes an autonomous mobile agent action with pre/post state verification reflection loop (AppAgent + AutoDroid + Mobile-Agent v2 style)
     */
    suspend fun executeAgentAction(
        actionType: String,
        targetIndex: Int? = null,
        targetText: String? = null,
        inputValue: String? = null,
        direction: String? = null,
        coordinateX: Float? = null,
        coordinateY: Float? = null
    ): String = kotlinx.coroutines.withContext(Dispatchers.Main) {
        val rootBefore = try { rootInActiveWindow } catch (_: Exception) { null }
        val packageBefore = rootBefore?.packageName?.toString() ?: "unknown"
        val signatureBefore = captureScreenSignature()

        val actionLower = actionType.lowercase().trim()
        getAutomationBlockReason(actionLower)?.let { reason ->
            return@withContext com.antigravity.jarvis.tools.AgentRecoveryGuard.tagged(
                com.antigravity.jarvis.tools.AgentActionStatus.BLOCKED,
                reason
            )
        }
        val executionDetails = when (actionLower) {
            "click", "tap", "press" -> {
                if (coordinateX != null && coordinateY != null) {
                    if (performTapAt(coordinateX, coordinateY)) {
                        "Координатное нажатие отправлено ($coordinateX, $coordinateY)"
                    } else {
                        "Не удалось отправить координатное нажатие ($coordinateX, $coordinateY)"
                    }
                } else {
                    val target = if (targetIndex != null) targetIndex.toString() else (targetText ?: "")
                    clickElement(target, targetIndex)
                }
            }
            "long_press", "press_and_hold" -> {
                val target = if (targetIndex != null) targetIndex.toString() else (targetText ?: "")
                longPressElement(target, targetIndex)
            }
            "type", "input", "write", "text" -> {
                val textToType = inputValue ?: targetText ?: ""
                typeTextIntoField(textToType, targetText, targetIndex)
            }
            "scroll", "swipe" -> {
                val dir = direction ?: targetText ?: "down"
                scrollScreen(dir)
            }
            "wait", "sleep" -> {
                val sec = (inputValue?.toIntOrNull() ?: targetIndex ?: 2).coerceIn(1, 10)
                delay(sec * 1000L)
                "Ожидание $sec сек завершено"
            }
            "clear_text", "clear" -> {
                typeTextIntoField("", targetText, targetIndex)
            }
            "press_key", "key" -> {
                val key = inputValue ?: targetText ?: "back"
                when (key.lowercase().trim()) {
                    "back", "назад" -> if (performGlobalBack()) "Нажата кнопка «Назад»" else "Не удалось нажать «Назад»"
                    "home", "домой" -> if (performGlobalHome()) "Переход на домашний экран" else "Не удалось открыть домашний экран"
                    "recents", "недавние", "меню" -> if (performGlobalRecents()) "Открыт список недавних приложений" else "Не удалось открыть недавние приложения"
                    "notifications", "уведомления" -> if (performGlobalNotifications()) "Открыта панель уведомлений" else "Не удалось открыть уведомления"
                    "quick_settings" -> if (performGlobalQuickSettings()) "Открыты быстрые настройки" else "Не удалось открыть настройки"
                    "lock" -> if (performGlobalLock()) "Экран заблокирован" else "Не удалось заблокировать экран"
                    "screenshot" -> if (performGlobalScreenshot()) "Скриншот сделан" else "Не удалось сделать скриншот"
                    else -> if (performGlobalBack()) "Нажата кнопка «Назад» ($key)" else "Клавиша не поддерживается: $key"
                }
            }
            "back" -> {
                if (performGlobalBack()) "Нажата кнопка «Назад»" else "Не удалось нажать «Назад»"
            }
            "home" -> {
                if (performGlobalHome()) "Переход на домашний экран" else "Не удалось открыть домашний экран"
            }
            "recents" -> {
                if (performGlobalRecents()) "Открыт список недавних приложений" else "Не удалось открыть недавние приложения"
            }
            "notifications" -> {
                if (performGlobalNotifications()) "Открыта панель уведомлений" else "Не удалось открыть уведомления"
            }
            else -> "Неизвестное действие агента: $actionType"
        }

        // Reflection phase: wait until the UI transition settles instead of assuming success.
        val signatureAfter = awaitStableScreenSignature(signatureBefore)

        // Capture updated screen state
        val updatedScreen = inspectScreen()
        val rootAfter = try { rootInActiveWindow } catch (_: Exception) { null }
        val packageAfter = rootAfter?.packageName?.toString() ?: "unknown"

        val failureText = executionDetails.lowercase()
        val executionBlocked = failureText.contains("запрещ") || failureText.contains("заблокирован")
        val executionFailed = listOf(
            "не удалось", "не найден", "недоступ", "неизвестное действие", "устарело"
        ).any(failureText::contains)
        val stateChanged = signatureBefore != signatureAfter || packageBefore != packageAfter
        val status = when {
            executionBlocked -> com.antigravity.jarvis.tools.AgentActionStatus.BLOCKED
            executionFailed -> com.antigravity.jarvis.tools.AgentActionStatus.FAILED
            actionLower in setOf("wait", "sleep") -> com.antigravity.jarvis.tools.AgentActionStatus.SUCCESS
            stateChanged -> com.antigravity.jarvis.tools.AgentActionStatus.SUCCESS
            else -> com.antigravity.jarvis.tools.AgentActionStatus.NO_CHANGE
        }

        val packageChangeNotice = if (packageBefore != packageAfter && packageAfter != "unknown") {
            "\n[Смена приложения: $packageBefore -> $packageAfter]"
        } else ""

        val reflection = when (status) {
            com.antigravity.jarvis.tools.AgentActionStatus.SUCCESS -> "Изменение интерфейса подтверждено."
            com.antigravity.jarvis.tools.AgentActionStatus.NO_CHANGE ->
                "Интерфейс не изменился. Не повторяйте действие вслепую; осмотрите экран и смените стратегию."
            else -> "Действие не подтверждено. Осмотрите экран перед следующим шагом."
        }
        return@withContext com.antigravity.jarvis.tools.AgentRecoveryGuard.tagged(
            status,
            "ДЕЙСТВИЕ: $executionDetails$packageChangeNotice\nРЕФЛЕКСИЯ: $reflection\n\n" +
                    "ТЕКУЩИЙ ЭКРАН ПОСЛЕ ДЕЙСТВИЯ:\n$updatedScreen"
        )
    }

    fun verifyScreen(expectedText: String, absentText: String? = null): String {
        val screen = inspectScreen()
        val normalized = screen.lowercase()
        val expected = expectedText.trim().lowercase()
        val absent = absentText?.trim()?.lowercase().orEmpty()
        val expectedFound = expected.isNotBlank() && normalized.contains(expected)
        val absentSatisfied = absent.isBlank() || !normalized.contains(absent)
        val success = expectedFound && absentSatisfied
        val status = if (success) {
            com.antigravity.jarvis.tools.AgentActionStatus.SUCCESS
        } else {
            com.antigravity.jarvis.tools.AgentActionStatus.FAILED
        }
        val details = if (success) {
            "Проверка успешна: на экране найдено «$expectedText»" +
                    if (absent.isNotBlank()) ", а «$absentText» отсутствует." else "."
        } else {
            "Проверка не пройдена: ожидаемый результат не подтверждён.\nТЕКУЩИЙ ЭКРАН:\n$screen"
        }
        return com.antigravity.jarvis.tools.AgentRecoveryGuard.tagged(status, details)
    }

    private fun captureScreenSignature(): String {
        val root = try { rootInActiveWindow } catch (_: Exception) { null } ?: return "NO_ROOT"
        val snapshot = StringBuilder(root.packageName?.toString().orEmpty())
        var count = 0

        fun traverse(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 35 || count >= 90) return
            try {
                val bounds = Rect()
                node.getBoundsInScreen(bounds)
                snapshot.append('|')
                    .append(node.className?.toString().orEmpty().substringAfterLast('.'))
                    .append(':').append(node.viewIdResourceName.orEmpty())
                    .append(':').append(node.text?.toString().orEmpty().take(80))
                    .append(':').append(node.contentDescription?.toString().orEmpty().take(80))
                    .append(':').append(node.isChecked)
                    .append(':').append(node.isSelected)
                    .append(':').append(node.isFocused)
                    .append(':').append(bounds.flattenToString())
                count++
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { traverse(it, depth + 1) }
                }
            } catch (_: Exception) {}
        }

        traverse(root, 0)
        return snapshot.toString().hashCode().toString()
    }

    private suspend fun awaitStableScreenSignature(before: String): String {
        val startedAt = SystemClock.elapsedRealtime()
        var previous = before
        var current = before
        var stableSamples = 0

        while (SystemClock.elapsedRealtime() - startedAt < 2_200L) {
            delay(250L)
            current = captureScreenSignature()
            stableSamples = if (current == previous) stableSamples + 1 else 0
            previous = current
            val elapsed = SystemClock.elapsedRealtime() - startedAt
            if (elapsed >= 750L && stableSamples >= 2) break
        }
        return current
    }
}
