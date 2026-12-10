plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.github.pasaporten25.movieinbox"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.pasaporten25.movieinbox"
        // ADR-0005 / brief v3: Android 8 covers practically every phone in use.
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        // VERSION_NAME goes into the User-Agent: MovieInboxAndroid/<versionName>.
        buildConfig = true
    }

    testOptions {
        unitTests.all {
            // Tests read the server's vectors from contract/ (invariant 7).
            it.systemProperty("movieinbox.contractDir", rootProject.file("contract").absolutePath)
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}
