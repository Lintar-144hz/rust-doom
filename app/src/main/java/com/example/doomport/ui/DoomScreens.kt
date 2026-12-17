package com.example.doomport.ui

import android.opengl.GLSurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.doomport.R
import com.example.doomport.game.GamePhase
import com.example.doomport.game.SkillLevel
import com.example.doomport.input.TouchControlsOverlay
import com.example.doomport.render.GraphicsBackendPreference
import com.example.doomport.ui.theme.DoomColors
import com.example.doomport.ui.theme.JetBrainsMonoFamily
import com.example.doomport.wad.WadType
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

@Composable
fun MainMenuScreen(
    uiState: DoomUiState,
    onNewGame: () -> Unit,
    onResumeGame: () -> Unit,
    onLoadGame: () -> Unit,
    onWadManager: () -> Unit,
    onGraphicsSettings: () -> Unit,
    onAudioSettings: () -> Unit,
    onControlsCustomize: () -> Unit,
    onAbout: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize().background(DoomColors.Obsidian)) {
        Image(
            painter = painterResource(id = R.drawable.doom_hero_banner_1797513925818),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().alpha(0.36f)
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            DoomColors.Obsidian.copy(alpha = 0.94f),
                            DoomColors.Obsidian.copy(alpha = 0.65f),
                            DoomColors.Obsidian.copy(alpha = 0.85f)
                        )
                    )
                )
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            // Left Branding & Status Column
            Column(
                modifier = Modifier.weight(0.46f).fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "DOOM PORT",
                        style = MaterialTheme.typography.displaySmall,
                        color = DoomColors.CrimsonGlow
                    )
                    Text(
                        text = "NATIVE ANDROID ENGINE & WAD RUNNER",
                        style = MaterialTheme.typography.labelMedium,
                        color = DoomColors.AmberGold
                    )
                    Spacer(Modifier.height(14.dp))
                    Card(
                        colors = CardDefaults.cardColors(containerColor = DoomColors.SteelSurface.copy(alpha = 0.9f)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val activeIwad = uiState.wads.firstOrNull { it.id == uiState.selectedIwadId }
                            Text(
                                text = "ACTIVE IWAD: ${activeIwad?.displayName ?: "Demo"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = DoomColors.CrispWhite
                            )
                            Text(
                                text = "MAPS: ${uiState.availableMaps.joinToString(", ")}",
                                style = MaterialTheme.typography.labelMedium,
                                color = DoomColors.AshText
                            )
                            Text(
                                text = "BACKEND: ${uiState.backendResolution?.statusMessage ?: "OpenGL ES 3.0"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = DoomColors.ToxicGreen
                            )
                        }
                    }
                }

                uiState.statusBanner?.let { msg ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF3A1212)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = DoomColors.CrispWhite,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Text(
                    text = "GPLv2 Engine Reimplementation • Bring Your Own WAD / Freedoom",
                    style = MaterialTheme.typography.labelMedium,
                    color = DoomColors.AshText
                )
            }

            // Right Action Menu Column
            LazyColumn(
                modifier = Modifier.weight(0.54f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                if (uiState.hasActiveGame) {
                    item {
                        MenuActionButton(
                            label = stringResource(R.string.btn_continue),
                            icon = Icons.Default.PlayArrow,
                            primary = true,
                            testTag = "menu_resume_button",
                            onClick = onResumeGame
                        )
                    }
                }
                item {
                    MenuActionButton(
                        label = stringResource(R.string.btn_new_game),
                        icon = Icons.Default.PlayArrow,
                        primary = !uiState.hasActiveGame,
                        testTag = "menu_new_game_button",
                        onClick = onNewGame
                    )
                }
                item {
                    MenuActionButton(
                        label = stringResource(R.string.btn_load_game),
                        icon = Icons.Default.Save,
                        testTag = "menu_load_game_button",
                        onClick = onLoadGame
                    )
                }
                item {
                    MenuActionButton(
                        label = stringResource(R.string.btn_select_wad),
                        icon = Icons.Default.FolderOpen,
                        testTag = "menu_wad_manager_button",
                        onClick = onWadManager
                    )
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        MenuActionButton(
                            label = stringResource(R.string.btn_graphics_settings),
                            icon = Icons.Default.Settings,
                            testTag = "menu_graphics_button",
                            modifier = Modifier.weight(1f),
                            onClick = onGraphicsSettings
                        )
                        MenuActionButton(
                            label = stringResource(R.string.btn_audio_settings),
                            icon = Icons.Default.GraphicEq,
                            testTag = "menu_audio_button",
                            modifier = Modifier.weight(1f),
                            onClick = onAudioSettings
                        )
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        MenuActionButton(
                            label = stringResource(R.string.btn_touch_controls),
                            icon = Icons.Default.Gamepad,
                            testTag = "menu_controls_button",
                            modifier = Modifier.weight(1f),
                            onClick = onControlsCustomize
                        )
                        MenuActionButton(
                            label = stringResource(R.string.btn_license_about),
                            icon = Icons.Default.Info,
                            testTag = "menu_about_button",
                            modifier = Modifier.weight(1f),
                            onClick = onAbout
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuActionButton(
    label: String,
    icon: ImageVector,
    primary: Boolean = false,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    if (primary) {
        Button(
            onClick = onClick,
            colors = ButtonDefaults.buttonColors(containerColor = DoomColors.MoltenRed),
            shape = RoundedCornerShape(8.dp),
            modifier = modifier.fillMaxWidth().height(52.dp).testTag(testTag)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(label.uppercase(), style = MaterialTheme.typography.titleMedium)
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = DoomColors.SteelSurface.copy(alpha = 0.88f),
                contentColor = DoomColors.CrispWhite
            ),
            modifier = modifier.fillMaxWidth().height(48.dp).testTag(testTag)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = DoomColors.AmberGold)
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun NewGameScreen(
    uiState: DoomUiState,
    onSelectSkill: (SkillLevel) -> Unit,
    onSelectMap: (String) -> Unit,
    onLaunch: () -> Unit,
    onBack: () -> Unit
) {
    SubScreenScaffold(title = "NEW MISSION SETUP", onBack = onBack) {
        Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // Difficulty Column
            Column(modifier = Modifier.weight(1f)) {
                Text("DIFFICULTY", style = MaterialTheme.typography.titleMedium, color = DoomColors.AmberGold)
                Spacer(Modifier.height(8.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(SkillLevel.entries) { skill ->
                        val selected = uiState.selectedSkill == skill
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .background(
                                    if (selected) Color(0xFF3E1414) else DoomColors.PanelSurface,
                                    RoundedCornerShape(8.dp)
                                )
                                .border(
                                    1.dp,
                                    if (selected) DoomColors.CrimsonGlow else Color.Transparent,
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable { onSelectSkill(skill) }
                                .padding(horizontal = 12.dp)
                                .testTag("skill_${skill.name}")
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(skill.label, color = DoomColors.CrispWhite)
                        }
                    }
                }
            }

            // Map Selection Column + Start Button
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.SpaceBetween) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("EPISODE & MAP", style = MaterialTheme.typography.titleMedium, color = DoomColors.AmberGold)
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(uiState.availableMaps) { mapName ->
                            val selected = uiState.selectedMap == mapName
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .background(
                                        if (selected) Color(0xFF3E1414) else DoomColors.PanelSurface,
                                        RoundedCornerShape(8.dp)
                                    )
                                    .border(
                                        1.dp,
                                        if (selected) DoomColors.CrimsonGlow else Color.Transparent,
                                        RoundedCornerShape(8.dp)
                                    )
                                    .clickable { onSelectMap(mapName) }
                                    .padding(horizontal = 12.dp)
                                    .testTag("map_$mapName")
                            ) {
                                RadioButton(selected = selected, onClick = null)
                                Spacer(Modifier.width(8.dp))
                                Text(mapName, fontFamily = JetBrainsMonoFamily, color = DoomColors.CrispWhite)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onLaunch,
                    colors = ButtonDefaults.buttonColors(containerColor = DoomColors.MoltenRed),
                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("launch_mission_button")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("START MISSION (${uiState.selectedMap})", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
fun GameplayScreen(
    viewModel: DoomViewModel,
    uiState: DoomUiState,
    onOpenSave: () -> Unit,
    onOpenLoad: () -> Unit,
    onOpenGraphics: () -> Unit,
    onOpenAudio: () -> Unit,
    onOpenControls: () -> Unit,
    onQuitToMenu: () -> Unit
) {
    BackHandler {
        if (uiState.isPaused) viewModel.resumeGame() else viewModel.pauseGame()
    }

    var glViewRef by remember { mutableStateOf<GLSurfaceView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            glViewRef?.onPause()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                GLSurfaceView(ctx).apply {
                    setEGLContextClientVersion(3)
                    setRenderer(viewModel.glRenderer)
                    renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                    glViewRef = this
                }
            },
            update = { view ->
                glViewRef = view
            },
            modifier = Modifier.fillMaxSize()
        )

        // Top HUD Strip (respecting cutout safe area)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .background(Color(0x990D0E12), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                val hud = uiState.hudState
                Text(hud.mapName, fontFamily = JetBrainsMonoFamily, color = DoomColors.AmberGold, fontSize = 12.sp)
                Text("HP ${hud.health}%", fontFamily = JetBrainsMonoFamily, color = DoomColors.CrimsonGlow, fontSize = 12.sp)
                Text("ARM ${hud.armor}%", fontFamily = JetBrainsMonoFamily, color = DoomColors.ToxicGreen, fontSize = 12.sp)
                val ammoStr = if (hud.ammoCount < 0) "∞" else hud.ammoCount.toString()
                Text("${hud.weaponName.uppercase()} [$ammoStr]", fontFamily = JetBrainsMonoFamily, color = DoomColors.CrispWhite, fontSize = 12.sp)
                Text("KILLS ${hud.kills}/${hud.totalKills}", fontFamily = JetBrainsMonoFamily, color = DoomColors.AshText, fontSize = 12.sp)
            }

            if (uiState.hudState.message.isNotEmpty()) {
                Text(
                    text = uiState.hudState.message,
                    fontFamily = JetBrainsMonoFamily,
                    color = DoomColors.AmberGold,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .background(Color(0xAA101014), RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            IconButton(
                onClick = { viewModel.pauseGame() },
                modifier = Modifier
                    .background(Color(0x99181A22), RoundedCornerShape(8.dp))
                    .testTag("pause_game_button")
            ) {
                Icon(Icons.Default.Pause, contentDescription = "Pause game", tint = DoomColors.CrispWhite)
            }
        }

        // Multitouch Landscape Controls
        if (!uiState.isPaused && uiState.hudState.phase == GamePhase.PLAYING) {
            TouchControlsOverlay(
                config = uiState.settings.touchConfig,
                customizing = false,
                onTicInput = { viewModel.updateTouchInput(it) },
                onToggleAutomap = { viewModel.toggleAutomap() }
            )
        }

        // Level Intermission Overlay
        if (uiState.hudState.phase == GamePhase.INTERMISSION && !uiState.isPaused) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize().background(Color(0xCC0C0C0F))
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DoomColors.SteelSurface),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Text("${uiState.hudState.mapName} CLEARED!", style = MaterialTheme.typography.headlineMedium, color = DoomColors.AmberGold)
                        Text(
                            "KILLS: ${uiState.hudState.kills} / ${uiState.hudState.totalKills}",
                            fontFamily = JetBrainsMonoFamily,
                            color = DoomColors.CrispWhite
                        )
                        Button(
                            onClick = { viewModel.advanceIntermission() },
                            colors = ButtonDefaults.buttonColors(containerColor = DoomColors.MoltenRed),
                            modifier = Modifier.height(48.dp).testTag("next_level_button")
                        ) {
                            Text("NEXT LEVEL")
                        }
                    }
                }
            }
        }

        // Player Death Overlay
        if (uiState.hudState.phase == GamePhase.PLAYER_DEAD && !uiState.isPaused) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize().background(Color(0xAA2A0505))
            ) {
                Card(colors = CardDefaults.cardColors(containerColor = DoomColors.SteelSurface)) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Text("YOU DIED", style = MaterialTheme.typography.headlineMedium, color = DoomColors.CrimsonGlow)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(
                                onClick = { viewModel.restartCurrentLevel() },
                                colors = ButtonDefaults.buttonColors(containerColor = DoomColors.MoltenRed),
                                modifier = Modifier.height(48.dp).testTag("restart_level_button")
                            ) {
                                Text("RESTART LEVEL")
                            }
                            OutlinedButton(
                                onClick = onQuitToMenu,
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("MAIN MENU")
                            }
                        }
                    }
                }
            }
        }

        // Pause Menu Overlay
        if (uiState.isPaused) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize().background(Color(0xCC0A0A0D)).windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DoomColors.SteelSurface),
                    modifier = Modifier.fillMaxWidth(0.55f)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(stringResource(R.string.title_pause), style = MaterialTheme.typography.headlineMedium, color = DoomColors.CrimsonGlow)
                        Button(
                            onClick = { viewModel.resumeGame() },
                            colors = ButtonDefaults.buttonColors(containerColor = DoomColors.MoltenRed),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pause_resume_button")
                        ) {
                            Text(stringResource(R.string.btn_resume))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = onOpenSave, modifier = Modifier.weight(1f).height(48.dp).testTag("pause_save_button")) {
                                Text("Save Game")
                            }
                            OutlinedButton(onClick = onOpenLoad, modifier = Modifier.weight(1f).height(48.dp).testTag("pause_load_button")) {
                                Text("Load Game")
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = onOpenGraphics, modifier = Modifier.weight(1f).height(48.dp)) {
                                Text("Graphics")
                            }
                            OutlinedButton(onClick = onOpenAudio, modifier = Modifier.weight(1f).height(48.dp)) {
                                Text("Audio")
                            }
                            OutlinedButton(onClick = onOpenControls, modifier = Modifier.weight(1f).height(48.dp)) {
                                Text("Controls")
                            }
                        }
                        OutlinedButton(
                            onClick = onQuitToMenu,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pause_quit_button")
                        ) {
                            Text(stringResource(R.string.btn_quit_menu))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WadManagerScreen(
    uiState: DoomUiState,
    onImportWadClick: () -> Unit,
    onSelectIwad: (String) -> Unit,
    onTogglePwad: (String) -> Unit,
    onDeleteWad: (com.example.doomport.wad.WadCatalogEntry) -> Unit,
    onBack: () -> Unit
) {
    SubScreenScaffold(
        title = "WAD & GAME DATA MANAGER",
        onBack = onBack,
        trailingAction = {
            Button(
                onClick = onImportWadClick,
                colors = ButtonDefaults.buttonColors(containerColor = DoomColors.MoltenRed),
                modifier = Modifier.height(48.dp).testTag("import_wad_button")
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Import .WAD")
            }
        }
    ) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(uiState.wads, key = { it.id }) { wad ->
                val isSelectedIwad = wad.id == uiState.selectedIwadId
                val isSelectedPwad = wad.id in uiState.selectedPwadIds
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelectedIwad || isSelectedPwad) Color(0xFF2B1718) else DoomColors.PanelSurface
                    )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(wad.displayName, style = MaterialTheme.typography.titleMedium, color = DoomColors.CrispWhite)
                            Text(
                                "${wad.wadType} • ${wad.lumpCount} lumps • Maps: ${wad.mapNames.joinToString(", ").ifEmpty { "Resource PWAD" }}",
                                style = MaterialTheme.typography.labelMedium,
                                color = DoomColors.AshText
                            )
                        }
                        if (wad.wadType == WadType.IWAD) {
                            Button(
                                onClick = { onSelectIwad(wad.id) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isSelectedIwad) DoomColors.ToxicGreen else DoomColors.SteelSurface
                                ),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text(if (isSelectedIwad) "ACTIVE IWAD" else "USE IWAD")
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = isSelectedPwad, onCheckedChange = { onTogglePwad(wad.id) })
                                Text("Load PWAD", color = DoomColors.CrispWhite)
                            }
                        }
                        if (!wad.isBuiltIn) {
                            IconButton(onClick = { onDeleteWad(wad) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete WAD", tint = DoomColors.CrimsonGlow)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GraphicsSettingsScreen(
    uiState: DoomUiState,
    onSelectBackend: (GraphicsBackendPreference) -> Unit,
    onUpdateFlags: (Boolean, Boolean, Boolean) -> Unit,
    onBack: () -> Unit
) {
    SubScreenScaffold(title = "GRAPHICS & RENDER BACKEND", onBack = onBack) {
        val s = uiState.settings
        val caps = uiState.capabilities
        val res = uiState.backendResolution

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = DoomColors.PanelSurface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("HARDWARE CAPABILITY & ACTIVE BACKEND", style = MaterialTheme.typography.titleMedium, color = DoomColors.AmberGold)
                        Text("OpenGL ES: ${caps?.openGlVersionString ?: "Unknown"}", style = MaterialTheme.typography.labelMedium, color = DoomColors.ToxicGreen)
                        Text("Vulkan Hardware: ${if (caps?.vulkanHardwareSupported == true) "Detected" else "Not Detected"}", style = MaterialTheme.typography.labelMedium, color = DoomColors.CrispWhite)
                        Text("Vulkan Status: ${caps?.vulkanStatusReason ?: "Checking..."}", style = MaterialTheme.typography.bodyMedium, color = DoomColors.AshText)
                        Text("Resolved Runtime: ${res?.statusMessage ?: "OpenGL ES 3.0"}", style = MaterialTheme.typography.labelMedium, color = DoomColors.AmberGold)
                    }
                }
            }

            items(GraphicsBackendPreference.entries) { pref ->
                val selected = s.backendPreference == pref
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .background(if (selected) Color(0xFF3E1414) else DoomColors.PanelSurface, RoundedCornerShape(8.dp))
                        .clickable { onSelectBackend(pref) }
                        .padding(horizontal = 12.dp)
                        .testTag("backend_${pref.name}")
                ) {
                    RadioButton(selected = selected, onClick = null)
                    Spacer(Modifier.width(8.dp))
                    Text(pref.label, color = DoomColors.CrispWhite)
                }
            }

            item {
                SettingToggleRow(
                    title = "Preserve Original 4:3 Aspect Ratio",
                    checked = s.preserveAspectRatio,
                    onCheckedChange = { onUpdateFlags(it, s.enableScanlines, s.crispNearestFilter) }
                )
            }
            item {
                SettingToggleRow(
                    title = "CRT Scanline Shader",
                    checked = s.enableScanlines,
                    onCheckedChange = { onUpdateFlags(s.preserveAspectRatio, it, s.crispNearestFilter) }
                )
            }
            item {
                SettingToggleRow(
                    title = "Crisp Pixel (Nearest-Neighbor) Scaling",
                    checked = s.crispNearestFilter,
                    onCheckedChange = { onUpdateFlags(s.preserveAspectRatio, s.enableScanlines, it) }
                )
            }
        }
    }
}

@Composable
fun AudioSettingsScreen(
    uiState: DoomUiState,
    onUpdateAudio: (Float, Float, Boolean) -> Unit,
    onBack: () -> Unit
) {
    val s = uiState.settings
    SubScreenScaffold(title = "AUDIO & MIXER SETTINGS", onBack = onBack) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SettingToggleRow(
                title = "Mute All Audio",
                checked = s.muted,
                onCheckedChange = { onUpdateAudio(s.sfxVolume, s.musicVolume, it) }
            )
            Card(colors = CardDefaults.cardColors(containerColor = DoomColors.PanelSurface)) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("SFX Volume: ${(s.sfxVolume * 100).roundToInt()}%", color = DoomColors.CrispWhite)
                    Slider(
                        value = s.sfxVolume,
                        onValueChange = { onUpdateAudio(it, s.musicVolume, s.muted) }
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Music Volume: ${(s.musicVolume * 100).roundToInt()}%", color = DoomColors.CrispWhite)
                    Slider(
                        value = s.musicVolume,
                        onValueChange = { onUpdateAudio(s.sfxVolume, it, s.muted) }
                    )
                }
            }
        }
    }
}

@Composable
fun TouchControlsEditorScreen(
    uiState: DoomUiState,
    onUpdateConfig: (com.example.doomport.save.TouchControlConfig) -> Unit,
    onRestoreDefaults: () -> Unit,
    onBack: () -> Unit
) {
    val cfg = uiState.settings.touchConfig
    var showSliders by remember { mutableStateOf(true) }

    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0E1016))) {
        TouchControlsOverlay(
            config = cfg,
            customizing = true,
            onUpdateConfig = onUpdateConfig
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("controls_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = DoomColors.CrispWhite)
                }
                Text("DRAG CONTROLS TO REPOSITION", style = MaterialTheme.typography.titleMedium, color = DoomColors.AmberGold)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showSliders = !showSliders }, modifier = Modifier.height(48.dp)) {
                    Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (showSliders) "Hide Panel" else "Tuning")
                }
                Button(
                    onClick = onRestoreDefaults,
                    colors = ButtonDefaults.buttonColors(containerColor = DoomColors.MoltenRed),
                    modifier = Modifier.height(48.dp).testTag("restore_defaults_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Defaults")
                }
            }
        }

        if (showSliders) {
            Card(
                colors = CardDefaults.cardColors(containerColor = DoomColors.SteelSurface.copy(alpha = 0.92f)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(top = 56.dp)
                    .fillMaxWidth(0.54f)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Button Size: ${(cfg.buttonScale * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = DoomColors.CrispWhite)
                    Slider(
                        value = cfg.buttonScale,
                        valueRange = 0.75f..1.45f,
                        onValueChange = { onUpdateConfig(cfg.copy(buttonScale = it)) }
                    )
                    Text("Opacity: ${(cfg.transparencyAlpha * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = DoomColors.CrispWhite)
                    Slider(
                        value = cfg.transparencyAlpha,
                        valueRange = 0.25f..1.0f,
                        onValueChange = { onUpdateConfig(cfg.copy(transparencyAlpha = it)) }
                    )
                    Text("Joystick Sensitivity: ${String.format("%.2f", cfg.joystickSensitivity)}x", style = MaterialTheme.typography.labelMedium, color = DoomColors.CrispWhite)
                    Slider(
                        value = cfg.joystickSensitivity,
                        valueRange = 0.6f..2.0f,
                        onValueChange = { onUpdateConfig(cfg.copy(joystickSensitivity = it)) }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        cfg.buttons.forEach { b ->
                            OutlinedButton(
                                onClick = {
                                    val next = cfg.buttons.map { if (it.id == b.id) it.copy(enabled = !it.enabled) else it }
                                    onUpdateConfig(cfg.copy(buttons = next))
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Text(b.label, fontSize = 10.sp, color = if (b.enabled) DoomColors.ToxicGreen else DoomColors.AshText)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SaveLoadScreen(
    isSaveMode: Boolean,
    uiState: DoomUiState,
    onSlotClick: (Int) -> Unit,
    onBack: () -> Unit
) {
    SubScreenScaffold(title = if (isSaveMode) "SAVE GAME SLOTS" else "LOAD GAME SLOTS", onBack = onBack) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(6) { slot ->
                val info = uiState.saveSlots.getOrNull(slot)
                Card(
                    colors = CardDefaults.cardColors(containerColor = DoomColors.PanelSurface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSlotClick(slot) }
                        .testTag("save_slot_$slot")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth().padding(14.dp)
                    ) {
                        Column {
                            Text("SLOT ${slot + 1}", style = MaterialTheme.typography.titleMedium, color = DoomColors.AmberGold)
                            if (info != null) {
                                val dateStr = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(info.timestampMs))
                                Text(
                                    "${info.mapName} • ${info.skill.label} • HP ${info.health}% • $dateStr",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DoomColors.CrispWhite
                                )
                            } else {
                                Text("Empty Slot", style = MaterialTheme.typography.bodyMedium, color = DoomColors.AshText)
                            }
                        }
                        Text(
                            text = if (isSaveMode) "SAVE" else if (info != null) "LOAD" else "---",
                            fontFamily = JetBrainsMonoFamily,
                            color = if (isSaveMode || info != null) DoomColors.CrimsonGlow else DoomColors.AshText
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AboutLicenseScreen(onBack: () -> Unit) {
    SubScreenScaffold(title = "GPLv2 LICENSE & ENGINE INFO", onBack = onBack) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = DoomColors.PanelSurface)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("GNU GENERAL PUBLIC LICENSE v2.0", style = MaterialTheme.typography.titleMedium, color = DoomColors.AmberGold)
                        Text(stringResource(R.string.gpl_notice), style = MaterialTheme.typography.bodyMedium, color = DoomColors.CrispWhite)
                        Text(
                            "Engine Architecture: Pure Kotlin + OpenGL ES 3.0 Android runtime (zero C/C++ DOOM source code bundled in APK), accompanied by a modular Rust engine crate and ARM64 GitHub Actions build workflow.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = DoomColors.AshText
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .background(DoomColors.PanelSurface, RoundedCornerShape(8.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp)
    ) {
        Text(title, color = DoomColors.CrispWhite, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SubScreenScaffold(
    title: String,
    onBack: () -> Unit,
    trailingAction: @Composable (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DoomColors.Obsidian)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("subscreen_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = DoomColors.CrispWhite)
                }
                Spacer(Modifier.width(6.dp))
                Text(title, style = MaterialTheme.typography.headlineMedium, color = DoomColors.CrimsonGlow)
            }
            trailingAction?.invoke()
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            content()
        }
    }
}
