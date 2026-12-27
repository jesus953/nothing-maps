// :app — MainActivity, NavHost, Hilt (OkHttp compartido, scopes, bindings F8 vacíos), permisos, firma.
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

android {
    namespace = "com.nothingmaps.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.nothingmaps.app"
        minSdk = 29
        targetSdk = 37
        versionCode = 2
        versionName = "0.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Solo arm64 (Phone (2) y móviles actuales): el APK tiene que caber en 30 MB para enviarlo.
        ndk { abiFilters += "arm64-v8a" }
    }

    // Comprime dex y .so dentro del APK (por defecto van sin comprimir y el APK pasa de 80 MB).
    packaging {
        jniLibs.useLegacyPackaging = true
        dex.useLegacyPackaging = true
    }

    flavorDimensions += listOf("device", "edicion")
    productFlavors {
        create("generic") { dimension = "device" }   // APK de trabajo, sin AAR de Glyph (D-05)
        create("nothing") { dimension = "device"; applicationIdSuffix = ".nothing" }
        // Edición: la básica no lleva ni el espejo de pantalla ni los clips de voz de Hera; la Completa, los dos
        // (src/completa aquí y en :feature-auto). Mismo applicationId: se instala una u otra.
        create("basica") { dimension = "edicion" }
        create("completa") { dimension = "edicion"; versionNameSuffix = "-completa" }
    }

    signingConfigs {
        if (keystoreProperties.isNotEmpty()) {
            create("release") {
                storeFile = file(keystoreProperties["storeFile"] as String)
                storePassword = keystoreProperties["storePassword"] as String
                keyAlias = keystoreProperties["keyAlias"] as String
                keyPassword = keystoreProperties["keyPassword"] as String
            }
            getByName("debug") {
                storeFile = file(keystoreProperties["storeFile"] as String)
                storePassword = keystoreProperties["storePassword"] as String
                keyAlias = keystoreProperties["keyAlias"] as String
                keyPassword = keystoreProperties["keyPassword"] as String
            }
        }
    }

    buildTypes {
        debug {
            if (keystoreProperties.isNotEmpty()) signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = false
            // Sin keystore.properties (repo público, CI) firma con la clave de depuración local, para poder instalarlo.
            signingConfig = signingConfigs.getByName(if (keystoreProperties.isNotEmpty()) "release" else "debug")
        }
    }

    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        // Robolectric (T8.4, DataStoreAppPreferences): sin él, Build.VERSION.SDK_INT vale 0 en los tests JVM y
        // DataStore usa File.renameTo() (poco fiable en Windows) en vez de Files.move atómico.
        unitTests {
            isIncludeAndroidResources = true
            all { it.systemProperty("robolectric.logging.enabled", "false") }
        }
    }
}

dependencies {
    implementation(project(":core-model"))
    implementation(project(":core-ui"))
    implementation(project(":core-map"))
    implementation(project(":map-engine"))
    implementation(project(":feature-search"))
    implementation(project(":feature-place"))
    implementation(project(":feature-routes"))
    implementation(project(":feature-navigation"))
    implementation(project(":feature-saved"))
    implementation(project(":feature-settings"))
    implementation(project(":feature-auto"))
    implementation(project(":transit-data"))
    // :glyph se enchufa en F8 (D-05); no es dependencia de :app en F0-F7.

    implementation(libs.core.ktx)
    implementation(libs.activity.compose)
    implementation(libs.navigation.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.coroutines.android)
    implementation(libs.datastore.preferences)
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    ksp(libs.hilt.compiler)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.robolectric)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.compose.ui.test.junit4)
}
