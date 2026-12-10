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

import com.fasterxml.jackson.core.JsonLocation
import maestro.js.JsEngine

/**
 * A minimal plugin used for testing PluginManager.
 * Registered via META-INF/services in test resources.
 */
data class TestCommandData(
    val value: String,
    val count: Int = 1,
)

class TestPlugin : CommandPlugin<TestCommandData> {

    override val commandName = "testCommand"
    override val commandClass = TestCommandData::class.java

    override val androidHandler = object : PlatformHandler<TestCommandData> {
        override fun execute(commandData: TestCommandData, context: PluginExecutionContext): Boolean {
            failIfAsked(commandData.value)
            return false
        }
    }

    override val vegaHandler = object : PlatformHandler<TestCommandData> {
        override fun execute(commandData: TestCommandData, context: PluginExecutionContext): Boolean {
            return false
        }
    }

    override fun parseCommand(yamlContent: Any?, location: JsonLocation): TestCommandData {
        return when (yamlContent) {
            is String -> TestCommandData(value = yamlContent)
            is Map<*, *> -> TestCommandData(
                value = yamlContent["value"] as? String
                    ?: throw IllegalArgumentException("testCommand requires 'value'"),
                count = (yamlContent["count"] as? Number)?.toInt() ?: 1,
            )
            null -> throw IllegalArgumentException("testCommand requires a value")
            else -> throw IllegalArgumentException("Invalid testCommand format")
        }
    }

    /** Lets tests make the Android handler fail the way real plugin handlers do. */
    private fun failIfAsked(value: String) {
        when (value) {
            "throw-state" -> throw IllegalStateException("handler state error")
            "throw-io" -> throw java.io.IOException("handler io error")
            "throw-maestro" -> throw maestro.MaestroException.DriverTimeout("driver timed out")
            "throw-cancel" -> throw java.util.concurrent.CancellationException("flow cancelled")
        }
    }

    override fun getDescription(commandData: TestCommandData): String {
        return "Test command: ${commandData.value} (count=${commandData.count})"
    }
}
