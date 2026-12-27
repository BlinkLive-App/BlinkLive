package com.raybandiscord.stream.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.raybandiscord.stream.ui.theme.AppColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscordGuideSheet(onDismiss: () -> Unit) {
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
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Text(
          text = "Cómo transmitir en Discord Android",
          color = AppColors.TextPrimary,
          fontSize = 20.sp,
          fontWeight = FontWeight.Bold,
      )
      Text(
          text =
              "Discord móvil no permite cámaras virtuales externas sin root, pero puedes compartir únicamente esta app a pantalla completa y sin barras.",
          color = AppColors.TextSecondary,
          fontSize = 13.sp,
          lineHeight = 19.sp,
      )

      GuideStep(
          number = "1",
          title = "Activa el Modo Desarrollador en Meta AI",
          body = "Abre Meta AI → Ajustes → Información de la app → pulsa 5 veces en la versión → activa Modo Desarrollador.",
      )
      GuideStep(
          number = "2",
          title = "Inicia la transmisión en esta app",
          body = "Pulsa 'Iniciar transmisión' para ver el vídeo en vivo de tus Ray-Ban Meta Gen 3.",
      )
      GuideStep(
          number = "3",
          title = "Comparte solo esta app desde Discord",
          body =
              "Abre Discord, entra en tu canal de voz o llamada y pulsa 'Compartir pantalla'. En Android 14+ elige 'Una sola app' y selecciona 'RayBan Discord'.",
      )
      GuideStep(
          number = "4",
          title = "Activa el Modo Limpio",
          body =
              "Vuelve a 'RayBan Discord' y pulsa 'Modo Limpio Discord' para ocultar botones, barra de estado y notificaciones. ¡Tus amigos verán solo la cámara POV!",
      )

      Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(14.dp),
          color = AppColors.Card,
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
              text = "Consejo de audio",
              color = AppColors.LiveGreen,
              fontSize = 13.sp,
              fontWeight = FontWeight.SemiBold,
          )
          Text(
              text =
                  "En Discord móvil selecciona tus Ray-Ban Meta como dispositivo Bluetooth para hablar y escuchar directamente desde las gafas mientras compartes vídeo.",
              color = AppColors.TextSecondary,
              fontSize = 13.sp,
              lineHeight = 18.sp,
          )
        }
      }

      Spacer(modifier = Modifier.height(2.dp))

      Button(
          onClick = onDismiss,
          modifier = Modifier.fillMaxWidth().height(48.dp),
          shape = RoundedCornerShape(14.dp),
          colors = ButtonDefaults.buttonColors(containerColor = AppColors.Blurple),
      ) {
        Text("Entendido", fontWeight = FontWeight.SemiBold)
      }
    }
  }
}

@Composable
private fun GuideStep(number: String, title: String, body: String) {
  Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.Top,
  ) {
    Box(
        modifier = Modifier.size(28.dp).clip(CircleShape).background(AppColors.Blurple),
        contentAlignment = Alignment.Center,
    ) {
      Text(text = number, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
          text = title,
          color = AppColors.TextPrimary,
          fontSize = 14.sp,
          fontWeight = FontWeight.SemiBold,
      )
      Text(
          text = body,
          color = AppColors.TextSecondary,
          fontSize = 13.sp,
          lineHeight = 18.sp,
      )
    }
  }
}
