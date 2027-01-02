package nl.sielcken.launcheroo.apps

import android.annotation.SuppressLint
import android.content.Context
import android.widget.FrameLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nl.sielcken.launcheroo.R
import nl.sielcken.launcheroo.ui.LauncherooTheme

/** A dialog to change the name and icon of an app. */
@SuppressLint("ViewConstructor")
class AppEditor(
    context: Context,
    private val icons: IconStore,
    private val onDone: (appId: String, name: String?, icon: String?) -> Unit,
) : FrameLayout(context) {

    private var app by mutableStateOf<App?>(null)
    val isOpen get() = app != null

    init {
        addView(ComposeView(context).apply { setContent { this@AppEditor.Content() } })
    }

    fun open(app: App) {
        this.app = app
    }

    fun close() {
        app = null
    }

    @Composable
    private fun Content() {
        val app = app ?: return
        key(app.id) { LauncherooTheme { Editor(app) } }
    }

    @Composable
    private fun Editor(app: App) {
        var name by remember { mutableStateOf(app.label) }
        var icon by remember { mutableStateOf(app.edit.icon) }
        var choosing by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (choosing) choosing = false else close() },
            title = { Text(stringResource(if (choosing) R.string.change_icon else R.string.edit_folder)) },
            text = {
                if (choosing) {
                    IconChooser(app) {
                        icon = it
                        choosing = false
                    }
                } else {
                    Column(Modifier.semantics { testTagsAsResourceId = true }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconImage(
                                app, icon,
                                Modifier.clickable(onClickLabel = stringResource(R.string.change_icon)) { choosing = true }
                                    .padding(end = 12.dp).size(56.dp),
                            )
                            OutlinedTextField(
                                name, { name = it },
                                label = { Text(stringResource(R.string.folder_name)) },
                                placeholder = { Text(app.originalLabel) },
                                singleLine = true,
                                modifier = Modifier.testTag("edit_name"),
                            )
                        }
                        Row(Modifier.padding(top = 8.dp)) {
                            TextButton({ choosing = true }) { Text(stringResource(R.string.change_icon)) }
                            TextButton(
                                {
                                    name = app.originalLabel
                                    icon = null
                                },
                                enabled = name != app.originalLabel || icon != null,
                            ) { Text(stringResource(R.string.reset)) }
                        }
                    }
                }
            },
            confirmButton = {
                if (!choosing) {
                    TextButton({
                        close()
                        onDone(app.id, name.trim().takeIf { it.isNotEmpty() && it != app.originalLabel }, icon)
                    }) { Text(stringResource(R.string.done)) }
                }
            },
            dismissButton = {
                TextButton({ if (choosing) choosing = false else close() }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    @Composable
    private fun IconChooser(app: App, onPick: (String) -> Unit) {
        val packages = LocalContext.current.packageManager
        val packs by produceState(emptyList<Pair<String, String>>()) {
            value = withContext(Dispatchers.IO) { installedIconPacks(packages) }
        }
        var chosenPack by remember { mutableStateOf(icons.style.pack) }
        var query by remember { mutableStateOf("") }
        val pack = packs.find { it.first == chosenPack }?.first ?: packs.firstOrNull()?.first
        val images by produceState(emptyList<String>(), pack) {
            value = emptyList()
            value = withContext(Dispatchers.IO) {
                pack?.let { IconPack.load(packages, it) }?.images()?.let { imagesFor(app.originalLabel, it) }.orEmpty()
            }
        }
        val wanted = imageName(query)
        val choices = remember(pack, images, wanted) {
            val found = images.filter { wanted in imageName(it) }.map { "$pack/$it" }
            if (wanted.isEmpty()) listOf(OWN_ICON) + found else found
        }
        Column {
            if (packs.size > 1) {
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    packs.forEach { (id, label) -> FilterChip(id == pack, { chosenPack = id }, { Text(label) }) }
                }
            }
            if (pack != null) {
                OutlinedTextField(
                    query, { query = it },
                    label = { Text(stringResource(R.string.search_icons)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            LazyVerticalGrid(GridCells.Adaptive(64.dp), Modifier.padding(top = 8.dp).height(280.dp)) {
                items(choices, key = { it }) { choice ->
                    val label = if (choice == OWN_ICON) stringResource(R.string.own_icons)
                    else choice.substringAfter('/').replace('_', ' ')
                    Box(
                        Modifier.clickable(onClickLabel = label, role = Role.Button) { onPick(choice) },
                        contentAlignment = Alignment.Center,
                    ) { IconImage(app, choice, Modifier.padding(6.dp).size(52.dp), label) }
                }
            }
        }
    }

    @Composable
    private fun IconImage(app: App, icon: String?, modifier: Modifier, label: String? = null) {
        val bitmap by produceState<android.graphics.Bitmap?>(null, icon) {
            value = icons.preview(app.with(app.edit.copy(icon = icon)))
        }
        Box(modifier) { bitmap?.let { Image(it.asImageBitmap(), label) } }
    }
}
