// :feature-auto — Android Auto (F9, docs/plan-auto.md). Sin Compose: pinta plantillas del host (D-30).
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.nothingmaps.feature.auto"
    compileSdk = 37
    defaultConfig {
        minSdk = 29
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    // Edición (igual que en :app): el espejo de pantalla solo va en src/completa.
    flavorDimensions += "edicion"
    productFlavors {
        create("basica") { dimension = "edicion" }
        create("completa") { dimension = "edicion" }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests {
            // Robolectric + androidx.car.app:app-testing necesitan el manifiesto/recursos fusionados
            // (mismo motivo que :core-ui y :feature-navigation).
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    implementation(project(":core-model"))
    implementation(project(":core-ui"))
    implementation(project(":core-map"))
    implementation(project(":map-engine"))
    implementation(libs.okhttp)
    implementation(libs.car.app)
    implementation(libs.car.app.projected)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.coroutines.android)
    implementation(libs.hilt.android)
    implementation(libs.core.ktx)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.car.app.testing)
}
