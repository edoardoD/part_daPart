rootProject.name = "officina-platform"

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
    }
}

include(
    ":kernel-api",
    ":kernel-domain",
    ":modules-lego:mod-tooling",
    ":modules-lego:mod-spare-parts",
    ":adapters:adapter-sqlite",
    ":adapters:adapter-vault-local",
    ":adapters:adapter-licensing",
    ":kernel-cnc",
    ":ui-grid",
    ":desktop-ui",
    ":app-desktop",
    ":architecture-tests",
)
