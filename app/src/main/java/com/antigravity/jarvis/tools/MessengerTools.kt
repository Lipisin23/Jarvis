package com.antigravity.jarvis.tools

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.antigravity.jarvis.service.JarvisAccessibilityService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.URLEncoder

class MessengerTools(private val context: Context) {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    fun sendMessage(
        messenger: String,
        recipient: String?,
        messageText: String
    ): String {
        val target = messenger.trim().lowercase()
        return try {
            when {
                target.contains("телеграм") || target.contains("telegram") || target.contains("телега") -> {
                    sendTelegram(recipient, messageText)
                }
                target.contains("ватсап") || target.contains("whatsapp") -> {
                    sendWhatsApp(recipient, messageText)
                }
                target.contains("вайбер") || target.contains("viber") -> {
                    sendViber(recipient, messageText)
                }
                target.contains("смс") || target.contains("sms") || target.contains("сообщение") -> {
                    sendSms(recipient ?: "", messageText)
                }
                target.contains("вк") || target.contains("vk") || target.contains("вконтакте") -> {
                    sendVk(messageText)
                }
                else -> {
                    sendGeneralShare(messageText)
                }
            }
        } catch (e: Exception) {
            "Ошибка при отправке сообщения: ${e.message}"
        }
    }

    private fun sendTelegram(recipient: String?, messageText: String): String {
        val cleanRecipient = recipient?.trim()?.removePrefix("@") ?: ""
        val pm = context.packageManager

        try {
            // Case 1: Direct username or link
            if (cleanRecipient.isNotBlank() && cleanRecipient.all { it.isLetterOrDigit() || it == '_' } && !cleanRecipient.contains(" ")) {
                val directUri = Uri.parse("tg://resolve?domain=$cleanRecipient")
                val intent = Intent(Intent.ACTION_VIEW, directUri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (isIntentResolvable(intent)) {
                    context.startActivity(intent)
                    triggerAutomatedTypingAndSend(messageText)
                    return "Открываю диалог с $cleanRecipient в Telegram и отправляю сообщение: «$messageText»"
                }
            }

            // Case 2: Open Telegram and search for contact via Search bar
            val launchIntent = pm.getLaunchIntentForPackage("org.telegram.messenger")
                ?: pm.getLaunchIntentForPackage("org.thunderdog.challegram")

            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)

                if (cleanRecipient.isNotBlank()) {
                    triggerTelegramSearchAndSend(cleanRecipient, messageText)
                    return "Ищу контакт «$cleanRecipient» в Telegram и отправляю сообщение: «$messageText»"
                } else {
                    triggerAutomatedTypingAndSend(messageText)
                    return "Открываю Telegram с текстом: «$messageText»"
                }
            }

            // Fallback share intent
            val encodedText = URLEncoder.encode(messageText, "UTF-8")
            val tgUri = Uri.parse("tg://msg?text=$encodedText")
            val fallbackIntent = Intent(Intent.ACTION_VIEW, tgUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (isIntentResolvable(fallbackIntent)) {
                context.startActivity(fallbackIntent)
                return "Открываю Telegram с подготовленным сообщением: «$messageText»"
            }

            return "Приложение Telegram не установлено на телефоне"
        } catch (e: Exception) {
            return "Не удалось открыть Telegram: ${e.message}"
        }
    }

    private fun triggerTelegramSearchAndSend(contactName: String, messageText: String) {
        val service = JarvisAccessibilityService.instance ?: return

        scope.launch {
            try {
                delay(700) // Wait for Telegram main screen

                // 1. Click Search button/icon in Telegram
                service.clickElement("Поиск")
                service.clickElement("menu_search")
                service.clickElement("Search")

                delay(450) // Wait for search bar to appear

                // 2. Type contact name into search input field
                service.typeTextIntoField(contactName)

                delay(850) // Wait for search results to load from network/contacts

                // 3. Click the found contact (skipping search bar itself)
                val contactClicked = service.findAndClickTelegramContact(contactName)
                if (!contactClicked) {
                    service.clickElement(contactName)
                }

                delay(800) // Wait for chat window to open

                // 4. Type message and click send using specialized chat sender
                service.typeAndSendInChat(messageText)
            } catch (_: Throwable) {
                // Safeguard against any unexpected accessibility timing crash
            }
        }
    }

    private fun triggerAutomatedTypingAndSend(messageText: String) {
        val service = JarvisAccessibilityService.instance ?: return

        scope.launch {
            try {
                delay(800) // Wait for chat to render
                service.typeAndSendInChat(messageText)
            } catch (_: Throwable) {}
        }
    }

    private fun sendWhatsApp(recipient: String?, messageText: String): String {
        return try {
            val cleanPhone = recipient?.filter { it.isDigit() || it == '+' } ?: ""
            val encodedText = URLEncoder.encode(messageText, "UTF-8")
            val url = if (cleanPhone.isNotBlank()) {
                "https://api.whatsapp.com/send?phone=$cleanPhone&text=$encodedText"
            } else {
                "https://api.whatsapp.com/send?text=$encodedText"
            }

            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                `package` = "com.whatsapp"
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            if (isIntentResolvable(intent)) {
                context.startActivity(intent)
                triggerAutomatedTypingAndSend(messageText)
                val targetText = if (cleanPhone.isNotBlank()) " на номер $cleanPhone" else ""
                "Открываю WhatsApp для отправки$targetText: «$messageText»"
            } else {
                val fallbackIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallbackIntent)
                "Открываю WhatsApp для отправки сообщения: «$messageText»"
            }
        } catch (e: Exception) {
            "Не удалось отправить в WhatsApp: ${e.message}"
        }
    }

    private fun sendViber(recipient: String?, messageText: String): String {
        return try {
            val encodedText = URLEncoder.encode(messageText, "UTF-8")
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("viber://forward?text=$encodedText")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            "Открываю Viber с текстом: «$messageText»"
        } catch (e: Exception) {
            "Не удалось открыть Viber: ${e.message}"
        }
    }

    private fun sendVk(messageText: String): String {
        return try {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, messageText)
                `package` = "com.vkontakte.android"
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(shareIntent)
            "Открываю ВКонтакте для отправки: «$messageText»"
        } catch (e: Exception) {
            "Не удалось отправить во ВКонтакте: ${e.message}"
        }
    }

    private fun sendSms(phone: String, messageText: String): String {
        return try {
            val uri = Uri.parse("smsto:${phone.trim()}")
            val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
                putExtra("sms_body", messageText)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            val recipientText = if (phone.isNotBlank()) " на номер $phone" else ""
            "Открываю СМС$recipientText с текстом: «$messageText»"
        } catch (e: Exception) {
            "Не удалось подготовить СМС: ${e.message}"
        }
    }

    private fun sendGeneralShare(messageText: String): String {
        return try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, messageText)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Отправить через...").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            "Открываю меню отправки сообщения: «$messageText»"
        } catch (e: Exception) {
            "Не удалось отправить сообщение: ${e.message}"
        }
    }

    private fun isIntentResolvable(intent: Intent): Boolean {
        return intent.resolveActivity(context.packageManager) != null
    }
}
