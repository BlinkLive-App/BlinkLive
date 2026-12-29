package com.raybandiscord.stream.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.raybandiscord.stream.R
import com.raybandiscord.stream.chat.ChatConnectionStatus
import com.raybandiscord.stream.stream.StreamUiState
import com.raybandiscord.stream.twitch.TwitchPublishStatus
import com.raybandiscord.stream.ui.theme.AppColors

private val TwitchPurple = Color(0xFF9146FF)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TwitchLiveSheet(
    streamState: StreamUiState,
    onSaveConfig: (channel: String, streamKeyOrNull: String?, rtmpUrl: String) -> Unit,
    onClearKey: () -> Unit,
    onStartTwitchLive: () -> Unit,
    onStopTwitchLive: () -> Unit,
    onToggleMicMute: () -> Unit,
    onConnectChat: (String) -> Unit,
    onDisconnectChat: () -> Unit,
    onToggleChatTts: (Boolean) -> Unit,
    onTestChatVoice: (String) -> Unit,
    onEnterBlackoutMode: () -> Unit,
    onDismiss: () -> Unit,
) {
  var channelInput by remember(streamState.twitchChannel) { mutableStateOf(streamState.twitchChannel) }
  var keyInput by remember { mutableStateOf("") }
  var showKey by remember { mutableStateOf(false) }
  var showAdvancedRtmp by remember { mutableStateOf(false) }
  var rtmpUrlInput by remember(streamState.rtmpIngestUrl) { mutableStateOf(streamState.rtmpIngestUrl) }
  val testPhrase = stringResource(R.string.chat_test_voice_phrase)

  fun persistCurrentInputsIfNeeded() {
    val newKeyOrNull = keyInput.trim().takeIf { it.isNotEmpty() }
    onSaveConfig(channelInput, newKeyOrNull, rtmpUrlInput)
    if (newKeyOrNull != null) keyInput = ""
  }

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
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.twitch_sheet_title),
            color = AppColors.TextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = stringResource(R.string.twitch_sheet_subtitle),
            color = AppColors.TextSecondary,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
      }

      // Estado activo de emisión Twitch + control de micrófono
      if (streamState.isTwitchLiveOrConnecting) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = AppColors.Card,
            border = BorderStroke(1.dp, TwitchPurple.copy(alpha = 0.7f)),
        ) {
          Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalAlignment = Alignment.CenterVertically,
              ) {
                Box(
                    modifier =
                        Modifier.size(10.dp)
                            .clip(CircleShape)
                            .background(
                                if (streamState.isTwitchLive) AppColors.DangerRed
                                else AppColors.WarningAmber,
                            ),
                )
                val statusLabel =
                    when (streamState.twitchStatus) {
                      TwitchPublishStatus.LIVE ->
                          "${stringResource(R.string.status_twitch_badge)} · ${formatDuration(streamState.twitchLiveSeconds)}"
                      TwitchPublishStatus.RECONNECTING ->
                          stringResource(
                              R.string.session_auto_reconnecting,
                              streamState.twitchReconnectAttempt.coerceAtLeast(1),
                          )
                      else -> stringResource(R.string.session_connecting)
                    }
                Text(
                    text = statusLabel,
                    color = AppColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
              }
            }

            if (streamState.twitchStatus != TwitchPublishStatus.LIVE) {
              streamState.twitchErrorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                Text(
                    text = err,
                    color = AppColors.WarningAmber,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
              }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                  modifier = Modifier.weight(1f),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                    imageVector = if (streamState.isMicMuted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                    contentDescription = null,
                    tint = if (streamState.isMicMuted) AppColors.WarningAmber else AppColors.LiveGreen,
                    modifier = Modifier.size(18.dp),
                )
                val micText =
                    when {
                      streamState.isMicMuted -> stringResource(R.string.twitch_mic_muted)
                      streamState.usingBluetoothMic -> stringResource(R.string.twitch_mic_active_bt)
                      else -> stringResource(R.string.twitch_mic_active_phone)
                    }
                Text(text = micText, color = AppColors.TextSecondary, fontSize = 13.sp)
              }
              OutlinedButton(
                  onClick = onToggleMicMute,
                  shape = RoundedCornerShape(10.dp),
                  border = BorderStroke(1.dp, AppColors.CardStroke),
              ) {
                Text(
                    text =
                        if (streamState.isMicMuted) stringResource(R.string.twitch_unmute_toggle)
                        else stringResource(R.string.twitch_mute_toggle),
                    fontSize = 12.sp,
                )
              }
            }

            OutlinedButton(
                onClick = onEnterBlackoutMode,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, AppColors.CardStroke),
            ) {
              Icon(
                  imageVector = Icons.Outlined.DarkMode,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                  text = stringResource(R.string.stream_blackout_title),
                  fontSize = 12.sp,
              )
            }
          }
        }

        Button(
            onClick = onStopTwitchLive,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = AppColors.DangerRed),
        ) {
          Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(22.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text(
              text = stringResource(R.string.twitch_stop_live_cta),
              fontSize = 15.sp,
              fontWeight = FontWeight.SemiBold,
          )
        }
      } else {
        // Configuración sencilla de Canal + Stream Key
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = AppColors.Card,
            border = BorderStroke(1.dp, AppColors.CardStroke),
        ) {
          Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            OutlinedTextField(
                value = channelInput,
                onValueChange = { channelInput = it },
                label = { Text(stringResource(R.string.twitch_channel_label)) },
                placeholder = { Text(stringResource(R.string.twitch_channel_placeholder)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = textFieldColors(),
            )

            OutlinedTextField(
                value = keyInput,
                onValueChange = { keyInput = it },
                label = { Text(stringResource(R.string.twitch_key_label)) },
                placeholder = {
                  Text(
                      if (streamState.hasSavedStreamKey) "••••••••••••••••••••"
                      else stringResource(R.string.twitch_key_placeholder),
                  )
                },
                singleLine = true,
                visualTransformation =
                    if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                  IconButton(onClick = { showKey = !showKey }) {
                    Icon(
                        imageVector =
                            if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = null,
                        tint = AppColors.TextSecondary,
                    )
                  }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = textFieldColors(),
            )

            if (streamState.hasSavedStreamKey) {
              Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                    text = stringResource(R.string.twitch_key_saved_hint),
                    color = AppColors.LiveGreen,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onClearKey) {
                  Text(
                      text = stringResource(R.string.twitch_clear_key),
                      color = AppColors.TextMuted,
                      fontSize = 12.sp,
                  )
                }
              }
            }

            TextButton(onClick = { showAdvancedRtmp = !showAdvancedRtmp }) {
              Text(
                  text = stringResource(R.string.twitch_advanced_rtmp),
                  color = AppColors.TextSecondary,
                  fontSize = 12.sp,
              )
            }

            if (showAdvancedRtmp) {
              OutlinedTextField(
                  value = rtmpUrlInput,
                  onValueChange = { rtmpUrlInput = it },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth(),
                  colors = textFieldColors(),
              )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
              OutlinedButton(
                  onClick = { persistCurrentInputsIfNeeded() },
                  shape = RoundedCornerShape(10.dp),
                  border = BorderStroke(1.dp, AppColors.CardStroke),
              ) {
                Text(stringResource(R.string.twitch_save_button), fontSize = 13.sp)
              }
            }
          }
        }

        streamState.twitchErrorMessage?.takeIf { it.isNotBlank() }?.let { err ->
          Text(text = err, color = AppColors.DangerRed, fontSize = 13.sp)
        }

        val canEmit = streamState.hasSavedStreamKey || keyInput.isNotBlank()
        Button(
            onClick = {
              persistCurrentInputsIfNeeded()
              onStartTwitchLive()
            },
            enabled = canEmit,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(16.dp),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = TwitchPurple,
                    contentColor = Color.White,
                    disabledContainerColor = AppColors.Card,
                    disabledContentColor = AppColors.TextMuted,
                ),
        ) {
          Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(24.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text(
              text = stringResource(R.string.twitch_go_live_cta),
              fontSize = 16.sp,
              fontWeight = FontWeight.SemiBold,
          )
        }
      }

      // SECCIÓN: CHAT DE TWITCH AL OÍDO (TTS EN GAFAS)
      Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(16.dp),
          color = AppColors.Card,
          border = BorderStroke(1.dp, AppColors.CardStroke),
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
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                  text = stringResource(R.string.chat_tts_section_title),
                  color = AppColors.TextPrimary,
                  fontSize = 15.sp,
                  fontWeight = FontWeight.SemiBold,
              )
              Text(
                  text = stringResource(R.string.chat_tts_section_sub),
                  color = AppColors.TextSecondary,
                  fontSize = 12.sp,
                  lineHeight = 16.sp,
              )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = streamState.chatTtsEnabled,
                onCheckedChange = onToggleChatTts,
                colors =
                    SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = AppColors.LiveGreen,
                    ),
            )
          }

          Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            val chatConnected = streamState.isChatConnected
            OutlinedButton(
                onClick = {
                  if (chatConnected) {
                    onDisconnectChat()
                  } else {
                    persistCurrentInputsIfNeeded()
                    onConnectChat(channelInput)
                  }
                },
                enabled = chatConnected || channelInput.isNotBlank() || streamState.twitchChannel.isNotBlank(),
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(11.dp),
                border =
                    BorderStroke(
                        1.dp,
                        if (chatConnected) AppColors.LiveGreen else AppColors.CardStroke,
                    ),
            ) {
              Icon(
                  imageVector = Icons.Outlined.GraphicEq,
                  contentDescription = null,
                  modifier = Modifier.size(17.dp),
                  tint = if (chatConnected) AppColors.LiveGreen else AppColors.TextPrimary,
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                  text =
                      if (chatConnected) stringResource(R.string.chat_disconnect_button)
                      else stringResource(R.string.chat_connect_button),
                  fontSize = 13.sp,
              )
            }

            OutlinedButton(
                onClick = { onTestChatVoice(testPhrase) },
                shape = RoundedCornerShape(11.dp),
                border = BorderStroke(1.dp, AppColors.CardStroke),
            ) {
              Icon(
                  imageVector = Icons.AutoMirrored.Outlined.VolumeUp,
                  contentDescription = null,
                  modifier = Modifier.size(17.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(text = stringResource(R.string.chat_test_voice_button), fontSize = 13.sp)
            }
          }

          if (streamState.chatStatus == ChatConnectionStatus.CONNECTED) {
            Text(
                text = stringResource(R.string.chat_status_connected, streamState.twitchChannel),
                color = AppColors.LiveGreen,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
          } else if (streamState.chatStatus == ChatConnectionStatus.RECONNECTING) {
            Text(
                text = stringResource(R.string.chat_status_reconnecting),
                color = AppColors.WarningAmber,
                fontSize = 12.sp,
            )
          }

          // Vista rápida de los últimos mensajes recibidos
          Surface(
              modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp, max = 160.dp),
              shape = RoundedCornerShape(12.dp),
              color = AppColors.Background,
          ) {
            if (streamState.chatMessages.isEmpty()) {
              Box(modifier = Modifier.padding(12.dp), contentAlignment = Alignment.CenterStart) {
                Text(
                    text = stringResource(R.string.chat_empty_messages),
                    color = AppColors.TextMuted,
                    fontSize = 12.sp,
                )
              }
            } else {
              Column(
                  modifier =
                      Modifier.fillMaxWidth()
                          .verticalScroll(rememberScrollState())
                          .padding(10.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                for (msg in streamState.chatMessages.takeLast(8)) {
                  Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "${msg.author}:",
                        color = TwitchPurple,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = msg.text,
                        color = AppColors.TextPrimary,
                        fontSize = 12.sp,
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun textFieldColors() =
    OutlinedTextFieldDefaults.colors(
        focusedTextColor = AppColors.TextPrimary,
        unfocusedTextColor = AppColors.TextPrimary,
        focusedBorderColor = AppColors.Blurple,
        unfocusedBorderColor = AppColors.CardStroke,
        focusedLabelColor = AppColors.Blurple,
        unfocusedLabelColor = AppColors.TextSecondary,
    )

private fun formatDuration(totalSeconds: Long): String {
  val hrs = totalSeconds / 3600
  val mins = (totalSeconds % 3600) / 60
  val secs = totalSeconds % 60
  return if (hrs > 0) {
    "%d:%02d:%02d".format(hrs, mins, secs)
  } else {
    "%02d:%02d".format(mins, secs)
  }
}
