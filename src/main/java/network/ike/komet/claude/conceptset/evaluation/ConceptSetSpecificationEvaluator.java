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

import dev.ikm.komet.terms.KometConcept;
import dev.ikm.tinkar.coordinate.logic.PremiseType;
import dev.ikm.tinkar.coordinate.navigation.calculator.ConceptBitSet;
import dev.ikm.tinkar.coordinate.navigation.calculator.NavigationHierarchy;
import dev.ikm.tinkar.coordinate.stamp.StateSet;
import dev.ikm.tinkar.coordinate.stamp.calculator.Latest;
import dev.ikm.tinkar.coordinate.view.ViewCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculatorWithCache;
import dev.ikm.tinkar.entity.ConceptEntity;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.EntityVersion;
import dev.ikm.tinkar.entity.PatternEntityVersion;
import dev.ikm.tinkar.entity.SemanticEntity;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.StampEntity;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.graph.EntityVertex;
import dev.ikm.tinkar.terms.ConceptFacade;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationBuilder;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationExpression;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationRefusal;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationSemantic;
import org.eclipse.collections.api.factory.primitive.LongSets;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.LongPredicate;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;
import java.util.stream.Gatherers;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Evaluates a concept set specification: a specification and a view give a set of concepts
 * (IKE-Network/ike-issues#1445). No JavaFX; a run can be cancelled.
 *
 * <p>Every vertex yields a concept set, so the evaluation is one walk of the tree. A set is kept as
 * one bit for each concept ({@link ConceptBitSet}), so Set AND, Set OR and a set less another are
 * worked out a machine word at a time.
 * <ul>
 * <li>A hierarchy operator, and Top of and Bottom of, ask the hierarchy the view's navigation holds
 *     in memory ({@link NavigationHierarchy}), with every status allowed. The hierarchy is walked
 *     once from all the concepts an operand yields, and not once from each of them.</li>
 * <li>Member of reference set reads the membership semantics of the reference sets its operand
 *     names; Reference set containing any of reads them the other way. A reference set is a
 *     pattern whose purpose is Set membership, and the concept that names it is the pattern's
 *     meaning. Both are streams with a gatherer of {@link ConceptSetGatherers}.</li>
 * <li>An attribute refinement, a count over one and an attribute group test a concept's inferred
 *     definition ({@link ConceptDefinition}). In a Set AND they test the concepts its other
 *     operands yield, and not every concept; standing alone they test every concept the view
 *     sees. The definitions are read on virtual threads, a limited number at once, each taking a
 *     share of the concepts at a time.</li>
 * <li>A status filter stands in place of the view's statuses: what it filters is evaluated with
 *     every status allowed, and the concepts whose latest version has an allowed status are kept.
 *     A module filter and a path filter keep the concepts whose latest version under the view is
 *     in an allowed module or on an allowed path. With no path filter the view decides, which is
 *     its path and every path that one inherits from.</li>
 * <li>A time filter compares the time of the latest version under the view: by the day in UTC
 *     when the filter's time is a date, as ECL's effective time is, and by the instant
 *     otherwise.</li>
 * </ul>
 *
 * <p><b>The view's statuses decide which concepts are kept, and nothing else.</b> A view allows
 * some statuses: active, retired, or both. Outside a status filter, each part of a specification
 * is worked out with every status allowed, and of the concepts it yields those whose latest version
 * has a status the view allows are kept. So the hierarchy is walked through a retired concept and
 * through an active one alike, a concept that is named is found whatever its status, a membership
 * and a definition are read as they last stood, and the concepts a specification yields under a
 * view of active concepts and under a view of retired ones are, together, the concepts it yields
 * under a view of both. The statuses of the vertices the view's navigation shows, which a view sets
 * apart from its own, are not asked. Set AND, Set OR, a set less another and the filters only
 * combine or narrow what their operands yield, so they add nothing to this.
 *
 * <p>A history extension is refused by name: it reads historical associations, and no knowledge
 * base here records any yet.
 */
public final class ConceptSetSpecificationEvaluator {

    /** How many definitions are read at once. */
    private static final int READERS = Math.max(2, Runtime.getRuntime().availableProcessors());
    private static final StateSet EVERY_STATUS = StateSet.ACTIVE_INACTIVE_AND_WITHDRAWN;

    private final ViewCalculator view;

    /**
     * @param view the view every version is read under: of a concept, a definition, a membership
     *             and the hierarchy
     */
    public ConceptSetSpecificationEvaluator(ViewCalculator view) {
        if (view == null) {
            throw new IllegalArgumentException("A concept set specification is evaluated under a view");
        }
        this.view = view;
    }

    /**
     * Evaluates a specification to its end.
     *
     * @param tree the specification
     * @return the concepts it yields under the view
     * @throws ConceptSetSpecificationRefusal when the tree is not a complete concept set specification,
     *                                     or has a part that is not evaluated
     */
    public ConceptSetSpecificationResult evaluate(DiTreeEntity tree) {
        return evaluate(tree, () -> false);
    }

    /**
     * Evaluates a specification, stopping when the run is cancelled.
     *
     * @param tree      the specification
     * @param cancelled asked throughout the run; once it answers true the run ends
     * @return the concepts it yields under the view
     * @throws ConceptSetSpecificationRefusal when the tree is not a complete concept set specification,
     *                                     or has a part that is not evaluated
     * @throws CancellationException       when the run was cancelled; there is no partial result
     */
    public ConceptSetSpecificationResult evaluate(DiTreeEntity tree, BooleanSupplier cancelled) {
        if (tree == null || cancelled == null) {
            throw new IllegalArgumentException("An evaluation takes a specification and a way to ask whether it is"
                    + " cancelled");
        }
        List<String> broken = ConceptSetSpecificationBuilder.wellFormedness(tree);
        if (!broken.isEmpty()) {
            throw new ConceptSetSpecificationRefusal("Not a concept set specification: " + String.join("; ", broken));
        }
        List<String> needed = new ConceptSetSpecificationBuilder(tree).completeness();
        if (!needed.isEmpty()) {
            throw new ConceptSetSpecificationRefusal("A specification that is not complete is not evaluated. It still"
                    + " needs " + String.join("; ", needed));
        }
        // Commits are heard from before the store is read, so a change published during the count is
        // one a later check finds; the count's time is when it began to read.
        LaterChanges.listen();
        long countedAt = System.currentTimeMillis();
        Run run = new Run(cancelled);
        ConceptSetSpecification.Root root = ConceptSetSpecificationExpression.from(tree).root();
        ConceptBitSet concepts = run.concepts(root, new Scope(view, false, run));
        run.check();
        return new ConceptSetSpecificationResult(view.viewCoordinateRecord(), LongSets.immutable.of(concepts.toArray()),
                countedAt, readsSets(tree));
    }

    /**
     * Whether a specification reads the members of sets: it has a Member of, or a reference set
     * containing. Only such a specification can be changed by a set's saved members or its
     * specification, both of which are only read through a membership.
     *
     * @param tree the specification
     * @return whether it does
     */
    public static boolean readsSets(DiTreeEntity tree) {
        for (EntityVertex vertex : tree.vertexMap()) {
            long meaning = vertex.getMeaningNid();
            if (ConceptSetSpecificationSemantic.covers(meaning)
                    && ConceptSetSpecificationSemantic.get(meaning).shape == ConceptSetSpecificationSemantic.Shape.MEMBERSHIP) {
                return true;
            }
        }
        return false;
    }

    // ── The view a part of the tree is evaluated under ───────────────────────

    /**
     * A view and what was read under it once: every concept it sees, and its reference sets. A
     * status filter evaluates what it filters under a scope of its own, with every status allowed.
     */
    private static final class Scope {
        private final ViewCalculator view;
        private final boolean everyStatus;
        private final Run run;
        private final Map<Long, OptionalLong> referenceSetOfPattern = new ConcurrentHashMap<>();
        private ConceptBitSet all;
        private Scope open;
        private boolean patternsRead;

        Scope(ViewCalculator view, boolean everyStatus, Run run) {
            this.view = view;
            this.everyStatus = everyStatus;
            this.run = run;
        }

        /** This scope with every status allowed, for what a status filter filters. */
        Scope withEveryStatus() {
            if (everyStatus) {
                return this;
            }
            if (open == null) {
                ViewCoordinateRecord coordinate = view.viewCoordinateRecord();
                open = new Scope(ViewCalculatorWithCache.getCalculator(coordinate
                        .withStampCoordinate(coordinate.stampCoordinate().withAllowedStates(EVERY_STATUS))
                        .withNavigationCoordinate(coordinate.navigationCoordinate().withVertexStates(EVERY_STATUS))),
                        true, run);
            }
            return open;
        }

        /**
         * Whether a nid is a concept with a version this view sees. A concept that was written and
         * discarded has no version left, since a discarded version is withdrawn, and is not seen.
         */
        boolean sees(long nid) {
            return EntityHandle.get(nid).entity().orElse(null) instanceof ConceptEntity<?> concept
                    && !concept.versions().isEmpty()
                    && view.latest(nid).isPresent();
        }

        /**
         * Of some concepts, those this view sees: the ones whose latest version has a status it
         * allows. Where every concept the view sees is already known, that is the concepts in both
         * sets; otherwise each concept's latest version is read once, several at a time.
         */
        ConceptBitSet seen(ConceptBitSet concepts) {
            return all != null ? concepts.and(all) : run.select(concepts, this::sees);
        }

        /** The latest version of a concept under this view, when it sees one. */
        Optional<StampEntity<?>> latestStamp(long nid) {
            if (!sees(nid)) {
                return Optional.empty();
            }
            Latest<EntityVersion> latest = view.latest(nid);
            return latest.isPresent() ? Optional.of(latest.get().stamp()) : Optional.empty();
        }

        /** Every concept this view sees: what Any concept yields. */
        ConceptBitSet all() {
            if (all == null) {
                ConceptBitSet every = ConceptBitSet.empty();
                EntityService.get().forEachConceptEntity(concept -> {
                    if (!run.cancelled.getAsBoolean() && !concept.versions().isEmpty()
                            && view.latest(concept.nid()).isPresent()) {
                        // the pass may call from several threads; a set is built by one at a time
                        synchronized (every) {
                            every.add(concept.nid());
                        }
                    }
                });
                run.check();
                all = every;
            }
            return all;
        }

        /**
         * The concept that names the reference set a pattern is: the pattern's meaning, when its
         * purpose under this view is Set membership, or the term that one replaced.
         */
        OptionalLong referenceSetOf(long patternNid) {
            return referenceSetOfPattern.computeIfAbsent(patternNid, nid -> {
                Latest<PatternEntityVersion> pattern = view.latestPatternEntityVersion(nid);
                if (pattern.isPresent()
                        && (pattern.get().semanticPurposeNid() == KometConcept.SET_MEMBERSHIP.nid()
                        || pattern.get().semanticPurposeNid() == KometConcept.MEMBERSHIP_SEMANTIC.nid())) {
                    return OptionalLong.of(pattern.get().semanticMeaningNid());
                }
                return OptionalLong.empty();
            });
        }

        /** The patterns that are the reference sets some concepts name; every reference set for null. */
        List<Long> referenceSetPatterns(ConceptBitSet names) {
            if (!patternsRead) {
                EntityService.get().forEachPatternEntity(pattern -> referenceSetOf(pattern.nid()));
                patternsRead = true;
            }
            List<Long> patterns = new ArrayList<>();
            referenceSetOfPattern.forEach((pattern, name) -> {
                if (name.isPresent() && (names == null || names.contains(name.getAsLong()))) {
                    patterns.add(pattern);
                }
            });
            patterns.sort(null);
            return patterns;
        }
    }

    // ── One run ──────────────────────────────────────────────────────────────

    private static final class Run {
        /** How many concepts a reader is given at a time. */
        private static final int SHARE = 512;

        private final BooleanSupplier cancelled;

        Run(BooleanSupplier cancelled) {
            this.cancelled = cancelled;
        }

        void check() {
            if (cancelled.getAsBoolean()) {
                throw new CancellationException("The evaluation of the concept set specification was cancelled");
            }
        }

        /**
         * The concepts of a set that pass a test. The set is dealt out in shares, and a limited
         * number of virtual threads each ask the test of a share at a time, so a test that reads the
         * store reads for several concepts at once.
         */
        ConceptBitSet select(ConceptBitSet concepts, LongPredicate keep) {
            long[] nids = concepts.toArray();
            ConceptBitSet kept = ConceptBitSet.empty();
            IntStream.range(0, (nids.length + SHARE - 1) / SHARE).boxed()
                    .gather(ConceptSetGatherers.untilCancelled(cancelled))
                    .gather(Gatherers.mapConcurrent(READERS, share -> {
                        int from = share * SHARE;
                        int to = Math.min(nids.length, from + SHARE);
                        long[] passed = new long[to - from];
                        int count = 0;
                        for (int i = from; i < to && !cancelled.getAsBoolean(); i++) {
                            if (keep.test(nids[i])) {
                                passed[count++] = nids[i];
                            }
                        }
                        return Arrays.copyOf(passed, count);
                    }))
                    .forEach(passed -> {
                        for (long nid : passed) {
                            kept.add(nid);
                        }
                    });
            check();
            return kept;
        }

        /**
         * The concepts a vertex yields. The set is not changed by its caller.
         *
         * <p>Under a view that does not allow every status, a vertex that does more than combine or
         * narrow its operands is worked out with every status allowed, and the concepts the view
         * sees are kept: the view's statuses decide what is kept and never what is matched.
         */
        ConceptBitSet concepts(ConceptSetSpecification vertex, Scope scope) {
            check();
            if (isTest(vertex)) {
                // The definitions are read, and the values they are tested against found, with every
                // status allowed; the concepts tested are the ones the view sees.
                Scope open = scope.withEveryStatus();
                return filter(scope.all(), definitionTest(vertex, open), open);
            }
            if (vertex instanceof ConceptSetSpecification.AnyConcept) {
                // Every concept the view sees: the same set, without a second pass over every concept.
                return scope.all();
            }
            if (!scope.everyStatus && !combinesOrNarrows(vertex)) {
                Scope open = scope.withEveryStatus();
                return vertex instanceof ConceptSetSpecification.Hierarchy hierarchy
                        ? hierarchy(hierarchy, open, scope)
                        : scope.seen(concepts(vertex, open));
            }
            return switch (vertex) {
                case ConceptSetSpecification.Root root -> concepts(child(root.expression(), root), scope);
                case ConceptSetSpecification.ConceptReference reference -> {
                    long nid = reference.concept().orElseThrow(() -> incomplete(reference)).nid();
                    yield scope.sees(nid) ? ConceptBitSet.of(nid) : ConceptBitSet.empty();
                }
                case ConceptSetSpecification.AnyConcept _ -> scope.all();
                case ConceptSetSpecification.Hierarchy hierarchy -> hierarchy(hierarchy, scope, scope);
                case ConceptSetSpecification.Extreme extreme -> extreme(extreme, scope);
                case ConceptSetSpecification.Membership membership -> membership.yieldsReferenceSets()
                        ? referenceSetsContaining(membership, scope)
                        : members(membership, scope);
                case ConceptSetSpecification.SetOperation set -> set.and() ? conjunction(set, scope) : union(set, scope);
                case ConceptSetSpecification.Difference difference -> {
                    ConceptBitSet from = concepts(child(difference.from(), difference), scope);
                    ConceptSetSpecification without = child(difference.without(), difference);
                    if (without instanceof ConceptSetSpecification.AnyConcept
                            || without instanceof ConceptSetSpecification.Difference
                            || (without instanceof ConceptSetSpecification.SetOperation set && !isTest(set))) {
                        // asked of each concept, so that Any concept inside it is never counted out
                        LongPredicate taken = membership(without, scope);
                        yield from.select(nid -> !taken.test(nid));
                    }
                    yield from.andNot(concepts(without, scope));
                }
                case ConceptSetSpecification.Projection projection -> projection(projection, scope);
                case ConceptSetSpecification.HistoryExtension history -> throw new ConceptSetSpecificationRefusal(
                        history.semantic().describe() + " is not evaluated yet: it reads historical associations,"
                                + " and no knowledge base here records any");
                case ConceptSetSpecification.ValueFilter filter -> valueFilter(filter, scope);
                case ConceptSetSpecification.TimeFilter filter -> timeFilter(filter, scope);
                default -> throw new IllegalStateException("No evaluation for " + vertex.semantic().describe());
            };
        }

        /**
         * Whether a concept is among those a vertex yields, without listing them where that can be
         * avoided: Any concept, and a set less another, are asked and not counted out.
         */
        LongPredicate membership(ConceptSetSpecification vertex, Scope scope) {
            return switch (vertex) {
                case ConceptSetSpecification.AnyConcept _ -> _ -> true;
                case ConceptSetSpecification.Difference difference -> {
                    LongPredicate from = membership(child(difference.from(), difference), scope);
                    LongPredicate without = membership(child(difference.without(), difference), scope);
                    yield nid -> from.test(nid) && !without.test(nid);
                }
                case ConceptSetSpecification.SetOperation set when !isTest(set) -> {
                    List<LongPredicate> operands = new ArrayList<>();
                    for (ConceptSetSpecification operand : set.operands()) {
                        operands.add(membership(operand, scope));
                    }
                    yield set.and()
                            ? nid -> operands.stream().allMatch(operand -> operand.test(nid))
                            : nid -> operands.stream().anyMatch(operand -> operand.test(nid));
                }
                default -> concepts(vertex, scope)::contains;
            };
        }

        /**
         * Whether a vertex only combines or narrows what its operands yield: the root, Set AND and
         * Set OR, a set less another, and the filters. Such a vertex yields no concept its operands
         * did not, so the view's statuses are left to its operands; a status filter sets them for
         * what it wraps.
         */
        private static boolean combinesOrNarrows(ConceptSetSpecification vertex) {
            return vertex instanceof ConceptSetSpecification.Root
                    || vertex instanceof ConceptSetSpecification.SetOperation
                    || vertex instanceof ConceptSetSpecification.Difference
                    || vertex instanceof ConceptSetSpecification.ValueFilter
                    || vertex instanceof ConceptSetSpecification.TimeFilter;
        }

        // ── Hierarchy ────────────────────────────────────────────────────────

        /**
         * The concepts a hierarchy operator reaches. The hierarchy is walked with every status
         * allowed, so that a retired concept is reached and an active concept below a retired one
         * is too; the vertices a navigation shows are not asked.
         *
         * @param open a scope with every status allowed: the operand is found and the hierarchy
         *             walked under it
         * @param kept the scope whose view decides which of the concepts reached are yielded; it is
         *             {@code open} itself inside a status filter
         */
        private ConceptBitSet hierarchy(ConceptSetSpecification.Hierarchy operator, Scope open, Scope kept) {
            ConceptSetSpecification operand = child(operator.operand(), operator);
            NavigationHierarchy navigation = open.view.hierarchy();
            if (operand instanceof ConceptSetSpecification.AnyConcept) {
                // Below any concept is every concept with a parent; above any is every concept with a child.
                ConceptBitSet all = kept.all();
                if (operator.orSelf()) {
                    return all;
                }
                return operator.upward() ? navigation.withChildren(all) : navigation.withParents(all);
            }
            // One walk from every concept the operand yields, however many there are.
            ConceptBitSet from = concepts(operand, open);
            ConceptBitSet reached = operator.upward()
                    ? (operator.oneLevel() ? navigation.parentsOf(from) : navigation.ancestorsOf(from))
                    : (operator.oneLevel() ? navigation.childrenOf(from) : navigation.descendantsOf(from));
            check();
            if (operator.orSelf()) {
                reached.addAll(from);
            }
            // A navigation that shows every status does not ask whether a concept is on the view's
            // path, at its time and in its modules: that is asked here, with the status.
            return kept.seen(reached);
        }

        /**
         * Top of: the members with no other member above them. Bottom of: with none below. The
         * hierarchy answers for the whole set at once.
         */
        private ConceptBitSet extreme(ConceptSetSpecification.Extreme extreme, Scope scope) {
            ConceptBitSet of = concepts(child(extreme.operand(), extreme), scope);
            NavigationHierarchy navigation = scope.view.hierarchy();
            return extreme.top() ? navigation.withNoneAbove(of) : navigation.withNoneBelow(of);
        }

        // ── Reference sets ───────────────────────────────────────────────────

        private ConceptBitSet members(ConceptSetSpecification.Membership membership, Scope scope) {
            ConceptSetSpecification operand = child(membership.operand(), membership);
            List<Long> patterns = scope.referenceSetPatterns(
                    operand instanceof ConceptSetSpecification.AnyConcept ? null : concepts(operand, scope));
            ConceptBitSet members = ConceptBitSet.empty();
            for (long pattern : patterns) {
                try (Stream<SemanticEntity<SemanticEntityVersion>> semantics =
                             EntityService.get().semanticsOfPattern(pattern)) {
                    semantics.sequential()
                            .gather(ConceptSetGatherers.members(scope.view, cancelled))
                            .filter(scope::sees)
                            .forEach(members::add);
                }
                check();
            }
            return members;
        }

        private ConceptBitSet referenceSetsContaining(ConceptSetSpecification.Membership membership, Scope scope) {
            ConceptBitSet of = concepts(child(membership.operand(), membership), scope);
            ConceptBitSet referenceSets = ConceptBitSet.empty();
            Arrays.stream(of.toArray()).boxed()
                    .gather(ConceptSetGatherers.referenceSetsContaining(scope.view, scope::referenceSetOf, cancelled))
                    .filter(scope::sees)
                    .forEach(referenceSets::add);
            check();
            return referenceSets;
        }

        // ── Sets ─────────────────────────────────────────────────────────────

        /**
         * Set AND: the concepts every operand yields. The operands that test attributes are asked of
         * the concepts the others yield, so a refinement reads the definitions of its focus alone.
         */
        private ConceptBitSet conjunction(ConceptSetSpecification.SetOperation and, Scope scope) {
            // What is tested is what the other operands yield under the view; the definitions are
            // read, and the values they are tested against found, with every status allowed.
            Scope open = scope.withEveryStatus();
            List<Predicate<ConceptDefinition>> tests = new ArrayList<>();
            ConceptBitSet yielded = null;
            for (ConceptSetSpecification operand : and.operands()) {
                if (isTest(operand)) {
                    tests.add(definitionTest(operand, open));
                } else if (!(operand instanceof ConceptSetSpecification.AnyConcept)) {
                    ConceptBitSet next = concepts(operand, scope);
                    yielded = yielded == null ? next : yielded.and(next);
                }
            }
            if (yielded == null) {
                yielded = scope.all();
            }
            if (tests.isEmpty()) {
                return yielded;
            }
            return filter(yielded, definition -> tests.stream().allMatch(test -> test.test(definition)), open);
        }

        private ConceptBitSet union(ConceptSetSpecification.SetOperation or, Scope scope) {
            ConceptBitSet union = ConceptBitSet.empty();
            for (ConceptSetSpecification operand : or.operands()) {
                union.addAll(concepts(operand, scope));
            }
            return union;
        }

        /** The values of an attribute on the concepts of a set. */
        private ConceptBitSet projection(ConceptSetSpecification.Projection projection, Scope scope) {
            ConceptBitSet sources = concepts(child(projection.source(), projection), scope);
            LongPredicate attribute = membership(child(projection.attribute(), projection), scope);
            ConceptBitSet values = ConceptBitSet.empty();
            Arrays.stream(sources.toArray()).boxed()
                    .gather(ConceptSetGatherers.untilCancelled(cancelled))
                    .gather(Gatherers.mapConcurrent(READERS, nid -> definition(nid, scope)))
                    .forEach(definition -> {
                        for (ConceptDefinition.Attribute stated : definition.all()) {
                            if (!stated.concrete() && attribute.test(stated.typeNid())) {
                                for (long value : stated.values()) {
                                    // a set of concepts: a value that is not a concept is not in it
                                    if (values.index().positionOf(value) >= 0) {
                                        values.add(value);
                                    }
                                }
                            }
                        }
                    });
            check();
            return values;
        }

        // ── Attribute tests ──────────────────────────────────────────────────

        /**
         * Whether a vertex tests a concept's attributes: an attribute refinement, a count over one,
         * an attribute group, or a Set AND or Set OR of nothing but those.
         */
        private static boolean isTest(ConceptSetSpecification vertex) {
            if (vertex instanceof ConceptSetSpecification.SetOperation set) {
                return set.operands().notEmpty() && set.operands().allSatisfy(Run::isTest);
            }
            return vertex.semantic().isAttributeTest();
        }

        /** The concepts of a set whose definition passes a test, each definition read once. */
        private ConceptBitSet filter(ConceptBitSet candidates, Predicate<ConceptDefinition> test, Scope scope) {
            return select(candidates, nid -> test.test(definition(nid, scope)));
        }

        private static ConceptDefinition definition(long nid, Scope scope) {
            Latest<DiTreeEntity> tree = scope.view.getAxiomTreeForEntity(nid, PremiseType.INFERRED);
            return tree.isPresent() ? ConceptDefinition.read(tree.get()) : ConceptDefinition.NONE;
        }

        /** A test of a whole definition: every attribute for a refinement, each group for a group. */
        private Predicate<ConceptDefinition> definitionTest(ConceptSetSpecification vertex, Scope scope) {
            switch (vertex) {
                case ConceptSetSpecification.AttributeGroup group -> {
                    Predicate<List<ConceptDefinition.Attribute>> inGroup =
                            attributeTest(child(group.operand(), group), scope);
                    return definition -> definition.groups().stream().anyMatch(inGroup);
                }
                case ConceptSetSpecification.SetOperation set -> {
                    List<Predicate<ConceptDefinition>> operands = new ArrayList<>();
                    for (ConceptSetSpecification operand : set.operands()) {
                        operands.add(definitionTest(operand, scope));
                    }
                    return set.and()
                            ? definition -> operands.stream().allMatch(operand -> operand.test(definition))
                            : definition -> operands.stream().anyMatch(operand -> operand.test(definition));
                }
                default -> {
                    Predicate<List<ConceptDefinition.Attribute>> anywhere = attributeTest(vertex, scope);
                    return definition -> anywhere.test(definition.all());
                }
            }
        }

        /** A test of some attributes together: those of one group, or all of a definition's. */
        private Predicate<List<ConceptDefinition.Attribute>> attributeTest(ConceptSetSpecification vertex, Scope scope) {
            switch (vertex) {
                case ConceptSetSpecification.AttributeRefinement refinement -> {
                    Predicate<ConceptDefinition.Attribute> matches = matcher(refinement, scope);
                    return attributes -> attributes.stream().anyMatch(matches);
                }
                case ConceptSetSpecification.AttributeCount count -> {
                    if (!(child(count.operand(), count) instanceof ConceptSetSpecification.AttributeRefinement refinement)) {
                        throw new IllegalStateException(count.semantic().describe() + " counts an attribute refinement");
                    }
                    Predicate<ConceptDefinition.Attribute> matches = matcher(refinement, scope);
                    int least = count.least().orElseThrow(() -> incomplete(count));
                    return attributes -> {
                        long found = attributes.stream().filter(matches).count();
                        return found >= least && (count.greatest().isEmpty() || found <= count.greatest().getAsInt());
                    };
                }
                case ConceptSetSpecification.SetOperation set -> {
                    List<Predicate<List<ConceptDefinition.Attribute>>> operands = new ArrayList<>();
                    for (ConceptSetSpecification operand : set.operands()) {
                        operands.add(attributeTest(operand, scope));
                    }
                    return set.and()
                            ? attributes -> operands.stream().allMatch(operand -> operand.test(attributes))
                            : attributes -> operands.stream().anyMatch(operand -> operand.test(attributes));
                }
                default -> throw new IllegalStateException(vertex.semantic().describe() + " does not test attributes");
            }
        }

        /** Whether one attribute of a definition is the one a refinement asks for. */
        private Predicate<ConceptDefinition.Attribute> matcher(ConceptSetSpecification.AttributeRefinement refinement,
                                                               Scope scope) {
            LongPredicate name = membership(child(refinement.attribute(), refinement), scope);
            if (refinement.literal().isPresent()) {
                Object asked = refinement.literal().get();
                ConceptFacade comparison = refinement.comparison().orElseThrow(() -> incomplete(refinement));
                return stated -> stated.concrete() && name.test(stated.typeNid())
                        && compares(stated.literal(), comparison, asked);
            }
            LongPredicate value = membership(child(refinement.value(), refinement), scope);
            return stated -> !stated.concrete() && name.test(stated.typeNid())
                    && stated.values().stream().anyMatch(value::test);
        }

        private static boolean compares(Object stated, ConceptFacade comparison, Object asked) {
            if (stated instanceof Number statedNumber && asked instanceof Number askedNumber) {
                return isTrue(new BigDecimal(statedNumber.toString()).compareTo(new BigDecimal(askedNumber.toString())),
                        comparison);
            }
            if (stated instanceof String || stated instanceof Boolean) {
                // Text and true or false compare by equal to only; the builder refuses another comparison.
                return comparison.nid() == KometConcept.EQUAL_TO.nid() && stated.equals(asked);
            }
            return false;
        }

        /** Whether a comparison is true, given how what was found compares with what was asked for. */
        private static boolean isTrue(int order, ConceptFacade comparison) {
            long nid = comparison.nid();
            if (nid == KometConcept.EQUAL_TO.nid()) {
                return order == 0;
            } else if (nid == KometConcept.LESS_THAN.nid()) {
                return order < 0;
            } else if (nid == KometConcept.LESS_THAN_OR_EQUAL_TO.nid()) {
                return order <= 0;
            } else if (nid == KometConcept.GREATER_THAN.nid()) {
                return order > 0;
            } else if (nid == KometConcept.GREATER_THAN_OR_EQUAL_TO.nid()) {
                return order >= 0;
            }
            throw new ConceptSetSpecificationRefusal(comparison.description() + " is not a comparison an expression"
                    + " specification is evaluated with");
        }

        // ── Filters on the version the view sees ─────────────────────────────

        private ConceptBitSet valueFilter(ConceptSetSpecification.ValueFilter filter, Scope scope) {
            ConceptSetSpecification filtered = child(filter.filtered(), filter);
            ConceptSetSpecification allowed = child(filter.allowed(), filter);
            return switch (filter.semantic()) {
                // The statuses, modules and paths a filter allows are concepts it names, and are
                // found whatever their own status: a view of retired concepts still filters by a
                // module, which is an active concept.
                case STATUS_FILTER -> {
                    // The filter stands in place of the view's statuses.
                    Scope open = scope.withEveryStatus();
                    ConceptBitSet every = concepts(filtered, open);
                    if (allowed instanceof ConceptSetSpecification.AnyConcept) {
                        yield every;
                    }
                    yield keep(every, open, membership(allowed, open), StampEntity::stateNid);
                }
                case MODULE_FILTER -> keep(concepts(filtered, scope), scope,
                        membership(allowed, scope.withEveryStatus()), StampEntity::moduleNid);
                case PATH_FILTER -> keep(concepts(filtered, scope), scope,
                        membership(allowed, scope.withEveryStatus()), StampEntity::pathNid);
                default -> throw new IllegalStateException("No evaluation for " + filter.semantic().describe());
            };
        }

        private ConceptBitSet keep(ConceptBitSet concepts, Scope scope, LongPredicate allowed,
                                   ToLongFunction<StampEntity<?>> part) {
            return select(concepts,
                    nid -> scope.latestStamp(nid).map(stamp -> allowed.test(part.applyAsLong(stamp))).orElse(false));
        }

        private ConceptBitSet timeFilter(ConceptSetSpecification.TimeFilter filter, Scope scope) {
            Instant asked = filter.time().orElseThrow(() -> incomplete(filter));
            ConceptFacade comparison = filter.comparison().orElseThrow(() -> incomplete(filter));
            // ECL's effective time is a date: a time that is one is compared by the day.
            boolean byDay = asked.truncatedTo(ChronoUnit.DAYS).equals(asked);
            LocalDate askedDay = LocalDate.ofInstant(asked, ZoneOffset.UTC);
            // a comparison that is not one is refused here, before any reader is started
            isTrue(0, comparison);
            return select(concepts(child(filter.operand(), filter), scope),
                    nid -> scope.latestStamp(nid).map(stamp -> {
                        Instant versioned = Instant.ofEpochMilli(stamp.time());
                        int order = byDay
                                ? LocalDate.ofInstant(versioned, ZoneOffset.UTC).compareTo(askedDay)
                                : versioned.compareTo(asked);
                        return isTrue(order, comparison);
                    }).orElse(false));
        }

        // ── A tree that was checked and is not what the check said ───────────

        private static ConceptSetSpecification child(Optional<ConceptSetSpecification> child, ConceptSetSpecification parent) {
            return child.orElseThrow(() -> incomplete(parent));
        }

        private static IllegalStateException incomplete(ConceptSetSpecification vertex) {
            return new IllegalStateException(vertex.semantic().describe() + " is not complete, though the specification"
                    + " was checked before its evaluation");
        }
    }
}
