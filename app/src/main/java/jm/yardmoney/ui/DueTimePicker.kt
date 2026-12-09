package jm.yardmoney.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DueTimePicker(value: String, change: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(
        onClick = { open = true },
        enabled = !LocalSaving.current,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Icon(Icons.Default.Schedule, null)
        Spacer(Modifier.width(8.dp))
        Text("Due time · $value")
    }
    if (open) {
        val current = LocalTime.parse(value)
        val state = rememberTimePickerState(current.hour, current.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Payment time") },
            text = { TimeInput(state) },
            confirmButton = {
                TextButton(
                    onClick = {
                        change(
                            LocalTime.of(state.hour, state.minute)
                                .format(DateTimeFormatter.ofPattern("HH:mm"))
                        )
                        open = false
                    }
                ) {
                    Text("Set time")
                }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
        )
    }
}
