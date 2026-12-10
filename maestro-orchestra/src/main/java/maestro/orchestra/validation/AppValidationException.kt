/*
 *
 *  Copyright (c) 2022 mobile.dev inc.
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

sealed class AppValidationException(message: String) : RuntimeException(message) {
    class MissingAppSource : AppValidationException("Missing required parameter for option '--app-file' or '--app-binary-id'")
    class UnrecognizedAppFile : AppValidationException("Could not determine platform. Provide a valid --app-file or --app-binary-id.")
    class AppBinaryNotFound(val appBinaryId: String) : AppValidationException("App binary '$appBinaryId' not found. Check your --app-binary-id.")
    class UnsupportedPlatform(val platform: String) : AppValidationException("Unsupported platform '$platform' returned by server. Please update your CLI.")
    class AppBinaryFetchError(val statusCode: Int?) : AppValidationException("Failed to fetch app binary info. Status code: $statusCode")
    class IncompatibleIOSVersion(val appMinVersion: String, val deviceOsVersion: Int) : AppValidationException("App requires iOS $appMinVersion but device is configured for iOS $deviceOsVersion. Set --device-os to a compatible version.")
}
