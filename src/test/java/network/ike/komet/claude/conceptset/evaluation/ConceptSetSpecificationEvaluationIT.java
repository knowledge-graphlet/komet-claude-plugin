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

import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.id.PublicIds;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.util.uuid.UuidT5Generator;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.edit.EditCoordinateRecord;
import dev.ikm.tinkar.coordinate.logic.PremiseType;
import dev.ikm.tinkar.coordinate.stamp.StateSet;
import dev.ikm.tinkar.coordinate.view.ViewCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculatorWithCache;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.entity.transaction.StampedWriter;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import dev.ikm.tinkar.terms.KernelConcept;
import dev.ikm.tinkar.terms.State;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.komet.claude.conceptset.evaluation.EvaluationTestSupport.Names;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.SetOperation;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.TimeFilter;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationBuilder;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationRefusal;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationSemantic;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.File;
import java.time.Instant;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static network.ike.komet.claude.conceptset.evaluation.EvaluationTestSupport.assertYields;
import static network.ike.komet.claude.conceptset.evaluation.EvaluationTestSupport.specification;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A concept set specification evaluated on the starter set (IKE-Network/ike-issues#1445).
 *
 * <p>The hierarchy asked about is the concept set specification model's own, as the starter set
 * declares it:
 * <pre>
 * Concept set specification model
 *   Concept set specification
 *   Concept set specification root
 *   Concept set specification property
 *     Least count
 *     Greatest count
 *     History profile
 *   History profile value
 *     Minimum history profile
 *     Moderate history profile
 *     Maximum history profile
 *   Concept set specification structure
 *   Concept set specification tree
 * </pre>
 * Reference sets, and versions with a status, a module, a path and a time of their own, are
 * written by the test: the starter set has none whose answer is known beforehand.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ConceptSetSpecificationEvaluationIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");
    private static final UUID NAMESPACE = UUID.fromString("3c1f7a52-8e0d-5b64-a917-4d2e6f9b0c83");
    private static final String MODEL = "`Concept set specification model`";

    private EditCoordinateRecord edit;
    private ViewCalculator view;
    private final Names names = new Names();

    @BeforeAll
    void startStore() {
        assertTrue(PB_STARTER_DATA.exists(), "Starter data must be present at " + PB_STARTER_DATA.getAbsolutePath());
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
        new LoadEntitiesFromProtobufFile(PB_STARTER_DATA).compute();
        edit = Coordinates.Edit.Default();
        view = Calculators.View.Default();

        names.add("Concept set specification model", IkeConcept.CONCEPT_SET_SPECIFICATION_MODEL)
                .add("Concept set specification", IkeConcept.CONCEPT_SET_SPECIFICATION)
                .add("Concept set specification root", IkeConcept.CONCEPT_SET_SPECIFICATION_ROOT)
                .add("Concept set specification property", IkeConcept.CONCEPT_SET_SPECIFICATION_PROPERTY)
                .add("Least count", IkeConcept.LEAST_COUNT)
                .add("Greatest count", IkeConcept.GREATEST_COUNT)
                .add("History profile", IkeConcept.HISTORY_PROFILE)
                .add("History profile value", IkeConcept.HISTORY_PROFILE_VALUE)
                .add("Minimum history profile", IkeConcept.MINIMUM_HISTORY_PROFILE)
                .add("Moderate history profile", IkeConcept.MODERATE_HISTORY_PROFILE)
                .add("Maximum history profile", IkeConcept.MAXIMUM_HISTORY_PROFILE)
                .add("Concept set specification structure", IkeConcept.CONCEPT_SET_SPECIFICATION_STRUCTURE)
                .add("Concept set specification tree", IkeConcept.CONCEPT_SET_SPECIFICATION_TREE)
                .add("Primordial module", KernelConcept.PRIMORDIAL_MODULE)
                .add("Module written in", ConceptFacade.make(edit.getDefaultModuleNid()))
                .add("Development path", KernelConcept.DEVELOPMENT_PATH)
                .add("Sandbox path", KernelConcept.SANDBOX_PATH)
                .add("Master path", KernelConcept.MASTER_PATH);

        // Versions with a status, a module, a path and a time of their own.
        ConceptFacade module = ConceptFacade.make(edit.getDefaultModuleNid());
        ConceptFacade path = ConceptFacade.make(edit.getDefaultPathNid());
        written("Kept concept", State.ACTIVE, Long.MAX_VALUE, module, path);
        written("Retired concept", State.INACTIVE, Long.MAX_VALUE, module, path);
        written("Concept of the primordial module", State.ACTIVE, Long.MAX_VALUE, KernelConcept.PRIMORDIAL_MODULE, path);
        written("Concept on the sandbox path", State.ACTIVE, Long.MAX_VALUE, module, KernelConcept.SANDBOX_PATH);
        written("Concept on the master path", State.ACTIVE, Long.MAX_VALUE, module, KernelConcept.MASTER_PATH);
        written("Concept of March 2020", State.ACTIVE, Instant.parse("2020-03-15T10:30:00Z").toEpochMilli(), module, path);
        written("Concept of June 2021", State.ACTIVE, Instant.parse("2021-06-01T00:00:00Z").toEpochMilli(), module, path);

        // Two reference sets. The first has three members, one of them retired from it; the second,
        // whose pattern has the purpose the starter set replaced, has one.
        ConceptFacade first = written("First reference set", State.ACTIVE, Long.MAX_VALUE, module, path);
        ConceptFacade second = written("Second reference set", State.ACTIVE, Long.MAX_VALUE, module, path);
        ConceptFacade one = written("Member one", State.ACTIVE, Long.MAX_VALUE, module, path);
        ConceptFacade two = written("Member two", State.ACTIVE, Long.MAX_VALUE, module, path);
        ConceptFacade three = written("Member three", State.ACTIVE, Long.MAX_VALUE, module, path);
        written("Member of neither", State.ACTIVE, Long.MAX_VALUE, module, path);
        PublicId firstPattern = PublicIds.of(UuidT5Generator.get(NAMESPACE, "pattern of the first reference set"));
        PublicId secondPattern = PublicIds.of(UuidT5Generator.get(NAMESPACE, "pattern of the second reference set"));
        StampedWriter members = writer("Two reference sets", State.ACTIVE);
        members.pattern(firstPattern, first, IkeConcept.SET_MEMBERSHIP);
        members.pattern(secondPattern, second, IkeConcept.MEMBERSHIP_SEMANTIC);
        members.semantic(membership("one in first"), firstPattern, one.publicId());
        members.semantic(membership("two in first"), firstPattern, two.publicId());
        members.semantic(membership("two in second"), secondPattern, two.publicId());
        members.commit();
        StampedWriter retired = writer("A member retired from a reference set", State.INACTIVE);
        retired.semantic(membership("three in first"), firstPattern, three.publicId());
        retired.commit();
    }

    @AfterAll
    void stopStore() {
        PrimitiveData.stop();
    }

    // ── The hierarchy ────────────────────────────────────────────────────────

    @Test
    void aHierarchyOperatorAsksTheViewsNavigation() {
        yields("< " + MODEL,
                "Concept set specification", "Concept set specification root", "Concept set specification property", "Least count",
                "Greatest count", "History profile", "History profile value", "Minimum history profile",
                "Moderate history profile", "Maximum history profile", "Concept set specification structure",
                "Concept set specification tree");
        yields("<< `Concept set specification property`",
                "Concept set specification property", "Least count", "Greatest count", "History profile");
        yields("<! " + MODEL,
                "Concept set specification", "Concept set specification root", "Concept set specification property",
                "History profile value", "Concept set specification structure", "Concept set specification tree");
        yields("<<! `History profile value`",
                "History profile value", "Minimum history profile", "Moderate history profile",
                "Maximum history profile");
        yields(">! `Least count`", "Concept set specification property");
        yields(">>! `Least count`", "Least count", "Concept set specification property");
        // What is above the model is the starter set's to say; the test asks for what is inside it.
        yields("> `Moderate history profile` AND << " + MODEL, "History profile value", "Concept set specification model");
        yields(">> `Least count` AND << " + MODEL,
                "Least count", "Concept set specification property", "Concept set specification model");
        // A leaf has nothing below it.
        yields("< `Least count`");
        yields("<! `Concept set specification tree`");
    }

    @Test
    void anOperatorWithOrSelfIsTheOperatorAndTheConcept() {
        for (String concept : new String[] {MODEL, "`Concept set specification property`", "`Least count`"}) {
            assertEquals(yielded("< " + concept + " OR " + concept), yielded("<< " + concept), "<< " + concept);
            assertEquals(yielded("> " + concept + " OR " + concept), yielded(">> " + concept), ">> " + concept);
            assertEquals(yielded("<! " + concept + " OR " + concept), yielded("<<! " + concept), "<<! " + concept);
            assertEquals(yielded(">! " + concept + " OR " + concept), yielded(">>! " + concept), ">>! " + concept);
            assertEquals(Set.of(), yielded("< " + concept + " AND > " + concept), "nothing is below and above");
        }
    }

    @Test
    void theTopAndTheBottomOfASetReadTheHierarchyInsideTheSet() {
        // The top of a concept's descendants is its children.
        yields("!!> (< " + MODEL + ")",
                "Concept set specification", "Concept set specification root", "Concept set specification property",
                "History profile value", "Concept set specification structure", "Concept set specification tree");
        // The bottom of a concept's descendants is its leaves, as the starter set says.
        yields("!!< (<< " + MODEL + ")",
                "Concept set specification", "Concept set specification root", "Least count", "Greatest count",
                "History profile", "Minimum history profile", "Moderate history profile", "Maximum history profile",
                "Concept set specification structure", "Concept set specification tree");
        // Members that are not related stay; of two that are, one does.
        yields("!!> (`Least count` OR `Concept set specification property` OR `Minimum history profile`)",
                "Concept set specification property", "Minimum history profile");
        yields("!!< (`Least count` OR `Concept set specification property` OR `Minimum history profile`)",
                "Least count", "Minimum history profile");
    }

    // ── Sets ─────────────────────────────────────────────────────────────────

    @Test
    void setsAreJoinedIntersectedAndSubtracted() {
        yields("< `Concept set specification property` OR < `History profile value`",
                "Least count", "Greatest count", "History profile", "Minimum history profile",
                "Moderate history profile", "Maximum history profile");
        yields("< " + MODEL + " AND < `Concept set specification property`", "Least count", "Greatest count", "History profile");
        yields("< `Concept set specification property` AND < `History profile value`");
        yields("<< " + MODEL + " MINUS <! " + MODEL,
                "Concept set specification model", "Least count", "Greatest count", "History profile",
                "Minimum history profile", "Moderate history profile", "Maximum history profile");
        yields("((< " + MODEL + ") MINUS (< `Concept set specification property`)) MINUS (< `History profile value`)",
                "Concept set specification", "Concept set specification root", "Concept set specification property",
                "History profile value", "Concept set specification structure", "Concept set specification tree");
        yields("`Least count` MINUS `Least count`");
    }

    @Test
    void anyConceptIsEveryConceptTheViewSees() {
        Set<Long> seen = ConcurrentHashMap.newKeySet();
        EntityService.get().forEachConceptEntity(concept -> {
            // a concept written and discarded has no version left, and asking for its latest throws
            if (!concept.versions().isEmpty() && view.latest(concept.nid()).isPresent()) {
                seen.add(concept.nid());
            }
        });
        assertEquals(new TreeSet<>(seen), yielded("*"), "any concept");
        assertTrue(seen.size() > 1000, "the starter set has well over a thousand concepts: " + seen.size());

        String[] model = {"Concept set specification model", "Concept set specification", "Concept set specification root",
                "Concept set specification property", "Least count", "Greatest count", "History profile",
                "History profile value", "Minimum history profile", "Moderate history profile",
                "Maximum history profile", "Concept set specification structure", "Concept set specification tree"};
        yields("* AND << " + MODEL, model);
        // Any concept is asked, and not listed, where a set is taken from another.
        yields("* MINUS (* MINUS << " + MODEL + ")", model);
        // Below any concept is every concept with a parent; above any concept, every one with a child.
        yields("< * AND << " + MODEL, model);
        yields("> * AND << " + MODEL,
                "Concept set specification model", "Concept set specification property", "History profile value");
    }

    @Test
    void whatWasWrittenAndDiscardedIsNotThereToSelect() {
        // A discarded version is withdrawn, so a concept or a membership that was only ever written
        // and then discarded, a proposal the person did not keep for one, has no version left.
        EntityProxy.Concept discarded = EntityProxy.Concept.make("Concept written and discarded",
                UuidT5Generator.get(NAMESPACE, "Concept written and discarded"));
        EntityProxy.Concept neither = EntityProxy.Concept.make("Member of neither",
                UuidT5Generator.get(NAMESPACE, "Member of neither"));
        PublicId firstPattern = PublicIds.of(UuidT5Generator.get(NAMESPACE, "pattern of the first reference set"));
        StampedWriter writer = writer("Written and discarded", State.ACTIVE);
        writer.concept(discarded.publicId());
        writer.semantic(membership("neither in first, discarded"), firstPattern, neither.publicId());
        writer.cancel();

        assertFalse(yielded("*").contains(discarded.nid()), "any concept leaves out a concept that was discarded");
        yields("^ `First reference set`", "Member one", "Member two");
        yields("^R `Member of neither`");
        yields("<< " + MODEL + " AND `Concept set specification root`", "Concept set specification root");
    }

    // ── Reference sets ───────────────────────────────────────────────────────

    @Test
    void theMembersOfAReferenceSetAreItsActiveMemberships() {
        yields("^ `First reference set`", "Member one", "Member two");
        yields("^ `Second reference set`", "Member two");
        yields("^ (`First reference set` OR `Second reference set`)", "Member one", "Member two");
        yields("^ `First reference set` AND ^ `Second reference set`", "Member two");
        yields("^ `First reference set` MINUS ^ `Second reference set`", "Member one");
        // A concept that names no reference set has no members.
        yields("^ `Member one`");
        // Every reference set: the starter set has its own, so the test asks for the ones it wrote.
        yields("^ * AND (`Member one` OR `Member two` OR `Member three` OR `Member of neither`)",
                "Member one", "Member two");
    }

    @Test
    void theReferenceSetsThatContainAConceptAreReadTheOtherWay() {
        yields("^R `Member one`", "First reference set");
        yields("^R `Member two`", "First reference set", "Second reference set");
        // A membership that was retired does not count.
        yields("^R `Member three`");
        yields("^R `Member of neither`");
        yields("^R (`Member one` OR `Member three`)", "First reference set");
        // And back again: the members of the reference sets that contain member two.
        yields("^ (^R `Member two`)", "Member one", "Member two");
    }

    // ── The version the view sees ────────────────────────────────────────────

    @Test
    void aStatusFilterStandsInPlaceOfTheViewsStatuses() {
        String both = "(`Kept concept` OR `Retired concept`)";
        // The view of the tests allows retired versions.
        yields(both, "Kept concept", "Retired concept");
        yields(both + " {{ C active = true }}", "Kept concept");
        yields(both + " {{ C active = false }}", "Retired concept");

        // A view of active versions alone does not see the retired concept, and a status filter
        // asks past it.
        ViewCoordinateRecord coordinate = view.viewCoordinateRecord();
        ViewCalculator activeOnly = ViewCalculatorWithCache.getCalculator(coordinate.withStampCoordinate(
                coordinate.stampCoordinate().withAllowedStates(StateSet.ACTIVE)));
        assertYields(activeOnly, names, both, "Kept concept");
        assertYields(activeOnly, names, both + " {{ C active = true }}", "Kept concept");
        assertYields(activeOnly, names, both + " {{ C active = false }}", "Retired concept");
        assertYields(activeOnly, names, both + " {{ C active = * }}", "Kept concept", "Retired concept");
        // What is retired is not active.
        assertYields(activeOnly, names, "(" + both + " {{ C active = false }}) {{ C active = true }}");
    }

    @Test
    void aModuleFilterKeepsTheConceptsOfTheModulesItNames() {
        String both = "(`Kept concept` OR `Concept of the primordial module`)";
        yields(both, "Kept concept", "Concept of the primordial module");
        yields(both + " {{ C moduleId = `Primordial module` }}", "Concept of the primordial module");
        yields(both + " {{ C moduleId = `Module written in` }}", "Kept concept");
        yields(both + " {{ C moduleId != `Primordial module` }}", "Kept concept");
        yields(both + " {{ C moduleId = (`Primordial module` `Module written in`) }}",
                "Kept concept", "Concept of the primordial module");
        yields(both + " {{ C moduleId = `Development path` }}");
    }

    @Test
    void withNoPathFilterTheViewDecidesAndAPathFilterNarrowsIt() {
        String all = "(`Kept concept` OR `Concept on the sandbox path` OR `Concept on the master path`)";
        // The view is on the development path, which inherits from the sandbox path. The master
        // path inherits from the development path, and not the other way.
        yields(all, "Kept concept", "Concept on the sandbox path");
        yields(all + " {{ C pathId = `Sandbox path` }}", "Concept on the sandbox path");
        yields(all + " {{ C pathId = `Development path` }}", "Kept concept");
        yields(all + " {{ C pathId = (`Development path` `Sandbox path`) }}", "Kept concept", "Concept on the sandbox path");
        // A path filter narrows the view; it does not reach a path the view does not see.
        yields(all + " {{ C pathId = `Master path` }}");
    }

    @Test
    void aTimeFilterComparesTheTimeOfTheVersionTheViewSees() {
        String both = "(`Concept of March 2020` OR `Concept of June 2021`)";
        // A date is compared by the day: the version of 15 March 2020 was written at half past ten.
        yields(both + " {{ C effectiveTime = \"20200315\" }}", "Concept of March 2020");
        yields(both + " {{ C effectiveTime <= \"20200315\" }}", "Concept of March 2020");
        yields(both + " {{ C effectiveTime < \"20200315\" }}");
        yields(both + " {{ C effectiveTime > \"20200315\" }}", "Concept of June 2021");
        yields(both + " {{ C effectiveTime >= \"20210101\" }}", "Concept of June 2021");
        yields(both + " {{ C effectiveTime = \"20210601\" }}", "Concept of June 2021");
        yields(both + " {{ C effectiveTime >= \"20200101\" }}", "Concept of March 2020", "Concept of June 2021");

        // A time that is not a date is compared by the instant.
        assertEquals(Set.of(names.nid("Concept of March 2020")),
                yielded(timed(IkeConcept.EQUAL_TO, "2020-03-15T10:30:00Z")));
        assertEquals(Set.of(), yielded(timed(IkeConcept.EQUAL_TO, "2020-03-15T10:30:01Z")));
        assertEquals(Set.of(names.nid("Concept of March 2020")),
                yielded(timed(IkeConcept.LESS_THAN, "2020-03-15T10:30:01Z")));
        assertEquals(Set.of(names.nid("Concept of June 2021")),
                yielded(timed(IkeConcept.GREATER_THAN, "2020-03-15T10:30:00Z")));
    }

    /** The two dated concepts, under a time filter built with an instant: ECL text writes a date. */
    private DiTreeEntity timed(ConceptFacade comparison, String instant) {
        ConceptSetSpecificationBuilder builder = new ConceptSetSpecificationBuilder();
        TimeFilter filter = builder.timeFilter(builder.root(), comparison, Instant.parse(instant));
        SetOperation or = builder.or(filter);
        builder.concept(or, ConceptFacade.make(names.nid("Concept of March 2020")));
        builder.concept(or, ConceptFacade.make(names.nid("Concept of June 2021")));
        return builder.asDiTree();
    }

    // ── Cancelling and refusing ──────────────────────────────────────────────

    @Test
    void aRunThatIsCancelledEndsWithNoResult() {
        ConceptSetSpecificationEvaluator evaluator = new ConceptSetSpecificationEvaluator(view);
        // An attribute test of every concept: no concept of the starter set has this attribute.
        DiTreeEntity everyConcept = specification(view, "* : `History profile` = `Moderate history profile`", names);
        assertEquals(0, evaluator.evaluate(everyConcept).size());

        assertThrows(CancellationException.class, () -> evaluator.evaluate(everyConcept, () -> true),
                "cancelled before it starts");
        AtomicInteger asked = new AtomicInteger();
        CancellationException cancelled = assertThrows(CancellationException.class,
                () -> evaluator.evaluate(everyConcept, () -> asked.incrementAndGet() > 200), "cancelled on the way");
        assertEquals("The evaluation of the concept set specification was cancelled", cancelled.getMessage());
        assertTrue(asked.get() > 200, "the run asks throughout: " + asked.get());

        // The evaluator is as it was: the next run is whole.
        assertEquals(12, evaluator.evaluate(specification(view, "< " + MODEL, names)).size());
    }

    @Test
    void aSpecificationThatIsNotCompleteOrIsNotOneIsRefused() {
        ConceptSetSpecificationEvaluator evaluator = new ConceptSetSpecificationEvaluator(view);

        ConceptSetSpecificationRefusal empty = assertThrows(ConceptSetSpecificationRefusal.class,
                () -> evaluator.evaluate(new ConceptSetSpecificationBuilder().asDiTree()));
        assertTrue(empty.getMessage().startsWith("A specification that is not complete is not evaluated. It still needs "),
                empty.getMessage());

        ConceptSetSpecificationBuilder started = new ConceptSetSpecificationBuilder();
        started.hierarchy(started.root(), ConceptSetSpecificationSemantic.DESCENDANT_OF);
        ConceptSetSpecificationRefusal noOperand = assertThrows(ConceptSetSpecificationRefusal.class,
                () -> evaluator.evaluate(started.asDiTree()));
        assertTrue(noOperand.getMessage().startsWith("A specification that is not complete is not evaluated. It still"
                + " needs "), noOperand.getMessage());

        // A definition is a tree too, and is not a concept set specification.
        DiTreeEntity definition = view.getAxiomTreeForEntity(IkeConcept.CONCEPT_SET_SPECIFICATION_MODEL.nid(),
                PremiseType.STATED).get();
        ConceptSetSpecificationRefusal notOne = assertThrows(ConceptSetSpecificationRefusal.class,
                () -> evaluator.evaluate(definition));
        assertTrue(notOne.getMessage().startsWith("Not a concept set specification: "), notOne.getMessage());

        assertThrows(IllegalArgumentException.class, () -> evaluator.evaluate(null));
        assertThrows(IllegalArgumentException.class, () -> evaluator.evaluate(started.asDiTree(), null));
        assertThrows(IllegalArgumentException.class, () -> new ConceptSetSpecificationEvaluator(null));
    }

    @Test
    void aHistoryExtensionIsRefusedByName() {
        ConceptSetSpecificationEvaluator evaluator = new ConceptSetSpecificationEvaluator(view);
        for (String history : new String[] {"{{ + HISTORY }}", "{{ + HISTORY-MIN }}", "{{ + HISTORY-MAX }}"}) {
            ConceptSetSpecificationRefusal refusal = assertThrows(ConceptSetSpecificationRefusal.class,
                    () -> evaluator.evaluate(specification(view, "<< " + MODEL + " " + history, names)), history);
            assertEquals("Concept set history extension is not evaluated yet: it reads historical associations, and"
                    + " no knowledge base here records any", refusal.getMessage());
        }
    }

    // ── What the tests share ─────────────────────────────────────────────────

    private void yields(String template, String... expected) {
        assertYields(view, names, template, expected);
    }

    private Set<Long> yielded(String template) {
        return yielded(specification(view, template, names));
    }

    private Set<Long> yielded(DiTreeEntity tree) {
        Set<Long> yielded = new TreeSet<>();
        new ConceptSetSpecificationEvaluator(view).evaluate(tree).conceptNids().forEach(yielded::add);
        return yielded;
    }

    /** Writes a concept with one version, and names it. */
    private ConceptFacade written(String name, State state, long time, ConceptFacade module, ConceptFacade path) {
        EntityProxy.Concept concept = EntityProxy.Concept.make(name, UuidT5Generator.get(NAMESPACE, name));
        StampedWriter writer = StampedWriter.open("A concept for the evaluation: " + name, state, time,
                ConceptFacade.make(edit.getAuthorNidForChanges()), module, path);
        writer.concept(concept.publicId());
        writer.fullyQualifiedName(concept.publicId(), name);
        writer.commit();
        names.add(name, concept);
        return concept;
    }

    private StampedWriter writer(String name, State state) {
        return StampedWriter.open(name, state, ConceptFacade.make(edit.getAuthorNidForChanges()),
                ConceptFacade.make(edit.getDefaultModuleNid()), ConceptFacade.make(edit.getDefaultPathNid()));
    }

    private static PublicId membership(String name) {
        return PublicIds.of(UuidT5Generator.get(NAMESPACE, "membership: " + name));
    }
}
