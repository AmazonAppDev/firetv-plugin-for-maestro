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

import maestro.Maestro
import maestro.plugins.PlatformType
import maestro.plugins.sdk.apps.AppsClientInterface
import maestro.plugins.sdk.apps.android.AndroidAppsClient
import maestro.plugins.sdk.apps.vega.VegaAppsClient
import maestro.plugins.sdk.lifecycle.DeviceLifecycleClientInterface
import maestro.plugins.sdk.lifecycle.android.AndroidDeviceLifecycleClient
import maestro.plugins.sdk.lifecycle.vega.VegaDeviceLifecycleClient
import maestro.plugins.sdk.localization.LocalizationClient
import maestro.plugins.sdk.localization.LocalizationClientInterface
import maestro.plugins.sdk.localization.android.AndroidLocalizationClient
import maestro.plugins.sdk.localization.vega.VegaLocalizationClient
import maestro.plugins.sdk.logs.LogsClientInterface
import maestro.plugins.sdk.logs.android.AndroidLogsClient
import maestro.plugins.sdk.logs.vega.VegaLogsClient
import maestro.plugins.sdk.media.MediaClientInterface
import maestro.plugins.sdk.media.android.AndroidMediaClient
import maestro.plugins.sdk.media.vega.VegaMediaClient
import maestro.plugins.sdk.ui.UiClient
import maestro.plugins.sdk.ui.UiClientInterface
import maestro.plugins.sdk.webcontent.WebContentClient
import maestro.plugins.sdk.webcontent.WebContentClientInterface
import maestro.plugins.sdk.wifi.WifiClientInterface
import maestro.plugins.sdk.wifi.android.AndroidWifiClient
import maestro.plugins.sdk.wifi.vega.VegaWifiClient

/**
 * Concrete implementation of [PluginSDK] — the single entry point for all client modules.
 *
 * To add a new client module (e.g., DeviceClient, LogClient):
 *   1. Define the interface in maestro-plugins (e.g., DeviceClientInterface in plugins/sdk/client/)
 *   2. Add the property to the PluginSDK interface
 *   3. Implement the client class in maestro-plugin-sdk (e.g., plugins/sdk/client/DeviceClient.kt)
 *   4. Add the lazy property here
 *
 * No changes needed in Orchestra or PluginExecutionContext — they already pass this object through.
 */
class MaestroPluginSDK(
    private val maestro: Maestro,
) : PluginSDK {
    override val ui: UiClientInterface by lazy { UiClient(maestro) }

    override val localization: LocalizationClientInterface by lazy {
        when (PlatformType.resolve(maestro.driver)) {
            PlatformType.ANDROID -> AndroidLocalizationClient(maestro)
            PlatformType.VEGA -> VegaLocalizationClient(maestro)
            else -> LocalizationClient(maestro)
        }
    }

    override val apps: AppsClientInterface by lazy {
        when (PlatformType.resolve(maestro.driver)) {
            PlatformType.ANDROID -> AndroidAppsClient(maestro)
            PlatformType.VEGA -> VegaAppsClient(maestro)
            else -> throw UnsupportedOperationException(
                "No apps client for ${maestro.driver::class.simpleName}"
            )
        }
    }

    override val wifi: WifiClientInterface by lazy {
        when (PlatformType.resolve(maestro.driver)) {
            PlatformType.ANDROID -> AndroidWifiClient(maestro)
            PlatformType.VEGA -> VegaWifiClient(maestro)
            else -> throw UnsupportedOperationException(
                "No wifi client for ${maestro.driver::class.simpleName}"
            )
        }
    }

    override val lifecycle: DeviceLifecycleClientInterface by lazy {
        when (PlatformType.resolve(maestro.driver)) {
            PlatformType.ANDROID -> AndroidDeviceLifecycleClient(maestro)
            PlatformType.VEGA -> VegaDeviceLifecycleClient(maestro)
            else -> throw UnsupportedOperationException(
                "No device lifecycle client for ${maestro.driver::class.simpleName}"
            )
        }
    }

    override val media: MediaClientInterface by lazy {
        when (PlatformType.resolve(maestro.driver)) {
            PlatformType.ANDROID -> AndroidMediaClient(maestro)
            PlatformType.VEGA -> VegaMediaClient(maestro)
            else -> throw UnsupportedOperationException(
                "No media client for ${maestro.driver::class.simpleName}"
            )
        }
    }

    // No platform switch: Driver.configureWebContent answers for the platforms without web content support.
    override val webContent: WebContentClientInterface by lazy { WebContentClient(maestro) }

    override val logs: LogsClientInterface by lazy {
        when (PlatformType.resolve(maestro.driver)) {
            PlatformType.ANDROID -> AndroidLogsClient(maestro)
            PlatformType.VEGA -> VegaLogsClient(maestro)
            else -> throw UnsupportedOperationException(
                "No logs client for ${maestro.driver::class.simpleName}"
            )
        }
    }
}
