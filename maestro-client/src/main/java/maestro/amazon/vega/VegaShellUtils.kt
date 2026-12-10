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

/**
 * Shared shell argument utilities for Vega operations.
 *
 * VDA shell commands are constructed via string interpolation and passed to a remote
 * shell interpreter. Any user-supplied value (e.g., app IDs, file paths, text) must
 * be sanitized before interpolation to prevent command injection.
 */
object VegaShellUtils {

    /**
     * Validates that [value] looks like a valid package identifier.
     *
     * Package IDs are dot-separated segments (e.g., `com.amazon.example.app`).
     * Each segment starts with a letter and contains only letters, digits, or underscores.
     * At least two segments are required (e.g., `com.example`).
     *
     * @throws IllegalArgumentException if the value doesn't match expected format.
     */
    fun requireSafePackageId(value: String) {
        require(VegaConstants.Validation.PACKAGE_ID_PATTERN.matches(value)) {
            "Invalid package/component ID: '$value'. " +
            "Expected dot-separated segments (e.g., com.amazon.example), " +
            "each starting with a letter."
        }
    }

    /**
     * Wraps [value] in single quotes for safe use as one shell argument, closing and reopening the
     * quote around any embedded `'` (`it's` -> `'it'\''s'`). Needed for arbitrary text like typed input.
     */
    fun singleQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}
