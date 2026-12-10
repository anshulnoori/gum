package com.anshulnoori.gum.ftc

import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class VelocityTunerTest {
    /**
     * A flywheel at steady state: no speed below 0.06 power, then 3000 ticks/s per unit above it.
     */
    private fun steadySpeed(power: Double) = max(0.0, (power - 0.06) / 0.0003)

    @Test
    fun `finds kS where the motor starts turning and fits kV through steady speeds`() {
        val tuner = VelocityTuner()
        var power = 0.0
        var seconds = 0.0
        var command: VelocityTuner.Command
        do {
            command = tuner.update(seconds, steadySpeed(power))
            if (command is VelocityTuner.Command.Power) power = command.power
            seconds += 0.01
        } while (command !is VelocityTuner.Command.Hold && seconds < 60)
        assertNull(tuner.failure)
        val gains = (command as VelocityTuner.Command.Hold).gains
        assertEquals(0.06, gains.kS, 1e-9, "the fit's intercept")
        assertEquals(0.0003, gains.kV, 1e-12)
        assertEquals(0.7 * steadySpeed(0.9), command.target, 1e-6, "70% of the fastest speed")
    }

    @Test
    fun `a motor whose speed never changes fails instead of guessing`() {
        val tuner = VelocityTuner()
        var seconds = 0.0
        while (tuner.failure == null && seconds < 60) {
            tuner.update(seconds, 0.0)
            seconds += 0.01
        }
        assertEquals("Did not turn by 0.4 power: is the encoder cable plugged in?", tuner.failure)
        assertIs<VelocityTuner.Command.Power>(tuner.update(seconds, 0.0))
    }
}
