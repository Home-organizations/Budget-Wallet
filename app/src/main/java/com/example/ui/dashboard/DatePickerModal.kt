package com.example.ui.dashboard

import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import com.example.util.localDayMillisToUtcPickerMillis
import com.example.util.startOfTodayMillis
import com.example.util.utcPickerMillisToLocalDayMillis

/**
 * Reusable Material3 DatePickerDialog that converts cleanly between local start-of-day
 * timestamps and the UTC midnight epoch millis expected by DatePickerState.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArabicDatePickerModal(
    initialLocalDateMillis: Long?,
    onDateSelected: (Long) -> Unit,
    onDismiss: () -> Unit,
    onClearDate: (() -> Unit)? = null
) {
    val seedLocal = initialLocalDateMillis ?: startOfTodayMillis()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = localDayMillisToUtcPickerMillis(seedLocal)
    )

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val pickedUtc = state.selectedDateMillis
                    if (pickedUtc != null) {
                        onDateSelected(utcPickerMillisToLocalDayMillis(pickedUtc))
                    }
                    onDismiss()
                }
            ) {
                Text("اختيار")
            }
        },
        dismissButton = {
            if (onClearDate != null && initialLocalDateMillis != null) {
                TextButton(
                    onClick = {
                        onClearDate()
                        onDismiss()
                    }
                ) {
                    Text("مسح التاريخ")
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text("إلغاء")
                }
            }
        }
    ) {
        DatePicker(state = state)
    }
}
