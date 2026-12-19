// Módulo :glyph — guiado por luces (Nothing Glyph Developer Kit). Compila SIN el SDK en el flavor "generic".
// AGP 9 trae Kotlin integrado: NO se aplica org.jetbrains.kotlin.android (D-05).
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.nothingmaps.glyph"
    compileSdk = 37
    defaultConfig { minSdk = 29 }
    flavorDimensions += "device"
    productFlavors {
        create("nothing") { dimension = "device" }   // usa el AAR real (libs/glyph-developer-kit.aar)
        create("generic") { dimension = "device" }   // NoopGlyphController; no requiere el SDK
    }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}

dependencies {
    // Descarga el AAR del repo oficial github.com/Nothing-Developer-Programme/Glyph-Developer-Kit y cópialo en glyph-code/libs/
    "nothingImplementation"(files("libs/glyph-developer-kit.aar"))
    implementation(libs.coroutines.android)
    implementation(libs.datastore.preferences)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.foundation)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)
}
