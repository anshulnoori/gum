package com.anshulnoori.gum.ftc

import com.qualcomm.robotcore.util.RobotLog
import org.firstinspires.ftc.robotcore.external.Func
import org.firstinspires.ftc.robotcore.external.Telemetry

/**
 * The program's telemetry, also written to the robot log about four times a second, so it can be
 * read after a run without a Driver Station or Panels: `adb logcat -s GumTelemetry`, or the
 * program's match log in /sdcard/FIRST/matchlogs. Each entry is one line of `caption: value` pairs
 * separated by ` | `, after the program's name.
 *
 * Only updates that will be logged format their values; the others pass straight to [sdk]. Items
 * added through a [Telemetry.Line] are not logged.
 */
internal class LoggedTelemetry(val sdk: Telemetry, private val program: String) : Telemetry by sdk {
    private val entry = StringBuilder()
    private var live = false
    private var lastLogNanos = 0L

    /** The host calls this at the start of each update. */
    fun beforeUpdate() {
        val now = System.nanoTime()
        live = now - lastLogNanos >= INTERVAL_NANOS
        if (live) {
            lastLogNanos = now
            entry.setLength(0)
            entry.append(program)
        }
    }

    /** The host calls this once the update's telemetry is complete. */
    fun send() {
        if (live) RobotLog.ii(TAG, entry.toString())
        live = false
    }

    private fun record(caption: String, value: Any?) {
        if (live) entry.append(" | ").append(caption).append(": ").append(value)
    }

    override fun addData(caption: String, format: String, vararg args: Any?): Telemetry.Item? {
        if (live) record(caption, String.format(format, *args))
        return sdk.addData(caption, format, *args)
    }

    override fun addData(caption: String, value: Any?): Telemetry.Item? {
        record(caption, value)
        return sdk.addData(caption, value)
    }

    override fun <T : Any?> addData(caption: String, valueProducer: Func<T>): Telemetry.Item? {
        if (live) record(caption, valueProducer.value())
        return sdk.addData(caption, valueProducer)
    }

    override fun <T : Any?> addData(
        caption: String,
        format: String,
        valueProducer: Func<T>,
    ): Telemetry.Item? {
        if (live) record(caption, String.format(format, valueProducer.value()))
        return sdk.addData(caption, format, valueProducer)
    }

    override fun addLine(lineCaption: String): Telemetry.Line? {
        if (live && lineCaption.isNotEmpty()) entry.append(" | ").append(lineCaption)
        return sdk.addLine(lineCaption)
    }

    private companion object {
        const val TAG = "GumTelemetry"
        const val INTERVAL_NANOS = 250_000_000L
    }
}
