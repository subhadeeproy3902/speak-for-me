pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "SpeakForMe"
include(":core")   // the brain: plain Kotlin, tested on the laptop
include(":app")    // the Android app
include(":shots")  // draws the app's real screens on the laptop, for pictures and tap tests (never ships)
