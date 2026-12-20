package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.Review
import com.example.model.ReviewStatus
import com.example.model.UiState
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportRed
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.viewmodel.AcademySessionViewModel

@Composable
fun ReviewsSection(vm: AcademySessionViewModel) {
    val reviewsState by vm.institutional.approvedReviewsState.collectAsStateWithLifecycle()
    val reviews = (reviewsState as? UiState.Success)?.data ?: emptyList()
    var showPublishDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Opiniones de la Academia",
                    style = MaterialTheme.typography.titleLarge,
                    color = GoldAccent,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Experiencias reales de nuestra comunidad deportiva",
                    style = MaterialTheme.typography.bodySmall,
                    color = WelcomeTextSecondary
                )
            }
            Button(
                onClick = { showPublishDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = Color.Black),
                modifier = Modifier.testTag("open_publish_review_btn")
            ) {
                Text("Escribir Reseña", fontWeight = FontWeight.Bold)
            }
        }

        if (reviews.isEmpty()) {
            SalDarkCard {
                Text(
                    "Aún no hay reseñas publicadas. ¡Sé el primero en compartir tu experiencia!",
                    color = WelcomeTextSecondary
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                reviews.forEach { review ->
                    SalDarkCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = review.authorName.ifBlank { "Miembro de la Academia" },
                                style = MaterialTheme.typography.titleMedium,
                                color = WelcomeTextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                repeat(5) { idx ->
                                    Icon(
                                        imageVector = if (idx < review.rating) Icons.Filled.Star else Icons.Outlined.Star,
                                        contentDescription = null,
                                        tint = GoldAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                        if (review.title.isNotBlank()) {
                            Text(
                                text = review.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = GoldAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = review.comment,
                            style = MaterialTheme.typography.bodySmall,
                            color = WelcomeTextSecondary
                        )
                    }
                }
            }
        }
    }

    if (showPublishDialog) {
        PublishReviewDialog(
            vm = vm,
            onDismiss = { showPublishDialog = false }
        )
    }
}

@Composable
private fun PublishReviewDialog(vm: AcademySessionViewModel, onDismiss: () -> Unit) {
    var rating by remember { mutableIntStateOf(5) }
    var title by remember { mutableStateOf("") }
    var comment by remember { mutableStateOf("") }
    val busy by vm.institutional.busy.collectAsStateWithLifecycle()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Publicar Opinión o Reseña", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Calificación", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..5).forEach { star ->
                        IconButton(onClick = { rating = star }) {
                            Icon(
                                imageVector = if (star <= rating) Icons.Filled.Star else Icons.Outlined.Star,
                                contentDescription = "$star estrellas",
                                tint = GoldAccent,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(120) },
                    label = { Text("Título de tu experiencia") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it.take(500) },
                    label = { Text("Cuéntanos sobre la formación, entrenamientos o profesores...") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Nota: Las reseñas son moderadas por administración antes de publicarse públicamente. No incluyas datos personales sensibles.",
                    style = MaterialTheme.typography.labelSmall,
                    color = WelcomeTextSecondary
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    vm.institutional.publishReview(rating, title, comment) {
                        onDismiss()
                    }
                },
                enabled = !busy && title.trim().length >= 2 && comment.trim().length >= 5,
                colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = Color.Black),
                modifier = Modifier.testTag("submit_review_btn")
            ) {
                Text("Enviar Reseña", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = WelcomeTextSecondary)
            }
        }
    )
}
