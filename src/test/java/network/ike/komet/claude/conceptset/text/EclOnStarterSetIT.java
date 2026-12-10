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
package network.ike.komet.claude.conceptset.text;

import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.id.PublicIds;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.util.uuid.UuidT5Generator;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.edit.EditCoordinateRecord;
import dev.ikm.tinkar.coordinate.stamp.calculator.Latest;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.entity.transaction.StampedWriter;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import dev.ikm.tinkar.terms.State;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.foundation.ike.bindings.IkePattern;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AttributeRefinement;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.ConceptReference;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.SetOperation;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationBuilder;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationExpression;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationSemantic;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The ECL reader and writer on the starter set (IKE-Network/ike-issues#1445): the symbols they
 * read and write are the ones the starter set binds to each construct, and a concept is written
 * by a public identifier and found again by it.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class EclOnStarterSetIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");
    private static final UUID NAMESPACE = UUID.fromString("7e2b9c40-1d6f-5a83-9b47-c0e5d2f81a36");
    private static final String UUID_REFERENCE = "uuid#[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12} \\|[^|]+\\|";

    private EditCoordinateRecord edit;
    private ViewCalculator view;
    private ViewEclConcepts concepts;

    @BeforeAll
    void startStore() {
        assertTrue(PB_STARTER_DATA.exists(), "Starter data must be present at " + PB_STARTER_DATA.getAbsolutePath());
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
        new LoadEntitiesFromProtobufFile(PB_STARTER_DATA).compute();
        edit = Coordinates.Edit.Default();
        view = Calculators.View.Default();
        concepts = new ViewEclConcepts(view);
    }

    @AfterAll
    void stopStore() {
        PrimitiveData.stop();
    }

    /** {@code < focus : attribute = << value} over three concepts of the starter set. */
    private static ConceptSetSpecificationBuilder refined(ConceptFacade focus, ConceptFacade attribute, ConceptFacade value) {
        ConceptSetSpecificationBuilder builder = new ConceptSetSpecificationBuilder();
        SetOperation and = builder.and(builder.root());
        builder.concept(builder.hierarchy(and, ConceptSetSpecificationSemantic.DESCENDANT_OF), focus);
        AttributeRefinement refinement = builder.attribute(and);
        builder.concept(refinement, attribute);
        builder.concept(builder.hierarchy(refinement, ConceptSetSpecificationSemantic.DESCENDANT_OR_SELF_OF), value);
        return builder;
    }

    private static List<Long> referenced(DiTreeEntity tree) {
        List<Long> nids = new ArrayList<>();
        for (ConceptReference reference : ConceptSetSpecificationExpression.from(tree).nodesOfType(ConceptReference.class)) {
            nids.add(reference.concept().orElseThrow().nid());
        }
        return nids;
    }

    @Test
    void theSymbolsReadAndWrittenAreTheOnesTheStarterSetBindsToEachConstruct() {
        // Keyword of ECL -> what the starter set says it names. A symbol may name two things:
        // the less than sign is a comparison and the descendant of operator.
        long ecl = IkeConcept.SNOMED_CT_EXPRESSION_CONSTRAINT_LANGUAGE.nid();
        Map<String, Set<Long>> bound = new HashMap<>();
        EntityService.get().forEachSemanticOfPattern(IkePattern.EXPRESSION_LANGUAGE_KEYWORD_PATTERN.nid(), semantic -> {
            Latest<SemanticEntityVersion> latest = view.latest(semantic.nid());
            if (latest.isPresent()) {
                List<Object> fields = latest.get().fieldValues().toList();
                if (((EntityFacade) fields.get(0)).nid() == ecl) {
                    bound.computeIfAbsent((String) fields.get(1), ignored -> new HashSet<>())
                            .add(semantic.referencedComponentNid());
                }
            }
        });
        assertFalse(bound.isEmpty(), "the starter set binds ECL's keywords");

        Map<String, Long> used = new HashMap<>();
        for (Map.Entry<String, ConceptSetSpecificationSemantic> operator : EclSymbols.OPERATORS) {
            used.put(operator.getKey() + " as an operator", operator.getValue().nid);
        }
        for (Map.Entry<String, ConceptFacade> comparison : EclSymbols.COMPARISONS) {
            used.put(comparison.getKey() + " as a comparison", comparison.getValue().nid());
        }
        used.put("* as a focus", ConceptSetSpecificationSemantic.ANY_CONCEPT.nid);
        used.put("^ as an operator", ConceptSetSpecificationSemantic.MEMBER_OF.nid);
        used.put("^R as an operator", ConceptSetSpecificationSemantic.REFERENCE_SET_CONTAINING.nid);
        used.put("AND as an operator", ConceptSetSpecificationSemantic.SET_AND.nid);
        used.put("OR as an operator", ConceptSetSpecificationSemantic.SET_OR.nid);
        used.put("MINUS as an operator", ConceptSetSpecificationSemantic.SET_DIFFERENCE.nid);
        used.put(": as an operator", ConceptSetSpecificationSemantic.ATTRIBUTE_REFINEMENT.nid);
        used.put(". as an operator", ConceptSetSpecificationSemantic.ATTRIBUTE_VALUE_PROJECTION.nid);
        used.put("{ } as an operator", ConceptSetSpecificationSemantic.ATTRIBUTE_GROUP.nid);
        used.put("[ ] as an operator", ConceptSetSpecificationSemantic.ATTRIBUTE_COUNT.nid);
        used.put("+HISTORY as an operator", ConceptSetSpecificationSemantic.HISTORY_EXTENSION.nid);
        used.put("{{ C active }} as an operator", ConceptSetSpecificationSemantic.STATUS_FILTER.nid);
        used.put("{{ C moduleId }} as an operator", ConceptSetSpecificationSemantic.MODULE_FILTER.nid);
        used.put("{{ C effectiveTime }} as an operator", ConceptSetSpecificationSemantic.TIME_FILTER.nid);

        List<String> unbound = new ArrayList<>();
        for (Map.Entry<String, Long> use : used.entrySet()) {
            String symbol = use.getKey().substring(0, use.getKey().indexOf(" as "));
            if (!bound.getOrDefault(symbol, Set.of()).contains(use.getValue())) {
                unbound.add(use.getKey());
            }
        }
        assertEquals(List.of(), unbound, "each symbol is bound in the starter set to the construct it is read as");
        assertEquals(10, EclSymbols.OPERATORS.size(), "the constraint operators of ECL 2.3");
    }

    @Test
    void aConceptIsWrittenByAPublicIdentifierWithItsNameAndFoundAgainByIt() {
        ConceptFacade focus = IkeConcept.SNOMED_CT_EXPRESSION_CONSTRAINT_LANGUAGE;
        ConceptFacade attribute = IkeConcept.HISTORY_PROFILE;
        ConceptFacade value = IkeConcept.MODERATE_HISTORY_PROFILE;
        DiTreeEntity tree = refined(focus, attribute, value).asDiTree();

        String text = EclWriter.write(tree, concepts);
        assertTrue(text.matches("< " + UUID_REFERENCE + " : " + UUID_REFERENCE + " = << " + UUID_REFERENCE), text);
        for (ConceptFacade concept : List.of(focus, attribute, value)) {
            assertTrue(text.contains(concepts.identifier(concept) + " |"), "the identifier of each concept: " + text);
            assertEquals(concept.nid(), concepts.byAlternateIdentifier("uuid",
                    concepts.identifier(concept).substring("uuid#".length())).orElseThrow().nid());
        }
        assertTrue(text.contains(" |SNOMED CT Expression Constraint Language"), "a concept's name is its term: " + text);

        DiTreeEntity read = EclReader.read(text, concepts);
        assertEquals(List.of(focus.nid(), attribute.nid(), value.nid()), referenced(read));
        assertEquals(text, EclWriter.write(read, concepts));
        // The alias is read in any case, and the term is not needed.
        String bare = text.replaceAll(" \\|[^|]+\\|", "").replace("uuid#", "UUID#");
        assertEquals(List.of(focus.nid(), attribute.nid(), value.nid()), referenced(EclReader.read(bare, concepts)));
    }

    @Test
    void anIdentifierTheStoreHasNoConceptForIsRefused() {
        for (String identifier : List.of(
                "404684003",
                "uuid#" + UuidT5Generator.get(NAMESPACE, "no such concept"),
                "uuid#not-a-uuid",
                "LOINC#54486-6",
                "uuid#" + IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.publicId().asUuidArray()[0])) {
            EclRefusal refusal = assertThrows(EclRefusal.class, () -> EclReader.read("<< " + identifier, concepts),
                    identifier);
            assertEquals("No concept here has the identifier " + identifier, refusal.reason());
            assertEquals(4, refusal.column());
            assertFalse(refusal.leftOut());
        }
    }

    @Test
    void aSpecificationReadFromTextIsStoredAndWrittenTheSameAgain() {
        String text = EclWriter.write(refined(IkeConcept.SNOMED_CT_EXPRESSION_CONSTRAINT_LANGUAGE,
                IkeConcept.HISTORY_PROFILE, IkeConcept.MAXIMUM_HISTORY_PROFILE).asDiTree(), concepts);
        DiTreeEntity read = EclReader.read(text, concepts);

        PublicId namedSet = EntityProxy.Concept.make("Constructs with the maximum profile",
                UuidT5Generator.get(NAMESPACE, "a named set")).publicId();
        StampedWriter conceptWriter = writer("A concept that names a set");
        conceptWriter.concept(namedSet);
        conceptWriter.commit();
        StampedWriter specificationWriter = writer("A concept set specification read from ECL");
        long nid = specificationWriter.semantic(PublicIds.newRandom(), IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.publicId(),
                namedSet, read);
        specificationWriter.commit();

        Latest<SemanticEntityVersion> latest = view.latest(nid);
        assertTrue(latest.isPresent(), "the specification has a latest version");
        DiTreeEntity stored = assertInstanceOf(DiTreeEntity.class, latest.get().fieldValues().get(0));
        assertEquals(text, EclWriter.write(stored, concepts), "the stored tree is written as the text it was read from");
    }

    private StampedWriter writer(String name) {
        return StampedWriter.open(name, State.ACTIVE, ConceptFacade.make(edit.getAuthorNidForChanges()),
                ConceptFacade.make(edit.getDefaultModuleNid()), ConceptFacade.make(edit.getDefaultPathNid()));
    }
}
