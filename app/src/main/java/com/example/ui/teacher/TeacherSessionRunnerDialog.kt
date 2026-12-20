package com.example.ui.teacher

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.HowToReg
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.ClassSession
import com.example.model.SessionStatus
import com.example.model.StudentProfile
import com.example.model.TrainingPlan
import com.example.ui.components.StatusBadge
import com.example.ui.theme.GoldContainer
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusModifiedBg
import com.example.ui.theme.StatusModifiedFg
import com.example.ui.theme.StatusScheduledBg
import com.example.ui.theme.StatusScheduledFg
import com.example.util.LimaTime

/**
 * 6-step operational runner for a training session:
 * 1) Inspect session header & status
 * 2) Inspect group roster
 * 3) Jump straight to attendance recording
 * 4) Inspect linked/matching TrainingPlan for the group and date
 * 5) Record session observations
 * 6) Start, finish, cancel (with mandatory reason), or reschedule (requesting approval for teachers,
 *    preserving history when applied by administrators)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TeacherSessionRunnerDialog(
    session: ClassSession,
    students: List<StudentProfile>,
    matchingPlan: TrainingPlan?,
    isAdmin: Boolean,
    onDismiss: () -> Unit,
    onOpenAttendance: () -> Unit,
    onUpdateStatus: (SessionStatus, String, String) -> Unit,
    onReschedule: (newDate: String, startMin: Int, endMin: Int, reason: String) -> Unit
) {
    var notes by remember(session.id) { mutableStateOf(session.notes) }
    var showCancelBox by remember(session.id) { mutableStateOf(false) }
    var cancelReason by remember(session.id) { mutableStateOf(session.cancelReason) }
    var showRescheduleBox by remember(session.id) { mutableStateOf(false) }
    var newDate by remember(session.id) { mutableStateOf(LimaTime.addDaysToDateStr(session.sessionDate, 1)) }
    var newStartHour by remember(session.id) { mutableStateOf("%02d:%02d".format((session.startMinutes / 60).toInt(), (session.startMinutes % 60).toInt())) }
    var newEndHour by remember(session.id) { mutableStateOf("%02d:%02d".format((session.endMinutes / 60).toInt(), (session.endMinutes % 60).toInt())) }
    var rescheduleReason by remember(session.id) { mutableStateOf("") }
    var validationError by remember(session.id) { mutableStateOf<String?>(null) }

    val roster = remember(students, session.groupId, session.participantUids) {
        students.filter { it.groupId == session.groupId || (it.userId.isNotBlank() && it.userId in session.participantUids) }
            .sortedBy { it.fullName.lowercase() }
    }
    val status = session.parsedStatus
    val (badgeBg, badgeFg) = when (status) {
        SessionStatus.SCHEDULED -> StatusScheduledBg to StatusScheduledFg
        SessionStatus.IN_PROGRESS -> StatusInProgressBg to StatusInProgressFg
        SessionStatus.FINISHED -> GoldContainer to NavyPrimary
        SessionStatus.MODIFIED -> StatusModifiedBg to StatusModifiedFg
        SessionStatus.CANCELLED -> StatusCancelledBg to StatusCancelledFg
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(session.groupName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "${LimaTime.formatSpanishDate(session.sessionDate)} · ${LimaTime.formatRange12h(session.startMinutes.toInt(), session.endMinutes.toInt())}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusBadge(status.spanishLabel, badgeBg, badgeFg)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Sede: ${session.facilityName.ifBlank { "Por definir" }} · Coach: ${session.coachName.ifBlank { "Asignado" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Step 2 & 3: Roster + Attendance shortcut
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Groups, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("Deportistas del grupo (${roster.size})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        }
                        if (roster.isEmpty()) {
                            Text("Sin deportistas vinculados aún.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            Text(
                                roster.joinToString(", ") { it.fullName }.take(260) + if (roster.size > 12) "…" else "",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (status != SessionStatus.CANCELLED) {
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onOpenAttendance()
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("session_runner_attendance_btn")
                            ) {
                                Icon(Icons.Default.HowToReg, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Registrar / revisar asistencia")
                            }
                        }
                    }
                }

                // Step 4: Linked / matching TrainingPlan
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.FitnessCenter, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("Plan de entrenamiento vinculado", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        }
                        if (matchingPlan != null) {
                            Text(matchingPlan.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("Objetivo: ${matchingPlan.objective}", style = MaterialTheme.typography.bodySmall)
                            Text("Duración: ${matchingPlan.durationMinutes} min · ${matchingPlan.blocks.size} bloque(s)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            Text("No hay un plan activo registrado para esta fecha y grupo.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                // Step 5: Session observations
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it; validationError = null },
                    label = { Text("Observaciones de la sesión") },
                    placeholder = { Text("Ej. Se completó bloque defensivo; buena participación.") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("session_runner_notes_input")
                )

                HorizontalDivider()

                // Step 6: Lifecycle actions
                Text("Acciones operativas", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (status == SessionStatus.SCHEDULED || status == SessionStatus.MODIFIED) {
                        Button(
                            onClick = { onUpdateStatus(SessionStatus.IN_PROGRESS, notes, "") },
                            modifier = Modifier.height(48.dp).testTag("session_runner_start_btn")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Iniciar")
                        }
                    }
                    if (status == SessionStatus.SCHEDULED || status == SessionStatus.IN_PROGRESS || status == SessionStatus.MODIFIED) {
                        Button(
                            onClick = { onUpdateStatus(SessionStatus.FINISHED, notes, "") },
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = Color.White),
                            modifier = Modifier.height(48.dp).testTag("session_runner_finish_btn")
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Finalizar")
                        }
                        OutlinedButton(
                            onClick = { showRescheduleBox = !showRescheduleBox; showCancelBox = false; validationError = null },
                            modifier = Modifier.height(48.dp).testTag("session_runner_reschedule_toggle_btn")
                        ) {
                            Icon(Icons.Default.EventRepeat, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isAdmin) "Reprogramar" else "Solicitar cambio")
                        }
                        OutlinedButton(
                            onClick = { showCancelBox = !showCancelBox; showRescheduleBox = false; validationError = null },
                            modifier = Modifier.height(48.dp).testTag("session_runner_cancel_toggle_btn")
                        ) {
                            Icon(Icons.Default.Cancel, contentDescription = null, tint = SportRed, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Cancelar", color = SportRed)
                        }
                    }
                }

                if (showCancelBox) {
                    OutlinedTextField(
                        value = cancelReason,
                        onValueChange = { cancelReason = it; validationError = null },
                        label = { Text("Motivo de cancelación (obligatorio) *") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("session_runner_cancel_reason_input")
                    )
                    Button(
                        onClick = {
                            if (cancelReason.trim().length < 2) {
                                validationError = "Indica el motivo antes de cancelar la sesión."
                            } else {
                                onUpdateStatus(SessionStatus.CANCELLED, notes, cancelReason)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SportRed, contentColor = Color.White),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("session_runner_confirm_cancel_btn")
                    ) {
                        Text("Confirmar cancelación")
                    }
                }

                if (showRescheduleBox) {
                    Text(
                        if (isAdmin) "Se creará una nueva sesión conservando el registro original en historial."
                        else "Se enviará una solicitud de cambio a administración para su aprobación.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = newDate,
                        onValueChange = { newDate = it; validationError = null },
                        label = { Text("Nueva fecha (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = newStartHour,
                            onValueChange = { newStartHour = it; validationError = null },
                            label = { Text("Inicio (HH:MM)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = newEndHour,
                            onValueChange = { newEndHour = it; validationError = null },
                            label = { Text("Fin (HH:MM)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = rescheduleReason,
                        onValueChange = { rescheduleReason = it; validationError = null },
                        label = { Text("Motivo de reprogramación *") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val startMin = parseHhMm(newStartHour)
                            val endMin = parseHhMm(newEndHour)
                            when {
                                !Regex("""\d{4}-\d{2}-\d{2}""").matches(newDate.trim()) ->
                                    validationError = "Usa formato de fecha YYYY-MM-DD."
                                startMin == null || endMin == null || startMin >= endMin ->
                                    validationError = "Horario inválido (usa HH:MM y asegúrate de que fin > inicio)."
                                rescheduleReason.trim().length < 3 ->
                                    validationError = "Indica un motivo de al menos 3 caracteres."
                                else -> onReschedule(newDate.trim(), startMin, endMin, rescheduleReason.trim())
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("session_runner_confirm_reschedule_btn")
                    ) {
                        Text(if (isAdmin) "Aplicar reprogramación" else "Enviar solicitud de cambio")
                    }
                }

                validationError?.let { err ->
                    Text(err, color = SportRed, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            if (status != SessionStatus.CANCELLED && notes.trim() != session.notes.trim()) {
                Button(
                    onClick = { onUpdateStatus(status, notes, session.cancelReason) },
                    modifier = Modifier.height(48.dp).testTag("session_runner_save_notes_btn")
                ) {
                    Text("Guardar notas")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                Text("Cerrar")
            }
        }
    )
}

private fun parseHhMm(raw: String): Int? {
    val parts = raw.trim().split(":")
    if (parts.size != 2) return null
    val h = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    if (h !in 0..23 || m !in 0..59) return null
    return h * 60 + m
}
