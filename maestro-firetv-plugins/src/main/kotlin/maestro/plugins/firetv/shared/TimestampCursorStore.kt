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
 * Shared timestamp cursor between ClearLogs and AssertLogs plugins.
 * Thread-safe via @Volatile since Orchestra executes commands sequentially.
 *
 * Lifecycle:
 * - clearLogs sets the cursor to the device's current time
 * - assertLogs reads the cursor to scope log searches
 * - Between test files, the cursor carries over (singleton). Most tests call
 *   clearLogs at the start which resets it. If no clearLogs is called,
 *   assertLogs searches the full log (cursor is null).
 */
object TimestampCursorStore {
    @Volatile
    var cursor: String? = null

    fun set(timestamp: String) { cursor = timestamp }
    fun get(): String? = cursor
}
