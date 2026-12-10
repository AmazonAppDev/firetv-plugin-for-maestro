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

rootProject.name = "maestro"

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

// MCP (Model Context Protocol) is disabled by default in this distribution.
// It is optional and not required for Android / Vega (Fire TV) automation.
// To re-enable, uncomment the sourceControl block below AND the four MCP regions
// marked "MCP-DISABLED" in maestro-cli/build.gradle.kts and maestro-cli/.../App.kt.
// Note: the kotlin-sdk dependency resolves from a GitHub branch (not Maven Central),
// so re-enabling requires network access to github.com at build time.
// sourceControl {
//     gitRepository(uri("https://github.com/steviec/kotlin-sdk.git")) {
//         producesModule("io.modelcontextprotocol:kotlin-sdk")
//     }
// }

include("maestro-utils")
include("maestro-android")
include("maestro-cli")
include("maestro-client")
include("maestro-ios")
include("maestro-ios-driver")
include("maestro-orchestra")
include("maestro-orchestra-models")
include("maestro-proto")
include("maestro-test")
include("maestro-ai")
include("maestro-web")
include("maestro-plugins")
include("maestro-plugin-sdk")
include("maestro-firetv-plugins")
include(":maestro-client")
include(":maestro-driver-ios")
include(":maestro-orchestra")
include(":maestro-test")
include(":maestro-xcuitest-driver")
