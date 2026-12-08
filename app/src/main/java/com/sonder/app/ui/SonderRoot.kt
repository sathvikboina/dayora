package com.sonder.app.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.sonder.app.data.local.entity.ChapterEntity
import com.sonder.app.data.local.entity.MomentEntity
import com.sonder.app.data.local.entity.OpenWhenEnvelopeEntity
import com.sonder.app.ui.calendar.CalendarScreen
import com.sonder.app.ui.chapter.ChapterDetailScreen
import com.sonder.app.ui.capture.CaptureSheet
import com.sonder.app.ui.components.LivingAuraBackground
import com.sonder.app.ui.home.HomeScreen
import com.sonder.app.ui.lock.LockScreen
import com.sonder.app.ui.rainroom.RainRoomScreen
import com.sonder.app.ui.settings.SettingsScreen
import com.sonder.app.ui.theme.SonderTheme
import com.sonder.app.ui.theme.TimeOfDayMood
import com.sonder.app.ui.theme.forDarkTheme
import com.sonder.app.ui.threads.ThreadsScreen
import com.sonder.app.util.DateDisplayFormatter
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Per-process app-lock state. Survives configuration changes (rotation keeps
 * the app open) but never the process itself, so a killed app always asks for
 * the PIN again. Deliberately not saved to disk.
 */
private object AppLockSession {
    var unlocked = false
}

@Composable
fun SonderRoot(viewModel: SonderViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }

    LaunchedEffect(Unit) { viewModel.rescheduleReminderIfNeeded() }

    // 0 = still resolving the setting, 1 = open, 2 = locked.
    var lockState by remember {
        mutableStateOf(if (AppLockSession.unlocked) 1 else 0)
    }
    LaunchedEffect(
        state.settings.loaded,
        state.settings.appLockEnabled,
        state.settings.pinHash
    ) {
        if (state.settings.loaded && lockState == 0) {
            lockState = when {
                !state.settings.appLockEnabled || state.settings.pinHash == null -> 1
                AppLockSession.unlocked -> 1
                else -> 2
            }
        }
    }

    // Re-lock after twenty seconds away. The grace period avoids locking while
    // the system photo picker, camera or biometric sheet is briefly on top; an
    // in-progress capture is not lost because it stays in ViewModel state and
    // reappears after unlocking.
    val lifecycleOwner = LocalLifecycleOwner.current
    var backgroundedAt by remember { mutableStateOf(0L) }
    DisposableEffect(
        lifecycleOwner,
        state.settings.appLockEnabled,
        state.settings.pinHash
    ) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    if (activity?.isChangingConfigurations != true) {
                        backgroundedAt = SystemClock.elapsedRealtime()
                        // The separate Rain Room / Unsent PIN is per-session.
                        viewModel.lockVault()
                    }
                }
                Lifecycle.Event.ON_START -> {
                    val awayFor = if (backgroundedAt == 0L) {
                        0L
                    } else {
                        SystemClock.elapsedRealtime() - backgroundedAt
                    }
                    if (lockState == 1 &&
                        state.settings.appLockEnabled &&
                        state.settings.pinHash != null &&
                        awayFor >= 20_000L
                    ) {
                        AppLockSession.unlocked = false
                        lockState = 2
                    }
                    backgroundedAt = 0L
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    SonderTheme(mode = state.settings.themeMode) {
        val darkTheme = when (state.settings.themeMode) {
            com.sonder.app.data.prefs.ThemeMode.AUTO -> TimeOfDayMood.current().isDark
            com.sonder.app.data.prefs.ThemeMode.LIGHT -> false
            com.sonder.app.data.prefs.ThemeMode.DARK -> true
        }
        val baseMood = TimeOfDayMood.current().forDarkTheme(darkTheme)

        if (lockState == 0) {
            Box(modifier = Modifier.fillMaxSize())
            return@SonderTheme
        }

        if (lockState == 2) {
            LockScreen(
                onUnlock = {
                    AppLockSession.unlocked = true
                    lockState = 1
                },
                onVerifyPin = { pin -> viewModel.verifyPin(pin) },
                onEraseAll = {
                    AppLockSession.unlocked = false
                    viewModel.deleteAllData()
                }
            )
            return@SonderTheme
        }

        MainVault(
            viewModel = viewModel,
            state = state,
            baseMood = baseMood,
            darkTheme = darkTheme,
            activity = activity
        )
    }
}

@Composable
private fun MainVault(
    viewModel: SonderViewModel,
    state: SonderUiState,
    baseMood: TimeOfDayMood,
    darkTheme: Boolean,
    activity: Activity?
) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val route = remember(backStackEntry) {
        Screen.entries.firstOrNull { it.route == backStackEntry?.destination?.route }
            ?: Screen.HOME
    }
    fun go(screen: Screen) {
        navController.navigate(screen.route) {
            launchSingleTop = true
            restoreState = true
        }
    }
    var captureRequest by remember { mutableStateOf<CaptureRequest?>(null) }
    var selectedEnvelope by remember { mutableStateOf<OpenWhenEnvelopeEntity?>(null) }

    val shareChapterRecap: (ChapterEntity) -> Unit = { chapter ->
        viewModel.chapterRecapText(chapter) { text, card ->
            val send = Intent(Intent.ACTION_SEND).apply {
                type = if (card != null) "image/png" else "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                if (card != null) {
                    runCatching {
                        val uri = androidx.core.content.FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            card
                        )
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                }
            }
            runCatching {
                context.startActivity(Intent.createChooser(send, "Share chapter recap"))
            }
        }
    }

    val isSanctuary = route == Screen.RAIN_ROOM
    DisposableEffect(isSanctuary, activity) {
        val window = activity?.window
        if (isSanctuary) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (isSanctuary) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    LaunchedEffect(state.statusMessage) {
        val message = state.statusMessage ?: return@LaunchedEffect
        snackbar.showSnackbar(message)
        viewModel.consumeStatusMessage()
    }

    LaunchedEffect(route) {
        if (route != Screen.RAIN_ROOM) viewModel.lockVault()
        if (route != Screen.THREADS) { /* filter is local to the screen */ }
    }

    val navItems = listOf(
        Triple(Screen.HOME, Icons.Outlined.Home, "Home"),
        Triple(Screen.CALENDAR, Icons.Outlined.CalendarMonth, "Calendar"),
        Triple(Screen.THREADS, Icons.Outlined.AutoAwesome, "Threads"),
        Triple(Screen.RAIN_ROOM, Icons.Outlined.WaterDrop, "Rain Room"),
        Triple(Screen.SETTINGS, Icons.Outlined.Settings, "Settings")
    )

    LivingAuraBackground(mood = if (isSanctuary) TimeOfDayMood.RAIN_ROOM else baseMood) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                NavigationBar(
                    containerColor = if (isSanctuary) Color(0xE61A2130)
                    else MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    tonalElevation = 0.dp
                ) {
                    navItems.forEach { (screen, icon: ImageVector, label) ->
                        NavigationBarItem(
                            selected = route == screen,
                            onClick = {
                                navController.navigate(screen.route) {
                                    popUpTo(Screen.HOME.route) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = if (isSanctuary) Color(0xFF9BB4D8)
                                else MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                indicatorColor = if (isSanctuary) Color(0xFF283347)
                                else MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            )
                        )
                    }
                }
            }
        ) { padding ->
            val modifier = Modifier.fillMaxSize().padding(padding)
            Box(modifier = modifier) {
                NavHost(
                    navController = navController,
                    startDestination = Screen.HOME.route
                ) {
                    Screen.entries.filter { it != Screen.CHAPTER_DETAIL }.forEach { screen ->
                        composable(screen.route) {
                            when (screen) {
                    Screen.HOME -> HomeScreen(
                        goodDayCount = state.goodDayCount,
                        totalMomentCount = state.totalMomentCount,
                        firstMomentDate = state.firstMomentDate,
                        todayMoments = state.todayMoments,
                        yesterdayHasMoment = state.yesterdayHasMoment,
                        photosByMoment = state.photosByMoment,
                        unlockedEnvelopes = state.unlockedEnvelopes,
                        chapters = state.chapters,
                        insights = state.insights,
                        showWelcomeBack = state.showWelcomeBack,
                        weather = viewModel.dayWeather(state.todayMoments),
                        reReadEnabled = state.totalMomentCount >= 50,
                        onDismissWelcomeBack = viewModel::dismissWelcomeBack,
                        onOpenEnvelope = { selectedEnvelope = it },
                        onCapture = { openCapture(viewModel, captureRequest, LocalDate.now()) { captureRequest = it } },
                        onCaptureYesterday = {
                            openCapture(viewModel, captureRequest, LocalDate.now().minusDays(1)) {
                                captureRequest = it
                            }
                        },
                        onEditMoment = { moment ->
                            openCapture(
                                viewModel,
                                captureRequest,
                                runCatching { LocalDate.parse(moment.localDate) }.getOrDefault(LocalDate.now()),
                                existing = moment
                            ) { captureRequest = it }
                        },
                        onOpenRainRoom = { go(Screen.RAIN_ROOM) },
                        onRollReRead = viewModel::rollReRead,
                        onOpenSettings = { go(Screen.SETTINGS) },
                        onChapterKeepGoing = viewModel::keepChapterGoing,
                        onChapterEnded = { viewModel.closeChapter(it) },
                        onOpenChapter = { chapterId ->
                            navController.navigate("${Screen.CHAPTER_DETAIL.route}/$chapterId")
                        }
                    )

                    Screen.CALENDAR -> CalendarScreen(
                        selectedDate = state.selectedDate,
                        allMoments = state.allMoments,
                        selectedDayMoments = state.selectedDayMoments,
                        photosByMoment = state.photosByMoment,
                        dayMoods = state.dayMoods,
                        chapters = state.chapters,
                        onSelectDate = viewModel::selectDate,
                        onCaptureForDate = { date, existing ->
                            openCapture(viewModel, captureRequest, date, existing) { captureRequest = it }
                        },
                        onEditMoment = { moment ->
                            openCapture(
                                viewModel,
                                captureRequest,
                                runCatching { LocalDate.parse(moment.localDate) }.getOrDefault(LocalDate.now()),
                                existing = moment
                            ) { captureRequest = it }
                        },
                        onCreateChapter = viewModel::createChapter,
                        onCloseChapter = { viewModel.closeChapter(it) },
                        onDeleteChapter = viewModel::deleteChapter,
                        onSetChapterCover = { chapter, uri -> viewModel.setChapterCover(chapter, uri) },
                        onShareChapterRecap = shareChapterRecap,
                        onOpenChapter = { chapterId ->
                            navController.navigate("${Screen.CHAPTER_DETAIL.route}/$chapterId")
                        },
                        onOpenSettings = { go(Screen.SETTINGS) }
                    )

                    Screen.THREADS -> ThreadsScreen(
                        threads = state.threads,
                        noticedThreads = state.noticedThreads,
                        allMoments = state.allMoments,
                        initialFilterNormalized = null,
                        searchMatches = state.searchMatches,
                        onSearch = viewModel::searchLexical,
                        onRenameSpark = viewModel::renameSpark,
                        onMergeSpark = viewModel::mergeSpark,
                        onSetSparkKind = viewModel::setSparkKind,
                        onConfirmNoticed = viewModel::confirmNoticed,
                        onDismissNoticed = viewModel::dismissNoticed,
                        onOpenMoment = { moment ->
                            openCapture(
                                viewModel,
                                captureRequest,
                                runCatching { LocalDate.parse(moment.localDate) }.getOrDefault(LocalDate.now()),
                                existing = moment
                            ) { captureRequest = it }
                        },
                        onOpenSettings = { go(Screen.SETTINGS) }
                    )

                    Screen.RAIN_ROOM -> RainRoomScreen(
                        rainMoments = state.rainRoomMoments,
                        unsentMoments = state.unsentMoments,
                        vaultPinConfigured = state.vaultPinConfigured,
                        vaultUnlocked = state.vaultUnlocked,
                        onUnlockVault = viewModel::unlockVault,
                        onLockVault = viewModel::lockVault,
                        onAddRain = {
                            openCapture(
                                viewModel,
                                captureRequest,
                                LocalDate.now(),
                                forceRainRoom = true
                            ) { captureRequest = it }
                        },
                        onAddUnsent = {
                            openCapture(
                                viewModel,
                                captureRequest,
                                LocalDate.now(),
                                forceUnsent = true
                            ) { captureRequest = it }
                        },
                        onEditMoment = { moment ->
                            openCapture(
                                viewModel,
                                captureRequest,
                                runCatching { LocalDate.parse(moment.localDate) }.getOrDefault(LocalDate.now()),
                                existing = moment
                            ) { captureRequest = it }
                        },
                        onLetGo = viewModel::letGo,
                        onDelete = viewModel::deleteMoment
                    )

                    Screen.CHAPTER_DETAIL -> Unit

                    Screen.SETTINGS -> SettingsScreen(
                        settings = state.settings,
                        momentCount = state.totalMomentCount,
                        onBack = { navController.popBackStack(Screen.HOME.route, inclusive = false) },
                        onOpenBatterySettings = {
                            val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            runCatching { context.startActivity(intent) }
                        },
                        onThemeMode = viewModel::setThemeMode,
                        onEnableLock = viewModel::setupPin,
                        onDisableLock = { viewModel.setAppLockEnabled(false) },
                        onUpdatePin = viewModel::updatePin,
                        onSetVaultPin = viewModel::setVaultPin,
                        onDisableVaultLock = viewModel::disableVaultLock,
                        onSetReminder = viewModel::setReminder,
                        onExportCsv = viewModel::exportCsv,
                        onExportBackup = viewModel::exportEncrypted,
                        onRestore = viewModel::restoreEncrypted,
                        onDeleteAll = viewModel::deleteAllData,
                        onNotify = { message ->
                            scope.launch { snackbar.showSnackbar(message) }
                        }
                    )
                            }
                        }
                    }

                    composable(
                        route = "${Screen.CHAPTER_DETAIL.route}/{chapterId}",
                        arguments = listOf(
                            navArgument("chapterId") { type = NavType.LongType }
                        )
                    ) { entry ->
                        val chapterId = entry.arguments?.getLong("chapterId") ?: return@composable
                        ChapterDetailScreen(
                            chapterId = chapterId,
                            details = state.chapterDetails[chapterId],
                            dayMoods = state.dayMoods,
                            photosByMoment = state.photosByMoment,
                            vaultPinConfigured = state.vaultPinConfigured,
                            vaultUnlocked = state.vaultUnlocked,
                            onBack = { navController.popBackStack() },
                            onEditMoment = { moment ->
                                openCapture(
                                    viewModel,
                                    captureRequest,
                                    runCatching { LocalDate.parse(moment.localDate) }
                                        .getOrDefault(LocalDate.now()),
                                    existing = moment
                                ) { captureRequest = it }
                            },
                            onEditChapter = viewModel::updateChapter,
                            onCloseChapter = { viewModel.closeChapter(it) },
                            onDeleteChapter = { chapter ->
                                viewModel.deleteChapter(chapter)
                                navController.popBackStack()
                            },
                            onSetChapterCover = { chapter, uri ->
                                viewModel.setChapterCover(chapter, uri)
                            },
                            onShareChapterRecap = shareChapterRecap,
                            onUnlockVault = viewModel::unlockVault,
                            onPinPolarity = viewModel::setChapterPolarity,
                            onClearPolarity = viewModel::clearChapterPolarity
                        )
                    }
                }
            }
        }
    }

    captureRequest?.let { request ->
        val existingTags = remember(request.existing, state.allTags) {
            if (request.existing == null) emptyList()
            else state.allTags.filter { it.momentId == request.existing.id }
        }
        val existingSparks = remember(existingTags) {
            existingTags.filter { it.userConfirmed }.map { it.tagName }.toSet()
        }
        val existingPhotos = remember(request.existing, state.photosByMoment) {
            request.existing?.let { state.photosByMoment[it.id].orEmpty() }.orEmpty()
        }
        CaptureSheet(
            date = request.date,
            existing = request.existing,
            existingSparks = existingSparks,
            existingTags = existingTags,
            existingPhotos = existingPhotos,
            sparkContext = state.sparkContext,
            initialMoods = state.dayMoods[DateDisplayFormatter.toStorageIso(request.date)].orEmpty(),
            chapters = state.chapters,
            chapterOverrides = state.chapterOverrides,
            forceRainRoom = request.forceRainRoom,
            forceUnsent = request.forceUnsent,
            showSwipeHint = !state.settings.swipeHintSeen,
            onSwipeHintConsumed = viewModel::markSwipeHintSeen,
            onDismiss = {
                captureRequest = null
                viewModel.closeCapture()
            },
            onSave = { draft ->
                captureRequest = null
                viewModel.saveMoment(draft)
            },
            onDismissNoticed = viewModel::dismissNoticed,
            onRenameSpark = viewModel::renameSpark,
            onDelete = viewModel::deleteMoment,
            onLetGo = viewModel::letGo
        )
    }

    selectedEnvelope?.let { envelope ->
        AlertDialog(
            onDismissRequest = { selectedEnvelope = null },
            title = { Text(envelope.titleHint ?: "An envelope from before") },
            text = {
                Text(
                    envelope.bodyText?.takeIf { it.isNotBlank() }
                        ?: if (envelope.audioFileName != null) "A voice note is waiting inside." else "A quiet mark."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.openEnvelope(envelope)
                    selectedEnvelope = null
                }) { Text("Keep this close") }
            },
            dismissButton = {
                TextButton(onClick = { selectedEnvelope = null }) { Text("Later") }
            }
        )
    }

    state.reReadMoment?.let { moment ->
        AlertDialog(
            onDismissRequest = viewModel::dismissReRead,
            title = { Text("A memory from before") },
            text = {
                Text(
                    "On ${DateDisplayFormatter.isoToDisplayString(moment.localDate)} you wrote:\n\n" +
                        "\u201C${moment.bodyText.orEmpty()}\u201D"
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissReRead) { Text("Keep this close") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissReRead) { Text("Not now") }
            }
        )
    }
}

private data class CaptureRequest(
    val date: LocalDate,
    val existing: MomentEntity?,
    val forceRainRoom: Boolean,
    val forceUnsent: Boolean
)

private fun openCapture(
    viewModel: SonderViewModel,
    current: CaptureRequest?,
    date: LocalDate,
    existing: MomentEntity? = null,
    forceRainRoom: Boolean = false,
    forceUnsent: Boolean = false,
    update: (CaptureRequest?) -> Unit
) {
    viewModel.openCapture(date, existing = existing, forceRainRoom = forceRainRoom)
    update(
        CaptureRequest(
            date = date,
            existing = existing,
            forceRainRoom = forceRainRoom,
            forceUnsent = forceUnsent
        )
    )
}

private fun Context.findActivity(): Activity? {
    var context: Context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}
