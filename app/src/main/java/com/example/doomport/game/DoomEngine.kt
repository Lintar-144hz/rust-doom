package com.example.doomport.game

import com.example.doomport.ai.EnemyAiSystem
import com.example.doomport.ai.Mobj
import com.example.doomport.ai.MobjKind
import com.example.doomport.engine.AngleTables
import com.example.doomport.engine.DoomRng
import com.example.doomport.engine.FixedMath
import com.example.doomport.physics.CollisionSystem
import com.example.doomport.wad.WadArchive
import com.example.doomport.world.LevelMap
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

enum class SkillLevel(val label: String, val flagBit: Int) {
    BABY("I'm Too Young to Die", 1),
    EASY("Hey, Not Too Rough", 2),
    MEDIUM("Hurt Me Plenty", 2),
    HARD("Ultra-Violence", 4),
    NIGHTMARE("Nightmare!", 4)
}

enum class WeaponType(
    val displayName: String,
    val ammoType: AmmoType,
    val ammoPerShot: Int,
    val fireTics: Int,
    val spriteIdle: String,
    val spriteFlash: String
) {
    FIST("Fist", AmmoType.NONE, 0, 12, "PUNGA0", "PUNGB0"),
    PISTOL("Pistol", AmmoType.CLIP, 1, 14, "PISGA0", "PISFA0"),
    SHOTGUN("Shotgun", AmmoType.SHELL, 1, 28, "SHTGA0", "SHTFA0"),
    CHAINGUN("Chaingun", AmmoType.CLIP, 1, 5, "CHGGA0", "CHGFA0"),
    ROCKET_LAUNCHER("Rocket Launcher", AmmoType.MISSILE, 1, 24, "MISGA0", "MISFA0"),
    PLASMA_RIFLE("Plasma Rifle", AmmoType.CELL, 1, 6, "PLSGA0", "PLSFA0"),
    BFG9000("BFG 9000", AmmoType.CELL, 40, 40, "BFGGA0", "BFGGA0"),
    CHAINSAW("Chainsaw", AmmoType.NONE, 0, 5, "SAWGA0", "SAWGA0"),
    SUPER_SHOTGUN("Super Shotgun", AmmoType.SHELL, 2, 36, "SHTGA0", "SHTFA0")
}

enum class AmmoType {
    CLIP, SHELL, MISSILE, CELL, NONE
}

enum class CardColor {
    BLUE, YELLOW, RED
}

@Serializable
data class TicCmd(
    val forwardMove: Float = 0f, // -1f..1f
    val sideMove: Float = 0f,    // -1f..1f
    val turnDelta: Float = 0f,   // radians/sec scale -1f..1f
    val fire: Boolean = false,
    val use: Boolean = false,
    val run: Boolean = false,
    val nextWeapon: Boolean = false,
    val prevWeapon: Boolean = false
)

enum class GamePhase {
    PLAYING,
    INTERMISSION,
    PLAYER_DEAD
}

@Serializable
data class GameSnapshot(
    val mapName: String,
    val skill: SkillLevel,
    val ticCount: Int,
    val playerX: Int,
    val playerY: Int,
    val playerZ: Int,
    val playerAngleBam: Long,
    val health: Int,
    val armor: Int,
    val armorType: Int,
    val currentWeapon: WeaponType,
    val ownedWeapons: List<WeaponType>,
    val clips: Int,
    val shells: Int,
    val missiles: Int,
    val cells: Int,
    val keys: List<CardColor>,
    val kills: Int,
    val items: Int,
    val secrets: Int,
    val sectorCeilings: List<Int>,
    val sectorFloors: List<Int>,
    val mobjStates: List<MobjSnapshot>
)

@Serializable
data class MobjSnapshot(
    val id: Int,
    val x: Int,
    val y: Int,
    val z: Int,
    val health: Int,
    val alive: Boolean
)

/**
 * Core 35 Hz DOOM simulation engine: player movement, weapons, pickups, doors, monsters, demo capture.
 */
class DoomEngine(
    val archive: WadArchive
) {
    val rng = DoomRng()
    lateinit var map: LevelMap
        private set
    lateinit var player: Mobj
        private set
    val mobjs = mutableListOf<Mobj>()

    var skill: SkillLevel = SkillLevel.MEDIUM
        private set
    var phase: GamePhase = GamePhase.PLAYING
        private set
    var ticCount: Int = 0
        private set

    // Player HUD & combat stats
    var health: Int = 100
    var armor: Int = 0
    var armorType: Int = 0 // 0=none, 1=green (1/3), 2=blue (1/2)
    var currentWeapon: WeaponType = WeaponType.PISTOL
    val ownedWeapons = linkedSetOf(WeaponType.FIST, WeaponType.PISTOL)
    val ammo = mutableMapOf(
        AmmoType.CLIP to 50,
        AmmoType.SHELL to 0,
        AmmoType.MISSILE to 0,
        AmmoType.CELL to 0
    )
    val maxAmmo = mapOf(
        AmmoType.CLIP to 200,
        AmmoType.SHELL to 50,
        AmmoType.MISSILE to 50,
        AmmoType.CELL to 300
    )
    val keys = linkedSetOf<CardColor>()

    var viewZOffset: Int = 41 * FixedMath.FRACUNIT
    var bobPhase: Double = 0.0
    var bobAmplitude: Double = 0.0
    var weaponCooldownTics: Int = 0
    var muzzleFlashTics: Int = 0
    var damageFlashCount: Int = 0
    var bonusFlashCount: Int = 0
    var playerAlerted: Boolean = false
    var hudMessage: String = ""
    var hudMessageTics: Int = 0
    var showAutomap: Boolean = false

    // Level stats
    var totalKills: Int = 0
    var kills: Int = 0
    var totalItems: Int = 0
    var items: Int = 0
    var totalSecrets: Int = 0
    var secrets: Int = 0

    // Demo recording / playback
    var recordingDemo = false
    val recordedTics = mutableListOf<TicCmd>()
    private var playbackTics: List<TicCmd>? = null
    private var playbackIdx = 0

    // Pending audio cues consumed by audio thread
    private val soundQueue = ArrayDeque<String>()

    private var prevUsePressed = false
    private var prevNextWeapon = false
    private var prevPrevWeapon = false
    private var nextMobjId = 100

    fun drainSounds(): List<String> {
        if (soundQueue.isEmpty()) return emptyList()
        val list = ArrayList<String>(soundQueue.size)
        while (soundQueue.isNotEmpty()) list.add(soundQueue.removeFirst())
        return list
    }

    private fun queueSound(lumpName: String) {
        if (soundQueue.size < 16) soundQueue.addLast(lumpName)
    }

    fun startNewGame(mapName: String, chosenSkill: SkillLevel) {
        skill = chosenSkill
        rng.clearRandom()
        health = 100
        armor = 0
        armorType = 0
        ownedWeapons.clear()
        ownedWeapons.add(WeaponType.FIST)
        ownedWeapons.add(WeaponType.PISTOL)
        currentWeapon = WeaponType.PISTOL
        ammo[AmmoType.CLIP] = 50
        ammo[AmmoType.SHELL] = 0
        ammo[AmmoType.MISSILE] = 0
        ammo[AmmoType.CELL] = 0
        keys.clear()
        loadLevel(mapName)
    }

    fun loadLevel(mapName: String) {
        map = LevelMap.loadFromWad(archive, mapName)
        mobjs.clear()
        ticCount = 0
        phase = GamePhase.PLAYING
        playerAlerted = false
        damageFlashCount = 0
        bonusFlashCount = 0
        weaponCooldownTics = 0
        muzzleFlashTics = 0
        totalKills = 0
        kills = 0
        totalItems = 0
        items = 0
        totalSecrets = map.sectors.count { it.special == 9 }
        secrets = 0
        keys.clear()
        nextMobjId = 100

        val startThing = map.things.firstOrNull { it.type == 1 }
            ?: com.example.doomport.world.MapThing(FixedMath.fromInt(192), FixedMath.fromInt(128), 90, 1, 7)
        val startSec = map.sectorAt(startThing.x, startThing.y)
        val startAngle = AngleTables.radiansToBam(startThing.angleDeg * PI / 180.0)
        player = Mobj(
            id = 1,
            kind = MobjKind.PLAYER,
            x = startThing.x,
            y = startThing.y,
            z = startSec.floorHeight,
            angleBam = startAngle,
            floorZ = startSec.floorHeight,
            ceilingZ = startSec.ceilingHeight
        )
        mobjs.add(player)

        for (t in map.things) {
            if (t.type == 1 || t.type in 2..4 || t.type == 11) continue
            if ((t.options and skill.flagBit) == 0 && t.options != 0) continue
            val kind = MobjKind.fromDoomEdNum(t.type) ?: continue
            val sec = map.sectorAt(t.x, t.y)
            val ang = AngleTables.radiansToBam(t.angleDeg * PI / 180.0)
            val m = Mobj(
                id = nextMobjId++,
                kind = kind,
                x = t.x,
                y = t.y,
                z = sec.floorHeight,
                angleBam = ang,
                floorZ = sec.floorHeight,
                ceilingZ = sec.ceilingHeight,
                ambush = (t.options and 8) != 0
            )
            if (kind.countKill) totalKills++
            if (kind.countItem) totalItems++
            mobjs.add(m)
        }
        showHudMessage("ENTERING $mapName")
    }

    fun startDemoPlayback(tics: List<TicCmd>) {
        playbackTics = tics
        playbackIdx = 0
    }

    fun stopDemoPlayback() {
        playbackTics = null
        playbackIdx = 0
    }

    fun tick(rawCmd: TicCmd) {
        val cmd = playbackTics?.let { list ->
            if (playbackIdx < list.size) list[playbackIdx++] else {
                playbackTics = null
                rawCmd
            }
        } ?: rawCmd

        if (recordingDemo) {
            recordedTics.add(cmd)
        }

        ticCount++
        if (hudMessageTics > 0) hudMessageTics--
        if (damageFlashCount > 0) damageFlashCount--
        if (bonusFlashCount > 0) bonusFlashCount--
        if (muzzleFlashTics > 0) muzzleFlashTics--

        if (phase != GamePhase.PLAYING) return

        // Weapon cycling
        if (cmd.nextWeapon && !prevNextWeapon) cycleWeapon(1)
        if (cmd.prevWeapon && !prevPrevWeapon) cycleWeapon(-1)
        prevNextWeapon = cmd.nextWeapon
        prevPrevWeapon = cmd.prevWeapon

        // Player turning & movement
        val turnSpeedRad = if (cmd.run) 0.085 else 0.062
        val turnDeltaRad = -cmd.turnDelta * turnSpeedRad
        val curRad = AngleTables.bamToRadians(player.angleBam)
        player.angleBam = AngleTables.radiansToBam(curRad + turnDeltaRad)

        val moveScale = if (cmd.run) 1.55 else 1.0
        val accel = 2.6 * moveScale
        val cos = AngleTables.bamCos(player.angleBam)
        val sin = AngleTables.bamSin(player.angleBam)
        val rightCos = AngleTables.bamCos(player.angleBam - AngleTables.ANG90.toUInt())
        val rightSin = AngleTables.bamSin(player.angleBam - AngleTables.ANG90.toUInt())

        val thrustX = (cos * cmd.forwardMove + rightCos * cmd.sideMove) * accel
        val thrustY = (sin * cmd.forwardMove + rightSin * cmd.sideMove) * accel

        player.momX = FixedMath.mul(player.momX + FixedMath.fromDouble(thrustX), 0xE800)
        player.momY = FixedMath.mul(player.momY + FixedMath.fromDouble(thrustY), 0xE800)
        if (abs(player.momX) < 1024) player.momX = 0
        if (abs(player.momY) < 1024) player.momY = 0

        CollisionSystem.slideMove(map, mobjs, player, player.momX, player.momY)

        // Gravity / step smoothing
        if (player.z > player.floorZ) {
            player.momZ -= FixedMath.FRACUNIT
            player.z += player.momZ
            if (player.z <= player.floorZ) {
                player.z = player.floorZ
                player.momZ = 0
            }
        } else {
            player.z = player.floorZ
            player.momZ = 0
        }

        // View bobbing
        val speedSq = FixedMath.toDouble(player.momX) * FixedMath.toDouble(player.momX) +
            FixedMath.toDouble(player.momY) * FixedMath.toDouble(player.momY)
        bobAmplitude = (speedSq * 0.045).coerceAtMost(8.0)
        bobPhase += 0.35
        val bobOffset = sin(bobPhase) * bobAmplitude
        viewZOffset = FixedMath.fromDouble(41.0 + bobOffset)

        // Mark nearby linedefs mapped for automap & handle nukage floor damage
        val currentSec = map.sectorAt(player.x, player.y)
        if (currentSec.special == 9) {
            secrets++
            showHudMessage("A SECRET IS REVEALED!")
        } else if ((currentSec.special == 5 || currentSec.special == 7 || currentSec.special == 16) && (ticCount and 31) == 0) {
            damagePlayer(if (currentSec.special == 7) 5 else 10)
        }

        // Pickups
        checkPickups()

        // Use / Doors / Exit
        if (cmd.use && !prevUsePressed) {
            handleUseAction()
        }
        prevUsePressed = cmd.use

        // Weapon firing
        if (weaponCooldownTics > 0) weaponCooldownTics--
        if (cmd.fire && weaponCooldownTics == 0) {
            fireWeapon()
        }

        // Thinkers (doors, lights)
        map.tickThinkers(ticCount) { snd -> queueSound(snd) }

        // Monsters & Projectiles
        EnemyAiSystem.tickMonstersAndProjectiles(
            map = map,
            mobjs = mobjs,
            player = player,
            rng = rng,
            playerAlive = health > 0,
            playerAlerted = playerAlerted,
            onDamagePlayer = { dmg -> damagePlayer(dmg) },
            onSound = { snd -> queueSound(snd) },
            onSpawnProjectile = { proj -> mobjs.add(proj) },
            onExplodeBarrel = { barrel ->
                queueSound("DSBAREXP")
                EnemyAiSystem.splashDamage(
                    map = map,
                    mobjs = mobjs,
                    origin = barrel,
                    radiusUnits = 128,
                    maxDmg = 128,
                    onDamagePlayer = { d -> damagePlayer(d) },
                    onExplodeBarrel = {},
                    onSound = { s -> queueSound(s) }
                )
            }
        )

        // Recount kills
        kills = mobjs.count { it.kind.countKill && !it.alive }
    }

    private fun handleUseAction() {
        val line = CollisionSystem.findUseLine(map, player.x, player.y, player.angleBam) ?: return
        when (line.special) {
            1, 31 -> {
                if (line.backSide >= 0) {
                    val secIdx = map.sideDefs[line.backSide].sectorIndex
                    map.triggerDoor(secIdx, stayOpen = line.special == 31)
                    queueSound("DSDOROPN")
                }
            }
            26, 32 -> {
                if (CardColor.BLUE in keys && line.backSide >= 0) {
                    map.triggerDoor(map.sideDefs[line.backSide].sectorIndex, stayOpen = line.special == 32)
                    queueSound("DSDOROPN")
                } else {
                    showHudMessage("YOU NEED A BLUE KEY TO OPEN THIS DOOR")
                    queueSound("DSNOWAY")
                }
            }
            27, 34 -> {
                if (CardColor.YELLOW in keys && line.backSide >= 0) {
                    map.triggerDoor(map.sideDefs[line.backSide].sectorIndex, stayOpen = line.special == 34)
                    queueSound("DSDOROPN")
                } else {
                    showHudMessage("YOU NEED A YELLOW KEY TO OPEN THIS DOOR")
                    queueSound("DSNOWAY")
                }
            }
            28, 33 -> {
                if (CardColor.RED in keys && line.backSide >= 0) {
                    map.triggerDoor(map.sideDefs[line.backSide].sectorIndex, stayOpen = line.special == 33)
                    queueSound("DSDOROPN")
                } else {
                    showHudMessage("YOU NEED A RED KEY TO OPEN THIS DOOR")
                    queueSound("DSNOWAY")
                }
            }
            11, 51, 52 -> {
                queueSound("DSSWTCHN")
                phase = GamePhase.INTERMISSION
                showHudMessage("LEVEL COMPLETE!")
            }
            else -> {
                // Tag-based switch door fallback
                if (line.tag != 0) {
                    var opened = false
                    for (sec in map.sectors) {
                        if (sec.tag == line.tag) {
                            map.triggerDoor(sec.index, stayOpen = false)
                            opened = true
                        }
                    }
                    if (opened) queueSound("DSSWTCHN")
                }
            }
        }
    }

    private fun fireWeapon() {
        val w = currentWeapon
        if (w.ammoType != AmmoType.NONE) {
            val avail = ammo[w.ammoType] ?: 0
            if (avail < w.ammoPerShot) {
                autoSwitchWeapon()
                return
            }
            ammo[w.ammoType] = avail - w.ammoPerShot
        }

        weaponCooldownTics = w.fireTics
        muzzleFlashTics = 4
        if (w != WeaponType.FIST) playerAlerted = true

        when (w) {
            WeaponType.FIST, WeaponType.CHAINSAW -> {
                queueSound("DSPUNCH")
                val hit = CollisionSystem.lineAttack(map, mobjs, player, player.angleBam, rangeUnits = 64)
                hit.hitMobj?.let { target ->
                    val dmg = ((rng.pRandom() % 10) + 1) * 2
                    EnemyAiSystem.damageMobj(target, dmg, player, ::queueSound) {}
                }
            }
            WeaponType.PISTOL, WeaponType.CHAINGUN -> {
                queueSound("DSPISTOL")
                val spread = ((rng.pRandom() - rng.pRandom()) shl 18).toUInt()
                val hit = CollisionSystem.lineAttack(map, mobjs, player, player.angleBam + spread)
                hit.hitMobj?.let { target ->
                    val dmg = ((rng.pRandom() % 3) + 1) * 5
                    EnemyAiSystem.damageMobj(target, dmg, player, ::queueSound) {}
                }
            }
            WeaponType.SHOTGUN, WeaponType.SUPER_SHOTGUN -> {
                queueSound("DSSHOTGN")
                val pellets = if (w == WeaponType.SUPER_SHOTGUN) 20 else 7
                repeat(pellets) {
                    val spread = ((rng.pRandom() - rng.pRandom()) shl 19).toUInt()
                    val hit = CollisionSystem.lineAttack(map, mobjs, player, player.angleBam + spread)
                    hit.hitMobj?.let { target ->
                        val dmg = ((rng.pRandom() % 3) + 1) * 5
                        EnemyAiSystem.damageMobj(target, dmg, player, ::queueSound) {}
                    }
                }
            }
            WeaponType.ROCKET_LAUNCHER -> {
                queueSound("DSRLAUNC")
                spawnPlayerMissile(MobjKind.PLAYER_ROCKET)
            }
            WeaponType.PLASMA_RIFLE, WeaponType.BFG9000 -> {
                queueSound("DSFIRSHT")
                spawnPlayerMissile(MobjKind.PLAYER_PLASMA)
            }
        }
    }

    private fun spawnPlayerMissile(kind: MobjKind) {
        val cos = AngleTables.bamCos(player.angleBam)
        val sin = AngleTables.bamSin(player.angleBam)
        val proj = Mobj(
            id = nextMobjId++,
            kind = kind,
            x = player.x + FixedMath.fromDouble(cos * 24.0),
            y = player.y + FixedMath.fromDouble(sin * 24.0),
            z = player.z + 32 * FixedMath.FRACUNIT,
            angleBam = player.angleBam,
            floorZ = player.floorZ,
            ceilingZ = player.ceilingZ,
            momX = FixedMath.fromDouble(cos * kind.speedUnits),
            momY = FixedMath.fromDouble(sin * kind.speedUnits),
            owner = player
        )
        mobjs.add(proj)
    }

    private fun checkPickups() {
        val pickupDist = player.radius + FixedMath.fromInt(20)
        val iter = mobjs.iterator()
        while (iter.hasNext()) {
            val m = iter.next()
            if (!m.alive || !m.kind.isPickup) continue
            if (abs(m.x - player.x) > pickupDist || abs(m.y - player.y) > pickupDist) continue

            var picked = true
            when (m.kind) {
                MobjKind.STIMPACK -> if (health < 100) { health = (health + 10).coerceAtMost(100); showHudMessage("PICKED UP A STIMPACK") } else picked = false
                MobjKind.MEDIKIT -> if (health < 100) { health = (health + 25).coerceAtMost(100); showHudMessage("PICKED UP A MEDIKIT") } else picked = false
                MobjKind.HEALTH_BONUS -> { health = (health + 1).coerceAtMost(200); items++; showHudMessage("PICKED UP A HEALTH BONUS") }
                MobjKind.GREEN_ARMOR -> if (armor < 100) { armor = 100; armorType = 1; showHudMessage("PICKED UP THE ARMOR") } else picked = false
                MobjKind.BLUE_ARMOR -> if (armor < 200) { armor = 200; armorType = 2; showHudMessage("PICKED UP THE MEGAARMOR") } else picked = false
                MobjKind.ARMOR_BONUS -> { armor = (armor + 1).coerceAtMost(200); if (armorType == 0) armorType = 1; items++; showHudMessage("PICKED UP AN ARMOR BONUS") }
                MobjKind.AMMO_CLIP -> picked = addAmmo(AmmoType.CLIP, 10, "PICKED UP A CLIP")
                MobjKind.SHELLS -> picked = addAmmo(AmmoType.SHELL, 4, "PICKED UP 4 SHOTGUN SHELLS")
                MobjKind.ROCKET_AMMO -> picked = addAmmo(AmmoType.MISSILE, 1, "PICKED UP A ROCKET")
                MobjKind.CELL_AMMO -> picked = addAmmo(AmmoType.CELL, 20, "PICKED UP AN ENERGY CELL")
                MobjKind.BLUE_KEY -> { keys.add(CardColor.BLUE); showHudMessage("PICKED UP A BLUE KEYCARD") }
                MobjKind.YELLOW_KEY -> { keys.add(CardColor.YELLOW); showHudMessage("PICKED UP A YELLOW KEYCARD") }
                MobjKind.RED_KEY -> { keys.add(CardColor.RED); showHudMessage("PICKED UP A RED KEYCARD") }
                MobjKind.SHOTGUN_PICKUP -> {
                    ownedWeapons.add(WeaponType.SHOTGUN)
                    addAmmo(AmmoType.SHELL, 8, "YOU GOT THE SHOTGUN!")
                    currentWeapon = WeaponType.SHOTGUN
                    queueSound("DSWPNUP")
                }
                MobjKind.CHAINGUN_PICKUP -> {
                    ownedWeapons.add(WeaponType.CHAINGUN)
                    addAmmo(AmmoType.CLIP, 20, "YOU GOT THE CHAINGUN!")
                    currentWeapon = WeaponType.CHAINGUN
                    queueSound("DSWPNUP")
                }
                MobjKind.LAUNCHER_PICKUP -> {
                    ownedWeapons.add(WeaponType.ROCKET_LAUNCHER)
                    addAmmo(AmmoType.MISSILE, 2, "YOU GOT THE ROCKET LAUNCHER!")
                    currentWeapon = WeaponType.ROCKET_LAUNCHER
                    queueSound("DSWPNUP")
                }
                MobjKind.PLASMA_PICKUP -> {
                    ownedWeapons.add(WeaponType.PLASMA_RIFLE)
                    addAmmo(AmmoType.CELL, 40, "YOU GOT THE PLASMA RIFLE!")
                    currentWeapon = WeaponType.PLASMA_RIFLE
                    queueSound("DSWPNUP")
                }
                else -> picked = false
            }

            if (picked) {
                bonusFlashCount = 6
                queueSound("DSITEMUP")
                iter.remove()
            }
        }
    }

    private fun addAmmo(type: AmmoType, amount: Int, msg: String): Boolean {
        val cur = ammo[type] ?: 0
        val cap = maxAmmo[type] ?: 100
        if (cur >= cap) return false
        ammo[type] = (cur + amount).coerceAtMost(cap)
        showHudMessage(msg)
        return true
    }

    fun damagePlayer(rawDamage: Int) {
        if (phase != GamePhase.PLAYING || health <= 0) return
        var dmg = rawDamage
        if (armor > 0 && armorType > 0) {
            var saved = if (armorType == 1) dmg / 3 else dmg / 2
            if (saved > armor) saved = armor
            armor -= saved
            if (armor <= 0) armorType = 0
            dmg -= saved
        }
        health = (health - dmg).coerceAtLeast(0)
        damageFlashCount = (damageFlashCount + dmg / 4 + 3).coerceAtMost(24)
        if (health <= 0) {
            phase = GamePhase.PLAYER_DEAD
            queueSound("DSPLDETH")
            showHudMessage("YOU DIED - TAP FIRE TO RESTART")
        } else {
            queueSound("DSPLPAIN")
        }
    }

    fun cycleWeapon(delta: Int) {
        val list = ownedWeapons.toList()
        if (list.isEmpty()) return
        val curIdx = list.indexOf(currentWeapon).coerceAtLeast(0)
        currentWeapon = list[(curIdx + delta + list.size) % list.size]
        showHudMessage(currentWeapon.displayName.uppercase())
    }

    private fun autoSwitchWeapon() {
        val order = listOf(
            WeaponType.PLASMA_RIFLE,
            WeaponType.CHAINGUN,
            WeaponType.SHOTGUN,
            WeaponType.PISTOL,
            WeaponType.FIST
        )
        for (w in order) {
            if (w in ownedWeapons && (w.ammoType == AmmoType.NONE || (ammo[w.ammoType] ?: 0) >= w.ammoPerShot)) {
                currentWeapon = w
                return
            }
        }
    }

    fun nextMapName(): String {
        val maps = archive.mapNames
        val idx = maps.indexOf(map.mapName)
        return if (idx >= 0 && idx + 1 < maps.size) maps[idx + 1] else maps.firstOrNull() ?: "E1M1"
    }

    fun advanceToNextLevel() {
        loadLevel(nextMapName())
    }

    fun activePaletteIndex(): Int {
        return when {
            damageFlashCount > 0 -> ((damageFlashCount + 2) / 3).coerceIn(1, 8)
            bonusFlashCount > 0 -> (9 + (bonusFlashCount / 2)).coerceIn(9, 12)
            else -> 0
        }
    }

    fun showHudMessage(msg: String) {
        hudMessage = msg
        hudMessageTics = 105 // 3 seconds at 35Hz
    }

    fun captureSnapshot(): GameSnapshot {
        return GameSnapshot(
            mapName = map.mapName,
            skill = skill,
            ticCount = ticCount,
            playerX = player.x,
            playerY = player.y,
            playerZ = player.z,
            playerAngleBam = player.angleBam.toLong(),
            health = health,
            armor = armor,
            armorType = armorType,
            currentWeapon = currentWeapon,
            ownedWeapons = ownedWeapons.toList(),
            clips = ammo[AmmoType.CLIP] ?: 0,
            shells = ammo[AmmoType.SHELL] ?: 0,
            missiles = ammo[AmmoType.MISSILE] ?: 0,
            cells = ammo[AmmoType.CELL] ?: 0,
            keys = keys.toList(),
            kills = kills,
            items = items,
            secrets = secrets,
            sectorCeilings = map.sectors.map { it.ceilingHeight },
            sectorFloors = map.sectors.map { it.floorHeight },
            mobjStates = mobjs.filter { !it.isPlayer }.map {
                MobjSnapshot(it.id, it.x, it.y, it.z, it.health, it.alive)
            }
        )
    }

    fun restoreSnapshot(snap: GameSnapshot) {
        skill = snap.skill
        loadLevel(snap.mapName)
        ticCount = snap.ticCount
        player.x = snap.playerX
        player.y = snap.playerY
        player.z = snap.playerZ
        player.angleBam = snap.playerAngleBam.toUInt()
        health = snap.health
        armor = snap.armor
        armorType = snap.armorType
        currentWeapon = snap.currentWeapon
        ownedWeapons.clear()
        ownedWeapons.addAll(snap.ownedWeapons)
        ammo[AmmoType.CLIP] = snap.clips
        ammo[AmmoType.SHELL] = snap.shells
        ammo[AmmoType.MISSILE] = snap.missiles
        ammo[AmmoType.CELL] = snap.cells
        keys.clear()
        keys.addAll(snap.keys)
        kills = snap.kills
        items = snap.items
        secrets = snap.secrets

        for (i in map.sectors.indices) {
            snap.sectorCeilings.getOrNull(i)?.let { map.sectors[i].ceilingHeight = it }
            snap.sectorFloors.getOrNull(i)?.let { map.sectors[i].floorHeight = it }
        }
        val stateById = snap.mobjStates.associateBy { it.id }
        val iter = mobjs.iterator()
        while (iter.hasNext()) {
            val m = iter.next()
            if (m.isPlayer) continue
            val st = stateById[m.id]
            if (st == null) {
                iter.remove()
            } else {
                m.x = st.x
                m.y = st.y
                m.z = st.z
                m.health = st.health
                m.alive = st.alive
                if (!m.alive) {
                    m.solid = false
                    m.shootable = false
                }
            }
        }
        showHudMessage("GAME LOADED")
    }
}
