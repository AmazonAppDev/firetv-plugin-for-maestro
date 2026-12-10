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

package maestro.plugins.firetv.assertlogs.android_impl

import maestro.plugins.firetv.assertlogs.AssertLogsData
import maestro.plugins.firetv.assertlogs.BaseAssertLogsHandler

/**
 * Android implementation: uses logcat -d with optional -T timestamp scoping.
 */
class AndroidAssertLogsHandler : BaseAssertLogsHandler() {

    override val platformName = "Android"

    override fun buildCommand(commandData: AssertLogsData, cursor: String?): String {
        val parts = mutableListOf("logcat", "-d")

        cursor?.let {
            parts.add("-T")
            parts.add("'$it'")
        }

        if (commandData.streamOptions.isNotEmpty()) {
            parts.add(commandData.streamOptions)
        }

        return parts.joinToString(" ")
    }
}
