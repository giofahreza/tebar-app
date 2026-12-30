plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "us.qif.contentai.tebar.android"
    compileSdk = libs.versions.compileSdk.get().toInt()
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "us.qif.contentai.tebar"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0.0"
        buildConfigField("String", "API_BASE_URL", "\"https://api.tebar.app\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        debug {
            // Lets a debug build talk to a local fake server: -PtebarBaseUrl=http://10.0.2.2:8899
            val override = providers.gradleProperty("tebarBaseUrl").orNull
            if (override != null) buildConfigField("String", "API_BASE_URL", "\"$override\"")
        }
    }

    sourceSets.getByName("main").assets.srcDir(
        project(":shared").layout.buildDirectory.dir("generated/composeResources/androidMain/assets").get().asFile,
    )
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.androidx.work.runtime)
}

tasks.configureEach {
    if ((name.startsWith("merge") && name.endsWith("Assets")) || name.contains("lint", ignoreCase = true)) {
        dependsOn(":shared:copyAndroidMainComposeResourcesToAndroidAssets")
    }
}
