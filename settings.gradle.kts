pluginManagement {
    repositories {
        google()
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Ivy master builds, until Ivy 1.1.2 is released.
        maven("https://jitpack.io") {
            content { includeModule("com.github.Pedro-Pathing.Ivy", "core") }
        }
        // Sloth and its Sinister runtime.
        maven("https://repo.dairy.foundation/releases") {
            content { includeGroupByRegex("dev\\.frozenmilk.*") }
        }
        // Panels.
        maven("https://mymaven.bylazar.com/releases") {
            content { includeGroupByRegex("com\\.bylazar.*") }
        }
    }
}

rootProject.name = "gum"
include(":core")
include(":ftc")
include(":hardware")
include(":ksp")
