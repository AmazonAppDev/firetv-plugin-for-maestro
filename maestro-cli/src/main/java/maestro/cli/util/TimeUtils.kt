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

package maestro.cli.util

import kotlin.math.roundToLong
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

object TimeUtils {

    fun durationInSeconds(startTimeInMillis: Long?, endTimeInMillis: Long?): Duration {
        if (startTimeInMillis == null || endTimeInMillis == null) return Duration.ZERO
        return ((endTimeInMillis - startTimeInMillis) / 1000f).roundToLong().seconds
    }

    fun durationInSeconds(durationInMillis: Long): Duration {
        return ((durationInMillis) / 1000f).roundToLong().seconds
    }
}