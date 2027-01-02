package nl.sielcken.launcheroo.folder

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import nl.sielcken.launcheroo.R
import nl.sielcken.launcheroo.home.FolderItem
import nl.sielcken.launcheroo.ui.LauncherooTheme
import nl.sielcken.launcheroo.ui.NameField

@Composable
fun EditFolderDialog(folder: FolderItem, onDismiss: () -> Unit, onDone: (FolderItem) -> Unit) = LauncherooTheme {
    var name by remember { mutableStateOf(folder.name) }
    var tapOpensFirst by remember { mutableStateOf(folder.tapOpensFirst) }
    var swipeOpens by remember { mutableStateOf(folder.swipeOpens) }
    fun save() = onDone(folder.copy(name = name.trim(), tapOpensFirst = tapOpensFirst, swipeOpens = swipeOpens))
    AlertDialog(
        onDismissRequest = onDismiss,
        // Keeps the buttons above the keyboard with large text.
        modifier = Modifier.imePadding(),
        properties = DialogProperties(decorFitsSystemWindows = false),
        title = { Text(stringResource(R.string.edit_folder)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                NameField(name, { name = it }, ::save, openKeyboard = true)
                // One of the two must open the folder, or its other apps are out of reach.
                SwitchRow(stringResource(R.string.tap_opens_first), tapOpensFirst) {
                    tapOpensFirst = it
                    if (it) swipeOpens = true
                }
                SwitchRow(stringResource(R.string.swipe_opens_folder), swipeOpens) {
                    swipeOpens = it
                    if (!it) tapOpensFirst = false
                }
            }
        },
        confirmButton = {
            TextButton(::save) { Text(stringResource(R.string.done)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun SwitchRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(top = 16.dp),
    ) {
        Text(text, Modifier.weight(1f))
        Switch(checked, onCheckedChange = null)
    }
}
