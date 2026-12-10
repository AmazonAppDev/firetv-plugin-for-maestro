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

package maestro.amazon.vega.methods

import maestro.amazon.vega.JsonRPCClient
import maestro.amazon.vega.JsonRPCException
import maestro.amazon.vega.VDAClient
import maestro.amazon.vega.VegaConstants
import org.slf4j.LoggerFactory

/**
 * Keyboard operations: hideKeyboard, isKeyboardVisible, isUnicodeInputSupported.
 */
class VegaKeyboardOperations(
    private val vdaClient: VDAClient,
    private val jsonRpc: JsonRPCClient,
    private val ensureOpen: () -> Unit
) {

    fun hideKeyboard() {
        ensureOpen()
        if (!checkKeyboardVisible()) return
        LOGGER.info("Hiding keyboard via BACK key press")
        vdaClient.shell("${VegaConstants.BUTTON_PRESS_CMD} ${VegaConstants.KeyCodes.BACK}")
    }

    fun isKeyboardVisible(): Boolean {
        ensureOpen()
        return checkKeyboardVisible()
    }

    private fun checkKeyboardVisible(): Boolean {
        return try {
            val hierarchy = jsonRpc.call("getPageSource", null)?.toString() ?: return false
            VegaConstants.XmlPatterns.KEYBOARD_INDICATOR_PATTERN.containsMatchIn(hierarchy)
        } catch (e: JsonRPCException) {
            LOGGER.warn("Failed to check keyboard visibility: ${e.message}")
            false
        }
    }

    /**
     * Device-verified false: send_text accepts non-ASCII text but types nothing, while still printing
     * its success ack — so a flow would pass having entered nothing. Declaring false routes non-ASCII
     * to Orchestra's UnicodeNotSupportedError, matching AndroidDriver.
     */
    fun isUnicodeInputSupported(): Boolean {
        ensureOpen()
        return false
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger(VegaKeyboardOperations::class.java)
    }
}
