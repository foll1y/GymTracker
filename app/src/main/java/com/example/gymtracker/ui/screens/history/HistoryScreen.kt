package com.example.gymtracker.ui.screens.history

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gymtracker.data.local.ExerciseEntity
import com.example.gymtracker.data.local.WorkoutEntity
import com.example.gymtracker.data.model.WorkoutWithDetails
import com.example.gymtracker.domain.Formulas
import com.example.gymtracker.ui.components.ExerciseProgressSheet
import kotlinx.coroutines.flow.flowOf
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    onEditWorkout: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: HistoryViewModel = hiltViewModel()
) {
    val workouts by viewModel.workouts.collectAsStateWithLifecycle()
    val dateFormat = remember { SimpleDateFormat("d MMMM yyyy, HH:mm", Locale("ru")) }

    var pendingDelete by remember { mutableStateOf<WorkoutEntity?>(null) }
    var progressExercise by remember { mutableStateOf<ExerciseEntity?>(null) }
    val progressHistory by remember(progressExercise) {
        progressExercise?.let { viewModel.getExerciseHistory(it.id) } ?: flowOf(emptyList())
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("История", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Настройки")
                    }
                }
            )
        }
    ) { padding ->
        if (workouts.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding).padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "История пуста.\nЗавершённые тренировки появятся здесь.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 4.dp, bottom = 100.dp)
            ) {
                items(workouts, key = { it.workout.id }) { details ->
                    HistoryWorkoutCard(
                        details = details,
                        dateLabel = dateFormat.format(Date(details.workout.dateEpochMillis)),
                        onEdit = { onEditWorkout(details.workout.id) },
                        onSyncWatch = { viewModel.syncWithWatch(details) },
                        onDelete = { pendingDelete = details.workout },
                        onExerciseClick = { progressExercise = it }
                    )
                }
            }
        }
    }

    pendingDelete?.let { w ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Удалить тренировку?", fontWeight = FontWeight.Bold) },
            text = { Text("Тренировка от ${dateFormat.format(Date(w.dateEpochMillis))} будет удалена безвозвратно.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteWorkout(w)
                        pendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Удалить") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Отмена") }
            }
        )
    }

    ExerciseProgressSheet(
        exercise = progressExercise,
        history = progressHistory,
        onDismiss = { progressExercise = null }
    )
}

@Composable
private fun HistoryWorkoutCard(
    details: WorkoutWithDetails,
    dateLabel: String,
    onEdit: () -> Unit,
    onSyncWatch: () -> Unit,
    onDelete: () -> Unit,
    onExerciseClick: (ExerciseEntity) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val w = details.workout
    val exercises = remember(details.exercises) { details.exercises.sortedBy { it.workoutExercise.orderIndex } }
    val totalSets = exercises.sumOf { it.sets.size }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = w.title.ifBlank { "Тренировка" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${w.durationMinutes} мин", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text("${exercises.size} упр. • $totalSets подх.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                w.avgHeartRate?.let {
                    Text("❤ $it", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                w.activeCalories?.let {
                    Text("$it ккал", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (w.note.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = w.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                    exercises.forEach { exDetails ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onExerciseClick(exDetails.exercise) }
                        ) {
                            Text(
                                text = exDetails.exercise.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            val setsText = exDetails.sets
                                .sortedBy { it.orderIndex }
                                .joinToString("   ") { s ->
                                    if (s.weightKg > 0f) "${Formulas.formatNumber(s.weightKg)}×${s.reps}" else "${s.reps} повт."
                                }
                            Text(
                                text = setsText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onEdit,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Изменить", style = MaterialTheme.typography.labelMedium)
                        }
                        if (w.avgHeartRate == null) {
                            OutlinedButton(
                                onClick = onSyncWatch,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.Watch, contentDescription = "Синхронизировать часы", modifier = Modifier.size(16.dp))
                            }
                        }
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Default.Delete, contentDescription = "Удалить", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}
