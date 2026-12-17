package com.example.doomport.ai

import com.example.doomport.engine.AngleTables
import com.example.doomport.engine.DoomRng
import com.example.doomport.engine.FixedMath
import com.example.doomport.physics.CollisionSystem
import com.example.doomport.world.LevelMap
import kotlin.math.abs

enum class MobjKind(
    val doomEdNum: Int,
    val radiusUnits: Int,
    val heightUnits: Int,
    val spawnHealth: Int,
    val speedUnits: Int,
    val spritePrefix: String,
    val solid: Boolean,
    val shootable: Boolean,
    val countKill: Boolean,
    val countItem: Boolean,
    val isPickup: Boolean,
    val floating: Boolean = false
) {
    PLAYER(1, 16, 56, 100, 0, "PLAY", true, true, false, false, false),
    ZOMBIEMAN(3004, 20, 56, 20, 8, "POSS", true, true, true, false, false),
    SHOTGUNNER(9, 20, 56, 30, 8, "SPOS", true, true, true, false, false),
    IMP(3001, 20, 56, 60, 8, "TROO", true, true, true, false, false),
    DEMON(3002, 30, 56, 150, 10, "SARG", true, true, true, false, false),
    CACODEMON(3005, 31, 56, 400, 8, "HEAD", true, true, true, false, false, floating = true),
    BARON(3003, 24, 64, 1000, 8, "BOSS", true, true, true, false, false),
    BARREL(2035, 10, 42, 20, 0, "BAR1", true, true, false, false, false),

    // Projectiles
    PLAYER_ROCKET(-1, 11, 8, 1000, 20, "MISL", false, false, false, false, false, floating = true),
    PLAYER_PLASMA(-2, 13, 8, 1000, 25, "PLSS", false, false, false, false, false, floating = true),
    IMP_FIREBALL(-3, 6, 8, 1000, 10, "BAL1", false, false, false, false, false, floating = true),
    CACO_BALL(-4, 6, 8, 1000, 10, "BAL1", false, false, false, false, false, floating = true),

    // Pickups
    STIMPACK(2011, 20, 16, 1, 0, "STIM", false, false, false, false, true),
    MEDIKIT(2012, 20, 16, 1, 0, "MEDI", false, false, false, false, true),
    GREEN_ARMOR(2018, 20, 16, 1, 0, "ARM1", false, false, false, false, true),
    BLUE_ARMOR(2019, 20, 16, 1, 0, "ARM2", false, false, false, false, true),
    AMMO_CLIP(2007, 20, 16, 1, 0, "CLIP", false, false, false, false, true),
    SHELLS(2008, 20, 16, 1, 0, "SHEL", false, false, false, false, true),
    ROCKET_AMMO(2010, 20, 16, 1, 0, "ROCK", false, false, false, false, true),
    CELL_AMMO(2047, 20, 16, 1, 0, "CELL", false, false, false, false, true),
    BLUE_KEY(5, 20, 16, 1, 0, "BKEY", false, false, false, false, true),
    YELLOW_KEY(6, 20, 16, 1, 0, "YKEY", false, false, false, false, true),
    RED_KEY(13, 20, 16, 1, 0, "RKEY", false, false, false, false, true),
    SHOTGUN_PICKUP(2001, 20, 16, 1, 0, "SHOT", false, false, false, false, true),
    CHAINGUN_PICKUP(2002, 20, 16, 1, 0, "MGUN", false, false, false, false, true),
    LAUNCHER_PICKUP(2003, 20, 16, 1, 0, "LAUN", false, false, false, false, true),
    PLASMA_PICKUP(2004, 20, 16, 1, 0, "PLAS", false, false, false, false, true),
    HEALTH_BONUS(2014, 20, 16, 1, 0, "STIM", false, false, false, true, true),
    ARMOR_BONUS(2015, 20, 16, 1, 0, "ARM1", false, false, false, true, true);

    companion object {
        fun fromDoomEdNum(num: Int): MobjKind? = entries.firstOrNull { it.doomEdNum == num }
    }
}

enum class AiState {
    IDLE,
    CHASE,
    PAIN,
    DEAD
}

class Mobj(
    val id: Int,
    val kind: MobjKind,
    var x: Int,
    var y: Int,
    var z: Int,
    var angleBam: UInt,
    var floorZ: Int,
    var ceilingZ: Int,
    var health: Int = kind.spawnHealth,
    var solid: Boolean = kind.solid,
    var shootable: Boolean = kind.shootable,
    var alive: Boolean = true,
    var aiState: AiState = AiState.IDLE,
    var reactionTime: Int = 8,
    var moveDir: Int = 0,
    var moveCount: Int = 0,
    var attackCooldown: Int = 0,
    var painTics: Int = 0,
    var ambush: Boolean = false,
    var momX: Int = 0,
    var momY: Int = 0,
    var momZ: Int = 0,
    val owner: Mobj? = null
) {
    val radius: Int = FixedMath.fromInt(kind.radiusUnits)
    val height: Int = FixedMath.fromInt(kind.heightUnits)
    val isPlayer: Boolean get() = kind == MobjKind.PLAYER
    val isMissile: Boolean get() = kind == MobjKind.PLAYER_ROCKET || kind == MobjKind.PLAYER_PLASMA || kind == MobjKind.IMP_FIREBALL || kind == MobjKind.CACO_BALL
    val floating: Boolean get() = kind.floating

    fun currentSpriteName(): String {
        return when {
            !alive -> "${kind.spritePrefix}D0"
            else -> "${kind.spritePrefix}A0"
        }
    }
}

object EnemyAiSystem {

    fun tickMonstersAndProjectiles(
        map: LevelMap,
        mobjs: MutableList<Mobj>,
        player: Mobj,
        rng: DoomRng,
        playerAlive: Boolean,
        playerAlerted: Boolean,
        onDamagePlayer: (Int) -> Unit,
        onSound: (String) -> Unit,
        onSpawnProjectile: (Mobj) -> Unit,
        onExplodeBarrel: (Mobj) -> Unit
    ) {
        val toRemove = mutableListOf<Mobj>()

        for (m in mobjs.toList()) {
            if (m.isPlayer || !m.alive || m.kind.isPickup) continue

            if (m.isMissile) {
                val nextX = m.x + m.momX
                val nextY = m.y + m.momY
                val check = CollisionSystem.tryMove(map, mobjs, m, nextX, nextY)
                m.z += m.momZ
                var hitTarget: Mobj? = null
                for (other in mobjs) {
                    if (other === m || other === m.owner || !other.alive || !other.shootable) continue
                    val dist = m.radius + other.radius
                    if (abs(m.x - other.x) < dist && abs(m.y - other.y) < dist) {
                        hitTarget = other
                        break
                    }
                }
                if (!check.allowed || hitTarget != null || m.z < m.floorZ || m.z > m.ceilingZ) {
                    // Explode missile
                    when (m.kind) {
                        MobjKind.PLAYER_ROCKET -> {
                            onSound("DSBAREXP")
                            splashDamage(map, mobjs, m, 128, 128, onDamagePlayer, onExplodeBarrel, onSound)
                        }
                        MobjKind.PLAYER_PLASMA -> {
                            hitTarget?.let { damageMobj(it, 20 + (rng.pRandom() and 7), m.owner, onSound, onExplodeBarrel) }
                        }
                        MobjKind.IMP_FIREBALL, MobjKind.CACO_BALL -> {
                            val dmg = ((rng.pRandom() and 7) + 1) * 3
                            if (hitTarget === player) onDamagePlayer(dmg)
                            else hitTarget?.let { damageMobj(it, dmg, m.owner, onSound, onExplodeBarrel) }
                        }
                        else -> {}
                    }
                    toRemove.add(m)
                }
                continue
            }

            if (m.kind == MobjKind.BARREL) continue

            // Gravity for ground monsters
            if (!m.floating && m.z > m.floorZ) {
                m.z = (m.z - 8 * FixedMath.FRACUNIT).coerceAtLeast(m.floorZ)
            } else if (!m.floating) {
                m.z = m.floorZ
            }

            if (m.painTics > 0) {
                m.painTics--
                if (m.painTics == 0) m.aiState = AiState.CHASE
                continue
            }

            if (!playerAlive) continue

            val dist = FixedMath.approxDist(player.x - m.x, player.y - m.y)
            val canSee = dist < FixedMath.fromInt(1280) &&
                CollisionSystem.checkSight(map, m.x, m.y, m.z + m.height / 2, player.x, player.y, player.z + player.height / 2)

            if (m.aiState == AiState.IDLE) {
                if (canSee || (playerAlerted && !m.ambush && dist < FixedMath.fromInt(900))) {
                    m.aiState = AiState.CHASE
                    onSound("DSBGSIT1")
                }
                continue
            }

            // Chase & attack
            if (m.attackCooldown > 0) m.attackCooldown--

            val speed = FixedMath.fromInt(m.kind.speedUnits) / 2
            val angleToPlayer = AngleTables.pointToAngle(m.x, m.y, player.x, player.y)
            m.angleBam = angleToPlayer

            if (m.moveCount <= 0) {
                m.moveCount = 8 + (rng.pRandom() and 7)
                // Add slight jitter when blocked
                val jitter = ((rng.pRandom() - 128) shl 20).toUInt()
                m.moveDir = (angleToPlayer + jitter).toInt()
            } else {
                m.moveCount--
            }

            // Melee / Missile decision
            val meleeRange = FixedMath.fromInt(64)
            if (dist <= meleeRange && canSee && m.attackCooldown == 0) {
                m.attackCooldown = 28
                val dmg = ((rng.pRandom() % 8) + 1) * (if (m.kind == MobjKind.DEMON) 4 else 3)
                onDamagePlayer(dmg)
                onSound("DSPUNCH")
                continue
            }

            if (m.kind != MobjKind.DEMON && canSee && m.attackCooldown == 0 && dist < FixedMath.fromInt(900)) {
                val roll = rng.pRandom()
                if (roll < 24) {
                    m.attackCooldown = 40
                    when (m.kind) {
                        MobjKind.ZOMBIEMAN -> {
                            onSound("DSPISTOL")
                            if ((rng.pRandom() and 3) != 0) {
                                onDamagePlayer(((rng.pRandom() % 5) + 1) * 3)
                            }
                        }
                        MobjKind.SHOTGUNNER -> {
                            onSound("DSSHOTGN")
                            var totalDmg = 0
                            repeat(3) {
                                if ((rng.pRandom() and 3) != 0) totalDmg += ((rng.pRandom() % 5) + 1) * 3
                            }
                            if (totalDmg > 0) onDamagePlayer(totalDmg)
                        }
                        MobjKind.IMP, MobjKind.CACODEMON, MobjKind.BARON -> {
                            onSound("DSFIRSHT")
                            val projKind = if (m.kind == MobjKind.IMP) MobjKind.IMP_FIREBALL else MobjKind.CACO_BALL
                            val spd = FixedMath.fromInt(projKind.speedUnits)
                            val cos = AngleTables.bamCos(angleToPlayer)
                            val sin = AngleTables.bamSin(angleToPlayer)
                            val proj = Mobj(
                                id = -1,
                                kind = projKind,
                                x = m.x + FixedMath.fromDouble(cos * 24.0),
                                y = m.y + FixedMath.fromDouble(sin * 24.0),
                                z = m.z + m.height / 2,
                                angleBam = angleToPlayer,
                                floorZ = m.floorZ,
                                ceilingZ = m.ceilingZ,
                                momX = FixedMath.fromDouble(cos * projKind.speedUnits),
                                momY = FixedMath.fromDouble(sin * projKind.speedUnits),
                                owner = m
                            )
                            onSpawnProjectile(proj)
                        }
                        else -> {}
                    }
                    continue
                }
            }

            // Step toward player (or moveDir)
            val stepAngle = if (canSee && (rng.pRandom() and 3) != 0) angleToPlayer else m.moveDir.toUInt()
            val dx = FixedMath.fromDouble(AngleTables.bamCos(stepAngle) * FixedMath.toDouble(speed))
            val dy = FixedMath.fromDouble(AngleTables.bamSin(stepAngle) * FixedMath.toDouble(speed))
            val moved = CollisionSystem.tryMove(map, mobjs, m, m.x + dx, m.y + dy)
            if (!moved.allowed) {
                m.moveCount = 0
                val altAngle = stepAngle + AngleTables.ANG90.toUInt()
                val adx = FixedMath.fromDouble(AngleTables.bamCos(altAngle) * FixedMath.toDouble(speed))
                val ady = FixedMath.fromDouble(AngleTables.bamSin(altAngle) * FixedMath.toDouble(speed))
                CollisionSystem.tryMove(map, mobjs, m, m.x + adx, m.y + ady)
            }
        }

        mobjs.removeAll(toRemove)
    }

    fun damageMobj(
        target: Mobj,
        damage: Int,
        source: Mobj?,
        onSound: (String) -> Unit,
        onExplodeBarrel: (Mobj) -> Unit
    ) {
        if (!target.alive || !target.shootable) return
        target.health -= damage
        if (target.health <= 0) {
            target.health = 0
            target.alive = false
            target.solid = false
            target.shootable = false
            target.aiState = AiState.DEAD
            if (target.kind == MobjKind.BARREL) {
                onExplodeBarrel(target)
            } else {
                onSound("DSPODTH1")
            }
        } else {
            if (target.kind != MobjKind.BARREL) {
                target.aiState = AiState.PAIN
                target.painTics = 6
                onSound("DSPOPAIN")
            }
        }
    }

    fun splashDamage(
        map: LevelMap,
        mobjs: List<Mobj>,
        origin: Mobj,
        radiusUnits: Int,
        maxDmg: Int,
        onDamagePlayer: (Int) -> Unit,
        onExplodeBarrel: (Mobj) -> Unit,
        onSound: (String) -> Unit
    ) {
        for (m in mobjs) {
            if (!m.alive || !m.shootable || m === origin) continue
            val distUnits = FixedMath.toInt(FixedMath.approxDist(m.x - origin.x, m.y - origin.y))
            if (distUnits < radiusUnits) {
                val dmg = (maxDmg - distUnits).coerceAtLeast(1)
                if (m.isPlayer) onDamagePlayer(dmg)
                else damageMobj(m, dmg, origin.owner, onSound, onExplodeBarrel)
            }
        }
    }
}
