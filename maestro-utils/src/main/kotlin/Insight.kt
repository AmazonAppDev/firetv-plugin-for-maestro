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

object CliInsights: Insights {

    private var insight: Insight = Insight("", Insight.Level.NONE)
    private val listeners = mutableListOf<(Insight) -> Unit>()

    override fun report(insight: Insight) {
        CliInsights.insight = insight
        listeners.forEach { it.invoke(insight) }
    }

    override fun onInsightsUpdated(callback: (Insight) -> Unit) {
        listeners.add(callback)
    }

    override fun unregisterListener(callback: (Insight) -> Unit) {
        listeners.remove(callback)
    }
}
