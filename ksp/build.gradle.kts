plugins {
    kotlin("jvm")
}

description = "Gum's KSP processor, which generates TeamCode's RobotGraph from its subsystems."

kotlin {
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    implementation("com.google.devtools.ksp:symbol-processing-api:2.3.14")
    implementation("com.squareup:kotlinpoet-ksp:2.4.0")
}
