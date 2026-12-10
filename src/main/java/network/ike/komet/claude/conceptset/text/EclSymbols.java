/*
 * Copyright © 2026 Knowledge Graphlet / IKE Network
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package network.ike.komet.claude.conceptset.text;

import dev.ikm.tinkar.terms.ConceptFacade;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationSemantic;

import java.util.List;
import java.util.Map;

/**
 * The symbols of the brief syntax of ECL 2.3 that stand for a vertex meaning or a comparison,
 * shared by the reader and the writer so the two cannot drift apart
 * (IKE-Network/ike-issues#1312). Each list is in the order a reader must try it: a longer symbol
 * before the shorter one it starts with.
 */
final class EclSymbols {

    /** The constraint operators that stand before a focus: the hierarchy operators, top and bottom. */
    static final List<Map.Entry<String, ConceptSetSpecificationSemantic>> OPERATORS = List.of(
            Map.entry("<<!", ConceptSetSpecificationSemantic.CHILD_OR_SELF_OF),
            Map.entry("<<", ConceptSetSpecificationSemantic.DESCENDANT_OR_SELF_OF),
            Map.entry("<!", ConceptSetSpecificationSemantic.CHILD_OF),
            Map.entry("<", ConceptSetSpecificationSemantic.DESCENDANT_OF),
            Map.entry(">>!", ConceptSetSpecificationSemantic.PARENT_OR_SELF_OF),
            Map.entry(">>", ConceptSetSpecificationSemantic.ANCESTOR_OR_SELF_OF),
            Map.entry(">!", ConceptSetSpecificationSemantic.PARENT_OF),
            Map.entry(">", ConceptSetSpecificationSemantic.ANCESTOR_OF),
            Map.entry("!!>", ConceptSetSpecificationSemantic.TOP_OF),
            Map.entry("!!<", ConceptSetSpecificationSemantic.BOTTOM_OF));

    /** The comparisons of a literal and of a time. Not equal to is no comparison of the tree. */
    static final List<Map.Entry<String, ConceptFacade>> COMPARISONS = List.of(
            Map.entry("<=", IkeConcept.LESS_THAN_OR_EQUAL_TO),
            Map.entry(">=", IkeConcept.GREATER_THAN_OR_EQUAL_TO),
            Map.entry("=", IkeConcept.EQUAL_TO),
            Map.entry("<", IkeConcept.LESS_THAN),
            Map.entry(">", IkeConcept.GREATER_THAN));

    private EclSymbols() {
    }

    /**
     * @param meaning a hierarchy operator, the top or the bottom
     * @return its symbol
     * @throws IllegalArgumentException if the meaning has no symbol that stands before a focus
     */
    static String operator(ConceptSetSpecificationSemantic meaning) {
        for (Map.Entry<String, ConceptSetSpecificationSemantic> entry : OPERATORS) {
            if (entry.getValue() == meaning) {
                return entry.getKey();
            }
        }
        throw new IllegalArgumentException(meaning.describe() + " has no constraint operator symbol");
    }

    /**
     * @param comparison one of the five comparisons
     * @return its symbol
     * @throws IllegalArgumentException if the concept is not one of the five
     */
    static String comparison(ConceptFacade comparison) {
        for (Map.Entry<String, ConceptFacade> entry : COMPARISONS) {
            if (entry.getValue().nid() == comparison.nid()) {
                return entry.getKey();
            }
        }
        throw new IllegalArgumentException("not a comparison: " + comparison.description());
    }
}
