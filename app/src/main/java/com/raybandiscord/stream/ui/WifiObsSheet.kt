package com.raybandiscord.stream.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.raybandiscord.stream.stream.StreamUiState
import com.raybandiscord.stream.ui.theme.AppColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WifiObsSheet(
    streamState: StreamUiState,
    onToggleServer: () -> Unit,
    onRefreshIp: () -> Unit,
    onJpegQualityChange: (Int) -> Unit,
    onEnterBlackoutMode: () -> Unit,
    onDismiss: () -> Unit,
) {
  val context = LocalContext.current

  LaunchedEffect(Unit) { onRefreshIp() }

  ModalBottomSheet(
      onDismissRequest = onDismiss,
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = AppColors.Surface,
  ) {
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
              text = "Servidor Wi-Fi para OBS / PC",
              color = AppColors.TextPrimary,
              fontSize = 19.sp,
              fontWeight = FontWeight.Bold,
          )
          Text(
              text = "Emite MJPEG por tu red local sin cables ni internet.",
              color = AppColors.TextSecondary,
              fontSize = 13.sp,
          )
        }
        Switch(
            checked = streamState.isWifiServerEnabled,
            onCheckedChange = { onToggleServer() },
            colors =
                SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = AppColors.LiveGreen,
                ),
        )
      }

      if (streamState.isWifiServerEnabled) {
        val browserUrl = streamState.browserUrl
        val mjpegUrl = streamState.mjpegStreamUrl

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = AppColors.Card,
            border = BorderStroke(1.dp, AppColors.LiveGreen.copy(alpha = 0.5f)),
        ) {
          Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                  text =
                      if (browserUrl != null)
                          "Activo · ${streamState.wifiClientCount} visor(es) conectado(s)"
                      else "Sin IP Wi-Fi detectada",
                  color = if (browserUrl != null) AppColors.LiveGreen else AppColors.WarningAmber,
                  fontSize = 13.sp,
                  fontWeight = FontWeight.SemiBold,
              )
              IconButton(onClick = onRefreshIp, modifier = Modifier.size(28.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = "Actualizar IP",
                    tint = AppColors.TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
              }
            }

            if (browserUrl != null && mjpegUrl != null) {
              CopyUrlRow(
                  label = "OBS (Fuente Navegador) / PC",
                  url = browserUrl,
                  onCopy = { copyToClipboard(context, "URL OBS", browserUrl) },
              )
              CopyUrlRow(
                  label = "Stream MJPEG directo (VLC / FFmpeg)",
                  url = mjpegUrl,
                  onCopy = { copyToClipboard(context, "URL MJPEG", mjpegUrl) },
              )
            } else {
              Text(
                  text = "Conecta el móvil y tu PC al mismo Wi-Fi (o activa el punto de acceso del móvil) y pulsa actualizar.",
                  color = AppColors.TextSecondary,
                  fontSize = 12.sp,
              )
            }
          }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
                text = "Calidad JPEG (red Wi-Fi)",
                color = AppColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = "${streamState.jpegQuality}%",
                color = AppColors.Blurple,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
          }
          Slider(
              value = streamState.jpegQuality.toFloat(),
              onValueChange = { onJpegQualityChange(it.toInt()) },
              valueRange = 50f..90f,
              steps = 7,
              colors =
                  SliderDefaults.colors(
                      thumbColor = AppColors.Blurple,
                      activeTrackColor = AppColors.Blurple,
                  ),
          )
        }

        OutlinedButton(
            onClick = {
              onEnterBlackoutMode()
              onDismiss()
            },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, AppColors.CardStroke),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = AppColors.TextPrimary),
        ) {
          Icon(
              imageVector = Icons.Outlined.DarkMode,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text("Modo Pantalla Negra (ahorro OBS)", fontSize = 14.sp)
        }
      }

      // Guía rápida OBS → Discord PC
      Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(16.dp),
          color = AppColors.Card,
      ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
              text = "Cómo llevarlo a Discord de PC con OBS",
              color = AppColors.TextPrimary,
              fontSize = 14.sp,
              fontWeight = FontWeight.SemiBold,
          )
          Text(
              text =
                  "1. Conecta el móvil y el PC al mismo Wi-Fi.\n" +
                      "2. Activa el interruptor de arriba y copia la URL de OBS.\n" +
                      "3. En OBS añade Fuentes → Navegador y pega la URL.\n" +
                      "4. Pulsa 'Iniciar cámara virtual' en OBS.\n" +
                      "5. En Discord PC elige 'OBS Virtual Camera' como cámara.",
              color = AppColors.TextSecondary,
              fontSize = 13.sp,
              lineHeight = 19.sp,
          )
        }
      }

      Button(
          onClick = onDismiss,
          modifier = Modifier.fillMaxWidth().height(48.dp),
          shape = RoundedCornerShape(14.dp),
          colors = ButtonDefaults.buttonColors(containerColor = AppColors.Blurple),
      ) {
        Text("Listo", fontWeight = FontWeight.SemiBold)
      }
    }
  }
}

@Composable
private fun CopyUrlRow(
    label: String,
    url: String,
    onCopy: () -> Unit,
) {
  Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(text = label, color = AppColors.TextSecondary, fontSize = 11.sp)
      Text(
          text = url,
          color = AppColors.TextPrimary,
          fontSize = 14.sp,
          fontFamily = FontFamily.Monospace,
          fontWeight = FontWeight.Medium,
      )
    }
    IconButton(onClick = onCopy) {
      Icon(
          imageVector = Icons.Outlined.ContentCopy,
          contentDescription = "Copiar",
          tint = AppColors.Blurple,
          modifier = Modifier.size(20.dp),
      )
    }
  }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
  val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
  clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
  Toast.makeText(context, "Copiado: $text", Toast.LENGTH_SHORT).show()
}
