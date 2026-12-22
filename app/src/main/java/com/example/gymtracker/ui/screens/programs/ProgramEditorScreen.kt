package com.example.gymtracker.ui.screens.programs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgramEditorScreen(
    programId: Long,
    onBack: () -> Unit,
    onOpenDayEditor: (Long) -> Unit,
    viewModel: ProgramsViewModel = hiltViewModel()
) {
    val programWithDays by remember(programId) { viewModel.observeProgram(programId) }
        .collectAsStateWithLifecycle(initialValue = null)

    var title by remember(programWithDays?.program?.id) {
        mutableStateOf(programWithDays?.program?.title ?: "")
    }
    var description by remember(programWithDays?.program?.id) {
        mutableStateOf(programWithDays?.program?.description ?: "")
    }
    var showAddDayDialog by remember { mutableStateOf(false) }

    val days = remember(programWithDays) {
        programWithDays?.days?.sortedBy { it.day.orderIndex } ?: emptyList()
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
                title = { Text("Редактор программы", fontWeight = FontWeight.Bold) },
                actions = {
                    programWithDays?.program?.let { prog ->
                        if (title.trim() != prog.title || description.trim() != prog.description) {
                            TextButton(
                                onClick = {
                                    if (title.isNotBlank()) {
                                        viewModel.updateProgram(prog.copy(title = title.trim(), description = description.trim()))
                                    }
                                }
                            ) {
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 36.dp)
        ) {
            item {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Название программы") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Описание") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Тренировочные дни (${days.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = { showAddDayDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Добавить день")
                    }
                }
            }

            itemsIndexed(days, key = { _, d -> d.day.id }) { idx, dayWithEx ->
                val preview = dayWithEx.exercises
                    .sortedBy { it.planExercise.orderIndex }
                    .take(3)
                    .joinToString(" • ") { it.exercise.name }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenDayEditor(dayWithEx.day.id) }
                ) {
                    Row(
                        modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = dayWithEx.day.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = preview.ifBlank { "Нажмите, чтобы добавить упражнения" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (idx > 0) {
                            IconButton(onClick = { viewModel.swapDays(days.map { it.day }, idx, idx - 1) }) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Вверх")
                            }
                        }
                        if (idx < days.lastIndex) {
                            IconButton(onClick = { viewModel.swapDays(days.map { it.day }, idx, idx + 1) }) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Вниз")
                            }
                        }
                        IconButton(onClick = { viewModel.deleteDay(dayWithEx.day.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Удалить день", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    if (showAddDayDialog) {
        var dayName by remember { mutableStateOf("День ${days.size + 1}") }
        AlertDialog(
            onDismissRequest = { showAddDayDialog = false },
            title = { Text("Новый день", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = dayName,
                    onValueChange = { dayName = it },
                    label = { Text("Название дня") },
                    placeholder = { Text("Например: Грудь и трицепс") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (dayName.isNotBlank()) {
                            viewModel.addDay(programId, dayName) { newDayId ->
                                showAddDayDialog = false
                                onOpenDayEditor(newDayId)
                            }
                        }
                    },
                    enabled = dayName.isNotBlank()
                ) { Text("Добавить") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDayDialog = false }) { Text("Отмена") }
            }
        )
    }
}
