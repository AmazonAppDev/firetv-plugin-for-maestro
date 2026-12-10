/*
 *
 *  Copyright (c) 2022 mobile.dev inc.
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

package maestro.cli.mcp.tools

import io.modelcontextprotocol.kotlin.sdk.*
import io.modelcontextprotocol.kotlin.sdk.server.RegisteredTool
import kotlinx.serialization.json.*
import maestro.device.DeviceService

object ListDevicesTool {
    fun create(): RegisteredTool {
        return RegisteredTool(
            Tool(
                name = "list_devices",
                description = "List all available devices that can be launched for automation.",
                inputSchema = Tool.Input(
                    properties = buildJsonObject { },
                    required = emptyList()
                )
            )
        ) { _ ->
            try {
                val availableDevices = DeviceService.listAvailableForLaunchDevices(includeWeb = true)
                val connectedDevices = DeviceService.listConnectedDevices()
                
                val allDevices = buildJsonArray {
                    // Add connected devices
                    connectedDevices.forEach { device ->
                        addJsonObject {
                            put("device_id", device.instanceId)
                            put("name", device.description)
                            put("platform", device.platform.name.lowercase())
                            put("type", device.deviceType.name.lowercase())
                            put("connected", true)
                        }
                    }
                    
                    // Add available devices that aren't already connected
                    availableDevices.forEach { device ->
                        val alreadyConnected = connectedDevices.any { it.instanceId == device.modelId }
                        if (!alreadyConnected) {
                            addJsonObject {
                                put("device_id", device.modelId)
                                put("name", device.description)
                                put("platform", device.platform.name.lowercase())
                                put("type", device.deviceType.name.lowercase()) 
                                put("connected", false)
                            }
                        }
                    }
                }
                
                val result = buildJsonObject {
                    put("devices", allDevices)
                }
                
                CallToolResult(content = listOf(TextContent(result.toString())))
            } catch (e: Exception) {
                CallToolResult(
                    content = listOf(TextContent("Failed to list devices: ${e.message}")),
                    isError = true
                )
            }
        }
    }
}