/*
 *
 *  Copyright (c) 2022 mobile.dev inc.
 *  Modifications Copyright Amazon.com, Inc. or its affiliates. All Rights Reserved.
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 *
 *
 */

import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

@Suppress("DSL_SCOPE_VIOLATION")
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.protobuf) apply false
    alias(libs.plugins.detekt)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks.named("compileKotlin", KotlinCompilationTask::class.java) {
    compilerOptions {
        freeCompilerArgs.addAll("-Xjdk-release=17")
    }
}

detekt {
    buildUponDefaultConfig = true
    allRules = false
    autoCorrect = true
    config.setFrom(files("${rootDir}/detekt.yml"))
}

// Floors for transitive dependencies with published CVEs that Maestro can't reach but dependency scans report
// (versions and notes in gradle/libs.versions.toml). Constraints only raise a version, never lower it.
subprojects {
    plugins.withId("java") {
        dependencies {
            constraints {
                add("implementation", rootProject.libs.guava.jre) { because("CVE floor; see libs.versions.toml") }
                add("implementation", rootProject.libs.commons.compress) { because("CVE floor; see libs.versions.toml") }
            }
            add("implementation", platform(rootProject.libs.opentelemetry.bom))
        }
    }
}

// Set the Kotlin JVM Target to the same as the Java JVM Target
allprojects {
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
}

// Convenience task that builds the runnable Maestro CLI distribution (tar + dir).
// Most users can just run `./gradlew :maestro-cli:installDist` (or `./installLocally.sh`)
// and skip this — it exists so `./gradlew release` produces a shippable maestro tar.
tasks.register("release") {
    description = "Assemble all modules and build the Maestro CLI distribution tar"
    group = "Release"
    dependsOn("assemble", ":maestro-cli:distTar")
}

defaultTasks("release")
