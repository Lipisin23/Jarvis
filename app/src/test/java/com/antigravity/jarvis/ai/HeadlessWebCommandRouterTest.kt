package com.antigravity.jarvis.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadlessWebCommandRouterTest {
    @Test
    fun routesWeatherAndExtractsRequestedPlace() {
        assertEquals(
            HeadlessWebCommand.Weather("Новосибирске"),
            HeadlessWebCommandRouter.route("Какая погода сейчас в Новосибирске?")
        )
        assertEquals(
            HeadlessWebCommand.Weather("Омске"),
            HeadlessWebCommandRouter.route("Покажи прогноз погоды на завтра в Омске")
        )
        assertEquals(
            HeadlessWebCommand.Weather("Бердске"),
            HeadlessWebCommandRouter.route("Погода в городе Бердске")
        )
    }

    @Test
    fun weatherWithoutPlaceUsesAutomaticLocation() {
        assertEquals(
            HeadlessWebCommand.Weather("здесь"),
            HeadlessWebCommandRouter.route("Какая погода сегодня?")
        )
    }

    @Test
    fun routesExplicitInternetSearchWithoutRewritingPayload() {
        val routed = HeadlessWebCommandRouter.route("Найди в интернете информацию о Линусе Торвальдсе")
        assertTrue(routed is HeadlessWebCommand.Search)
        assertEquals("Линусе Торвальдсе", (routed as HeadlessWebCommand.Search).query)
    }

    @Test
    fun doesNotHijackAppOrContactSearch() {
        assertNull(HeadlessWebCommandRouter.route("Найди контакт Антон"))
        assertNull(HeadlessWebCommandRouter.route("Найди файл отчёт.pdf"))
    }

}
