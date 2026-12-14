package dev.pocketagent.ui

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.pocketagent.ui.theme.glassFace
import dev.pocketagent.ui.theme.liquidGlass

@Composable
internal fun Modifier.floatingGlass(radius: Dp, lens: WindowLens): Modifier =
    clip(RoundedCornerShape(radius)).glassFace(
        dense = Build.VERSION.SDK_INT < 33, radius = radius, floating = true, windowLens = lens,
    )

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GlassAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
) {
    GlassDialog(onDismissRequest, maxWidth = 440.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            ProvideTextStyle(MaterialTheme.typography.titleLarge, title)
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                    ProvideTextStyle(MaterialTheme.typography.bodyMedium, text)
                }
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                dismissButton?.invoke()
                confirmButton()
            }
        }
    }
}

@Composable
internal fun GlassDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val presenter = androidx.compose.ui.platform.LocalView.current
    DropdownMenu(
        expanded = expanded, onDismissRequest = onDismissRequest,
        // Material composes this modifier only while the popup is on screen, including exit.
        modifier = modifier.composed {
            val lens = remember(presenter) { WindowLens(presenter, null) }
            Modifier.observeDialogTap().floatingGlass(22.dp, lens)
        },
        shape = RoundedCornerShape(22.dp), containerColor = Color.Transparent,
        tonalElevation = 0.dp, shadowElevation = 0.dp, content = content,
    )
}

/** The filled field keeps the label within the shape: no outline notch or double frame. */
@Composable
internal fun GlassField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val palette = MaterialTheme.colorScheme
    TextField(
        value = value, onValueChange = onValueChange, enabled = enabled, readOnly = readOnly,
        modifier = modifier.liquidGlass(18.dp, 0.dp, focused = focused && !isError),
        label = label, placeholder = placeholder, leadingIcon = leadingIcon, trailingIcon = trailingIcon,
        supportingText = supportingText, isError = isError, textStyle = textStyle,
        visualTransformation = visualTransformation, keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions, singleLine = singleLine, maxLines = maxLines, minLines = minLines,
        interactionSource = interactions, shape = RoundedCornerShape(18.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
            disabledContainerColor = palette.onSurface.copy(alpha = .04f),
            errorContainerColor = palette.error.copy(alpha = .09f),
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent, errorIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
internal fun GlassChoice(
    selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit,
    enabled: Boolean = true, leadingIcon: (@Composable () -> Unit)? = null,
) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val lift = animateFloatAsState(if (pressed) 1f else 0f, spring(.68f, 640f), label = "choice press")
    val colors = MaterialTheme.colorScheme
    FilterChip(
        selected = selected, onClick = onClick, label = label, enabled = enabled, leadingIcon = leadingIcon,
        interactionSource = interactions, shape = CircleShape, border = null,
        modifier = Modifier.graphicsLayer {
            scaleX = 1f - .035f * lift.value
            scaleY = 1f + .045f * lift.value
        }.liquidGlass(24.dp, 0.dp, focused = selected),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.Transparent, selectedContainerColor = colors.primary.copy(alpha = .1f),
            selectedLabelColor = colors.primary, labelColor = colors.onSurfaceVariant,
        ),
    )
}
