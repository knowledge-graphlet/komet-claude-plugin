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
import dev.ikm.tinkar.common.id.LongIds;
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
import dev.ikm.tinkar.entity.graph.adaptor.axiom.LogicalExpressionBuilder;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.entity.transaction.StampedWriter;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import dev.ikm.tinkar.terms.KernelConcept;
import dev.ikm.tinkar.terms.KernelPattern;
import dev.ikm.tinkar.terms.State;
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
import java.util.List;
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
 * written by the test: the starter set has none whose answer is known beforehand. So is a hierarchy
 * where status and place differ, a retired concept below an active one and an active concept below
 * a retired one:
 * <pre>
 * Status top
 *   Status active child
 *     Status retired leaf (retired)
 *   Status retired child (retired)
 *     Status active grandchild
 * </pre>
 * and two concepts defined by an attribute whose value is in that hierarchy: an active concept whose
 * value is retired, and a retired concept whose definition was retired with it.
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

        names.add("Concept set specification model", KometConcept.CONCEPT_SET_SPECIFICATION_MODEL)
                .add("Concept set specification", KometConcept.CONCEPT_SET_SPECIFICATION)
                .add("Concept set specification root", KometConcept.CONCEPT_SET_SPECIFICATION_ROOT)
                .add("Concept set specification property", KometConcept.CONCEPT_SET_SPECIFICATION_PROPERTY)
                .add("Least count", KometConcept.LEAST_COUNT)
                .add("Greatest count", KometConcept.GREATEST_COUNT)
                .add("History profile", KometConcept.HISTORY_PROFILE)
                .add("History profile value", KometConcept.HISTORY_PROFILE_VALUE)
                .add("Minimum history profile", KometConcept.MINIMUM_HISTORY_PROFILE)
                .add("Moderate history profile", KometConcept.MODERATE_HISTORY_PROFILE)
                .add("Maximum history profile", KometConcept.MAXIMUM_HISTORY_PROFILE)
                .add("Concept set specification structure", KometConcept.CONCEPT_SET_SPECIFICATION_STRUCTURE)
                .add("Concept set specification tree", KometConcept.CONCEPT_SET_SPECIFICATION_TREE)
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
        members.pattern(firstPattern, first, KometConcept.SET_MEMBERSHIP);
        members.pattern(secondPattern, second, KometConcept.MEMBERSHIP_SEMANTIC);
        members.semantic(membership("one in first"), firstPattern, one.publicId());
        members.semantic(membership("two in first"), firstPattern, two.publicId());
        members.semantic(membership("two in second"), secondPattern, two.publicId());
        members.commit();
        StampedWriter retired = writer("A member retired from a reference set", State.INACTIVE);
        retired.semantic(membership("three in first"), firstPattern, three.publicId());
        retired.commit();

        // A hierarchy where status and place differ. The navigation of a retired concept was
        // retired with it, and still says where the concept was.
        ConceptFacade top = written("Status top", State.ACTIVE, Long.MAX_VALUE, module, path);
        ConceptFacade activeChild = written("Status active child", State.ACTIVE, Long.MAX_VALUE, module, path);
        ConceptFacade retiredLeaf = written("Status retired leaf", State.INACTIVE, Long.MAX_VALUE, module, path);
        ConceptFacade retiredChild = written("Status retired child", State.INACTIVE, Long.MAX_VALUE, module, path);
        ConceptFacade activeGrandchild = written("Status active grandchild", State.ACTIVE, Long.MAX_VALUE, module, path);
        StampedWriter places = writer("Where the active status concepts are", State.ACTIVE);
        navigation(places, top, List.of(activeChild, retiredChild), List.of());
        navigation(places, activeChild, List.of(retiredLeaf), List.of(top));
        navigation(places, activeGrandchild, List.of(), List.of(retiredChild));
        places.commit();
        StampedWriter retiredPlaces = writer("Where the retired status concepts were", State.INACTIVE);
        navigation(retiredPlaces, retiredLeaf, List.of(), List.of(activeChild));
        navigation(retiredPlaces, retiredChild, List.of(activeGrandchild), List.of(top));
        retiredPlaces.commit();

        // Two concepts that are each the other's parent: a cycle, as an equivalence can be stated.
        ConceptFacade cycleOne = written("Cycle one", State.ACTIVE, Long.MAX_VALUE, module, path);
        ConceptFacade cycleTwo = written("Cycle two", State.ACTIVE, Long.MAX_VALUE, module, path);
        StampedWriter cycle = writer("Two concepts on a cycle", State.ACTIVE);
        navigation(cycle, cycleOne, List.of(cycleTwo), List.of(cycleTwo));
        navigation(cycle, cycleTwo, List.of(cycleOne), List.of(cycleOne));
        cycle.commit();

        // A reference set that lists a retired concept: the membership is active, the concept is not.
        ConceptFacade statusSet = written("Status reference set", State.ACTIVE, Long.MAX_VALUE, module, path);
        PublicId statusPattern = PublicIds.of(UuidT5Generator.get(NAMESPACE, "pattern of the status reference set"));
        StampedWriter statusMembers = writer("A reference set with a retired concept in it", State.ACTIVE);
        statusMembers.pattern(statusPattern, statusSet, KometConcept.SET_MEMBERSHIP);
        statusMembers.semantic(membership("active child in status set"), statusPattern, activeChild.publicId());
        statusMembers.semantic(membership("retired child in status set"), statusPattern, retiredChild.publicId());
        statusMembers.commit();

        // Two concepts defined by an attribute: an active one whose value is a retired concept, and
        // a retired one, whose definition was retired with it and whose value is an active concept.
        ConceptFacade attribute = written("Status attribute", State.ACTIVE, Long.MAX_VALUE, module, path);
        ConceptFacade activeDefined = written("Status active concept with a retired value", State.ACTIVE,
                Long.MAX_VALUE, module, path);
        ConceptFacade retiredDefined = written("Status retired concept with an active value", State.INACTIVE,
                Long.MAX_VALUE, module, path);
        StampedWriter defined = writer("The definition of an active status concept", State.ACTIVE);
        definition(defined, activeDefined, attribute, retiredLeaf);
        defined.commit();
        StampedWriter retiredDefinition = writer("The definition of a retired status concept", State.INACTIVE);
        definition(retiredDefinition, retiredDefined, attribute, activeChild);
        retiredDefinition.commit();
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

    @Test
    void aHierarchyOperatorWalksOnceFromEveryConceptItsOperandYields() {
        String two = "(`Concept set specification property` OR `History profile value`)";
        yields("< " + two,
                "Least count", "Greatest count", "History profile", "Minimum history profile",
                "Moderate history profile", "Maximum history profile");
        yields("<<! " + two,
                "Concept set specification property", "History profile value", "Least count", "Greatest count",
                "History profile", "Minimum history profile", "Moderate history profile", "Maximum history profile");
        yields(">! (`Least count` OR `Minimum history profile`)",
                "Concept set specification property", "History profile value");
        yields("> (`Least count` OR `Minimum history profile`) AND << " + MODEL,
                "Concept set specification property", "History profile value", "Concept set specification model");
        // A concept of the operand that is below another concept of it is below the operand.
        assertTrue(yielded("< (" + MODEL + " OR `Concept set specification property`)")
                .contains(names.nid("Concept set specification property")), "a concept of the set, below another");
        assertEquals(yielded("< " + MODEL), yielded("< (" + MODEL + " OR `Concept set specification property`)"),
                "below a concept and a concept below it is below the concept");
        // A walk from a set is the walks from its concepts, together.
        String[] concepts = {"`Concept set specification property`", "`History profile value`", "`Least count`", MODEL};
        for (String operator : new String[] {"<", "<<", "<!", "<<!", ">", ">>", ">!", ">>!"}) {
            Set<Long> apart = new TreeSet<>();
            for (String concept : concepts) {
                apart.addAll(yielded(operator + " " + concept));
            }
            assertEquals(apart, yielded(operator + " (" + String.join(" OR ", concepts) + ")"), operator + " of a set");
        }
    }

    @Test
    void aroundACycleAConceptIsBelowItselfWhichIsNotAnotherConceptAboveIt() {
        yields("<< `Cycle one`", "Cycle one", "Cycle two");
        yields("< `Cycle one`", "Cycle one", "Cycle two");
        yields("> `Cycle two`", "Cycle one", "Cycle two");
        // Alone in its set, a concept on a cycle has no other member above it or below it.
        yields("!!> (`Cycle one`)", "Cycle one");
        yields("!!< (`Cycle one`)", "Cycle one");
        // Each of the two is above the other, and below it.
        yields("!!> (`Cycle one` OR `Cycle two`)");
        yields("!!< (`Cycle one` OR `Cycle two`)");
        yields("!!> (`Cycle one` OR `Least count` OR `Concept set specification property`)",
                "Cycle one", "Concept set specification property");
        yields("!!< (`Cycle one` OR `Least count` OR `Concept set specification property`)",
                "Cycle one", "Least count");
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
                yielded(timed(KometConcept.EQUAL_TO, "2020-03-15T10:30:00Z")));
        assertEquals(Set.of(), yielded(timed(KometConcept.EQUAL_TO, "2020-03-15T10:30:01Z")));
        assertEquals(Set.of(names.nid("Concept of March 2020")),
                yielded(timed(KometConcept.LESS_THAN, "2020-03-15T10:30:01Z")));
        assertEquals(Set.of(names.nid("Concept of June 2021")),
                yielded(timed(KometConcept.GREATER_THAN, "2020-03-15T10:30:00Z")));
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

    // ── The view's statuses ──────────────────────────────────────────────────

    private static final String TOP = "`Status top`";

    @Test
    void theViewsStatusesDecideWhatAHierarchyOperatorYields() {
        ViewCalculator both = withStatuses(StateSet.ACTIVE_AND_INACTIVE);
        ViewCalculator active = withStatuses(StateSet.ACTIVE);
        ViewCalculator inactive = withStatuses(StateSet.INACTIVE);

        // Descendant of: the hierarchy is walked through a retired concept and through an active one
        // alike, and the concepts whose status the view allows are kept.
        assertYields(both, names, "< " + TOP, "Status active child", "Status retired leaf", "Status retired child",
                "Status active grandchild");
        assertYields(active, names, "< " + TOP, "Status active child", "Status active grandchild");
        assertYields(inactive, names, "< " + TOP, "Status retired leaf", "Status retired child");

        // Descendant or self of: the concept itself is kept when the view allows its status.
        assertYields(both, names, "<< " + TOP, "Status top", "Status active child", "Status retired leaf",
                "Status retired child", "Status active grandchild");
        assertYields(active, names, "<< " + TOP, "Status top", "Status active child", "Status active grandchild");
        assertYields(inactive, names, "<< " + TOP, "Status retired leaf", "Status retired child");

        // Child of.
        assertYields(both, names, "<! " + TOP, "Status active child", "Status retired child");
        assertYields(active, names, "<! " + TOP, "Status active child");
        assertYields(inactive, names, "<! " + TOP, "Status retired child");

        // A concept that is named is found whatever its status: the children of a retired concept.
        assertYields(both, names, "<! `Status retired child`", "Status active grandchild");
        assertYields(active, names, "<! `Status retired child`", "Status active grandchild");
        assertYields(inactive, names, "<! `Status retired child`");

        // Ancestor of, ancestor or self of, parent of.
        assertYields(both, names, "> `Status active grandchild`", "Status retired child", "Status top");
        assertYields(active, names, "> `Status active grandchild`", "Status top");
        assertYields(inactive, names, "> `Status active grandchild`", "Status retired child");
        assertYields(both, names, ">> `Status retired leaf`", "Status retired leaf", "Status active child", "Status top");
        assertYields(active, names, ">> `Status retired leaf`", "Status active child", "Status top");
        assertYields(inactive, names, ">> `Status retired leaf`", "Status retired leaf");
        assertYields(both, names, ">! `Status active grandchild`", "Status retired child");
        assertYields(active, names, ">! `Status active grandchild`");
        assertYields(inactive, names, ">! `Status active grandchild`", "Status retired child");
    }

    @Test
    void theViewsStatusesDecideWhatTheTopAndTheBottomOfASetYield() {
        ViewCalculator both = withStatuses(StateSet.ACTIVE_AND_INACTIVE);
        ViewCalculator active = withStatuses(StateSet.ACTIVE);
        ViewCalculator inactive = withStatuses(StateSet.INACTIVE);

        // The top and the bottom are found among the concepts of every status, and then kept by
        // status: an active concept below a retired member is not at the top of the set.
        assertYields(both, names, "!!> (< " + TOP + ")", "Status active child", "Status retired child");
        assertYields(active, names, "!!> (< " + TOP + ")", "Status active child");
        assertYields(inactive, names, "!!> (< " + TOP + ")", "Status retired child");
        assertYields(both, names, "!!< (<< " + TOP + ")", "Status retired leaf", "Status active grandchild");
        assertYields(active, names, "!!< (<< " + TOP + ")", "Status active grandchild");
        assertYields(inactive, names, "!!< (<< " + TOP + ")", "Status retired leaf");
    }

    @Test
    void theViewsStatusesDecideWhatIsBelowAndAboveAnyConcept() {
        ViewCalculator both = withStatuses(StateSet.ACTIVE_AND_INACTIVE);
        ViewCalculator active = withStatuses(StateSet.ACTIVE);
        ViewCalculator inactive = withStatuses(StateSet.INACTIVE);

        assertYields(both, names, "< * AND << " + TOP, "Status active child", "Status retired leaf",
                "Status retired child", "Status active grandchild");
        assertYields(active, names, "< * AND << " + TOP, "Status active child", "Status active grandchild");
        assertYields(inactive, names, "< * AND << " + TOP, "Status retired leaf", "Status retired child");
        assertYields(both, names, "> * AND << " + TOP, "Status top", "Status active child", "Status retired child");
        assertYields(active, names, "> * AND << " + TOP, "Status top", "Status active child");
        assertYields(inactive, names, "> * AND << " + TOP, "Status retired child");
    }

    @Test
    void theViewsStatusesDecideWhichMembersOfAReferenceSetAreYielded() {
        ViewCalculator both = withStatuses(StateSet.ACTIVE_AND_INACTIVE);
        ViewCalculator active = withStatuses(StateSet.ACTIVE);
        ViewCalculator inactive = withStatuses(StateSet.INACTIVE);

        // The membership is active in each; what differs is the status of the concept it lists.
        assertYields(both, names, "^ `Status reference set`", "Status active child", "Status retired child");
        assertYields(active, names, "^ `Status reference set`", "Status active child");
        assertYields(inactive, names, "^ `Status reference set`", "Status retired child");
        // The reference set is itself an active concept, so a view of retired concepts leaves it out.
        assertYields(both, names, "^R `Status retired child`", "Status reference set");
        assertYields(active, names, "^R `Status retired child`", "Status reference set");
        assertYields(inactive, names, "^R `Status retired child`");
    }

    @Test
    void theViewsStatusesDecideWhichConceptsAnAttributeRefinementYields() {
        ViewCalculator both = withStatuses(StateSet.ACTIVE_AND_INACTIVE);
        ViewCalculator active = withStatuses(StateSet.ACTIVE);
        ViewCalculator inactive = withStatuses(StateSet.INACTIVE);

        // A definition is read as it last stood, and the value it is tested against is found
        // whatever its status; the concepts kept are the ones whose status the view allows.
        String everyConcept = "* : `Status attribute` = < " + TOP;
        assertYields(both, names, everyConcept, "Status active concept with a retired value",
                "Status retired concept with an active value");
        assertYields(active, names, everyConcept, "Status active concept with a retired value");
        assertYields(inactive, names, everyConcept, "Status retired concept with an active value");

        // The same with a focus: the refinement tests the concepts the focus yields under the view.
        String focused = "(`Status active concept with a retired value` OR `Status retired concept with an active value`"
                + " OR `Kept concept`) : `Status attribute` = < " + TOP;
        assertYields(both, names, focused, "Status active concept with a retired value",
                "Status retired concept with an active value");
        assertYields(active, names, focused, "Status active concept with a retired value");
        assertYields(inactive, names, focused, "Status retired concept with an active value");
    }

    @Test
    void aFilterNamesItsModulesAndPathsWhateverTheirStatus() {
        ViewCalculator inactive = withStatuses(StateSet.INACTIVE);
        // The module and the path are active concepts; a view of retired concepts still filters by them.
        assertYields(inactive, names, "(< " + TOP + ") {{ C moduleId = `Module written in` }}",
                "Status retired leaf", "Status retired child");
        assertYields(inactive, names, "(< " + TOP + ") {{ C moduleId = `Primordial module` }}");
        assertYields(inactive, names, "(< " + TOP + ") {{ C pathId = `Development path` }}",
                "Status retired leaf", "Status retired child");
    }

    @Test
    void theNavigationsVertexStatusesDoNotDecide() {
        // A view has a second status setting, for the vertices its navigation shows. It is not asked:
        // the view's statuses decide alone.
        ViewCoordinateRecord coordinate = view.viewCoordinateRecord();
        ViewCalculator activeVertices = ViewCalculatorWithCache.getCalculator(coordinate.withNavigationCoordinate(
                coordinate.navigationCoordinate().withVertexStates(StateSet.ACTIVE)));
        assertYields(activeVertices, names, "< " + TOP, "Status active child", "Status retired leaf",
                "Status retired child", "Status active grandchild");
        ViewCalculator activeConcepts = ViewCalculatorWithCache.getCalculator(coordinate
                .withStampCoordinate(coordinate.stampCoordinate().withAllowedStates(StateSet.ACTIVE))
                .withNavigationCoordinate(coordinate.navigationCoordinate().withVertexStates(StateSet.INACTIVE)));
        assertYields(activeConcepts, names, "< " + TOP, "Status active child", "Status active grandchild");
    }

    @Test
    void theConceptsUnderActiveAndUnderInactiveAreTogetherTheConceptsUnderBoth() {
        ViewCalculator both = withStatuses(StateSet.ACTIVE_AND_INACTIVE);
        ViewCalculator active = withStatuses(StateSet.ACTIVE);
        ViewCalculator inactive = withStatuses(StateSet.INACTIVE);
        // A status never changes which concepts a specification matches, only which of them are kept.
        for (String template : new String[] {"*", "< *", "> *", "<< " + TOP, "<! " + TOP, "> `Status retired leaf`",
                "!!> (< " + TOP + ")", "!!< (<< " + TOP + ")", "(<< " + TOP + ") MINUS (<! " + TOP + ")",
                "< " + TOP + " AND ^ `Status reference set`", "^ *", "^R (<< " + TOP + ")",
                "(`Kept concept` OR `Retired concept`)", "<< " + MODEL, "* : `Status attribute` = < " + TOP,
                "* : `Status attribute` = `Status retired leaf`",
                "(<< " + TOP + ") {{ C moduleId = `Module written in` }}"}) {
            Set<Long> underActive = yielded(active, template);
            Set<Long> underInactive = yielded(inactive, template);
            Set<Long> together = new TreeSet<>(underActive);
            together.addAll(underInactive);
            assertEquals(underActive.size() + underInactive.size(), together.size(),
                    "no concept is both active and retired: " + template);
            assertEquals(yielded(both, template), together, template);
        }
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
        DiTreeEntity definition = view.getAxiomTreeForEntity(KometConcept.CONCEPT_SET_SPECIFICATION_MODEL.nid(),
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

    private Set<Long> yielded(ViewCalculator under, String template) {
        Set<Long> yielded = new TreeSet<>();
        new ConceptSetSpecificationEvaluator(under).evaluate(specification(under, template, names)).conceptNids()
                .forEach(yielded::add);
        return yielded;
    }

    /** The view of the tests with other statuses allowed, and nothing else changed: what a card's view options set. */
    private ViewCalculator withStatuses(StateSet statuses) {
        ViewCoordinateRecord coordinate = view.viewCoordinateRecord();
        return ViewCalculatorWithCache.getCalculator(coordinate.withStampCoordinate(
                coordinate.stampCoordinate().withAllowedStates(statuses)));
    }

    /** Writes a concept's inferred definition: one attribute, with one concept as its value. */
    private static void definition(StampedWriter writer, ConceptFacade concept, ConceptFacade attribute,
                                   ConceptFacade value) {
        UUID conceptUuid = concept.publicId().asUuidArray()[0];
        int[] ordinal = {0};
        LogicalExpressionBuilder builder = new LogicalExpressionBuilder(
                UuidT5Generator.get(conceptUuid, "definition root"),
                () -> UuidT5Generator.get(conceptUuid, "axiom vertex " + ordinal[0]++));
        builder.NecessarySet(builder.And(builder.SomeRole(attribute, builder.ConceptAxiom(value))));
        writer.semantic(PublicIds.of(UuidT5Generator.get(conceptUuid, "inferred axioms")),
                KernelPattern.EL_PLUS_PLUS_INFERRED_AXIOMS_PATTERN.publicId(), concept.publicId(),
                (DiTreeEntity) builder.build().sourceGraph());
    }

    /** Writes where a concept is in the inferred hierarchy: the concepts below it and above it. */
    private static void navigation(StampedWriter writer, ConceptFacade concept, List<ConceptFacade> children,
                                   List<ConceptFacade> parents) {
        writer.semantic(PublicIds.of(UuidT5Generator.singleSemanticUuid(
                        KernelPattern.INFERRED_NAVIGATION_PATTERN.publicId(), concept.publicId())),
                KernelPattern.INFERRED_NAVIGATION_PATTERN.publicId(), concept.publicId(),
                LongIds.set.of(children.stream().mapToLong(ConceptFacade::nid).toArray()),
                LongIds.set.of(parents.stream().mapToLong(ConceptFacade::nid).toArray()));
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
