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

import maestro.ai.cloud.ApiClient
import maestro.ai.cloud.Defect

object Prediction {
    private val apiClient = ApiClient()

    suspend fun findDefects(
        apiKey: String,
        screen: ByteArray,
    ): List<Defect> {
        val response = apiClient.findDefects(apiKey, screen)

        return response.defects
    }

    suspend fun performAssertion(
        apiKey: String,
        screen: ByteArray,
        assertion: String,
    ): Defect? {
        val response = apiClient.findDefects(apiKey, screen, assertion)

        return response.defects.firstOrNull()
    }

    suspend fun extractText(
        apiKey: String,
        query: String,
        screen: ByteArray,
    ): String {
        val response = apiClient.extractTextWithAi(apiKey, query, screen)

        return response.text
    }
}