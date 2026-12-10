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

package maestro.plugins

import io.mockk.mockk
import maestro.Driver

/**
 * Named Driver stubs for tests.
 * PlatformType.resolve matches by driver::class.simpleName,
 * so these class names must match exactly.
 */
internal class AndroidDriver : Driver by mockk(relaxed = true)
internal class FireOSDriver : Driver by mockk(relaxed = true)
internal class VegaDriver : Driver by mockk(relaxed = true)
internal class IOSDriver : Driver by mockk(relaxed = true)
internal class UnknownDriver : Driver by mockk(relaxed = true)
