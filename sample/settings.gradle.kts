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
        // Olli SDK: public Maven repository, no account or token needed.
        maven {
            url = uri("https://olli-ai.github.io/olli-device-setup-android/maven")
            content { includeGroup("ai.olli") }
        }
    }
}

rootProject.name = "olli-device-setup-sample"
include(":app")
