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

package maestro.orchestra

import maestro.js.JsEngine

/**
 * Command that represents a plugin command execution.
 * This is a wrapper command that delegates to registered plugins.
 * Created by the YAML parser when it encounters an unknown command name
 * that matches a registered plugin.
 *
 * Must live in maestro-orchestra-models because Command is a sealed interface
 * and all implementations must be in the same module.
 */
data class PluginCommand(
    val pluginName: String,
    /** Typed as Any because plugin data classes are defined in external packages
     *  discovered at runtime via ServiceLoader — they don't exist at compile time
     *  in this module. PluginManager restores type safety via CommandPlugin<T>. */
    val commandData: Any,
    val pluginDescription: String,
    override val label: String? = null,
    override val optional: Boolean = false,
) : Command {

    override val originalDescription: String
        get() = pluginDescription

    override fun evaluateScripts(jsEngine: JsEngine): Command {
        // Plugin-specific script evaluation is handled by the plugin itself
        return this
    }
}
