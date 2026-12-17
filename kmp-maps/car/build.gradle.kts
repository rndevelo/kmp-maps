// Android Auto host for the kmp-maps Map: renders the SAME `Map` composable of :core onto the
// surface a car head unit lends to a MapWithContentTemplate, and turns the host's gestures into
// camera moves. Android only by nature — Android Auto exists nowhere else, and CarPlay does not
// let a parking/POI app draw its own map. :core stays unaware of androidx.car.app.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.jetBrains.compose)
    alias(libs.plugins.jetBrains.kotlin.multiplatform)
    alias(libs.plugins.jetBrains.kotlin.plugin.compose)
}

kotlin {
    explicitApi()
    jvmToolchain(17)
    androidTarget { publishLibraryVariants("release") }

    sourceSets {
        commonMain.dependencies { api(project(":kmp-maps:core")) }
        commonTest.dependencies { implementation(libs.jetBrains.kotlin.test) }
        androidMain.dependencies {
            api(libs.androidX.car.app)
            implementation(compose.runtime)
            implementation(compose.ui)
            implementation(libs.google.android.gms.playServicesMaps)
        }
    }
}

android {
    namespace = "com.swmansion.kmpmaps.car"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig { minSdk = libs.versions.android.minSdk.get().toInt() }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
