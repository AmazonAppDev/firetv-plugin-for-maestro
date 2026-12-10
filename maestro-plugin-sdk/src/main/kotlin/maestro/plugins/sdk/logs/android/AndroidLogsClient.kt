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

package maestro.plugins.sdk.logs.android

import maestro.Maestro
import maestro.plugins.sdk.logs.LogsClientInterface
import maestro.plugins.sdk.logs.LogsClientInterface.Companion.MAX_BUFFER_SIZE_KB
import maestro.plugins.sdk.logs.LogsClientInterface.Companion.MIN_BUFFER_SIZE_KB
import org.slf4j.LoggerFactory

/**
 * Android/FireOS logs client — logd's ring buffer size. Every set is checked by reading the size back.
 */
class AndroidLogsClient internal constructor(
    private val maestro: Maestro,
) : LogsClientInterface {

    private val logger = LoggerFactory.getLogger(AndroidLogsClient::class.java)

    private companion object {
        // No -b: only the default buffers, which `logcat -d` reads.
        const val SET_BUFFER_SIZE = "logcat -G %dK 2>&1"
        const val GET_MAIN_BUFFER_SIZE = "logcat -b main -g"

        // "256 KiB" from Fire OS 8, "256Kb" before.
        val RING_BUFFER_SIZE_REGEX = """ring buffer is (\d+)\s*([KM]?)i?b""".toRegex(RegexOption.IGNORE_CASE)
    }

    override fun setBufferSize(sizeKb: Int) {
        require(sizeKb in MIN_BUFFER_SIZE_KB..MAX_BUFFER_SIZE_KB) {
            "Log buffer size must be $MIN_BUFFER_SIZE_KB to $MAX_BUFFER_SIZE_KB KB, got $sizeKb"
        }

        val output = maestro.driver.shell(SET_BUFFER_SIZE.format(sizeKb)).trim()

        // logcat -g reports whole MB from 1 MB up.
        val expectedKb = if (sizeKb >= 1024) sizeKb / 1024 * 1024 else sizeKb
        val actualKb = getBufferSize()
        if (actualKb != expectedKb) {
            val detail = if (output.isNotEmpty()) ": $output" else ""
            throw RuntimeException("Log buffer size is $actualKb KB after setting $sizeKb KB$detail")
        }
        logger.info("Log buffer size set to $sizeKb KB")
    }

    override fun getBufferSize(): Int {
        val output = maestro.driver.shell(GET_MAIN_BUFFER_SIZE)
        val match = RING_BUFFER_SIZE_REGEX.find(output)
            ?: throw RuntimeException("Unrecognized `$GET_MAIN_BUFFER_SIZE` output: $output")
        val (value, unit) = match.destructured
        return when (unit.uppercase()) {
            "M" -> value.toInt() * 1024
            "K" -> value.toInt()
            else -> value.toInt() / 1024
        }
    }
}
