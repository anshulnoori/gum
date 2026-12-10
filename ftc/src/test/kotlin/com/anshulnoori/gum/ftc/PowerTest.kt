package com.anshulnoori.gum.ftc

import com.anshulnoori.gum.hardware.MotorPolicy
import com.qualcomm.robotcore.hardware.DcMotorEx
import java.lang.reflect.Proxy
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class PowerTest {
    /** Powers that reached each fake motor, rounded to 3 places. */
    private val sent = mutableMapOf<String, MutableList<Double>>()

    /** The encoder speed each fake motor reports, in ticks per second. */
    private val measured = mutableMapOf<String, Double>()
    private val modes = mutableListOf<String>()

    private fun fake(name: String): DcMotorEx =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(DcMotorEx::class.java)) {
            _,
            method,
            args ->
            if (method.name == "getVelocity") return@newProxyInstance measured[name] ?: 0.0
            if (method.name == "setMode") modes += "$name ${args[0]}"
            if (method.name == "setPower")
                sent.getOrPut(name) { mutableListOf() } +=
                    Math.round((args[0] as Double) * 1000) / 1000.0
            null
        } as DcMotorEx

    private var now = 1L
    private var volts: Double? = 12.0
    private var amps: Double? = 0.0
    private val control = PowerControl({ volts }, { amps }, { 12.0 }, { now })

    private fun motor(name: String, policy: MotorPolicy) =
        ShapedMotor(fake(name), policy).also(control::add)

    private fun last(name: String): Double = sent.getValue(name).let { it[it.size - 1] }

    /** Runs one update [seconds] after the last. */
    private fun update(seconds: Double) {
        now += (seconds * 1e9).toLong()
        control.apply()
    }

    @AfterTest
    fun restoreDefaults() {
        Power.nominalVolts = 12.0
        Power.budgetAmps = Double.NaN
    }

    @Test
    fun `a ramp grows power over its time, but a drop or a stop is sent at once`() {
        val lift =
            motor(
                "lift",
                MotorPolicy(voltageCompensated = false, rampSeconds = 0.5, budgeted = false),
            )
        update(0.0)
        sent.clear()
        lift.power = 1.0
        assertEquals(emptyList<Double>(), sent["lift"].orEmpty(), "a rise waits for the update")
        repeat(3) { update(0.1) }
        assertEquals(listOf(0.2, 0.4, 0.6), sent.getValue("lift").toList())
        sent.clear()
        lift.power = 0.3
        assertEquals(listOf(0.3), sent.getValue("lift").toList(), "less power is sent at once")
        lift.power = -1.0
        assertEquals(listOf(0.3, 0.0), sent.getValue("lift").toList(), "reversing stops at once")
        update(0.1)
        assertEquals(-0.2, last("lift"), "then ramps the other way from 0")
        lift.power = 0.0
        assertEquals(0.0, last("lift"), "a stop never waits")
    }

    @Test
    fun `a motor that code only reads is never sent a power`() {
        val wheel = motor("wheel", MotorPolicy())
        wheel.velocity
        repeat(3) { update(0.02) }
        assertEquals(null, sent["wheel"], "another library, such as Pedro, may be driving it")
    }

    @Test
    fun `compensation scales power by nominal over battery voltage, up to full power`() {
        val shooter = motor("shooter", MotorPolicy(budgeted = false))
        volts = 10.0
        shooter.power = 0.5
        update(0.02)
        assertEquals(0.6, last("shooter"), "12 / 10 of 0.5")
        shooter.power = 0.9
        update(0.02)
        assertEquals(1.0, last("shooter"), "1.08 is capped at full power")
        volts = null
        update(0.02)
        assertEquals(0.9, last("shooter"), "no reading yet: power as written")
    }

    @Test
    fun `over budget the lowest priority gives way first, and the highest comes back first`() {
        val intake = motor("intake", MotorPolicy(voltageCompensated = false, priority = 0))
        val transfer = motor("transfer", MotorPolicy(voltageCompensated = false, priority = 1))
        val shooter = motor("shooter", MotorPolicy(voltageCompensated = false, budgeted = false))
        for (it in listOf(intake, transfer, shooter)) it.power = 1.0
        update(0.02)
        amps = 18.0
        update(0.1)
        assertEquals(
            listOf(0.8, 1.0, 1.0),
            listOf(last("intake"), last("transfer"), last("shooter")),
            "6 A over a 12 A budget sheds 4 * 0.1 * 0.5 of the intake",
        )
        update(0.25)
        update(0.25)
        assertEquals(
            listOf(0.0, 1.0),
            listOf(last("intake"), last("transfer")),
            "intake stops before transfer slows",
        )
        update(0.1)
        assertEquals(
            listOf(0.0, 0.8, 1.0),
            listOf(last("intake"), last("transfer"), last("shooter")),
            "then transfer; the shooter is never scaled",
        )
        amps = 6.0
        update(0.2)
        update(0.2)
        assertEquals(
            listOf(0.0, 1.0),
            listOf(last("intake"), last("transfer")),
            "transfer recovers first",
        )
        update(0.4)
        assertEquals(0.2, last("intake"), "then the intake, 0.5 per second")
        Power.budgetAmps = 30.0
        amps = 25.0
        update(0.2)
        assertEquals(0.3, last("intake"), "a Panels budget replaces RobotMap's")
    }

    @Test
    fun `speed control adds feedback to compensated feedforward, and 0 stops at once`() {
        val shooter = motor("shooter", MotorPolicy(budgeted = false))
        shooter.velocityGains = VelocityGains(kS = 0.05, kV = 0.0005, kP = 0.001)
        shooter.velocity = 1000.0
        assertEquals(listOf("shooter RUN_WITHOUT_ENCODER"), modes, "Gum closes the loop")
        measured["shooter"] = 900.0
        update(0.02)
        assertEquals(0.65, last("shooter"), "0.05 + 0.5 + 0.001 * 100")
        volts = 10.0
        update(0.02)
        assertEquals(0.78, last("shooter"), "the same at 12 V on a 10 V battery")
        measured["shooter"] = 1100.0
        update(0.02)
        assertEquals(0.54, last("shooter"), "slows a wheel that runs fast: (0.55 - 0.1) * 1.2")
        shooter.velocity = 0.0
        assertEquals(0.0, last("shooter"), "a stop never waits")
        update(0.02)
        assertEquals(0.0, last("shooter"), "and stays stopped, without braking backward")
    }
}
