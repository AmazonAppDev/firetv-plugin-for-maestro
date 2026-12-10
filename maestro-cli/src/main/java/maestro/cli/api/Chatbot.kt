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

package maestro.cli.api

import com.fasterxml.jackson.annotation.JsonProperty

data class MessageRequest(
    @JsonProperty("sessionId") val sessionId: String,
    val context: List<ContentDetail>,
    val messages: List<ContentDetail>
)

data class ContentDetail(
    val type: String, // "text" or "image_url" for now
    val text: String? = null,
    val image_url: Base64Image? = null
)

data class Base64Image(
    val url: String,
    val detail: String,
)

data class MessageContent(
    val role: String,
    val content: List<ContentDetail> = emptyList(),
    val tool_calls: List<ToolCall>? = null,
    val tool_call_id: String? = null
)

data class ToolCall(
    val id: String,
    val function: ToolFunction
)

data class ToolFunction(
    val name: String,
    val arguments: String?,
)
