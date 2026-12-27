// AGP 9 trae Kotlin integrado ("built-in Kotlin"): NO se aplica org.jetbrains.kotlin.android en los módulos.
// Se declara aquí (apply false) solo para fijar la versión de KGP que usa AGP.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
}

// Las pruebas se escribieron con la interfaz en español: se ejecutan en español sea cual sea el idioma del equipo.
// (Las de Robolectric lo fijan además con `qualifiers=es-rES` en su robolectric.properties.)
subprojects {
    tasks.withType<Test>().configureEach {
        systemProperty("user.language", "es")
        systemProperty("user.country", "ES")
    }
}
