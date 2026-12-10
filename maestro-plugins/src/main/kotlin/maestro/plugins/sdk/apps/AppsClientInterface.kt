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

package maestro.plugins.sdk.apps

/**
 * Apps client — contains device app interactions
 * Access via context.pluginsdk.apps
 */
interface AppsClientInterface {

    /**
     * Returns the identifier of the app currently in the foreground, or null if none can be determined.
     *
     * - Android: the resumed activity's fully-qualified class (e.g.
     *   `com.amazon.tv.launcher.ui.HomeActivity_vNext`), with `mCurrentFocus` as a fallback.
     * - Vega: the manifest component id of the app with `state: FOREGROUND` AND `type: I` (e.g.
     *   `com.example.launcher.main`); the `type: I` filter excludes background services.
     */
    fun getForegroundApp(): String?
}
