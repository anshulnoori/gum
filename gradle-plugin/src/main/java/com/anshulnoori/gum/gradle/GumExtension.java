package com.anshulnoori.gum.gradle;

import org.gradle.api.file.RegularFileProperty;

/**
 * {@code gum { robotMap = file('src/main/java/.../RobotMap.kt') }}: the Kotlin file in the app's
 * own sources that declares its {@code RobotConfig} object. The plugin also compiles that file alone
 * on the build machine, so it may use only Gum's hardware types, not the FTC SDK.
 */
public abstract class GumExtension {
    public abstract RegularFileProperty getRobotMap();
}
