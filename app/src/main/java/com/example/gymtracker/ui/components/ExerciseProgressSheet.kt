package com.example.gymtracker.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.gymtracker.data.local.ExerciseEntity
import com.example.gymtracker.data.local.RawHistoryEntry
import com.example.gymtracker.domain.Formulas
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ChartMetric(val label: String) {
    ONE_RM("1ПМ (Эпли)"),
    MAX_WEIGHT("Макс. вес")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseProgressSheet(
    exercise: ExerciseEntity?,
    history: List<RawHistoryEntry>,
    onDismiss: () -> Unit
) {
    if (exercise == null) return

    var metric by remember { mutableStateOf(ChartMetric.ONE_RM) }
    val dateFormat = remember { SimpleDateFormat("dd MMM", Locale("ru")) }

    val sessions = remember(history) {
        history.groupBy { it.dateEpochMillis }
            .entries
            .sortedBy { it.key }
            .map { (date, sets) ->
                val maxW = sets.maxOfOrNull { it.weightKg } ?: 0f
                val max1Rm = sets.maxOfOrNull { Formulas.calculate1RM(it.weightKg, it.reps) } ?: 0f
                Triple(date, maxW, max1Rm)
            }
    }

    val bestWeight = remember(sessions) { sessions.maxOfOrNull { it.second } ?: 0f }
    val best1Rm = remember(sessions) { sessions.maxOfOrNull { it.third } ?: 0f }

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
            Text(
                text = exercise.muscleGroup.titleRu,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )

            Spacer(Modifier.height(16.dp))

            if (sessions.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Пока нет записей по этому упражнению. Выполните хотя бы один подход, чтобы увидеть график прогресса.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StatTile(
                        label = "Рекорд 1ПМ",
                        value = if (best1Rm > 0f) Formulas.formatWeightKg(best1Rm) else "—",
                        modifier = Modifier.weight(1f)
                    )
                    StatTile(
                        label = "Макс. вес",
                        value = if (bestWeight > 0f) Formulas.formatWeightKg(bestWeight) else "—",
                        modifier = Modifier.weight(1f)
                    )
                    StatTile(
                        label = "Сессий",
                        value = "${sessions.size}",
                        modifier = Modifier.weight(0.8f)
                    )
                }

                Spacer(Modifier.height(14.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChartMetric.values().forEach { m ->
                        FilterChip(
                            selected = metric == m,
                            onClick = { metric = m },
                            label = { Text(m.label) }
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                val chartValues = remember(sessions, metric) {
                    sessions.map { if (metric == ChartMetric.ONE_RM) it.third else it.second }
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp)) {
                        LineChart(values = chartValues)
                        if (sessions.size >= 2) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    dateFormat.format(Date(sessions.first().first)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    dateFormat.format(Date(sessions.last().first)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Последние тренировки",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(8.dp))

                val grouped = remember(history) {
                    history.groupBy { it.dateEpochMillis }.entries.sortedByDescending { it.key }.take(8)
                }
                grouped.forEach { (date, sets) ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = dateFormat.format(Date(date)),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val summary = sets.joinToString("  •  ") { s ->
                                if (s.weightKg > 0f) "${Formulas.formatNumber(s.weightKg)}×${s.reps}" else "${s.reps} повт."
                            }
                            Text(
                                text = summary,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(start = 12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}
