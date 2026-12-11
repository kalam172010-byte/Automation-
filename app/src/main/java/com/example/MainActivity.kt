package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.GeminiAutomationEngine
import com.example.data.AutomationRepository
import com.example.firebase.configureAppCheck
import com.example.firebase.signOutUser
import com.example.model.UiState
import com.example.runner.AutomationRunner
import com.example.ui.components.ExecutionConsoleDialog
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.AutomationDetailScreen
import com.example.ui.screens.AutomationsListScreen
import com.example.ui.screens.RunHistoryScreen
import com.example.ui.screens.VoiceStudioScreen
import com.example.ui.theme.AutoFlowTheme
import com.example.viewmodel.AutoFlowViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class AutoFlowTab(
    val routeId: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    STUDIO("studio", R.string.nav_studio, Icons.Rounded.Mic, Icons.Outlined.Mic),
    AUTOMATIONS("automations", R.string.nav_automations, Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome),
    HISTORY("history", R.string.nav_runs, Icons.Rounded.History, Icons.Outlined.History)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent BEFORE Compose UI or ViewModels.
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            AutoFlowTheme {
                AutoFlowRoot()
            }
        }
    }
}

@Composable
private fun AutoFlowRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        val uid = user.uid
        key(uid) {
            AuthenticatedAutoFlowShell(
                currentUserId = uid,
                userDisplayName = user.displayName ?: user.email ?: "Account",
                userEmail = user.email.orEmpty()
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedAutoFlowShell(
    currentUserId: String,
    userDisplayName: String,
    userEmail: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: AutoFlowViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val repository = AutomationRepository(db)
                val aiEngine = GeminiAutomationEngine()
                val runner = AutomationRunner(app.applicationContext, aiEngine)
                AutoFlowViewModel(
                    repository = repository,
                    aiEngine = aiEngine,
                    runner = runner,
                    currentUserId = currentUserId
                )
            }
        }
    )

    val automationsState by viewModel.automationsState.collectAsStateWithLifecycle()
    val runsState by viewModel.runsState.collectAsStateWithLifecycle()
    val builderState by viewModel.builderState.collectAsStateWithLifecycle()
    val executionState by viewModel.executionState.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val isRefining by viewModel.isRefining.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var activeTab by remember { mutableStateOf(AutoFlowTab.STUDIO) }
    var selectedAutomationId by remember { mutableStateOf<String?>(null) }
    var showAccountMenu by remember { mutableStateOf(false) }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    val selectedAutomation = remember(automationsState, selectedAutomationId) {
        val id = selectedAutomationId ?: return@remember null
        val list = (automationsState as? UiState.Success)?.data ?: return@remember null
        list.firstOrNull { it.id == id }
    }

    fun launchSafeIntent(intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            viewModel.showMessage("No app available on this device to handle this action.")
        }
    }

    ExecutionConsoleDialog(
        state = executionState,
        onDismiss = { viewModel.clearExecutionState() },
        onLaunchIntent = { launchSafeIntent(it) },
        onCopied = { viewModel.showMessage(it) }
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                CenterAlignedTopAppBar(
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                MaterialTheme.colorScheme.primary,
                                                MaterialTheme.colorScheme.secondary
                                            )
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    },
                    actions = {
                        Box {
                            IconButton(
                                onClick = { showAccountMenu = true },
                                modifier = Modifier.testTag("account_menu_button")
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = CircleShape,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = userDisplayName.firstOrNull()?.uppercase() ?: "U",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            }
                            DropdownMenu(
                                expanded = showAccountMenu,
                                onDismissRequest = { showAccountMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = userEmail.ifBlank { userDisplayName },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    onClick = {},
                                    enabled = false
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.sign_out)) },
                                    leadingIcon = {
                                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                                    },
                                    onClick = {
                                        showAccountMenu = false
                                        signOutUser(
                                            credentialManager = credentialManager,
                                            scope = scope
                                        )
                                    },
                                    modifier = Modifier.testTag("sign_out_menu_item")
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (!isWideScreen && selectedAutomation == null) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        AutoFlowTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    selectedAutomationId = null
                                    activeTab = tab
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag("nav_${tab.routeId}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isWideScreen) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        AutoFlowTab.entries.forEach { tab ->
                            val selected = activeTab == tab && selectedAutomation == null
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    selectedAutomationId = null
                                    activeTab = tab
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag("rail_${tab.routeId}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    if (selectedAutomation != null) {
                        AutomationDetailScreen(
                            automation = selectedAutomation,
                            isRefining = isRefining,
                            onBack = { selectedAutomationId = null },
                            onRun = { viewModel.runAutomation(it) },
                            onToggleActive = { viewModel.toggleAutomationActive(it) },
                            onRefine = { auto, text, audio ->
                                viewModel.refineExistingAutomation(auto, text, audio)
                            },
                            onDelete = { id ->
                                viewModel.deleteAutomation(id) {
                                    selectedAutomationId = null
                                }
                            },
                            onShowMessage = { viewModel.showMessage(it) }
                        )
                    } else {
                        when (activeTab) {
                            AutoFlowTab.STUDIO -> {
                                VoiceStudioScreen(
                                    builderState = builderState,
                                    isSaving = isSaving,
                                    onVoiceCaptured = { viewModel.buildFromVoiceAudio(it) },
                                    onBuildFromText = { viewModel.buildFromTextPrompt(it) },
                                    onSaveDraft = { draft ->
                                        viewModel.saveDraft(draft) { createdId ->
                                            activeTab = AutoFlowTab.AUTOMATIONS
                                            selectedAutomationId = createdId
                                        }
                                    },
                                    onSaveAndRunDraft = { draft ->
                                        viewModel.saveAndRunDraft(draft) { createdId ->
                                            activeTab = AutoFlowTab.AUTOMATIONS
                                            selectedAutomationId = createdId
                                        }
                                    },
                                    onResetDraft = { viewModel.resetBuilder() },
                                    onShowMessage = { viewModel.showMessage(it) }
                                )
                            }

                            AutoFlowTab.AUTOMATIONS -> {
                                AutomationsListScreen(
                                    automationsState = automationsState,
                                    onOpenAutomation = { selectedAutomationId = it.id },
                                    onRunAutomation = { viewModel.runAutomation(it) },
                                    onToggleActive = { viewModel.toggleAutomationActive(it) },
                                    onNavigateToStudio = { activeTab = AutoFlowTab.STUDIO }
                                )
                            }

                            AutoFlowTab.HISTORY -> {
                                RunHistoryScreen(
                                    runsState = runsState,
                                    onDeleteRun = { viewModel.deleteRun(it) },
                                    onShowMessage = { viewModel.showMessage(it) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
