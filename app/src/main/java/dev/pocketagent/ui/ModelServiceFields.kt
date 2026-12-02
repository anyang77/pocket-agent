package dev.pocketagent.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import dev.pocketagent.data.ModelServiceConnection
import dev.pocketagent.data.ModelServicePreset

@Composable
internal fun ModelServiceFields(
    connection: ModelServiceConnection,
    onChange: (ModelServiceConnection) -> Unit,
    onPresetSelected: (ModelServicePreset) -> Unit = {},
) {
    var showPresets by remember { mutableStateOf(false) }
    var customSelected by rememberSaveable { mutableStateOf(false) }
    val preset = ModelServicePreset.forAddress(connection.baseUrl)
        ?: ModelServicePreset.CUSTOM.takeIf { customSelected }
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { showPresets = true }, modifier = Modifier.fillMaxWidth()) {
            Text(preset?.let { "供应商：${it.label}" } ?: "选择供应商")
        }
        DropdownMenu(expanded = showPresets, onDismissRequest = { showPresets = false }) {
            ModelServicePreset.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = {
                        showPresets = false
                        customSelected = option == ModelServicePreset.CUSTOM
                        if (option != preset) onChange(option.connectFrom(connection))
                        onPresetSelected(option)
                    },
                )
            }
        }
    }
    OutlinedTextField(
        value = connection.baseUrl,
        onValueChange = { onChange(connection.copy(baseUrl = it, apiKey = "")) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("服务地址（Base URL）") },
        singleLine = true,
    )
    OutlinedTextField(
        value = connection.model,
        onValueChange = { onChange(connection.copy(model = it)) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("模型 ID") },
        singleLine = true,
    )
    OutlinedTextField(
        value = connection.apiKey,
        onValueChange = { onChange(connection.copy(apiKey = it)) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("API Key") },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        singleLine = true,
    )
}
