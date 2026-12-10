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

package maestro.device.serialization

import com.fasterxml.jackson.core.JsonGenerator
import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.databind.DeserializationContext
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.SerializerProvider
import com.fasterxml.jackson.databind.deser.std.StdDeserializer
import com.fasterxml.jackson.databind.ser.std.StdSerializer
import maestro.device.Platform
import maestro.device.locale.DeviceLocale

class DeviceLocaleSerializer : StdSerializer<DeviceLocale>(DeviceLocale::class.java) {
  override fun serialize(value: DeviceLocale, gen: JsonGenerator, provider: SerializerProvider) {
    gen.writeStartObject()
    gen.writeStringField("code", value.code)
    gen.writeStringField("platform", value.platform.name)
    gen.writeEndObject()
  }
}

class DeviceLocaleDeserializer : StdDeserializer<DeviceLocale>(DeviceLocale::class.java) {
  override fun deserialize(p: JsonParser, ctxt: DeserializationContext): DeviceLocale {
    val node = p.codec.readTree<JsonNode>(p)
    val code = node.get("code").asText()
    val platform = Platform.valueOf(node.get("platform").asText())
    return DeviceLocale.fromString(code, platform)
  }
}
