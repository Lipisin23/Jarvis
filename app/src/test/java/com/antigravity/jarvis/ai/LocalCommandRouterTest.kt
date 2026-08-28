package com.antigravity.jarvis.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalCommandRouterTest {

    @Test
    fun literalSearchPreservesPayloadWithoutRewriting() {
        val command = LocalCommandRouter.routeLiteral("Найди в интернете чёрный юмор, мат и $5 — как сказано!")

        assertEquals(
            LocalCommand.Search("чёрный юмор, мат и $5 — как сказано!"),
            command
        )
    }

    @Test
    fun literalTypingPreservesPayloadWithoutRewriting() {
        val command = LocalCommandRouter.routeLiteral("Введи текст: Не меняй ЭТО, 42% и знак $!")

        assertEquals(LocalCommand.TypeText("Не меняй ЭТО, 42% и знак $!"), command)
    }

    @Test
    fun genericWritingRequestStillGoesToAssistant() {
        assertNull(LocalCommandRouter.routeLiteral("Напиши рассказ про космос"))
    }

    @Test
    fun offlineRouterSupportsCoreDeviceCommands() {
        assertEquals(LocalCommand.OpenApp("телеграм"), LocalCommandRouter.routeOffline("Открой телеграм"))
        assertEquals(LocalCommand.Weather("Москве"), LocalCommandRouter.routeOffline("Какая погода в Москве"))
        assertEquals(LocalCommand.MediaControl("pause"), LocalCommandRouter.routeOffline("Поставь на паузу"))
        assertEquals(LocalCommand.MediaControl("next"), LocalCommandRouter.routeOffline("Следующий трек"))
        assertEquals(LocalCommand.MediaControl("volume_up"), LocalCommandRouter.routeOffline("Сделай громче"))
        assertEquals(LocalCommand.SetVolume(80), LocalCommandRouter.routeOffline("Громкость 80%"))
        assertEquals(LocalCommand.Flashlight(true), LocalCommandRouter.routeOffline("Включи фонарик"))
        assertEquals(LocalCommand.Timer(300), LocalCommandRouter.routeOffline("Поставь таймер на 5 минут"))
        assertTrue(LocalCommandRouter.routeOffline("Сколько заряда батареи") is LocalCommand.Battery)
    }
}
