package com.example.gymtracker.ui.screens.history

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gymtracker.ui.components.ExercisePickerSheet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutEditScreen(
    workoutId: Long,
    onBack: () -> Unit,
    viewModel: WorkoutEditViewModel = hiltViewModel()
) {
    val state by viewModel.editState.collectAsStateWithLifecycle()
    val allExercises by viewModel.allExercises.collectAsStateWithLifecycle()
    var showPicker by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(workoutId) {
        viewModel.loadWorkoutForEdit(workoutId)
    }

    LaunchedEffect(state.saveError) {
        val err = state.saveError
        if (err != null) {
            snackbarHostState.showSnackbar(err)
            viewModel.clearSaveError()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Назад")
                    }
                },
                title = { Text("Редактировать", fontWeight = FontWeight.Bold) },
                actions = {
                    Button(
                        onClick = { viewModel.saveEditedWorkout(onBack) },
                        enabled = state.isLoaded && !state.isSaving,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Text("Сохранить", fontWeight = FontWeight.SemiBold)
                    }
                }
            )
        }
    ) { padding ->
        if (!state.isLoaded) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 40.dp)
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = state.title,
                        onValueChange = { viewModel.updateEditTitle(it) },
                        label = { Text("Название") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.6f)
                    )
                    OutlinedTextField(
                        value = state.durationMinutes,
                        onValueChange = { viewModel.updateEditDuration(it) },
                        label = { Text("Мин.") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(0.8f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = state.note,
                    onValueChange = { viewModel.updateEditNote(it) },
                    label = { Text("Заметка") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            itemsIndexed(state.exercises, key = { _, ex -> ex.uid }) { exIdx, exItem ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = exItem.exercise.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { viewModel.removeExerciseFromPastWorkout(exIdx) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Удалить упражнение", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }

                        exItem.sets.forEachIndexed { sIdx, set ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${sIdx + 1}", modifier = Modifier.width(20.dp), style = MaterialTheme.typography.labelLarge)
                                OutlinedTextField(
                                    value = set.weight,
                                    onValueChange = { viewModel.updatePastSetWeight(exIdx, sIdx, it) },
                                    label = { Text("Вес (кг)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = set.reps,
                                    onValueChange = { viewModel.updatePastSetReps(exIdx, sIdx, it) },
                                    label = { Text("Повт.") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { viewModel.removePastSet(exIdx, sIdx) }) {
                                    Icon(Icons.Default.Close, contentDescription = "Удалить подход")
                                }
                            }
                        }

                        TextButton(
                            onClick = { viewModel.addPastSet(exIdx) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Добавить подход")
                        }
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = { showPicker = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Добавить упражнение")
                }
            }
        }
    }

    if (showPicker) {
        ExercisePickerSheet(
            exercises = allExercises,
            onSelect = { ex ->
                viewModel.addExerciseToPastWorkout(ex)
                showPicker = false
            },
            onToggleFavorite = { viewModel.toggleFavorite(it) },
            onCreateCustom = { name, group ->
                viewModel.createAndAddCustomExercise(name, group)
                showPicker = false
            },
            onDismiss = { showPicker = false }
        )
    }
}
