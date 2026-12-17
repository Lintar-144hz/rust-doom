package com.example.doomport

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.doomport.game.TicCmd
import com.example.doomport.ui.AboutLicenseScreen
import com.example.doomport.ui.DoomViewModel
import com.example.doomport.ui.GameplayScreen
import com.example.doomport.ui.GraphicsSettingsScreen
import com.example.doomport.ui.MainMenuScreen
import com.example.doomport.ui.NewGameScreen
import com.example.doomport.ui.SaveLoadScreen
import com.example.doomport.ui.TouchControlsEditorScreen
import com.example.doomport.ui.WadManagerScreen
import com.example.doomport.ui.AudioSettingsScreen
import com.example.doomport.ui.theme.DoomTheme
import kotlinx.serialization.Serializable

sealed interface DoomRoute {
    @Serializable data object MainMenu : DoomRoute
    @Serializable data object NewGame : DoomRoute
    @Serializable data object Gameplay : DoomRoute
    @Serializable data object WadManager : DoomRoute
    @Serializable data object GraphicsSettings : DoomRoute
    @Serializable data object AudioSettings : DoomRoute
    @Serializable data object ControlsEditor : DoomRoute
    @Serializable data object SaveGame : DoomRoute
    @Serializable data object LoadGame : DoomRoute
    @Serializable data object About : DoomRoute
}

class MainActivity : ComponentActivity() {

    private val viewModel: DoomViewModel by viewModels()
    private val pressedKeys = HashSet<Int>()

    private val wadPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importWadUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureImmersiveFullscreen()

        setContent {
            DoomTheme {
                val navController = rememberNavController()
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                NavHost(
                    navController = navController,
                    startDestination = DoomRoute.MainMenu
                ) {
                    composable<DoomRoute.MainMenu> {
                        MainMenuScreen(
                            uiState = uiState,
                            onNewGame = { navController.navigate(DoomRoute.NewGame) },
                            onResumeGame = {
                                viewModel.resumeGame()
                                navController.navigate(DoomRoute.Gameplay)
                            },
                            onLoadGame = { navController.navigate(DoomRoute.LoadGame) },
                            onWadManager = { navController.navigate(DoomRoute.WadManager) },
                            onGraphicsSettings = { navController.navigate(DoomRoute.GraphicsSettings) },
                            onAudioSettings = { navController.navigate(DoomRoute.AudioSettings) },
                            onControlsCustomize = { navController.navigate(DoomRoute.ControlsEditor) },
                            onAbout = { navController.navigate(DoomRoute.About) }
                        )
                    }

                    composable<DoomRoute.NewGame> {
                        NewGameScreen(
                            uiState = uiState,
                            onSelectSkill = { viewModel.setSkill(it) },
                            onSelectMap = { viewModel.setSelectedMap(it) },
                            onLaunch = {
                                viewModel.startNewGame()
                                navController.navigate(DoomRoute.Gameplay) {
                                    popUpTo<DoomRoute.MainMenu>()
                                }
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<DoomRoute.Gameplay> {
                        GameplayScreen(
                            viewModel = viewModel,
                            uiState = uiState,
                            onOpenSave = { navController.navigate(DoomRoute.SaveGame) },
                            onOpenLoad = { navController.navigate(DoomRoute.LoadGame) },
                            onOpenGraphics = { navController.navigate(DoomRoute.GraphicsSettings) },
                            onOpenAudio = { navController.navigate(DoomRoute.AudioSettings) },
                            onOpenControls = { navController.navigate(DoomRoute.ControlsEditor) },
                            onQuitToMenu = {
                                viewModel.pauseGame()
                                navController.popBackStack<DoomRoute.MainMenu>(inclusive = false)
                            }
                        )
                    }

                    composable<DoomRoute.WadManager> {
                        WadManagerScreen(
                            uiState = uiState,
                            onImportWadClick = { wadPickerLauncher.launch(arrayOf("*/*")) },
                            onSelectIwad = { viewModel.selectIwad(it) },
                            onTogglePwad = { viewModel.togglePwad(it) },
                            onDeleteWad = { viewModel.deleteImportedWad(it) },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<DoomRoute.GraphicsSettings> {
                        GraphicsSettingsScreen(
                            uiState = uiState,
                            onSelectBackend = { viewModel.updateBackendPreference(it) },
                            onUpdateFlags = { a, s, n -> viewModel.updateGraphicsFlags(a, s, n) },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<DoomRoute.AudioSettings> {
                        AudioSettingsScreen(
                            uiState = uiState,
                            onUpdateAudio = { s, m, mu -> viewModel.updateAudioSettings(s, m, mu) },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<DoomRoute.ControlsEditor> {
                        TouchControlsEditorScreen(
                            uiState = uiState,
                            onUpdateConfig = { viewModel.updateTouchConfig(it) },
                            onRestoreDefaults = { viewModel.restoreDefaultTouchConfig() },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<DoomRoute.SaveGame> {
                        SaveLoadScreen(
                            isSaveMode = true,
                            uiState = uiState,
                            onSlotClick = { slot ->
                                viewModel.saveToSlot(slot)
                                navController.popBackStack()
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<DoomRoute.LoadGame> {
                        SaveLoadScreen(
                            isSaveMode = false,
                            uiState = uiState,
                            onSlotClick = { slot ->
                                if (viewModel.loadFromSlot(slot)) {
                                    navController.navigate(DoomRoute.Gameplay) {
                                        popUpTo<DoomRoute.MainMenu>()
                                    }
                                }
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<DoomRoute.About> {
                        AboutLicenseScreen(onBack = { navController.popBackStack() })
                    }
                }
            }
        }
    }

    override fun onPause() {
        viewModel.onActivityPaused()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        configureImmersiveFullscreen()
        viewModel.onActivityResumed()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_TAB) {
            viewModel.toggleAutomap()
            return true
        }
        pressedKeys.add(keyCode)
        syncKeyboardTic()
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        pressedKeys.remove(keyCode)
        syncKeyboardTic()
        return super.onKeyUp(keyCode, event)
    }

    private fun syncKeyboardTic() {
        val fwd = (if (KeyEvent.KEYCODE_W in pressedKeys || KeyEvent.KEYCODE_DPAD_UP in pressedKeys) 1f else 0f) -
            (if (KeyEvent.KEYCODE_S in pressedKeys || KeyEvent.KEYCODE_DPAD_DOWN in pressedKeys) 1f else 0f)
        val turn = (if (KeyEvent.KEYCODE_D in pressedKeys || KeyEvent.KEYCODE_DPAD_RIGHT in pressedKeys) 1f else 0f) -
            (if (KeyEvent.KEYCODE_A in pressedKeys || KeyEvent.KEYCODE_DPAD_LEFT in pressedKeys) 1f else 0f)
        viewModel.updateKeyboardInput(
            TicCmd(
                forwardMove = fwd,
                turnDelta = turn,
                fire = KeyEvent.KEYCODE_SPACE in pressedKeys || KeyEvent.KEYCODE_CTRL_LEFT in pressedKeys,
                use = KeyEvent.KEYCODE_E in pressedKeys,
                run = KeyEvent.KEYCODE_SHIFT_LEFT in pressedKeys
            )
        )
    }

    private fun configureImmersiveFullscreen() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}
