package nl.sielcken.launcheroo.ui

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import nl.sielcken.launcheroo.R

/** A name to change. The whole name is selected, so typing replaces it. */
@Composable
fun NameField(
    name: String,
    onName: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    hint: String = "",
    openKeyboard: Boolean = false,
) {
    var typed by remember { mutableStateOf(TextFieldValue(name, TextRange(0, name.length))) }
    val shown = if (typed.text == name) typed else TextFieldValue(name, TextRange(name.length))
    val focus = remember { FocusRequester() }
    if (openKeyboard) LaunchedEffect(Unit) { focus.requestFocus() }
    OutlinedTextField(
        value = shown,
        onValueChange = {
            typed = it
            onName(it.text)
        },
        label = { Text(stringResource(R.string.folder_name)) },
        placeholder = { Text(hint) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = modifier.focusRequester(focus).testTag("edit_name"),
    )
}
