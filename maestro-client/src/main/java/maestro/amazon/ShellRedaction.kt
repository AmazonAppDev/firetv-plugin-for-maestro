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

/**
 * Removes secrets from device shell command lines before they reach logs or error messages: the Wi-Fi password of the
 * plugin SDK's wifi clients and of hand-written commands of the same kind (`psk=...` for Vega's
 * `ace mw wifi_cli add_network`, the passphrase of Fire OS's `cmd wifi connect-network <ssid> <security> <passphrase>`).
 *
 * The command is split into shell words first, quotes and backslash escapes included, so text inside a quoted word
 * (a network name containing `psk=`, for example) can't shift what is redacted.
 */
object ShellRedaction {
    private const val REDACTED = "<redacted>"

    /** One shell word: double-quoted, single-quoted or escaped parts and plain characters; an unclosed quote runs on. */
    private val WORD = Regex("""(?:"(?:\\.|[^"\\])*"?|'[^']*'?|\\.?|[^\s"'\\])+""")

    private val WIFI_CONNECT = listOf("cmd", "wifi", "connect-network")

    fun redact(command: String): String {
        val words = WORD.findAll(command).toList()
        // What to hide, by word: a whole passphrase word wins over the value of a psk= word.
        val hidden = sortedMapOf<Int, IntRange>()
        for ((i, word) in words.withIndex()) {
            val passphrase = i + WIFI_CONNECT.size + 2
            if (words.subList(i, minOf(i + WIFI_CONNECT.size, words.size)).map { it.value } == WIFI_CONNECT &&
                passphrase < words.size && !words[passphrase].value.startsWith("-")
            ) {
                hidden[passphrase] = words[passphrase].range
            }
            if (word.value.startsWith("psk=") && word.value.length > "psk=".length) {
                hidden.putIfAbsent(i, (word.range.first + "psk=".length)..word.range.last)
            }
        }
        if (hidden.isEmpty()) return command
        val redacted = StringBuilder(command)
        for (range in hidden.values.reversed()) redacted.replace(range.first, range.last + 1, REDACTED)
        return redacted.toString()
    }
}
