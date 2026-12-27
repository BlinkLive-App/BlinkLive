package com.raybandiscord.stream.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.raybandiscord.stream.R
import com.raybandiscord.stream.ui.theme.AppColors

/** Pasos para cuando Meta AI rechaza la conexión. Se queda abierto hasta que se cierra. */
@Composable
fun RegistrationHelpDialog(onDismiss: () -> Unit) {
  AlertDialog(
      onDismissRequest = onDismiss,
      title = { Text(stringResource(R.string.registration_help_title)) },
      text = {
        Text(
            text = stringResource(R.string.registration_help_body),
            modifier = Modifier.verticalScroll(rememberScrollState()),
        )
      },
      confirmButton = {
        TextButton(onClick = onDismiss) {
          Text(stringResource(R.string.registration_help_dismiss))
        }
      },
      containerColor = AppColors.Surface,
      titleContentColor = AppColors.TextPrimary,
      textContentColor = AppColors.TextSecondary,
  )
}
