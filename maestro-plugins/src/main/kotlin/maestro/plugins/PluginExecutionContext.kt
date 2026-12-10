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

package maestro.plugins

import maestro.Maestro
import maestro.js.JsEngine
import maestro.orchestra.MaestroConfig
import maestro.plugins.sdk.PluginSDK
import maestro.utils.Insights
import okhttp3.OkHttpClient
import java.nio.file.Path

/**
 * Context provided to plugin commands during execution.
 * Contains all the necessary dependencies and utilities for command execution.
 */
data class PluginExecutionContext(
    /**
     * The main Maestro instance for interacting with the device/simulator.
     */
    val maestro: Maestro,

    /**
     * JavaScript engine for script evaluation and variable management.
     */
    val jsEngine: JsEngine,

    /**
     * Current flow configuration (appId, tags, env, etc.).
     */
    val config: MaestroConfig?,

    /**
     * HTTP client for making network requests.
     */
    val httpClient: OkHttpClient?,

    /**
     * Directory for storing screenshots (if configured).
     */
    val screenshotsDir: Path?,

    /**
     * Insights collector for reporting status during execution.
     */
    val insights: Insights,

    /**
     * Lookup timeout in milliseconds for finding elements.
     */
    val lookupTimeoutMs: Long,

    /**
     * High-level client modules for plugin authors.
     */
    val pluginsdk: PluginSDK,

    /**
     * Coordination capabilities (e.g. delegating to the OSS built-in dispatcher).
     */
    val orchestration: Orchestration,
)
