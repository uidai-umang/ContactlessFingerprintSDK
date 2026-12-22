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
// GITHUB_USER / GITHUB_TOKEN for the UIDAI FaceAuth SDK package (never committed).
val localProps = java.util.Properties().apply {
    val f = File(settingsDir, "local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
        maven {
            url = uri("https://maven.pkg.github.com/UIDAITechCenter/FaceRdOfflineAuthSDK")
            credentials {
                username = localProps.getProperty("GITHUB_USER") ?: System.getenv("GITHUB_USER")
                password = localProps.getProperty("GITHUB_TOKEN") ?: System.getenv("GITHUB_TOKEN")
            }
            content { includeGroup("com.uidai.faceauth") }
        }
    }
}

rootProject.name = "ContactlessFingerSDK_SITA"
include(":app", ":capture")