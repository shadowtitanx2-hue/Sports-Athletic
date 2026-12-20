package com.example.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.HowToReg
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Today
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AccountStatus
import com.example.model.ChangeRequestStatus
import com.example.model.DeliveryStatus
import com.example.model.EnrollmentStatus
import com.example.model.SessionStatus
import com.example.model.UiState
import com.example.model.UserRole
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusBadge
import com.example.ui.publicsite.rememberPrefersReducedMotion
import com.example.ui.theme.BasketballOrange
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusScheduledBg
import com.example.ui.theme.StatusScheduledFg
import com.example.util.ExportReportSpec
import com.example.util.ExternalIntentHelper
import com.example.util.LimaTime
import com.example.util.ReportExportHelper
import com.example.viewmodel.AcademySessionViewModel

@Composable
fun AdminReportsAndUsersScreen(
    vm: AcademySessionViewModel,
    initialTab: Int = 0,
    onOpenReportsCenter: (() -> Unit)? = null
) {
    var tab by remember(initialTab) { mutableIntStateOf(initialTab) } // 0 = Resumen, 1 = Usuarios/Invitaciones, 2 = Solicitudes Profesores
    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Resumen") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Usuarios") })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Cambios") })
        }
        when (tab) {
            0 -> AdminSummaryReportsTab(vm, onOpenReportsCenter)
            1 -> AdminUsersTab(vm)
            2 -> AdminChangeRequestsTab(vm)
        }
    }
}

@Composable
private fun AdminSummaryReportsTab(
    vm: AcademySessionViewModel,
    onOpenReportsCenter: (() -> Unit)? = null
) {
    val reducedMotion = rememberPrefersReducedMotion()
    val usersState by vm.allUsersState.collectAsStateWithLifecycle()
    val groupsState by vm.groupsState.collectAsStateWithLifecycle()
    val sessionsState by vm.sessionsState.collectAsStateWithLifecycle()
    val attendanceState by vm.attendanceState.collectAsStateWithLifecycle()
    val deliveriesState by vm.deliveriesState.collectAsStateWithLifecycle()
    val enrollmentsState by vm.enrollmentsState.collectAsStateWithLifecycle()
    val evaluationsState by vm.expansion.evaluationsState.collectAsStateWithLifecycle()
    val auditState by vm.auditLogsState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val users = (usersState as? UiState.Success)?.data ?: emptyList()
    val groups = (groupsState as? UiState.Success)?.data ?: emptyList()
    val sessions = (sessionsState as? UiState.Success)?.data ?: emptyList()
    val attendance = (attendanceState as? UiState.Success)?.data ?: emptyList()
    val deliveries = (deliveriesState as? UiState.Success)?.data ?: emptyList()
    val enrollments = (enrollmentsState as? UiState.Success)?.data ?: emptyList()
    val evaluations = (evaluationsState as? UiState.Success)?.data ?: emptyList()
    val auditLogs = (auditState as? UiState.Success)?.data ?: emptyList()

    val today = LimaTime.todayDateStr()
    val todaySessions = sessions.count { it.sessionDate == today && it.parsedStatus != SessionStatus.CANCELLED }
    val activeTeachers = users.count { it.parsedRole == UserRole.TEACHER && it.parsedStatus == AccountStatus.ACTIVE }
    val activeStudents = users.count { it.parsedRole == UserRole.STUDENT && it.parsedStatus == AccountStatus.ACTIVE }
    val newEnrollments = enrollments.count { it.parsedStatus == EnrollmentStatus.NEW }
    val pendingMandatory = deliveries.count { it.requiresAck && it.parsedStatus != DeliveryStatus.CONFIRMED }

    val roleSlices = remember(users) {
        listOf(
            AdminChartSlice("Alumnos", users.count { it.parsedRole == UserRole.STUDENT }, GoldAccent),
            AdminChartSlice("Profesores", users.count { it.parsedRole == UserRole.TEACHER }, Color(0xFF38BDF8)),
            AdminChartSlice("Admins", users.count { it.parsedRole.isAdminAccess }, SportRed),
            AdminChartSlice("Invitados", users.count { it.parsedRole == UserRole.GUEST }, Color(0xFF94A3B8))
        )
    }

    val enrollmentBars = remember(enrollments) {
        listOf(
            AdminChartSlice("Nuevas", enrollments.count { it.parsedStatus == EnrollmentStatus.NEW }, SportRed),
            AdminChartSlice("En revisión", enrollments.count { it.parsedStatus == EnrollmentStatus.IN_REVIEW }, GoldAccent),
            AdminChartSlice("Aprobadas", enrollments.count { it.parsedStatus == EnrollmentStatus.APPROVED }, Color(0xFF16A34A)),
            AdminChartSlice("Espera", enrollments.count { it.parsedStatus == EnrollmentStatus.WAITLIST }, Color(0xFF2563EB)),
            AdminChartSlice("Rechazadas", enrollments.count { it.parsedStatus == EnrollmentStatus.REJECTED }, Color(0xFF64748B))
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            AdminSectionHeader(
                eyebrow = "Analítica y Reportes",
                title = "Indicadores Reales en Vivo",
                subtitle = "Cuentas, grupos, asistencia e inscripciones en tiempo real"
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                AdminStatCard("Clases Hoy", todaySessions, "Sesiones activas", Icons.Default.Today, Color(0xFF22C55E), 0, reducedMotion, Modifier.weight(1f))
                AdminStatCard("Grupos", groups.size, "Equipos activos", Icons.Default.Groups, Color(0xFF38BDF8), 1, reducedMotion, Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                AdminStatCard("Profesores Activos", activeTeachers, "Entrenadores", Icons.Default.People, BasketballOrange, 2, reducedMotion, Modifier.weight(1f))
                AdminStatCard("Alumnos Activos", activeStudents, "Atletas registrados", Icons.Default.School, GoldAccent, 3, reducedMotion, Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                AdminStatCard("Inscripciones Nuevas", newEnrollments, "${enrollments.size} totales", Icons.Default.HowToReg, SportRed, 4, reducedMotion, Modifier.weight(1f))
                AdminStatCard("Lecturas Pendientes", pendingMandatory, "Confirmación 5s", Icons.Default.Campaign, Color(0xFFA855F7), 5, reducedMotion, Modifier.weight(1f))
            }
        }
        item {
            AdminAnimatedDonutChart(
                title = "Distribución de Cuentas por Rol",
                subtitle = "Total cuentas registradas: ${users.size}",
                slices = roleSlices,
                reducedMotion = reducedMotion
            )
        }
        item {
            AdminAnimatedBarChart(
                title = "Estado de Solicitudes de Inscripción",
                subtitle = "Embudo real de postulantes (${enrollments.size})",
                bars = enrollmentBars,
                reducedMotion = reducedMotion
            )
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Exportar Reportes Institucionales", style = MaterialTheme.typography.titleMedium)
                    Text("Exporta en PDF real, Excel (.xlsx) o resumen CSV para archivar o compartir.", style = MaterialTheme.typography.bodyMedium)
                    if (onOpenReportsCenter != null) {
                        Button(
                            onClick = onOpenReportsCenter,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("open_reports_center_button")
                        ) {
                            Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Abrir Centro de Reportes (9 tipos · PDF/CSV/XLSX)")
                        }
                    }

                    val exportOperational: (Boolean) -> Unit = { asPdf ->
                        val spec = ExportReportSpec(
                            filePrefix = "reporte_operativo_$today",
                            title = "Resumen Operativo Institucional",
                            subtitle = "Generado por ${vm.currentUser.fullName} · $today",
                            sheetName = "Operativo",
                            headers = listOf("Indicador", "Valor"),
                            rows = listOf(
                                listOf("Clases Hoy", todaySessions.toString()),
                                listOf("Grupos Activos", groups.size.toString()),
                                listOf("Profesores Activos", activeTeachers.toString()),
                                listOf("Alumnos Activos", activeStudents.toString()),
                                listOf("Registros de Asistencia", attendance.size.toString()),
                                listOf("Evaluaciones Deportivas", evaluations.size.toString()),
                                listOf("Inscripciones Totales", enrollments.size.toString())
                            )
                        )
                        val res = if (asPdf) ReportExportHelper.exportAndSharePdf(context, spec) else ReportExportHelper.exportAndShareXlsx(context, spec)
                        res.onFailure { vm.reportActionMessage(it.localizedMessage ?: "Error al exportar") }
                    }

                    val exportAttendanceAll: (Boolean) -> Unit = { asPdf ->
                        val spec = ExportReportSpec(
                            filePrefix = "asistencia_academia_$today",
                            title = "Registro Global de Asistencia",
                            subtitle = "Total: ${attendance.size} registros · $today",
                            sheetName = "Asistencia",
                            headers = listOf("Fecha", "Alumno", "Grupo ID", "Estado", "Observación"),
                            rows = attendance.map { listOf(it.sessionDate, it.studentName, it.groupId, it.status, it.sportObservation.ifBlank { "-" }) }
                        )
                        val res = if (asPdf) ReportExportHelper.exportAndSharePdf(context, spec) else ReportExportHelper.exportAndShareXlsx(context, spec)
                        res.onFailure { vm.reportActionMessage(it.localizedMessage ?: "Error al exportar") }
                    }

                    val exportAuditAll: (Boolean) -> Unit = { asPdf ->
                        val spec = ExportReportSpec(
                            filePrefix = "auditoria_academia_$today",
                            title = "Bitácora de Auditoría",
                            subtitle = "${auditLogs.size} eventos · $today",
                            sheetName = "Auditoria",
                            headers = listOf("Fecha", "Actor", "Acción", "Entidad", "Detalle", "Resultado"),
                            rows = auditLogs.map {
                                listOf(LimaTime.formatTimestampPe(it.createdAt), it.actorEmail.ifBlank { it.actorUid }, it.action, it.entityType, it.newSummary, it.outcome)
                            }
                        )
                        val res = if (asPdf) ReportExportHelper.exportAndSharePdf(context, spec) else ReportExportHelper.exportAndShareXlsx(context, spec)
                        res.onFailure { vm.reportActionMessage(it.localizedMessage ?: "Error al exportar") }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = { exportOperational(true) }, modifier = Modifier.weight(1f).height(48.dp).testTag("export_operational_pdf_button")) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Resumen PDF")
                        }
                        OutlinedButton(onClick = { exportOperational(false) }, modifier = Modifier.weight(1f).height(48.dp).testTag("export_operational_xlsx_button")) {
                            Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Resumen Excel")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = { exportAttendanceAll(true) }, modifier = Modifier.weight(1f).height(48.dp)) {
                            Text("Asistencia PDF")
                        }
                        OutlinedButton(onClick = { exportAttendanceAll(false) }, modifier = Modifier.weight(1f).height(48.dp)) {
                            Text("Asistencia .xlsx")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = { exportAuditAll(true) }, modifier = Modifier.weight(1f).height(48.dp)) {
                            Text("Auditoría PDF")
                        }
                        OutlinedButton(onClick = { exportAuditAll(false) }, modifier = Modifier.weight(1f).height(48.dp)) {
                            Text("Auditoría .xlsx")
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            val csv = buildString {
                                appendLine("REPORTE SPORTS ATHLETIC LAMBAYEQUE (${LimaTime.todayDateStr()})")
                                appendLine("Clases Hoy,$todaySessions")
                                appendLine("Grupos,${groups.size}")
                                appendLine("Profesores Activos,$activeTeachers")
                                appendLine("Alumnos Activos,$activeStudents")
                                appendLine("Registros Asistencia,${attendance.size}")
                                appendLine("Evaluaciones Deportivas,${evaluations.size}")
                                appendLine("Inscripciones Nuevas,$newEnrollments")
                            }
                            ExternalIntentHelper.sharePlainText(
                                context = context,
                                subject = "Reporte Sports Athletic Lambayeque",
                                text = csv,
                                chooserTitle = "Exportar reporte",
                                onError = { err -> vm.reportActionMessage(err) }
                            )
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("export_report_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Compartir Resumen Texto/CSV")
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminChangeRequestsTab(vm: AcademySessionViewModel) {
    val reqState by vm.changeRequestsState.collectAsStateWithLifecycle()
    val requests = (reqState as? UiState.Success)?.data ?: emptyList()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Text("Solicitudes de Cambio de Horario", style = MaterialTheme.typography.headlineMedium) }
        if (requests.isEmpty()) {
            item { EmptyStateCard("Sin solicitudes pendientes", "Cuando un profesor solicite reprogramar una sesión aparecerá aquí para aprobación.") }
        } else {
            items(requests, key = { it.id }) { req ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Prof. ${req.requestedByName}", style = MaterialTheme.typography.titleMedium)
                            StatusBadge(req.status, StatusScheduledBg, StatusScheduledFg)
                        }
                        Text("Propuesta: ${req.proposedDate} · ${LimaTime.formatRange12h(req.proposedStartMinutes.toInt(), req.proposedEndMinutes.toInt())}")
                        Text("Motivo: ${req.reason}", style = MaterialTheme.typography.bodyMedium)
                        if (req.status == ChangeRequestStatus.PENDING.name) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { vm.reviewScheduleChangeRequest(req, true) },
                                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Aprobar")
                                }
                                OutlinedButton(
                                    onClick = { vm.reviewScheduleChangeRequest(req, false) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Rechazar")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
