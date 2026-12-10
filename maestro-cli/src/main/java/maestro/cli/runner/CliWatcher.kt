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

package maestro.cli.runner

import java.io.InputStream
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

internal object CliWatcher {

    fun waitForFileChangeOrEnter(fileWatcher: FileWatcher, files: List<Path>): SignalType {
        val executor = Executors.newCachedThreadPool()

        val fileChangeFuture = CompletableFuture.supplyAsync({
            fileWatcher.waitForChange(files)
            SignalType.FILE_CHANGE
        }, executor)

        val enterFuture = CompletableFuture.supplyAsync({
            interruptibleWaitForChar(System.`in`, '\n')
            SignalType.ENTER
        }, executor)

        val signalType = CompletableFuture.anyOf(fileChangeFuture, enterFuture).get() as SignalType

        executor.shutdownNow()
        if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
            throw InterruptedException("Timed out waiting for threads to shutdown")
        }

        return signalType
    }

    private fun interruptibleWaitForChar(inputStream: InputStream, c: Char) {
        while (true) {
            if (inputStream.available() > 0){
                if (inputStream.read().toChar() == c) {
                    return
                }
            } else {
                Thread.sleep(100)
            }
        }
    }

    enum class SignalType {
        ENTER, FILE_CHANGE
    }
}