pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }  // PaddleOCR Android库
    }
}

rootProject.name = "Xiangqi"

include(":app")
include(":core")
include(":data")