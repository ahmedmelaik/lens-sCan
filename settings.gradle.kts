pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Only for the text reader, which is published nowhere else.
        maven("https://jitpack.io") { content { includeGroupByRegex("cz\\.adaptech.*") } }
    }
}
rootProject.name = "LensScan"
include(":app")
