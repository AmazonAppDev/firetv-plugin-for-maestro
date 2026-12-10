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

package maestro.utils

interface Insights {

    fun report(insight: Insight)

    fun onInsightsUpdated(callback: (Insight) -> Unit)

    fun unregisterListener(callback: (Insight) -> Unit)
}

object NoopInsights: Insights {

    override fun report(insight: Insight) {
        /* no-op */
    }

    override fun onInsightsUpdated(callback: (Insight) -> Unit) {
        /* no-op */
    }

    override fun unregisterListener(callback: (Insight) -> Unit) {
        /* no-op */
    }

}


data class Insight(
    val message: String,
    val level: Level
) {
    enum class Level {
        WARNING,
        INFO,
        NONE
    }
}