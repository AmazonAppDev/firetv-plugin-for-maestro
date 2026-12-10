/*
 * Copyright Amazon.com, Inc. or its affiliates. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

plugins {
    kotlin("jvm") version "2.2.0"
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        freeCompilerArgs.addAll("-Xjdk-release=17")
    }
}

dependencies {
    // Provided at runtime by the Maestro CLI, which bundles this module.
    compileOnly(project(":maestro-client"))
    compileOnly(project(":maestro-orchestra"))
    compileOnly(project(":maestro-plugins"))
    compileOnly(project(":maestro-utils"))

    compileOnly("com.fasterxml.jackson.core:jackson-databind:2.17.1")
    compileOnly("com.fasterxml.jackson.module:jackson-module-kotlin:2.17.1")
    compileOnly("org.slf4j:slf4j-api:2.0.9")

    testImplementation(project(":maestro-client"))
    testImplementation(project(":maestro-orchestra"))
    testImplementation(project(":maestro-plugins"))
    testImplementation(project(":maestro-utils"))
    testImplementation("com.fasterxml.jackson.module:jackson-module-kotlin:2.17.1")
    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testImplementation(libs.mockk)
    testImplementation(libs.google.truth)
}

tasks.test {
    useJUnitPlatform()
}

tasks.jar {
    archiveBaseName.set("maestro-firetv-plugins")
    archiveVersion.set("1.0.0")

    manifest {
        attributes(
            "Implementation-Title" to "Amazon Fire TV plugin for Maestro",
            "Implementation-Version" to "1.0.0",
        )
    }
}
