package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.core.network.ForceOfflineController
import info.proteo.cupcakelims.core.network.ForceOfflineInterceptor
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.core.storage.isTutorial
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class TutorialNotebookKeyTest {

    @Test
    fun tutorialKeyHelpersMatchTutorialContext() {
        assertTrue(TutorialNotebook.isTutorialKey("tutorial"))
        assertFalse(TutorialNotebook.isTutorialKey("restored-123"))
        assertFalse(TutorialNotebook.isTutorialKey(null))
        assertEquals("tutorial", ActiveContext.Tutorial().instanceIdOrNull())
        assertTrue(ActiveContext.Tutorial().isTutorial())
        assertFalse(ActiveContext.Standalone.isTutorial())
    }

    @Test
    fun forceOfflineInterceptorBlocksRequestsBeforeReachingMockWebServer() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("ok"))
        server.start()
        try {
            val controller = ForceOfflineController()
            controller.setForceOffline(true)
            val client = OkHttpClient.Builder()
                .addInterceptor(ForceOfflineInterceptor(controller))
                .build()
            var threw = false
            try {
                client.newCall(Request.Builder().url(server.url("/api/v1/protocols/")).build()).execute()
            } catch (_: IOException) {
                threw = true
            }
            assertTrue(threw)
            assertEquals(0, server.requestCount)
        } finally {
            server.shutdown()
        }
    }
}
