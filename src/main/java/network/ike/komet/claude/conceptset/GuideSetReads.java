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
package network.ike.komet.claude.conceptset;

import dev.ikm.tinkar.coordinate.stamp.StateSet;
import dev.ikm.tinkar.coordinate.view.ViewCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculatorWithCache;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.terms.ConceptFacade;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetSpecificationEvaluator;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationBuilder;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationExpression;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationSemantic;
import network.ike.komet.claude.conceptset.text.EclRefusal;
import network.ike.komet.claude.conceptset.text.EclWriter;
import network.ike.komet.claude.conceptset.text.ViewEclConcepts;
import network.ike.komet.document.guide.GuideSetReader;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Reads a concept set for the export of an HL7 guide: the parts of its specification that FHIR's
 * own filters state, the specification as SNOMED's ECL, and its active members under the view.
 */
public final class GuideSetReads implements GuideSetReader {

    /** Public no-arg constructor required by {@link java.util.ServiceLoader}. */
    public GuideSetReads() {
    }

    @Override
    public Optional<Read> read(long concept, ViewCalculator view) {
        if (!ConceptSetSpecificationWrites.namesASet(concept, view)) {
            return Optional.empty();
        }
        Optional<SemanticEntityVersion> version = ConceptSetSpecificationWrites.specificationOf(concept, view);
        if (version.isEmpty()) {
            return Optional.of(incomplete());
        }
        DiTreeEntity tree = ConceptSetSpecificationWrites.treeOf(version.get());
        if (!ConceptSetSpecificationBuilder.wellFormedness(tree).isEmpty() || !new ConceptSetSpecificationBuilder(tree).completeness().isEmpty()) {
            return Optional.of(incomplete());
        }
        ConceptSetSpecification expression = ConceptSetSpecificationExpression.from(tree).root().expression().orElseThrow();
        List<Term> include;
        List<Term> exclude = List.of();
        if (expression instanceof ConceptSetSpecification.Difference difference) {
            include = terms(difference.from().orElseThrow());
            exclude = terms(difference.without().orElseThrow());
            if (exclude == null) {
                include = null;
                exclude = List.of();
            }
        } else {
            include = terms(expression);
        }
        Set<Long> referenced = new LinkedHashSet<>();
        boolean snomeds = named(expression, referenced);
        return Optional.of(new Read(true, include, exclude, snomeds ? ecl(tree, view) : null,
                referenced.stream().mapToLong(Long::longValue).toArray(),
                new ConceptSetSpecificationEvaluator(activeAlone(view)).evaluate(tree).conceptNids().toArray()));
    }

    /**
     * The view with active concepts alone. A value set has active concepts, and HL7's server counts
     * those alone, so the members do not depend on whether the view shows inactive ones. The
     * statuses that a specification itself states stand in place of the view's, as they always do.
     */
    private static ViewCalculator activeAlone(ViewCalculator view) {
        ViewCoordinateRecord coordinate = view.viewCoordinateRecord();
        return ViewCalculatorWithCache.getCalculator(coordinate.withStampCoordinate(
                coordinate.stampCoordinate().withAllowedStates(StateSet.ACTIVE)));
    }

    private static Read incomplete() {
        return new Read(false, null, List.of(), null, new long[0], new long[0]);
    }

    /**
     * A vertex as parts whose sets are joined, each a concept, a concept with every kind of it, or
     * every kind of a concept.
     *
     * @param vertex a vertex of a complete specification
     * @return the parts, or null when the vertex is anything else
     */
    static List<Term> terms(ConceptSetSpecification vertex) {
        return switch (vertex) {
            case ConceptSetSpecification.ConceptReference reference -> List.of(new Term(reference.concept().orElseThrow().nid(), ITSELF));
            case ConceptSetSpecification.Hierarchy hierarchy when !hierarchy.upward() && !hierarchy.oneLevel() -> {
                // every kind of the concepts of a joined set is the kinds of each, joined
                List<Term> of = terms(hierarchy.operand().orElseThrow());
                yield of == null || of.stream().anyMatch(term -> !term.op().equals(ITSELF)) ? null
                        : of.stream().map(term -> new Term(term.concept(), hierarchy.orSelf() ? KINDS_AND_ITSELF : KINDS)).toList();
            }
            case ConceptSetSpecification.SetOperation joined when !joined.and() -> {
                List<Term> all = new ArrayList<>();
                for (ConceptSetSpecification operand : joined.operands()) {
                    List<Term> of = terms(operand);
                    if (of == null) {
                        yield null;
                    }
                    all.addAll(of);
                }
                yield all;
            }
            default -> null;
        };
    }

    /**
     * Collects the concepts a vertex names, and says whether each of its parts is one of SNOMED's
     * ECL. A path filter is Komet's own part. The states of a status filter are words of ECL, not
     * concepts of the text.
     */
    private static boolean named(ConceptSetSpecification vertex, Set<Long> into) {
        if (vertex.semantic() == ConceptSetSpecificationSemantic.PATH_FILTER) {
            return false;
        }
        if (vertex instanceof ConceptSetSpecification.ConceptReference reference) {
            reference.concept().map(ConceptFacade::nid).ifPresent(into::add);
        }
        if (vertex.semantic() == ConceptSetSpecificationSemantic.STATUS_FILTER && vertex instanceof ConceptSetSpecification.ValueFilter filter) {
            return named(filter.filtered().orElseThrow(), into);
        }
        boolean snomeds = true;
        for (ConceptSetSpecification child : vertex.children()) {
            snomeds &= named(child, into);
        }
        return snomeds;
    }

    private static String ecl(DiTreeEntity tree, ViewCalculator view) {
        try {
            return EclWriter.write(tree, new ViewEclConcepts(view));
        } catch (EclRefusal notInEcl) {
            return null;
        }
    }
}
