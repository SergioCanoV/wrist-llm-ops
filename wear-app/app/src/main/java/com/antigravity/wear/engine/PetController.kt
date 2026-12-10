package com.antigravity.wear.engine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class GuardianStage {
    SENTINEL,
    AEGIS
}

enum class PetState {
    WALK,
    SIT,
    SLEEP,
    ALERT,
    CELEBRATE,
    DENY,
    EVOLVING
}

class PetController(
    initialStage: GuardianStage = GuardianStage.SENTINEL
) {
    var stage by mutableStateOf(initialStage)
    var state by mutableStateOf(PetState.WALK)

    var posX by mutableFloatStateOf(0.5f) // 0.0f (izquierda) a 1.0f (derecha)
    var movingRight by mutableStateOf(true)
    var frameTick by mutableIntStateOf(0)
    var sleepBreathTick by mutableFloatStateOf(0f)

    private var walkTimer = 0
    private var idleDuration = 120

    fun updateTick() {
        frameTick++

        when (state) {
            PetState.WALK -> {
                val speed = if (stage == GuardianStage.SENTINEL) 0.005f else 0.0038f
                if (movingRight) {
                    posX += speed
                    if (posX >= 0.85f) {
                        posX = 0.85f
                        movingRight = false
                        maybeTransitionIdle()
                    }
                } else {
                    posX -= speed
                    if (posX <= 0.15f) {
                        posX = 0.15f
                        movingRight = true
                        maybeTransitionIdle()
                    }
                }
            }
            PetState.SIT -> {
                walkTimer++
                if (walkTimer > idleDuration) {
                    walkTimer = 0
                    state = if (Math.random() > 0.5) PetState.SLEEP else PetState.WALK
                }
            }
            PetState.SLEEP -> {
                sleepBreathTick += 0.05f
                walkTimer++
                if (walkTimer > 300) {
                    walkTimer = 0
                    state = PetState.WALK
                }
            }
            PetState.ALERT -> {
                val speed = if (stage == GuardianStage.SENTINEL) 0.0065f else 0.0048f
                if (movingRight) {
                    posX += speed
                    if (posX >= 0.82f) {
                        posX = 0.82f
                        movingRight = false
                    }
                } else {
                    posX -= speed
                    if (posX <= 0.18f) {
                        posX = 0.18f
                        movingRight = true
                    }
                }
            }
            PetState.CELEBRATE -> {
                walkTimer++
                if (walkTimer > 40) {
                    walkTimer = 0
                    state = PetState.WALK
                }
            }
            PetState.DENY -> {
                walkTimer++
                if (walkTimer > 40) {
                    walkTimer = 0
                    state = PetState.WALK
                }
            }
            PetState.EVOLVING -> {
                walkTimer++
                if (walkTimer > 60) {
                    walkTimer = 0
                    stage = GuardianStage.AEGIS
                    state = PetState.CELEBRATE
                }
            }
        }
    }

    private fun maybeTransitionIdle() {
        if (Math.random() < 0.4) {
            state = PetState.SIT
            walkTimer = 0
            idleDuration = (80..180).random()
        }
    }

    fun onAlert() {
        state = PetState.ALERT
    }

    fun onApprove() {
        state = PetState.CELEBRATE
        walkTimer = 0
    }

    fun onDeny() {
        state = PetState.DENY
        walkTimer = 0
    }

    fun onEvolve() {
        state = PetState.EVOLVING
        walkTimer = 0
    }

    fun wakeUp() {
        if (state == PetState.SLEEP || state == PetState.SIT) {
            state = PetState.WALK
            walkTimer = 0
        }
    }
}
