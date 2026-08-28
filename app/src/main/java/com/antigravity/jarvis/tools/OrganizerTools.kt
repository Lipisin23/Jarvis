package com.antigravity.jarvis.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class OrganizerTools(private val context: Context) {

    private val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    fun createCalendarEvent(
        title: String,
        description: String? = null,
        location: String? = null,
        durationMinutes: Int = 60
    ): String {
        return try {
            val beginTime = System.currentTimeMillis() + 60 * 60 * 1000 // 1 hour from now default
            val endTime = beginTime + durationMinutes * 60 * 1000

            val intent = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, title)
                if (!description.isNullOrBlank()) putExtra(CalendarContract.Events.DESCRIPTION, description)
                if (!location.isNullOrBlank()) putExtra(CalendarContract.Events.EVENT_LOCATION, location)
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, beginTime)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endTime)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            context.startActivity(intent)
            "Открываю календарь для создания события: «$title»"
        } catch (e: Exception) {
            "Не удалось открыть календарь: ${e.message}"
        }
    }

    fun saveQuickNote(title: String, content: String): String {
        return try {
            val prefs = context.getSharedPreferences("jarvis_notes", Context.MODE_PRIVATE)
            val dateStr = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("ru")).format(Date())
            val existing = prefs.getString("notes_list", "") ?: ""
            val newEntry = "[$dateStr] $title:\n$content\n---\n"
            prefs.edit().putString("notes_list", newEntry + existing).apply()
            "Заметка «$title» успешно сохранена!"
        } catch (e: Exception) {
            "Ошибка сохранения заметки: ${e.message}"
        }
    }

    fun readQuickNotes(): String {
        val prefs = context.getSharedPreferences("jarvis_notes", Context.MODE_PRIVATE)
        val notes = prefs.getString("notes_list", "") ?: ""
        return if (notes.isNotBlank()) {
            "Ваши сохраненные заметки:\n$notes"
        } else {
            "У вас пока нет сохраненных заметок."
        }
    }

    fun getClipboardText(): String {
        return try {
            val clip = clipboardManager.primaryClip
            if (clip != null && clip.itemCount > 0) {
                val text = clip.getItemAt(0).text?.toString()
                if (!text.isNullOrBlank()) {
                    "Текст из буфера обмена:\n$text"
                } else {
                    "Буфер обмена пуст."
                }
            } else {
                "Буфер обмена пуст."
            }
        } catch (e: Exception) {
            "Не удалось прочитать буфер обмена: ${e.message}"
        }
    }

    fun copyToClipboard(text: String): String {
        return try {
            val clip = ClipData.newPlainText("Jarvis Text", text)
            clipboardManager.setPrimaryClip(clip)
            "Текст успешно скопирован в буфер обмена."
        } catch (e: Exception) {
            "Не удалось скопировать в буфер: ${e.message}"
        }
    }
}
