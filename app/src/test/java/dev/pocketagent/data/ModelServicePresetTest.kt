package dev.pocketagent.data

import org.junit.Assert.assertEquals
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
    fun builtInPresetsHaveDistinctHttpsEndpoints() {
        val presets = ModelServicePreset.entries.filterNot { it == ModelServicePreset.CUSTOM }
        assertEquals(presets.size, presets.map { it.baseUrl }.distinct().size)
        for (preset in presets) {
            assertTrue(preset.baseUrl.startsWith("https://"))
            assertEquals(preset, ModelServicePreset.forAddress(" ${preset.baseUrl}/ "))
        }
        assertEquals(ModelServicePreset.CUSTOM, ModelServicePreset.forAddress("https://example.test/v1"))
    }

    @Test
    fun selectingAnotherProviderDoesNotReuseCredentials() {
        val current = AiSettings(baseUrl = ModelServicePreset.DEEPSEEK.baseUrl,
            model = "existing-model", apiKey = "test-key", enabledModels = listOf("existing-model"))
        val changed = ModelServicePreset.OPENAI.applyTo(current)
        assertEquals(ModelServicePreset.OPENAI.baseUrl, changed.baseUrl)
        assertEquals("", changed.model)
        assertEquals("", changed.apiKey)
        assertNull(changed.enabledModels)
        assertEquals(current, ModelServicePreset.DEEPSEEK.applyTo(current))
        assertEquals(current, ModelServicePreset.CUSTOM.applyTo(current))
    }
}
