package com.dangerfield.movingeyes.libraries.navigation.impl

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IosWebLinkLauncherTest {

    @Test
    fun opensLegalLinksDirectly() {
        val opened = mutableListOf<String>()
        var fallbackCalls = 0
        val launcher = IosWebLinkLauncher(
            openUrl = { url, completion ->
                opened += requireNotNull(url.absoluteString)
                completion(true)
            },
            showPage = {
                fallbackCalls++
                true
            },
        )
        val links = listOf(
            "https://elijah-dangerfield.github.io/MovingEyes/privacy.html",
            "https://elijah-dangerfield.github.io/MovingEyes/terms.html",
            "https://elijah-dangerfield.github.io/MovingEyes/",
            "http://example.com",
        )

        links.forEach { launcher.open(it).getOrThrow() }

        assertEquals(links, opened)
        assertEquals(0, fallbackCalls)
    }

    @Test
    fun fallsBackAfterSystemRefusal() {
        val link = "https://elijah-dangerfield.github.io/MovingEyes/terms.html?lang=en#privacy"
        var finish: ((Boolean) -> Unit)? = null
        val shown = mutableListOf<String>()
        val launcher = IosWebLinkLauncher(
            openUrl = { _, completion -> finish = completion },
            showPage = { shown.add(requireNotNull(it.absoluteString)) },
        )

        launcher.open(link).getOrThrow()
        assertTrue(shown.isEmpty())
        requireNotNull(finish)(false)

        assertEquals(listOf(link), shown)
    }

    @Test
    fun rejectsInvalidWebLinks() {
        var calls = 0
        val launcher = IosWebLinkLauncher(
            openUrl = { _, _ -> calls++ },
            showPage = {
                calls++
                true
            },
        )

        for (url in listOf("/relative", "https://", "file:///private/test")) {
            assertTrue(launcher.open(url).isFailure, url)
        }
        assertEquals(0, calls)
    }
}
