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

package maestro.plugins.firetv.shared

import maestro.plugins.PluginExecutionContext

object ActivityUtils {

    private val ACTIVITY_MANAGER_REGEX = """u0 ([^/]+)/([^ ]+)""".toRegex()

    /**
     * Gets the current foreground activity on Android/FireOS.
     * Tries dumpsys activity, then window manager as fallback.
     */
    fun getAndroidActivity(context: PluginExecutionContext): String? {
        return listOf(
            "dumpsys activity activities" to ::parseActivityManager,
            "dumpsys window displays" to ::parseWindowManager,
            "dumpsys window" to ::parseWindowManager
        )
            .asSequence()
            .map { (command, parser) ->
                val response = context.maestro.driver.shell(command)
                parser(response)
            }
            .firstOrNull { it != null && it.isNotBlank() }
    }

    fun getVegaVisibleApps(context: PluginExecutionContext): List<String> {
        val output = context.maestro.driver.shell("vlcm list")
        return output.lines()
            .filter { it.isNotBlank() && !it.startsWith("application") }
            .mapNotNull { line ->
                val parts = line.trim().split(Regex("\\s+"))
                if (parts.size >= 5) {
                    val appId = parts[0]
                    val type = parts[1]
                    val state = parts[4]
                    if (type == "I" && state == "VISIBLE") appId else null
                } else null
            }
    }

    private fun parseActivityManager(response: String): String? {
        return response.lineSequence()
            .filter { it.trim().startsWith("ResumedActivity:") }
            .mapNotNull { line ->
                ACTIVITY_MANAGER_REGEX.find(line)?.let {
                    val (pkg, activity) = it.destructured
                    if (activity.startsWith(".")) pkg + activity else activity
                }
            }
            .firstOrNull()
    }

    private fun parseWindowManager(response: String): String? {
        return response.split("\n")
            .firstOrNull { it.contains("mCurrentFocus") && !it.contains("mCurrentFocus=null") }
            ?.trim()
            ?.let { line ->
                val parts = line.split("/")
                if (parts.size >= 2) {
                    val pkg = parts[0].split(" ").last()
                    val activity = parts[1].trim('}')
                    if (activity.startsWith(".")) pkg + activity else activity
                } else null
            }
    }
}
