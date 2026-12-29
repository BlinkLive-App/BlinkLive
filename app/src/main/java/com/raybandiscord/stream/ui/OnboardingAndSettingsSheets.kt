package com.raybandiscord.stream.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.PhonelinkSetup
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.raybandiscord.stream.BuildConfig
import com.raybandiscord.stream.R
import com.raybandiscord.stream.i18n.AppLanguageManager
import com.raybandiscord.stream.ui.theme.AppColors
import com.raybandiscord.stream.update.AppUpdateUiState

/** Guía interactiva de bienvenida que se abre automáticamente la primera vez (y bajo demanda). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingSheet(
    isBatteryOptimizationIgnored: Boolean,
    onRequestBatteryExemption: () -> Unit,
    onFinish: () -> Unit,
) {
  ModalBottomSheet(
      onDismissRequest = onFinish,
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
            text = stringResource(R.string.onboarding_title),
            color = AppColors.TextPrimary,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = stringResource(R.string.onboarding_subtitle),
            color = AppColors.TextSecondary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
      }

      OnboardingCard(
          icon = Icons.Outlined.PhonelinkSetup,
          accent = AppColors.Blurple,
          title = stringResource(R.string.onboarding_step1_title),
          body = stringResource(R.string.onboarding_step1_body),
      )

      OnboardingCard(
          icon = Icons.Outlined.BatterySaver,
          accent = AppColors.LiveGreen,
          title = stringResource(R.string.onboarding_step2_title),
          body = stringResource(R.string.onboarding_step2_body),
          action = {
            if (isBatteryOptimizationIgnored) {
              Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = null,
                    tint = AppColors.LiveGreen,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.onboarding_step2_done),
                    color = AppColors.LiveGreen,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
              }
            } else {
              OutlinedButton(
                  onClick = onRequestBatteryExemption,
                  shape = RoundedCornerShape(10.dp),
                  border = BorderStroke(1.dp, AppColors.LiveGreen),
              ) {
                Text(
                    text = stringResource(R.string.pocket_battery_banner_cta),
                    color = AppColors.LiveGreen,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
              }
            }
          },
      )

      OnboardingCard(
          icon = Icons.Outlined.Headphones,
          accent = Color(0xFF9146FF),
          title = stringResource(R.string.onboarding_step3_title),
          body = stringResource(R.string.onboarding_step3_body),
      )

      Button(
          onClick = onFinish,
          modifier = Modifier.fillMaxWidth().height(52.dp),
          shape = RoundedCornerShape(15.dp),
          colors = ButtonDefaults.buttonColors(containerColor = AppColors.Blurple),
      ) {
        Text(
            text = stringResource(R.string.onboarding_finish_cta),
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
      }
    }
  }
}

@Composable
private fun OnboardingCard(
    icon: ImageVector,
    accent: Color,
    title: String,
    body: String,
    action: (@Composable () -> Unit)? = null,
) {
  Surface(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(16.dp),
      color = AppColors.Card,
      border = BorderStroke(1.dp, AppColors.CardStroke),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.Top,
      ) {
        Box(
            modifier =
                Modifier.size(36.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
          Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
              text = title,
              color = AppColors.TextPrimary,
              fontSize = 15.sp,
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
      if (action != null) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
          action()
        }
      }
    }
  }
}

/** Diálogo de auto-actualización en 1 toque bajo confirmación del usuario. */
@Composable
fun AppUpdateDialog(
    updateState: AppUpdateUiState,
    onConfirmInstall: () -> Unit,
    onDismiss: () -> Unit,
) {
  if (!updateState.showDialog) return

  AlertDialog(
      onDismissRequest = onDismiss,
      containerColor = AppColors.Surface,
      icon = {
        Icon(
            imageVector = Icons.Outlined.SystemUpdate,
            contentDescription = null,
            tint = AppColors.Blurple,
            modifier = Modifier.size(28.dp),
        )
      },
      title = {
        Text(
            text = stringResource(R.string.update_dialog_title),
            color = AppColors.TextPrimary,
            fontWeight = FontWeight.Bold,
        )
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          when {
            updateState.isChecking -> {
              Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                CircularProgressIndicator(
                    color = AppColors.Blurple,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = stringResource(R.string.update_checking),
                    color = AppColors.TextSecondary,
                    fontSize = 14.sp,
                )
              }
            }
            updateState.isDownloading -> {
              Text(
                  text =
                      stringResource(
                          R.string.update_downloading,
                          updateState.downloadProgressPercent,
                      ),
                  color = AppColors.TextPrimary,
                  fontSize = 14.sp,
              )
              LinearProgressIndicator(
                  progress = { (updateState.downloadProgressPercent / 100f).coerceIn(0f, 1f) },
                  modifier = Modifier.fillMaxWidth(),
                  color = AppColors.LiveGreen,
                  trackColor = AppColors.Card,
              )
            }
            updateState.availableUpdate != null -> {
              val info = updateState.availableUpdate
              Text(
                  text = stringResource(R.string.update_available_body, info.versionTag),
                  color = AppColors.TextPrimary,
                  fontSize = 14.sp,
              )
              if (info.releaseNotes.isNotBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 140.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = AppColors.Card,
                ) {
                  Text(
                      text = info.releaseNotes,
                      color = AppColors.TextSecondary,
                      fontSize = 12.sp,
                      modifier =
                          Modifier.verticalScroll(rememberScrollState()).padding(10.dp),
                  )
                }
              }
            }
            updateState.checkedUpToDate -> {
              Text(
                  text = stringResource(R.string.update_up_to_date, BuildConfig.VERSION_NAME),
                  color = AppColors.TextSecondary,
                  fontSize = 14.sp,
              )
            }
          }

          updateState.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
            Text(text = err, color = AppColors.DangerRed, fontSize = 13.sp)
          }
        }
      },
      confirmButton = {
        if (updateState.availableUpdate != null && !updateState.isDownloading && !updateState.isChecking) {
          Button(
              onClick = onConfirmInstall,
              colors = ButtonDefaults.buttonColors(containerColor = AppColors.LiveGreen),
          ) {
            Text(stringResource(R.string.update_install_cta), fontWeight = FontWeight.SemiBold)
          }
        }
      },
      dismissButton = {
        if (!updateState.isDownloading) {
          TextButton(onClick = onDismiss) {
            Text(
                text =
                    if (updateState.availableUpdate != null) stringResource(R.string.update_later_cta)
                    else stringResource(R.string.common_close),
                color = AppColors.TextSecondary,
            )
          }
        }
      },
  )
}

/** Selector completo de los 15 idiomas soportados + autodetección del sistema. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageSelectorSheet(
    currentOverrideTag: String,
    onSelectLanguageTag: (String) -> Unit,
    onDismiss: () -> Unit,
) {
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
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
          text = stringResource(R.string.lang_sheet_title),
          color = AppColors.TextPrimary,
          fontSize = 19.sp,
          fontWeight = FontWeight.Bold,
      )
      Spacer(modifier = Modifier.height(4.dp))

      LanguageOptionRow(
          label = stringResource(R.string.lang_system_default),
          badge = "AUTO",
          selected = currentOverrideTag.isBlank(),
          onClick = {
            onSelectLanguageTag("")
            onDismiss()
          },
      )

      for (lang in AppLanguageManager.SUPPORTED_LANGUAGES) {
        LanguageOptionRow(
            label = lang.nativeName,
            badge = lang.shortBadge,
            selected = currentOverrideTag.equals(lang.tag, ignoreCase = true),
            onClick = {
              onSelectLanguageTag(lang.tag)
              onDismiss()
            },
        )
      }
    }
  }
}

@Composable
private fun LanguageOptionRow(
    label: String,
    badge: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
  Surface(
      modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick),
      shape = RoundedCornerShape(12.dp),
      color = if (selected) AppColors.Blurple.copy(alpha = 0.2f) else AppColors.Card,
      border =
          BorderStroke(
              1.dp,
              if (selected) AppColors.Blurple else AppColors.CardStroke,
          ),
  ) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
            text = badge,
            color = if (selected) AppColors.Blurple else AppColors.TextMuted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = label,
            color = AppColors.TextPrimary,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
      }
      if (selected) {
        Icon(
            imageVector = Icons.Outlined.Check,
            contentDescription = null,
            tint = AppColors.Blurple,
            modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}
