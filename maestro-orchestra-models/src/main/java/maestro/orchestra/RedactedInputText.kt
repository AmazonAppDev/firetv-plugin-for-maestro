/*
 * Copyright Amazon.com, Inc. or its affiliates. All Rights Reserved.
 * SPDX-License-Identifier: Apache-2.0
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package maestro.orchestra

import com.fasterxml.jackson.core.JsonGenerator
import com.fasterxml.jackson.databind.JsonSerializer
import com.fasterxml.jackson.databind.SerializerProvider
import com.fasterxml.jackson.databind.annotation.JsonSerialize

/**
 * Security hardening: typed text never reaches logs or debug output.
 *
 * Masks user-typed text so a credential typed via `inputText` never persists in cleartext in
 * the debug-report `commands-*.json`. Applied as a Jackson mix-in registered ONLY on the
 * debug-report ObjectMapper (see TestDebugReporter), so the in-memory value is untouched and
 * the driver still types the real text; no other serialization path is affected.
 */
class RedactedTextSerializer : JsonSerializer<String>() {
    override fun serialize(value: String, gen: JsonGenerator, serializers: SerializerProvider) {
        gen.writeString("(${value.length} chars)")
    }
}

abstract class RedactedInputTextMixin {
    @get:JsonSerialize(using = RedactedTextSerializer::class)
    abstract val text: String
}
