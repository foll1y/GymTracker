package com.example.gymtracker.ui.screens.programs

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gymtracker.domain.Formulas
import com.example.gymtracker.domain.LlmPlanParser
import com.example.gymtracker.domain.ParsedProgramPlan
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LlmImportScreen(
    onBack: () -> Unit,
    onImported: (Long) -> Unit,
    viewModel: ProgramsViewModel = hiltViewModel()
) {
    val allExercises by viewModel.allExercises.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var rawText by remember { mutableStateOf("") }
    var parsed by remember { mutableStateOf<ParsedProgramPlan?>(null) }
    var setAsActive by remember { mutableStateOf(true) }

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
                title = { Text("Импорт из LLM", fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 40.dp)
        ) {
            // Step 1: Copy prompt
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Шаг 1. Скопируйте промпт", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "Отправьте шаблон в ChatGPT, Gemini или Claude и допишите свои цели, инвентарь и количество дней.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(LlmPlanParser.PROMPT_TEMPLATE))
                                scope.launch { snackbarHostState.showSnackbar("Промпт скопирован") }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Скопировать шаблон промпта")
                        }
                    }
                }
            }

            // Step 2: Paste & Parse
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Шаг 2. Вставьте ответ", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            TextButton(
                                onClick = {
                                    clipboard.getText()?.text?.let { text ->
                                        rawText = text
                                        parsed = LlmPlanParser.parse(text, allExercises)
                                    }
                                }
                            ) {
                                Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Вставить")
                            }
                        }

                        OutlinedTextField(
                            value = rawText,
                            onValueChange = { rawText = it },
                            placeholder = { Text("Вставьте текст или JSON от нейросети...") },
                            minLines = 5,
                            maxLines = 10,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Button(
                            onClick = { parsed = LlmPlanParser.parse(rawText, allExercises) },
                            enabled = rawText.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Распознать план", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Step 3: Preview & Import
            val plan = parsed
            if (plan != null) {
                item {
                    Text(
                        text = "Шаг 3. Превью: ${plan.title}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (plan.days.isEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Не удалось найти упражнения. Проверьте, что строки начинаются с «-» или содержат формат «3x10».",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                items(plan.days, key = { it.id }) { day ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(day.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            day.exercises.forEach { ex ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(ex.displayName, style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            text = if (ex.isMatched) "Найдено в базе • ${ex.muscleGroup.titleRu}"
                                            else "Будет создано • ${ex.muscleGroup.titleRu}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (ex.isMatched) MaterialTheme.colorScheme.secondary
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    val meta = buildString {
                                        append("${ex.targetSets}×${ex.targetReps}")
                                        ex.targetWeightKg?.let { append(" • ${Formulas.formatNumber(it)} кг") }
                                    }
                                    Text(meta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }

                if (plan.days.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Сделать активной программой", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = setAsActive, onCheckedChange = { setAsActive = it })
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                viewModel.importParsedProgram(plan, setAsActive) { newProgramId ->
                                    onImported(newProgramId)
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Сохранить программу (${plan.days.size} дн.)", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
