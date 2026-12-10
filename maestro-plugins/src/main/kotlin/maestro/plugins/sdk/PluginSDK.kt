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

package maestro.plugins.sdk

import maestro.plugins.sdk.apps.AppsClientInterface
import maestro.plugins.sdk.lifecycle.DeviceLifecycleClientInterface
import maestro.plugins.sdk.localization.LocalizationClientInterface
import maestro.plugins.sdk.logs.LogsClientInterface
import maestro.plugins.sdk.media.MediaClientInterface
import maestro.plugins.sdk.ui.UiClientInterface
import maestro.plugins.sdk.webcontent.WebContentClientInterface
import maestro.plugins.sdk.wifi.WifiClientInterface

interface PluginSDK {
    val ui: UiClientInterface
    val localization: LocalizationClientInterface
    val apps: AppsClientInterface
    val wifi: WifiClientInterface
    val lifecycle: DeviceLifecycleClientInterface
    val media: MediaClientInterface
    val webContent: WebContentClientInterface
    val logs: LogsClientInterface
}
