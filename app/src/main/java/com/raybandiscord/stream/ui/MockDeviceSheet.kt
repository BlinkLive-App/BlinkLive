package com.raybandiscord.stream.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meta.wearable.dat.mockdevice.api.camera.CameraFacing
import com.raybandiscord.stream.mock.MockUiState
import com.raybandiscord.stream.ui.theme.AppColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MockDeviceSheet(
    mockState: MockUiState,
    onPairAndPrepare: () -> Unit,
    onUsePhoneCamera: (CameraFacing) -> Unit,
    onUseVideoUri: (android.net.Uri) -> Unit,
    onDisable: () -> Unit,
    onDismiss: () -> Unit,
) {
  val videoPicker =
      rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) onUseVideoUri(uri)
      }

  ModalBottomSheet(
      onDismissRequest = onDismiss,
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = AppColors.Surface,
  ) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
          text = "Simulador de Ray-Ban Meta",
          color = AppColors.TextPrimary,
          fontSize = 19.sp,
          fontWeight = FontWeight.Bold,
      )
      Text(
          text =
              "Permite probar el Modo Limpio de Discord y el servidor Wi-Fi de OBS sin tener las gafas físicas encendidas.",
          color = AppColors.TextSecondary,
          fontSize = 13.sp,
          lineHeight = 18.sp,
      )

      mockState.statusMessage?.let { msg ->
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = AppColors.Card,
            border = BorderStroke(1.dp, AppColors.Blurple.copy(alpha = 0.4f)),
        ) {
          Text(
              text = msg,
              color = AppColors.TextPrimary,
              fontSize = 13.sp,
              modifier = Modifier.padding(12.dp),
          )
        }
      }

      if (!mockState.isReady) {
        Button(
            onClick = onPairAndPrepare,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = AppColors.Blurple),
        ) {
          Text("Activar y preparar gafas simuladas", fontWeight = FontWeight.SemiBold)
        }
      } else {
        Text(
            text = "Fuente de vídeo simulada (${mockState.feedLabel}):",
            color = AppColors.TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Button(
              onClick = { onUsePhoneCamera(CameraFacing.BACK) },
              modifier = Modifier.weight(1f).height(46.dp),
              shape = RoundedCornerShape(12.dp),
              colors = ButtonDefaults.buttonColors(containerColor = AppColors.LiveGreen),
          ) {
            Text("Cámara trasera", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
          }
          Button(
              onClick = { onUsePhoneCamera(CameraFacing.FRONT) },
              modifier = Modifier.weight(1f).height(46.dp),
              shape = RoundedCornerShape(12.dp),
              colors = ButtonDefaults.buttonColors(containerColor = AppColors.Blurple),
          ) {
            Text("Cámara frontal", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
          }
        }
        OutlinedButton(
            onClick = { videoPicker.launch("video/*") },
            modifier = Modifier.fillMaxWidth().height(46.dp),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, AppColors.CardStroke),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = AppColors.TextPrimary),
        ) {
          Text("Usar vídeo local (H.265 / HEVC)", fontSize = 14.sp)
        }
      }

      if (mockState.isEnabled) {
        OutlinedButton(
            onClick = onDisable,
            modifier = Modifier.fillMaxWidth().height(44.dp),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, AppColors.DangerRed.copy(alpha = 0.6f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = AppColors.DangerRed),
        ) {
          Text("Desactivar simulador")
        }
      }
    }
  }
}
