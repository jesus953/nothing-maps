// :map-data — teselas vectoriales OSM (esquema OpenMapTiles): descarga, caché en disco, decodificación MVT y
// triangulación. Kotlin puro (sin Android) para probarlo en la JVM. Brief de skins §2.3.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.okhttp)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)
}
