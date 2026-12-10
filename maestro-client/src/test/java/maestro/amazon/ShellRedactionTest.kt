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

package maestro.amazon

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ShellRedactionTest {

    @Test
    fun `the Vega Wi-Fi password is redacted, including escaped quotes`() {
        assertEquals(
            "ace mw wifi_cli add_network ssid=\"Home \\\"5G\\\"\" psk=<redacted>",
            ShellRedaction.redact("ace mw wifi_cli add_network ssid=\"Home \\\"5G\\\"\" psk=\"p\\\"ass word\""),
        )
    }

    @Test
    fun `the Fire OS Wi-Fi password is redacted, the network and security type are kept`() {
        assertEquals(
            "cmd wifi connect-network \"Home\" \"wpa2\" <redacted>",
            ShellRedaction.redact("cmd wifi connect-network \"Home\" \"wpa2\" \"secret pass\""),
        )
    }

    @Test
    fun `a network name containing psk= and quotes doesn't shift the redaction`() {
        assertEquals(
            "ace mw wifi_cli add_network ssid=\"Cafe psk=\" psk=<redacted>",
            ShellRedaction.redact("ace mw wifi_cli add_network ssid=\"Cafe psk=\" psk=\"secret123\""),
        )
        assertEquals(
            "cmd wifi connect-network \"Cafe psk=\" \"wpa2\" <redacted>",
            ShellRedaction.redact("cmd wifi connect-network \"Cafe psk=\" \"wpa2\" \"secret123\""),
        )
    }

    @Test
    fun `hand-written forms are redacted too - unquoted, single-quoted, unclosed quotes`() {
        assertEquals("cmd wifi connect-network Home wpa2 <redacted> -m", ShellRedaction.redact("cmd wifi connect-network Home wpa2 hunter2 -m"))
        assertEquals("ace mw wifi_cli add_network ssid=Home psk=<redacted>", ShellRedaction.redact("ace mw wifi_cli add_network ssid=Home psk=hunter2"))
        assertEquals("add_network ssid='My Home' psk=<redacted>", ShellRedaction.redact("add_network ssid='My Home' psk='a b c'"))
        assertEquals("add_network psk=<redacted>", ShellRedaction.redact("add_network psk=\"abc def"))
        assertEquals("adb shell cmd wifi connect-network \"A\" wpa2 <redacted>", ShellRedaction.redact("adb shell cmd wifi connect-network \"A\" wpa2 p\\ w"))
    }

    @Test
    fun `other commands are unchanged, spacing included`() {
        assertEquals("vlcm list", ShellRedaction.redact("vlcm list"))
        assertEquals("echo  \"a psk=b\"\tx", ShellRedaction.redact("echo  \"a psk=b\"\tx"))
        assertEquals("cmd wifi connect-network Guest open -m", ShellRedaction.redact("cmd wifi connect-network Guest open -m"))
    }
}
