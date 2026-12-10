/*
 *
 *  Copyright (c) 2022 mobile.dev inc.
 *  Modifications Copyright Amazon.com, Inc. or its affiliates. All Rights Reserved.
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 *
 *
 */

package maestro.orchestra.validation

import maestro.device.Platform
import java.io.File
import maestro.device.DeviceSpec

/**
 * Validates and resolves app metadata from a local file, a remote binary ID, or a web manifest.
 *
 * Dependencies are injected as functions so this class stays free of CLI/API-specific types.
 *
 * @param appFileValidator validates a local app file and returns its metadata, or null if unrecognized
 * @param appBinaryInfoProvider fetches app binary info from a remote server by binary ID. Returns a Triple of (appBinaryId, platform, appId).
 * @param webManifestProvider provides a web manifest file for web flows
 * @param iosMinOSVersionProvider extracts the minimum OS version from an iOS app binary file
 */
class AppValidator(
    private val appFileValidator: (File) -> AppMetadata?,
    private val appBinaryInfoProvider: ((String) -> AppBinaryInfoResult)? = null,
    private val webManifestProvider: (() -> File?)? = null,
    private val iosMinOSVersionProvider: ((File) -> IosMinOSVersion?)? = null,
) {

    data class AppBinaryInfoResult(
        val appBinaryId: String,
        val platform: String,
        val appId: String,
    )

    data class IosMinOSVersion(val major: Int, val full: String)

    fun validate(appFile: File?, appBinaryId: String?): AppMetadata {
        return when {
            appFile != null -> validateLocalAppFile(appFile)
            appBinaryId != null -> validateAppBinaryId(appBinaryId)
            webManifestProvider != null -> validateWebManifest()
            else -> throw AppValidationException.MissingAppSource()
        }
    }

    private fun validateLocalAppFile(appFile: File): AppMetadata {
        return appFileValidator(appFile)
            ?: throw AppValidationException.UnrecognizedAppFile()
    }

    private fun validateAppBinaryId(appBinaryId: String): AppMetadata {
        val provider = appBinaryInfoProvider
            ?: throw AppValidationException.MissingAppSource()

        val info = provider(appBinaryId)

        val platform = try {
            Platform.fromString(info.platform)
        } catch (e: IllegalArgumentException) {
            throw AppValidationException.UnsupportedPlatform(info.platform)
        }

        return AppBinaryResponse(
            appBinaryId = appBinaryId,
            appId = info.appId,
            remotePlatform = platform,
        )
    }

    private fun validateWebManifest(): AppMetadata {
        val manifest = webManifestProvider?.invoke()
        return manifest?.let { appFileValidator(it) }
            ?: throw AppValidationException.UnrecognizedAppFile()
    }

    fun validateDeviceCompatibility(
      appFile: File?,
      deviceSpec: DeviceSpec,
    ) {
        when (deviceSpec.platform) {
            Platform.IOS -> {
                if (appFile == null) return
                val minOSVersion = iosMinOSVersionProvider?.invoke(appFile) ?: return
                if (minOSVersion.major > deviceSpec.osVersion) {
                    throw AppValidationException.IncompatibleIOSVersion(
                        appMinVersion = minOSVersion.full,
                        deviceOsVersion = deviceSpec.osVersion,
                    )
                }
            }
            Platform.ANDROID -> return
            Platform.WEB -> return
            // Vega is provisioned via VegaSessionManager and does not reach app validation.
            Platform.VEGA -> throw UnsupportedOperationException("App validation is not yet implemented for Vega")
        }
    }
}

data class AppBinaryResponse(
    val appBinaryId: String,
    val appId: String,
    val remotePlatform: Platform,
) : AppMetadata(
    name = appId,
    appIdentifier = appId,
    platform = remotePlatform,
    internalVersion = "",
    version = "",
)
