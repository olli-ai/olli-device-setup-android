pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

// GitHub Packages credentials. Never hard-code the token: put olli.user / olli.token in
// ~/.gradle/gradle.properties or export OLLI_USER / OLLI_TOKEN (token scope: read:packages).
val olliUser = providers.gradleProperty("olli.user").orElse(providers.environmentVariable("OLLI_USER")).orNull
val olliToken = providers.gradleProperty("olli.token").orElse(providers.environmentVariable("OLLI_TOKEN")).orNull
if (olliUser.isNullOrBlank() || olliToken.isNullOrBlank()) {
    throw GradleException(
        """
        Missing GitHub Packages credentials for the Olli SDK.
        Add to ~/.gradle/gradle.properties (not to this project):
            olli.user=<your GitHub user name>
            olli.token=<GitHub personal access token (classic) with the read:packages scope>
        or export OLLI_USER / OLLI_TOKEN. Your GitHub account also needs read access to the
        package ai.olli.olli-device-setup (ask Olli). See README, "1. Access the Maven repository".
        """.trimIndent()
    )
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven {
            url = uri("https://maven.pkg.github.com/olli-ai/olli-device-setup-internal")
            credentials {
                username = olliUser
                password = olliToken
            }
        }
    }
}

rootProject.name = "olli-device-setup-sample"
include(":app")
