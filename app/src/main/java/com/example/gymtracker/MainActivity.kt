package com.example.gymtracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.example.gymtracker.data.local.UserPreferences
import com.example.gymtracker.service.RestTimerManager
import com.example.gymtracker.ui.components.ActiveWorkoutMiniBar
import com.example.gymtracker.ui.navigation.Routes
import com.example.gymtracker.ui.screens.history.HistoryScreen
import com.example.gymtracker.ui.screens.history.WorkoutEditScreen
import com.example.gymtracker.ui.screens.programs.DayEditorScreen
import com.example.gymtracker.ui.screens.programs.LlmImportScreen
import com.example.gymtracker.ui.screens.programs.ProgramEditorScreen
import com.example.gymtracker.ui.screens.programs.ProgramsScreen
import com.example.gymtracker.ui.screens.progress.ProgressScreen
import com.example.gymtracker.ui.screens.settings.SettingsScreen
import com.example.gymtracker.ui.screens.train.TrainScreen
import com.example.gymtracker.ui.screens.workout.ActiveWorkoutHolder
import com.example.gymtracker.ui.screens.workout.ActiveWorkoutScreen
import com.example.gymtracker.ui.theme.GymTrackerTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var userPreferences: UserPreferences
    @Inject lateinit var activeWorkoutHolder: ActiveWorkoutHolder
    @Inject lateinit var restTimerManager: RestTimerManager

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            val themeMode by userPreferences.themeMode.collectAsStateWithLifecycle()
            val activeWorkout by activeWorkoutHolder.state.collectAsStateWithLifecycle()
            val restTimer by restTimerManager.state.collectAsStateWithLifecycle()

            var elapsedSec by remember { mutableStateOf(0L) }
            LaunchedEffect(activeWorkout.isActive, activeWorkout.startTimeEpochMillis) {
                while (activeWorkout.isActive && activeWorkout.startTimeEpochMillis > 0L) {
                    elapsedSec = ((System.currentTimeMillis() - activeWorkout.startTimeEpochMillis) / 1000L).coerceAtLeast(0L)
                    delay(1000L)
                }
            }

            GymTrackerTheme(themeMode = themeMode) {
                val navController = rememberNavController()
                val backStack by navController.currentBackStackEntryAsState()
                val currentRoute = backStack?.destination?.route

                val topLevelRoutes = setOf(Routes.TRAIN, Routes.HISTORY, Routes.PROGRESS)
                val showBottomNav = currentRoute in topLevelRoutes
                val showMiniBar = activeWorkout.isActive && currentRoute != Routes.WORKOUT

                val navigateToTab: (String) -> Unit = { route ->
                    navController.navigate(route) {
                        popUpTo(Routes.TRAIN) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    bottomBar = {
                        Column {
                            if (showMiniBar) {
                                ActiveWorkoutMiniBar(
                                    title = activeWorkout.title,
                                    elapsedSeconds = elapsedSec,
                                    restRemainingSeconds = restTimer.remainingSeconds.takeIf { restTimer.isRunning },
                                    onClick = {
                                        navController.navigate(Routes.WORKOUT) { launchSingleTop = true }
                                    }
                                )
                            }
                            if (showBottomNav) {
                                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                                    NavigationBarItem(
                                        selected = currentRoute == Routes.TRAIN,
                                        onClick = { navigateToTab(Routes.TRAIN) },
                                        icon = { Icon(Icons.Default.FitnessCenter, contentDescription = null) },
                                        label = { Text("Тренировка") }
                                    )
                                    NavigationBarItem(
                                        selected = currentRoute == Routes.HISTORY,
                                        onClick = { navigateToTab(Routes.HISTORY) },
                                        icon = { Icon(Icons.Default.History, contentDescription = null) },
                                        label = { Text("История") }
                                    )
                                    NavigationBarItem(
                                        selected = currentRoute == Routes.PROGRESS,
                                        onClick = { navigateToTab(Routes.PROGRESS) },
                                        icon = { Icon(Icons.Default.BarChart, contentDescription = null) },
                                        label = { Text("Прогресс") }
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = Routes.TRAIN,
                        modifier = Modifier.padding(innerPadding)
                    ) {
                        composable(Routes.TRAIN) {
                            TrainScreen(
                                onOpenActiveWorkout = {
                                    navController.navigate(Routes.WORKOUT) { launchSingleTop = true }
                                },
                                onOpenPrograms = { navController.navigate(Routes.PROGRAMS) },
                                onOpenLlmImport = { navController.navigate(Routes.LLM_IMPORT) },
                                onOpenSettings = { navController.navigate(Routes.SETTINGS) }
                            )
                        }
                        composable(Routes.HISTORY) {
                            HistoryScreen(
                                onEditWorkout = { id -> navController.navigate(Routes.workoutEdit(id)) },
                                onOpenSettings = { navController.navigate(Routes.SETTINGS) }
                            )
                        }
                        composable(Routes.PROGRESS) {
                            ProgressScreen(
                                onOpenSettings = { navController.navigate(Routes.SETTINGS) }
                            )
                        }
                        composable(Routes.WORKOUT) {
                            ActiveWorkoutScreen(
                                onMinimize = { navController.popBackStack() },
                                onWorkoutClosed = { navController.popBackStack() }
                            )
                        }
                        composable(Routes.PROGRAMS) {
                            ProgramsScreen(
                                onBack = { navController.popBackStack() },
                                onOpenProgramEditor = { id -> navController.navigate(Routes.programEditor(id)) },
                                onOpenLlmImport = { navController.navigate(Routes.LLM_IMPORT) }
                            )
                        }
                        composable(
                            route = Routes.PROGRAM_EDITOR,
                            arguments = listOf(navArgument("programId") { type = NavType.LongType })
                        ) { entry ->
                            val programId = entry.arguments?.getLong("programId") ?: return@composable
                            ProgramEditorScreen(
                                programId = programId,
                                onBack = { navController.popBackStack() },
                                onOpenDayEditor = { dayId -> navController.navigate(Routes.dayEditor(dayId)) }
                            )
                        }
                        composable(
                            route = Routes.DAY_EDITOR,
                            arguments = listOf(navArgument("dayId") { type = NavType.LongType })
                        ) { entry ->
                            val dayId = entry.arguments?.getLong("dayId") ?: return@composable
                            DayEditorScreen(
                                dayId = dayId,
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(Routes.LLM_IMPORT) {
                            LlmImportScreen(
                                onBack = { navController.popBackStack() },
                                onImported = { newId ->
                                    navController.popBackStack()
                                    navController.navigate(Routes.programEditor(newId))
                                }
                            )
                        }
                        composable(
                            route = Routes.WORKOUT_EDIT,
                            arguments = listOf(navArgument("workoutId") { type = NavType.LongType })
                        ) { entry ->
                            val workoutId = entry.arguments?.getLong("workoutId") ?: return@composable
                            WorkoutEditScreen(
                                workoutId = workoutId,
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(Routes.SETTINGS) {
                            SettingsScreen(onBack = { navController.popBackStack() })
                        }
                    }
                }
            }
        }
    }
}
