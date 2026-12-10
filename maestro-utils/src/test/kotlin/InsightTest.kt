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

import maestro.utils.Insight
import maestro.utils.CliInsights
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CliInsightsTest {

    @Test
    fun `report should update insight and notify listeners`() {
        val insight = Insight("Test message", Insight.Level.INFO)
        var notifiedInsight: Insight? = null

        CliInsights.onInsightsUpdated { notifiedInsight = it }
        CliInsights.report(insight)

        assertEquals(insight, notifiedInsight)
    }

    @Test
    fun `onInsightsUpdated should add a listener`() {
        val insight = Insight("Test message", Insight.Level.INFO)
        var notified = false

        CliInsights.onInsightsUpdated { notified = true }
        CliInsights.report(insight)

        assertTrue(notified)
    }

    @Test
    fun `unregisterListener should remove a listener`() {
        val insight = Insight("Test message", Insight.Level.INFO)
        var notified = false
        val listener: (Insight) -> Unit = { notified = true }

        CliInsights.onInsightsUpdated(listener)
        CliInsights.unregisterListener(listener)
        CliInsights.report(insight)

        assertTrue(!notified)
    }
}