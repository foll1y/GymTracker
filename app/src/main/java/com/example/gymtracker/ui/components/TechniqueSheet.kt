package com.example.gymtracker.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.gymtracker.data.local.ExerciseEntity

private enum class PhotoMode(val label: String) {
    SIDE_BY_SIDE("Оба кадра"),
    ANIMATED("Анимация")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TechniqueSheet(
    exercise: ExerciseEntity?,
    onDismiss: () -> Unit
) {
    if (exercise == null) return

    var mode by remember { mutableStateOf(PhotoMode.SIDE_BY_SIDE) }
    val baseUrl = "https://cdn.jsdelivr.net/gh/yuhonas/free-exercise-db@main/exercises"
    val frame0 = exercise.imagePath.takeIf { it.isNotBlank() }?.let { "$baseUrl/$it/0.jpg" }
    val frame1 = exercise.imagePath.takeIf { it.isNotBlank() }?.let { "$baseUrl/$it/1.jpg" }

    val transition = rememberInfiniteTransition(label = "technique_loop")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "phase"
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                text = exercise.name,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = {},
                    label = { Text(exercise.muscleGroup.titleRu, style = MaterialTheme.typography.labelMedium) }
                )
                if (exercise.equipment.isNotBlank()) {
                    AssistChip(
                        onClick = {},
                        label = { Text(exercise.equipment, style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }

            if (frame0 != null && frame1 != null) {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PhotoMode.values().forEach { m ->
                        FilterChip(
                            selected = mode == m,
                            onClick = { mode = m },
                            label = { Text(m.label) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))

                if (mode == PhotoMode.SIDE_BY_SIDE) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ExercisePhotoTile(url = frame0, caption = "Старт", modifier = Modifier.weight(1f))
                        ExercisePhotoTile(url = frame1, caption = "Пик", modifier = Modifier.weight(1f))
                    }
                } else {
                    val activeUrl = if (phase < 0.5f) frame0 else frame1
                    Crossfade(targetState = activeUrl, label = "frame_crossfade") { url ->
                        ExercisePhotoTile(
                            url = url,
                            caption = if (url == frame0) "Фаза 1 — старт" else "Фаза 2 — усилие",
                            modifier = Modifier.fillMaxWidth(),
                            heightDp = 220
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            if (exercise.setupTip.isNotBlank()) {
                TipCard(
                    icon = Icons.Default.FitnessCenter,
                    title = "Исходное положение",
                    body = exercise.setupTip
                )
                Spacer(Modifier.height(10.dp))
            }
            if (exercise.executionTip.isNotBlank()) {
                TipCard(
                    icon = Icons.Default.CheckCircle,
                    title = "Выполнение",
                    body = exercise.executionTip
                )
                Spacer(Modifier.height(10.dp))
            }
            if (exercise.mistakeTip.isNotBlank()) {
                TipCard(
                    icon = Icons.Default.ErrorOutline,
                    title = "Частые ошибки",
                    body = exercise.mistakeTip
                )
            }
            if (exercise.setupTip.isBlank() && exercise.executionTip.isBlank() && exercise.mistakeTip.isBlank()) {
                Text(
                    text = "Описание техники для этого упражнения пока не добавлено.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ExercisePhotoTile(
    url: String,
    caption: String,
    modifier: Modifier = Modifier,
    heightDp: Int = 150
) {
    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heightDp.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(url)
                    .crossfade(true)
                    .build(),
                contentDescription = caption,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                loading = {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                },
                error = {
                    Icon(
                        imageVector = Icons.Default.PlayCircleOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(32.dp)
                    )
                }
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = caption,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun TipCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Column {
                Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
