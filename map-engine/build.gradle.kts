// :map-engine — motor de render propio (OpenGL ES 3.0 con EGL propio) sobre un Surface cualquiera: el SurfaceView
// del móvil o el SurfaceContainer de Android Auto. Lo usan las skins Minimapa y Bloques; la skin Nothing sigue en
// MapLibre (:core-map). Brief de skins §2.2.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.nothingmaps.map.engine"
    compileSdk = 37
    defaultConfig {
        minSdk = 29
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Las pruebas de JVM tocan código que registra con android.util.Log y llama a GLES30: que los stubs devuelvan
    // valores por defecto en vez de lanzar «Stub!».
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    api(project(":map-data"))
    implementation(libs.okhttp)
    implementation(libs.core.ktx)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)
}
