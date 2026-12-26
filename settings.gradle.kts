rootProject.name = "TodoGit"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
val version = java.util.Properties().apply {
    providers.fileContents(layout.rootDirectory.file("version.properties")).asText.get().reader().use(::load)
}
val appVersionCode = version.getProperty("VERSION_CODE").toInt()
val appVersionName: String = version.getProperty("VERSION_NAME")
gradle.beforeProject {
    extra["appVersionCode"] = appVersionCode
    extra["appVersionName"] = appVersionName
}

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        maven {
            url = uri("https://jitpack.io")
            content {
                includeModule("com.github.jheld", "colorpicker")
            }
        }
    }
}

include("app")
include("data")
include(":kmp")
include(":baselineprofile")
