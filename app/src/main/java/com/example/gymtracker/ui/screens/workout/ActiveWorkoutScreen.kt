package com.example.gymtracker.ui.screens.workout

import android.app.Activity
import android.view.WindowManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gymtracker.data.local.ExerciseEntity
import com.example.gymtracker.data.model.ExerciseType
import com.example.gymtracker.domain.Formulas
import com.example.gymtracker.domain.ProgressionStatus
import com.example.gymtracker.service.RestTimerState
import com.example.gymtracker.ui.components.ExercisePickerSheet
import com.example.gymtracker.ui.components.ExerciseProgressSheet
import com.example.gymtracker.ui.components.TechniqueSheet
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActiveWorkoutScreen(
    onMinimize: () -> Unit,
    onWorkoutClosed: () -> Unit,
    viewModel: ActiveWorkoutViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val restTimer by viewModel.restTimer.collectAsStateWithLifecycle()
    val defaultRestSec by viewModel.defaultRestSeconds.collectAsStateWithLifecycle()
    val allExercises by viewModel.allExercises.collectAsStateWithLifecycle(initialValue = emptyList())
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.saveError) {
        val err = state.saveError
        if (err != null) {
            snackbarHostState.showSnackbar(err)
            viewModel.holder.clearSaveError()
        }
    }

    var elapsedSeconds by remember { mutableStateOf(0L) }
    LaunchedEffect(state.startTimeEpochMillis, state.isActive) {
        while (state.isActive && state.startTimeEpochMillis > 0L) {
            elapsedSeconds = ((System.currentTimeMillis() - state.startTimeEpochMillis) / 1000L).coerceAtLeast(0L)
            delay(1000L)
        }
    }

    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    var showPicker by remember { mutableStateOf(false) }
    var replaceTargetIndex by remember { mutableStateOf<Int?>(null) }
    var showFinishSheet by remember { mutableStateOf(false) }
    var techniqueExercise by remember { mutableStateOf<ExerciseEntity?>(null) }
    var progressExercise by remember { mutableStateOf<ExerciseEntity?>(null) }

    val progressHistory by remember(progressExercise) {
        progressExercise?.let { viewModel.getExerciseHistory(it.id) } ?: flowOf(emptyList())
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(onClick = onMinimize) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Свернуть")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = state.title.ifBlank { "Тренировка" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = Formulas.formatElapsed(elapsedSeconds),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (restTimer.isRunning) viewModel.stopRestTimer()
                            else viewModel.startRestTimer(defaultRestSec)
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Timer,
                            contentDescription = "Таймер отдыха",
                            tint = if (restTimer.isRunning) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = { showFinishSheet = true },
                        enabled = !state.isSaving,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Text("Завершить", fontWeight = FontWeight.SemiBold)
                    }
                }
            )
        },
        bottomBar = {
            if (restTimer.isRunning) {
                RestTimerBar(
                    timer = restTimer,
                    onAdjust = { viewModel.adjustRestTimer(it) },
                    onSkip = { viewModel.stopRestTimer() }
                )
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 100.dp)
        ) {
            if (state.exercises.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth().padding(top = 32.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.FitnessCenter,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                "Добавьте первое упражнение",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Вы сможете отмечать подходы, запускать таймер отдыха и следить за прошлыми весами.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            itemsIndexed(state.exercises, key = { _, item -> item.uid }) { exIndex, item ->
                ExerciseWorkoutCard(
                    item = item,
                    canMoveUp = exIndex > 0,
                    canMoveDown = exIndex < state.exercises.lastIndex,
                    onShowTechnique = { techniqueExercise = item.exercise },
                    onShowProgress = { progressExercise = item.exercise },
                    onReplace = {
                        replaceTargetIndex = exIndex
                        showPicker = true
                    },
                    onMoveUp = { viewModel.holder.moveExercise(exIndex, exIndex - 1) },
                    onMoveDown = { viewModel.holder.moveExercise(exIndex, exIndex + 1) },
                    onRemoveExercise = { viewModel.holder.removeExercise(exIndex) },
                    onToggleWeighted = { viewModel.holder.toggleWeighted(exIndex) },
                    onWeightChange = { sIdx, w -> viewModel.holder.updateSetWeight(exIndex, sIdx, w) },
                    onRepsChange = { sIdx, r -> viewModel.holder.updateSetReps(exIndex, sIdx, r) },
                    onCopyPrevious = { sIdx -> viewModel.holder.copyPreviousToSet(exIndex, sIdx) },
                    onToggleComplete = { sIdx -> viewModel.holder.toggleSetCompleted(exIndex, sIdx) },
                    onDeleteSet = { uid -> viewModel.holder.removeSet(exIndex, uid) },
                    onAddSet = { viewModel.holder.addSet(exIndex) }
                )
            }

            item {
                Button(
                    onClick = {
                        replaceTargetIndex = null
                        showPicker = true
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Добавить упражнение", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                }
            }
        }
    }

    if (showPicker) {
        ExercisePickerSheet(
            exercises = allExercises,
            title = if (replaceTargetIndex != null) "Заменить упражнение" else "Добавить упражнение",
            onSelect = { ex ->
                val target = replaceTargetIndex
                if (target != null) viewModel.holder.replaceExercise(target, ex)
                else viewModel.holder.addExercise(ex)
                showPicker = false
                replaceTargetIndex = null
            },
            onToggleFavorite = { viewModel.toggleFavorite(it) },
            onCreateCustom = { name, group ->
                viewModel.createAndAddCustomExercise(name, group, replaceTargetIndex)
                showPicker = false
                replaceTargetIndex = null
            },
            onDismiss = {
                showPicker = false
                replaceTargetIndex = null
            }
        )
    }

    if (showFinishSheet) {
        FinishWorkoutSheet(
            state = state,
            elapsedSeconds = elapsedSeconds,
            onNoteChange = { viewModel.holder.updateNote(it) },
            onConfirmSave = { includeUnchecked ->
                viewModel.holder.finishWorkout(includeUnchecked) {
                    showFinishSheet = false
                    onWorkoutClosed()
                }
            },
            onDiscard = {
                showFinishSheet = false
                viewModel.holder.discardWorkout()
                onWorkoutClosed()
            },
            onDismiss = { showFinishSheet = false }
        )
    }

    TechniqueSheet(exercise = techniqueExercise, onDismiss = { techniqueExercise = null })
    ExerciseProgressSheet(
        exercise = progressExercise,
        history = progressHistory,
        onDismiss = { progressExercise = null }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExerciseWorkoutCard(
    item: ActiveExercise,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onShowTechnique: () -> Unit,
    onShowProgress: () -> Unit,
    onReplace: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemoveExercise: () -> Unit,
    onToggleWeighted: () -> Unit,
    onWeightChange: (Int, String) -> Unit,
    onRepsChange: (Int, String) -> Unit,
    onCopyPrevious: (Int) -> Unit,
    onToggleComplete: (Int) -> Unit,
    onDeleteSet: (String) -> Unit,
    onAddSet: () -> Unit
) {
    val ex = item.exercise
    val isBodyweightOnly = ex.exerciseType == ExerciseType.BODYWEIGHT_ONLY
    val isWeightedBodyweight = ex.exerciseType == ExerciseType.WEIGHTED_BODYWEIGHT
    val showWeight = !isBodyweightOnly && (!isWeightedBodyweight || item.isWeighted)

    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp)) {
            // Clean header: ONLY exercise name (+ subtitle) and single ⋮ menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onShowProgress)
                ) {
                    Text(
                        text = ex.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = buildString {
                        append(ex.muscleGroup.titleRu)
                        if (item.allTimeMaxWeightKg > 0f && showWeight) {
                            append(" • PR ${Formulas.formatWeightKg(item.allTimeMaxWeightKg)}")
                        }
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    item.progressionHint?.let { hint ->
                        Spacer(Modifier.height(4.dp))
                        val isIncrease = item.progressionStatus == ProgressionStatus.INCREASE
                        val bg = if (isIncrease) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                        else MaterialTheme.colorScheme.surfaceContainerHigh
                        val fg = if (isIncrease) MaterialTheme.colorScheme.onSecondaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = bg
                        ) {
                            Text(
                                text = "План: $hint",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isIncrease) FontWeight.SemiBold else FontWeight.Normal,
                                color = fg,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Меню упражнения",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Техника выполнения") },
                            leadingIcon = { Icon(Icons.Default.Info, null) },
                            onClick = { menuExpanded = false; onShowTechnique() }
                        )
                        DropdownMenuItem(
                            text = { Text("График и история") },
                            leadingIcon = { Icon(Icons.Default.ShowChart, null) },
                            onClick = { menuExpanded = false; onShowProgress() }
                        )
                        if (isWeightedBodyweight) {
                            DropdownMenuItem(
                                text = { Text(if (item.isWeighted) "Убрать доп. вес" else "Добавить доп. вес") },
                                leadingIcon = { Icon(Icons.Default.FitnessCenter, null) },
                                onClick = { menuExpanded = false; onToggleWeighted() }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Заменить упражнение") },
                            leadingIcon = { Icon(Icons.Default.SwapHoriz, null) },
                            onClick = { menuExpanded = false; onReplace() }
                        )
                        if (canMoveUp) {
                            DropdownMenuItem(
                                text = { Text("Поднять выше") },
                                leadingIcon = { Icon(Icons.Default.KeyboardArrowUp, null) },
                                onClick = { menuExpanded = false; onMoveUp() }
                            )
                        }
                        if (canMoveDown) {
                            DropdownMenuItem(
                                text = { Text("Опустить ниже") },
                                leadingIcon = { Icon(Icons.Default.KeyboardArrowDown, null) },
                                onClick = { menuExpanded = false; onMoveDown() }
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Удалить из тренировки", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { menuExpanded = false; onRemoveExercise() }
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Clean 5-column header (no delete column — swipe left deletes!)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("№", Modifier.width(28.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Text("Прошлый", Modifier.weight(1.1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                if (showWeight) {
                    Text("Вес (кг)", Modifier.weight(1.15f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
                Text("Повт.", Modifier.weight(if (showWeight) 1.0f else 1.8f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Box(Modifier.width(52.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Spacer(Modifier.height(6.dp))

            item.sets.forEachIndexed { sIdx, set ->
                key(set.uid) {
                    val dismissState = rememberSwipeToDismissBoxState(
                        confirmValueChange = { value ->
                            if (value == SwipeToDismissBoxValue.EndToStart) {
                                onDeleteSet(set.uid)
                                true
                            } else false
                        }
                    )

                    SwipeToDismissBox(
                        state = dismissState,
                        enableDismissFromStartToEnd = false,
                        backgroundContent = {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(vertical = 3.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.85f))
                                    .padding(end = 18.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Удалить", tint = Color.White)
                            }
                        }
                    ) {
                        val rowBg by animateColorAsState(
                            targetValue = if (set.isCompleted) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.surfaceContainer,
                            label = "set_bg"
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(rowBg)
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "${sIdx + 1}",
                                modifier = Modifier.width(24.dp),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )

                            // Previous column (tap to copy!)
                            val prevText = when {
                                showWeight && (set.previousWeightKg ?: 0f) > 0f && (set.previousReps ?: 0) > 0 ->
                                    "${Formulas.formatNumber(set.previousWeightKg!!)}×${set.previousReps}"
                                (set.previousReps ?: 0) > 0 -> "${set.previousReps} повт."
                                else -> "—"
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1.1f)
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = prevText != "—") { onCopyPrevious(sIdx) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = prevText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }

                            if (showWeight) {
                                CompactNumericField(
                                    value = set.weight,
                                    onValueChange = { onWeightChange(sIdx, it) },
                                    placeholder = set.previousWeightKg?.takeIf { it > 0f }?.let { Formulas.formatNumber(it) } ?: "0",
                                    isDecimal = true,
                                    modifier = Modifier.weight(1.15f)
                                )
                            }

                            CompactNumericField(
                                value = set.reps,
                                onValueChange = { onRepsChange(sIdx, it) },
                                placeholder = set.previousReps?.takeIf { it > 0 }?.toString() ?: "0",
                                isDecimal = false,
                                modifier = Modifier.weight(if (showWeight) 1.0f else 1.8f)
                            )

                            // Large 48dp check button
                            val checkBg = if (set.isCompleted) MaterialTheme.colorScheme.secondary
                            else MaterialTheme.colorScheme.surfaceContainerHighest
                            val checkTint = if (set.isCompleted) Color.White
                            else MaterialTheme.colorScheme.onSurfaceVariant

                            Box(
                                modifier = Modifier
                                    .size(width = 48.dp, height = 44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(checkBg)
                                    .clickable { onToggleComplete(sIdx) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Выполнено",
                                    tint = checkTint,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            TextButton(
                onClick = onAddSet,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(42.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Добавить подход", fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun CompactNumericField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isDecimal: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = TextStyle(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                )
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (isDecimal) KeyboardType.Decimal else KeyboardType.Number
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun RestTimerBar(
    timer: RestTimerState,
    onAdjust: (Int) -> Unit,
    onSkip: () -> Unit
) {
    val progress = if (timer.totalSeconds > 0) {
        (timer.remainingSeconds.toFloat() / timer.totalSeconds.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Timer, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = Formulas.formatElapsed(timer.remainingSeconds.toLong()),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { onAdjust(-15) },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text("-15с", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = { onAdjust(30) },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text("+30с", style = MaterialTheme.typography.labelMedium)
                    }
                    Button(
                        onClick = onSkip,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text("Пропуск", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                strokeCap = StrokeCap.Round
            )
        }
    }
}
