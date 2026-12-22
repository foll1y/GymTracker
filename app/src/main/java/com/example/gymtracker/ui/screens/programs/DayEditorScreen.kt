package com.example.gymtracker.ui.screens.programs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gymtracker.data.model.ProgramDayExerciseWithExercise
import com.example.gymtracker.domain.Formulas
import com.example.gymtracker.ui.components.ExercisePickerSheet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayEditorScreen(
    dayId: Long,
    onBack: () -> Unit,
    viewModel: ProgramsViewModel = hiltViewModel()
) {
    val dayWithExercises by remember(dayId) { viewModel.observeDay(dayId) }
        .collectAsStateWithLifecycle(initialValue = null)
    val allExercises by viewModel.allExercises.collectAsStateWithLifecycle()

    var dayName by remember(dayWithExercises?.day?.id) {
        mutableStateOf(dayWithExercises?.day?.name ?: "")
    }
    var showPicker by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<ProgramDayExerciseWithExercise?>(null) }

    val sortedExercises = remember(dayWithExercises) {
        dayWithExercises?.exercises?.sortedBy { it.planExercise.orderIndex } ?: emptyList()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Назад")
                    }
                },
                title = { Text("День программы", fontWeight = FontWeight.Bold) },
                actions = {
                    dayWithExercises?.day?.let { d ->
                        if (dayName.trim().isNotEmpty() && dayName.trim() != d.name) {
                            TextButton(onClick = { viewModel.updateDay(d.copy(name = dayName.trim())) }) {
                                Text("Сохранить", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 40.dp)
        ) {
            item {
                OutlinedTextField(
                    value = dayName,
                    onValueChange = { dayName = it },
                    label = { Text("Название дня") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Упражнения (${sortedExercises.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            itemsIndexed(sortedExercises, key = { _, it -> it.planExercise.id }) { idx, item ->
                val pe = item.planExercise
                val targetSummary = buildString {
                    append("${pe.targetSets} × ${pe.targetReps}")
                    pe.targetWeightKg?.takeIf { it > 0f }?.let { append(" • ${Formulas.formatWeightKg(it)}") }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { editingItem = item }
                ) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = item.exercise.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${item.exercise.muscleGroup.titleRu} • $targetSummary",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (idx > 0) {
                            IconButton(onClick = { viewModel.swapPlanExercises(sortedExercises.map { it.planExercise }, idx, idx - 1) }) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Вверх")
                            }
                        }
                        if (idx < sortedExercises.lastIndex) {
                            IconButton(onClick = { viewModel.swapPlanExercises(sortedExercises.map { it.planExercise }, idx, idx + 1) }) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Вниз")
                            }
                        }
                        IconButton(onClick = { viewModel.removePlanExercise(pe.id) }) {
                            Icon(Icons.Default.Close, contentDescription = "Удалить", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = { showPicker = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Добавить упражнение", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    if (showPicker) {
        ExercisePickerSheet(
            exercises = allExercises,
            onSelect = { ex ->
                viewModel.addExerciseToDay(dayId, ex)
                showPicker = false
            },
            onToggleFavorite = { viewModel.toggleFavorite(it) },
            onCreateCustom = { name, group ->
                viewModel.createAndAddCustomExerciseToDay(dayId, name, group)
                showPicker = false
            },
            onDismiss = { showPicker = false }
        )
    }

    editingItem?.let { item ->
        var setsInput by remember(item.planExercise.id) { mutableStateOf(item.planExercise.targetSets.toString()) }
        var repsInput by remember(item.planExercise.id) { mutableStateOf(item.planExercise.targetReps) }
        var weightInput by remember(item.planExercise.id) {
            mutableStateOf(item.planExercise.targetWeightKg?.let { Formulas.formatNumber(it) } ?: "")
        }

        AlertDialog(
            onDismissRequest = { editingItem = null },
            title = { Text(item.exercise.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = setsInput,
                        onValueChange = { if (it.all { ch -> ch.isDigit() }) setsInput = it },
                        label = { Text("Подходы") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = repsInput,
                        onValueChange = { repsInput = it },
                        label = { Text("Повторения (например, 8-12)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = weightInput,
                        onValueChange = { weightInput = it.replace(',', '.') },
                        label = { Text("Целевой вес в кг (необязательно)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updatePlanExercise(
                            item.planExercise.copy(
                                targetSets = setsInput.toIntOrNull()?.coerceIn(1, 15) ?: item.planExercise.targetSets,
                                targetReps = repsInput.trim().ifBlank { "8-12" },
                                targetWeightKg = weightInput.toFloatOrNull()?.takeIf { it > 0f }
                            )
                        )
                        editingItem = null
                    }
                ) { Text("Сохранить") }
            },
            dismissButton = {
                TextButton(onClick = { editingItem = null }) { Text("Отмена") }
            }
        )
    }
}
