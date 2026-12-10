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

package maestro.amazon.vega

import org.slf4j.LoggerFactory

/**
 * Shared utility for querying the logical display size from Automation Toolkit.
 */
object VegaDisplayUtils {

    private val LOGGER = LoggerFactory.getLogger(VegaDisplayUtils::class.java)

    /**
     * Queries the logical display size via JSON-RPC `getDisplaySize`.
     * Falls back to defaults when the call fails or returns an unexpected format.
     *
     * @return (width, height) in pixels
     */
    fun getDisplaySize(jsonRpc: JsonRPCClient): Pair<Int, Int> {
        return tryGetDisplaySize(jsonRpc)
            ?: (VegaConstants.Display.DEFAULT_WIDTH to VegaConstants.Display.DEFAULT_HEIGHT)
    }

    /**
     * Queries the logical display size via JSON-RPC `getDisplaySize`, returning null when the call
     * fails or returns an unexpected format so callers can distinguish a real read from a fallback.
     *
     * @return (width, height) in pixels, or null if unavailable
     */
    fun tryGetDisplaySize(jsonRpc: JsonRPCClient): Pair<Int, Int>? {
        return try {
            parseDisplaySize(jsonRpc.call("getDisplaySize"))
        } catch (e: JsonRPCException) {
            LOGGER.warn("Failed to get display size: ${e.message}")
            null
        }
    }

    private fun parseDisplaySize(result: Any?): Pair<Int, Int>? {
        if (result == null) {
            LOGGER.warn("getDisplaySize returned null")
            return null
        }
        val parts = result.toString()
            .removeSurrounding("[", "]")
            .split(",")
            .mapNotNull { it.trim().toIntOrNull() }

        return if (parts.size == 2) {
            parts[0] to parts[1]
        } else {
            LOGGER.warn("getDisplaySize returned unexpected format: $result")
            null
        }
    }
}
