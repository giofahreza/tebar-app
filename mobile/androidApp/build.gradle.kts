import java.util.Base64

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

    // The release key comes from the environment, never from the repository.
    val keystore = providers.environmentVariable("TEBAR_KEYSTORE_BASE64").orNull
    val releaseKey = keystore?.let { encoded ->
        val file = layout.buildDirectory.file("signing/release.p12").get().asFile
        file.parentFile.mkdirs()
        file.writeBytes(Base64.getDecoder().decode(encoded.trim()))
        val password = providers.environmentVariable("TEBAR_KEYSTORE_PASSWORD").get()
        signingConfigs.create("release") {
            storeFile = file
            storeType = "pkcs12"
            storePassword = password
            keyAlias = "tebar"
            keyPassword = password
        }
    }

    buildTypes {
        // Without the key the release APK is left unsigned.
        release {
            signingConfig = releaseKey
        }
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
