plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":kernel-api"))
    testImplementation(libs.kotlin.test)
    testImplementation(libs.junit.jupiter)
}

tasks.test {
    useJUnitPlatform()
}

tasks.register<JavaExec>("licenseCli") {
    group = "licensing"
    description = "Genera coppie di chiavi Ed25519 fuori dal repository e firma certificati cliente .lic"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("it.officina.adapter.licensing.LicenseSignerCli")
}
