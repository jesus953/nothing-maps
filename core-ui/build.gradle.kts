// :core-ui — tema (NColors, tipografía, formas), iconos, componentes del design system y fuentes de usuario.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    // Plugin de Roborazzi (D-14): no está en el catálogo de plugins (solo la librería), así que se
    // fija aquí con el mismo número de versión que `libs.versions.roborazzi` para no tocar el
    // catálogo compartido. Da las tareas `recordRoborazziDebug` / `verifyRoborazziDebug`.
    id("io.github.takahirom.roborazzi") version "1.75.0"
}

android {
    namespace = "com.nothingmaps.core.ui"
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
            // Sin esto, AGP no genera `test_config.properties` (manifiesto/recursos fusionados) y
            // Robolectric arranca con un manifiesto por defecto vacío: no encuentra ni nuestro
            // paquete ni la actividad de `ui-test-manifest` que necesita `createComposeRule()`.
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    api(project(":core-model"))
    api(platform(libs.compose.bom))
    api(libs.compose.ui)
    api(libs.compose.ui.graphics)
    api(libs.compose.foundation)
    api(libs.compose.material3)
    api(libs.compose.ui.tooling.preview)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.datastore.preferences)
    implementation(libs.coroutines.android)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    // Extensión de Roborazzi para Compose (`captureRoboImage()` sobre un nodo semántico) y la regla
    // JUnit que la conecta con Robolectric; mismo número de versión que `libs.versions.roborazzi`.
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.75.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-junit-rule:1.75.0")
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.turbine)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
// D-14: se deja la ruta de capturas por defecto de Roborazzi (`src/test/screenshots/`) en vez de
// forzar `outputDir` en la extensión `roborazzi {}`, para no arriesgar una API de configuración
// que pueda no coincidir con la versión 1.75.0 sin poder probarla antes del primer registro.
