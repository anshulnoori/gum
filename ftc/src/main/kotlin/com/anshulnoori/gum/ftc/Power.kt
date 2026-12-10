package com.anshulnoori.gum.ftc

import com.anshulnoori.gum.hardware.MotorPolicy
import com.bylazar.configurables.annotations.Configurable
import com.qualcomm.robotcore.hardware.DcMotor
import com.qualcomm.robotcore.hardware.DcMotorEx
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sign
import org.firstinspires.ftc.robotcore.external.Telemetry
import org.firstinspires.ftc.robotcore.external.navigation.AngleUnit

/**
 * Robot-wide settings for the motors Gum shapes, tunable in Panels. A Panels change applies at the
 * next update.
 */
@Configurable
object Power {
    /** The battery voltage at which a compensated motor gets exactly the power written to it. */
    @JvmField var nominalVolts = 12.0

    /**
     * Replaces RobotMap's `currentBudgetAmps` while set, such as from Panels; NaN uses RobotMap's.
     */
    @JvmField var budgetAmps = Double.NaN
}

/**
 * Speed control gains for [Motor.setVelocity], in power at [Power.nominalVolts]: `power = kS *
 * sign(target) + kV * target + kP * (target - measured)`, with speeds in ticks per second. Fields
 * are public so Panels can tune them on a `@Configurable` object.
 */
class VelocityGains(
    @JvmField var kS: Double = 0.0,
    @JvmField var kV: Double = 0.0,
    @JvmField var kP: Double = 0.0,
)

/**
 * A motor Gum shapes by its [MotorPolicy]. Writes record what code asked for, and Gum sends the
 * shaped power at the end of every update. A lower power or 0 is also sent at once, so stopping
 * never waits, such as at STOP.
 *
 * [setVelocity] holds a speed in ticks per second with [velocityGains]: voltage-compensated
 * feedforward plus feedback on the encoder, from the update's bulk read. It needs the motor's
 * encoder cable plugged in; without gains, it uses the hub's own speed control.
 */
interface Motor : DcMotorEx {
    var velocityGains: VelocityGains?

    /** The speed [setVelocity] asked for, in ticks per second, or null in power control. */
    val targetVelocity: Double?
}

/**
 * Applies every [Motor]'s policy once per update, and adds one telemetry line. The battery voltage
 * and the hubs' total current are read on background threads, because each is its own hub
 * transaction.
 */
internal class PowerControl(
    private val batteryVolts: () -> Double?,
    private val amps: () -> Double?,
    /** RobotMap's budget, used while [Power.budgetAmps] is NaN. */
    private val declaredBudgetAmps: () -> Double,
    private val nanos: () -> Long = System::nanoTime,
) {
    private val motors = ArrayList<ShapedMotor>()
    private var lastNanos = 0L

    /** The share of power each budgeted priority may currently have, from 0 to 1, lowest first. */
    private val scales = java.util.TreeMap<Int, Double>()

    fun add(motor: ShapedMotor) {
        motors += motor
        if (motor.policy.budgeted) scales.putIfAbsent(motor.policy.priority, 1.0)
    }

    fun scale(priority: Int) = scales[priority] ?: 1.0

    private val budget
        get() = Power.budgetAmps.takeUnless { it.isNaN() } ?: declaredBudgetAmps()

    fun apply() {
        val now = nanos()
        val seconds = if (lastNanos == 0L) 0.0 else (now - lastNanos) / 1e9
        lastNanos = now
        val total = amps()
        if (total != null && total.isFinite() && scales.isNotEmpty()) {
            val budget = budget
            if (total > budget) {
                // The lowest priority still running gives way, faster the further over budget.
                val entry = scales.entries.firstOrNull { it.value > 0.0 }
                if (entry != null)
                    entry.setValue(
                        max(
                            0.0,
                            entry.value - SHED_PER_SECOND * seconds * (total - budget) / budget,
                        )
                    )
            } else {
                // The highest priority comes back first.
                val entry = scales.descendingMap().entries.firstOrNull { it.value < 1.0 }
                // Rounding can leave a recovered priority a hair under 1, which would hold back the
                // ones below it.
                if (entry != null) {
                    val value = entry.value + RECOVERY_PER_SECOND * seconds
                    entry.setValue(if (value > 1.0 - EPSILON) 1.0 else value)
                }
            }
        }
        val volts = batteryVolts()
        val compensation =
            if (volts == null || volts < MIN_VOLTS) 1.0 else Power.nominalVolts / volts
        var index = 0
        while (index < motors.size) {
            val motor = motors[index++]
            motor.apply(seconds, compensation, scale(motor.policy.priority))
        }
    }

    fun addTo(telemetry: Telemetry) {
        telemetry.addData(
            "Gum power",
            String.format(
                Locale.ROOT,
                "%.2f V, %.1f of %.1f A, scale %s",
                batteryVolts() ?: Double.NaN,
                amps() ?: Double.NaN,
                budget,
                scales.entries.joinToString(" ") {
                    String.format(Locale.ROOT, "p%d %.2f", it.key, it.value)
                },
            ),
        )
    }

    private companion object {
        /** At 100% over budget, a priority goes from full power to stopped in a quarter second. */
        const val SHED_PER_SECOND = 4.0
        const val RECOVERY_PER_SECOND = 0.5
        const val EPSILON = 1e-9
        // Below this the reading is not a battery, such as a hub between resets.
        const val MIN_VOLTS = 6.0
    }
}

internal class ShapedMotor(private val motor: DcMotorEx, val policy: MotorPolicy) :
    Motor, DcMotorEx by motor {
    private var requested = 0.0
    // Gum sends nothing until code writes through this motor, so reading one, such as a drive
    // motor's current while Pedro drives it, never overrides another writer.
    private var written = false
    private var ramped = 0.0
    private var target: Double? = null
    private var compensation = 1.0
    private var scale = 1.0

    override var velocityGains: VelocityGains? = null

    override val targetVelocity
        get() = target

    override fun setPower(power: Double) {
        requested = power.coerceIn(-1.0, 1.0)
        target = null
        written = true
        // Less power, or the other direction, applies at once; the other direction starts from 0.
        if (abs(requested) < abs(ramped) || (ramped != 0.0 && sign(requested) != sign(ramped))) {
            ramped = if (sign(requested) == sign(ramped)) requested else 0.0
            send(ramped)
        }
    }

    override fun getPower() = requested

    override fun setVelocity(angularRate: Double) {
        written = true
        if (velocityGains == null) {
            target = null
            motor.velocity = angularRate
            return
        }
        if (target == null) {
            // Gum closes the loop, so the hub must pass power through.
            motor.mode = DcMotor.RunMode.RUN_WITHOUT_ENCODER
            ramped = 0.0
        }
        target = angularRate
        if (angularRate == 0.0) send(0.0)
    }

    override fun setVelocity(angularRate: Double, unit: AngleUnit) =
        setVelocity(unit.toDegrees(angularRate) / 360.0 * motor.motorType.ticksPerRev)

    fun apply(seconds: Double, compensation: Double, scale: Double) {
        this.compensation = if (policy.voltageCompensated) compensation else 1.0
        this.scale = if (policy.budgeted) scale else 1.0
        if (!written) return
        val speed = target
        val gains = velocityGains
        if (speed != null && gains != null) {
            val power =
                if (speed == 0.0) 0.0
                else gains.kS * sign(speed) + gains.kV * speed + gains.kP * (speed - motor.velocity)
            send(power)
            return
        }
        val step = if (policy.rampSeconds == 0.0) 1.0 else seconds / policy.rampSeconds
        ramped =
            if (abs(requested - ramped) <= step) requested
            else ramped + step * sign(requested - ramped)
        send(ramped)
    }

    private fun send(power: Double) {
        motor.power = (power * compensation * scale).coerceIn(-1.0, 1.0)
    }
}

/** A motor declared with no policy: its writes go straight to the SDK device or its write cache. */
internal class RawMotor(private val motor: DcMotorEx) : Motor, DcMotorEx by motor {
    override var velocityGains: VelocityGains?
        get() = null
        set(_) = error("A motor declared with no policy has no Gum speed control")

    override val targetVelocity: Double?
        get() = null
}
