package com.example.gymtracker.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.gymtracker.data.local.ExerciseEntity
import com.example.gymtracker.data.model.ExerciseType
import com.example.gymtracker.data.model.MuscleGroup

private enum class EquipmentCategory(val label: String) {
    FREE_WEIGHTS("Свободные веса"),
    MACHINES("Тренажёры"),
    BODYWEIGHT("Свой вес");

    fun matches(exercise: ExerciseEntity): Boolean {
        val eq = exercise.equipment.trim().lowercase()
        return when (this) {
            FREE_WEIGHTS -> eq in setOf("штанга", "гантели", "гиря", "ez-гриф", "треп-гриф", "т-гриф")
            MACHINES -> eq in setOf("тренажёр", "тренажер", "блок", "смит", "машина смита", "гравитрон")
            BODYWEIGHT -> eq in setOf("свой вес", "собственный вес", "турник", "брусья", "диск", "ролик") ||
                exercise.exerciseType != ExerciseType.WEIGHT_AND_REPS
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExercisePickerSheet(
    exercises: List<ExerciseEntity>,
    onSelect: (ExerciseEntity) -> Unit,
    onToggleFavorite: (ExerciseEntity) -> Unit,
    onCreateCustom: (name: String, group: MuscleGroup) -> Unit,
    onDismiss: () -> Unit,
    title: String = "Выбор упражнения"
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var query by remember { mutableStateOf("") }
    var selectedGroup by remember { mutableStateOf<MuscleGroup?>(null) }
    var selectedEquipment by remember { mutableStateOf<EquipmentCategory?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var techniqueExercise by remember { mutableStateOf<ExerciseEntity?>(null) }

    val cleanQuery = query.trim().lowercase()
    val isFiltering = cleanQuery.isNotEmpty() || selectedGroup != null || selectedEquipment != null

    val filtered = remember(exercises, cleanQuery, selectedGroup, selectedEquipment) {
        exercises.filter { ex ->
            val matchGroup = selectedGroup == null || ex.muscleGroup == selectedGroup
            val matchEq = selectedEquipment == null || selectedEquipment!!.matches(ex)
            val matchQuery = cleanQuery.isEmpty() ||
                ex.name.lowercase().contains(cleanQuery) ||
                ex.nameEn.lowercase().contains(cleanQuery) ||
                ex.equipment.lowercase().contains(cleanQuery) ||
                ex.muscleGroup.titleRu.lowercase().contains(cleanQuery)
            matchGroup && matchEq && matchQuery
        }
    }

    val favorites = remember(filtered, isFiltering) {
        if (isFiltering) emptyList() else filtered.filter { it.isFavorite }
    }
    val recent = remember(filtered, isFiltering) {
        if (isFiltering) emptyList() else filtered.filter { !it.isFavorite && it.lastUsedAt > 0L }
            .sortedByDescending { it.lastUsedAt }
            .take(8)
    }
    val recentIds = remember(recent) { recent.map { it.id }.toSet() }
    val favIds = remember(favorites) { favorites.map { it.id }.toSet() }
    val remaining = remember(filtered, favIds, recentIds, isFiltering) {
        if (isFiltering) filtered else filtered.filter { it.id !in favIds && it.id !in recentIds }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxHeight(0.92f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                TextButton(onClick = { showCreateDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Своё")
                }
            }

            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Поиск по названию, мышце, снаряду...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Очистить")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(10.dp))

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = selectedGroup == null,
                        onClick = { selectedGroup = null },
                        label = { Text("Все") }
                    )
                }
                items(MuscleGroup.values()) { group ->
                    FilterChip(
                        selected = selectedGroup == group,
                        onClick = { selectedGroup = if (selectedGroup == group) null else group },
                        label = { Text(group.titleRu) }
                    )
                }
            }

            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EquipmentCategory.values().forEach { cat ->
                    FilterChip(
                        selected = selectedEquipment == cat,
                        onClick = { selectedEquipment = if (selectedEquipment == cat) null else cat },
                        label = { Text(cat.label, style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (favorites.isNotEmpty()) {
                    item { SectionLabel("Избранные") }
                    items(favorites, key = { "fav_${it.id}" }) { ex ->
                        ExercisePickerRow(
                            exercise = ex,
                            onSelect = { onSelect(ex) },
                            onToggleFavorite = { onToggleFavorite(ex) },
                            onShowTechnique = { techniqueExercise = ex }
                        )
                    }
                }

                if (recent.isNotEmpty()) {
                    item { SectionLabel("Недавние") }
                    items(recent, key = { "rec_${it.id}" }) { ex ->
                        ExercisePickerRow(
                            exercise = ex,
                            onSelect = { onSelect(ex) },
                            onToggleFavorite = { onToggleFavorite(ex) },
                            onShowTechnique = { techniqueExercise = ex }
                        )
                    }
                }

                if (remaining.isNotEmpty()) {
                    item {
                        SectionLabel(
                            if (isFiltering) "Найдено (${remaining.size})" else "Все упражнения (${remaining.size})"
                        )
                    }
                    items(remaining, key = { "all_${it.id}" }) { ex ->
                        ExercisePickerRow(
                            exercise = ex,
                            onSelect = { onSelect(ex) },
                            onToggleFavorite = { onToggleFavorite(ex) },
                            onShowTechnique = { techniqueExercise = ex }
                        )
                    }
                } else if (favorites.isEmpty() && recent.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                "Ничего не найдено",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = { showCreateDialog = true }) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Создать «${query.trim().ifBlank { "упражнение" }}»")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var customName by remember { mutableStateOf(query.trim()) }
        var customGroup by remember { mutableStateOf(selectedGroup ?: MuscleGroup.CHEST) }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Новое упражнение", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it },
                        label = { Text("Название") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Группа мышц:", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(MuscleGroup.values()) { g ->
                            FilterChip(
                                selected = customGroup == g,
                                onClick = { customGroup = g },
                                label = { Text(g.titleRu) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = customName.trim()
                        if (trimmed.isNotEmpty()) {
                            onCreateCustom(trimmed, customGroup)
                            showCreateDialog = false
                        }
                    },
                    enabled = customName.isNotBlank()
                ) {
                    Text("Создать")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Отмена")
                }
            }
        )
    }

    TechniqueSheet(
        exercise = techniqueExercise,
        onDismiss = { techniqueExercise = null }
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 10.dp, bottom = 4.dp, start = 4.dp)
    )
}

@Composable
private fun ExercisePickerRow(
    exercise: ExerciseEntity,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShowTechnique: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = exercise.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildString {
                    append(exercise.muscleGroup.titleRu)
                    if (exercise.equipment.isNotBlank()) append(" • ${exercise.equipment}")
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onShowTechnique) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = "Техника",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (exercise.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = "Избранное",
                    tint = if (exercise.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
