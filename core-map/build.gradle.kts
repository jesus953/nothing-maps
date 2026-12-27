// :core-map — MapLibre (NothingMap), estilo/sprites/glifos, rutas, marcadores, cámara, LocationProvider.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.nothingmaps.core.map"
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
}

dependencies {
    api(project(":core-model"))
    api(project(":core-ui"))
    implementation(libs.maplibre.android.sdk)
    // Troceado de teselas (rendimiento con mucho zoom en ciudad): el cortador vive en :map-data.
    implementation(project(":map-data"))
    implementation(libs.okhttp)
    implementation(libs.play.services.location)
    implementation(libs.coroutines.android)
    implementation(libs.core.ktx)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
}
