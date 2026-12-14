package dev.pocketagent.data

import org.junit.Assert.*
import org.junit.Test

class ProfileModelSelectionTest {
    private val original = ModelProfile("profile-a", "Original", "https://a.example/v1",
        "first", "local-key", 128_000, "auto")

    @Test fun renamingDoesNotChangeIdentityCredentialsOrSelection() {
        val settings = original.toSettings("/work")
        assertEquals(original.copy(name = "Renamed"), original.withSettings(settings, " Renamed "))
        val changed = original.withSettings(settings.copy(baseUrl = "https://a.example/proxy"), original.name)
        assertEquals(original.copy(baseUrl = "https://a.example/proxy"), changed)
    }

    @Test fun onlyEnabledModelsAppearAndDefaultMustBeEnabled() {
        val draft = original.toSettings("").copy(enabledModels = listOf(" second ", "third", "second", ""))
        val saved = original.withSettings(draft, null)
        val settings = saved.toSettings("")
        assertEquals("second", settings.model)
        assertEquals(listOf("second", "third"), settings.chatModelChoices(listOf("first", "other")))
        assertFalse(settings.allowsModel("first"))
        assertTrue(settings.allowsModel("third"))
        assertEquals(listOf("second", "third"), settings.chatModelChoices(emptyList()))
    }

    @Test fun legacyProfilesKeepCurrentAndDiscoveredModelsWithoutAnAllowList() {
        val legacy = original.toSettings("")
        assertNull(legacy.enabledModels)
        assertEquals(listOf("first", "second"), legacy.chatModelChoices(listOf("second", "first")))
    }

    @Test fun sessionsKeepEnabledSelectionsAndFallBackWhenTheirModelIsDisabled() {
        val updated = original.copy(model = "second", enabledModels = listOf("second", "third"))
        val oldSession = ConversationModelSelection(original.id, "first", "high")
        val effective = requireNotNull(oldSession.resolve(listOf(updated), ""))
        assertEquals("second", effective.model)
        assertEquals("auto", effective.reasoningEffort)
        assertEquals("third", oldSession.copy(model = "third").resolve(listOf(updated), "")?.model)
    }
}
