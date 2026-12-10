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

package maestro.utils

import java.io.Closeable
import java.io.File
import java.nio.file.Files

// creates temporary files and directories and makes sure they get disposed
class TempFileHandler: Closeable {
    val tempFiles = mutableListOf<File>()

    fun createTempFile(prefix: String? = null, suffix: String? = null): File {
        val file = Files.createTempFile(prefix, suffix).toFile()
        file.deleteOnExit()
        tempFiles.add(file)
        return file
    }

    fun createTempDirectory(prefix: String? = null): File {
        val file = Files.createTempDirectory(prefix).toFile()
        file.deleteOnExit()
        tempFiles.add(file)
        return file
    }

    override fun close() {
        tempFiles.forEach {
            try {
                // if it's a directory, recursively clean it up
                it.deleteRecursively()
            } catch (_: Exception) {
            }
        }
    }

    // add a file for deletion
    fun addFile(logsFile: File) {
        tempFiles.add(logsFile)
    }
}