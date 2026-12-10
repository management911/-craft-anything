package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.model.InspectionMode
import com.example.model.McpServerStatus
import com.example.ui.CraftViewModel
import com.example.ui.screens.CliMcpScreen
import com.example.ui.screens.InspectorScreen
import com.example.ui.screens.ProjectsScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.screens.WorkbenchScreen
import com.example.ui.theme.CraftAnythingTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            val viewModel: CraftViewModel = viewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()

            CraftAnythingTheme(darkTheme = settings.darkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    CraftAnythingRoot(viewModel = viewModel)
                }
            }
        }
    }
}

@Composable
private fun CraftAnythingRoot(viewModel: CraftViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val workspaces by viewModel.savedWorkspaces.collectAsStateWithLifecycle()
    val mcpStatus by viewModel.mcpStatus.collectAsStateWithLifecycle()

    if (uiState.selectedTab != 0) {
        BackHandler {
            viewModel.selectTab(0)
        }
    }

    val navItems = listOf(
        Triple(stringResource(R.string.nav_workbench), Icons.Filled.Build, Icons.Outlined.Build),
        Triple(stringResource(R.string.nav_inspector), Icons.Filled.Memory, Icons.Outlined.Memory),
        Triple(stringResource(R.string.nav_studio), Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
        Triple(stringResource(R.string.nav_cli_mcp), Icons.Filled.Terminal, Icons.Outlined.Terminal),
        Triple(stringResource(R.string.nav_projects), Icons.Filled.FolderSpecial, Icons.Outlined.FolderSpecial)
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        if (useRail) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                NavigationRail(
                    modifier = Modifier.fillMaxHeight(),
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    navItems.forEachIndexed { index, (label, filledIcon, outlinedIcon) ->
                        val selected = uiState.selectedTab == index
                        NavigationRailItem(
                            selected = selected,
                            onClick = { viewModel.selectTab(index) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) filledIcon else outlinedIcon,
                                    contentDescription = label
                                )
                            },
                            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.testTag("nav_item_$index")
                        )
                    }
                }
                CraftTabContent(
                    selectedTab = uiState.selectedTab,
                    viewModel = viewModel,
                    uiState = uiState,
                    settings = settings,
                    workspaces = workspaces,
                    mcpStatus = mcpStatus,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        navItems.forEachIndexed { index, (label, filledIcon, outlinedIcon) ->
                            val selected = uiState.selectedTab == index
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(index) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) filledIcon else outlinedIcon,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.testTag("nav_item_$index")
                            )
                        }
                    }
                }
            ) { innerPadding ->
                CraftTabContent(
                    selectedTab = uiState.selectedTab,
                    viewModel = viewModel,
                    uiState = uiState,
                    settings = settings,
                    workspaces = workspaces,
                    mcpStatus = mcpStatus,
                    modifier = Modifier.padding(innerPadding)
                )
            }
        }
    }
}

@Composable
private fun CraftTabContent(
    selectedTab: Int,
    viewModel: CraftViewModel,
    uiState: com.example.ui.CraftAppUiState,
    settings: com.example.data.UserSettings,
    workspaces: List<com.example.data.CraftWorkspace>,
    mcpStatus: McpServerStatus,
    modifier: Modifier = Modifier
) {
    when (selectedTab) {
        0 -> WorkbenchScreen(
            uiState = uiState,
            onSelectTargetKind = viewModel::selectTargetKind,
            onUpdateUrl = viewModel::updateUrlInput,
            onInspectWebsite = viewModel::inspectWebsite,
            onUpdateAppSearch = viewModel::updateAppSearchQuery,
            onRefreshApps = viewModel::loadInstalledApps,
            onInspectApp = viewModel::inspectApp,
            onInspectFile = viewModel::inspectFile,
            onModeChanged = { mode -> viewModel.setInspectionMode(mode, reinspectIfReady = false) },
            modifier = modifier
        )

        1 -> InspectorScreen(
            uiState = uiState,
            toolsForTarget = viewModel.getToolsForCurrentTarget(),
            onModeChangedAndReinspect = { mode ->
                viewModel.setInspectionMode(mode, reinspectIfReady = true)
            },
            onRunStudy = viewModel::runStudyStep,
            onRunTool = viewModel::runSingleTool,
            onClearToolBanner = viewModel::clearToolBanner,
            onSetBreakpointWidth = viewModel::setBreakpointWidth,
            onFeatureSearchChanged = viewModel::updateFeatureSearch,
            onAddUnknown = viewModel::addUnknown,
            onCycleUnknown = viewModel::cycleUnknownStatus,
            onDeleteUnknown = viewModel::deleteUnknown,
            onStudyFunction = viewModel::studyFunctionWithAi,
            onDismissFunctionStudy = viewModel::dismissFunctionStudy,
            onBuildDossier = viewModel::buildExportDossier,
            onGoToWorkbench = { viewModel.selectTab(0) },
            modifier = modifier
        )

        2 -> StudioScreen(
            uiState = uiState,
            onSelectStage = viewModel::selectStudioStage,
            onSelectStack = viewModel::selectStack,
            onSelectCodeFile = viewModel::selectCodeFile,
            onSetBreakpointWidth = viewModel::setBreakpointWidth,
            onRunStudy = viewModel::runStudyStep,
            onRunBuild = viewModel::runBuildStep,
            onRunCheck = viewModel::runCheckStep,
            onRunFullPipeline = viewModel::runFullPipeline,
            onSendChat = viewModel::sendAgentMessage,
            onGoToWorkbench = { viewModel.selectTab(0) },
            modifier = modifier
        )

        3 -> CliMcpScreen(
            cliLogs = uiState.cliLogs,
            mcpStatus = mcpStatus,
            mcpTestOutput = uiState.mcpTestOutput,
            onRunCliCommand = viewModel::runCliCommand,
            onToggleMcp = viewModel::toggleMcpServer,
            onTestMcpRpc = viewModel::testMcpRpc,
            modifier = modifier
        )

        else -> ProjectsScreen(
            workspaces = workspaces,
            settings = settings,
            onOpenWorkspace = viewModel::openSavedWorkspace,
            onDeleteWorkspace = viewModel::deleteSavedWorkspace,
            onSetDefaultMode = { mode -> viewModel.setInspectionMode(mode, reinspectIfReady = false) },
            onSetDefaultStack = viewModel::selectStack,
            onSetDarkTheme = viewModel::setDarkTheme,
            modifier = modifier
        )
    }
}
