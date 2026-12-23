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
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.graph.EntityVertex;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import dev.ikm.tinkar.terms.KernelConcept;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AnyConcept;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AttributeCount;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AttributeGroup;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AttributeRefinement;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.ConceptReference;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.Difference;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.Extreme;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.Hierarchy;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.HistoryExtension;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.Membership;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.Projection;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.SetOperation;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.TimeFilter;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.ValueFilter;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationSemantic.Shape;
import org.eclipse.collections.api.map.primitive.ImmutableLongObjectMap;
import org.eclipse.collections.api.map.primitive.MutableLongObjectMap;
import org.eclipse.collections.impl.factory.primitive.LongObjectMaps;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Builds and edits a concept set specification's tree, refusing with a reason any edit that would
 * break the tree's rules (IKE-Network/ike-issues#1312; plan
 * {@code notes/plan-2026-12-09-ecl-editor.adoc}; ike-lab-documents topic
 * {@code dev-ditree-editor-skin-family}). The analogue of {@code ComplexConceptBuilder},
 * {@code AnfExpressionBuilder} and {@code LogicalExpressionBuilder}.
 *
 * <p>The rules. A specification has one expression. Every vertex beneath the root yields a concept
 * set, so any may stand where a concept set is wanted, with these limits: a vertex takes no more
 * children than its shape allows; a count is over one attribute refinement; inside an attribute
 * group only attribute refinements, counts, and Set AND and Set OR of those may stand, so groups
 * do not nest; an attribute refinement has a value set or a compared literal, not both; a literal
 * is an integer, a decimal, text, or true or false, and text and true or false compare by equal
 * to only; a least count is zero or more and a greatest count is not below it; a history profile
 * is one of the starter set's three.
 *
 * <p>Edits change the builder's tree; {@link #asDiTree()} returns the built tree. An edit that
 * rearranges vertices (remove, wrap, unwrap, move) replaces the adaptor view, so adaptors taken
 * before it belong to a view this builder has since replaced: take them again by identity from
 * {@link #expression()}. Every vertex keeps its identity through every edit.
 *
 * <p>{@link #completeness()} lists what a specification still needs without refusing it, and
 * {@link #wellFormedness(DiTreeEntity)} checks a whole tree this builder did not build.
 */
public final class ConceptSetSpecificationBuilder {

    private static final List<ConceptFacade> COMPARISONS = List.of(KometConcept.EQUAL_TO, KometConcept.LESS_THAN,
            KometConcept.LESS_THAN_OR_EQUAL_TO, KometConcept.GREATER_THAN, KometConcept.GREATER_THAN_OR_EQUAL_TO);
    private static final List<ConceptFacade> HISTORY_PROFILES = List.of(KometConcept.MINIMUM_HISTORY_PROFILE,
            KometConcept.MODERATE_HISTORY_PROFILE, KometConcept.MAXIMUM_HISTORY_PROFILE);

    private static final String GROUP_RULE = "Inside an attribute group only attribute refinements, counts,"
            + " and Set AND and Set OR of those may stand";

    private DiTreeEntity.Builder builder;
    private ConceptSetSpecificationExpression expression;
    private final Supplier<UUID> vertexUuids;

    /** Starts a specification: a root with nothing beneath it yet. */
    public ConceptSetSpecificationBuilder() {
        this(UUID::randomUUID);
    }

    /**
     * Starts a specification whose new vertices take their identities from a supplier.
     *
     * @param vertexUuids the identities of new vertices, in order of creation
     */
    public ConceptSetSpecificationBuilder(Supplier<UUID> vertexUuids) {
        this.vertexUuids = Objects.requireNonNull(vertexUuids, "vertexUuids");
        this.builder = DiTreeEntity.builder();
        this.expression = new ConceptSetSpecificationExpression(builder);
        EntityVertex root = EntityVertex.make(vertexUuids.get(), ConceptSetSpecificationSemantic.ROOT.nid);
        builder.addVertex(root);
        builder.setRoot(root);
        ConceptSetSpecificationAdaptor.make(expression, root.vertexIndex(), ConceptSetSpecificationSemantic.ROOT);
    }

    /**
     * Edits an existing specification tree; the tree itself is left as it was.
     *
     * @param tree the specification tree
     * @throws IllegalStateException if a vertex's meaning is not a concept set specification meaning
     */
    public ConceptSetSpecificationBuilder(DiTreeEntity tree) {
        this.vertexUuids = UUID::randomUUID;
        this.builder = DiTreeEntity.builder(tree);
        this.expression = new ConceptSetSpecificationExpression(builder);
    }

    /** @return the root, the specification */
    public ConceptSetSpecification.Root root() {
        return expression.root();
    }

    /** @return the adaptor view over the tree as it stands */
    public ConceptSetSpecificationExpression expression() {
        return expression;
    }

    /** @return the built tree's adaptor view */
    public ConceptSetSpecificationExpression build() {
        return new ConceptSetSpecificationExpression(asDiTree());
    }

    /** @return the built tree */
    public DiTreeEntity asDiTree() {
        return builder.build();
    }

    // ── Construction: each adds a vertex as the last child of its parent ──────

    /**
     * Adds a concept reference.
     *
     * @param parent  the vertex it sits under
     * @param concept the concept named
     * @return the concept reference
     * @throws ConceptSetSpecificationRefusal if the parent takes no such child, or no further child
     */
    public ConceptReference concept(ConceptSetSpecification parent, ConceptFacade concept) {
        Objects.requireNonNull(concept, "concept");
        admit(parent, ConceptSetSpecificationSemantic.CONCEPT_REFERENCE);
        EntityVertex vertex = newVertex(ConceptSetSpecificationSemantic.CONCEPT_REFERENCE);
        vertex.putUncommittedProperty(KernelConcept.CONCEPT_REFERENCE.nid(), EntityProxy.Concept.make(concept));
        vertex.commitProperties();
        return (ConceptReference) attach(vertex, parent);
    }

    /**
     * Adds any concept.
     *
     * @param parent the vertex it sits under
     * @return the vertex
     * @throws ConceptSetSpecificationRefusal if the parent takes no such child, or no further child
     */
    public AnyConcept anyConcept(ConceptSetSpecification parent) {
        return (AnyConcept) plain(parent, ConceptSetSpecificationSemantic.ANY_CONCEPT);
    }

    /**
     * Adds a hierarchy operator.
     *
     * @param parent   the vertex it sits under
     * @param operator one of the eight hierarchy operators
     * @return the operator, with no operand yet
     * @throws ConceptSetSpecificationRefusal if the meaning is not a hierarchy operator, or the parent
     *                                     takes no such child, or no further child
     */
    public Hierarchy hierarchy(ConceptSetSpecification parent, ConceptSetSpecificationSemantic operator) {
        requireShape(operator, Shape.HIERARCHY, "a hierarchy operator");
        return (Hierarchy) plain(parent, operator);
    }

    /**
     * Adds the top of a concept set.
     *
     * @param parent the vertex it sits under
     * @return the vertex, with no operand yet
     * @throws ConceptSetSpecificationRefusal if the parent takes no such child, or no further child
     */
    public Extreme topOf(ConceptSetSpecification parent) {
        return (Extreme) plain(parent, ConceptSetSpecificationSemantic.TOP_OF);
    }

    /**
     * Adds the bottom of a concept set.
     *
     * @param parent the vertex it sits under
     * @return the vertex, with no operand yet
     * @throws ConceptSetSpecificationRefusal if the parent takes no such child, or no further child
     */
    public Extreme bottomOf(ConceptSetSpecification parent) {
        return (Extreme) plain(parent, ConceptSetSpecificationSemantic.BOTTOM_OF);
    }

    /**
     * Adds a member of reference set.
     *
     * @param parent the vertex it sits under
     * @return the vertex, with no operand yet
     * @throws ConceptSetSpecificationRefusal if the parent takes no such child, or no further child
     */
    public Membership memberOf(ConceptSetSpecification parent) {
        return (Membership) plain(parent, ConceptSetSpecificationSemantic.MEMBER_OF);
    }

    /**
     * Adds a reference set containing any of.
     *
     * @param parent the vertex it sits under
     * @return the vertex, with no operand yet
     * @throws ConceptSetSpecificationRefusal if the parent takes no such child, or no further child
     */
    public Membership referenceSetContaining(ConceptSetSpecification parent) {
        return (Membership) plain(parent, ConceptSetSpecificationSemantic.REFERENCE_SET_CONTAINING);
    }

    /**
     * Adds a Set AND.
     *
     * @param parent the vertex it sits under
     * @return the set, with no operands yet
     * @throws ConceptSetSpecificationRefusal if the parent takes no such child, or no further child
     */
    public SetOperation and(ConceptSetSpecification parent) {
        return (SetOperation) plain(parent, ConceptSetSpecificationSemantic.SET_AND);
    }

    /**
     * Adds a Set OR.
     *
     * @param parent the vertex it sits under
     * @return the set, with no operands yet
     * @throws ConceptSetSpecificationRefusal if the parent takes no such child, or no further child
     */
    public SetOperation or(ConceptSetSpecification parent) {
        return (SetOperation) plain(parent, ConceptSetSpecificationSemantic.SET_OR);
    }

    /**
     * Adds a Set difference.
     *
     * @param parent the vertex it sits under
     * @return the difference; its first child is the set taken from, its second the set taken away
     * @throws ConceptSetSpecificationRefusal if the parent takes no such child, or no further child
     */
    public Difference difference(ConceptSetSpecification parent) {
        return (Difference) plain(parent, ConceptSetSpecificationSemantic.SET_DIFFERENCE);
    }

    /**
     * Adds an attribute refinement that takes a value set.
     *
     * @param parent the vertex it sits under
     * @return the refinement; its first child is the attribute, its second the value set
     * @throws ConceptSetSpecificationRefusal if the parent takes no such child, or no further child
     */
    public AttributeRefinement attribute(ConceptSetSpecification parent) {
        return (AttributeRefinement) plain(parent, ConceptSetSpecificationSemantic.ATTRIBUTE_REFINEMENT);
    }

    /**
     * Adds an attribute refinement that compares a literal.
     *
     * @param parent     the vertex it sits under
     * @param comparison equal to, less than, less than or equal to, greater than, or greater than
     *                   or equal to
     * @param literal    an integer, a decimal, text, or true or false
     * @return the refinement; its one child is the attribute
     * @throws ConceptSetSpecificationRefusal if the comparison or the literal is not one of those,
     *                                     or the parent takes no such child, or no further child
     */
    public AttributeRefinement attribute(ConceptSetSpecification parent, ConceptFacade comparison, Object literal) {
        checkComparison(comparison, literal);
        admit(parent, ConceptSetSpecificationSemantic.ATTRIBUTE_REFINEMENT);
        EntityVertex vertex = newVertex(ConceptSetSpecificationSemantic.ATTRIBUTE_REFINEMENT);
        vertex.putUncommittedProperty(KernelConcept.CONCRETE_DOMAIN_OPERATOR.nid(), EntityProxy.Concept.make(comparison));
        vertex.putUncommittedProperty(KernelConcept.LITERAL_VALUE.nid(), literal);
        vertex.commitProperties();
        return (AttributeRefinement) attach(vertex, parent);
    }

    /**
     * Adds an attribute group.
     *
     * @param parent the vertex it sits under
     * @return the group, with nothing in it yet
     * @throws ConceptSetSpecificationRefusal if the parent takes no such child, or no further child
     */
    public AttributeGroup group(ConceptSetSpecification parent) {
        return (AttributeGroup) plain(parent, ConceptSetSpecificationSemantic.ATTRIBUTE_GROUP);
    }

    /**
     * Adds a count over an attribute refinement.
     *
     * @param parent   the vertex it sits under
     * @param least    the least number of such attributes, zero or more
     * @param greatest the greatest number, or null for any number
     * @return the count, with no attribute refinement yet
     * @throws ConceptSetSpecificationRefusal if the counts are not a range, or the parent takes no
     *                                     such child, or no further child
     */
    public AttributeCount count(ConceptSetSpecification parent, int least, Integer greatest) {
        checkCounts(least, greatest);
        admit(parent, ConceptSetSpecificationSemantic.ATTRIBUTE_COUNT);
        EntityVertex vertex = newVertex(ConceptSetSpecificationSemantic.ATTRIBUTE_COUNT);
        putCounts(vertex, least, greatest);
        return (AttributeCount) attach(vertex, parent);
    }

    /**
     * Adds an attribute value projection.
     *
     * @param parent the vertex it sits under
     * @return the projection; its first child is the set, its second the attribute
     * @throws ConceptSetSpecificationRefusal if the parent takes no such child, or no further child
     */
    public Projection projection(ConceptSetSpecification parent) {
        return (Projection) plain(parent, ConceptSetSpecificationSemantic.ATTRIBUTE_VALUE_PROJECTION);
    }

    /**
     * Adds a history extension.
     *
     * @param parent  the vertex it sits under
     * @param profile the minimum, moderate or maximum history profile, or null to name none
     * @return the extension, with no operand yet
     * @throws ConceptSetSpecificationRefusal if the profile is not one of those, or the parent takes
     *                                     no such child, or no further child
     */
    public HistoryExtension history(ConceptSetSpecification parent, ConceptFacade profile) {
        if (profile == null) {
            return (HistoryExtension) plain(parent, ConceptSetSpecificationSemantic.HISTORY_EXTENSION);
        }
        checkProfile(profile);
        admit(parent, ConceptSetSpecificationSemantic.HISTORY_EXTENSION);
        EntityVertex vertex = newVertex(ConceptSetSpecificationSemantic.HISTORY_EXTENSION);
        vertex.putUncommittedProperty(KometConcept.HISTORY_PROFILE.nid(), EntityProxy.Concept.make(profile));
        vertex.commitProperties();
        return (HistoryExtension) attach(vertex, parent);
    }

    /**
     * Adds a filter on status, module or path.
     *
     * @param parent the vertex it sits under
     * @param filter the status, the module or the path filter
     * @return the filter; its first child is the set filtered, its second the values allowed
     * @throws ConceptSetSpecificationRefusal if the meaning is not one of those filters, or the
     *                                     parent takes no such child, or no further child
     */
    public ValueFilter filter(ConceptSetSpecification parent, ConceptSetSpecificationSemantic filter) {
        requireShape(filter, Shape.VALUE_FILTER, "a filter on status, module or path");
        return (ValueFilter) plain(parent, filter);
    }

    /**
     * Adds a filter on time.
     *
     * @param parent     the vertex it sits under
     * @param comparison how a version's time compares with the given time
     * @param time       the time compared with
     * @return the filter, with no operand yet
     * @throws ConceptSetSpecificationRefusal if the comparison is not one, or the parent takes no
     *                                     such child, or no further child
     */
    public TimeFilter timeFilter(ConceptSetSpecification parent, ConceptFacade comparison, Instant time) {
        checkTime(comparison, time);
        admit(parent, ConceptSetSpecificationSemantic.TIME_FILTER);
        EntityVertex vertex = newVertex(ConceptSetSpecificationSemantic.TIME_FILTER);
        vertex.putUncommittedProperty(KernelConcept.CONCRETE_DOMAIN_OPERATOR.nid(), EntityProxy.Concept.make(comparison));
        vertex.putUncommittedProperty(KernelConcept.LITERAL_VALUE.nid(), time);
        vertex.commitProperties();
        return (TimeFilter) attach(vertex, parent);
    }

    /**
     * Adds a vertex of a meaning with no properties set, as the editor does when a person picks
     * a row to add: a count has no numbers yet and a filter on time no time, and
     * {@link #completeness()} says so.
     *
     * @param parent  the vertex it sits under
     * @param meaning any meaning but the root and the concept reference, which names its concept
     * @return the vertex
     * @throws ConceptSetSpecificationRefusal if the meaning is the root or a concept reference, or
     *                                     the parent takes no such child, or no further child
     */
    public ConceptSetSpecification add(ConceptSetSpecification parent, ConceptSetSpecificationSemantic meaning) {
        return switch (meaning.shape) {
            case ROOT -> throw new ConceptSetSpecificationRefusal("A specification has one root, and it is there already");
            case CONCEPT -> throw new ConceptSetSpecificationRefusal(
                    "A concept reference names its concept; add it with the concept");
            case ANY, HIERARCHY, EXTREME, MEMBERSHIP, SET, DIFFERENCE, ATTRIBUTE, GROUP, COUNT, PROJECTION, HISTORY,
                 VALUE_FILTER, TIME_FILTER -> plain(parent, meaning);
        };
    }

    // ── Edits of one vertex ───────────────────────────────────────────────────

    /**
     * Names another concept in a concept reference.
     *
     * @param reference the concept reference
     * @param concept   the new concept
     */
    public void setConcept(ConceptReference reference, ConceptFacade concept) {
        Objects.requireNonNull(concept, "concept");
        EntityVertex vertex = own(reference);
        vertex.putUncommittedProperty(KernelConcept.CONCEPT_REFERENCE.nid(), EntityProxy.Concept.make(concept));
        vertex.commitProperties();
    }

    /**
     * Changes a vertex's meaning to another of the same shape, keeping its children and its
     * properties: a descendant of becomes a descendant or self of, a Set AND a Set OR, a top a
     * bottom, a status filter a module filter.
     *
     * <p>In this builder's tree the vertex keeps its identity. In the store it does not: a vertex
     * keeps its meaning for life there, so the write gives the changed vertex an identity of its
     * own and retires the one it replaced. Every vertex beneath it keeps its identity. An editor
     * finds the changed vertex again by its place, not by the identity it had.
     *
     * @param vertex  the vertex
     * @param meaning the new meaning
     * @throws ConceptSetSpecificationRefusal if the new meaning has another shape
     */
    public void changeMeaning(ConceptSetSpecification vertex, ConceptSetSpecificationSemantic meaning) {
        EntityVertex own = own(vertex);
        ConceptSetSpecificationSemantic current = vertex.semantic();
        if (current.shape != meaning.shape) {
            throw new ConceptSetSpecificationRefusal(current.describe() + " cannot become " + meaning.describe()
                    + ": the two take different children");
        }
        own.setMeaningNid(meaning.nid);
    }

    /**
     * Makes an attribute refinement compare a literal.
     *
     * @param refinement the refinement
     * @param comparison equal to, less than, less than or equal to, greater than, or greater than
     *                   or equal to
     * @param literal    an integer, a decimal, text, or true or false
     * @throws ConceptSetSpecificationRefusal if the comparison or the literal is not one of those,
     *                                     or the refinement has a value set
     */
    public void setComparison(AttributeRefinement refinement, ConceptFacade comparison, Object literal) {
        checkComparison(comparison, literal);
        EntityVertex vertex = own(refinement);
        if (refinement.value().isPresent()) {
            throw new ConceptSetSpecificationRefusal("An attribute refinement has a value set or a compared literal,"
                    + " not both; remove the value set first");
        }
        vertex.putUncommittedProperty(KernelConcept.CONCRETE_DOMAIN_OPERATOR.nid(), EntityProxy.Concept.make(comparison));
        vertex.putUncommittedProperty(KernelConcept.LITERAL_VALUE.nid(), literal);
        vertex.commitProperties();
    }

    /**
     * Takes the comparison and the literal from an attribute refinement, so it takes a value set.
     *
     * @param refinement the refinement
     */
    public void clearComparison(AttributeRefinement refinement) {
        without(own(refinement), KernelConcept.CONCRETE_DOMAIN_OPERATOR.nid(), KernelConcept.LITERAL_VALUE.nid());
    }

    /**
     * Sets the least and the greatest count of an attribute count refinement.
     *
     * @param count    the count
     * @param least    the least number of such attributes, zero or more
     * @param greatest the greatest number, or null for any number
     * @throws ConceptSetSpecificationRefusal if the counts are not a range
     */
    public void setCounts(AttributeCount count, int least, Integer greatest) {
        checkCounts(least, greatest);
        EntityVertex vertex = own(count);
        without(vertex, KometConcept.GREATEST_COUNT.nid());
        putCounts(vertex, least, greatest);
    }

    /**
     * Sets or clears a history extension's profile.
     *
     * @param history the history extension
     * @param profile the minimum, moderate or maximum history profile, or null to name none
     * @throws ConceptSetSpecificationRefusal if the profile is not one of those
     */
    public void setProfile(HistoryExtension history, ConceptFacade profile) {
        EntityVertex vertex = own(history);
        if (profile == null) {
            without(vertex, KometConcept.HISTORY_PROFILE.nid());
            return;
        }
        checkProfile(profile);
        vertex.putUncommittedProperty(KometConcept.HISTORY_PROFILE.nid(), EntityProxy.Concept.make(profile));
        vertex.commitProperties();
    }

    /**
     * Sets how a filter on time compares, and with which time.
     *
     * @param filter     the filter
     * @param comparison how a version's time compares with the given time
     * @param time       the time compared with
     * @throws ConceptSetSpecificationRefusal if the comparison is not one
     */
    public void setTime(TimeFilter filter, ConceptFacade comparison, Instant time) {
        checkTime(comparison, time);
        EntityVertex vertex = own(filter);
        vertex.putUncommittedProperty(KernelConcept.CONCRETE_DOMAIN_OPERATOR.nid(), EntityProxy.Concept.make(comparison));
        vertex.putUncommittedProperty(KernelConcept.LITERAL_VALUE.nid(), time);
        vertex.commitProperties();
    }

    // ── Edits that rearrange vertices ─────────────────────────────────────────

    /**
     * Removes a vertex and everything beneath it.
     *
     * @param vertex the vertex
     * @return the root, after the removal
     * @throws ConceptSetSpecificationRefusal if the vertex is the root
     */
    public ConceptSetSpecification.Root remove(ConceptSetSpecification vertex) {
        own(vertex);
        ConceptSetSpecification parent = parentOf(vertex, "The specification itself cannot be removed from its own tree");
        Map<Integer, List<Integer>> children = childrenByIndex();
        children.get(parent.vertexIndex()).remove(Integer.valueOf(vertex.vertexIndex()));
        replant(children);
        return root();
    }

    /**
     * Puts a new vertex in a vertex's place, with that vertex as its first child: a concept
     * becomes its descendants, an attribute refinement becomes a group of one, a set becomes a
     * filtered set.
     *
     * @param vertex  the vertex to stand beneath the new one
     * @param meaning the new vertex's meaning, one that takes a child
     * @return the new vertex, in the view that replaces this builder's
     * @throws ConceptSetSpecificationRefusal if the vertex is the root, the meaning takes no child,
     *                                     or either new place breaks a rule
     */
    public ConceptSetSpecification wrap(ConceptSetSpecification vertex, ConceptSetSpecificationSemantic meaning) {
        own(vertex);
        ConceptSetSpecification parent = parentOf(vertex, "The specification itself stands under nothing");
        if (meaning.isLeaf() || meaning == ConceptSetSpecificationSemantic.ROOT) {
            throw new ConceptSetSpecificationRefusal(meaning.describe() + " takes nothing beneath it");
        }
        checkPlace(parent, meaning);
        if (!meaning.admits(vertex.semantic())) {
            throw new ConceptSetSpecificationRefusal(doesNotSit(vertex.semantic(), meaning));
        }
        if (meaning.shape == Shape.GROUP) {
            checkStandsInGroup(vertex);
        }
        EntityVertex added = newVertex(meaning);
        Map<Integer, List<Integer>> children = childrenByIndex();
        List<Integer> siblings = children.get(parent.vertexIndex());
        siblings.set(siblings.indexOf(vertex.vertexIndex()), added.vertexIndex());
        List<Integer> beneath = new ArrayList<>();
        beneath.add(vertex.vertexIndex());
        children.put(added.vertexIndex(), beneath);
        UUID identity = added.asUuid();
        replant(children);
        return expression.vertex(identity);
    }

    /**
     * Takes a vertex with one child away, its child standing in its place: the descendants of a
     * concept become the concept, a group of one becomes its attribute refinement.
     *
     * @param vertex the vertex to take away
     * @return its child, in the view that replaces this builder's
     * @throws ConceptSetSpecificationRefusal if the vertex is the root, has no child or more than
     *                                     one, or its child may not stand in its place
     */
    public ConceptSetSpecification unwrap(ConceptSetSpecification vertex) {
        own(vertex);
        ConceptSetSpecification parent = parentOf(vertex, "The specification itself cannot be taken away");
        if (vertex.children().size() != 1) {
            throw new ConceptSetSpecificationRefusal(vertex.semantic().describe() + " can be taken away only when one"
                    + " vertex stands beneath it; this one has " + vertex.children().size());
        }
        ConceptSetSpecification child = vertex.children().get(0);
        if (!parent.semantic().admits(child.semantic())) {
            throw new ConceptSetSpecificationRefusal(doesNotSit(child.semantic(), parent.semantic()));
        }
        if (expression.withinGroup(parent)) {
            checkStandsInGroup(child);
        }
        Map<Integer, List<Integer>> children = childrenByIndex();
        List<Integer> siblings = children.get(parent.vertexIndex());
        siblings.set(siblings.indexOf(vertex.vertexIndex()), child.vertexIndex());
        UUID identity = child.vertexUUID();
        replant(children);
        return expression.vertex(identity);
    }

    /**
     * Moves a vertex, with everything beneath it, to be the last child of another vertex.
     *
     * @param vertex    the vertex to move
     * @param newParent the vertex it is to sit under
     * @return the moved vertex, in the view that replaces this builder's
     * @throws ConceptSetSpecificationRefusal if the vertex is the root, the new parent is the vertex
     *                                     or beneath it, or the new place breaks a rule
     */
    public ConceptSetSpecification move(ConceptSetSpecification vertex, ConceptSetSpecification newParent) {
        own(vertex);
        own(newParent);
        ConceptSetSpecification oldParent = parentOf(vertex, "The specification itself cannot be moved");
        for (ConceptSetSpecification at = newParent; at != null; at = expression.parentOf(at).orElse(null)) {
            if (at.vertexIndex() == vertex.vertexIndex()) {
                throw new ConceptSetSpecificationRefusal(vertex.semantic().describe() + " cannot be moved beneath itself");
            }
        }
        boolean sameParent = oldParent.vertexIndex() == newParent.vertexIndex();
        if (!sameParent) {
            admit(newParent, vertex.semantic());
            if (expression.withinGroup(newParent)) {
                checkStandsInGroup(vertex);
            }
        }
        Map<Integer, List<Integer>> children = childrenByIndex();
        children.get(oldParent.vertexIndex()).remove(Integer.valueOf(vertex.vertexIndex()));
        children.computeIfAbsent(newParent.vertexIndex(), index -> new ArrayList<>()).add(vertex.vertexIndex());
        UUID identity = vertex.vertexUUID();
        replant(children);
        return expression.vertex(identity);
    }

    // ── What a specification still needs, and whether a tree is one ──────────────

    /**
     * What a complete specification still needs. A specification under construction is well formed
     * without these; this is the editor's list of what is missing, not a refusal.
     *
     * @return the reasons, empty for a complete specification
     */
    public List<String> completeness() {
        return completenessOf(root());
    }

    /**
     * What one part of a specification still needs: {@link #completeness()} for a vertex and
     * everything beneath it, so an editor can say which clause is not complete.
     *
     * @param vertex a vertex of a specification
     * @return the reasons, empty when the vertex and everything beneath it are complete
     */
    public static List<String> completenessOf(ConceptSetSpecification vertex) {
        List<String> missing = new ArrayList<>();
        needs(vertex, missing);
        return missing;
    }

    private static void needs(ConceptSetSpecification vertex, List<String> missing) {
        ConceptSetSpecificationSemantic semantic = vertex.semantic();
        String name = semantic.describe();
        int children = vertex.children().size();
        switch (vertex) {
            case ConceptSetSpecification.Root _ -> {
                if (children == 0) {
                    missing.add("an expression");
                }
            }
            case ConceptReference reference -> {
                if (reference.concept().isEmpty()) {
                    missing.add("the concept of a concept reference");
                }
            }
            case AnyConcept _ -> {
                // nothing to need
            }
            case SetOperation _ -> {
                if (children < Shape.SET.least) {
                    missing.add("at least two operands for " + name);
                }
            }
            case Difference _ -> {
                if (children == 0) {
                    missing.add("the first set of " + name + ", the one taken from");
                }
                if (children < 2) {
                    missing.add("the second set of " + name + ", the one taken away");
                }
            }
            case AttributeRefinement refinement -> {
                if (children == 0) {
                    missing.add("the attribute of an attribute refinement");
                }
                if (children < 2 && refinement.literal().isEmpty()) {
                    missing.add("the value of an attribute refinement");
                }
            }
            case Projection _ -> {
                if (children == 0) {
                    missing.add("the set an attribute value projection reads");
                }
                if (children < 2) {
                    missing.add("the attribute of an attribute value projection");
                }
            }
            case ValueFilter _ -> {
                if (children == 0) {
                    missing.add("the set that " + name + " filters");
                }
                if (children < 2) {
                    missing.add("the values that " + name + " allows");
                }
            }
            case AttributeGroup _ -> {
                if (children == 0) {
                    missing.add("what an attribute group must have");
                }
            }
            case AttributeCount count -> {
                if (children == 0) {
                    missing.add("the attribute refinement a count is over");
                }
                if (count.least().isEmpty()) {
                    missing.add("the least count of an attribute count refinement");
                }
            }
            case TimeFilter filter -> {
                if (children == 0) {
                    missing.add("the set that " + name + " filters");
                }
                if (filter.comparison().isEmpty() || filter.time().isEmpty()) {
                    missing.add("the comparison and the time of " + name);
                }
            }
            case Hierarchy _ -> operandNeeded(children, name, missing);
            case Extreme _ -> operandNeeded(children, name, missing);
            case Membership _ -> operandNeeded(children, name, missing);
            case HistoryExtension _ -> operandNeeded(children, name, missing);
        }
        for (ConceptSetSpecification child : vertex.children()) {
            needs(child, missing);
        }
    }

    private static void operandNeeded(int children, String name, List<String> missing) {
        if (children == 0) {
            missing.add("the operand of " + name);
        }
    }

    /**
     * The rules a whole specification tree breaks, for a tree this builder did not build: the rules
     * the builder keeps one edit at a time, checked over every vertex at once. Where
     * {@link #completeness} lists what a specification still needs, a tree that breaks any rule here
     * is not a concept set specification at all.
     *
     * @param tree the specification tree
     * @return the rules broken, each a sentence for a person or the model; empty for a
     *         well-formed tree
     */
    public static List<String> wellFormedness(DiTreeEntity tree) {
        List<String> broken = new ArrayList<>();
        if (tree == null || tree.root() == null) {
            broken.add("A concept set specification tree has a root");
            return broken;
        }
        if (tree.root().getMeaningNid() != ConceptSetSpecificationSemantic.ROOT.nid) {
            broken.add("A concept set specification tree's root is a concept set specification root");
            return broken;
        }
        for (EntityVertex vertex : tree.vertexMap()) {
            if (!ConceptSetSpecificationSemantic.covers(vertex.getMeaningNid())) {
                broken.add("Every vertex of a concept set specification tree has a concept set specification meaning;"
                        + " vertex " + vertex.asUuid() + " does not");
            }
        }
        if (!broken.isEmpty()) {
            return broken;
        }
        ConceptSetSpecificationExpression expression = ConceptSetSpecificationExpression.from(tree);
        checkVertex(expression, expression.root(), broken);
        return broken;
    }

    /** One vertex's own rules and its children's admission, then each child's in turn. */
    private static void checkVertex(ConceptSetSpecificationExpression expression, ConceptSetSpecification vertex,
                                    List<String> broken) {
        ConceptSetSpecificationSemantic semantic = vertex.semantic();
        int children = vertex.children().size();
        if (children > semantic.shape.most) {
            broken.add(full(semantic) + "; this one has " + children);
        }
        boolean inGroup = expression.withinGroup(vertex);
        for (ConceptSetSpecification child : vertex.children()) {
            if (!semantic.admits(child.semantic())) {
                broken.add(doesNotSit(child.semantic(), semantic));
            } else if (inGroup && !child.semantic().standsInGroup()) {
                broken.add(GROUP_RULE + "; " + child.semantic().describe() + " stands in one");
            }
        }
        switch (vertex) {
            case ConceptReference reference -> {
                if (reference.concept().isEmpty()) {
                    broken.add("A concept reference names its concept");
                }
            }
            case AttributeRefinement refinement -> {
                boolean compares = refinement.comparison().isPresent();
                boolean literal = refinement.literal().isPresent();
                if (compares != literal) {
                    broken.add("An attribute refinement that compares has both a comparison and a literal");
                } else if (compares) {
                    keep(broken, () -> checkComparison(refinement.comparison().get(), refinement.literal().get()));
                    if (children > 1) {
                        broken.add("An attribute refinement has a value set or a compared literal, not both");
                    }
                }
            }
            case AttributeCount count -> {
                OptionalInt least = count.least();
                if (least.isPresent()) {
                    OptionalInt greatest = count.greatest();
                    keep(broken, () -> checkCounts(least.getAsInt(),
                            greatest.isPresent() ? Integer.valueOf(greatest.getAsInt()) : null));
                } else if (count.greatest().isPresent()) {
                    broken.add("An attribute count refinement with a greatest count has a least count");
                }
            }
            case HistoryExtension history -> history.profile().ifPresent(profile -> keep(broken, () -> checkProfile(profile)));
            case TimeFilter filter -> {
                if (filter.comparison().isPresent() != filter.time().isPresent()) {
                    broken.add("A concept time filter that compares has both a comparison and a time");
                } else if (filter.comparison().isPresent()) {
                    keep(broken, () -> checkTime(filter.comparison().get(), filter.time().get()));
                }
            }
            case ConceptSetSpecification.Root _ -> {
                // the root's one rule is how many children it takes, checked above
            }
            case AnyConcept _ -> {
                // no property
            }
            case Hierarchy _ -> {
                // no property
            }
            case Extreme _ -> {
                // no property
            }
            case Membership _ -> {
                // no property
            }
            case SetOperation _ -> {
                // no property
            }
            case Difference _ -> {
                // no property
            }
            case AttributeGroup _ -> {
                // no property
            }
            case Projection _ -> {
                // no property
            }
            case ValueFilter _ -> {
                // no property
            }
        }
        for (ConceptSetSpecification child : vertex.children()) {
            checkVertex(expression, child, broken);
        }
    }

    /** Runs one of the builder's rules, recording its refusal rather than throwing it. */
    private static void keep(List<String> broken, Runnable rule) {
        try {
            rule.run();
        } catch (ConceptSetSpecificationRefusal refusal) {
            broken.add(refusal.getMessage());
        } catch (RuntimeException unreadable) {
            broken.add("A vertex could not be read as its meaning says: " + unreadable.getMessage());
        }
    }

    // ── Rules ─────────────────────────────────────────────────────────────────

    /** The vertex of an adaptor of this builder's tree; an adaptor of another tree is refused. */
    private EntityVertex own(ConceptSetSpecification adaptor) {
        if (!(adaptor instanceof ConceptSetSpecificationAdaptor own) || own.adaptedExpression != expression) {
            throw new ConceptSetSpecificationRefusal("That vertex (" + adaptor.semantic().describe()
                    + ") belongs to another tree, or to a view this builder has since replaced");
        }
        return builder.vertex(adaptor.vertexIndex());
    }

    /** The parent of a vertex of this builder's tree; the root is refused with the given reason. */
    private ConceptSetSpecification parentOf(ConceptSetSpecification child, String rootRefusal) {
        return expression.parentOf(child).orElseThrow(() -> new ConceptSetSpecificationRefusal(rootRefusal));
    }

    /** A further child of a meaning beneath a parent: the admission table, the count and the group rule. */
    private void admit(ConceptSetSpecification parent, ConceptSetSpecificationSemantic child) {
        own(parent);
        ConceptSetSpecificationSemantic parentSemantic = parent.semantic();
        checkPlace(parent, child);
        int children = parent.children().size();
        if (children >= parentSemantic.shape.most) {
            throw new ConceptSetSpecificationRefusal(full(parentSemantic));
        }
        if (parent instanceof AttributeRefinement refinement && children == 1 && refinement.literal().isPresent()) {
            throw new ConceptSetSpecificationRefusal("An attribute refinement has a value set or a compared literal,"
                    + " not both; take the comparison away first");
        }
    }

    /** Whether a vertex of a meaning may stand beneath a parent, however many children the parent has. */
    private void checkPlace(ConceptSetSpecification parent, ConceptSetSpecificationSemantic child) {
        ConceptSetSpecificationSemantic parentSemantic = parent.semantic();
        if (!parentSemantic.admits(child)) {
            throw new ConceptSetSpecificationRefusal(doesNotSit(child, parentSemantic));
        }
        if (expression.withinGroup(parent) && !child.standsInGroup()) {
            throw new ConceptSetSpecificationRefusal(GROUP_RULE + "; " + child.describe() + " does not");
        }
    }

    /** A vertex about to stand inside a group, and every operand beneath it through Set AND and Set OR. */
    private static void checkStandsInGroup(ConceptSetSpecification vertex) {
        ConceptSetSpecificationSemantic semantic = vertex.semantic();
        if (!semantic.standsInGroup()) {
            throw new ConceptSetSpecificationRefusal(GROUP_RULE + "; " + semantic.describe() + " does not");
        }
        if (semantic.shape == Shape.SET) {
            for (ConceptSetSpecification operand : vertex.children()) {
                checkStandsInGroup(operand);
            }
        }
    }

    private static String doesNotSit(ConceptSetSpecificationSemantic child, ConceptSetSpecificationSemantic parent) {
        if (parent.shape == Shape.COUNT) {
            return "A count is over one attribute refinement, not " + child.describe()
                    + (child.shape == Shape.GROUP ? "; a count on an attribute group has no construct yet" : "");
        }
        if (parent.shape == Shape.GROUP) {
            return GROUP_RULE + "; " + child.describe() + " does not";
        }
        return child.describe() + " does not sit under " + parent.describe();
    }

    /** Why a vertex of a meaning takes no further child. */
    private static String full(ConceptSetSpecificationSemantic parent) {
        String name = parent.describe();
        return switch (parent.shape) {
            case ROOT -> "A specification has one expression; join two with Set AND or Set OR";
            case CONCEPT, ANY -> name + " takes nothing beneath it";
            case HIERARCHY, EXTREME, MEMBERSHIP, HISTORY, TIME_FILTER -> name + " takes one operand";
            case GROUP -> "An attribute group takes one attribute refinement or count, or one Set AND or Set OR of them";
            case COUNT -> "A count is over one attribute refinement";
            case SET -> name + " takes any number of operands";
            case DIFFERENCE -> name + " takes two sets: the one taken from, then the one taken away";
            case ATTRIBUTE -> "An attribute refinement takes its attribute, then its value";
            case PROJECTION -> "An attribute value projection takes a set, then an attribute";
            case VALUE_FILTER -> name + " takes the set it filters, then the values it allows";
        };
    }

    private static void requireShape(ConceptSetSpecificationSemantic meaning, Shape shape, String what) {
        if (meaning.shape != shape) {
            throw new ConceptSetSpecificationRefusal(meaning.describe() + " is not " + what);
        }
    }

    private static void checkComparison(ConceptFacade comparison, Object literal) {
        if (comparison == null || !isOneOf(comparison, COMPARISONS)) {
            throw new ConceptSetSpecificationRefusal("A comparison is equal to, less than, less than or equal to,"
                    + " greater than, or greater than or equal to");
        }
        switch (literal) {
            case Integer _ -> {
                // any comparison
            }
            case BigDecimal _ -> {
                // any comparison
            }
            case String _ -> equalOnly(comparison);
            case Boolean _ -> equalOnly(comparison);
            case null, default -> throw new ConceptSetSpecificationRefusal(
                    "A literal is an integer, a decimal, text, or true or false");
        }
    }

    private static void equalOnly(ConceptFacade comparison) {
        if (comparison.nid() != KometConcept.EQUAL_TO.nid()) {
            throw new ConceptSetSpecificationRefusal("Text and true or false compare by equal to only");
        }
    }

    private static void checkCounts(int least, Integer greatest) {
        if (least < 0) {
            throw new ConceptSetSpecificationRefusal("A least count is zero or more");
        }
        if (greatest != null && greatest < least) {
            throw new ConceptSetSpecificationRefusal("A greatest count is not below the least count");
        }
    }

    private static void checkProfile(ConceptFacade profile) {
        if (!isOneOf(profile, HISTORY_PROFILES)) {
            throw new ConceptSetSpecificationRefusal("A history profile is the minimum, the moderate or the maximum"
                    + " history profile");
        }
    }

    private static void checkTime(ConceptFacade comparison, Instant time) {
        if (comparison == null || !isOneOf(comparison, COMPARISONS)) {
            throw new ConceptSetSpecificationRefusal("A comparison is equal to, less than, less than or equal to,"
                    + " greater than, or greater than or equal to");
        }
        if (time == null) {
            throw new ConceptSetSpecificationRefusal("A filter on time compares with a time");
        }
    }

    private static boolean isOneOf(ConceptFacade concept, List<ConceptFacade> allowed) {
        for (ConceptFacade candidate : allowed) {
            if (candidate.nid() == concept.nid()) {
                return true;
            }
        }
        return false;
    }

    // ── The tree ──────────────────────────────────────────────────────────────

    private EntityVertex newVertex(ConceptSetSpecificationSemantic semantic) {
        EntityVertex vertex = EntityVertex.make(vertexUuids.get(), semantic.nid);
        builder.addVertex(vertex);
        return vertex;
    }

    /** Adds a vertex with no properties as the last child of a parent. */
    private ConceptSetSpecification plain(ConceptSetSpecification parent, ConceptSetSpecificationSemantic semantic) {
        admit(parent, semantic);
        return attach(newVertex(semantic), parent);
    }

    private ConceptSetSpecification attach(EntityVertex child, ConceptSetSpecification parent) {
        builder.addEdge(child.vertexIndex(), parent.vertexIndex());
        return ConceptSetSpecificationAdaptor.make(expression, child.vertexIndex(),
                ConceptSetSpecificationSemantic.get(child.getMeaningNid()));
    }

    private static void putCounts(EntityVertex vertex, int least, Integer greatest) {
        vertex.putUncommittedProperty(KometConcept.LEAST_COUNT.nid(), least);
        if (greatest != null) {
            vertex.putUncommittedProperty(KometConcept.GREATEST_COUNT.nid(), greatest);
        }
        vertex.commitProperties();
    }

    /** Takes properties from a vertex; the others stay as they are. */
    private static void without(EntityVertex vertex, long... keys) {
        ImmutableLongObjectMap<Object> properties = vertex.properties();
        MutableLongObjectMap<Object> kept = LongObjectMaps.mutable.empty();
        if (properties != null) {
            kept.putAll(properties);
        }
        for (long key : keys) {
            kept.removeKey(key);
        }
        vertex.setProperties(kept);
    }

    /** Each vertex's children, in order, by vertex index: a copy to rearrange. */
    private Map<Integer, List<Integer>> childrenByIndex() {
        Map<Integer, List<Integer>> children = new HashMap<>();
        builder.successorMap().forEachKeyValue((parent, successors) -> {
            List<Integer> list = new ArrayList<>(successors.size());
            successors.forEach(list::add);
            children.put(parent, list);
        });
        return children;
    }

    /**
     * Rebuilds the tree from each vertex's children as given. Every vertex reached from the root
     * keeps its identity, its meaning and its properties; a vertex no longer reached is gone.
     */
    private void replant(Map<Integer, List<Integer>> children) {
        DiTreeEntity.Builder old = builder;
        DiTreeEntity.Builder fresh = DiTreeEntity.builder();
        plant(old, fresh, old.root().vertexIndex(), children, -1);
        builder = fresh;
        expression = new ConceptSetSpecificationExpression(builder);
    }

    private static void plant(DiTreeEntity.Builder old, DiTreeEntity.Builder fresh, int oldIndex,
                              Map<Integer, List<Integer>> children, int newParentIndex) {
        EntityVertex copy = old.vertex(oldIndex).copyWithUnassignedIndex();
        fresh.addVertex(copy);
        if (newParentIndex < 0) {
            fresh.setRoot(copy);
        } else {
            fresh.addEdge(copy.vertexIndex(), newParentIndex);
        }
        for (int child : children.getOrDefault(oldIndex, List.of())) {
            plant(old, fresh, child, children, copy.vertexIndex());
        }
    }
}
