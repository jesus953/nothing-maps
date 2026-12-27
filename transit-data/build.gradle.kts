// :transit-data — transporte público (Transitous / MOTIS v6): rutas, líneas de una parada y próximas salidas.
// Implementa `TransitRepository` de :core-model y lo enlaza con Hilt para toda la app. Sin interfaz.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.nothingmaps.transit.data"
    compileSdk = 37
    defaultConfig {
        minSdk = 29
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":core-model"))
    implementation(libs.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    // Sin estas dos, hilt-android arrastra androidx viejos (core 1.8, lifecycle 2.5) que no están en la caché
    // sin red; con ellas se resuelven las mismas versiones que en el resto de módulos (y en :app).
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.runtime.ktx)
    constraints {
        // Misma alineación: androidx.collection 1.1.0 (la que pediría hilt sola) no está en la caché.
        implementation("androidx.collection:collection:1.5.0")
    }

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.coroutines.test)
}
