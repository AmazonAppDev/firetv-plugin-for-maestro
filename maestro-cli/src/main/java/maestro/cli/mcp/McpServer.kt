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

package maestro.cli.mcp

import io.ktor.utils.io.streams.*
import io.modelcontextprotocol.kotlin.sdk.*
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.server.StdioServerTransport
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import kotlinx.io.*
import maestro.cli.session.MaestroSessionManager
import maestro.debuglog.LogConfig
import maestro.cli.mcp.tools.ListDevicesTool
import maestro.cli.mcp.tools.StartDeviceTool
import maestro.cli.mcp.tools.LaunchAppTool
import maestro.cli.mcp.tools.TakeScreenshotTool
import maestro.cli.mcp.tools.TapOnTool
import maestro.cli.mcp.tools.InputTextTool
import maestro.cli.mcp.tools.BackTool
import maestro.cli.mcp.tools.StopAppTool
import maestro.cli.mcp.tools.RunFlowTool
import maestro.cli.mcp.tools.RunFlowFilesTool
import maestro.cli.mcp.tools.CheckFlowSyntaxTool
import maestro.cli.mcp.tools.InspectViewHierarchyTool
import maestro.cli.mcp.tools.CheatSheetTool
import maestro.cli.mcp.tools.QueryDocsTool
import maestro.cli.util.WorkingDirectory

// Main function to run the Maestro MCP server
fun runMaestroMcpServer() {
    // Disable all console logging to prevent interference with JSON-RPC communication
    LogConfig.configure(logFileName = null, printToConsole = false)
    
    val sessionManager = MaestroSessionManager

    // Create the MCP Server instance with Maestro implementation
    val server = Server(
        Implementation(
            name = "maestro",
            version = "1.0.0"
        ),
        ServerOptions(
            capabilities = ServerCapabilities(
                tools = ServerCapabilities.Tools(listChanged = true)
            )
        )
    )

    // Register tools
    server.addTools(listOf(
        ListDevicesTool.create(),
        StartDeviceTool.create(),
        LaunchAppTool.create(sessionManager),
        TakeScreenshotTool.create(sessionManager),
        TapOnTool.create(sessionManager),
        InputTextTool.create(sessionManager),
        BackTool.create(sessionManager),
        StopAppTool.create(sessionManager),
        RunFlowTool.create(sessionManager),
        RunFlowFilesTool.create(sessionManager),
        CheckFlowSyntaxTool.create(),
        InspectViewHierarchyTool.create(sessionManager),
        CheatSheetTool.create(),
        QueryDocsTool.create()
    ))


    // Create a transport using standard IO for server communication
    val transport = StdioServerTransport(
        System.`in`.asSource().buffered(),
        System.out.asSink().buffered()
    )

    System.err.println("MCP Server: Started. Waiting for messages. Working directory: ${WorkingDirectory.baseDir}")

    runBlocking {
        server.connect(transport)
        val done = Job()
        server.onClose {
            done.complete()
        }
        done.join()
    }
}