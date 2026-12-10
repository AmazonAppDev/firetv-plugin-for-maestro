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

package maestro.orchestra.filter

import maestro.Filters
import maestro.Filters.asFilter
import maestro.orchestra.ElementTrait

object TraitFilters {

    fun buildFilter(
        trait: ElementTrait,
    ): FilterWithDescription {
        return when (trait) {
            ElementTrait.TEXT -> FilterWithDescription(
                trait.description,
                Filters.hasText().asFilter()
            )
            ElementTrait.SQUARE -> FilterWithDescription(
                trait.description,
                Filters.isSquare().asFilter()
            )
            ElementTrait.LONG_TEXT -> FilterWithDescription(
                trait.description,
                Filters.hasLongText().asFilter()
            )
        }
    }

}