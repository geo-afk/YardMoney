package jm.yardmoney.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val readableDateFormat = DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.ENGLISH)

internal fun readableDate(value: String): String = runCatching {
    LocalDate.parse(value).format(readableDateFormat)
}
    .getOrDefault(value)

@Composable
internal fun InfoNote(text: String, modifier: Modifier = Modifier, title: String = "Information") {
    var open by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = modifier) {
        Icon(Icons.Outlined.Info, "Information: $text", Modifier.size(18.dp))
    }
    if (open)
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                Text(text, Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()))
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Got it") } },
        )
}
