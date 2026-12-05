package dev.claudio.quests.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.claudio.quests.domain.DateStyle
import dev.claudio.quests.domain.MonthInput
import dev.claudio.quests.domain.monthShort
import dev.claudio.design.FadersGlyph
import dev.claudio.design.SearchGlyph
import dev.claudio.design.TeColors
import dev.claudio.design.TeLabel
import dev.claudio.design.TeShape
import dev.claudio.design.TeType
import dev.claudio.design.quietClickable
import java.time.YearMonth

private val BarHeight = 44.dp

@Composable
fun TopBar(
    query: String,
    onQuery: (String) -> Unit,
    month: YearMonth,
    dateStyle: DateStyle,
    onJump: (YearMonth) -> Unit,
    onToday: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().height(BarHeight),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SearchField(query, onQuery, Modifier.weight(1f))
        MonthJump(month, dateStyle, onJump, onToday)
        Box(
            modifier = Modifier.size(BarHeight).quietClickable(onSettings),
            contentAlignment = Alignment.Center,
        ) {
            FadersGlyph()
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, modifier: Modifier) {
    val focus = LocalFocusManager.current
    Row(
        modifier = modifier
            .fillMaxHeight()
            .border(1.dp, if (query.isEmpty()) TeColors.Line else TeColors.Dim, TeShape)
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SearchGlyph(color = TeColors.Dim)
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.weight(1f),
            singleLine = true,
            textStyle = TeType.input.copy(color = TeColors.White),
            cursorBrush = SolidColor(TeColors.White),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) TeLabel("search")
                    inner()
                }
            },
        )
        if (query.isNotEmpty()) {
            Box(
                Modifier.size(BarHeight).quietClickable { onQuery(""); focus.clearFocus() },
                contentAlignment = Alignment.Center,
            ) {
                Text("×", style = TeType.title, color = TeColors.Dim)
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }
    }
}

/**
 * Shows the visible month. Tap to type a month/year (numeric keyboard), long-press to go
 * back to today.
 */
@Composable
private fun MonthJump(month: YearMonth, dateStyle: DateStyle, onJump: (YearMonth) -> Unit, onToday: () -> Unit) {
    var editing by remember { mutableStateOf(false) }
    val shape = Modifier.width(104.dp).fillMaxHeight()

    if (!editing) {
        Box(
            modifier = shape
                .border(1.dp, TeColors.Dim, TeShape)
                .combinedClickable(
                    interactionSource = null,
                    indication = null,
                    onClick = { editing = true },
                    onLongClick = onToday,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text("${month.monthShort()} ${month.year}", style = TeType.title, color = TeColors.White)
        }
        return
    }

    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    var hadFocus by remember { mutableStateOf(false) }
    val requester = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { requester.requestFocus() }

    fun submit() {
        val parsed = MonthInput.parse(text, month)
        if (parsed == null) {
            error = true
        } else {
            onJump(parsed)
            keyboard?.hide()
            focus.clearFocus(force = true)
            editing = false
        }
    }

    Box(
        modifier = shape.border(1.dp, if (error) TeColors.Signal else TeColors.White, TeShape),
        contentAlignment = Alignment.Center,
    ) {
        BasicTextField(
            value = text,
            onValueChange = { v -> text = v.filter { it.isDigit() || it in "/-. " }.take(9); error = false },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .focusRequester(requester)
                .onFocusChanged {
                    if (it.isFocused) hadFocus = true
                    else if (hadFocus) editing = false
                },
            singleLine = true,
            textStyle = TeType.title.copy(color = TeColors.White, textAlign = TextAlign.Center),
            cursorBrush = SolidColor(TeColors.White),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { submit() }, onDone = { submit() }),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.Center) {
                    if (text.isEmpty()) TeLabel(dateStyle.monthHint)
                    inner()
                }
            },
        )
    }
}
