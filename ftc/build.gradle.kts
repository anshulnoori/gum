plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

description = "Gum's FTC host: OpModes on the FTC SDK, Sloth registration, and Panels telemetry."

android {
    namespace = "com.anshulnoori.gum.ftc"
    // Matches the FTC SDK v12.0 template.
    compileSdk = 30

    defaultConfig {
        minSdk = 24
    }

    // The SDK logs through android.util.Log, which JVM tests stub out.
    testOptions.unitTests.isReturnDefaultValues = true

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
}

kotlin {
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_1_8)
}

dependencies {
    api(project(":core"))
    api(project(":hardware"))
    // Sloth registers programs at app start and after each hot reload.
    api(libs.sloth)
    // Panels is optional: apps that want it add com.bylazar:fullpanels themselves (rule R704(D)
    // bans it in matches), and Gum uses it only when it is present.
    compileOnly(libs.panels)
    // The consuming FTC app supplies the SDK.
    compileOnly(libs.bundles.ftc)

    testImplementation(kotlin("test-junit"))
    testImplementation(libs.panels)
    // The SDK's OpMode lifecycle, for the OpMode and Panels tests.
    testImplementation(libs.bundles.ftc)
}
