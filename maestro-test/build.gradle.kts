import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    jvmToolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

tasks.named("compileKotlin", KotlinCompilationTask::class.java) {
    compilerOptions {
        freeCompilerArgs.addAll("-Xjdk-release=17")
    }
}

dependencies {
    implementation(project(":maestro-orchestra"))
    implementation(project(":maestro-client"))
    implementation(project(":maestro-utils"))

    implementation(libs.google.truth)
    implementation(libs.square.okio)

    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)

    testImplementation(libs.wiremock)
    // WireMock asks for a newer Jackson than the rest of Maestro uses. Hold the
    // tests to the same Jackson as the CLI, so they run against what ships.
    testImplementation(enforcedPlatform(libs.jackson.bom))
    // Test-only CVE floors for what WireMock brings (see libs.versions.toml). Handlebars stays at WireMock's
    // 4.3: 4.5 drops classes WireMock 3 uses.
    testImplementation(platform(libs.jetty.bom))
    constraints {
        testImplementation(libs.httpclient5) { because("CVE floor for WireMock's HttpClient") }
        testImplementation(libs.httpcore5) { because("CVE floor for WireMock's HttpCore") }
        testImplementation(libs.httpcore5.h2) { because("CVE floor for WireMock's HttpCore") }
    }
}

tasks.named<Test>("test") {
    useJUnitPlatform()
}
