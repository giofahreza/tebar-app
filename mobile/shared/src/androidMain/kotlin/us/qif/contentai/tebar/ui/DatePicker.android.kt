package us.qif.contentai.tebar.ui

import android.app.DatePickerDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number

@Composable
actual fun PlatformDatePicker(initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val pick by rememberUpdatedState(onPick)
    val dismiss by rememberUpdatedState(onDismiss)
    DisposableEffect(context) {
        val dialog = DatePickerDialog(
            context,
            // The app is always dark.
            android.R.style.Theme_Material_Dialog_Alert,
            // Android counts months from zero.
            { _, year, month, day -> pick(LocalDate(year, month + 1, day)) },
            initial.year,
            initial.month.number - 1,
            initial.day,
        )
        dialog.setOnDismissListener { dismiss() }
        dialog.show()
        onDispose {
            dialog.setOnDismissListener(null)
            dialog.dismiss()
        }
    }
}
