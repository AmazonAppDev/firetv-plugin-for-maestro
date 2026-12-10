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

package maestro.device.util

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

@JsonIgnoreProperties(ignoreUnknown = true)
data class SimctlList(
    val devicetypes: List<DeviceType>,
    val runtimes: List<Runtime>,
    val devices: Map<String, List<Device>>,
    val pairs: Map<String, Pair>,
) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    data class DeviceType(
        val identifier: String,
        val name: String,
        val bundlePath: String,
        val productFamily: String,
        val maxRuntimeVersion: Long?,
        val maxRuntimeVersionString: String?,
        val minRuntimeVersion: Long?,
        val minRuntimeVersionString: String?,
        val modelIdentifier: String?,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class Runtime(
        val bundlePath: String,
        val buildversion: String,
        val platform: String?,
        val runtimeRoot: String,
        val identifier: String,
        val version: String,
        val isInternal: Boolean,
        val isAvailable: Boolean,
        val name: String,
        val supportedDeviceTypes: List<DeviceType>,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class Device(
        val name: String,
        val dataPath: String?,
        val logPath: String?,
        val udid: String,
        val isAvailable: Boolean,
        val deviceTypeIdentifier: String?,
        val state: String,
        val availabilityError: String?,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class Pair(
        val watch: Device,
        val phone: Device,
        val state: String,
    )
}
