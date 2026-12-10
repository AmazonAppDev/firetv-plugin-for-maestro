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

/**
 * Shared log pattern matching utility used by AssertLogs handlers.
 */
object LogMatchUtils {

    /**
     * Count matches using a pre-compiled Regex or plain string indexOf.
     * Callers should compile the regex once before the retry loop.
     */
    fun countMatches(logText: String, pattern: String, compiledRegex: Regex?): Int {
        return if (compiledRegex != null) {
            compiledRegex.findAll(logText).count()
        } else {
            var count = 0
            var startIndex = 0
            while (true) {
                val index = logText.indexOf(pattern, startIndex)
                if (index < 0) break
                count++
                startIndex = index + pattern.length
            }
            count
        }
    }
}
