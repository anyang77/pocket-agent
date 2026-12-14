package dev.pocketagent.ui

import dev.pocketagent.data.AiSettings
import org.junit.Assert.*
import org.junit.Test

class ModelServiceAddressTest {
    private val saved = AiSettings(baseUrl = "https://api.example/v1", apiKey = "saved-key")

    @Test fun changingPathOrWritingTheDefaultPortDoesNotChangeTheOrigin() {
        assertFalse(retainsKeyOnNewOrigin(saved, saved.copy(baseUrl = "https://api.example:443/proxy")))
    }

    @Test fun reusingSavedKeyOnAnotherHostSchemeOrPortRequiresConfirmation() {
        listOf("https://proxy.example/v1", "http://api.example/v1", "https://api.example:8080/v1").forEach { url ->
            assertTrue(retainsKeyOnNewOrigin(saved, saved.copy(baseUrl = url)))
        }
        assertFalse(retainsKeyOnNewOrigin(saved, saved.copy(baseUrl = "https://proxy.example/v1", apiKey = "new-key")))
    }

    @Test fun incompleteOrMalformedAddressesCannotBeFetched() {
        listOf("", "https://", "file:///tmp", "https://a.example?debug=1", "https://name:secret@a.example").forEach {
            assertFalse(saved.copy(baseUrl = it).hasModelServiceAddress())
        }
        assertTrue(saved.hasModelServiceAddress())
    }
}
