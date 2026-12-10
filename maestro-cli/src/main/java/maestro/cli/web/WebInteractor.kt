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

package maestro.cli.web

import maestro.cli.util.FileUtils.isWebFlow
import maestro.orchestra.yaml.YamlCommandReader
import java.io.File

object WebInteractor {

    fun createManifestFromWorkspace(workspaceFile: File): File? {
        val appId = inferAppId(workspaceFile) ?: return null

        val manifest = """
            {
                "url": "$appId"
            }
        """.trimIndent()

        val manifestFile = File.createTempFile("manifest", ".json")
        manifestFile.writeText(manifest)
        return manifestFile
    }

    private fun inferAppId(file: File): String? {
        if (file.isDirectory) {
            return file.listFiles()
                ?.firstNotNullOfOrNull { inferAppId(it) }
        }

        if (!file.isWebFlow()) {
            return null
        }

        return file.readText()
            .let { YamlCommandReader.readConfig(file.toPath()) }
            .appId
    }

}