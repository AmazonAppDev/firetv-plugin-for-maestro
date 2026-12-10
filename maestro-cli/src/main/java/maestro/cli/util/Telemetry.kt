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

package maestro.cli.util

/**
 * TELEMETRY-DISABLED: this distribution sends no telemetry to mobile.dev.
 *
 * Upstream Maestro sends usage analytics (PostHog), error reports, screen reports and a version check on every
 * run. While [ENABLED] is false all four are no-ops: no request is made, no analytics state is written and no
 * opt-out notice is printed. The guards are marked `TELEMETRY-DISABLED` in Analytics, ErrorReporter,
 * ScreenReporter and Updates.
 *
 * Commands that use mobile.dev's hosted services (`cloud`, `login`, `logout`, `list-cloud-devices`,
 * `download-samples`, `chat`, `test --analyze` and Studio's AI command generator) still contact mobile.dev when
 * you run them.
 */
object Telemetry {
    const val ENABLED: Boolean = false
}
