package com.anshulnoori.gum.ftc

import org.firstinspires.ftc.robotcore.external.Telemetry

/**
 * How the host uses Panels. Panels is optional: an app that depends on `com.bylazar:fullpanels`
 * gets telemetry mirroring and field drawing, and an app without it, such as a competition build
 * under rule R704(D), runs with none. This file names no Panels class, so the host loads no Panels
 * class when Panels is absent.
 */
internal interface PanelsHooks {
    fun mirror(telemetry: Telemetry): Telemetry

    fun beforeUpdate(telemetry: Telemetry)

    fun send()
}

/** Null when the app does not include Panels. */
internal val panels: PanelsHooks? =
    try {
        Class.forName("com.bylazar.panels.Panels")
        InstalledPanels()
    } catch (absent: ClassNotFoundException) {
        null
    }
