plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.ksp)
}

kotlin {
    android {
        namespace = "us.qif.contentai.tebar.shared"
        // Coil and the Compose it pulls in need 37.1 or later; the app module uses 37.2 too.
        compileSdk {
            version = release(libs.versions.compileSdk.get().toInt()) { minorApiLevel = 2 }
        }
        minSdk = libs.versions.minSdk.get().toInt()
        withHostTest {}
    }

    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.material.icons.core)
            implementation(libs.compose.material.icons.extended)
            api(libs.compose.ui)
            implementation(libs.compose.ui.backhandler)
            implementation(libs.compose.resources)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.datetime)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.ktor.client.core)
            implementation(libs.coil.compose)
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
            implementation(libs.coil.network)
            implementation(libs.androidx.activity.compose)
            implementation(libs.room.runtime)
            implementation(libs.room.ktx)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
    }
}

dependencies {
    add("kspAndroid", libs.room.compiler)
}

compose.resources {
    packageOfResClass = "us.qif.contentai.tebar.resources"
}

val androidComposeResourcesAssets = layout.buildDirectory.dir("generated/composeResources/androidMain/assets")
tasks.configureEach {
    if (name == "copyAndroidMainComposeResourcesToAndroidAssets") {
        val outputDirectory = javaClass.getMethod("getOutputDirectory").invoke(this)
            as org.gradle.api.file.DirectoryProperty
        outputDirectory.set(androidComposeResourcesAssets)
    }
}
