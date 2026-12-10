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

package maestro.ai.openai

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import maestro.ai.common.Base64Image

@Serializable
data class ChatCompletionRequest(
    val model: String,
    val messages: List<MessageContent>,
    val temperature: Float,
    @SerialName("max_tokens") val maxTokens: Int,
    @SerialName("response_format") val responseFormat: ResponseFormat?,
    val seed: Int,
)

@Serializable
class ResponseFormat(
    val type: String,
    @SerialName("json_schema") val jsonSchema: JsonObject,
)

@Serializable
data class MessageContent(
    val role: String,
    val content: List<ContentDetail>,
)

@Serializable
data class ContentDetail(
    val type: String,
    val text: String? = null,
    @SerialName("image_url") val imageUrl: Base64Image? = null,
)
