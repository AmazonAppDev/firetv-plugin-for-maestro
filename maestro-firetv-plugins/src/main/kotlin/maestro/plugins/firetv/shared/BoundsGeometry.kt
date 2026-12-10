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

package maestro.plugins.firetv.shared

import maestro.Bounds

/**
 * Small geometry helpers over [maestro.Bounds] (origin + extent) that the navigation engine
 * needs but the base type does not provide: far-corner accessors and per-axis centers.
 *
 * These live here rather than in the plugin SDK because only the Fire TV navigation plugin uses
 * them; a node's parsed geometry itself comes from the SDK (`UiClientInterface.getBounds`).
 */

/** Right edge (x + width). */
val Bounds.x2: Int get() = x + width

/** Bottom edge (y + height). */
val Bounds.y2: Int get() = y + height

/** Horizontal center. */
val Bounds.centerX: Int get() = center().x

/** Vertical center. */
val Bounds.centerY: Int get() = center().y
