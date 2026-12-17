@file:Suppress("UnstableApiUsage")

rootProject.name = "kmp-maps"

pluginManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

// Fork-local: auto-provision the JDK 17 toolchain the build pins (upstream relies on a
// preinstalled 17). Not part of the upstream keying fix. [DRIVE-PUCK-NATIVE-001]
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        maven("https://jogamp.org/deployment/maven")
    }
}

include("kmp-maps:core", "kmp-maps:google-maps", "kmp-maps:car", ":sample")
