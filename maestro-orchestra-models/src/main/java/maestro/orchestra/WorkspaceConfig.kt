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

package maestro.orchestra

import com.fasterxml.jackson.annotation.JsonAnySetter
import com.fasterxml.jackson.annotation.JsonCreator

data class WorkspaceConfig(
    val flows: StringList? = null,
    val includeTags: StringList? = null,
    val excludeTags: StringList? = null,
    val executionOrder: ExecutionOrder? = null,
    val baselineBranch: String? = null,
    val notifications: MaestroNotificationConfiguration? = null,
    @Deprecated("not supported now by default on cloud") val disableRetries: Boolean = false,
    val platform: PlatformConfiguration? = PlatformConfiguration(
        android = PlatformConfiguration.AndroidConfiguration(disableAnimations = false),
        ios = PlatformConfiguration.IOSConfiguration(disableAnimations = false)
    ),
    val testOutputDir: String? = null,
) {

    data class MaestroNotificationConfiguration(
        val email: EmailConfig? = null,
        val slack: SlackConfig? = null,
    ) {
        data class EmailConfig(
            val recipients: List<String>,
            val enabled: Boolean = true,
            val onSuccess: Boolean = false,
        )

        data class SlackConfig(
            val channels: List<String>,
            val apiKey: String,
            val enabled: Boolean = true,
            val onSuccess: Boolean = false,
        )
    }

    data class PlatformConfiguration(
        val android: AndroidConfiguration? = null,
        val ios: IOSConfiguration? = null
    ) {
        data class AndroidConfiguration(
            val disableAnimations: Boolean = false,
        )

        data class IOSConfiguration(
            val disableAnimations: Boolean = false,
            val snapshotKeyHonorModalViews: Boolean? = null,
        )
    }

    @JsonAnySetter
    fun setOtherField(key: String, other: Any?) {
        // Do nothing
    }

    data class ExecutionOrder(
        val continueOnFailure: Boolean? = true,
        val flowsOrder: List<String> = emptyList()
    )

    class StringList : ArrayList<String>() {

        companion object {

            @Suppress("unused")
            @JvmStatic
            @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
            fun parse(string: String): StringList {
                return StringList().apply {
                    add(string)
                }
            }
        }
    }
}
