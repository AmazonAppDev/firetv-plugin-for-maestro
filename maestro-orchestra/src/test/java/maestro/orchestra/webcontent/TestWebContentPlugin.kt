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

package maestro.orchestra.webcontent

import com.fasterxml.jackson.core.JsonLocation
import maestro.plugins.CommandPlugin
import maestro.plugins.PlatformHandler
import maestro.plugins.PluginExecutionContext
import maestro.plugins.PluginValidationException

/**
 * Stand-in for the `configureWebContent` plugin, which lives in another repository and is not on this module's test
 * classpath. `- testConfigureWebContent: default` removes the profile; any other value is the path of a profile file,
 * handed to the plugin SDK as the real plugin hands it. Registered through META-INF/services/maestro.plugins.CommandPlugin
 * in the test resources.
 */
class TestWebContentPlugin : CommandPlugin<String> {

    override val commandName = "testConfigureWebContent"
    override val commandClass = String::class.java

    override fun parseCommand(yamlContent: Any?, location: JsonLocation) =
        yamlContent as? String ?: throw PluginValidationException(commandName, "expects a string")

    override fun getDescription(commandData: String) = "Configure web content for test: $commandData"

    override val androidHandler = object : PlatformHandler<String> {
        override fun execute(commandData: String, context: PluginExecutionContext): Boolean {
            context.pluginsdk.webContent.configure(commandData.takeUnless { it == "default" })
            return false
        }
    }
}
