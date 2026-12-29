plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-test-fixtures`
}

group = "io.jmix.generator"
version = rootProject.version

dependencies {
    implementation(libs.groovy.templates)
    implementation(libs.gson)
    implementation(libs.maven.artifact)
    implementation(libs.semver4j)
    // Not used by the code: Studio's project templates call it while they render.
    runtimeOnly(libs.commons.lang3)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

kotlin {
    jvmToolchain(25)
}

tasks.test {
    useJUnitPlatform()
    inputs.property(
        "integrationTestsEnabled",
        providers.environmentVariable("JMIX_CLI_IT")
            .map { it.equals("true", ignoreCase = true) }
            .orElse(false),
    )
    testLogging {
        // Full failure messages in CI logs; the short form hides them.
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
