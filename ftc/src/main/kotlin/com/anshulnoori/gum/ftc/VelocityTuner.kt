package com.anshulnoori.gum.ftc

import com.anshulnoori.gum.hardware.Device
import com.anshulnoori.gum.hardware.Role
import java.util.Locale
import kotlin.math.abs

/**
 * Finds a motor's [VelocityGains] by itself, then holds a speed so kP can be tuned by gamepad.
 * Declare it as its own program, with the mechanism free to spin:
 * ```kotlin
 * val shooterTuner = teleop(name = "Shooter Tuner", group = "Tuning") { tuneVelocity(RobotMap.shooter) }
 * ```
 *
 * After START it raises power slowly until the motor turns, which gives kS, then runs at four
 * powers and fits power = kS + kV * speed through their steady speeds. It then holds 70% of the
 * fastest speed with those gains: dpad up and down change kP by 25%, dpad right and left change the
 * target by 5% of the fastest speed, and cross stops the motor. Telemetry shows the gains to copy.
 *
 * The gains are in power at [Power.nominalVolts], so the motor's policy must compensate for
 * voltage, as the default does. The motor's encoder cable must be plugged in.
 */
fun FtcScope.tuneVelocity(device: Device<Role.Motor>) {
    val motor = hardware(device)
    val policy = device.policy
    val tuner = VelocityTuner()
    var startNanos = 0L
    var stopped = false
    gamepad1.dpadUp.onPress { tuner.gains?.let { it.kP *= 1.25 } }
    gamepad1.dpadDown.onPress { tuner.gains?.let { it.kP /= 1.25 } }
    gamepad1.dpadRight.onPress { tuner.nudgeTarget(0.05) }
    gamepad1.dpadLeft.onPress { tuner.nudgeTarget(-0.05) }
    gamepad1.cross.onPress { stopped = true }

    initLoop {
        telemetry.addLine("Let ${device.name} spin freely, then press start")
        if (policy?.voltageCompensated != true)
            telemetry.addLine(
                "Warning: ${device.name} is not voltage compensated, so its gains will drift"
            )
        if (policy?.budgeted == true)
            telemetry.addLine("Warning: the current budget can slow ${device.name} while tuning")
    }
    onStart { startNanos = System.nanoTime() }
    onStop { motor.power = 0.0 }
    loop {
        val seconds = (System.nanoTime() - startNanos) / 1e9
        val speed = motor.velocity
        val command =
            if (stopped) VelocityTuner.Command.Power(0.0) else tuner.update(seconds, speed)
        when (command) {
            is VelocityTuner.Command.Power -> motor.power = command.power
            is VelocityTuner.Command.Hold -> {
                motor.velocityGains = command.gains
                motor.velocity = command.target
            }
        }
        telemetry.addData("Step", if (stopped) "Stopped" else tuner.step)
        telemetry.addData("Speed", "%.0f ticks/s", speed)
        tuner.target?.let {
            telemetry.addData("Target", "%.0f ticks/s, error %.0f", it, it - speed)
        }
        tuner.gains?.let {
            telemetry.addData(
                "Gains",
                String.format(
                    Locale.ROOT,
                    "VelocityGains(kS = %.4f, kV = %.6f, kP = %.6f)",
                    it.kS,
                    it.kV,
                    it.kP,
                ),
            )
        }
        tuner.failure?.let { telemetry.addLine(it) }
    }
}

/**
 * The tuning steps, apart from hardware so they can be tested: each [update] takes the time since
 * START and the measured speed, and returns what to send to the motor.
 */
internal class VelocityTuner {
    sealed class Command {
        class Power(val power: Double) : Command()

        class Hold(val gains: VelocityGains, val target: Double) : Command()
    }

    var step = "Finding kS"
        private set

    var gains: VelocityGains? = null
        private set

    var target: Double? = null
        private set

    var failure: String? = null
        private set

    private var kS = 0.0
    private var movingSince = Double.NaN
    private var levelStart = Double.NaN
    private var level = 0
    private var sum = 0.0
    private var count = 0
    private val points = ArrayList<Pair<Double, Double>>()
    private var fastest = 0.0

    fun nudgeTarget(share: Double) {
        target = target?.let { (it + share * fastest).coerceIn(0.0, fastest) }
    }

    fun update(seconds: Double, speed: Double): Command {
        if (failure != null) return Command.Power(0.0)
        gains?.let {
            return Command.Hold(it, target ?: 0.0)
        }
        if (level == 0) return findStatic(seconds, speed)
        return measure(seconds, speed)
    }

    private fun findStatic(seconds: Double, speed: Double): Command {
        val power = RAMP_PER_SECOND * seconds
        if (abs(speed) > MOVING_TICKS_PER_SECOND) {
            if (movingSince.isNaN()) movingSince = seconds
            // Turning for a moment, not one noisy reading.
            if (seconds - movingSince >= MOVING_SECONDS) {
                kS = power
                level = 1
                levelStart = seconds
                step = "Measuring speed at ${LEVELS[0]} power"
                return Command.Power(LEVELS[0])
            }
        } else movingSince = Double.NaN
        if (power > MAX_STATIC) {
            failure = "Did not turn by $MAX_STATIC power: is the encoder cable plugged in?"
            return Command.Power(0.0)
        }
        return Command.Power(power)
    }

    private fun measure(seconds: Double, speed: Double): Command {
        val power = LEVELS[level - 1]
        val elapsed = seconds - levelStart
        if (elapsed >= SETTLE_SECONDS) {
            sum += speed
            count++
        }
        if (elapsed < SETTLE_SECONDS + AVERAGE_SECONDS) return Command.Power(power)
        points += (sum / count) to power
        sum = 0.0
        count = 0
        if (level < LEVELS.size) {
            level++
            levelStart = seconds
            step = "Measuring speed at ${LEVELS[level - 1]} power"
            return Command.Power(LEVELS[level - 1])
        }
        val (fitS, fitV) = fitFeedforward(points)
        if (fitV <= 0.0) {
            failure = "Speed did not grow with power: is the encoder cable plugged in?"
            return Command.Power(0.0)
        }
        fastest = points.maxOf { it.first }
        // kP starts where a 10% speed error adds a tenth of the power that speed needs.
        val tuned = VelocityGains(kS = fitS, kV = fitV, kP = fitV)
        gains = tuned
        target = HOLD_SHARE * fastest
        step =
            "Holding speed: dpad up/down kP, left/right target, cross stops (kS to turn: %.3f)"
                .format(Locale.ROOT, kS)
        return Command.Hold(tuned, target!!)
    }

    companion object {
        val LEVELS = listOf(0.3, 0.5, 0.7, 0.9)
        const val RAMP_PER_SECOND = 0.05
        const val MOVING_TICKS_PER_SECOND = 20.0
        const val MOVING_SECONDS = 0.1
        const val MAX_STATIC = 0.4
        const val SETTLE_SECONDS = 1.5
        const val AVERAGE_SECONDS = 1.0
        const val HOLD_SHARE = 0.7

        /** Least squares for power = kS + kV * speed through (speed, power) points. */
        fun fitFeedforward(points: List<Pair<Double, Double>>): Pair<Double, Double> {
            val n = points.size.toDouble()
            val meanV = points.sumOf { it.first } / n
            val meanP = points.sumOf { it.second } / n
            val sxy = points.sumOf { (it.first - meanV) * (it.second - meanP) }
            val sxx = points.sumOf { (it.first - meanV) * (it.first - meanV) }
            val kV = sxy / sxx
            return (meanP - kV * meanV) to kV
        }
    }
}
