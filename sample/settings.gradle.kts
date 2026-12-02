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
        maven {
            url = uri("https://maven.pkg.github.com/olli-ai/olli-device-setup-internal")
            credentials {
                // Never hard-code the token. Put olli.user / olli.token in ~/.gradle/gradle.properties
                // or export OLLI_USER / OLLI_TOKEN.
                username = providers.gradleProperty("olli.user").orElse(providers.environmentVariable("OLLI_USER")).get()
                password = providers.gradleProperty("olli.token").orElse(providers.environmentVariable("OLLI_TOKEN")).get()
            }
        }
    }
}

rootProject.name = "olli-device-setup-sample"
include(":app")
