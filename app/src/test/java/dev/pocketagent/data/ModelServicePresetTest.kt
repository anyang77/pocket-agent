package dev.pocketagent.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelServicePresetTest {
    @Test
    fun newSettingsDoNotSelectAProvider() {
        val settings = AiSettings()
        assertNull(ModelServicePreset.forAddress(settings.baseUrl))
        assertTrue(settings.model.isBlank())
    }

    @Test
    fun builtInPresetsHaveDistinctHttpsEndpointsAndEditableModelDefaults() {
        val presets = ModelServicePreset.entries.filterNot { it == ModelServicePreset.CUSTOM }
        assertEquals(presets.size, presets.map { it.baseUrl }.distinct().size)
        for (preset in presets) {
            assertTrue(preset.baseUrl.startsWith("https://"))
            assertTrue(preset.model.isNotBlank())
            assertEquals(preset, ModelServicePreset.forAddress(" ${preset.baseUrl}/ "))
        }
        assertEquals(ModelServicePreset.CUSTOM, ModelServicePreset.forAddress("https://example.test/v1"))
    }

    @Test
    fun selectingAnotherProviderDoesNotReuseCredentials() {
        val current = ModelServiceConnection(ModelServicePreset.DEEPSEEK.baseUrl, "existing-model", "test-key")
        val changed = ModelServicePreset.OPENAI.connectFrom(current)
        assertEquals(ModelServicePreset.OPENAI.baseUrl, changed.baseUrl)
        assertEquals(ModelServicePreset.OPENAI.model, changed.model)
        assertEquals("", changed.apiKey)
        assertFalse(changed.isComplete)
        assertTrue(changed.copy(apiKey = "new-key").isComplete)
        assertEquals(ModelServiceConnection("", "", ""), ModelServicePreset.CUSTOM.connectFrom(current))
    }
}
