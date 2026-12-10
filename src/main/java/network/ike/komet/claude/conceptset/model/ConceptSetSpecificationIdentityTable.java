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
package network.ike.komet.claude.conceptset.model;

import dev.ikm.tinkar.entity.graph.VertexIdentityTable;
import dev.ikm.tinkar.entity.graph.adaptor.axiom.IdentityRule;
import dev.ikm.tinkar.entity.graph.adaptor.axiom.IdentityRule.Successors;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.KernelConcept;
import org.eclipse.collections.api.factory.Lists;

/**
 * The vertex identity rules of a concept set specification's tree, one exhaustive switch over the
 * shapes of {@link ConceptSetSpecificationSemantic} (IKE-Network/ike-issues#1310, #1312;
 * ike-lab-documents topics {@code arch-vertex-identity-*}).
 *
 * <p>Set AND and Set OR match their children as operands, in no order. The root and every vertex
 * over one operand have at most one child, identified by its place, so changing the concept
 * beneath a descendant-of is an update of one vertex. Their rule is the optional successor, not
 * the sole one: the write path refuses a tree in which a sole successor is missing, and a
 * specification under construction, a descendant-of whose operand is not yet chosen, is written as
 * an uncommitted version like any other edit. The correlation reads the two rules alike. Set
 * difference, an attribute refinement, a projection and a filter on status, module or path take
 * their two children in order: the first is not the second. A concept reference is identified by
 * its concept when it is an operand; any concept has nothing to tell two of them apart, and a
 * set has no use for two.
 *
 * <p>The table covers the kernel's concept reference, which the EL++ table covers too. A
 * specification's own root is what keeps its trees apart: the EL++ table does not cover it, so
 * {@link VertexIdentityTable#forTree} comes here for a specification and stays with EL++ for a
 * definition.
 *
 * <p>The operands of a Set OR are often several vertices of one meaning, each a descendant-of
 * over another concept, with nothing of their own to tell them apart. The correlation pairs such
 * operands by equal content first, and then by how many of their descendants already match, so
 * each keeps its identity when a sibling changes.
 */
public final class ConceptSetSpecificationIdentityTable implements VertexIdentityTable {

    @Override
    public boolean covers(long meaningNid) {
        return ConceptSetSpecificationSemantic.covers(meaningNid);
    }

    @Override
    public IdentityRule rule(long meaningNid) {
        return rule(ConceptSetSpecificationSemantic.get(meaningNid));
    }

    /**
     * @param semantic a vertex meaning
     * @return the identity rule for vertices of that meaning
     */
    public static IdentityRule rule(ConceptSetSpecificationSemantic semantic) {
        return switch (semantic.shape) {
            case ROOT, HIERARCHY, EXTREME, MEMBERSHIP, GROUP, COUNT, HISTORY, TIME_FILTER -> rule(Successors.OPTIONAL);
            case CONCEPT -> rule(Successors.NONE, KernelConcept.CONCEPT_REFERENCE);
            case ANY -> rule(Successors.NONE);
            case SET -> rule(Successors.OPERANDS);
            case DIFFERENCE, ATTRIBUTE, PROJECTION, VALUE_FILTER -> rule(Successors.ORDERED);
        };
    }

    private static IdentityRule rule(Successors successors, ConceptFacade... identifying) {
        return new IdentityRule(successors, Lists.immutable.of(identifying));
    }

    @Override
    public String toString() {
        return "ConceptSetSpecificationSemantic";
    }
}
