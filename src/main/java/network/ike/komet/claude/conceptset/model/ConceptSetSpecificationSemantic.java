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

import dev.ikm.komet.terms.KometConcept;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.KernelConcept;
import network.ike.komet.document.ComponentText;

/**
 * The vertex meanings of a concept set specification's tree, each keyed to its starter-set concept
 * and to the shape of the vertex that carries it (IKE-Network/ike-issues#1312; plan
 * {@code notes/plan-2026-12-09-ecl-editor.adoc}; ike-lab-documents topic
 * {@code dev-ditree-editor-skin-family}). The analogue of {@code ComplexConceptSemantic} for the
 * complex concept, of {@code AnfSemantic} for the ANF statement and of
 * {@code LogicalAxiomSemantic} for EL++.
 *
 * <p>The tree has the EL++ shape: every vertex under the root yields a concept set, so a vertex
 * may sit wherever a concept set is wanted, and Set AND joins a focus to its refinements as AND
 * joins an is-a to the roles of a definition. Each meaning but the root, the concept reference and
 * the path filter is a construct the starter set binds to SNOMED CT's Expression Constraint
 * Language, version 2.3; the path filter is ours, since ECL has no paths.
 *
 * <p>The enum also answers what structural editing asks: how many children a vertex takes
 * ({@link Shape#least}, {@link Shape#most}) and whether a child of a meaning may sit directly
 * beneath it ({@link #admits}). One rule depends on where a vertex stands, not on its parent
 * alone, and is the builder's: inside an attribute group only attribute refinements, counts, and
 * Set AND and Set OR of those may stand.
 */
public enum ConceptSetSpecificationSemantic {

    /** The root: the specification, whose one child is its expression. */
    ROOT(KometConcept.CONCEPT_SET_SPECIFICATION_ROOT, Shape.ROOT),

    /** One concept, the set of itself: the kernel's concept reference, as the EL++ leaf uses it. */
    CONCEPT_REFERENCE(KernelConcept.CONCEPT_REFERENCE, Shape.CONCEPT),
    /** Every concept: ECL's wildcard. */
    ANY_CONCEPT(KometConcept.ANY_CONCEPT, Shape.ANY),

    /** The concepts below the operand's. */
    DESCENDANT_OF(KometConcept.DESCENDANT_OF, false, false, false),
    /** The concepts below the operand's, and the operand's themselves. */
    DESCENDANT_OR_SELF_OF(KometConcept.DESCENDANT_OR_SELF_OF, false, false, true),
    /** The concepts one level below the operand's. */
    CHILD_OF(KometConcept.CHILD_OF, false, true, false),
    /** The concepts one level below the operand's, and the operand's themselves. */
    CHILD_OR_SELF_OF(KometConcept.CHILD_OR_SELF_OF, false, true, true),
    /** The concepts above the operand's. */
    ANCESTOR_OF(KometConcept.ANCESTOR_OF, true, false, false),
    /** The concepts above the operand's, and the operand's themselves. */
    ANCESTOR_OR_SELF_OF(KometConcept.ANCESTOR_OR_SELF_OF, true, false, true),
    /** The concepts one level above the operand's. */
    PARENT_OF(KometConcept.PARENT_OF, true, true, false),
    /** The concepts one level above the operand's, and the operand's themselves. */
    PARENT_OR_SELF_OF(KometConcept.PARENT_OR_SELF_OF, true, true, true),

    /** The members of the operand set that have no ancestor in it. */
    TOP_OF(KometConcept.TOP_OF_CONCEPT_SET, Shape.EXTREME),
    /** The members of the operand set that have no descendant in it. */
    BOTTOM_OF(KometConcept.BOTTOM_OF_CONCEPT_SET, Shape.EXTREME),

    /** The concepts the operand's reference sets list. */
    MEMBER_OF(KometConcept.MEMBER_OF_REFERENCE_SET, Shape.MEMBERSHIP),
    /** The reference sets that list any of the operand's concepts. */
    REFERENCE_SET_CONTAINING(KometConcept.REFERENCE_SET_CONTAINING_ANY_OF, Shape.MEMBERSHIP),

    /** The concepts in every operand set. */
    SET_AND(KometConcept.SET_AND, Shape.SET),
    /** The concepts in any operand set. */
    SET_OR(KometConcept.SET_OR, Shape.SET),
    /** The first set without the second. */
    SET_DIFFERENCE(KometConcept.SET_DIFFERENCE, Shape.DIFFERENCE),

    /** The concepts whose definition has an attribute, with a value in a set or a compared literal. */
    ATTRIBUTE_REFINEMENT(KometConcept.ATTRIBUTE_REFINEMENT, Shape.ATTRIBUTE),
    /** The concepts with one attribute group that satisfies everything beneath this vertex. */
    ATTRIBUTE_GROUP(KometConcept.ATTRIBUTE_GROUP_REFINEMENT, Shape.GROUP),
    /** The concepts with a given number of such attributes, none included. */
    ATTRIBUTE_COUNT(KometConcept.ATTRIBUTE_COUNT_REFINEMENT, Shape.COUNT),
    /** The values of an attribute across a set. */
    ATTRIBUTE_VALUE_PROJECTION(KometConcept.ATTRIBUTE_VALUE_PROJECTION, Shape.PROJECTION),

    /** The operand set, with the retired concepts whose history reaches a member. */
    HISTORY_EXTENSION(KometConcept.CONCEPT_SET_HISTORY_EXTENSION, Shape.HISTORY),

    /** The members of the first set whose latest version has a status in the second. */
    STATUS_FILTER(KometConcept.CONCEPT_STATUS_FILTER, Shape.VALUE_FILTER),
    /** The members of the first set whose latest version has a module in the second. */
    MODULE_FILTER(KometConcept.CONCEPT_MODULE_FILTER, Shape.VALUE_FILTER),
    /** The members of the first set whose latest version is on a path in the second. Not ECL. */
    PATH_FILTER(KometConcept.CONCEPT_PATH_FILTER, Shape.VALUE_FILTER),
    /** The members of the operand set whose latest version has a time that compares as given. */
    TIME_FILTER(KometConcept.CONCEPT_TIME_FILTER, Shape.TIME_FILTER);

    /** How many children a vertex may take with no upper limit. */
    public static final int ANY_NUMBER = Integer.MAX_VALUE;

    /**
     * The shape of the vertex a meaning is carried by: how many children it takes, how they are
     * told apart, and which properties it has.
     */
    public enum Shape {
        /** The specification: at most one child, its expression; a complete specification has it. */
        ROOT(1, 1),
        /** A leaf that names one concept in its concept reference property. */
        CONCEPT(0, 0),
        /** A leaf with no property. */
        ANY(0, 0),
        /** A hierarchy operator over one operand. */
        HIERARCHY(1, 1),
        /** The top or the bottom of one operand set. */
        EXTREME(1, 1),
        /** A step between reference sets and what they list, over one operand. */
        MEMBERSHIP(1, 1),
        /** Set AND or Set OR: two operands or more, in no order. */
        SET(2, ANY_NUMBER),
        /** Set difference: the set, then what is taken from it. */
        DIFFERENCE(2, 2),
        /**
         * An attribute refinement: the attribute, then the value set; or the attribute alone with
         * a comparison and a literal as properties.
         */
        ATTRIBUTE(1, 2),
        /** An attribute group: one child, an attribute test or Set AND or Set OR of attribute tests. */
        GROUP(1, 1),
        /** A count over one attribute refinement, with the least and the greatest count as properties. */
        COUNT(1, 1),
        /** A projection: the set, then the attribute whose values are taken. */
        PROJECTION(2, 2),
        /** A history extension over one operand, with the profile as a property. */
        HISTORY(1, 1),
        /** A filter on status, module or path: the set, then the values allowed. */
        VALUE_FILTER(2, 2),
        /** A filter on time over one operand, with the comparison and the time as properties. */
        TIME_FILTER(1, 1);

        /** The fewest children a complete vertex of this shape has. */
        public final int least;
        /** The most children a vertex of this shape takes; a further child is refused. */
        public final int most;

        Shape(int least, int most) {
            this.least = least;
            this.most = most;
        }

        /** @return whether the children are told apart by their place, first and second */
        public boolean ordered() {
            return switch (this) {
                case DIFFERENCE, ATTRIBUTE, PROJECTION, VALUE_FILTER -> true;
                case ROOT, CONCEPT, ANY, HIERARCHY, EXTREME, MEMBERSHIP, SET, GROUP, COUNT, HISTORY, TIME_FILTER -> false;
            };
        }
    }

    /** The meaning concept stored as the vertex's {@code meaningNid}. */
    public final ConceptFacade meaning;
    /** The meaning concept's nid, resolved at class load. */
    public final long nid;
    /** The shape of the vertex that carries this meaning. */
    public final Shape shape;
    /** For a hierarchy operator, whether it looks above the operand's concepts; below when false. */
    public final boolean upward;
    /** For a hierarchy operator, whether it stops one level away. */
    public final boolean oneLevel;
    /** For a hierarchy operator, whether the operand's concepts are themselves in the result. */
    public final boolean orSelf;

    ConceptSetSpecificationSemantic(ConceptFacade meaning, Shape shape) {
        this(meaning, shape, false, false, false);
    }

    /** A hierarchy operator, by where it looks, how far, and whether it keeps the operand's concepts. */
    ConceptSetSpecificationSemantic(ConceptFacade meaning, boolean upward, boolean oneLevel, boolean orSelf) {
        this(meaning, Shape.HIERARCHY, upward, oneLevel, orSelf);
    }

    ConceptSetSpecificationSemantic(ConceptFacade meaning, Shape shape, boolean upward, boolean oneLevel, boolean orSelf) {
        this.meaning = meaning;
        this.nid = meaning.nid();
        this.shape = shape;
        this.upward = upward;
        this.oneLevel = oneLevel;
        this.orSelf = orSelf;
    }

    /**
     * The hierarchy operator that looks a way, a distance, and keeps the operand's concepts or not.
     *
     * @param upward   above the operand's concepts; below when false
     * @param oneLevel one level away; any number of levels when false
     * @param orSelf   with the operand's concepts themselves
     * @return the operator
     */
    public static ConceptSetSpecificationSemantic hierarchy(boolean upward, boolean oneLevel, boolean orSelf) {
        for (ConceptSetSpecificationSemantic semantic : values()) {
            if (semantic.shape == Shape.HIERARCHY && semantic.upward == upward && semantic.oneLevel == oneLevel
                    && semantic.orSelf == orSelf) {
                return semantic;
            }
        }
        throw new IllegalStateException("No hierarchy operator for upward " + upward + ", one level " + oneLevel
                + ", or self " + orSelf);
    }

    /**
     * Resolves the meaning for a vertex meaning nid.
     *
     * @param meaningNid the vertex's {@code meaningNid}
     * @return the matching meaning
     * @throws IllegalStateException if the nid is not a concept set specification meaning: an unknown
     *                               meaning is refused, never mapped to a fallback
     */
    public static ConceptSetSpecificationSemantic get(long meaningNid) {
        for (ConceptSetSpecificationSemantic semantic : values()) {
            if (semantic.nid == meaningNid) {
                return semantic;
            }
        }
        throw new IllegalStateException("Not a vertex meaning of a concept set specification: "
                + ComponentText.name(Calculators.View.Default(), meaningNid));
    }

    /**
     * @param meaningNid a vertex's {@code meaningNid}
     * @return whether it is a concept set specification meaning
     */
    public static boolean covers(long meaningNid) {
        for (ConceptSetSpecificationSemantic semantic : values()) {
            if (semantic.nid == meaningNid) {
                return true;
            }
        }
        return false;
    }

    /** @return whether this meaning is a leaf: a concept reference or any concept */
    public boolean isLeaf() {
        return shape.most == 0;
    }

    /**
     * @return whether this meaning tests a concept's attributes: an attribute refinement, a count
     *         over one, or an attribute group
     */
    public boolean isAttributeTest() {
        return switch (shape) {
            case ATTRIBUTE, COUNT, GROUP -> true;
            case ROOT, CONCEPT, ANY, HIERARCHY, EXTREME, MEMBERSHIP, SET, DIFFERENCE, PROJECTION, HISTORY,
                 VALUE_FILTER, TIME_FILTER -> false;
        };
    }

    /**
     * @return whether a vertex of this meaning may stand inside an attribute group: an attribute
     *         refinement, a count over one, or Set AND or Set OR, whose operands follow the same
     *         rule
     */
    public boolean standsInGroup() {
        return switch (shape) {
            case ATTRIBUTE, COUNT, SET -> true;
            case ROOT, CONCEPT, ANY, HIERARCHY, EXTREME, MEMBERSHIP, DIFFERENCE, GROUP, PROJECTION, HISTORY,
                 VALUE_FILTER, TIME_FILTER -> false;
        };
    }

    /**
     * Whether a child of a meaning may sit directly beneath a vertex of this one: the admission
     * table of the concept set specification tree, one exhaustive switch over the parent's shape. How
     * many children the parent takes is its shape's {@link Shape#most}.
     *
     * @param child the child's meaning
     * @return true when the child may sit here
     */
    public boolean admits(ConceptSetSpecificationSemantic child) {
        if (child == ROOT) {
            return false;
        }
        return switch (shape) {
            case CONCEPT, ANY -> false;
            case COUNT -> child == ATTRIBUTE_REFINEMENT;
            case GROUP -> child.standsInGroup();
            case ROOT, HIERARCHY, EXTREME, MEMBERSHIP, SET, DIFFERENCE, ATTRIBUTE, PROJECTION, HISTORY,
                 VALUE_FILTER, TIME_FILTER -> true;
        };
    }

    /**
     * @return the meaning's name for refusals and rows: its description without the trailing tag
     *         the starter set's fully qualified names end in
     */
    public String describe() {
        return meaning.description().replaceFirst("\\s*\\([^()]*\\)\\s*$", "");
    }
}
