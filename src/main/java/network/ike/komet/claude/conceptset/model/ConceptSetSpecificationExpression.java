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

import dev.ikm.tinkar.component.graph.DiTree;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.graph.EntityVertex;
import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.list.ImmutableList;
import org.eclipse.collections.api.list.MutableList;

import java.util.Optional;
import java.util.UUID;

/**
 * A concept set specification's tree seen through its adaptor layer: one
 * {@link ConceptSetSpecificationAdaptor} for each vertex, typed by the vertex's meaning
 * (IKE-Network/ike-issues#1312). The analogue of {@code ComplexConceptExpression},
 * {@code AnfExpression} and {@code LogicalExpression}.
 */
public final class ConceptSetSpecificationExpression {

    private final DiTree<EntityVertex> sourceGraph;
    private final MutableList<ConceptSetSpecificationAdaptor> adaptors;

    /**
     * Builds the adaptor view over a specification's source graph, a built {@link DiTreeEntity} or a
     * {@link DiTreeEntity.Builder}.
     *
     * @param sourceGraph the specification tree
     * @throws IllegalStateException if a vertex's meaning is not a concept set specification meaning,
     *                               or the root is not the concept set specification root
     */
    public ConceptSetSpecificationExpression(DiTree<EntityVertex> sourceGraph) {
        this.sourceGraph = sourceGraph;
        int vertexCount = sourceGraph.vertexMap().size();
        this.adaptors = Lists.mutable.ofInitialCapacity(vertexCount);
        for (int i = 0; i < vertexCount; i++) {
            EntityVertex vertex = sourceGraph.vertex(i);
            if (vertex == null) {
                adaptors.add(null);
                continue;
            }
            ConceptSetSpecificationAdaptor.make(this, i, ConceptSetSpecificationSemantic.get(vertex.getMeaningNid()));
        }
        EntityVertex root = sourceGraph.root();
        if (root != null && root.getMeaningNid() != ConceptSetSpecificationSemantic.ROOT.nid) {
            throw new IllegalStateException("A concept set specification tree's root is the concept set specification root, not a "
                    + ConceptSetSpecificationSemantic.get(root.getMeaningNid()).describe());
        }
    }

    /**
     * Wraps a built specification tree as an expression.
     *
     * @param tree the built specification tree
     * @return the adaptor view
     */
    public static ConceptSetSpecificationExpression from(DiTreeEntity tree) {
        return new ConceptSetSpecificationExpression(tree);
    }

    /** Package-private: the mutable adaptor list adaptors register themselves into. */
    MutableList<ConceptSetSpecificationAdaptor> mutableAdaptors() {
        return adaptors;
    }

    /** Package-private: the adaptor at a vertex index. */
    ConceptSetSpecification adaptor(int vertexIndex) {
        return adaptors.get(vertexIndex);
    }

    /** @return the tree this expression adapts */
    public DiTree<EntityVertex> sourceGraph() {
        return sourceGraph;
    }

    /** @return the root, the specification */
    public ConceptSetSpecification.Root root() {
        return (ConceptSetSpecification.Root) adaptor(sourceGraph.root().vertexIndex());
    }

    /**
     * The vertex with an identity, which persists across versions and across a builder's edits.
     *
     * @param vertexUuid the vertex's identity
     * @return its adaptor, or null when the tree has no such vertex
     */
    public ConceptSetSpecification vertex(UUID vertexUuid) {
        for (ConceptSetSpecificationAdaptor adaptor : adaptors) {
            if (adaptor != null && adaptor.vertexUUID().equals(vertexUuid)) {
                return adaptor;
            }
        }
        return null;
    }

    /**
     * The vertex a vertex sits beneath.
     *
     * @param child a vertex of this tree
     * @return its parent, or empty for the root
     */
    public Optional<ConceptSetSpecification> parentOf(ConceptSetSpecification child) {
        EntityVertex vertex = sourceGraph.vertex(child.vertexIndex());
        return sourceGraph.predecessor(vertex).map(parent -> adaptor(parent.vertexIndex()));
    }

    /**
     * Whether a vertex stands inside an attribute group: beneath an attribute group vertex with
     * only Set AND and Set OR between them, where only attribute tests may stand.
     *
     * @param vertex a vertex of this tree
     * @return true when the vertex is an attribute group, or reaches one upward through sets only
     */
    public boolean withinGroup(ConceptSetSpecification vertex) {
        ConceptSetSpecification at = vertex;
        while (at != null) {
            ConceptSetSpecificationSemantic.Shape shape = at.semantic().shape;
            if (shape == ConceptSetSpecificationSemantic.Shape.GROUP) {
                return true;
            }
            if (shape != ConceptSetSpecificationSemantic.Shape.SET) {
                return false;
            }
            at = parentOf(at).orElse(null);
        }
        return false;
    }

    /**
     * @param type an adaptor type
     * @param <A>  the type
     * @return every vertex of that type, in vertex order
     */
    public <A extends ConceptSetSpecification> ImmutableList<A> nodesOfType(Class<A> type) {
        MutableList<A> result = Lists.mutable.empty();
        for (ConceptSetSpecificationAdaptor adaptor : adaptors) {
            if (type.isInstance(adaptor)) {
                result.add(type.cast(adaptor));
            }
        }
        return result.toImmutable();
    }
}
