package com.example.viewmodel

import android.util.Log
import com.example.data.QrAttendanceRepository
import com.example.model.AttendanceQrToken
import com.example.model.ClassSession
import com.example.model.UiState
import com.example.model.UserAccount
import com.example.model.UserRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class QrAttendanceCoordinator(
    private val currentUser: UserAccount,
    private val scope: CoroutineScope,
    private val repo: QrAttendanceRepository,
    private val onFeedback: (String) -> Unit
) {
    private val role = currentUser.parsedRole
    private val uid = currentUser.userId
    private val actorName = currentUser.fullName.ifBlank { currentUser.email.ifBlank { "Usuario" } }

    private fun <T> Flow<T>.toSafe(label: String): StateFlow<UiState<T>> =
        toSafeSessionState(scope, uid, "QrAttendanceCoord", label)

    val tokensState: StateFlow<UiState<List<AttendanceQrToken>>> =
        repo.observeTokens(role, uid).toSafe("tokens QR")

    private val _activeToken = MutableStateFlow<AttendanceQrToken?>(null)
    val activeToken: StateFlow<AttendanceQrToken?> = _activeToken.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    fun createToken(session: ClassSession, ttlMinutes: Long) {
        if (!role.isAdminAccess && role != UserRole.TEACHER) return
        scope.launch {
            _busy.value = true
            repo.createQrToken(session, actorName, ttlMinutes)
                .onSuccess { tok ->
                    _activeToken.value = tok
                    onFeedback("QR temporal generado (${tok.ttlMinutes} min).")
                }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo generar el QR.") }
            _busy.value = false
        }
    }

    fun revokeToken(tokenId: String) {
        if (!role.isAdminAccess && role != UserRole.TEACHER) return
        scope.launch {
            _busy.value = true
            repo.revokeQrToken(tokenId)
                .onSuccess {
                    if (_activeToken.value?.tokenId == tokenId) _activeToken.value = null
                    onFeedback("QR revocado correctamente.")
                }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo revocar el QR.") }
            _busy.value = false
        }
    }

    fun submitStudentCheckIn(rawInput: String, onDone: () -> Unit = {}) {
        if (role != UserRole.STUDENT) return
        scope.launch {
            _busy.value = true
            repo.checkInWithQr(rawInput, actorName)
                .onSuccess { label ->
                    onFeedback("Asistencia registrada con QR: $label")
                    onDone()
                }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo registrar asistencia.") }
            _busy.value = false
        }
    }
}
