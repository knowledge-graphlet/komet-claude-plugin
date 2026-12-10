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

import dev.ikm.tinkar.terms.ConceptFacade;
import org.eclipse.collections.api.list.ImmutableList;

import java.time.Instant;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * One vertex of a concept set specification's tree, typed by its meaning: the sealed hierarchy of the
 * concept set specification adaptor layer, the analogue of {@code ComplexConcept} for the complex
 * concept, of {@code AnfStatement} for ANF and of {@code LogicalAxiom} for EL++
 * (IKE-Network/ike-issues#1312). The only implementor is {@link ConceptSetSpecificationAdaptor}, one
 * adaptor for each shape of vertex. No other adaptor layer extends this one.
 *
 * <p>Every vertex but the root yields a concept set under a view. An accessor answers empty
 * where a specification under construction has nothing yet; {@code ConceptSetSpecificationBuilder}'s
 * {@code completeness} lists what is still needed.
 */
public sealed interface ConceptSetSpecification permits ConceptSetSpecification.Root, ConceptSetSpecification.ConceptReference,
        ConceptSetSpecification.AnyConcept, ConceptSetSpecification.Unary, ConceptSetSpecification.SetOperation,
        ConceptSetSpecification.Difference, ConceptSetSpecification.AttributeRefinement,
        ConceptSetSpecification.Projection, ConceptSetSpecification.ValueFilter, ConceptSetSpecificationAdaptor {

    /** @return the vertex's index in its tree */
    int vertexIndex();

    /** @return the vertex's identity, which persists across versions */
    UUID vertexUUID();

    /** @return the vertex's meaning */
    ConceptSetSpecificationSemantic semantic();

    /** @return the vertex's children, in order */
    ImmutableList<ConceptSetSpecification> children();

    /** The root: the specification. */
    sealed interface Root extends ConceptSetSpecification permits ConceptSetSpecificationAdaptor.RootAdaptor {
        /** @return the specification's expression, when present */
        Optional<ConceptSetSpecification> expression();
    }

    /** One concept, the set of itself. */
    sealed interface ConceptReference extends ConceptSetSpecification
            permits ConceptSetSpecificationAdaptor.ConceptReferenceAdaptor {
        /** @return the concept named, when set */
        Optional<ConceptFacade> concept();
    }

    /** Every concept. */
    sealed interface AnyConcept extends ConceptSetSpecification permits ConceptSetSpecificationAdaptor.AnyConceptAdaptor {
    }

    /** A vertex over one operand. */
    sealed interface Unary extends ConceptSetSpecification permits Hierarchy, Extreme, Membership, AttributeGroup,
            AttributeCount, HistoryExtension, TimeFilter {
        /** @return the operand, when present */
        Optional<ConceptSetSpecification> operand();
    }

    /**
     * A hierarchy operator: descendants, children, ancestors or parents of the operand's concepts,
     * with or without those concepts themselves.
     */
    sealed interface Hierarchy extends Unary permits ConceptSetSpecificationAdaptor.HierarchyAdaptor {
        /** @return whether the operator looks above the operand's concepts; below when false */
        boolean upward();

        /** @return whether the operator stops one level away */
        boolean oneLevel();

        /** @return whether the operand's concepts are themselves in the result */
        boolean orSelf();
    }

    /** The top or the bottom of a concept set: its members with no ancestor, or no descendant, in it. */
    sealed interface Extreme extends Unary permits ConceptSetSpecificationAdaptor.ExtremeAdaptor {
        /** @return whether this is the top; the bottom when false */
        boolean top();
    }

    /** The concepts reference sets list, or the reference sets that list concepts. */
    sealed interface Membership extends Unary permits ConceptSetSpecificationAdaptor.MembershipAdaptor {
        /** @return whether this yields the reference sets that list the operand's concepts */
        boolean yieldsReferenceSets();
    }

    /** Set AND or Set OR. */
    sealed interface SetOperation extends ConceptSetSpecification permits ConceptSetSpecificationAdaptor.SetOperationAdaptor {
        /** @return whether every operand must contain a concept; any one when false */
        boolean and();

        /** @return the operands, in order */
        ImmutableList<ConceptSetSpecification> operands();
    }

    /** Set difference. */
    sealed interface Difference extends ConceptSetSpecification permits ConceptSetSpecificationAdaptor.DifferenceAdaptor {
        /** @return the set taken from, when present */
        Optional<ConceptSetSpecification> from();

        /** @return the set taken away, when present */
        Optional<ConceptSetSpecification> without();
    }

    /**
     * An attribute refinement: the concepts whose definition has an attribute of a type in one set
     * with a value in another, or with a literal value that compares as given.
     */
    sealed interface AttributeRefinement extends ConceptSetSpecification
            permits ConceptSetSpecificationAdaptor.AttributeRefinementAdaptor {
        /** @return the attribute's types, when present */
        Optional<ConceptSetSpecification> attribute();

        /** @return the values allowed, when present; empty for a compared literal */
        Optional<ConceptSetSpecification> value();

        /** @return how the attribute's value compares with the literal, when a literal is compared */
        Optional<ConceptFacade> comparison();

        /** @return the literal compared with: an integer, a decimal, text, or true or false */
        Optional<Object> literal();
    }

    /** An attribute group: the concepts with one group that satisfies the operand. */
    sealed interface AttributeGroup extends Unary permits ConceptSetSpecificationAdaptor.AttributeGroupAdaptor {
    }

    /** A count: the concepts with a given number of the attributes the operand describes. */
    sealed interface AttributeCount extends Unary permits ConceptSetSpecificationAdaptor.AttributeCountAdaptor {
        /** @return the least number of such attributes, when set */
        OptionalInt least();

        /** @return the greatest number of such attributes; empty for any number */
        OptionalInt greatest();
    }

    /** An attribute value projection: the values of an attribute across a set. */
    sealed interface Projection extends ConceptSetSpecification permits ConceptSetSpecificationAdaptor.ProjectionAdaptor {
        /** @return the set whose members' attribute is read, when present */
        Optional<ConceptSetSpecification> source();

        /** @return the attribute's types, when present */
        Optional<ConceptSetSpecification> attribute();
    }

    /** A history extension: the operand set, with retired concepts whose history reaches a member. */
    sealed interface HistoryExtension extends Unary permits ConceptSetSpecificationAdaptor.HistoryExtensionAdaptor {
        /** @return which historical associations count, when a profile is named */
        Optional<ConceptFacade> profile();
    }

    /**
     * A filter on status, module or path: the members of a set whose latest version under the view
     * has a status, a module or a path in a second set.
     */
    sealed interface ValueFilter extends ConceptSetSpecification permits ConceptSetSpecificationAdaptor.ValueFilterAdaptor {
        /** @return the set filtered, when present */
        Optional<ConceptSetSpecification> filtered();

        /** @return the statuses, modules or paths allowed, when present */
        Optional<ConceptSetSpecification> allowed();
    }

    /** A filter on time: the members of a set whose latest version has a time that compares as given. */
    sealed interface TimeFilter extends Unary permits ConceptSetSpecificationAdaptor.TimeFilterAdaptor {
        /** @return how the version's time compares with the given time, when set */
        Optional<ConceptFacade> comparison();

        /** @return the time compared with, when set */
        Optional<Instant> time();
    }
}
