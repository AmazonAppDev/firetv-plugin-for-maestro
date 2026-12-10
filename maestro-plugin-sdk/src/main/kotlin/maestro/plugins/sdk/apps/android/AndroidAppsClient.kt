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

package maestro.plugins.sdk.apps.android

import maestro.Maestro
import maestro.plugins.sdk.apps.AppsClient

/**
 * Android/FireOS apps client — contains Android-specific app interactions
 *
 * `getForegroundApp()` returns the fully-qualified activity class of the resumed activity
 * (or null when no signal is parseable). Same activity lookup the TV
 * commands use.
 */
class AndroidAppsClient internal constructor(
    maestro: Maestro,
) : AppsClient(maestro) {

    private companion object {
        // Matches "u0 <pkg>/<activity>" in ActivityManager output (userId 0, single-user).
        val ACTIVITY_MANAGER_REGEX = """u0 ([^/]+)/([^ ]+)""".toRegex()
    }

    override fun getForegroundApp(): String? {
        return listOf(
            "dumpsys activity activities" to ::parseActivityManager,
            "dumpsys window displays" to ::parseWindowManager,
            "dumpsys window" to ::parseWindowManager,
        )
            .asSequence()
            .map { (command, parser) ->
                val response = maestro.driver.shell(command).trim()
                parser(response)
            }
            .firstOrNull { !it.isNullOrBlank() }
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
