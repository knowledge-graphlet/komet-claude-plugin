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

import dev.ikm.tinkar.entity.graph.EntityVertex;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.KernelConcept;
import network.ike.foundation.ike.bindings.IkeConcept;
import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.list.ImmutableList;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.api.list.primitive.ImmutableIntList;

import java.time.Instant;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Base for every vertex of a concept set specification's tree, mirroring
 * {@code ComplexConceptAdaptor}: it wraps a vertex index within an enclosing
 * {@link ConceptSetSpecificationExpression}, registers itself into the expression's adaptor list on
 * construction, and reads its accessors from the vertex's properties and children, which are the
 * only persistent state (IKE-Network/ike-issues#1312).
 */
public abstract sealed class ConceptSetSpecificationAdaptor implements ConceptSetSpecification
        permits ConceptSetSpecificationAdaptor.RootAdaptor, ConceptSetSpecificationAdaptor.ConceptReferenceAdaptor,
        ConceptSetSpecificationAdaptor.AnyConceptAdaptor, ConceptSetSpecificationAdaptor.HierarchyAdaptor,
        ConceptSetSpecificationAdaptor.ExtremeAdaptor, ConceptSetSpecificationAdaptor.MembershipAdaptor,
        ConceptSetSpecificationAdaptor.SetOperationAdaptor, ConceptSetSpecificationAdaptor.DifferenceAdaptor,
        ConceptSetSpecificationAdaptor.AttributeRefinementAdaptor, ConceptSetSpecificationAdaptor.AttributeGroupAdaptor,
        ConceptSetSpecificationAdaptor.AttributeCountAdaptor, ConceptSetSpecificationAdaptor.ProjectionAdaptor,
        ConceptSetSpecificationAdaptor.HistoryExtensionAdaptor, ConceptSetSpecificationAdaptor.ValueFilterAdaptor,
        ConceptSetSpecificationAdaptor.TimeFilterAdaptor {

    final ConceptSetSpecificationExpression adaptedExpression;
    final int vertexIndex;

    ConceptSetSpecificationAdaptor(ConceptSetSpecificationExpression adaptedExpression, int vertexIndex) {
        this.adaptedExpression = adaptedExpression;
        this.vertexIndex = vertexIndex;
        MutableList<ConceptSetSpecificationAdaptor> adaptors = adaptedExpression.mutableAdaptors();
        if (vertexIndex > -1 && vertexIndex < adaptors.size()) {
            adaptors.set(vertexIndex, this);
        } else if (vertexIndex == adaptors.size()) {
            adaptors.add(this);
        } else {
            while (vertexIndex > adaptors.size()) {
                adaptors.add(null);
            }
            adaptors.add(this);
        }
    }

    /**
     * Makes the adaptor for a vertex, by the shape of its meaning: one exhaustive switch, so a
     * shape without its adaptor does not compile.
     *
     * @param expression  the enclosing expression
     * @param vertexIndex the vertex's index
     * @param semantic    the vertex's meaning
     * @return the adaptor, registered into the expression
     */
    static ConceptSetSpecificationAdaptor make(ConceptSetSpecificationExpression expression, int vertexIndex,
                                           ConceptSetSpecificationSemantic semantic) {
        return switch (semantic.shape) {
            case ROOT -> new RootAdaptor(expression, vertexIndex);
            case CONCEPT -> new ConceptReferenceAdaptor(expression, vertexIndex);
            case ANY -> new AnyConceptAdaptor(expression, vertexIndex);
            case HIERARCHY -> new HierarchyAdaptor(expression, vertexIndex);
            case EXTREME -> new ExtremeAdaptor(expression, vertexIndex);
            case MEMBERSHIP -> new MembershipAdaptor(expression, vertexIndex);
            case SET -> new SetOperationAdaptor(expression, vertexIndex);
            case DIFFERENCE -> new DifferenceAdaptor(expression, vertexIndex);
            case ATTRIBUTE -> new AttributeRefinementAdaptor(expression, vertexIndex);
            case GROUP -> new AttributeGroupAdaptor(expression, vertexIndex);
            case COUNT -> new AttributeCountAdaptor(expression, vertexIndex);
            case PROJECTION -> new ProjectionAdaptor(expression, vertexIndex);
            case HISTORY -> new HistoryExtensionAdaptor(expression, vertexIndex);
            case VALUE_FILTER -> new ValueFilterAdaptor(expression, vertexIndex);
            case TIME_FILTER -> new TimeFilterAdaptor(expression, vertexIndex);
        };
    }

    @Override
    public int vertexIndex() {
        return vertexIndex;
    }

    @Override
    public UUID vertexUUID() {
        return vertex().asUuid();
    }

    @Override
    public ConceptSetSpecificationSemantic semantic() {
        return ConceptSetSpecificationSemantic.get(vertex().getMeaningNid());
    }

    EntityVertex vertex() {
        return adaptedExpression.sourceGraph().vertex(vertexIndex);
    }

    @Override
    public ImmutableList<ConceptSetSpecification> children() {
        // Through the successor map, as the ANF and complex concept adaptors do: a tree builder's
        // successors(int) has no answer for a vertex nothing has been attached to yet.
        ImmutableIntList successors = adaptedExpression.sourceGraph().successorMap().get(vertexIndex);
        if (successors == null) {
            return Lists.immutable.empty();
        }
        MutableList<ConceptSetSpecification> result = Lists.mutable.ofInitialCapacity(successors.size());
        for (int childIndex : successors.toArray()) {
            result.add(adaptedExpression.adaptor(childIndex));
        }
        return result.toImmutable();
    }

    /** The child at a place, first or second, when the vertex has that many. */
    Optional<ConceptSetSpecification> child(int place) {
        ImmutableList<ConceptSetSpecification> children = children();
        return place < children.size() ? Optional.of(children.get(place)) : Optional.empty();
    }

    Optional<ConceptFacade> conceptProperty(ConceptFacade key) {
        Object value = vertex().propertyFast(key);
        return value instanceof ConceptFacade concept ? Optional.of(concept) : Optional.empty();
    }

    OptionalInt intProperty(ConceptFacade key) {
        Object value = vertex().propertyFast(key);
        return value instanceof Integer number ? OptionalInt.of(number) : OptionalInt.empty();
    }

    @Override
    public String toString() {
        return getClass().getSimpleName() + "[" + vertexIndex + "]";
    }

    /** The specification. */
    public static final class RootAdaptor extends ConceptSetSpecificationAdaptor implements ConceptSetSpecification.Root {
        RootAdaptor(ConceptSetSpecificationExpression expression, int vertexIndex) {
            super(expression, vertexIndex);
        }

        @Override
        public Optional<ConceptSetSpecification> expression() {
            return child(0);
        }
    }

    /** One concept. */
    public static final class ConceptReferenceAdaptor extends ConceptSetSpecificationAdaptor
            implements ConceptSetSpecification.ConceptReference {
        ConceptReferenceAdaptor(ConceptSetSpecificationExpression expression, int vertexIndex) {
            super(expression, vertexIndex);
        }

        @Override
        public Optional<ConceptFacade> concept() {
            return conceptProperty(KernelConcept.CONCEPT_REFERENCE);
        }
    }

    /** Every concept. */
    public static final class AnyConceptAdaptor extends ConceptSetSpecificationAdaptor
            implements ConceptSetSpecification.AnyConcept {
        AnyConceptAdaptor(ConceptSetSpecificationExpression expression, int vertexIndex) {
            super(expression, vertexIndex);
        }
    }

    /** A hierarchy operator. */
    public static final class HierarchyAdaptor extends ConceptSetSpecificationAdaptor
            implements ConceptSetSpecification.Hierarchy {
        HierarchyAdaptor(ConceptSetSpecificationExpression expression, int vertexIndex) {
            super(expression, vertexIndex);
        }

        @Override
        public Optional<ConceptSetSpecification> operand() {
            return child(0);
        }

        @Override
        public boolean upward() {
            return semantic().upward;
        }

        @Override
        public boolean oneLevel() {
            return semantic().oneLevel;
        }

        @Override
        public boolean orSelf() {
            return semantic().orSelf;
        }
    }

    /** The top or the bottom of a concept set. */
    public static final class ExtremeAdaptor extends ConceptSetSpecificationAdaptor
            implements ConceptSetSpecification.Extreme {
        ExtremeAdaptor(ConceptSetSpecificationExpression expression, int vertexIndex) {
            super(expression, vertexIndex);
        }

        @Override
        public Optional<ConceptSetSpecification> operand() {
            return child(0);
        }

        @Override
        public boolean top() {
            return semantic() == ConceptSetSpecificationSemantic.TOP_OF;
        }
    }

    /** Member of reference set, or Reference set containing any of. */
    public static final class MembershipAdaptor extends ConceptSetSpecificationAdaptor
            implements ConceptSetSpecification.Membership {
        MembershipAdaptor(ConceptSetSpecificationExpression expression, int vertexIndex) {
            super(expression, vertexIndex);
        }

        @Override
        public Optional<ConceptSetSpecification> operand() {
            return child(0);
        }

        @Override
        public boolean yieldsReferenceSets() {
            return semantic() == ConceptSetSpecificationSemantic.REFERENCE_SET_CONTAINING;
        }
    }

    /** Set AND or Set OR. */
    public static final class SetOperationAdaptor extends ConceptSetSpecificationAdaptor
            implements ConceptSetSpecification.SetOperation {
        SetOperationAdaptor(ConceptSetSpecificationExpression expression, int vertexIndex) {
            super(expression, vertexIndex);
        }

        @Override
        public boolean and() {
            return semantic() == ConceptSetSpecificationSemantic.SET_AND;
        }

        @Override
        public ImmutableList<ConceptSetSpecification> operands() {
            return children();
        }
    }

    /** Set difference. */
    public static final class DifferenceAdaptor extends ConceptSetSpecificationAdaptor
            implements ConceptSetSpecification.Difference {
        DifferenceAdaptor(ConceptSetSpecificationExpression expression, int vertexIndex) {
            super(expression, vertexIndex);
        }

        @Override
        public Optional<ConceptSetSpecification> from() {
            return child(0);
        }

        @Override
        public Optional<ConceptSetSpecification> without() {
            return child(1);
        }
    }

    /** An attribute refinement. */
    public static final class AttributeRefinementAdaptor extends ConceptSetSpecificationAdaptor
            implements ConceptSetSpecification.AttributeRefinement {
        AttributeRefinementAdaptor(ConceptSetSpecificationExpression expression, int vertexIndex) {
            super(expression, vertexIndex);
        }

        @Override
        public Optional<ConceptSetSpecification> attribute() {
            return child(0);
        }

        @Override
        public Optional<ConceptSetSpecification> value() {
            return child(1);
        }

        @Override
        public Optional<ConceptFacade> comparison() {
            return conceptProperty(KernelConcept.CONCRETE_DOMAIN_OPERATOR);
        }

        @Override
        public Optional<Object> literal() {
            return Optional.ofNullable(vertex().propertyFast(KernelConcept.LITERAL_VALUE));
        }
    }

    /** An attribute group. */
    public static final class AttributeGroupAdaptor extends ConceptSetSpecificationAdaptor
            implements ConceptSetSpecification.AttributeGroup {
        AttributeGroupAdaptor(ConceptSetSpecificationExpression expression, int vertexIndex) {
            super(expression, vertexIndex);
        }

        @Override
        public Optional<ConceptSetSpecification> operand() {
            return child(0);
        }
    }

    /** A count over an attribute refinement. */
    public static final class AttributeCountAdaptor extends ConceptSetSpecificationAdaptor
            implements ConceptSetSpecification.AttributeCount {
        AttributeCountAdaptor(ConceptSetSpecificationExpression expression, int vertexIndex) {
            super(expression, vertexIndex);
        }

        @Override
        public Optional<ConceptSetSpecification> operand() {
            return child(0);
        }

        @Override
        public OptionalInt least() {
            return intProperty(IkeConcept.LEAST_COUNT);
        }

        @Override
        public OptionalInt greatest() {
            return intProperty(IkeConcept.GREATEST_COUNT);
        }
    }

    /** An attribute value projection. */
    public static final class ProjectionAdaptor extends ConceptSetSpecificationAdaptor
            implements ConceptSetSpecification.Projection {
        ProjectionAdaptor(ConceptSetSpecificationExpression expression, int vertexIndex) {
            super(expression, vertexIndex);
        }

        @Override
        public Optional<ConceptSetSpecification> source() {
            return child(0);
        }

        @Override
        public Optional<ConceptSetSpecification> attribute() {
            return child(1);
        }
    }

    /** A history extension. */
    public static final class HistoryExtensionAdaptor extends ConceptSetSpecificationAdaptor
            implements ConceptSetSpecification.HistoryExtension {
        HistoryExtensionAdaptor(ConceptSetSpecificationExpression expression, int vertexIndex) {
            super(expression, vertexIndex);
        }

        @Override
        public Optional<ConceptSetSpecification> operand() {
            return child(0);
        }

        @Override
        public Optional<ConceptFacade> profile() {
            return conceptProperty(IkeConcept.HISTORY_PROFILE);
        }
    }

    /** A filter on status, module or path. */
    public static final class ValueFilterAdaptor extends ConceptSetSpecificationAdaptor
            implements ConceptSetSpecification.ValueFilter {
        ValueFilterAdaptor(ConceptSetSpecificationExpression expression, int vertexIndex) {
            super(expression, vertexIndex);
        }

        @Override
        public Optional<ConceptSetSpecification> filtered() {
            return child(0);
        }

        @Override
        public Optional<ConceptSetSpecification> allowed() {
            return child(1);
        }
    }

    /** A filter on time. */
    public static final class TimeFilterAdaptor extends ConceptSetSpecificationAdaptor
            implements ConceptSetSpecification.TimeFilter {
        TimeFilterAdaptor(ConceptSetSpecificationExpression expression, int vertexIndex) {
            super(expression, vertexIndex);
        }

        @Override
        public Optional<ConceptSetSpecification> operand() {
            return child(0);
        }

        @Override
        public Optional<ConceptFacade> comparison() {
            return conceptProperty(KernelConcept.CONCRETE_DOMAIN_OPERATOR);
        }

        @Override
        public Optional<Instant> time() {
            Object value = vertex().propertyFast(KernelConcept.LITERAL_VALUE);
            return value instanceof Instant instant ? Optional.of(instant) : Optional.empty();
        }
    }
}
