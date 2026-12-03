plugins {
    alias(libs.plugins.kotlin.jvm)
}

description =
    "Gum's lifecycle, Ivy scheduling, state-machine subsystems, and gamepad events for FTC programs."

// KStateMachine's DSL inlines Java 17 bytecode. Android's D8 desugars it for the Control Hub.
kotlin {
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    // Ivy owns commands and reservations. Its Scheduler is a JVM-wide singleton that sessions
    // drive.
    // Ivy master with #10-#14; back to com.pedropathing.ivy:core once 1.1.2 is released
    api(libs.ivy.core)
    // Subsystem builds its state machines with KStateMachine; TeamCode never uses it directly.
    implementation(libs.kstatemachine)
    // Reported button changes cross threads in a bounded circular buffer. The Atomic variants avoid
    // sun.misc.Unsafe and VarHandle, so they run on the Control Hub's Android 7.
    implementation(libs.jctools.core)
    testImplementation(platform(libs.junit.bom))
    testImplementation(kotlin("test-junit5"))
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
}

dependencyLocking {
    lockAllConfigurations()
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("passed", "failed", "skipped")
    }
}
