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

import dev.ikm.komet.terms.KometConcept;
import dev.ikm.komet.terms.KometPattern;
import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.id.PublicIds;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.util.uuid.UuidT5Generator;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.edit.EditCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.entity.transaction.StampedWriter;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.State;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationBuilder;
import network.ike.komet.claude.conceptset.text.EclReader;
import network.ike.komet.claude.conceptset.text.ViewEclConcepts;
import network.ike.komet.document.guide.GuideSetReader;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.File;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A concept set as the export of an HL7 guide is given it: which specifications FHIR's own filters
 * state, which only SNOMED's ECL does, and which neither does. The specifications are written to the
 * starter set, on the history profiles of the concept set specification's own model.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GuideSetReadsIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");
    private static final UUID NAMESPACE = UUID.fromString("5b7a0c9e-41d2-5f38-9a66-0d3c7e81b254");

    private EditCoordinateRecord edit;
    private ViewCalculator view;

    @BeforeAll
    void startStore() {
        assertTrue(PB_STARTER_DATA.exists(), "Starter data must be present at " + PB_STARTER_DATA.getAbsolutePath());
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
        new LoadEntitiesFromProtobufFile(PB_STARTER_DATA).compute();
        edit = Coordinates.Edit.Default();
        view = Calculators.View.Default();
    }

    @AfterAll
    void stopStore() {
        PrimitiveData.stop();
    }

    private StampedWriter writer(String name) {
        return writer(name, State.ACTIVE);
    }

    private StampedWriter writer(String name, State state) {
        return StampedWriter.open(name, state, ConceptFacade.make(edit.getAuthorNidForChanges()),
                ConceptFacade.make(edit.getDefaultModuleNid()), ConceptFacade.make(edit.getDefaultPathNid()));
    }

    /** A committed concept that names a set, with the specification given, or with none when it is null. */
    private long named(String name, DiTreeEntity tree) {
        PublicId id = PublicIds.of(UuidT5Generator.get(NAMESPACE, name));
        StampedWriter writer = writer(name);
        writer.concept(id);
        if (tree != null) {
            writer.semantic(PublicIds.of(UuidT5Generator.get(NAMESPACE, "specification of " + name)),
                    KometPattern.CONCEPT_SET_SPECIFICATION_PATTERN.publicId(), id, tree);
        }
        writer.commit();
        return PrimitiveData.nid(id);
    }

    private static String uuid(ConceptFacade concept) {
        return "uuid#" + concept.publicId().asUuidArray()[0];
    }

    private GuideSetReader.Read read(String name, String ecl) {
        return new GuideSetReads().read(named(name, EclReader.read(ecl, new ViewEclConcepts(view))), view).orElseThrow();
    }

    private static GuideSetReader.Term term(ConceptFacade concept, String op) {
        return new GuideSetReader.Term(concept.nid(), op);
    }

    private static List<Long> nids(ConceptFacade... concepts) {
        return java.util.Arrays.stream(concepts).map(ConceptFacade::nid).sorted().toList();
    }

    private static List<Long> sorted(long[] nids) {
        return LongStream.of(nids).sorted().boxed().toList();
    }

    @Test
    void joinedHierarchiesAndOneSetTakenFromAnotherAreFilters() {
        GuideSetReader.Read kinds = read("kinds", "<< " + uuid(KometConcept.HISTORY_PROFILE_VALUE));
        assertTrue(kinds.complete());
        assertEquals(List.of(term(KometConcept.HISTORY_PROFILE_VALUE, GuideSetReader.KINDS_AND_ITSELF)), kinds.include());
        assertEquals(List.of(), kinds.exclude());
        assertNotNull(kinds.ecl());
        assertEquals(nids(KometConcept.HISTORY_PROFILE_VALUE, KometConcept.MINIMUM_HISTORY_PROFILE, KometConcept.MODERATE_HISTORY_PROFILE,
                KometConcept.MAXIMUM_HISTORY_PROFILE), sorted(kinds.members()));

        GuideSetReader.Read joined = read("joined", "< " + uuid(KometConcept.HISTORY_PROFILE_VALUE) + " OR " + uuid(KometConcept.LEAST_COUNT));
        assertEquals(List.of(term(KometConcept.HISTORY_PROFILE_VALUE, GuideSetReader.KINDS), term(KometConcept.LEAST_COUNT, GuideSetReader.ITSELF)), joined.include());
        assertEquals(nids(KometConcept.HISTORY_PROFILE_VALUE, KometConcept.LEAST_COUNT), sorted(joined.referenced()));

        GuideSetReader.Read without = read("without", "<< " + uuid(KometConcept.HISTORY_PROFILE_VALUE) + " MINUS " + uuid(KometConcept.MAXIMUM_HISTORY_PROFILE));
        assertEquals(List.of(term(KometConcept.HISTORY_PROFILE_VALUE, GuideSetReader.KINDS_AND_ITSELF)), without.include());
        assertEquals(List.of(term(KometConcept.MAXIMUM_HISTORY_PROFILE, GuideSetReader.ITSELF)), without.exclude());
        assertEquals(nids(KometConcept.HISTORY_PROFILE_VALUE, KometConcept.MINIMUM_HISTORY_PROFILE, KometConcept.MODERATE_HISTORY_PROFILE), sorted(without.members()));
    }

    @Test
    void anyOtherRuleIsEclAloneAndAPathFilterIsNeither() {
        GuideSetReader.Read oneLevel = read("one level", "<! " + uuid(KometConcept.HISTORY_PROFILE_VALUE));
        assertNull(oneLevel.include(), "the children of a concept are not one of FHIR's own filters here");
        assertNotNull(oneLevel.ecl());
        assertEquals(3, oneLevel.members().length);
        GuideSetReader.Read both = read("both", "<< " + uuid(KometConcept.HISTORY_PROFILE_VALUE) + " AND << " + uuid(KometConcept.MAXIMUM_HISTORY_PROFILE));
        assertNull(both.include());
        assertNotNull(both.ecl());

        GuideSetReader.Read onAPath = read("on a path", "<< " + uuid(KometConcept.HISTORY_PROFILE_VALUE) + " {{ C pathId = "
                + uuid(ConceptFacade.make(edit.getDefaultPathNid())) + " }}");
        assertNull(onAPath.include());
        assertNull(onAPath.ecl(), "a path filter is Komet's own, and no part of SNOMED's ECL");
        assertTrue(onAPath.complete());
    }

    @Test
    void aMemberIsAnActiveConceptWhateverTheViewShows() {
        PublicId id = PublicIds.of(UuidT5Generator.get(NAMESPACE, "a retired concept"));
        StampedWriter writer = writer("a retired concept", State.INACTIVE);
        writer.concept(id);
        writer.commit();
        ConceptFacade retired = ConceptFacade.make(PrimitiveData.nid(id));
        assertTrue(view.latest(retired.nid()).isPresent(), "the view of this test shows an inactive concept");

        GuideSetReader.Read both = read("with a retired concept", uuid(KometConcept.LEAST_COUNT) + " OR " + uuid(retired));
        assertEquals(List.of(KometConcept.LEAST_COUNT.nid()), sorted(both.members()));
        assertEquals(List.of(term(KometConcept.LEAST_COUNT, GuideSetReader.ITSELF), term(retired, GuideSetReader.ITSELF)), both.include(),
                "the rule is the author's, and names what the author named");

        GuideSetReader.Read asked = read("retired concepts asked for", "(" + uuid(KometConcept.LEAST_COUNT) + " OR " + uuid(retired) + ") {{ C active = false }}");
        assertEquals(List.of(retired.nid()), sorted(asked.members()), "a rule that itself asks for inactive concepts is evaluated as it is written");
    }

    @Test
    void aSetWithNoWholeSpecificationIsNotComplete() {
        ConceptSetSpecificationBuilder open = new ConceptSetSpecificationBuilder();
        open.or(open.root());
        Optional<GuideSetReader.Read> read = new GuideSetReads().read(named("open", open.asDiTree()), view);
        assertTrue(read.isPresent());
        assertFalse(read.get().complete());
        assertEquals(0, read.get().members().length);
        assertEquals(Optional.empty(), new GuideSetReads().read(named("no set", null), view), "a concept that names no set is no set");
    }
}
