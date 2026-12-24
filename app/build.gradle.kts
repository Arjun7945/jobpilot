import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

// Windows' 260-character path limit breaks Android builds in deeply nested folders.
// Pass -Pjobpilot.buildDir=<short path> to keep build output somewhere shorter.
providers.gradleProperty("jobpilot.buildDir").orNull?.let { layout.buildDirectory = file(it) }

// The key that signs the APK for other people lives outside the project. Without it, for example on a contributor's computer,
// the build is signed with that computer's own debug key instead.
val signing = file(providers.gradleProperty("jobpilot.signing").orNull ?: "${System.getProperty("user.home")}/JobPilot-signing/signing.properties")
    .takeIf { it.isFile }?.let { file -> Properties().apply { file.inputStream().use(::load) } to file.parentFile }

android {
    namespace = "com.jobpilot"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.jobpilot"
        minSdk = 31
        targetSdk = 35
        versionCode = 11
        versionName = "3.1.0"
        manifestPlaceholders["appLabel"] = "JobPilot"
    }
    signingConfigs {
        signing?.let { (values, folder) ->
            create("release") {
                storeFile = folder.resolve(values.getProperty("storeFile"))
                storePassword = values.getProperty("password")
                keyAlias = values.getProperty("keyAlias")
                keyPassword = values.getProperty("password")
            }
        }
    }
    buildTypes {
        // Installs next to the real app, with its own data. The name must differ, or people remove the wrong one.
        debug {
            applicationIdSuffix = ".debug"
            manifestPlaceholders["appLabel"] = "JobPilot test copy"
        }
        // Optimised: on a slow phone it runs much faster than the debug build.
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    packaging {
        resources.excludes += setOf("META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/DEPENDENCIES")
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.06.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    // Applies the speed-ups that Compose ships with when the app is installed outside the Play Store.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("com.sun.mail:android-mail:1.6.7")
    implementation("com.sun.mail:android-activation:1.6.7")
    implementation("org.jsoup:jsoup:1.18.3")
    testImplementation("junit:junit:4.13.2")
}
