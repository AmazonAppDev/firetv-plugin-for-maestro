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
import android.location.LocationManager

class LocationManagerProvider(
    private val locationManager: LocationManager,
    private val name: String,
    private val requiresNetwork: Boolean,
    private val requiresCell: Boolean,
    private val requiresSatellite: Boolean,
    private val hasMonetaryCost: Boolean,
    private val supportsAltitude: Boolean,
    private val supportsSpeed: Boolean,
    private val supportsBearing: Boolean,
    private val powerRequirement: Int,
    private val accuracy: Int
) : MockLocationProvider {

    override fun setLocation(location: Location) {
        locationManager.setTestProviderLocation(name, location)
    }

    override fun enable() {
        locationManager.addTestProvider(
            name,
            requiresNetwork,
            requiresSatellite,
            requiresCell,
            hasMonetaryCost,
            supportsAltitude,
            supportsSpeed,
            supportsBearing,
            powerRequirement,
            accuracy
        )
        locationManager.setTestProviderEnabled(name, true)
    }

    override fun disable() {
        locationManager.setTestProviderEnabled(name, false)
        locationManager.removeTestProvider(name)
    }

    override fun getProviderName(): String {
        return name
    }
}