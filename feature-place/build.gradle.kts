// :feature-place — ver docs/plan-esencial.md §1 para su alcance y dependencias; G.7 (plan-guardados.md §2.7,
// §6): ficha de lugar colapsada (D-46, brief §9.3 recortado a la cabecera + estrella + «Cómo llegar»/«Compartir»).
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    // Plugin de Roborazzi (D-14, mismo patrón que :core-ui/:feature-settings): no está en el catálogo de
    // plugins, se fija con el mismo número de versión que `libs.versions.roborazzi`.
    id("io.github.takahirom.roborazzi") version "1.75.0"
}

android {
    namespace = "com.nothingmaps.feature.place"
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
            // PlaceSheetViewModelTest/PlaceSheetScreenTest usan Robolectric (Context real, componentes de
            // core-ui con stringResource).
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    implementation(project(":core-model"))
    implementation(project(":core-ui"))
    implementation(project(":core-map"))
    implementation(libs.coroutines.android)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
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
    // Mismo número de versión que `libs.versions.roborazzi` (patrón de :core-ui/:feature-settings: no está en
    // el catálogo de versiones compartido).
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.75.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-junit-rule:1.75.0")
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
    androidTestImplementation(libs.androidx.junit)
}
