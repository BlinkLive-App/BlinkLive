package com.raybandiscord.stream.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.raybandiscord.stream.R
import com.raybandiscord.stream.ui.theme.AppColors
import com.raybandiscord.stream.wearables.WearablesUiState

@Composable
fun HomeScreen(
    wearablesState: WearablesUiState,
    onConnectClick: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenSimulator: () -> Unit,
    onOpenRegistrationHelp: () -> Unit,
) {
  Box(
      modifier =
          Modifier.fillMaxSize()
              .background(
                  Brush.verticalGradient(
                      colors = listOf(Color(0xFF171C34), AppColors.Background, AppColors.Background),
                  ),
              )
              .safeDrawingPadding(),
  ) {
    Column(
        modifier =
            Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
      Spacer(modifier = Modifier.height(12.dp))

      // Icono principal
      Box(
          modifier =
              Modifier.size(84.dp)
                  .clip(RoundedCornerShape(24.dp))
                  .background(
                      Brush.linearGradient(
                          colors = listOf(Color(0xFF1B2436), Color(0xFF080C14)),
                      ),
                  ),
          contentAlignment = Alignment.Center,
      ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.size(124.dp),
        )
      }

      Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
            text = stringResource(R.string.app_name),
            color = AppColors.TextPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "Transmite en primera persona con tus Ray-Ban Meta Gen 3 en Discord móvil y OBS / PC por Wi-Fi.",
            color = AppColors.TextSecondary,
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
            lineHeight = 22.sp,
        )
      }

      // Tarjeta de preparación rápida
      Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(20.dp),
          color = AppColors.Surface,
          border = BorderStroke(1.dp, AppColors.CardStroke),
      ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          Text(
              text = "Antes de conectar (solo la primera vez)",
              color = AppColors.TextPrimary,
              fontSize = 15.sp,
              fontWeight = FontWeight.SemiBold,
          )
          SetupStepRow(
              icon = Icons.Outlined.CheckCircle,
              title = "Gafas emparejadas en Meta AI",
              subtitle = "Asegúrate de tener tus Ray-Ban Meta Gen 3 encendidas y cerca.",
          )
          SetupStepRow(
              icon = Icons.Outlined.Settings,
              title = "Activa el Modo Desarrollador",
              subtitle =
                  "En Meta AI ve a Ajustes → Información de la app, pulsa 5 veces sobre la versión y activa Modo Desarrollador.",
          )
          SetupStepRow(
              icon = Icons.Outlined.Cast,
              title = "Lista para Discord y OBS",
              subtitle =
                  "Una vez conectadas tendrás Modo Limpio para Discord Android y servidor Wi-Fi MJPEG para PC.",
          )
        }
      }

      Spacer(modifier = Modifier.height(4.dp))

      // Botón principal conectar
      Button(
          onClick = onConnectClick,
          enabled = wearablesState.canStartRegistration,
          modifier = Modifier.fillMaxWidth().height(56.dp),
          shape = RoundedCornerShape(16.dp),
          colors =
              ButtonDefaults.buttonColors(
                  containerColor = AppColors.Blurple,
                  contentColor = Color.White,
                  disabledContainerColor = AppColors.Card,
                  disabledContentColor = AppColors.TextMuted,
              ),
      ) {
        if (wearablesState.isRegistering) {
          CircularProgressIndicator(
              color = Color.White,
              strokeWidth = 2.5.dp,
              modifier = Modifier.size(22.dp),
          )
          Spacer(modifier = Modifier.width(12.dp))
          Text(
              text = "Esperando a Meta AI...",
              fontSize = 16.sp,
              fontWeight = FontWeight.SemiBold,
          )
        } else {
          Icon(
              imageVector = Icons.Rounded.Link,
              contentDescription = null,
              modifier = Modifier.size(22.dp),
          )
          Spacer(modifier = Modifier.width(10.dp))
          Text(
              text = "Conectar con Meta AI",
              fontSize = 16.sp,
              fontWeight = FontWeight.SemiBold,
          )
        }
      }

      if (!wearablesState.canRegister) {
        Text(
            text = "Concede los permisos de Bluetooth cuando Android los solicite para activar el botón.",
            color = AppColors.WarningAmber,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
        )
      }

      TextButton(onClick = onOpenRegistrationHelp) {
        Text(
            text = stringResource(R.string.registration_help_link),
            color = AppColors.TextSecondary,
            fontSize = 14.sp,
        )
      }

      OutlinedButton(
          onClick = onOpenGuide,
          modifier = Modifier.fillMaxWidth().height(50.dp),
          shape = RoundedCornerShape(14.dp),
          border = BorderStroke(1.dp, AppColors.CardStroke),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = AppColors.TextPrimary),
      ) {
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = "¿Cómo transmitir en Discord?", fontSize = 15.sp, fontWeight = FontWeight.Medium)
      }

      TextButton(onClick = onOpenSimulator) {
        Icon(
            imageVector = Icons.Outlined.BugReport,
            contentDescription = null,
            tint = AppColors.TextMuted,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "Probar con simulador (sin gafas)",
            color = AppColors.TextMuted,
            fontSize = 14.sp,
        )
      }
    }
  }
}

@Composable
private fun SetupStepRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
) {
  Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.Top,
  ) {
    Box(
        modifier =
            Modifier.size(34.dp)
                .clip(CircleShape)
                .background(AppColors.Blurple.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
      Icon(
          imageVector = icon,
          contentDescription = null,
          tint = AppColors.Blurple,
          modifier = Modifier.size(18.dp),
      )
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
          text = title,
          color = AppColors.TextPrimary,
          fontSize = 14.sp,
          fontWeight = FontWeight.SemiBold,
      )
      Text(
          text = subtitle,
          color = AppColors.TextSecondary,
          fontSize = 13.sp,
          lineHeight = 18.sp,
      )
    }
  }
}
