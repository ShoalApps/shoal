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
        // Follows the GitHub organisation if it's renamed; builds outside GitHub Actions use the name here.
        maven("https://${System.getenv("GITHUB_REPOSITORY_OWNER")?.lowercase() ?: "shoalapps"}.github.io/shoal-common/") {
            content { includeGroup("io.github.shoalapps.common") }
        }
    }
}

rootProject.name = "ShoalManager"
include(":app")
