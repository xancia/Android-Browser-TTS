package com.terum.ttsreader

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TimerOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.terum.ttsreader.accessibility.CapturedPageRepository
import com.terum.ttsreader.reader.PlaybackState
import com.terum.ttsreader.reader.ReaderSessionManager
import com.terum.ttsreader.reader.ReaderUiState
import com.terum.ttsreader.reader.ReaderViewModel
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

class MainActivity : ComponentActivity() {
    private val viewModel: ReaderViewModel by viewModels()
    private var setupState by mutableStateOf(SetupChecklistState())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ReaderSessionManager.initialize(applicationContext)
        refreshSetupChecklist()
        handleIncomingIntent(intent)

        setContent {
            val appContext = applicationContext
            var darkModeEnabled by remember {
                mutableStateOf(UiSettingsStorage.loadDarkMode(appContext))
            }
            LaunchedEffect(darkModeEnabled) {
                UiSettingsStorage.saveDarkMode(appContext, darkModeEnabled)
            }
            MaterialTheme(
                colorScheme = if (darkModeEnabled) darkColorScheme() else lightColorScheme()
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                    val capturedData by CapturedPageRepository.latestCapture.collectAsStateWithLifecycle()
                    ReaderScreen(
                        uiState = uiState,
                        setupState = setupState,
                        capturedPreview = capturedData.text,
                        isDarkMode = darkModeEnabled,
                        onToggleDarkMode = { darkModeEnabled = !darkModeEnabled },
                        onSourceTextChange = viewModel::onSourceTextChange,
                        onPrepareText = viewModel::onPrepareText,
                        onPlayPause = viewModel::onPlayPause,
                        onStop = viewModel::onStop,
                        onPreviousSentence = viewModel::onPreviousSentence,
                        onNextSentence = viewModel::onNextSentence,
                        onLoadCapturedText = viewModel::onLoadCapturedText,
                        onOpenAccessibilitySettings = ::openAccessibilitySettings,
                        onOpenNotificationSettings = ::openNotificationSettings,
                        onOpenBatteryOptimizationSettings = ::openBatteryOptimizationSettings,
                        onSpeechRateChange = viewModel::onSpeechRateChange,
                        onPitchChange = viewModel::onPitchChange,
                        onSetSleepTimer = viewModel::onSetSleepTimer,
                        onClearSleepTimer = viewModel::onClearSleepTimer
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshSetupChecklist()
    }

    private fun openAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun openNotificationSettings() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        }
        startActivity(intent)
    }

    private fun openBatteryOptimizationSettings() {
        startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val sharedText = extractSharedText(intent) ?: return
        viewModel.onLoadSharedText(sharedText)
    }

    private fun extractSharedText(intent: Intent?): String? {
        val safeIntent = intent ?: return null
        return when (safeIntent.action) {
            Intent.ACTION_SEND -> safeIntent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }
            Intent.ACTION_PROCESS_TEXT -> safeIntent.getStringExtra(Intent.EXTRA_PROCESS_TEXT)?.takeIf { it.isNotBlank() }
            else -> null
        }
    }

    private fun refreshSetupChecklist() {
        val notificationsEnabled = NotificationManagerCompat.from(this).areNotificationsEnabled()
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        setupState = SetupChecklistState(
            accessibilityEnabled = isAccessibilityServiceEnabled(),
            notificationsEnabled = notificationsEnabled,
            batteryOptimizationDisabled = powerManager.isIgnoringBatteryOptimizations(packageName)
        )
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        val longName = "$packageName/com.terum.ttsreader.accessibility.ReaderAccessibilityService"
        val shortName = "$packageName/.accessibility.ReaderAccessibilityService"
        return enabledServices.split(':').any {
            it.equals(longName, ignoreCase = true) || it.equals(shortName, ignoreCase = true)
        }
    }
}

@Composable
private fun ReaderScreen(
    uiState: ReaderUiState,
    setupState: SetupChecklistState,
    capturedPreview: String,
    isDarkMode: Boolean,
    onToggleDarkMode: () -> Unit,
    onSourceTextChange: (String) -> Unit,
    onPrepareText: () -> Unit,
    onPlayPause: () -> Unit,
    onStop: () -> Unit,
    onPreviousSentence: () -> Unit,
    onNextSentence: () -> Unit,
    onLoadCapturedText: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenBatteryOptimizationSettings: () -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onClearSleepTimer: () -> Unit
) {
    var readerModeEnabled by rememberSaveable { mutableStateOf(false) }

    if (readerModeEnabled) {
        ReaderModeScreen(
            uiState = uiState,
            onExitReaderMode = { readerModeEnabled = false },
            onPlayPause = onPlayPause,
            onStop = onStop,
            onPreviousSentence = onPreviousSentence,
            onNextSentence = onNextSentence,
            onSpeechRateChange = onSpeechRateChange,
            onPitchChange = onPitchChange,
            onSetSleepTimer = onSetSleepTimer,
            onClearSleepTimer = onClearSleepTimer
        )
    } else {
        MainMenuScreen(
            uiState = uiState,
            setupState = setupState,
            capturedPreview = capturedPreview,
            isDarkMode = isDarkMode,
            onToggleDarkMode = onToggleDarkMode,
            onSourceTextChange = onSourceTextChange,
            onPrepareText = onPrepareText,
            onPlayPause = onPlayPause,
            onLoadCapturedText = onLoadCapturedText,
            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
            onOpenNotificationSettings = onOpenNotificationSettings,
            onOpenBatteryOptimizationSettings = onOpenBatteryOptimizationSettings,
            onEnterReaderMode = {
                if (uiState.sourceText.isNotBlank()) {
                    onPrepareText()
                }
                readerModeEnabled = true
            }
        )
    }
}

@Composable
private fun MainMenuScreen(
    uiState: ReaderUiState,
    setupState: SetupChecklistState,
    capturedPreview: String,
    isDarkMode: Boolean,
    onToggleDarkMode: () -> Unit,
    onSourceTextChange: (String) -> Unit,
    onPrepareText: () -> Unit,
    onPlayPause: () -> Unit,
    onLoadCapturedText: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenBatteryOptimizationSettings: () -> Unit,
    onEnterReaderMode: () -> Unit
) {
    val context = LocalContext.current
    val playPauseLabel = if (uiState.playbackState == PlaybackState.PLAYING) "Pause" else "Play"
    var textFieldValue by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(uiState.sourceText))
    }
    val globalGlossaryEntries = remember { mutableStateListOf<GlossaryEntry>() }
    val localGlossaryEntries = remember { mutableStateListOf<GlossaryEntry>() }
    var glossariesLoaded by remember { mutableStateOf(false) }
    var showGlossaryMenuDialog by rememberSaveable { mutableStateOf(false) }
    var showGlossaryDialog by rememberSaveable { mutableStateOf(false) }
    var glossaryFromDraft by rememberSaveable { mutableStateOf("") }
    var glossaryToDraft by rememberSaveable { mutableStateOf("") }
    var glossaryOriginalFromDraft by rememberSaveable { mutableStateOf("") }
    var glossaryTargetDraft by rememberSaveable { mutableStateOf(GlossaryBucket.LOCAL.name) }
    var glossaryTabDraft by rememberSaveable { mutableStateOf(GlossaryBucket.LOCAL.name) }
    var quickAddMenuExpanded by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(uiState.sourceText) {
        if (uiState.sourceText != textFieldValue.text) {
            textFieldValue = textFieldValue.copy(text = uiState.sourceText)
        }
    }
    LaunchedEffect(glossariesLoaded) {
        if (!glossariesLoaded) {
            globalGlossaryEntries.clear()
            globalGlossaryEntries.addAll(GlossaryStorage.load(context, GlossaryBucket.GLOBAL))
            localGlossaryEntries.clear()
            localGlossaryEntries.addAll(GlossaryStorage.load(context, GlossaryBucket.LOCAL))
            glossariesLoaded = true
        }
    }

    val selectedRawText = currentSelection(textFieldValue)
    val selectedGlossaryCandidate = normalizeGlossaryCandidate(selectedRawText)
    val selectedGlossaryPreview = selectedGlossaryCandidate.take(24)

    fun saveGlossary(bucket: GlossaryBucket) {
        val entries = when (bucket) {
            GlossaryBucket.GLOBAL -> globalGlossaryEntries.toList()
            GlossaryBucket.LOCAL -> localGlossaryEntries.toList()
        }
        GlossaryStorage.save(context, bucket, entries)
    }

    fun upsertGlossaryEntry(bucket: GlossaryBucket, entry: GlossaryEntry) {
        val target = when (bucket) {
            GlossaryBucket.GLOBAL -> globalGlossaryEntries
            GlossaryBucket.LOCAL -> localGlossaryEntries
        }
        val existingIndex = target.indexOfFirst { it.from.equals(entry.from, ignoreCase = true) }
        if (existingIndex >= 0) {
            target[existingIndex] = entry
        } else {
            target.add(entry)
        }
        saveGlossary(bucket)
    }

    fun removeGlossaryEntry(bucket: GlossaryBucket, index: Int) {
        val target = when (bucket) {
            GlossaryBucket.GLOBAL -> globalGlossaryEntries
            GlossaryBucket.LOCAL -> localGlossaryEntries
        }
        if (index in target.indices) {
            target.removeAt(index)
            saveGlossary(bucket)
        }
    }

    fun clearLocalGlossary() {
        localGlossaryEntries.clear()
        saveGlossary(GlossaryBucket.LOCAL)
    }

    fun removeGlossaryEntryByFrom(bucket: GlossaryBucket, from: String) {
        val target = when (bucket) {
            GlossaryBucket.GLOBAL -> globalGlossaryEntries
            GlossaryBucket.LOCAL -> localGlossaryEntries
        }
        val existingIndex = target.indexOfFirst { it.from.equals(from, ignoreCase = true) }
        if (existingIndex >= 0) {
            target.removeAt(existingIndex)
            saveGlossary(bucket)
        }
    }

    fun applyGlossaryRules(rules: List<GlossaryEntry>) {
        if (rules.isEmpty() || textFieldValue.text.isBlank()) return
        val updated = applyGlossaryReplacements(textFieldValue.text, rules)
        onSourceTextChange(updated)
        textFieldValue = textFieldValue.copy(text = updated)
    }

    fun openGlossaryAddDialog(
        initialFrom: String,
        bucket: GlossaryBucket,
        initialTo: String = "",
        originalFrom: String = ""
    ) {
        glossaryFromDraft = initialFrom
        glossaryToDraft = initialTo
        glossaryOriginalFromDraft = originalFrom
        glossaryTargetDraft = bucket.name
        showGlossaryDialog = true
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .padding(bottom = 84.dp)
        ) {
            Text(
                text = "TTS Reader",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Main Menu: share highlighted text into this app, then switch to Reader Mode.",
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = onToggleDarkMode,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = if (isDarkMode) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                    contentDescription = null
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(if (isDarkMode) "Light Mode" else "Dark Mode")
            }

            if (!setupState.isComplete) {
                Spacer(modifier = Modifier.height(12.dp))
                SetupChecklistCard(
                    setupState = setupState,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onOpenNotificationSettings = onOpenNotificationSettings,
                    onOpenBatteryOptimizationSettings = onOpenBatteryOptimizationSettings
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = onLoadCapturedText,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Load Captured Chrome Text")
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onPrepareText,
                    modifier = Modifier.weight(1f)
                ) { Text("Prepare") }
                Button(
                    onClick = onPlayPause,
                    modifier = Modifier.weight(1f)
                ) { Text(playPauseLabel) }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onEnterReaderMode,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Enter Reader Mode")
                }
                OutlinedButton(
                    onClick = { showGlossaryMenuDialog = true },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.MenuBook,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("Glossary")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Playback: ${uiState.playbackState.name.lowercase().replaceFirstChar(Char::uppercase)}",
                style = MaterialTheme.typography.bodyMedium
            )
            if (uiState.statusMessage.isNotBlank()) {
                Text(
                    text = uiState.statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            if (capturedPreview.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Captured preview:",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = capturedPreview.take(220),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = textFieldValue,
                onValueChange = {
                    textFieldValue = it
                    onSourceTextChange(it.text)
                },
                label = { Text("Reader Text") },
                minLines = 8,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (selectedGlossaryCandidate.isNotBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
            ) {
                FilledTonalIconButton(onClick = { quickAddMenuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = "Add selection to glossary"
                    )
                }
                DropdownMenu(
                    expanded = quickAddMenuExpanded,
                    onDismissRequest = { quickAddMenuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Add \"$selectedGlossaryPreview\" to Local") },
                        onClick = {
                            quickAddMenuExpanded = false
                            openGlossaryAddDialog(selectedGlossaryCandidate, GlossaryBucket.LOCAL)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Add \"$selectedGlossaryPreview\" to Global") },
                        onClick = {
                            quickAddMenuExpanded = false
                            openGlossaryAddDialog(selectedGlossaryCandidate, GlossaryBucket.GLOBAL)
                        }
                    )
                }
            }
        }
    }

    if (showGlossaryMenuDialog) {
        GlossaryMenuDialog(
            globalEntries = globalGlossaryEntries.toList(),
            localEntries = localGlossaryEntries.toList(),
            selectedTab = GlossaryBucket.valueOf(glossaryTabDraft),
            onSelectedTabChange = { glossaryTabDraft = it.name },
            onDismiss = { showGlossaryMenuDialog = false },
            onAddEntry = { bucket ->
                openGlossaryAddDialog("", bucket)
            },
            onEditEntry = { bucket, rule ->
                openGlossaryAddDialog(
                    initialFrom = rule.from,
                    bucket = bucket,
                    initialTo = rule.to,
                    originalFrom = rule.from
                )
            },
            onRemoveEntry = { bucket, index ->
                removeGlossaryEntry(bucket, index)
            },
            onClearLocal = { clearLocalGlossary() },
            onApplyGlobal = { applyGlossaryRules(globalGlossaryEntries) },
            onApplyLocal = { applyGlossaryRules(localGlossaryEntries) },
            onApplyBoth = {
                val allRules = buildList {
                    addAll(globalGlossaryEntries)
                    addAll(localGlossaryEntries)
                }
                applyGlossaryRules(allRules)
            }
        )
    }

    if (showGlossaryDialog) {
        val targetBucket = GlossaryBucket.valueOf(glossaryTargetDraft)
        val isEditingGlossary = glossaryOriginalFromDraft.isNotBlank()
        AlertDialog(
            onDismissRequest = {
                glossaryOriginalFromDraft = ""
                showGlossaryDialog = false
            },
            title = { Text(if (isEditingGlossary) "Edit Glossary Entry" else "Add To Glossary") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = glossaryFromDraft,
                        onValueChange = { glossaryFromDraft = it },
                        label = { Text("From") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = glossaryToDraft,
                        onValueChange = { glossaryToDraft = it },
                        label = { Text("Replace With") },
                        singleLine = true
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val targetLabel = if (targetBucket == GlossaryBucket.GLOBAL) "Global *" else "Global"
                        OutlinedButton(
                            onClick = { glossaryTargetDraft = GlossaryBucket.GLOBAL.name },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(targetLabel)
                        }
                        val localLabel = if (targetBucket == GlossaryBucket.LOCAL) "Local *" else "Local"
                        OutlinedButton(
                            onClick = { glossaryTargetDraft = GlossaryBucket.LOCAL.name },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(localLabel)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val from = normalizeGlossaryCandidate(glossaryFromDraft)
                        val to = glossaryToDraft.trim()
                        if (from.isNotBlank() && to.isNotBlank()) {
                            val originalFrom = normalizeGlossaryCandidate(glossaryOriginalFromDraft)
                            if (originalFrom.isNotBlank() && !originalFrom.equals(from, ignoreCase = true)) {
                                removeGlossaryEntryByFrom(targetBucket, originalFrom)
                            }
                            upsertGlossaryEntry(targetBucket, GlossaryEntry(from, to))
                            glossaryOriginalFromDraft = ""
                            showGlossaryDialog = false
                        }
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    glossaryOriginalFromDraft = ""
                    showGlossaryDialog = false
                }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun GlossaryMenuDialog(
    globalEntries: List<GlossaryEntry>,
    localEntries: List<GlossaryEntry>,
    selectedTab: GlossaryBucket,
    onSelectedTabChange: (GlossaryBucket) -> Unit,
    onDismiss: () -> Unit,
    onAddEntry: (GlossaryBucket) -> Unit,
    onEditEntry: (GlossaryBucket, GlossaryEntry) -> Unit,
    onRemoveEntry: (GlossaryBucket, Int) -> Unit,
    onClearLocal: () -> Unit,
    onApplyGlobal: () -> Unit,
    onApplyLocal: () -> Unit,
    onApplyBoth: () -> Unit
) {
    val activeEntries = if (selectedTab == GlossaryBucket.GLOBAL) globalEntries else localEntries
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Glossary Menu") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Global and Local glossaries are saved on this device.",
                    style = MaterialTheme.typography.bodySmall
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val globalLabel = if (selectedTab == GlossaryBucket.GLOBAL) {
                        "Global (${globalEntries.size}) *"
                    } else {
                        "Global (${globalEntries.size})"
                    }
                    OutlinedButton(
                        onClick = { onSelectedTabChange(GlossaryBucket.GLOBAL) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(globalLabel)
                    }
                    val localLabel = if (selectedTab == GlossaryBucket.LOCAL) {
                        "Local (${localEntries.size}) *"
                    } else {
                        "Local (${localEntries.size})"
                    }
                    OutlinedButton(
                        onClick = { onSelectedTabChange(GlossaryBucket.LOCAL) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(localLabel)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onAddEntry(selectedTab) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Add Entry")
                    }
                    OutlinedButton(
                        onClick = onClearLocal,
                        modifier = Modifier.weight(1f),
                        enabled = localEntries.isNotEmpty()
                    ) {
                        Text("Clear Local")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onApplyGlobal,
                        modifier = Modifier.weight(1f),
                        enabled = globalEntries.isNotEmpty()
                    ) {
                        Text("Apply Global")
                    }
                    OutlinedButton(
                        onClick = onApplyLocal,
                        modifier = Modifier.weight(1f),
                        enabled = localEntries.isNotEmpty()
                    ) {
                        Text("Apply Local")
                    }
                }
                Button(
                    onClick = onApplyBoth,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = globalEntries.isNotEmpty() || localEntries.isNotEmpty()
                ) {
                    Text("Apply Global + Local")
                }

                if (activeEntries.isEmpty()) {
                    Text(
                        text = "No entries yet.",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    activeEntries.forEachIndexed { index, rule ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${rule.from} -> ${rule.to}",
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            IconButton(onClick = { onEditEntry(selectedTab, rule) }) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = "Edit glossary entry"
                                )
                            }
                            IconButton(onClick = { onRemoveEntry(selectedTab, index) }) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = "Remove glossary entry"
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}

@Composable
private fun ReaderModeScreen(
    uiState: ReaderUiState,
    onExitReaderMode: () -> Unit,
    onPlayPause: () -> Unit,
    onStop: () -> Unit,
    onPreviousSentence: () -> Unit,
    onNextSentence: () -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onClearSleepTimer: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp)
    ) {
        TextButton(
            onClick = onExitReaderMode,
            modifier = Modifier.align(Alignment.TopStart)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back"
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Reader Mode",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = if (uiState.sentences.isNotEmpty()) {
                    "Sentence ${uiState.currentSentenceIndex + 1} of ${uiState.sentences.size}"
                } else {
                    "No prepared sentences"
                },
                style = MaterialTheme.typography.bodySmall
            )
            if (uiState.sleepTimerRemainingMs > 0L) {
                Text(
                    text = "Sleep: ${formatDuration(uiState.sleepTimerRemainingMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }

        ReaderModeContextCard(
            sentences = uiState.sentences,
            currentIndex = uiState.currentSentenceIndex,
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxSize()
                .padding(top = 96.dp, bottom = 108.dp)
        )

        Card(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalIconButton(onClick = onPreviousSentence) {
                        Icon(
                            imageVector = Icons.Filled.SkipPrevious,
                            contentDescription = "Previous sentence"
                        )
                    }
                    FilledTonalIconButton(onClick = onPlayPause) {
                        Icon(
                            imageVector = if (uiState.playbackState == PlaybackState.PLAYING) {
                                Icons.Filled.Pause
                            } else {
                                Icons.Filled.PlayArrow
                            },
                            contentDescription = if (uiState.playbackState == PlaybackState.PLAYING) "Pause" else "Play"
                        )
                    }
                    FilledTonalIconButton(onClick = onNextSentence) {
                        Icon(
                            imageVector = Icons.Filled.SkipNext,
                            contentDescription = "Next sentence"
                        )
                    }
                    FilledTonalIconButton(onClick = onStop) {
                        Icon(
                            imageVector = Icons.Filled.Stop,
                            contentDescription = "Stop"
                        )
                    }
                    Box {
                        FilledTonalIconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                imageVector = Icons.Filled.Menu,
                                contentDescription = "Reader menu"
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Settings,
                                        contentDescription = null
                                    )
                                },
                                text = { Text("Settings") },
                                onClick = {
                                    menuExpanded = false
                                    showSettings = true
                                }
                            )
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Timer,
                                        contentDescription = null
                                    )
                                },
                                text = { Text("Sleep 15m") },
                                onClick = {
                                    menuExpanded = false
                                    onSetSleepTimer(15)
                                }
                            )
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Timer,
                                        contentDescription = null
                                    )
                                },
                                text = { Text("Sleep 30m") },
                                onClick = {
                                    menuExpanded = false
                                    onSetSleepTimer(30)
                                }
                            )
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.TimerOff,
                                        contentDescription = null
                                    )
                                },
                                text = { Text("Clear Sleep") },
                                onClick = {
                                    menuExpanded = false
                                    onClearSleepTimer()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Exit Reader Mode") },
                                onClick = {
                                    menuExpanded = false
                                    onExitReaderMode()
                                }
                            )
                        }
                    }
                }
                if (uiState.statusMessage.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = uiState.statusMessage,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }

    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("Reader Settings") },
            text = {
                Column {
                    Text("Speech Rate: ${"%.2f".format(uiState.speechRate)}")
                    Slider(
                        value = uiState.speechRate,
                        onValueChange = onSpeechRateChange,
                        valueRange = 0.5f..2.0f
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Pitch: ${"%.2f".format(uiState.pitch)}")
                    Slider(
                        value = uiState.pitch,
                        onValueChange = onPitchChange,
                        valueRange = 0.5f..2.0f
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showSettings = false }) {
                    Text("Done")
                }
            }
        )
    }
}

@Composable
private fun ReaderModeContextCard(
    sentences: List<String>,
    currentIndex: Int,
    modifier: Modifier = Modifier
) {
    if (sentences.isEmpty()) {
        Card(modifier = modifier) {
            Text(
                text = "Load text in Main Menu, then come back to Reader Mode.",
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        return
    }

    val listState = rememberLazyListState()
    LaunchedEffect(sentences.size, currentIndex) {
        if (sentences.isEmpty()) return@LaunchedEffect
        val targetIndex = (currentIndex - 3).coerceAtLeast(0).coerceAtMost(sentences.lastIndex)
        listState.animateScrollToItem(targetIndex)
    }

    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(vertical = 20.dp)
            ) {
                itemsIndexed(sentences) { index, sentence ->
                    val isCurrent = index == currentIndex
                    val lineColor by animateColorAsState(
                        targetValue = if (isCurrent) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f)
                        },
                        label = "sentenceLineColor"
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(lineColor, RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = sentence,
                            style = if (isCurrent) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }

            val fadeBaseColor = MaterialTheme.colorScheme.surface
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(44.dp)
                    .background(
                        brush = Brush.verticalGradient(
                            listOf(
                                fadeBaseColor,
                                fadeBaseColor.copy(alpha = 0f)
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(44.dp)
                    .background(
                        brush = Brush.verticalGradient(
                            listOf(
                                fadeBaseColor.copy(alpha = 0f),
                                fadeBaseColor
                            )
                        )
                    )
            )
        }
    }
}

@Composable
private fun SetupChecklistCard(
    setupState: SetupChecklistState,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenBatteryOptimizationSettings: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "Setup",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Accessibility: ${if (setupState.accessibilityEnabled) "OK" else "Needs setup"}",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = "Notifications: ${if (setupState.notificationsEnabled) "OK" else "Needs setup"}",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = "Battery optimization: ${if (setupState.batteryOptimizationDisabled) "Disabled (OK)" else "Enabled"}",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenAccessibilitySettings,
                    modifier = Modifier.weight(1f)
                ) { Text("Accessibility") }
                OutlinedButton(
                    onClick = onOpenNotificationSettings,
                    modifier = Modifier.weight(1f)
                ) { Text("Notifications") }
                OutlinedButton(
                    onClick = onOpenBatteryOptimizationSettings,
                    modifier = Modifier.weight(1f)
                ) { Text("Battery") }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ReaderScreenPreview() {
    MaterialTheme {
        ReaderScreen(
            uiState = ReaderUiState(
                sourceText = "Example sentence one. Example sentence two. Example sentence three.",
                sentences = listOf(
                    "Example sentence one.",
                    "Example sentence two.",
                    "Example sentence three."
                ),
                currentSentenceIndex = 1,
                playbackState = PlaybackState.PAUSED
            ),
            setupState = SetupChecklistState(),
            capturedPreview = "Captured preview sample text.",
            isDarkMode = false,
            onToggleDarkMode = {},
            onSourceTextChange = {},
            onPrepareText = {},
            onPlayPause = {},
            onStop = {},
            onPreviousSentence = {},
            onNextSentence = {},
            onLoadCapturedText = {},
            onOpenAccessibilitySettings = {},
            onOpenNotificationSettings = {},
            onOpenBatteryOptimizationSettings = {},
            onSpeechRateChange = {},
            onPitchChange = {},
            onSetSleepTimer = {},
            onClearSleepTimer = {}
        )
    }
}

private data class SetupChecklistState(
    val accessibilityEnabled: Boolean = false,
    val notificationsEnabled: Boolean = false,
    val batteryOptimizationDisabled: Boolean = false
) {
    val isComplete: Boolean
        get() = accessibilityEnabled && notificationsEnabled
}

private data class GlossaryEntry(
    val from: String,
    val to: String
)

private enum class GlossaryBucket {
    GLOBAL,
    LOCAL
}

private object GlossaryStorage {
    private const val PREFS_NAME = "glossary_prefs"
    private const val KEY_GLOBAL = "global_entries"
    private const val KEY_LOCAL = "local_entries"

    fun load(context: Context, bucket: GlossaryBucket): List<GlossaryEntry> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(keyFor(bucket), null) ?: return emptyList()
        return decode(raw)
    }

    fun save(context: Context, bucket: GlossaryBucket, entries: List<GlossaryEntry>) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(keyFor(bucket), encode(entries)).apply()
    }

    private fun keyFor(bucket: GlossaryBucket): String {
        return if (bucket == GlossaryBucket.GLOBAL) KEY_GLOBAL else KEY_LOCAL
    }

    private fun encode(entries: List<GlossaryEntry>): String {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject().apply {
                    put("from", entry.from)
                    put("to", entry.to)
                }
            )
        }
        return array.toString()
    }

    private fun decode(raw: String): List<GlossaryEntry> {
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val from = item.optString("from").trim()
                    val to = item.optString("to").trim()
                    if (from.isNotBlank() && to.isNotBlank()) {
                        add(GlossaryEntry(from, to))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }
}

private object UiSettingsStorage {
    private const val PREFS_NAME = "ui_settings"
    private const val KEY_DARK_MODE = "dark_mode"

    fun loadDarkMode(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_DARK_MODE, false)
    }

    fun saveDarkMode(context: Context, enabled: Boolean) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_DARK_MODE, enabled).apply()
    }
}

private fun applyGlossaryReplacements(
    sourceText: String,
    rules: List<GlossaryEntry>
): String {
    var updated = sourceText
    for (rule in rules) {
        val from = normalizeGlossaryCandidate(rule.from)
        if (from.isBlank()) continue
        val regex = Regex("\\b${Regex.escape(from)}\\b", setOf(RegexOption.IGNORE_CASE))
        updated = regex.replace(updated, rule.to.trim())
    }
    return updated
}

private fun currentSelection(value: TextFieldValue): String {
    val safeStart = min(value.selection.start, value.selection.end).coerceAtLeast(0)
    val safeEnd = max(value.selection.start, value.selection.end).coerceAtMost(value.text.length)
    if (safeEnd <= safeStart) {
        return ""
    }
    return value.text.substring(safeStart, safeEnd)
}

private fun normalizeGlossaryCandidate(input: String): String {
    return input.trim().trim(
        ' ',
        '\n',
        '\t',
        '.',
        ',',
        '!',
        '?',
        ';',
        ':',
        '"',
        '\'',
        '(',
        ')',
        '[',
        ']',
        '{',
        '}'
    )
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1_000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%02d:%02d".format(minutes, seconds)
}
