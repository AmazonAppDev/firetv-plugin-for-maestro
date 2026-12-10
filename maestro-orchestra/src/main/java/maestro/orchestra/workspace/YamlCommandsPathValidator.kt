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

package maestro.orchestra.workspace

import maestro.orchestra.error.ValidationError
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

object YamlCommandsPathValidator {

    fun validatePathsExistInWorkspace(input: Set<Path>, flowFile: Path, pathStrings: List<String>) {
        pathStrings.forEach {
            val exists = validateInsideWorkspace(input, it)
            if (!exists) {
                throw ValidationError("The File \"${Paths.get(it).fileName}\" referenced in flow file: $flowFile not found in workspace")
            }
        }
    }

    private fun validateInsideWorkspace(workspace: Set<Path>, pathString: String): Boolean {
        val mediaPath = workspace.firstNotNullOfOrNull { it.resolve(it.fileSystem.getPath(pathString)) }
        return workspace.any { Files.walk(it).anyMatch { path -> path.fileName == mediaPath?.fileName } }
    }
}
