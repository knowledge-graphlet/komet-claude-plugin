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

import dev.ikm.tinkar.common.id.LongIds;
import dev.ikm.tinkar.common.id.PublicIds;
import dev.ikm.tinkar.common.service.PluggableService;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.service.TrackingCallable;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.edit.EditCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.ViewCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculatorWithCache;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.entity.transaction.StampedWriter;
import dev.ikm.tinkar.reasoner.service.ReasonerService;
import dev.ikm.tinkar.terms.ComponentWithNid;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import dev.ikm.tinkar.terms.KernelPattern;
import dev.ikm.tinkar.terms.State;
import network.ike.komet.claude.conceptset.evaluation.EvaluationTestSupport.Names;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;

import java.io.File;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static network.ike.komet.claude.conceptset.evaluation.EvaluationTestSupport.assertYields;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A concept set specification evaluated on two cases of the reasoner test knowledge base, each
 * classified here by the reasoner, so that a refinement reads definitions the reasoner inferred
 * (IKE-Network/ike-issues#1445).
 *
 * <p><b>The endocarditis case</b>, as its OWL states it:
 * <pre>
 * Thing
 *   BodyValve
 *     HeartValve            part-of Heart
 *   Disease
 *     Heartdisease          = Disease and has-location Heart
 *     Inflammation          acts-on Tissue
 *   Heart
 *   IsStateNeedsTreatment   contains Heartdisease and has-location HeartValve
 *   Tissue
 *     Endocardium           contained-in HeartValve
 *     Pericardium           contained-in Heart
 *
 * Endocarditis   Inflammation and has-location Endocardium
 * Pericarditis   Inflammation and has-location Pericardium
 *
 * part-of is a kind of contained-in; has-location followed by contained-in is has-location.
 * </pre>
 * So the reasoner places both Endocarditis and Pericarditis below Heartdisease and Inflammation,
 * and Endocarditis below IsStateNeedsTreatment as well. Each inherits acts-on Tissue.
 *
 * <p><b>The case of a concrete value</b>: A is a B, and its R is 11.
 *
 * <p>The sets asked for are the ones that follow from what is stated whichever way the reasoner
 * writes its normal form: a test here does not say whether an attribute a property chain implies
 * is written on a concept.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ConceptSetSpecificationOnReasonerTestKbIT {

    private static final File STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");
    private static final File REASONER_TEST_KB = new File("target/data/reasoner-test-kb-unreasoned-pb.zip");
    private static final String ENDOCARDITIS = "classification/endocarditis";
    private static final String CONCRETE_VALUE = "classification/StructuralDataHasValueInclusion";

    /**
     * The identifier source that marks a case's module with the case's path: tinkar-core's
     * {@code ReasonerTestKb.CASE_IDENTIFIER_SOURCE}, named here by its identity so that the tests
     * of this plugin do not take the importer and its OWL parser on their class path.
     */
    private static final EntityProxy.Concept CASE_IDENTIFIER_SOURCE = EntityProxy.Concept.make(
            "ELK test case (ReasonerTestKb)", PublicIds.of("dae3e73a-5991-5454-a3e5-2735bda84f2b"));

    private ViewCalculator view;
    private Names disease;
    private Names concrete;
    private long endocarditisModule;

    @BeforeAll
    void loadAndClassify() throws Exception {
        for (File data : new File[] {STARTER_DATA, REASONER_TEST_KB}) {
            assertTrue(data.isFile(), data + " is missing; the build copies it into target/data");
        }
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
        new LoadEntitiesFromProtobufFile(STARTER_DATA).compute();
        new LoadEntitiesFromProtobufFile(REASONER_TEST_KB).compute();

        // Each case is a module. The view sees the two cases of this test, and no other case.
        Map<String, Long> cases = new TreeMap<>();
        Calculators.View.Default().forEachSemanticVersionOfPattern(KernelPattern.IDENTIFIER_PATTERN.nid(),
                (version, _) -> {
                    if (version.fieldValues().get(0) instanceof ComponentWithNid source
                            && source.nid() == CASE_IDENTIFIER_SOURCE.nid()) {
                        cases.put((String) version.fieldValues().get(1), version.referencedComponentNid());
                    }
                });
        assertTrue(cases.keySet().containsAll(Set.of(ENDOCARDITIS, CONCRETE_VALUE)),
                "the reasoner test knowledge base has the two cases: " + cases.keySet());
        endocarditisModule = cases.get(ENDOCARDITIS);
        long[] otherCases = cases.entrySet().stream()
                .filter(each -> !Set.of(ENDOCARDITIS, CONCRETE_VALUE).contains(each.getKey()))
                .mapToLong(Map.Entry::getValue).toArray();
        ViewCoordinateRecord defaults = Calculators.View.Default().viewCoordinateRecord();
        view = ViewCalculatorWithCache.getCalculator(defaults.withStampCoordinate(
                defaults.stampCoordinate().withExcludedModuleNids(LongIds.set.of(otherCases))));

        ReasonerService reasoner = PluggableService.load(ReasonerService.class).stream()
                .findFirst().orElseThrow().get();
        reasoner.init(view, KernelPattern.EL_PLUS_PLUS_STATED_AXIOMS_PATTERN,
                KernelPattern.EL_PLUS_PLUS_INFERRED_AXIOMS_PATTERN);
        reasoner.extractData(quiet());
        reasoner.loadData(quiet());
        reasoner.computeInferences();
        reasoner.buildNecessaryNormalForm();
        reasoner.writeInferredResults();

        disease = Names.ofModule(view, endocarditisModule);
        concrete = Names.ofModule(view, cases.get(CONCRETE_VALUE));
        assertEquals(19, disease.size(), "the endocarditis case: thirteen classes, five properties and its module");
        assertEquals(5, concrete.size(), "the case of a concrete value: three classes, one property and its module");
    }

    @AfterAll
    void stop() {
        PrimitiveData.stop();
    }

    private static TrackingCallable<Object> quiet() {
        return new TrackingCallable<>() {
            @Override
            protected Object compute() {
                return null;
            }
        };
    }

    // ── The hierarchy the reasoner inferred ──────────────────────────────────

    @Test
    @Order(1)
    void aHierarchyOperatorReadsWhatTheReasonerInferred() {
        yields("< `Disease`", "Heartdisease", "Inflammation", "Endocarditis", "Pericarditis");
        yields("<! `Disease`", "Heartdisease", "Inflammation");
        yields("<< `Heartdisease`", "Heartdisease", "Endocarditis", "Pericarditis");
        yields(">! `Endocarditis`", "Heartdisease", "Inflammation", "IsStateNeedsTreatment");
        yields(">! `Pericarditis`", "Heartdisease", "Inflammation");
        yields("> `Endocarditis` AND << `Thing`",
                "Heartdisease", "Inflammation", "IsStateNeedsTreatment", "Disease", "Thing");
        yields("<< `Heartdisease` AND << `Inflammation`", "Endocarditis", "Pericarditis");
        yields("<< `Heartdisease` MINUS << `IsStateNeedsTreatment`", "Heartdisease", "Pericarditis");
        yields("< `Tissue` OR < `BodyValve`", "Endocardium", "Pericardium", "HeartValve");
        yields("!!< (< `Disease`)", "Endocarditis", "Pericarditis");
        yields("!!> (< `Disease`)", "Heartdisease", "Inflammation");
        // A property is a concept too: part-of is a kind of contained-in.
        yields("<< `contained-in`", "contained-in", "part-of");
    }

    // ── Refinements ──────────────────────────────────────────────────────────

    @Test
    @Order(2)
    void aRefinementReadsTheInferredDefinition() {
        // Stated on the concept.
        yields("< `Disease` : `has-location` = `Endocardium`", "Endocarditis");
        yields("< `Disease` : `has-location` = `Pericardium`", "Pericarditis");
        // Inherited: the reasoner writes what Inflammation says on what is below it.
        yields("<< `Disease` : `acts-on` = `Tissue`", "Inflammation", "Endocarditis", "Pericarditis");
        // The value by its hierarchy.
        yields("<< `Disease` : `has-location` = << `Tissue`", "Endocarditis", "Pericarditis");
        yields("<< `Disease` : `has-location` = < `Thing`, `acts-on` = `Tissue`", "Endocarditis", "Pericarditis");
        // A refinement filters its focus: Inflammation acts on tissue and is not a heart disease.
        yields("<< `Heartdisease` : `acts-on` = `Tissue`", "Endocarditis", "Pericarditis");
        yields("`Inflammation` : `acts-on` = *", "Inflammation");
        yields("`Disease` : `acts-on` = *");
        // Any concept as the focus: every concept is tested.
        yields("* : `contained-in` = `Heart`", "Pericardium");
        // The attribute by its hierarchy: part-of is a kind of contained-in.
        yields("* : << `contained-in` = `Heart`", "Pericardium", "HeartValve");
        yields("* : << `contained-in` = *", "Pericardium", "HeartValve", "Endocardium");
        // One or the other.
        yields("* : `contained-in` = `HeartValve` OR `part-of` = `Heart`", "Endocardium", "HeartValve");
        // Not equal to: an attribute with another value. The endocardium is contained in the heart
        // valve, which is not the heart; the pericardium is contained in the heart and nothing else.
        yields("< `Tissue` : `contained-in` != `Heart`", "Endocardium");
        yields("< `Inflammation` : `acts-on` != `Tissue`");
    }

    @Test
    @Order(3)
    void aCountAsksHowManyAttributesMatch() {
        // No attribute at all: zero, and no more.
        yields("<< `Disease` : [0..0] `acts-on` = *", "Disease", "Heartdisease");
        yields("<< `Disease` : [1..1] `acts-on` = *", "Inflammation", "Endocarditis", "Pericarditis");
        yields("<< `Disease` : [2..*] `acts-on` = *");
        yields("< `Tissue` : [1..*] `contained-in` = *", "Endocardium", "Pericardium");
    }

    @Test
    @Order(4)
    void aProjectionYieldsTheValuesOfAnAttribute() {
        yields("`Inflammation` . `acts-on`", "Tissue");
        yields("(<< `Disease`) . `acts-on`", "Tissue");
        yields("`Endocardium` . `contained-in`", "HeartValve");
        yields("(< `Tissue`) . `contained-in`", "HeartValve", "Heart");
        // One projection after another: what the endocardium is contained in is part of the heart.
        yields("`Endocardium` . `contained-in` . `part-of`", "Heart");
        yields("`Disease` . `acts-on`");
        // A reversed attribute is the same projection, joined to the focus: the tissues that are
        // the location of an inflammation.
        yields("< `Tissue` : R `has-location` = < `Inflammation`", "Endocardium", "Pericardium");
        yields("< `Thing` : R `acts-on` = `Inflammation`", "Tissue");
    }

    @Test
    @Order(5)
    void aNumberIsComparedWithTheConcreteValueOfAnAttribute() {
        concrete("< `B` : `R` = #11", "A");
        concrete("< `B` : `R` >= #11", "A");
        concrete("< `B` : `R` <= #11", "A");
        concrete("< `B` : `R` > #10", "A");
        concrete("< `B` : `R` < #11.5", "A");
        concrete("< `B` : `R` > #11");
        concrete("< `B` : `R` < #11");
        concrete("< `B` : `R` = #12");
        concrete("< `B` : `R` != #11");
        concrete("< `B` : `R` != #12", "A");
        // A number is not a concept, and text is not a number.
        concrete("< `B` : `R` = *");
        concrete("< `B` : `R` = \"11\"");
        concrete("<< `B` : [0..0] `R` = #11", "B");
    }

    // ── The version the view sees ────────────────────────────────────────────

    @Test
    @Order(6)
    void aModuleFilterKeepsTheConceptsOfOneCase() {
        yields("< `Thing` {{ C moduleId = `" + ENDOCARDITIS + "` }}",
                "BodyValve", "Disease", "Endocarditis", "Endocardium", "Heart", "HeartValve", "Heartdisease",
                "Inflammation", "IsStateNeedsTreatment", "Pericarditis", "Pericardium", "Tissue");
        yields("* {{ C moduleId = `" + ENDOCARDITIS + "` }}",
                "BodyValve", "Disease", "Endocarditis", "Endocardium", "Heart", "HeartValve", "Heartdisease",
                "Inflammation", "IsStateNeedsTreatment", "Pericarditis", "Pericardium", "Thing", "Tissue", "acts-on",
                ENDOCARDITIS, "contained-in", "has-location", "part-of", "topObjectProperty");
        yields("< `Thing` {{ C moduleId != `" + ENDOCARDITIS + "` }}");
    }

    @Test
    @Order(7)
    void aStatusFilterReachesARetiredConceptInTheHierarchy() {
        yields("< `Tissue`", "Endocardium", "Pericardium");

        // Retire the pericardium: a new version of the concept, not active.
        EditCoordinateRecord edit = Coordinates.Edit.Default();
        ConceptFacade pericardium = ConceptFacade.make(disease.nid("Pericardium"));
        StampedWriter writer = StampedWriter.open("Retire the pericardium", State.INACTIVE,
                ConceptFacade.make(edit.getAuthorNidForChanges()), ConceptFacade.make(endocarditisModule),
                ConceptFacade.make(edit.getDefaultPathNid()));
        writer.concept(pericardium.publicId());
        writer.commit();

        yields("< `Tissue` {{ C active = true }}", "Endocardium");
        yields("< `Tissue` {{ C active = false }}", "Pericardium");
        yields("< `Tissue` {{ C active = * }}", "Endocardium", "Pericardium");
        yields("(< `Tissue` {{ C active = false }}) . `contained-in`", "Heart");
    }

    private void yields(String template, String... expected) {
        assertYields(view, disease, template, expected);
    }

    private void concrete(String template, String... expected) {
        assertYields(view, concrete, template, expected);
    }
}
