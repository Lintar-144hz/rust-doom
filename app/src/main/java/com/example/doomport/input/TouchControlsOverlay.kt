package com.example.doomport.input

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.doomport.game.TicCmd
import com.example.doomport.save.TouchControlConfig
import com.example.doomport.ui.theme.DoomColors
import com.example.doomport.ui.theme.JetBrainsMonoFamily
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Low-latency landscape multitouch controller with drag-to-customize mode.
 */
@Composable
fun TouchControlsOverlay(
    config: TouchControlConfig,
    customizing: Boolean = false,
    onUpdateConfig: (TouchControlConfig) -> Unit = {},
    onTicInput: (TicCmd) -> Unit = {},
    onToggleAutomap: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val heightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

        val joyRadiusDp = (60f * config.buttonScale).dp
        val joyRadiusPx = with(density) { joyRadiusDp.toPx() }
        val btnSizeDp = (58f * config.buttonScale).coerceAtLeast(48f).dp
        val btnRadiusPx = with(density) { btnSizeDp.toPx() } / 2f

        val joyCenter = Offset(config.joystickX * widthPx, config.joystickY * heightPx)

        var joyPointerId by remember { mutableStateOf<PointerId?>(null) }
        var joyOffset by remember { mutableStateOf(Offset.Zero) }
        var lookPointerId by remember { mutableStateOf<PointerId?>(null) }
        var lookTurnDelta by remember { mutableStateOf(0f) }
        val pressedButtons = remember { mutableStateMapOf<PointerId, String>() }
        var runLatched by remember { mutableStateOf(false) }
        var prevAutomapPressed by remember { mutableStateOf(false) }

        fun emitCurrentInput() {
            val activeIds = pressedButtons.values.toSet()
            val automapNow = "automap" in activeIds
            if (automapNow && !prevAutomapPressed) {
                onToggleAutomap()
            }
            prevAutomapPressed = automapNow

            val normX = (joyOffset.x / joyRadiusPx).coerceIn(-1f, 1f) * config.joystickSensitivity
            val normY = (-joyOffset.y / joyRadiusPx).coerceIn(-1f, 1f) * config.joystickSensitivity

            if ("run" in activeIds) runLatched = true
            val isRunning = "run" in activeIds || runLatched

            onTicInput(
                TicCmd(
                    forwardMove = normY.coerceIn(-1f, 1f),
                    sideMove = 0f,
                    turnDelta = (normX.coerceIn(-1f, 1f) + lookTurnDelta).coerceIn(-1.5f, 1.5f),
                    fire = "fire" in activeIds,
                    use = "use" in activeIds,
                    run = isRunning,
                    nextWeapon = "weap_next" in activeIds,
                    prevWeapon = "weap_prev" in activeIds
                )
            )
            if ("run" !in activeIds) runLatched = false
            lookTurnDelta = 0f
        }

        val inputModifier = if (!customizing) {
            Modifier.pointerInput(config, widthPx, heightPx) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        for (change in event.changes) {
                            val pid = change.id
                            val pos = change.position

                            if (change.pressed && !change.previousPressed) {
                                // Check buttons first
                                var hitBtn: String? = null
                                for (b in config.buttons) {
                                    if (!b.enabled) continue
                                    val bx = b.xFraction * widthPx
                                    val by = b.yFraction * heightPx
                                    if (hypot(pos.x - bx, pos.y - by) <= btnRadiusPx * 1.25f) {
                                        hitBtn = b.id
                                        break
                                    }
                                }
                                if (hitBtn != null) {
                                    pressedButtons[pid] = hitBtn
                                    change.consume()
                                } else if (hypot(pos.x - joyCenter.x, pos.y - joyCenter.y) <= joyRadiusPx * 1.5f) {
                                    joyPointerId = pid
                                    joyOffset = Offset(pos.x - joyCenter.x, pos.y - joyCenter.y)
                                    change.consume()
                                } else if (pos.x > widthPx * 0.42f && lookPointerId == null) {
                                    lookPointerId = pid
                                    change.consume()
                                }
                            } else if (change.pressed) {
                                if (pid == joyPointerId) {
                                    val raw = Offset(pos.x - joyCenter.x, pos.y - joyCenter.y)
                                    val dist = hypot(raw.x, raw.y)
                                    joyOffset = if (dist > joyRadiusPx) raw * (joyRadiusPx / dist) else raw
                                    change.consume()
                                } else if (pid == lookPointerId) {
                                    val dx = pos.x - change.previousPosition.x
                                    lookTurnDelta += (dx / 18f) * config.joystickSensitivity
                                    change.consume()
                                }
                            } else {
                                // Released
                                pressedButtons.remove(pid)
                                if (pid == joyPointerId) {
                                    joyPointerId = null
                                    joyOffset = Offset.Zero
                                }
                                if (pid == lookPointerId) {
                                    lookPointerId = null
                                }
                            }
                        }
                        emitCurrentInput()
                    }
                }
            }
        } else {
            Modifier
        }

        Box(modifier = Modifier.fillMaxSize().then(inputModifier)) {
            // Virtual Joystick
            val joyLeftPx = (joyCenter.x - joyRadiusPx).roundToInt()
            val joyTopPx = (joyCenter.y - joyRadiusPx).roundToInt()

            Box(
                modifier = Modifier
                    .offset { IntOffset(joyLeftPx, joyTopPx) }
                    .size(joyRadiusDp * 2)
                    .alpha(config.transparencyAlpha)
                    .testTag("virtual_joystick")
                    .then(
                        if (customizing) {
                            Modifier.pointerInput(config) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    val nx = (config.joystickX + dragAmount.x / widthPx).coerceIn(0.08f, 0.45f)
                                    val ny = (config.joystickY + dragAmount.y / heightPx).coerceIn(0.25f, 0.88f)
                                    onUpdateConfig(config.copy(joystickX = nx, joystickY = ny))
                                }
                            }
                        } else Modifier
                    )
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    drawCircle(
                        color = Color(0xFF14151A),
                        radius = size.minDimension / 2f,
                        center = c
                    )
                    drawCircle(
                        color = if (customizing) DoomColors.AmberGold else DoomColors.CrimsonGlow,
                        radius = size.minDimension / 2f,
                        center = c,
                        style = Stroke(width = 3f)
                    )
                    val knobCenter = c + joyOffset
                    drawCircle(
                        color = DoomColors.MoltenRed,
                        radius = size.minDimension * 0.24f,
                        center = knobCenter
                    )
                }
            }

            // Action Buttons
            val activeBtnIds = pressedButtons.values.toSet()
            for (btn in config.buttons) {
                if (!btn.enabled && !customizing) continue
                val cx = btn.xFraction * widthPx
                val cy = btn.yFraction * heightPx
                val isPressed = btn.id in activeBtnIds
                val borderColor = when {
                    customizing && !btn.enabled -> Color.Gray
                    customizing -> DoomColors.AmberGold
                    isPressed -> DoomColors.AmberGold
                    btn.id == "fire" -> DoomColors.CrimsonGlow
                    else -> Color(0xFF6B7280)
                }
                val fillColor = when {
                    !btn.enabled -> Color(0x44222228)
                    isPressed -> DoomColors.MoltenRed.copy(alpha = 0.85f)
                    btn.id == "fire" -> Color(0xAA8B1E1E)
                    else -> Color(0xAA1B1D24)
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .offset { IntOffset((cx - btnRadiusPx).roundToInt(), (cy - btnRadiusPx).roundToInt()) }
                        .size(btnSizeDp)
                        .alpha(if (btn.enabled) config.transparencyAlpha else 0.35f)
                        .background(fillColor, CircleShape)
                        .border(2.dp, borderColor, CircleShape)
                        .testTag("touch_btn_${btn.id}")
                        .then(
                            if (customizing) {
                                Modifier.pointerInput(btn.id, config) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        val updated = config.buttons.map { b ->
                                            if (b.id == btn.id) {
                                                b.copy(
                                                    xFraction = (b.xFraction + dragAmount.x / widthPx).coerceIn(0.06f, 0.94f),
                                                    yFraction = (b.yFraction + dragAmount.y / heightPx).coerceIn(0.12f, 0.90f)
                                                )
                                            } else b
                                        }
                                        onUpdateConfig(config.copy(buttons = updated))
                                    }
                                }
                            } else Modifier
                        )
                ) {
                    Text(
                        text = btn.label,
                        color = DoomColors.CrispWhite,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = (11f * config.buttonScale).coerceIn(9f, 15f).sp
                    )
                }
            }
        }
    }
}
