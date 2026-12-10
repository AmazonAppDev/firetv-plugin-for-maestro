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

import java.nio.file.Path

object ExecutionOrderPlanner {

    fun getFlowsToRunInSequence(
        paths: Map<String, Path>,
        flowOrder: List<String>,
    ): List<Path> {
        if (flowOrder.isEmpty()) return emptyList()

        val orderSet = flowOrder.toSet()

        val namesInOrder = paths.keys.filter { it in orderSet }
        if (namesInOrder.isEmpty()) return emptyList()

        val result = orderSet.takeWhile { it in namesInOrder }

        return if (result.isEmpty()) {
            error("Could not find flows needed for execution in order: ${(orderSet - namesInOrder.toSet()).joinToString()}")
        } else if (flowOrder.slice(result.indices) == result) {
            result.map { paths[it]!! }
        } else {
            emptyList()
        }
    }

}
