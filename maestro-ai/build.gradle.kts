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

plugins {
    id("maven-publish")
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    // alias(libs.plugins.mavenPublish) // Removed to avoid Maven Central credentials requirement
}

// THIRD-PARTY-GENAI-DISABLED - START
// Direct third-party Generative AI clients (api.openai.com, api.anthropic.com) and the
// standalone DemoApp are excluded from this distribution. The cloud AI engine
// (maestro.ai.cloud) is retained.
// The `application` plugin + DemoApp mainClass were removed along with these sources.
// To re-enable: restore the `application` plugin and mainClass, restore the jar
// Main-Class manifest attribute, and delete the sourceSets exclusion below.
sourceSets {
    main {
        java {
            exclude("maestro/ai/openai/**")
            exclude("maestro/ai/anthropic/**")
            exclude("maestro/ai/DemoApp*")
        }
    }
}
// THIRD-PARTY-GENAI-DISABLED - STOP

// mavenPublishing {
//     publishToMavenCentral(true)
//     signAllPublications()
// }

dependencies {
    api(libs.kotlin.result)
    api(libs.square.okio)
    api(libs.square.okio.jvm)
    api(libs.square.okhttp)

    api(libs.logging.sl4j)
    api(libs.logging.api)
    api(libs.logging.layout.template)
    api(libs.log4j.core)


    api(libs.ktor.client.core)
    implementation(libs.ktor.client.cio)
    implementation(libs.ktor.serial.json)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.clikt)

    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testImplementation(libs.google.truth)
    testImplementation(libs.square.mock.server)
    testImplementation(libs.junit.jupiter.params)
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
