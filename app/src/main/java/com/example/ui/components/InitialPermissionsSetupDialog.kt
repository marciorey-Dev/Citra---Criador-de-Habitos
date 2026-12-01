package com.example.ui.components

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.calendar.CalendarContractSyncEngine
import com.example.notifications.AlarmHealthChecker
import com.example.notifications.DeviceOemFamily

@Composable
fun InitialPermissionsSetupDialog(
    onCalendarPermissionResult: (Boolean) -> Unit,
    onFinishSetup: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val report = rememberAlarmHealthReport()

    var hasCalendarPerm by remember {
        mutableStateOf(CalendarContractSyncEngine.hasCalendarPermissions(context))
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCalendarPerm = CalendarContractSyncEngine.hasCalendarPermissions(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {}

    val calendarLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results[Manifest.permission.READ_CALENDAR] == true &&
            results[Manifest.permission.WRITE_CALENDAR] == true
        hasCalendarPerm = granted
        onCalendarPermissionResult(granted)
    }

    val allEssentialReady = report.allAbsoluteClockOk && hasCalendarPerm

    AlertDialog(
        onDismissRequest = onFinishSetup,
        modifier = Modifier.testTag("initial_permissions_setup_dialog"),
        shape = RoundedCornerShape(24.dp),
        icon = {
            Icon(
                imageVector = Icons.Default.Security,
                contentDescription = "Permissões essenciais",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp)
            )
        },
        title = {
            Text(
                text = "Permissões para o Citra",
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Libere os acessos abaixo para alarmes, foco em segundo plano e Google Agenda funcionarem mesmo com o app fechado.",
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                PermissionSetupRow(
                    icon = Icons.Default.NotificationsActive,
                    title = "Notificações",
                    subtitle = if (report.areNotificationsEnabled) "Permitido" else "Necessário para lembretes e alertas",
                    granted = report.areNotificationsEnabled,
                    actionLabel = "Ativar",
                    testTag = "setup_perm_notifications",
                    onAction = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            AlarmHealthChecker.openNotificationSettings(context)
                        }
                    }
                )

                PermissionSetupRow(
                    icon = Icons.Default.Alarm,
                    title = "Alarmes Exatos",
                    subtitle = if (report.canScheduleExactAlarms) "Permitido no horário exato" else "Evita atrasos quando o aparelho está ocioso",
                    granted = report.canScheduleExactAlarms,
                    actionLabel = "Autorizar",
                    testTag = "setup_perm_exact_alarm",
                    onAction = { AlarmHealthChecker.openExactAlarmSettings(context) }
                )

                PermissionSetupRow(
                    icon = Icons.Default.BatteryChargingFull,
                    title = "Bateria Sem Restrições",
                    subtitle = if (report.isIgnoringBatteryOptimizations) "Protegido contra suspensão" else "Impede o sistema de encerrar alarmes no cache",
                    granted = report.isIgnoringBatteryOptimizations,
                    actionLabel = "Liberar",
                    testTag = "setup_perm_battery",
                    onAction = { AlarmHealthChecker.openBatteryOptimizationSettings(context) }
                )

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    PermissionSetupRow(
                        icon = Icons.Default.Fullscreen,
                        title = "Tela Cheia no Bloqueio",
                        subtitle = if (report.canUseFullScreenIntent) "Liberado para despertar na tela" else "Mostra o alarme sobre a tela bloqueada",
                        granted = report.canUseFullScreenIntent,
                        actionLabel = "Permitir",
                        testTag = "setup_perm_fullscreen",
                        onAction = { AlarmHealthChecker.openFullScreenIntentSettings(context) }
                    )
                }

                PermissionSetupRow(
                    icon = Icons.Default.CalendarMonth,
                    title = "Agenda / Google Calendário",
                    subtitle = if (hasCalendarPerm) "Sincronização liberada" else "Envia tarefas com prazo e mostra eventos",
                    granted = hasCalendarPerm,
                    actionLabel = "Conectar",
                    testTag = "setup_perm_calendar",
                    onAction = {
                        calendarLauncher.launch(
                            arrayOf(
                                Manifest.permission.READ_CALENDAR,
                                Manifest.permission.WRITE_CALENDAR
                            )
                        )
                    }
                )

                if (report.oemFamily != DeviceOemFamily.GENERIC) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Dica para ${report.oemFamily.displayName}",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                            Text(
                                text = AlarmHealthChecker.getOemTips(report.oemFamily).firstOrNull().orEmpty(),
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = { AlarmHealthChecker.openOemBackgroundSettings(context) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Abrir Início Automático / Bateria", fontSize = 11.5.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onFinishSetup,
                modifier = Modifier.testTag("setup_perm_done_btn")
            ) {
                Text(if (allEssentialReady) "Tudo pronto" else "Continuar")
            }
        },
        dismissButton = {
            if (!allEssentialReady) {
                TextButton(
                    onClick = onFinishSetup,
                    modifier = Modifier.testTag("setup_perm_later_btn")
                ) {
                    Text("Depois")
                }
            }
        }
    )
}

@Composable
private fun PermissionSetupRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    actionLabel: String,
    testTag: String,
    onAction: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (granted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (granted) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (granted) Icons.Default.CheckCircle else icon,
                contentDescription = title,
                tint = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!granted) {
                FilledTonalButton(
                    onClick = onAction,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag(testTag)
                ) {
                    Text(
                        text = actionLabel,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
