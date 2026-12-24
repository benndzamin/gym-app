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

rootProject.name = "GymApp"

include(":app")
include(":core:designsystem")
include(":core:data")
include(":core:domain")
include(":feature:auth")
include(":feature:member")
include(":feature:staff")
include(":feature:admin")
include(":feature:platform")
