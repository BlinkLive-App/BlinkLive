package com.raybandiscord.stream.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meta.wearable.dat.camera.types.VideoQuality
import com.meta.wearable.dat.core.session.DeviceSessionState
import com.raybandiscord.stream.R
import com.raybandiscord.stream.stream.StreamUiState
import com.raybandiscord.stream.stream.StreamViewModel
import com.raybandiscord.stream.ui.theme.AppColors
import com.raybandiscord.stream.wearables.WearablesUiState
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StreamScreen(
    wearablesState: WearablesUiState,
    streamState: StreamUiState,
    onStartBroadcast: () -> Unit,
    onStopStream: () -> Unit,
    onEndSession: () -> Unit,
    onRotate: () -> Unit,
    onToggleMirror: () -> Unit,
    onToggleFillScreen: () -> Unit,
    onEnterCleanMode: () -> Unit,
    onExitCleanMode: () -> Unit,
    onExitBlackoutMode: () -> Unit,
    onSelectQuality: (VideoQuality) -> Unit,
    onSelectFps: (Int) -> Unit,
    onOpenWifiSheet: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenSimulator: () -> Unit,
    onOpenDiscord: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenFirmwareUpdate: () -> Unit,
    onOpenDatAppUpdate: () -> Unit,
    onConfirmCameraPermission: () -> Unit,
    onCancelCameraPermission: () -> Unit,
) {
  var showVideoSettings by remember { mutableStateOf(false) }
  var showCleanHint by remember { mutableStateOf(false) }

  LaunchedEffect(streamState.isCleanDiscordMode) {
    if (streamState.isCleanDiscordMode) {
      showCleanHint = true
      delay(2500L)
      showCleanHint = false
    } else {
      showCleanHint = false
    }
  }

  Box(
      modifier =
          Modifier.fillMaxSize()
              .background(Color.Black)
              .pointerInput(streamState.isCleanDiscordMode, streamState.isPocketBlackoutMode) {
                if (streamState.isCleanDiscordMode) {
                  detectTapGestures(onTap = { onExitCleanMode() })
                } else if (streamState.isPocketBlackoutMode) {
                  detectTapGestures(onDoubleTap = { onExitBlackoutMode() })
                }
              },
  ) {
    // Capa de vídeo de las gafas a pantalla completa
    val frame = streamState.currentFrame
    if (frame != null && !streamState.isPocketBlackoutMode) {
      Image(
          bitmap = frame.asImageBitmap(),
          contentDescription = "Vídeo en directo de Ray-Ban Meta",
          contentScale = if (streamState.fillScreen) ContentScale.Crop else ContentScale.Fit,
          modifier =
              Modifier.fillMaxSize().graphicsLayer {
                rotationZ = streamState.rotationDegrees.toFloat()
                scaleX = if (streamState.isMirrored) -1f else 1f
              },
      )
    }

    // Modo Pantalla Negra (ahorro OLED para OBS / Discord PC)
    if (streamState.isPocketBlackoutMode) {
      Box(
          modifier = Modifier.fillMaxSize().background(Color.Black).padding(32.dp),
          contentAlignment = Alignment.Center,
      ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text(
              text = "OBS / Wi-Fi activo",
              color = Color(0xFF4F545C),
              fontSize = 15.sp,
              fontWeight = FontWeight.SemiBold,
          )
          streamState.browserUrl?.let { url ->
            Text(text = url, color = Color(0xFF3E4249), fontSize = 14.sp)
          }
          Text(
              text = "${streamState.wifiClientCount} visor(es) conectado(s)",
              color = Color(0xFF35383E),
              fontSize = 13.sp,
          )
          Spacer(modifier = Modifier.height(14.dp))
          Text(
              text = "Toca dos veces para volver",
              color = Color(0xFF43474F),
              fontSize = 13.sp,
          )
        }
      }
      return@Box
    }

    // Modo Limpio para Discord Android (cero controles, aviso efímero)
    if (streamState.isCleanDiscordMode) {
      AnimatedVisibility(
          visible = showCleanHint,
          enter = fadeIn(),
          exit = fadeOut(),
          modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(28.dp),
      ) {
        Surface(
            color = Color.Black.copy(alpha = 0.65f),
            shape = RoundedCornerShape(50),
        ) {
          Text(
              text = "Toca la pantalla para mostrar controles",
              color = Color.White,
              fontSize = 13.sp,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
          )
        }
      }
      return@Box
    }

    // Gradientes sutiles arriba y abajo para legibilidad sobre el vídeo
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .height(140.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent),
                    ),
                ),
    )
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .height(220.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)),
                    ),
                ),
    )

    // Interfaz normal de control
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
      // BARRA SUPERIOR
      Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
      ) {
        StatusPill(
            deviceName = wearablesState.activeDeviceName,
            streamState = streamState,
        )

        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
          Box {
            IconButton(onClick = onOpenWifiSheet) {
              Icon(
                  imageVector = Icons.Outlined.Wifi,
                  contentDescription = "Servidor Wi-Fi OBS",
                  tint = if (streamState.isWifiServerEnabled) AppColors.LiveGreen else Color.White,
              )
            }
            if (streamState.isWifiServerEnabled) {
              Box(
                  modifier =
                      Modifier.align(Alignment.TopEnd)
                          .padding(top = 6.dp, end = 6.dp)
                          .size(16.dp)
                          .clip(CircleShape)
                          .background(AppColors.LiveGreen),
                  contentAlignment = Alignment.Center,
              ) {
                Text(
                    text = streamState.wifiClientCount.coerceAtMost(9).toString(),
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
              }
            }
          }
          IconButton(onClick = { showVideoSettings = true }) {
            Icon(
                imageVector = Icons.Outlined.Tune,
                contentDescription = "Calidad y FPS",
                tint = Color.White,
            )
          }
          IconButton(onClick = onOpenGuide) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                contentDescription = "Guía Discord",
                tint = Color.White,
            )
          }
          IconButton(onClick = onOpenSimulator) {
            Icon(
                imageVector = Icons.Outlined.BugReport,
                contentDescription = "Simulador",
                tint = AppColors.TextSecondary,
            )
          }
          IconButton(onClick = onDisconnect) {
            Icon(
                imageVector = Icons.Outlined.LinkOff,
                contentDescription = "Desconectar",
                tint = AppColors.TextSecondary,
            )
          }
        }
      }

      // CENTRO (cuando no hay imagen o hay aviso/pausa)
      Column(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        if (wearablesState.isFirmwareUpdateRequired || streamState.isDatAppUpdateRequired) {
          UpdateWarningBanner(
              isDatApp = streamState.isDatAppUpdateRequired,
              onUpdateClick = {
                if (streamState.isDatAppUpdateRequired) onOpenDatAppUpdate()
                else onOpenFirmwareUpdate()
              },
          )
        }

        if (streamState.isStreamPaused) {
          Surface(
              color = AppColors.Overlay,
              shape = RoundedCornerShape(14.dp),
              border = BorderStroke(1.dp, AppColors.WarningAmber.copy(alpha = 0.6f)),
          ) {
            Text(
                text = "Transmisión pausada desde las gafas.\nToca la patilla para reanudar.",
                color = AppColors.WarningAmber,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
          }
        } else if (frame == null) {
          CenterEmptyState(
              hasActiveDevice = wearablesState.hasActiveDevice,
              deviceName = wearablesState.activeDeviceName,
              streamState = streamState,
              onOpenSimulator = onOpenSimulator,
          )
        }
      }

      // DOCK INFERIOR
      Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (streamState.isStreaming || streamState.hasStream) {
          // Botón estrella: Modo Limpio para compartir en Discord móvil
          Button(
              onClick = onEnterCleanMode,
              modifier = Modifier.fillMaxWidth().height(54.dp),
              shape = RoundedCornerShape(16.dp),
              colors =
                  ButtonDefaults.buttonColors(
                      containerColor = AppColors.Blurple,
                      contentColor = Color.White,
                  ),
          ) {
            Icon(
                imageVector = Icons.Outlined.Fullscreen,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Modo Limpio Discord",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
          }

          // Controles rápidos de vídeo y salida
          Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            DockActionChip(
                icon = Icons.AutoMirrored.Outlined.OpenInNew,
                label = "Discord",
                onClick = onOpenDiscord,
                modifier = Modifier.weight(1f),
            )
            DockActionChip(
                icon = Icons.AutoMirrored.Outlined.RotateRight,
                label = "${streamState.rotationDegrees}°",
                onClick = onRotate,
                modifier = Modifier.weight(1f),
            )
            DockActionChip(
                icon = Icons.Outlined.Flip,
                label = "Espejo",
                active = streamState.isMirrored,
                onClick = onToggleMirror,
                modifier = Modifier.weight(1f),
            )
            DockActionChip(
                icon = if (streamState.fillScreen) Icons.Rounded.AspectRatio else Icons.Rounded.CropFree,
                label = if (streamState.fillScreen) "Rellenar" else "Ajustar",
                active = streamState.fillScreen,
                onClick = onToggleFillScreen,
                modifier = Modifier.weight(1f),
            )
            DockActionChip(
                icon = Icons.Rounded.Stop,
                label = "Parar",
                tint = AppColors.DangerRed,
                onClick = onStopStream,
                modifier = Modifier.weight(1f),
            )
          }
        } else {
          // Botón principal para arrancar transmisión en 1 toque
          Button(
              onClick = onStartBroadcast,
              enabled = !streamState.isBusy,
              modifier = Modifier.fillMaxWidth().height(56.dp),
              shape = RoundedCornerShape(16.dp),
              colors =
                  ButtonDefaults.buttonColors(
                      containerColor = AppColors.LiveGreen,
                      contentColor = Color.White,
                      disabledContainerColor = AppColors.Card,
                      disabledContentColor = AppColors.TextSecondary,
                  ),
          ) {
            if (streamState.isBusy) {
              CircularProgressIndicator(
                  color = Color.White,
                  strokeWidth = 2.5.dp,
                  modifier = Modifier.size(22.dp),
              )
              Spacer(modifier = Modifier.width(12.dp))
              val label =
                  when (streamState.sessionState) {
                    DeviceSessionState.STARTING ->
                        if (streamState.connectionAttempt > 1) {
                          stringResource(
                              R.string.session_retrying,
                              streamState.connectionAttempt,
                              StreamViewModel.MAX_CONNECTION_ATTEMPTS,
                          )
                        } else {
                          stringResource(R.string.session_connecting)
                        }
                    DeviceSessionState.STOPPING -> "Desconectando..."
                    else -> "Abriendo cámara..."
                  }
              Text(text = label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            } else {
              Icon(
                  imageVector = Icons.Rounded.PlayArrow,
                  contentDescription = null,
                  modifier = Modifier.size(24.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                  text = "Iniciar transmisión",
                  fontSize = 16.sp,
                  fontWeight = FontWeight.SemiBold,
              )
            }
          }

          Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            OutlinedButton(
                onClick = onOpenWifiSheet,
                modifier = Modifier.weight(1f).height(46.dp),
                shape = RoundedCornerShape(13.dp),
                border =
                    BorderStroke(
                        1.dp,
                        if (streamState.isWifiServerEnabled) AppColors.LiveGreen else AppColors.CardStroke,
                    ),
                colors =
                    ButtonDefaults.outlinedButtonColors(
                        contentColor =
                            if (streamState.isWifiServerEnabled) AppColors.LiveGreen
                            else AppColors.TextPrimary,
                    ),
            ) {
              Icon(Icons.Outlined.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                  text = if (streamState.isWifiServerEnabled) "OBS activo" else "Wi-Fi OBS",
                  fontSize = 14.sp,
                  maxLines = 1,
              )
            }
            if (streamState.hasSession) {
              val isConnecting = streamState.sessionState == DeviceSessionState.STARTING
              OutlinedButton(
                  onClick = onEndSession,
                  enabled = !streamState.isBusy || isConnecting,
                  modifier = Modifier.weight(1f).height(46.dp),
                  shape = RoundedCornerShape(13.dp),
                  border = BorderStroke(1.dp, AppColors.CardStroke),
                  colors = ButtonDefaults.outlinedButtonColors(contentColor = AppColors.TextSecondary),
              ) {
                Text(
                    text = if (isConnecting) "Cancelar" else "Cerrar sesión",
                    fontSize = 14.sp,
                    maxLines = 1,
                )
              }
            } else {
              OutlinedButton(
                  onClick = onOpenDiscord,
                  modifier = Modifier.weight(1f).height(46.dp),
                  shape = RoundedCornerShape(13.dp),
                  border = BorderStroke(1.dp, AppColors.CardStroke),
                  colors = ButtonDefaults.outlinedButtonColors(contentColor = AppColors.TextPrimary),
              ) {
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = "Abrir Discord", fontSize = 14.sp, maxLines = 1)
              }
            }
          }
        }
      }
    }
  }

  // Diálogo antes de saltar a Meta AI para pedir permiso de cámara
  if (streamState.showCameraPermissionDialog) {
    AlertDialog(
        onDismissRequest = onCancelCameraPermission,
        containerColor = AppColors.Surface,
        title = {
          Text("Permiso de cámara en Meta AI", color = AppColors.TextPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
          Text(
              "Para transmitir el vídeo de tus Ray-Ban Meta Gen 3 necesitamos abrir la app Meta AI y que aceptes el permiso de cámara.",
              color = AppColors.TextSecondary,
              fontSize = 14.sp,
          )
        },
        confirmButton = {
          Button(
              onClick = onConfirmCameraPermission,
              colors = ButtonDefaults.buttonColors(containerColor = AppColors.Blurple),
          ) {
            Text("Abrir Meta AI")
          }
        },
        dismissButton = {
          TextButton(onClick = onCancelCameraPermission) {
            Text("Cancelar", color = AppColors.TextSecondary)
          }
        },
    )
  }

  // Hoja de ajustes de vídeo (calidad + FPS)
  if (showVideoSettings) {
    ModalBottomSheet(
        onDismissRequest = { showVideoSettings = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AppColors.Surface,
    ) {
      Column(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
          verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Text(
            text = "Calidad y fotogramas",
            color = AppColors.TextPrimary,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "El vídeo viaja por Bluetooth desde las gafas al móvil. Si notas cortes, baja a Media o 15 FPS.",
            color = AppColors.TextSecondary,
            fontSize = 13.sp,
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Resolución", color = AppColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QualityChip("Baja 360p", streamState.selectedQuality == VideoQuality.LOW) {
              onSelectQuality(VideoQuality.LOW)
            }
            QualityChip("Media 504p", streamState.selectedQuality == VideoQuality.MEDIUM) {
              onSelectQuality(VideoQuality.MEDIUM)
            }
            QualityChip("Alta 720p", streamState.selectedQuality == VideoQuality.HIGH) {
              onSelectQuality(VideoQuality.HIGH)
            }
          }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Fotogramas por segundo (FPS)", color = AppColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (fps in listOf(15, 24, 30)) {
              QualityChip("$fps FPS", streamState.selectedFps == fps) { onSelectFps(fps) }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun QualityChip(label: String, selected: Boolean, onClick: () -> Unit) {
  FilterChip(
      selected = selected,
      onClick = onClick,
      label = { Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium) },
      colors =
          FilterChipDefaults.filterChipColors(
              selectedContainerColor = AppColors.Blurple,
              selectedLabelColor = Color.White,
              containerColor = AppColors.Card,
              labelColor = AppColors.TextSecondary,
          ),
      border =
          FilterChipDefaults.filterChipBorder(
              enabled = true,
              selected = selected,
              borderColor = AppColors.CardStroke,
              selectedBorderColor = AppColors.Blurple,
          ),
  )
}

@Composable
private fun StatusPill(deviceName: String?, streamState: StreamUiState) {
  val dotColor =
      when {
        streamState.isStreaming -> AppColors.DangerRed
        streamState.isStreamPaused -> AppColors.WarningAmber
        streamState.isSessionActive -> AppColors.LiveGreen
        else -> AppColors.TextMuted
      }
  val text =
      when {
        streamState.isStreaming && streamState.videoWidth > 0 ->
            "EN VIVO · ${streamState.videoWidth}×${streamState.videoHeight} · ${streamState.measuredFps} FPS"
        streamState.isStreaming -> "EN VIVO"
        streamState.isStreamPaused -> "PAUSADO"
        streamState.isSessionActive -> deviceName ?: "Gafas conectadas"
        streamState.isBusy -> "Conectando..."
        else -> deviceName ?: "Listo"
      }

  Surface(
      color = AppColors.Overlay,
      shape = RoundedCornerShape(50),
      border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
  ) {
    Row(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
      Text(
          text = text,
          color = Color.White,
          fontSize = 12.sp,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun CenterEmptyState(
    hasActiveDevice: Boolean,
    deviceName: String?,
    streamState: StreamUiState,
    onOpenSimulator: () -> Unit,
) {
  Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Box(
        modifier =
            Modifier.size(72.dp)
                .clip(CircleShape)
                .background(AppColors.Surface.copy(alpha = 0.9f)),
        contentAlignment = Alignment.Center,
    ) {
      if (streamState.isBusy) {
        CircularProgressIndicator(
            color = AppColors.Blurple,
            strokeWidth = 3.dp,
            modifier = Modifier.size(34.dp),
        )
      } else {
        Icon(
            imageVector = Icons.Rounded.Videocam,
            contentDescription = null,
            tint = if (hasActiveDevice) AppColors.LiveGreen else AppColors.TextMuted,
            modifier = Modifier.size(34.dp),
        )
      }
    }

    Text(
        text =
            when {
              streamState.isBusy -> "Estableciendo conexión con las gafas..."
              hasActiveDevice -> deviceName ?: "Ray-Ban Meta listas"
              else -> "Esperando tus Ray-Ban Meta"
            },
        color = AppColors.TextPrimary,
        fontSize = 18.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
    )
    Text(
        text =
            when {
              hasActiveDevice ->
                  "Pulsa 'Iniciar transmisión' para ver el vídeo en directo y activar el Modo Limpio para Discord o el servidor Wi-Fi para OBS."
              else ->
                  "Enciende y ponte tus gafas cerca del móvil. También puedes probar el flujo ahora mismo con el simulador."
            },
        color = AppColors.TextSecondary,
        fontSize = 14.sp,
        textAlign = TextAlign.Center,
        lineHeight = 20.sp,
    )

    if (!hasActiveDevice && !streamState.isBusy) {
      TextButton(onClick = onOpenSimulator) {
        Text("Abrir simulador sin gafas", color = AppColors.Blurple, fontSize = 14.sp)
      }
    }
  }
}

@Composable
private fun DockActionChip(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    tint: Color = Color.White,
) {
  val bg =
      when {
        tint == AppColors.DangerRed -> AppColors.DangerRed.copy(alpha = 0.22f)
        active -> AppColors.Blurple.copy(alpha = 0.85f)
        else -> Color.White.copy(alpha = 0.14f)
      }
  Column(
      modifier =
          modifier
              .clip(RoundedCornerShape(14.dp))
              .background(bg)
              .clickable(
                  interactionSource = remember { MutableInteractionSource() },
                  indication = null,
                  onClick = onClick,
              )
              .padding(vertical = 10.dp, horizontal = 4.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Icon(
        imageVector = icon,
        contentDescription = label,
        tint = tint,
        modifier = Modifier.size(20.dp),
    )
    Text(
        text = label,
        color = tint,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun UpdateWarningBanner(
    isDatApp: Boolean,
    onUpdateClick: () -> Unit,
) {
  Surface(
      color = AppColors.WarningAmber.copy(alpha = 0.16f),
      shape = RoundedCornerShape(16.dp),
      border = BorderStroke(1.dp, AppColors.WarningAmber.copy(alpha = 0.5f)),
  ) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
          imageVector = Icons.Rounded.Warning,
          contentDescription = null,
          tint = AppColors.WarningAmber,
          modifier = Modifier.size(24.dp),
      )
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = "Actualización necesaria",
            color = AppColors.WarningAmber,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text =
                if (isDatApp) "Actualiza el software de compatibilidad en tus gafas desde Meta AI."
                else "Hay una actualización de firmware disponible para tus Ray-Ban Meta.",
            color = AppColors.TextPrimary,
            fontSize = 12.sp,
        )
      }
      TextButton(onClick = onUpdateClick) {
        Text("Abrir", color = AppColors.WarningAmber, fontWeight = FontWeight.Bold)
      }
    }
  }
}
