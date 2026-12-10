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

package maestro.plugins.sdk.webcontent

/**
 * Web content client — installs the profile through which the Fire TV driver reads browser pages into the hierarchy.
 * Access via context.pluginsdk.webContent
 */
interface WebContentClientInterface {
    /**
     * Installs the profile file at [profilePath] as the web content profile of the active device, or removes the
     * installed one with `null`. A relative path is resolved against the working directory.
     */
    fun configure(profilePath: String?)
}
