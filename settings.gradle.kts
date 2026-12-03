pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    // Downloads JDK 21 for the Gradle daemon when the computer lacks it.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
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
