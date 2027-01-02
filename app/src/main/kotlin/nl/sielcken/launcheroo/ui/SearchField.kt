package nl.sielcken.launcheroo.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.sielcken.launcheroo.R

/** A rounded field that filters the list below it. */
@Composable
fun SearchField(
    query: String,
    onQuery: (String) -> Unit,
    hint: String,
    tag: String,
    modifier: Modifier = Modifier,
    onFocused: (Boolean) -> Unit,
) {
    Row(
        modifier.height(48.dp).background(Color(0xFF2E2E2E), RoundedCornerShape(22.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(R.drawable.ic_search), null, Modifier.padding(horizontal = 14.dp).size(22.dp))
        BasicTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
            cursorBrush = SolidColor(AccentColor),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
            decorationBox = { field ->
                if (query.isEmpty()) Text(hint, color = Color.Gray, fontSize = 16.sp)
                field()
            },
            modifier = Modifier
                .weight(1f)
                .onFocusChanged { onFocused(it.isFocused) }
                .semantics { contentDescription = hint }
                .testTag(tag),
        )
        if (query.isNotEmpty()) {
            val clear = stringResource(R.string.clear)
            Text(
                "✕",
                Modifier.clickable { onQuery("") }.padding(12.dp).semantics { contentDescription = clear },
                Color.White,
                fontSize = with(LocalDensity.current) { 16.dp.toSp() }, // Fits the field at any text size.
                lineHeight = with(LocalDensity.current) { 24.dp.toSp() },
            )
        }
    }
}
