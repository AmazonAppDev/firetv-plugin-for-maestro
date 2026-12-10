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

package maestro.orchestra.yaml.junit

import maestro.orchestra.Command
import maestro.orchestra.MaestroCommand
import maestro.orchestra.yaml.YamlCommandReader
import org.junit.jupiter.api.extension.ExtensionContext
import org.junit.jupiter.api.extension.ParameterContext
import org.junit.jupiter.api.extension.ParameterResolver

class YamlCommandsExtension : ParameterResolver {
    private interface ListOfCommands : List<Command>

    override fun supportsParameter(
        parameterContext: ParameterContext,
        extensionContext: ExtensionContext,
    ): Boolean {
        val parameterizedType = parameterContext.parameter
            .parameterizedType.typeName.replace("? extends ", "")
        val supportedType = ListOfCommands::class.java
            .genericInterfaces.first().typeName
        return parameterizedType == supportedType
    }

    override fun resolveParameter(
        parameterContext: ParameterContext,
        extensionContext: ExtensionContext,
    ): Any {
        val yamlFileAnnotation = parameterContext.findAnnotation(YamlFile::class.java)
            .orElseThrow { IllegalArgumentException("No @YamlFile annotation found") }

        return YamlCommandReader.readCommands(YamlResourceFile(yamlFileAnnotation.name).path)
            .map(MaestroCommand::asCommand)
    }
}
