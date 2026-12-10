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

package maestro.ai

import maestro.ai.cloud.Defect
import maestro.ai.Prediction

class CloudAIPredictionEngine(private val apiKey: String) : AIPredictionEngine {
    override suspend fun findDefects(screen: ByteArray): List<Defect> {
        return Prediction.findDefects(apiKey, screen)
    }

    override suspend fun performAssertion(screen: ByteArray, assertion: String): Defect? {
        return Prediction.performAssertion(apiKey, screen, assertion)
    }

    override suspend fun extractText(screen: ByteArray, query: String): String {
        return Prediction.extractText(apiKey, query, screen)
    }
}
