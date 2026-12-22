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
        mavenLocal()
        maven (url="https://jitpack.io")
    }
}

rootProject.name = "android-media-player"
include(":libPlayerCore")
include(":libPlayer")
include(":libPlayerCompose")
if (System.getenv("JITPACK") == null) {
    include(":app")
}