package com.example.gymtracker.ui.screens.progress

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gymtracker.data.local.ExerciseEntity
import com.example.gymtracker.data.model.MuscleGroup
import com.example.gymtracker.domain.Formulas
import com.example.gymtracker.ui.components.ExerciseProgressSheet
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressScreen(
    onOpenSettings: () -> Unit,
    viewModel: ProgressViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val period by viewModel.period.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var expandedGroup by remember { mutableStateOf<MuscleGroup?>(null) }
    var selectedExercise by remember { mutableStateOf<ExerciseEntity?>(null) }
    val exerciseHistory by remember(selectedExercise) {
        selectedExercise?.let { viewModel.getExerciseHistory(it.id) } ?: flowOf(emptyList())
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("Прогресс", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Настройки")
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
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = 100.dp)
        ) {
            // Regularity Calendar (last 5 weeks)
            item {
                RegularityCalendarCard(workoutDates = state.workoutDates)
            }

            // Period selector
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ProgressPeriod.values()) { p ->
                        FilterChip(
                            selected = p == period,
                            onClick = { viewModel.selectPeriod(p) },
                            label = { Text(p.label) }
                        )
                    }
                }
            }

            // Clean metrics grid (NO tonnage)
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricBox("Тренировок", "${state.totalWorkouts}", Modifier.weight(1f))
                    MetricBox("Серия", if (state.currentStreak > 0) "${state.currentStreak}" else "—", Modifier.weight(1f), accent = state.currentStreak > 0)
                    MetricBox("Ср. время", if (state.avgDurationMin > 0) "${state.avgDurationMin} мин" else "—", Modifier.weight(1f))
                }
                if (state.avgHeartRate != null || state.totalCalories > 0) {
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricBox(
                            "Ср. пульс",
                            state.avgHeartRate?.let { "$it уд/м" } ?: "—",
                            Modifier.weight(1f)
                        )
                        MetricBox(
                            "Калории",
                            if (state.totalCalories > 0) "${state.totalCalories} ккал" else "—",
                            Modifier.weight(1f)
                        )
                    }
                }
            }

            // Muscle load distribution + per-exercise records & charts
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column {
                            Text(
                                text = "Нагрузка по мышцам",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Нажмите на группу, чтобы открыть графики 1ПМ и весов",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        state.muscleStats.forEach { stat ->
                            val isExpanded = expandedGroup == stat.group
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { expandedGroup = if (isExpanded) null else stat.group }
                                    .padding(vertical = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stat.group.titleRu,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "${stat.totalSets} подх.",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Icon(
                                            imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { stat.share },
                                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    strokeCap = StrokeCap.Round
                                )

                                AnimatedVisibility(visible = isExpanded) {
                                    Column(
                                        modifier = Modifier.padding(top = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (stat.exercises.isEmpty()) {
                                            Text(
                                                "Нет данных за выбранный период",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        } else {
                                            stat.exercises.forEach { ex ->
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            scope.launch {
                                                                selectedExercise = viewModel.getExerciseById(ex.exerciseId)
                                                                    ?: ExerciseEntity(
                                                                        id = ex.exerciseId,
                                                                        name = ex.name,
                                                                        muscleGroup = stat.group
                                                                    )
                                                            }
                                                        }
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Column(Modifier.weight(1f)) {
                                                            Text(ex.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                            Text(
                                                                "${ex.totalSets} подх.",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                        Column(horizontalAlignment = Alignment.End) {
                                                            if (ex.best1RmKg > 0f) {
                                                                Text(
                                                                    "1ПМ ${Formulas.formatWeightKg(ex.best1RmKg)}",
                                                                    style = MaterialTheme.typography.labelMedium,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = MaterialTheme.colorScheme.primary
                                                                )
                                                            }
                                                            if (ex.bestWeightKg > 0f) {
                                                                Text(
                                                                    "Макс ${Formulas.formatWeightKg(ex.bestWeightKg)}",
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    ExerciseProgressSheet(
        exercise = selectedExercise,
        history = exerciseHistory,
        onDismiss = { selectedExercise = null }
    )
}

@Composable
private fun RegularityCalendarCard(workoutDates: Set<LocalDate>) {
    val today = remember { LocalDate.now() }
    val endOfWeek = remember(today) { today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)) }
    val startDay = remember(endOfWeek) { endOfWeek.minusDays(34) } // 5 full weeks (Mon..Sun)
    val weeks = remember(startDay) {
        (0 until 5).map { w -> (0 until 7).map { d -> startDay.plusDays((w * 7 + d).toLong()) } }
    }
    val dayHeaders = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Регулярность (5 недель)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                val countLast35 = workoutDates.count { !it.isBefore(startDay) && !it.isAfter(today) }
                Text("$countLast35 дн.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                dayHeaders.forEach { h ->
                    Text(
                        text = h,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }

            weeks.forEach { week ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    week.forEach { date ->
                        val isFuture = date.isAfter(today)
                        val isDone = date in workoutDates
                        val isToday = date == today

                        val bg = when {
                            isDone -> MaterialTheme.colorScheme.primary
                            isToday -> MaterialTheme.colorScheme.primaryContainer
                            isFuture -> MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.4f)
                            else -> MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                        val txtColor = when {
                            isDone -> MaterialTheme.colorScheme.onPrimary
                            isToday -> MaterialTheme.colorScheme.onPrimaryContainer
                            isFuture -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(bg),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${date.dayOfMonth}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isDone || isToday) FontWeight.Bold else FontWeight.Normal,
                                color = txtColor
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (accent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (accent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (accent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
