// :feature-settings — Ajustes (brief §9.9, mínimo F8a: D-46 «Abrir ficha al tocar un lugar» + G.17 tipografía).
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    // Plugin de Roborazzi (D-14, mismo patrón que :core-ui): no está en el catálogo de plugins, se
    // fija con el mismo número de versión que `libs.versions.roborazzi`.
    id("io.github.takahirom.roborazzi") version "1.75.0"
}

android {
    namespace = "com.nothingmaps.feature.settings"
    compileSdk = 37
    defaultConfig {
        minSdk = 29
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests {
            // SettingsScreenTest (si lo hay) necesita Context real de Robolectric para `getString`.
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    implementation(project(":core-model"))
    implementation(project(":core-ui"))
    implementation(project(":core-map"))
    implementation(libs.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.activity.compose)
    implementation(libs.navigation.compose)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.roborazzi)
    // Mismo número de versión que `libs.versions.roborazzi` (patrón de :core-ui: no está en el
    // catálogo de versiones compartido).
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.75.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-junit-rule:1.75.0")
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
    androidTestImplementation(libs.androidx.junit)
}
