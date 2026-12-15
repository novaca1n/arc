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
        // Classic Xposed API (compileOnly for :app only; never leaked to :arc-sdk or plugins)
        maven("https://api.xposed.info/")
    }
}

rootProject.name = "arc"
include(
    ":arc-sdk",
    ":arc-runtime",
    ":arc-core",
    ":faces",
    ":app",
    ":plugins:nav",
    ":plugins:shade-warm",
    ":plugins:unlock-anim",
    ":plugins:home-screen-gravity",
    ":plugins:color-engine",
    ":plugins:depth",
    ":plugins:desk-mode",
    ":plugins:vertical-qs-sliders",
    ":plugins:lucent",
    ":plugins:glass",
    ":plugins:settings-entry",
    ":plugins:volume-capsule",
    ":plugins:icon-resize",
    ":plugins:screen-clips",
    ":plugins:sidekey",
    ":plugins:arc-motion",
    ":plugins:clocks",
    ":plugins:audio-emoji",
)

if (file("private-plugins/anitime/build.gradle.kts").exists()) {
    include(":private-plugins:anitime")
}
