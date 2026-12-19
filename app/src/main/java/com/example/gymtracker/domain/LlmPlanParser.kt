package com.example.gymtracker.domain

import com.example.gymtracker.data.local.ExerciseEntity
import com.example.gymtracker.data.model.MuscleGroup
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class ParsedExerciseItem(
    val id: String = UUID.randomUUID().toString(),
    val rawName: String,
    val matchedExercise: ExerciseEntity? = null,
    val customName: String = rawName,
    val muscleGroup: MuscleGroup = matchedExercise?.muscleGroup ?: MuscleGroup.CHEST,
    val targetSets: Int = 3,
    val targetReps: String = "8-12",
    val targetWeightKg: Float? = null
) {
    val displayName: String get() = matchedExercise?.name ?: customName
    val isMatched: Boolean get() = matchedExercise != null
}

data class ParsedDayPlan(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val exercises: List<ParsedExerciseItem>
)

data class ParsedProgramPlan(
    val title: String,
    val description: String,
    val days: List<ParsedDayPlan>
)

object LlmPlanParser {

    val PROMPT_TEMPLATE = """
Составь для меня программу тренировок в тренажёрном зале.
Выведи итоговый план строго в следующем текстовом формате, чтобы я мог импортировать его в GymTracker:

ПРОГРАММА: [Название программы]
ОПИСАНИЕ: [Краткое описание цели]

ДЕНЬ: [Название дня, например: День 1 — Грудь и Трицепс]
- [Название упражнения на русском] | [Подходы]x[Повторения] | [Вес в кг или 0]

Пример:
ПРОГРАММА: Верх / Низ (4 дня)
ОПИСАНИЕ: Сила и гипертрофия
ДЕНЬ: День 1 — Верх А
- Жим штанги лёжа | 4x6-8 | 70
- Тяга верхнего блока широким хватом | 3x10-12 | 55
- Жим гантелей сидя | 3x10-12 | 18
""".trimIndent()

    private val STOP_WORDS = setOf(
        "в", "на", "с", "со", "к", "из", "по", "под", "от", "до", "для", "и", "или", "тренажере", "тренажёре"
    )

    fun parse(rawText: String, availableExercises: List<ExerciseEntity>): ParsedProgramPlan {
        val cleaned = rawText
            .replace("```json", "")
            .replace("```text", "")
            .replace("```markdown", "")
            .replace("```", "")
            .trim()

        if (cleaned.isEmpty()) {
            return ParsedProgramPlan("Новая программа", "", emptyList())
        }

        if (cleaned.startsWith("{") && cleaned.endsWith("}")) {
            parseJson(cleaned, availableExercises)?.let { return it }
        }

        val lines = cleaned.lines().map { it.trim() }.filter { it.isNotEmpty() }
        var title = ""
        var description = ""
        val days = mutableListOf<ParsedDayPlan>()
        var currentDayName = ""
        var currentExercises = mutableListOf<ParsedExerciseItem>()

        fun flushDay() {
            if (currentExercises.isNotEmpty()) {
                days.add(
                    ParsedDayPlan(
                        name = currentDayName.ifBlank { "День ${days.size + 1}" },
                        exercises = currentExercises.toList()
                    )
                )
                currentExercises = mutableListOf()
            }
        }

        for (rawLine in lines) {
            val line = rawLine
                .replace(Regex("^[*#_~>]+\\s*"), "")
                .replace(Regex("[*_~]+$"), "")
                .trim()
            if (line.isEmpty()) continue

            val titleMatch = Regex("^(?:программа|название программы|план|program|title)\\s*:\\s*(.+)$", RegexOption.IGNORE_CASE)
                .find(line)
            if (titleMatch != null) {
                title = titleMatch.groupValues[1].trim().trim('"', '«', '»', '*')
                continue
            }

            val descMatch = Regex("^(?:описание|цель|сплит|description|goal)\\s*:\\s*(.+)$", RegexOption.IGNORE_CASE)
                .find(line)
            if (descMatch != null) {
                description = descMatch.groupValues[1].trim().trim('"', '«', '»', '*')
                continue
            }

            val dayName = extractDayHeader(line)
            if (dayName != null) {
                flushDay()
                currentDayName = dayName
                continue
            }

            parseExerciseLine(line, availableExercises)?.let { item ->
                currentExercises.add(item)
            }
        }
        flushDay()

        return ParsedProgramPlan(
            title = title.ifBlank { "Импортированная программа" },
            description = description,
            days = days
        )
    }

    private fun parseJson(jsonText: String, availableExercises: List<ExerciseEntity>): ParsedProgramPlan? {
        return runCatching {
            val root = JSONObject(jsonText)
            val title = root.optString("title", root.optString("name", "Импортированная программа")).trim()
            val desc = root.optString("description", "").trim()
            val daysJson = root.optJSONArray("days") ?: JSONArray()
            val days = mutableListOf<ParsedDayPlan>()

            for (i in 0 until daysJson.length()) {
                val dObj = daysJson.getJSONObject(i)
                val dayName = dObj.optString("name", "День ${i + 1}").trim()
                val exArr = dObj.optJSONArray("exercises") ?: JSONArray()
                val exList = mutableListOf<ParsedExerciseItem>()
                for (j in 0 until exArr.length()) {
                    val eObj = exArr.getJSONObject(j)
                    val name = eObj.optString("name", eObj.optString("exerciseName", "")).trim()
                    if (name.isEmpty()) continue
                    val matched = findBestMatch(name, availableExercises)
                    val sets = eObj.optInt("sets", eObj.optInt("targetSets", 3)).coerceIn(1, 15)
                    val reps = eObj.optString("reps", eObj.optString("targetReps", "8-12")).ifBlank { "8-12" }
                    val weight = eObj.optDouble("weightKg", eObj.optDouble("weight", 0.0)).toFloat().takeIf { it > 0f }
                    exList.add(
                        ParsedExerciseItem(
                            rawName = name,
                            matchedExercise = matched,
                            customName = name,
                            muscleGroup = matched?.muscleGroup ?: guessMuscleGroup(name),
                            targetSets = sets,
                            targetReps = reps,
                            targetWeightKg = weight
                        )
                    )
                }
                if (exList.isNotEmpty()) {
                    days.add(ParsedDayPlan(name = dayName, exercises = exList))
                }
            }
            ParsedProgramPlan(title = title.ifBlank { "Импортированная программа" }, description = desc, days = days)
        }.getOrNull()
    }

    private fun extractDayHeader(line: String): String? {
        Regex("^(?:день|тренировка|day|workout)\\s*:\\s*(.+)$", RegexOption.IGNORE_CASE)
            .find(line)?.let { return it.groupValues[1].trim() }

        if (line.contains("|") || Regex("\\d+\\s*[xх×]\\s*\\d+").containsMatchIn(line)) return null

        Regex("^(?:день|тренировка|day|workout)\\s+\\d+.*$", RegexOption.IGNORE_CASE)
            .find(line)?.let { return line.trimEnd(':') }

        return null
    }

    private fun parseExerciseLine(line: String, availableExercises: List<ExerciseEntity>): ParsedExerciseItem? {
        val stripped = line.replace(Regex("^(?:[-•—*]\\s*|\\d+[.)]\\s*)"), "").trim()
        if (stripped.length < 2) return null

        val namePart: String
        var sets = 3
        var reps = "8-12"
        var weightKg: Float? = null

        if (stripped.contains("|")) {
            val parts = stripped.split("|").map { it.trim() }
            namePart = parts[0]
            if (parts.size > 1) {
                parseSetsReps(parts[1])?.let { (s, r) ->
                    sets = s
                    reps = r
                }
            }
            if (parts.size > 2) {
                weightKg = parseWeight(parts[2])
            }
        } else {
            val srMatch = Regex("(\\d{1,2})\\s*[xх×*]\\s*(\\d{1,2}(?:\\s*[-–]\\s*\\d{1,2})?)").find(stripped)
            if (srMatch != null) {
                sets = srMatch.groupValues[1].toIntOrNull()?.coerceIn(1, 15) ?: 3
                reps = srMatch.groupValues[2].replace(" ", "").replace("–", "-")
                namePart = stripped.substring(0, srMatch.range.first).trim().trimEnd('-', '—', ':', ',')
                val tail = stripped.substring(srMatch.range.last + 1)
                weightKg = parseWeight(tail)
            } else {
                // Игнорируем случайные пояснительные строки без маркера списка
                if (!line.startsWith("-") && !line.startsWith("•") && !Regex("^\\d+[.)]").containsMatchIn(line)) {
                    return null
                }
                namePart = stripped
            }
        }

        if (namePart.length < 2) return null
        val matched = findBestMatch(namePart, availableExercises)
        return ParsedExerciseItem(
            rawName = namePart,
            matchedExercise = matched,
            customName = namePart,
            muscleGroup = matched?.muscleGroup ?: guessMuscleGroup(namePart),
            targetSets = sets,
            targetReps = reps,
            targetWeightKg = weightKg
        )
    }

    private fun parseSetsReps(text: String): Pair<Int, String>? {
        val m = Regex("(\\d{1,2})\\s*[xх×*]\\s*(\\d{1,2}(?:\\s*[-–]\\s*\\d{1,2})?)").find(text) ?: return null
        val s = m.groupValues[1].toIntOrNull()?.coerceIn(1, 15) ?: 3
        val r = m.groupValues[2].replace(" ", "").replace("–", "-")
        return s to r
    }

    private fun parseWeight(text: String): Float? {
        val cleaned = text.replace(',', '.')
        val m = Regex("(\\d+(?:\\.\\d+)?)").find(cleaned) ?: return null
        val w = m.groupValues[1].toFloatOrNull() ?: return null
        return w.takeIf { it > 0f }
    }

    fun findBestMatch(query: String, exercises: List<ExerciseEntity>): ExerciseEntity? {
        val normQuery = normalize(query)
        if (normQuery.isEmpty()) return null

        // 1. Точное совпадение
        exercises.firstOrNull {
            normalize(it.name) == normQuery || (it.nameEn.isNotBlank() && normalize(it.nameEn) == normQuery)
        }?.let { return it }

        // 2. Вхождение подстроки
        exercises.firstOrNull {
            val n = normalize(it.name)
            n.contains(normQuery) || normQuery.contains(n)
        }?.let { return it }

        // 3. Совпадение по значимым словам (Jaccard)
        val qTokens = tokenize(normQuery)
        if (qTokens.isEmpty()) return null

        var best: ExerciseEntity? = null
        var bestScore = 0.0
        for (ex in exercises) {
            val eTokens = tokenize(normalize(ex.name))
            if (eTokens.isEmpty()) continue
            val inter = qTokens.intersect(eTokens).size.toDouble()
            if (inter == 0.0) continue
            val union = qTokens.union(eTokens).size.toDouble()
            val score = inter / union
            if (score > bestScore && score >= 0.45) {
                bestScore = score
                best = ex
            }
        }
        return best
    }

    private fun normalize(s: String): String = s.lowercase()
        .replace('ё', 'е')
        .replace(Regex("[^a-zа-я0-9\\s]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun tokenize(norm: String): Set<String> =
        norm.split(" ").filter { it.length >= 2 && it !in STOP_WORDS }.toSet()

    fun guessMuscleGroup(name: String): MuscleGroup {
        val n = name.lowercase()
        return when {
            listOf("жим лёжа", "жим лежа", "груд", "бабочк", "разводк", "отжимания на брусьях").any { it in n } -> MuscleGroup.CHEST
            listOf("тяга", "подтягиван", "спин", "гиперэкстенз", "пуловер", "становая").any { it in n } -> MuscleGroup.BACK
            listOf("присед", "выпад", "жим ног", "икр", "румынск", "ягодиц", "сгибание ног", "разгибание ног").any { it in n } -> MuscleGroup.LEGS
            listOf("плеч", "дельт", "махи", "армейск", "жим сидя", "жим стоя").any { it in n } -> MuscleGroup.SHOULDERS
            listOf("бицепс", "трицепс", "молот", "французск", "предплеч", "сгибание рук", "разгибание рук").any { it in n } -> MuscleGroup.ARMS
            listOf("пресс", "скручиван", "планк", "подъем ног", "подъём ног").any { it in n } -> MuscleGroup.ABS
            else -> MuscleGroup.CHEST
        }
    }
}
