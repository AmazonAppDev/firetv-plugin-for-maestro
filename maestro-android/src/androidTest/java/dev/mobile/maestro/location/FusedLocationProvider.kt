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

package dev.mobile.maestro.location

import android.location.Location
import com.google.android.gms.location.FusedLocationProviderClient

class FusedLocationProvider(
    private val fusedLocationProviderClient: FusedLocationProviderClient
): MockLocationProvider {

    companion object {
        private const val PROVIDER_NAME = "fused"
        private val TAG = FusedLocationProvider::class.java.name
    }

    override fun setLocation(location: Location) {
        fusedLocationProviderClient.setMockLocation(location)
    }

    override fun enable() {
        fusedLocationProviderClient.setMockMode(true)
    }

    override fun disable() {
        fusedLocationProviderClient.setMockMode(false)
    }

    override fun getProviderName(): String {
        return PROVIDER_NAME
    }
}