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

package maestro.plugins.sdk.wifi.utils

/**
 * Internal shell-escaping helper used by WifiClient impls for WiFi credentials.
 */
internal object ShellUtils {

    /**
     * Escapes shell metacharacters so a value can be safely interpolated inside a
     * double-quoted argument. Without this, characters like `$`, `"`, `` ` ``, and `\`
     * are interpreted by the device shell.
     */
    fun escapeForShell(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\$", "\\\$")
            .replace("`", "\\`")
    }
}
