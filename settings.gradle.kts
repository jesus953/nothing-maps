pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Nothing Maps"

include(":app")
include(":core-model")
include(":core-ui")
include(":core-map")
include(":map-data")
include(":map-engine")
include(":feature-search")
include(":feature-place")
include(":feature-routes")
include(":feature-navigation")
include(":feature-saved")
include(":feature-settings")
include(":feature-auto")
include(":transit-data")
// El módulo :glyph vive en glyph-code/ (la carpeta glyph/ contiene la geometría SVG de los LEDs, no código).
include(":glyph")
project(":glyph").projectDir = file("glyph-code")
