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

package maestro.orchestra.validation

import maestro.orchestra.workspace.WorkspaceValidationError

class WorkspaceValidationException(message: String, val error: WorkspaceValidationError) : RuntimeException(message)

fun WorkspaceValidationError.toException(): WorkspaceValidationException = WorkspaceValidationException(
    message = when (this) {
        is WorkspaceValidationError.NoFlowsMatchingAppId ->
            "No flows in workspace match app ID '${appId}'. Found app IDs: ${foundIds.ifEmpty { setOf("none") }.joinToString()}"
        is WorkspaceValidationError.NameConflict ->
            "Duplicate flow name '${name}' in workspace. Each flow must have a unique name."
        is WorkspaceValidationError.SyntaxError ->
            "Workspace syntax error: ${detail}"
        is WorkspaceValidationError.InvalidFlowFile ->
            detail
        WorkspaceValidationError.EmptyWorkspace ->
            "Workspace contains no flows."
        is WorkspaceValidationError.MissingLaunchApp ->
            "Flows ${flowNames.joinToString()} are missing a launchApp command. Each flow must start with a launchApp command."
        WorkspaceValidationError.InvalidWorkspaceFile ->
            "Workspace is not a valid zip archive."
        is WorkspaceValidationError.GenericError ->
            detail
    },
    error = this,
)
