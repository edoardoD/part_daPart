plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.sqldelight)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":kernel-api"))
    implementation(project(":modules-lego:mod-tooling"))
    implementation(project(":modules-lego:mod-spare-parts"))
    implementation(project(":modules-lego:mod-customers"))
    implementation(libs.sqldelight.sqlite.driver)
    implementation(libs.sqldelight.coroutines)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlinx.coroutines.test)
}

sqldelight {
    databases {
        create("OfficinaDatabase") {
            packageName.set("it.officina.adapter.sqlite.db")
            dialect("app.cash.sqldelight:sqlite-3-38-dialect:${libs.versions.sqldelight.get()}")
        }
    }
}

tasks.test {
    useJUnitPlatform()
}
