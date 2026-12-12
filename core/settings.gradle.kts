// Lets core build on its own (`cd core && ../gradlew test`) on machines without the Android SDK.
dependencyResolutionManagement {
    repositories { mavenCentral() }
    versionCatalogs { create("libs") { from(files("../gradle/libs.versions.toml")) } }
}
pluginManagement { repositories { gradlePluginPortal(); mavenCentral() } }
rootProject.name = "core"
