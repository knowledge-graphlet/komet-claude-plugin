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

import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.id.PublicIds;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.util.uuid.UuidT5Generator;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.edit.EditCoordinateRecord;
import dev.ikm.tinkar.coordinate.stamp.calculator.Latest;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.graph.EntityVertex;
import dev.ikm.tinkar.entity.graph.VertexIdentityTable;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.entity.transaction.StampedWriter;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import dev.ikm.tinkar.terms.KernelConcept;
import dev.ikm.tinkar.terms.State;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.foundation.ike.bindings.IkePattern;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AttributeCount;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AttributeRefinement;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.ConceptReference;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.Hierarchy;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.HistoryExtension;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.SetOperation;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.TimeFilter;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationBuilder;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationExpression;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationIdentityTable;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationSemantic;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.File;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A concept set specification written to the starter set's Concept set specification pattern, as a
 * semantic on the concept that names the set, and read back (IKE-Network/ike-issues#1312; plan
 * {@code notes/plan-2026-12-09-ecl-editor.adoc}). Vertex identity is the write path's: a second
 * version keeps every vertex that is still there, whether the tree was edited through the
 * builder or built again from nothing, as text read again is.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ConceptSetSpecificationWriteIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");
    private static final UUID NAMESPACE = UUID.fromString("c1d7e3a5-90b2-5f46-8e1a-4b6d8f0a2c35");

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

    private static EntityProxy.Concept concept(String name) {
        return EntityProxy.Concept.make(name, UuidT5Generator.get(NAMESPACE, "concept-set-specification-write:" + name));
    }

    private StampedWriter writer(String name) {
        return StampedWriter.open(name, State.ACTIVE, ConceptFacade.make(edit.getAuthorNidForChanges()),
                ConceptFacade.make(edit.getDefaultModuleNid()), ConceptFacade.make(edit.getDefaultPathNid()));
    }

    /** A committed concept that names a set, for a specification to be a semantic on. */
    private PublicId namedSet(String name) {
        PublicId id = concept(name).publicId();
        StampedWriter writer = writer("A concept that names a set: " + name);
        writer.concept(id);
        writer.commit();
        return id;
    }

    /** Writes a version of a specification and commits it. */
    private long write(PublicId specification, PublicId namedSet, DiTreeEntity tree) {
        StampedWriter writer = writer("A concept set specification");
        long nid = writer.semantic(specification, IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.publicId(), namedSet, tree);
        writer.commit();
        return nid;
    }

    private DiTreeEntity latestTree(long semantic) {
        Latest<SemanticEntityVersion> latest = view.latest(semantic);
        assertTrue(latest.isPresent(), "the specification has a latest version");
        List<Object> fields = latest.get().fieldValues().toList();
        assertEquals(1, fields.size(), "the pattern has one field, the tree");
        return assertInstanceOf(DiTreeEntity.class, fields.get(0));
    }

    /** {@code << first OR << second OR ...}: one operator over each concept, in the order given. */
    private static ConceptSetSpecificationBuilder descendantsOrSelfOfAnyOf(String... concepts) {
        ConceptSetSpecificationBuilder builder = new ConceptSetSpecificationBuilder();
        SetOperation or = builder.or(builder.root());
        for (String name : concepts) {
            builder.concept(builder.hierarchy(or, ConceptSetSpecificationSemantic.DESCENDANT_OR_SELF_OF), concept(name));
        }
        return builder;
    }

    /** The operand of a set that is a hierarchy operator over a concept. */
    private static Hierarchy operandOver(DiTreeEntity tree, String conceptName) {
        return operandOver(ConceptSetSpecificationExpression.from(tree), conceptName);
    }

    private static Hierarchy operandOver(ConceptSetSpecificationExpression expression, String conceptName) {
        SetOperation set = (SetOperation) expression.root().expression().orElseThrow();
        long wanted = concept(conceptName).nid();
        for (ConceptSetSpecification operand : set.operands()) {
            if (operand instanceof Hierarchy hierarchy && hierarchy.operand().orElse(null) instanceof ConceptReference reference
                    && reference.concept().orElseThrow().nid() == wanted) {
                return hierarchy;
            }
        }
        throw new AssertionError("no operand over " + conceptName);
    }

    private static Set<UUID> identities(DiTreeEntity tree) {
        Set<UUID> identities = new HashSet<>();
        for (EntityVertex vertex : tree.vertexMap()) {
            identities.add(vertex.asUuid());
        }
        return identities;
    }

    @Test
    void aSpecificationIsWrittenToItsPatternAndReadBack() {
        ConceptSetSpecificationBuilder builder = new ConceptSetSpecificationBuilder();
        SetOperation and = builder.and(builder.root());
        builder.concept(builder.hierarchy(and, ConceptSetSpecificationSemantic.DESCENDANT_OF), concept("Clinical finding"));
        SetOperation inGroup = builder.and(builder.group(and));
        AttributeRefinement site = builder.attribute(inGroup);
        builder.concept(site, concept("Finding site"));
        builder.concept(builder.hierarchy(site, ConceptSetSpecificationSemantic.DESCENDANT_OR_SELF_OF),
                concept("Pulmonary valve structure"));
        AttributeCount count = builder.count(inGroup, 1, 2);
        AttributeRefinement strength = builder.attribute(count, IkeConcept.GREATER_THAN_OR_EQUAL_TO, new BigDecimal("2.5"));
        builder.concept(strength, concept("Strength"));
        HistoryExtension history = builder.history(and, IkeConcept.MODERATE_HISTORY_PROFILE);
        Instant since = Instant.parse("2026-01-31T00:00:00Z");
        TimeFilter filter = builder.timeFilter(history, IkeConcept.GREATER_THAN_OR_EQUAL_TO, since);
        builder.concept(builder.filter(filter, ConceptSetSpecificationSemantic.PATH_FILTER), concept("Asthma"));
        assertEquals(List.of("the values that Concept path filter allows"), builder.completeness());
        builder.concept(filter.operand().orElseThrow(), KernelConcept.DEVELOPMENT_PATH);
        assertEquals(List.of(), builder.completeness());

        long nid = write(PublicIds.newRandom(), namedSet("Pulmonary valve findings"), builder.asDiTree());
        DiTreeEntity stored = latestTree(nid);

        Latest<SemanticEntityVersion> written = view.latest(nid);
        assertEquals(IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.nid(), written.get().patternNid());
        assertEquals(List.of(), ConceptSetSpecificationBuilder.wellFormedness(stored));
        assertEquals(builder.asDiTree().vertexMap().size(), stored.vertexMap().size());
        assertInstanceOf(ConceptSetSpecificationIdentityTable.class, VertexIdentityTable.forTree(stored).orElseThrow());

        ConceptSetSpecificationExpression read = ConceptSetSpecificationExpression.from(stored);
        SetOperation readAnd = assertInstanceOf(SetOperation.class, read.root().expression().orElseThrow());
        assertEquals(3, readAnd.operands().size());
        assertEquals(1, read.nodesOfType(AttributeCount.class).size());
        AttributeCount readCount = read.nodesOfType(AttributeCount.class).get(0);
        assertEquals(1, readCount.least().orElseThrow());
        assertEquals(2, readCount.greatest().orElseThrow());
        AttributeRefinement readStrength = assertInstanceOf(AttributeRefinement.class, readCount.operand().orElseThrow());
        assertEquals(IkeConcept.GREATER_THAN_OR_EQUAL_TO.nid(), readStrength.comparison().orElseThrow().nid());
        assertEquals(new BigDecimal("2.5"), readStrength.literal().orElseThrow(), "a decimal is stored as a decimal");
        assertEquals(IkeConcept.MODERATE_HISTORY_PROFILE.nid(),
                read.nodesOfType(HistoryExtension.class).get(0).profile().orElseThrow().nid());
        TimeFilter readFilter = read.nodesOfType(TimeFilter.class).get(0);
        assertEquals(since, readFilter.time().orElseThrow(), "a time is stored as a time");
        assertEquals(IkeConcept.GREATER_THAN_OR_EQUAL_TO.nid(), readFilter.comparison().orElseThrow().nid());
    }

    @Test
    void anEditThroughTheBuilderKeepsEveryVertexThatKeepsItsMeaning() {
        PublicId specification = PublicIds.newRandom();
        PublicId namedSet = namedSet("Three kinds of disorder");
        long nid = write(specification, namedSet,
                descendantsOrSelfOfAnyOf("Heart disorder", "Lung disorder", "Kidney disorder").asDiTree());
        DiTreeEntity first = latestTree(nid);
        UUID lung = operandOver(first, "Lung disorder").vertexUUID();
        UUID lungConcept = operandOver(first, "Lung disorder").operand().orElseThrow().vertexUUID();
        UUID kidneyConcept = operandOver(first, "Kidney disorder").operand().orElseThrow().vertexUUID();

        ConceptSetSpecificationBuilder builder = new ConceptSetSpecificationBuilder(first);
        builder.changeMeaning(operandOver(builder.expression(), "Lung disorder"), ConceptSetSpecificationSemantic.DESCENDANT_OF);
        builder.setConcept((ConceptReference) operandOver(builder.expression(), "Kidney disorder").operand().orElseThrow(),
                concept("Liver disorder"));
        SetOperation or = (SetOperation) builder.root().expression().orElseThrow();
        builder.concept(builder.hierarchy(or, ConceptSetSpecificationSemantic.CHILD_OF), concept("Skin disorder"));
        write(specification, namedSet, builder.asDiTree());

        DiTreeEntity second = latestTree(nid);
        assertEquals(2, EntityHandle.get(nid).expectEntity().versions().size(), "the edit is a second version");
        assertEquals(first.vertexMap().size() + 2, second.vertexMap().size());
        // A vertex keeps its meaning for life in the store, so the operator whose meaning changed
        // is a vertex of its own and the one it replaced is retired. Every other vertex of the
        // first version is still there, the concept beneath the new operator among them.
        Set<UUID> retired = new HashSet<>(identities(first));
        retired.removeAll(identities(second));
        assertEquals(Set.of(lung), retired, "only the operator whose meaning changed is another vertex");
        ConceptSetSpecificationExpression read = ConceptSetSpecificationExpression.from(second);
        Hierarchy lungNow = operandOver(second, "Lung disorder");
        assertEquals(ConceptSetSpecificationSemantic.DESCENDANT_OF, lungNow.semantic());
        assertEquals(lungConcept, lungNow.operand().orElseThrow().vertexUUID(),
                "the concept beneath the changed operator is the same vertex");
        assertEquals(concept("Liver disorder").nid(),
                assertInstanceOf(ConceptReference.class, read.vertex(kidneyConcept)).concept().orElseThrow().nid(),
                "the concept changed in place");
        assertEquals(ConceptSetSpecificationSemantic.CHILD_OF, operandOver(second, "Skin disorder").semantic());
        assertEquals(List.of(), ConceptSetSpecificationBuilder.wellFormedness(second));
    }

    @Test
    void aSpecificationBuiltAgainFromNothingIsCorrelatedWithTheVersionBefore() {
        PublicId specification = PublicIds.newRandom();
        PublicId namedSet = namedSet("Three kinds of procedure");
        long nid = write(specification, namedSet,
                descendantsOrSelfOfAnyOf("Heart procedure", "Lung procedure", "Kidney procedure").asDiTree());
        DiTreeEntity first = latestTree(nid);

        // The same three operands in another order and one more, with identities of its own, as
        // the specification's text read again gives.
        write(specification, namedSet, descendantsOrSelfOfAnyOf("Kidney procedure", "Heart procedure", "Skin procedure",
                "Lung procedure").asDiTree());
        DiTreeEntity second = latestTree(nid);

        assertEquals(first.root().asUuid(), second.root().asUuid(), "the root is the same vertex");
        assertEquals(ConceptSetSpecificationExpression.from(first).root().expression().orElseThrow().vertexUUID(),
                ConceptSetSpecificationExpression.from(second).root().expression().orElseThrow().vertexUUID(),
                "the Set OR is the same vertex");
        for (String name : List.of("Heart procedure", "Lung procedure", "Kidney procedure")) {
            Hierarchy before = operandOver(first, name);
            Hierarchy after = operandOver(second, name);
            assertEquals(before.vertexUUID(), after.vertexUUID(), "the operator over " + name + " is the same vertex");
            assertEquals(before.operand().orElseThrow().vertexUUID(), after.operand().orElseThrow().vertexUUID(),
                    "the reference to " + name + " is the same vertex");
        }
        Hierarchy added = operandOver(second, "Skin procedure");
        assertFalse(identities(first).contains(added.vertexUUID()), "the operand added is a new vertex");
        assertFalse(identities(first).contains(added.operand().orElseThrow().vertexUUID()));
        assertEquals(first.vertexMap().size() + 2, second.vertexMap().size());
    }

    @Test
    void aSpecificationUnderConstructionIsWrittenAndSaysWhatItStillNeeds() {
        ConceptSetSpecificationBuilder builder = new ConceptSetSpecificationBuilder();
        SetOperation and = builder.and(builder.root());
        builder.hierarchy(and, ConceptSetSpecificationSemantic.DESCENDANT_OF);
        builder.attribute(and);
        builder.anyConcept(builder.difference(and));
        builder.add(and, ConceptSetSpecificationSemantic.ATTRIBUTE_COUNT);
        builder.or(and);
        List<String> needed = builder.completeness();
        assertEquals(7, needed.size(), needed.toString());

        long nid = write(PublicIds.newRandom(), namedSet("A set still being defined"), builder.asDiTree());
        DiTreeEntity stored = latestTree(nid);
        assertEquals(List.of(), ConceptSetSpecificationBuilder.wellFormedness(stored));
        assertEquals(needed, new ConceptSetSpecificationBuilder(stored).completeness(),
                "what it needs is read from the stored tree as from the one built");
    }

    @Test
    void aMeaningThatIsNotASpecificationMeaningIsNamedByItsNameNotItsNid() {
        IllegalStateException refusal = assertThrows(IllegalStateException.class,
                () -> ConceptSetSpecificationSemantic.get(KernelConcept.DEFINITION_ROOT.nid()));
        assertNotNull(refusal.getMessage());
        assertFalse(refusal.getMessage().matches(".*-?\\d{6,}.*"), refusal.getMessage());
        assertTrue(refusal.getMessage().contains("Definition root"), refusal.getMessage());
    }
}
