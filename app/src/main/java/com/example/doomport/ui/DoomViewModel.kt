package com.example.doomport.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.doomport.audio.DoomAudioEngine
import com.example.doomport.game.DoomEngine
import com.example.doomport.game.GamePhase
import com.example.doomport.game.SkillLevel
import com.example.doomport.game.TicCmd
import com.example.doomport.render.BackendResolution
import com.example.doomport.render.GraphicsBackendManager
import com.example.doomport.render.GraphicsBackendPreference
import com.example.doomport.render.GraphicsCapabilities
import com.example.doomport.render.SoftwareDoomRenderer
import com.example.doomport.render.opengl.GlDoomRenderer
import com.example.doomport.save.AppSettings
import com.example.doomport.save.SaveGameManager
import com.example.doomport.save.SaveSlotInfo
import com.example.doomport.save.SettingsRepository
import com.example.doomport.save.TouchControlConfig
import com.example.doomport.wad.SyntheticIwadBuilder
import com.example.doomport.wad.WadArchive
import com.example.doomport.wad.WadCatalogEntry
import com.example.doomport.wad.WadFile
import com.example.doomport.wad.WadParser
import com.example.doomport.wad.WadType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.IntBuffer

data class HudState(
    val mapName: String = "E1M1",
    val health: Int = 100,
    val armor: Int = 0,
    val ammoCount: Int = 50,
    val weaponName: String = "Pistol",
    val kills: Int = 0,
    val totalKills: Int = 0,
    val message: String = "",
    val phase: GamePhase = GamePhase.PLAYING,
    val automapActive: Boolean = false
)

data class DoomUiState(
    val wads: List<WadCatalogEntry> = emptyList(),
    val selectedIwadId: String = "builtin_demo",
    val selectedPwadIds: Set<String> = emptySet(),
    val availableMaps: List<String> = listOf("E1M1", "E1M2", "E1M3"),
    val selectedMap: String = "E1M1",
    val selectedSkill: SkillLevel = SkillLevel.MEDIUM,
    val hasActiveGame: Boolean = false,
    val isPaused: Boolean = false,
    val saveSlots: List<SaveSlotInfo?> = List(6) { null },
    val settings: AppSettings = AppSettings(),
    val capabilities: GraphicsCapabilities? = null,
    val backendResolution: BackendResolution? = null,
    val hudState: HudState = HudState(),
    val statusBanner: String? = null
)

class DoomViewModel(application: Application) : AndroidViewModel(application) {

    private val saveManager = SaveGameManager(application)
    private val settingsRepo = SettingsRepository(application)
    val audioEngine = DoomAudioEngine(application)

    private val _uiState = MutableStateFlow(DoomUiState())
    val uiState: StateFlow<DoomUiState> = _uiState.asStateFlow()

    private val engineLock = Any()
    private var archive: WadArchive? = null
    private var engine: DoomEngine? = null
    private val swRenderer = SoftwareDoomRenderer()

    @Volatile
    private var latestTouchCmd = TicCmd()

    @Volatile
    private var keyboardCmd = TicCmd()

    private var lastFrameNs = 0L
    private var ticAccumulatorSec = 0.0

    val glRenderer = GlDoomRenderer(
        onFrameDraw = { buffer -> renderAndStepFrame(buffer) }
    )

    init {
        val caps = GraphicsBackendManager.detectCapabilities(application)
        _uiState.update {
            it.copy(
                capabilities = caps,
                backendResolution = GraphicsBackendManager.resolveBackend(it.settings.backendPreference, caps),
                saveSlots = saveManager.listSaveSlots()
            )
        }
        viewModelScope.launch {
            settingsRepo.settingsFlow.collect { s ->
                applySettingsToSystems(s)
                _uiState.update { st ->
                    val res = st.capabilities?.let { c ->
                        GraphicsBackendManager.resolveBackend(s.backendPreference, c)
                    }
                    st.copy(settings = s, backendResolution = res)
                }
            }
        }
        viewModelScope.launch {
            loadWadCatalogAndInitialize()
        }
    }

    private fun applySettingsToSystems(s: AppSettings) {
        glRenderer.preserveAspectRatio = s.preserveAspectRatio
        glRenderer.enableScanlines = s.enableScanlines
        glRenderer.crispNearestFilter = s.crispNearestFilter
        audioEngine.sfxVolume = s.sfxVolume
        audioEngine.musicVolume = s.musicVolume
        audioEngine.muted = s.muted
    }

    private suspend fun loadWadCatalogAndInitialize() = withContext(Dispatchers.IO) {
        val demoBytes = SyntheticIwadBuilder.buildDemoIwadBytes()
        val demoWad = WadParser.parse(demoBytes, "freedoom_demo.wad")
        val demoEntry = WadCatalogEntry(
            id = "builtin_demo",
            displayName = "Freedoom-Compatible Demo IWAD (Built-in)",
            isBuiltIn = true,
            wadType = WadType.IWAD,
            lumpCount = demoWad.lumps.size,
            mapNames = listOf("E1M1", "E1M2", "E1M3"),
            fileSizeBytes = demoBytes.size.toLong()
        )
        val imported = saveManager.listImportedWads()
        val allWads = listOf(demoEntry) + imported

        val loadedArchive = WadArchive(demoWad)
        synchronized(engineLock) {
            archive = loadedArchive
            audioEngine.loadSounds(loadedArchive.sounds)
        }
        _uiState.update {
            it.copy(
                wads = allWads,
                availableMaps = loadedArchive.mapNames,
                selectedMap = loadedArchive.mapNames.firstOrNull() ?: "E1M1"
            )
        }
    }

    fun importWadUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = saveManager.importWadFromUri(uri)
            result.onSuccess { entry ->
                val imported = saveManager.listImportedWads()
                val currentBuiltIn = _uiState.value.wads.firstOrNull { it.isBuiltIn }
                val updatedList = listOfNotNull(currentBuiltIn) + imported
                _uiState.update { st ->
                    val newIwad = if (entry.wadType == WadType.IWAD) entry.id else st.selectedIwadId
                    val newPwads = if (entry.wadType == WadType.PWAD) st.selectedPwadIds + entry.id else st.selectedPwadIds
                    st.copy(
                        wads = updatedList,
                        selectedIwadId = newIwad,
                        selectedPwadIds = newPwads,
                        statusBanner = "Imported ${entry.displayName} (${entry.wadType}, ${entry.lumpCount} lumps)"
                    )
                }
                rebuildWadArchive()
            }.onFailure { err ->
                _uiState.update { it.copy(statusBanner = "WAD import failed: ${err.message}") }
            }
        }
    }

    fun selectIwad(id: String) {
        _uiState.update { it.copy(selectedIwadId = id) }
        viewModelScope.launch { rebuildWadArchive() }
    }

    fun togglePwad(id: String) {
        _uiState.update { st ->
            val next = if (id in st.selectedPwadIds) st.selectedPwadIds - id else st.selectedPwadIds + id
            st.copy(selectedPwadIds = next)
        }
        viewModelScope.launch { rebuildWadArchive() }
    }

    fun deleteImportedWad(entry: WadCatalogEntry) {
        if (entry.isBuiltIn || entry.localPath == null) return
        saveManager.deleteImportedWad(entry.localPath)
        _uiState.update { st ->
            st.copy(
                wads = st.wads.filterNot { it.id == entry.id },
                selectedIwadId = if (st.selectedIwadId == entry.id) "builtin_demo" else st.selectedIwadId,
                selectedPwadIds = st.selectedPwadIds - entry.id
            )
        }
        viewModelScope.launch { rebuildWadArchive() }
    }

    private suspend fun rebuildWadArchive() = withContext(Dispatchers.IO) {
        val st = _uiState.value
        val iwadEntry = st.wads.firstOrNull { it.id == st.selectedIwadId }
        val iwadFile: WadFile = if (iwadEntry == null || iwadEntry.isBuiltIn || iwadEntry.localPath == null) {
            WadParser.parse(SyntheticIwadBuilder.buildDemoIwadBytes(), "freedoom_demo.wad")
        } else {
            WadParser.parse(File(iwadEntry.localPath).readBytes(), iwadEntry.displayName)
        }

        val pwads = st.selectedPwadIds.mapNotNull { pid ->
            val e = st.wads.firstOrNull { it.id == pid } ?: return@mapNotNull null
            e.localPath?.let { p ->
                runCatching { WadParser.parse(File(p).readBytes(), e.displayName) }.getOrNull()
            }
        }

        val newArchive = WadArchive(iwadFile, pwads)
        synchronized(engineLock) {
            archive = newArchive
            audioEngine.loadSounds(newArchive.sounds)
        }
        _uiState.update {
            it.copy(
                availableMaps = newArchive.mapNames,
                selectedMap = newArchive.mapNames.firstOrNull() ?: "E1M1"
            )
        }
    }

    fun setSkill(skill: SkillLevel) {
        _uiState.update { it.copy(selectedSkill = skill) }
    }

    fun setSelectedMap(mapName: String) {
        _uiState.update { it.copy(selectedMap = mapName) }
    }

    fun startNewGame(mapName: String = _uiState.value.selectedMap, skill: SkillLevel = _uiState.value.selectedSkill) {
        synchronized(engineLock) {
            val arc = archive ?: return
            val eng = DoomEngine(arc)
            eng.startNewGame(mapName, skill)
            engine = eng
            lastFrameNs = System.nanoTime()
            ticAccumulatorSec = 0.0
        }
        audioEngine.start()
        audioEngine.onResume()
        _uiState.update {
            it.copy(hasActiveGame = true, isPaused = false, selectedMap = mapName, selectedSkill = skill)
        }
        syncHudState()
    }

    fun advanceIntermission() {
        synchronized(engineLock) {
            engine?.advanceToNextLevel()
        }
        syncHudState()
    }

    fun restartCurrentLevel() {
        synchronized(engineLock) {
            val eng = engine ?: return
            eng.startNewGame(eng.map.mapName, eng.skill)
        }
        syncHudState()
    }

    fun pauseGame() {
        _uiState.update { it.copy(isPaused = true) }
        audioEngine.onPause()
    }

    fun resumeGame() {
        lastFrameNs = System.nanoTime()
        _uiState.update { it.copy(isPaused = false) }
        audioEngine.start()
        audioEngine.onResume()
    }

    fun toggleAutomap() {
        synchronized(engineLock) {
            val eng = engine ?: return
            eng.showAutomap = !eng.showAutomap
        }
        syncHudState()
    }

    fun updateTouchInput(cmd: TicCmd) {
        latestTouchCmd = cmd
    }

    fun updateKeyboardInput(cmd: TicCmd) {
        keyboardCmd = cmd
    }

    fun saveToSlot(slot: Int) {
        val snap = synchronized(engineLock) { engine?.captureSnapshot() } ?: return
        saveManager.saveToSlot(slot, snap)
        _uiState.update {
            it.copy(
                saveSlots = saveManager.listSaveSlots(),
                statusBanner = "Saved ${snap.mapName} to Slot ${slot + 1}"
            )
        }
    }

    fun loadFromSlot(slot: Int): Boolean {
        val snap = saveManager.loadFromSlot(slot) ?: return false
        synchronized(engineLock) {
            val arc = archive ?: return false
            val eng = engine ?: DoomEngine(arc).also { engine = it }
            eng.restoreSnapshot(snap)
            lastFrameNs = System.nanoTime()
            ticAccumulatorSec = 0.0
        }
        audioEngine.start()
        audioEngine.onResume()
        _uiState.update { it.copy(hasActiveGame = true, isPaused = false) }
        syncHudState()
        return true
    }

    fun updateBackendPreference(pref: GraphicsBackendPreference) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(backendPreference = pref) }
        }
    }

    fun updateGraphicsFlags(aspect: Boolean, scanlines: Boolean, nearest: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateSettings {
                it.copy(
                    preserveAspectRatio = aspect,
                    enableScanlines = scanlines,
                    crispNearestFilter = nearest
                )
            }
        }
    }

    fun updateAudioSettings(sfx: Float, music: Float, muted: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateSettings {
                it.copy(sfxVolume = sfx, musicVolume = music, muted = muted)
            }
        }
    }

    fun updateTouchConfig(config: TouchControlConfig) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(touchConfig = config) }
        }
    }

    fun restoreDefaultTouchConfig() {
        updateTouchConfig(TouchControlConfig())
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    fun onActivityPaused() {
        if (_uiState.value.hasActiveGame && !_uiState.value.isPaused) {
            pauseGame()
        } else {
            audioEngine.onPause()
        }
    }

    fun onActivityResumed() {
        if (_uiState.value.hasActiveGame && !_uiState.value.isPaused) {
            audioEngine.onResume()
        }
    }

    override fun onCleared() {
        audioEngine.release()
        super.onCleared()
    }

    private fun renderAndStepFrame(dst: IntBuffer) {
        val paused = _uiState.value.isPaused
        val now = System.nanoTime()
        if (lastFrameNs == 0L) lastFrameNs = now
        val dt = ((now - lastFrameNs) / 1_000_000_000.0).coerceIn(0.0, 0.1)
        lastFrameNs = now

        val combinedCmd = TicCmd(
            forwardMove = (latestTouchCmd.forwardMove + keyboardCmd.forwardMove).coerceIn(-1f, 1f),
            sideMove = (latestTouchCmd.sideMove + keyboardCmd.sideMove).coerceIn(-1f, 1f),
            turnDelta = (latestTouchCmd.turnDelta + keyboardCmd.turnDelta).coerceIn(-1.5f, 1.5f),
            fire = latestTouchCmd.fire || keyboardCmd.fire,
            use = latestTouchCmd.use || keyboardCmd.use,
            run = latestTouchCmd.run || keyboardCmd.run,
            nextWeapon = latestTouchCmd.nextWeapon || keyboardCmd.nextWeapon,
            prevWeapon = latestTouchCmd.prevWeapon || keyboardCmd.prevWeapon
        )

        var soundCues: List<String> = emptyList()
        var ticRan = false

        synchronized(engineLock) {
            val eng = engine
            if (eng != null) {
                if (!paused) {
                    ticAccumulatorSec += dt
                    val ticStep = 1.0 / 35.0
                    var substeps = 0
                    while (ticAccumulatorSec >= ticStep && substeps < 4) {
                        eng.tick(combinedCmd)
                        ticAccumulatorSec -= ticStep
                        substeps++
                        ticRan = true
                    }
                    soundCues = eng.drainSounds()
                }
                swRenderer.render(eng)
            }
        }

        for (s in soundCues) audioEngine.playSfx(s)
        GlDoomRenderer.argbToRgbaArray(swRenderer.framebuffer, dst)
        if (ticRan) syncHudState()
    }

    private fun syncHudState() {
        val snapHud = synchronized(engineLock) {
            val eng = engine ?: return@synchronized null
            val ammoVal = if (eng.currentWeapon.ammoType == com.example.doomport.game.AmmoType.NONE) {
                -1
            } else {
                eng.ammo[eng.currentWeapon.ammoType] ?: 0
            }
            HudState(
                mapName = eng.map.mapName,
                health = eng.health,
                armor = eng.armor,
                ammoCount = ammoVal,
                weaponName = eng.currentWeapon.displayName,
                kills = eng.kills,
                totalKills = eng.totalKills,
                message = if (eng.hudMessageTics > 0) eng.hudMessage else "",
                phase = eng.phase,
                automapActive = eng.showAutomap
            )
        } ?: return

        _uiState.update { it.copy(hudState = snapHud) }
    }
}
