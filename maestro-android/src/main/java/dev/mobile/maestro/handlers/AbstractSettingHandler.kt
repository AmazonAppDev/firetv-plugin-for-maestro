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

package dev.mobile.maestro.handlers

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log

abstract class AbstractSettingHandler(private val context: Context, private val permissions: List<String>) {
    protected fun hasPermissions(): Boolean {
        for (p in permissions) {
            if (context.checkCallingOrSelfPermission(p) != PackageManager.PERMISSION_GRANTED) {
                val logMessage = String.format(
                    "The permission %s is not set. Cannot change state of %s.",
                    p, settingDescription
                )
                Log.e(TAG, logMessage)
                return false
            }
        }
        return true
    }

    abstract fun setState(state: Boolean): Boolean
    abstract val settingDescription: String

    companion object {
        private const val TAG = "Maestro"
    }
}