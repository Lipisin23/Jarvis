package com.antigravity.jarvis.tools

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

class ContactAndCallTools(private val context: Context) {

    fun makePhoneCall(target: String): String {
        val query = cleanTarget(target)
        if (query.isEmpty()) return "Укажите имя контакта или номер телефона для звонка."

        // Check if query is directly a phone number
        val isDirectNumber = query.all { it.isDigit() || it == '+' || it == ' ' || it == '-' || it == '(' || it == ')' }
        var phoneNumber = if (isDirectNumber) query.filter { it.isDigit() || it == '+' } else ""
        var contactName = query

        // If not a number, search in Android contacts
        if (phoneNumber.isEmpty()) {
            if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                return "Для звонков по именам контактов требуется доступ к телефонной книге. Перейдите во вкладку «Доступы» и нажмите «Разрешить контакты и звонки»."
            }

            val found = findContactByName(query)
            if (found != null) {
                phoneNumber = found.second
                contactName = found.first
            } else {
                return "Контакт «$query» не найден в телефонной книге. Назовите номер цифрами или проверьте имя в контактах."
            }
        }

        return try {
            val callIntent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$phoneNumber")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                context.startActivity(callIntent)
                "Звоню контакту $contactName ($phoneNumber)..."
            } else {
                // Fallback to DIAL intent without requiring instant CALL_PHONE permission
                val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phoneNumber")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(dialIntent)
                "Набираю номер $contactName: $phoneNumber"
            }
        } catch (e: Exception) {
            "Не удалось совершить звонок: ${e.message}"
        }
    }

    private fun cleanTarget(raw: String): String {
        var clean = raw.trim().trim('"', '\'', '«', '»')
        val prefixes = listOf("позвони ", "позвонить ", "набери ", "набрать ", "вызови ", "вызвать ")
        for (p in prefixes) {
            if (clean.lowercase().startsWith(p)) {
                clean = clean.substring(p.length).trim()
            }
        }
        return clean
    }

    fun searchContacts(query: String): String {
        val q = cleanTarget(query).lowercase()
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return "Для поиска контактов требуется доступ к телефонной книге. Перейдите во вкладку «Доступы» и нажмите «Разрешить контакты и звонки»."
        }

        val allContacts = loadAllContacts()
        if (allContacts.isEmpty()) {
            return "В телефонной книге нет сохраненных контактов."
        }

        val matched = allContacts.filter { (name, number) ->
            matchesQuery(name, q) || number.contains(q)
        }

        return if (matched.isNotEmpty()) {
            "Найдено в контактах (${matched.size}):\n" + matched.take(10).joinToString("\n") { "• ${it.first}: ${it.second}" }
        } else {
            "Контакты по запросу «$query» не найдены."
        }
    }

    private fun findContactByName(nameQuery: String): Pair<String, String>? {
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return null
        }

        val q = cleanTarget(nameQuery).lowercase()
        val allContacts = loadAllContacts()
        if (allContacts.isEmpty()) return null

        // 1. Exact match
        allContacts.firstOrNull { it.first.trim().lowercase() == q }?.let { return it }

        // 2. Word match / startsWith
        allContacts.firstOrNull { contact ->
            val nameLower = contact.first.lowercase()
            val words = nameLower.split(" ", "-", "_").filter { it.isNotBlank() }
            words.any { it == q }
        }?.let { return it }

        // 3. Smart Russian stemming / declension match
        val queryStem = getRussianStem(q)
        if (queryStem.length >= 3) {
            allContacts.firstOrNull { contact ->
                val nameLower = contact.first.lowercase()
                val words = nameLower.split(" ", "-", "_").filter { it.isNotBlank() }
                words.any { getRussianStem(it) == queryStem }
            }?.let { return it }
        }

        // 4. Substring match
        allContacts.firstOrNull { it.first.lowercase().contains(q) }?.let { return it }

        // 5. Query stem in name
        if (queryStem.length >= 3) {
            allContacts.firstOrNull { it.first.lowercase().contains(queryStem) }?.let { return it }
        }

        return null
    }

    private fun matchesQuery(name: String, query: String): Boolean {
        val nameLower = name.lowercase()
        if (nameLower.contains(query)) return true
        val qStem = getRussianStem(query)
        if (qStem.length >= 3 && nameLower.contains(qStem)) return true
        return false
    }

    private fun getRussianStem(word: String): String {
        var w = word.trim().lowercase()
        // Common relationship aliases
        when (w) {
            "маме", "маму", "мамой", "мамуля", "мамуле", "мамочка", "мамочке" -> return "мам"
            "папе", "папу", "папой", "папуля", "папуле", "папочка" -> return "пап"
            "брату", "брата", "братом", "братишка", "братишке" -> return "брат"
            "сестре", "сестру", "сестрой", "сестренка", "сестренке" -> return "сестр"
            "жене", "жену", "женой", "женушка" -> return "жен"
            "мужу", "мужа", "мужем" -> return "муж"
            "дедушке", "дедушку", "дедушкой", "деда", "деде" -> return "дед"
            "бабушке", "бабушку", "бабушкой", "бабуля", "бабуле" -> return "баб"
        }
        val endings = listOf("ому", "ему", "ого", "его", "ыми", "ими", "ым", "им", "ом", "ем", "ой", "ей", "ам", "ям", "ах", "ях", "ов", "ев", "ин", "ину", "ина", "у", "ю", "е", "а", "я", "ы", "и", "о")
        for (end in endings) {
            if (w.length > end.length + 2 && w.endsWith(end)) {
                return w.substring(0, w.length - end.length)
            }
        }
        return w
    }

    private fun loadAllContacts(): List<Pair<String, String>> {
        val contacts = mutableListOf<Pair<String, String>>()
        try {
            val cursor = context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )

            cursor?.use {
                val nameIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)

                while (it.moveToNext()) {
                    val name = if (nameIdx >= 0) it.getString(nameIdx) ?: "" else ""
                    val num = if (numIdx >= 0) it.getString(numIdx) ?: "" else ""
                    if (name.isNotBlank() && num.isNotBlank()) {
                        contacts.add(Pair(name.trim(), num.trim()))
                    }
                }
            }
        } catch (_: Exception) {}
        return contacts
    }

    fun addContact(name: String, phone: String, email: String?): String {
        return try {
            val intent = Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI).apply {
                putExtra(ContactsContract.Intents.Insert.NAME, name)
                putExtra(ContactsContract.Intents.Insert.PHONE, phone)
                if (!email.isNullOrBlank()) {
                    putExtra(ContactsContract.Intents.Insert.EMAIL, email)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            "Открываю форму добавления контакта: $name ($phone)"
        } catch (e: Exception) {
            "Не удалось открыть форму добавления контакта: ${e.message}"
        }
    }
}
