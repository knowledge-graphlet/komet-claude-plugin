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
package network.ike.komet.claude.conceptset.evaluation;

import dev.ikm.tinkar.coordinate.stamp.calculator.Latest;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.SemanticEntity;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.terms.State;

import java.util.HashSet;
import java.util.Iterator;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.LongFunction;
import java.util.stream.Gatherer;
import java.util.stream.Stream;

/**
 * The stream stages the evaluation of a concept set specification is built from
 * (IKE-Network/ike-issues#1445). Each is a {@link Gatherer}: a stage that keeps state, emits none
 * or many elements for each one it reads, and stops the stream early.
 *
 * <p>All three stop when the run is cancelled. A stream that stopped that way is not a result: the
 * caller checks for the cancellation after it.
 */
final class ConceptSetGatherers {

    private ConceptSetGatherers() {
    }

    /**
     * Passes every element on until the run is cancelled, and then stops the stream.
     *
     * @param cancelled whether the run is cancelled
     * @param <T>       the element type
     * @return the stage
     */
    static <T> Gatherer<T, ?, T> untilCancelled(BooleanSupplier cancelled) {
        return Gatherer.ofSequential(Gatherer.Integrator.<Void, T, T>of(
                (_, element, downstream) -> !cancelled.getAsBoolean() && downstream.push(element)));
    }

    /**
     * The members of a reference set, from its membership semantics: each semantic's latest version
     * is read under the view, and the component an active one refers to is emitted, once.
     *
     * @param view      the view the memberships are read under
     * @param cancelled whether the run is cancelled
     * @return the stage, from a pattern's semantics to the nids of the components they list
     */
    static Gatherer<SemanticEntity<SemanticEntityVersion>, ?, Long> members(ViewCalculator view,
                                                                           BooleanSupplier cancelled) {
        return Gatherer.<SemanticEntity<SemanticEntityVersion>, Set<Long>, Long>ofSequential(
                HashSet::new,
                Gatherer.Integrator.of((seen, semantic, downstream) -> {
                    if (cancelled.getAsBoolean()) {
                        return false;
                    }
                    if (active(view, semantic) && seen.add(semantic.referencedComponentNid())) {
                        return downstream.push(semantic.referencedComponentNid());
                    }
                    return true;
                }));
    }

    /**
     * The reference sets that list any of a stream of concepts: for each concept, the reference
     * sets of its active membership semantics are emitted, each reference set once.
     *
     * @param view           the view the memberships are read under
     * @param referenceSetOf the concept that names the reference set a pattern is, or empty for a
     *                       pattern that is not a reference set
     * @param cancelled      whether the run is cancelled
     * @return the stage, from concept nids to the nids of the concepts that name reference sets
     */
    static Gatherer<Long, ?, Long> referenceSetsContaining(ViewCalculator view,
                                                           LongFunction<OptionalLong> referenceSetOf,
                                                           BooleanSupplier cancelled) {
        return Gatherer.<Long, Set<Long>, Long>ofSequential(
                HashSet::new,
                Gatherer.Integrator.of((seen, concept, downstream) -> {
                    if (cancelled.getAsBoolean()) {
                        return false;
                    }
                    try (Stream<SemanticEntity<SemanticEntityVersion>> semantics =
                                 EntityService.get().semanticsForComponent(concept)) {
                        Iterator<SemanticEntity<SemanticEntityVersion>> each = semantics.sequential().iterator();
                        while (each.hasNext()) {
                            SemanticEntity<SemanticEntityVersion> semantic = each.next();
                            OptionalLong referenceSet = referenceSetOf.apply(semantic.patternNid());
                            if (referenceSet.isPresent() && !seen.contains(referenceSet.getAsLong())
                                    && active(view, semantic)) {
                                seen.add(referenceSet.getAsLong());
                                if (!downstream.push(referenceSet.getAsLong())) {
                                    return false;
                                }
                            }
                        }
                    }
                    return true;
                }));
    }

    private static boolean active(ViewCalculator view, SemanticEntity<SemanticEntityVersion> semantic) {
        if (semantic.versions().isEmpty()) {
            // a membership that was written and discarded has no version left
            return false;
        }
        Latest<SemanticEntityVersion> latest = view.latest(semantic);
        return latest.isPresent() && latest.get().stamp().state() == State.ACTIVE;
    }
}
