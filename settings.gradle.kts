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
        maven("https://chaquo.com/maven")
        maven("https://jitpack.io")
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
        // UIDAI face-capture AAR (faceRdModule from Mitra). :capture is a published library,
        // so a plain files(".aar") dependency is rejected; serve it as a local Maven artifact.
        maven {
            url = uri("${rootDir}/local-repo")
            metadataSources { artifact() }
        }
    }
}

rootProject.name = "ContactlessFingerSDK_SITA"
include(":app", ":capture", ":facerd-compat")