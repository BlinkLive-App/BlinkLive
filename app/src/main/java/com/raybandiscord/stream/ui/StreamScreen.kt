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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.CellTower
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

private val TwitchAccent = Color(0xFF9146FF)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StreamScreen(
    wearablesState: WearablesUiState,
    streamState: StreamUiState,
    hasUpdateAvailable: Boolean,
    onStartBroadcast: () -> Unit,
    onStopStream: () -> Unit,
    onEndSession: () -> Unit,
    onOpenTwitchSheet: () -> Unit,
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
    onOpenOnboarding: () -> Unit,
    onOpenSimulator: () -> Unit,
    onOpenDiscord: () -> Unit,
    onDisconnect: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onToggleEnglishSystem: () -> Unit,
    onOpenLanguageSheet: () -> Unit,
    onCheckUpdates: () -> Unit,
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
    val frame = streamState.currentFrame
    if (frame != null && !streamState.isPocketBlackoutMode) {
      Image(
          bitmap = frame.asImageBitmap(),
          contentDescription = null,
          contentScale = if (streamState.fillScreen) ContentScale.Crop else ContentScale.Fit,
          modifier =
              Modifier.fillMaxSize().graphicsLayer {
                rotationZ = streamState.rotationDegrees.toFloat()
                scaleX = if (streamState.isMirrored) -1f else 1f
              },
      )
    }

    // Modo Bolsillo / Pantalla Negra (OLED apagado o bloqueo en bolsillo)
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
              text = stringResource(R.string.stream_blackout_title),
              color = Color(0xFF4F545C),
              fontSize = 15.sp,
              fontWeight = FontWeight.SemiBold,
              textAlign = TextAlign.Center,
          )
          streamState.browserUrl?.let { url ->
            Text(text = url, color = Color(0xFF3E4249), fontSize = 14.sp)
          }
          Spacer(modifier = Modifier.height(14.dp))
          Text(
              text = stringResource(R.string.stream_blackout_hint),
              color = Color(0xFF43474F),
              fontSize = 13.sp,
              textAlign = TextAlign.Center,
          )
        }
      }
      return@Box
    }

    // Modo Limpio Discord Android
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
              text = stringResource(R.string.stream_clean_hint),
              color = Color.White,
              fontSize = 13.sp,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
          )
        }
      }
      return@Box
    }

    // Gradientes de legibilidad
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .height(155.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.76f), Color.Transparent),
                    ),
                ),
    )
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .height(250.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f)),
                    ),
                ),
    )

    Column(
        modifier =
            Modifier.fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
      // BARRA SUPERIOR (Estado + Herramientas + EN↔Sistema + Idioma + Update)
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
          StatusPill(
              deviceName = wearablesState.activeDeviceName,
              streamState = streamState,
          )

          Row(
              horizontalArrangement = Arrangement.spacedBy(0.dp),
              verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(onClick = onOpenTwitchSheet, modifier = Modifier.size(38.dp)) {
              Icon(
                  imageVector = Icons.Outlined.Headphones,
                  contentDescription = stringResource(R.string.twitch_sheet_title),
                  tint =
                      when {
                        streamState.isTwitchLive -> TwitchAccent
                        streamState.isChatConnected -> AppColors.LiveGreen
                        else -> Color.White
                      },
              )
            }
            Box {
              IconButton(onClick = onOpenWifiSheet, modifier = Modifier.size(38.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Wifi,
                    contentDescription = "Wi-Fi OBS",
                    tint = if (streamState.isWifiServerEnabled) AppColors.LiveGreen else Color.White,
                )
              }
              if (streamState.isWifiServerEnabled) {
                Box(
                    modifier =
                        Modifier.align(Alignment.TopEnd)
                            .padding(top = 4.dp, end = 4.dp)
                            .size(15.dp)
                            .clip(CircleShape)
                            .background(AppColors.LiveGreen),
                    contentAlignment = Alignment.Center,
                ) {
                  Text(
                      text = streamState.wifiClientCount.coerceAtMost(9).toString(),
                      color = Color.White,
                      fontSize = 9.sp,
                      fontWeight = FontWeight.Bold,
                  )
                }
              }
            }
            IconButton(onClick = { showVideoSettings = true }, modifier = Modifier.size(38.dp)) {
              Icon(imageVector = Icons.Outlined.Tune, contentDescription = null, tint = Color.White)
            }
            IconButton(onClick = onOpenOnboarding, modifier = Modifier.size(38.dp)) {
              Icon(
                  imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                  contentDescription = null,
                  tint = Color.White,
              )
            }
            IconButton(onClick = onDisconnect, modifier = Modifier.size(38.dp)) {
              Icon(
                  imageVector = Icons.Outlined.LinkOff,
                  contentDescription = null,
                  tint = AppColors.TextSecondary,
              )
            }
          }
        }

        // Segunda fila compacta: EN ↔ Sistema, 15 idiomas, Auto-update, Guía Discord, Simulador
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalAlignment = Alignment.CenterVertically,
          ) {
            OutlinedButton(
                onClick = onToggleEnglishSystem,
                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 2.dp),
                modifier = Modifier.height(30.dp),
                shape = RoundedCornerShape(9.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
            ) {
              Text(
                  text = stringResource(R.string.lang_toggle_en_sys),
                  fontSize = 11.sp,
                  fontWeight = FontWeight.SemiBold,
              )
            }
            IconButton(onClick = onOpenLanguageSheet, modifier = Modifier.size(30.dp)) {
              Icon(
                  imageVector = Icons.Outlined.Language,
                  contentDescription = stringResource(R.string.lang_sheet_title),
                  tint = AppColors.TextSecondary,
                  modifier = Modifier.size(18.dp),
              )
            }
            IconButton(onClick = onCheckUpdates, modifier = Modifier.size(30.dp)) {
              Icon(
                  imageVector = Icons.Outlined.SystemUpdate,
                  contentDescription = stringResource(R.string.update_button_short),
                  tint = if (hasUpdateAvailable) AppColors.LiveGreen else AppColors.TextSecondary,
                  modifier = Modifier.size(18.dp),
              )
            }
          }

          Row(
              horizontalArrangement = Arrangement.spacedBy(4.dp),
              verticalAlignment = Alignment.CenterVertically,
          ) {
            if (!streamState.isBatteryOptimizationIgnored) {
              OutlinedButton(
                  onClick = onRequestBatteryExemption,
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                  modifier = Modifier.height(30.dp),
                  shape = RoundedCornerShape(9.dp),
                  border = BorderStroke(1.dp, AppColors.WarningAmber.copy(alpha = 0.7f)),
                  colors =
                      ButtonDefaults.outlinedButtonColors(contentColor = AppColors.WarningAmber),
              ) {
                Icon(
                    imageVector = Icons.Outlined.BatterySaver,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.pocket_battery_banner_cta),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
              }
            }
            IconButton(onClick = onOpenSimulator, modifier = Modifier.size(30.dp)) {
              Icon(
                  imageVector = Icons.Outlined.BugReport,
                  contentDescription = null,
                  tint = AppColors.TextSecondary,
                  modifier = Modifier.size(18.dp),
              )
            }
          }
        }
      }

      // CENTRO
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
                text = stringResource(R.string.stream_paused_glasses),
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

      // DOCK INFERIOR: Twitch directo + Chat al oído + Discord + OBS
      Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        // Botón principal de Twitch Directo (siempre accesible en 1 toque)
        Button(
            onClick = onOpenTwitchSheet,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(16.dp),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor =
                        if (streamState.isTwitchLive) AppColors.DangerRed else TwitchAccent,
                    contentColor = Color.White,
                ),
        ) {
          Icon(
              imageVector = Icons.Rounded.CellTower,
              contentDescription = null,
              modifier = Modifier.size(22.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
              text =
                  if (streamState.isTwitchLiveOrConnecting) {
                    stringResource(R.string.stream_twitch_live_button)
                  } else {
                    stringResource(R.string.stream_emit_twitch_button)
                  },
              fontSize = 16.sp,
              fontWeight = FontWeight.SemiBold,
          )
        }

        if (streamState.isStreaming || streamState.hasStream) {
          Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            DockActionChip(
                icon = Icons.Outlined.Fullscreen,
                label = "Discord",
                onClick = onEnterCleanMode,
                modifier = Modifier.weight(1f),
            )
            DockActionChip(
                icon = Icons.Outlined.Headphones,
                label = stringResource(R.string.dock_chat),
                active = streamState.isChatConnected && streamState.chatTtsEnabled,
                onClick = onOpenTwitchSheet,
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
                label = stringResource(R.string.dock_mirror),
                active = streamState.isMirrored,
                onClick = onToggleMirror,
                modifier = Modifier.weight(1f),
            )
            DockActionChip(
                icon =
                    if (streamState.fillScreen) Icons.Rounded.AspectRatio
                    else Icons.Rounded.CropFree,
                label =
                    if (streamState.fillScreen) stringResource(R.string.dock_fill)
                    else stringResource(R.string.dock_fit),
                active = streamState.fillScreen,
                onClick = onToggleFillScreen,
                modifier = Modifier.weight(1f),
            )
            DockActionChip(
                icon = Icons.Rounded.Stop,
                label = stringResource(R.string.dock_stop),
                tint = AppColors.DangerRed,
                onClick = onStopStream,
                modifier = Modifier.weight(1f),
            )
          }
        } else {
          Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Button(
                onClick = onStartBroadcast,
                enabled = !streamState.isBusy,
                modifier = Modifier.weight(1.25f).height(48.dp),
                shape = RoundedCornerShape(14.dp),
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
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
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
                      else -> stringResource(R.string.session_connecting)
                    }
                Text(text = label, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
              } else {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.stream_start_button),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
              }
            }

            OutlinedButton(
                onClick = onOpenWifiSheet,
                modifier = Modifier.weight(0.9f).height(48.dp),
                shape = RoundedCornerShape(14.dp),
                border =
                    BorderStroke(
                        1.dp,
                        if (streamState.isWifiServerEnabled) AppColors.LiveGreen
                        else AppColors.CardStroke,
                    ),
                colors =
                    ButtonDefaults.outlinedButtonColors(
                        contentColor =
                            if (streamState.isWifiServerEnabled) AppColors.LiveGreen
                            else AppColors.TextPrimary,
                    ),
            ) {
              Icon(Icons.Outlined.Wifi, contentDescription = null, modifier = Modifier.size(17.dp))
              Spacer(modifier = Modifier.width(5.dp))
              Text(text = "OBS", fontSize = 13.sp, maxLines = 1)
            }

            OutlinedButton(
                onClick = if (streamState.hasSession) onEndSession else onOpenGuide,
                modifier = Modifier.weight(0.9f).height(48.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, AppColors.CardStroke),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = AppColors.TextPrimary),
            ) {
              if (!streamState.hasSession) {
                Icon(
                    Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(text = "Discord", fontSize = 13.sp, maxLines = 1)
              } else {
                Text(
                    text = stringResource(R.string.common_cancel),
                    fontSize = 13.sp,
                    maxLines = 1,
                )
              }
            }
          }
        }
      }
    }
  }

  if (streamState.showCameraPermissionDialog) {
    AlertDialog(
        onDismissRequest = onCancelCameraPermission,
        containerColor = AppColors.Surface,
        title = {
          Text("Meta AI", color = AppColors.TextPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
          Text(
              stringResource(R.string.error_camera_permission_denied),
              color = AppColors.TextSecondary,
              fontSize = 14.sp,
          )
        },
        confirmButton = {
          Button(
              onClick = onConfirmCameraPermission,
              colors = ButtonDefaults.buttonColors(containerColor = AppColors.Blurple),
          ) {
            Text("Meta AI")
          }
        },
        dismissButton = {
          TextButton(onClick = onCancelCameraPermission) {
            Text(stringResource(R.string.common_cancel), color = AppColors.TextSecondary)
          }
        },
    )
  }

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
            text = "Video & FPS",
            color = AppColors.TextPrimary,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          QualityChip("360p", streamState.selectedQuality == VideoQuality.LOW) {
            onSelectQuality(VideoQuality.LOW)
          }
          QualityChip("504p", streamState.selectedQuality == VideoQuality.MEDIUM) {
            onSelectQuality(VideoQuality.MEDIUM)
          }
          QualityChip("720p", streamState.selectedQuality == VideoQuality.HIGH) {
            onSelectQuality(VideoQuality.HIGH)
          }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          for (fps in listOf(15, 24, 30)) {
            QualityChip("$fps FPS", streamState.selectedFps == fps) { onSelectFps(fps) }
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
        streamState.isTwitchLive -> TwitchAccent
        streamState.isAutoReconnecting -> AppColors.WarningAmber
        streamState.isStreaming -> AppColors.DangerRed
        streamState.isStreamPaused -> AppColors.WarningAmber
        streamState.isSessionActive -> AppColors.LiveGreen
        else -> AppColors.TextMuted
      }
  val text =
      when {
        streamState.isAutoReconnecting ->
            stringResource(
                R.string.session_auto_reconnecting,
                streamState.autoReconnectAttempt.coerceAtLeast(1),
            )
        streamState.isTwitchLive -> stringResource(R.string.status_twitch_badge)
        streamState.isStreaming && streamState.videoWidth > 0 ->
            "${stringResource(R.string.status_live_badge)} · ${streamState.videoWidth}×${streamState.videoHeight} · ${streamState.measuredFps} FPS"
        streamState.isStreaming -> stringResource(R.string.status_live_badge)
        streamState.isStreamPaused -> stringResource(R.string.status_paused_badge)
        streamState.isSessionActive ->
            deviceName ?: stringResource(R.string.status_glasses_connected)
        streamState.isBusy -> stringResource(R.string.session_connecting)
        else -> deviceName ?: stringResource(R.string.status_ready)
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
      if (streamState.isBusy || streamState.isAutoReconnecting) {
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
              streamState.isAutoReconnecting ->
                  stringResource(
                      R.string.session_auto_reconnecting,
                      streamState.autoReconnectAttempt.coerceAtLeast(1),
                  )
              streamState.isBusy -> stringResource(R.string.session_connecting)
              hasActiveDevice -> deviceName ?: stringResource(R.string.stream_empty_ready_title)
              else -> stringResource(R.string.stream_empty_waiting_title)
            },
        color = AppColors.TextPrimary,
        fontSize = 18.sp,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
    )
    Text(
        text =
            if (hasActiveDevice) stringResource(R.string.stream_empty_ready_sub)
            else stringResource(R.string.stream_empty_waiting_sub),
        color = AppColors.TextSecondary,
        fontSize = 14.sp,
        textAlign = TextAlign.Center,
        lineHeight = 20.sp,
    )

    if (!hasActiveDevice && !streamState.isBusy) {
      TextButton(onClick = onOpenSimulator) {
        Text(
            stringResource(R.string.home_simulator_button),
            color = AppColors.Blurple,
            fontSize = 14.sp,
        )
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
              .padding(vertical = 9.dp, horizontal = 3.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(3.dp),
  ) {
    Icon(
        imageVector = icon,
        contentDescription = label,
        tint = tint,
        modifier = Modifier.size(19.dp),
    )
    Text(
        text = label,
        color = tint,
        fontSize = 10.sp,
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
            text =
                if (isDatApp) stringResource(R.string.error_glasses_app_update_required)
                else stringResource(R.string.error_app_outdated),
            color = AppColors.TextPrimary,
            fontSize = 12.sp,
        )
      }
      TextButton(onClick = onUpdateClick) {
        Text(
            stringResource(R.string.update_button_short),
            color = AppColors.WarningAmber,
            fontWeight = FontWeight.Bold,
        )
      }
    }
  }
}
