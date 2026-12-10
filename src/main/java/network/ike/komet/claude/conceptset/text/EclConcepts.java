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

import java.util.Optional;

/**
 * The concepts behind the identifiers of Expression Constraint Language text, and the identifier
 * a concept is written by (IKE-Network/ike-issues#1312). An identifier is a public one: a SNOMED
 * CT identifier, or an alternate identifier, which ECL writes as a scheme, a number sign and a
 * code. A concept with no SNOMED CT identifier is written by the scheme {@value #UUID_SCHEME} and
 * one of its UUIDs, as in {@code uuid#f8fc4f77-c5e7-58b2-8c3b-16f8febdc64a}. A nid is never
 * written and never read.
 */
public interface EclConcepts {

    /** The scheme of an alternate identifier whose code is a UUID of the concept. */
    String UUID_SCHEME = "uuid";

    /**
     * @param identifier a SNOMED CT identifier, its digits
     * @return the concept it names, or empty when no concept here has it
     */
    Optional<ConceptFacade> bySnomedIdentifier(String identifier);

    /**
     * @param scheme the scheme of an alternate identifier, as written
     * @param code   its code
     * @return the concept it names, or empty when no concept here has it
     */
    Optional<ConceptFacade> byAlternateIdentifier(String scheme, String code);

    /**
     * @param concept a concept
     * @return the identifier it is written by: the digits of a SNOMED CT identifier, or a scheme,
     *         a number sign and a code
     */
    String identifier(ConceptFacade concept);

    /**
     * @param concept a concept
     * @return the term written between pipes after its identifier, or empty to write none
     */
    Optional<String> term(ConceptFacade concept);
}
