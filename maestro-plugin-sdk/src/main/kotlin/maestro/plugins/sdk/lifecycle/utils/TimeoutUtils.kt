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

package maestro.plugins.sdk.lifecycle.utils

/**
 * Internal timeout-budget helper used by DeviceLifecycleClient implementations.
 */
internal object TimeoutUtils {

    /**
     * Returns the remaining budget (timeoutMs minus elapsed since startTime), or throws
     * RuntimeException if the budget is already exhausted.
     */
    fun remainingOrThrow(timeoutMs: Long, startTime: Long, phase: String): Long {
        val remaining = timeoutMs - (System.currentTimeMillis() - startTime)
        if (remaining <= 0) {
            throw RuntimeException("Timeout expired before $phase")
        }
        return remaining
    }
}
