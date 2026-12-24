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
package network.ike.komet.claude.questionnaire.exchange;

import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.id.PublicIds;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.service.ServiceKeys;
import dev.ikm.tinkar.common.service.ServiceProperties;
import dev.ikm.tinkar.common.util.uuid.UuidUtil;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.entity.transaction.StampedWriter;
import dev.ikm.tinkar.terms.EntityProxy;
import dev.ikm.tinkar.terms.KernelConcept;
import dev.ikm.tinkar.terms.KernelPattern;
import dev.ikm.tinkar.terms.State;
import javafx.application.Platform;
import network.ike.komet.claude.HeadlessFx;
import network.ike.komet.document.KeptHereDocuments;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The codes of a record against a knowledge base in a folder of the test: the starter set, and a
 * few concepts of this test with identifiers. A code is found by its value and its source, and
 * an import from a file writes the names it found, keeps them, and exports the record as it was
 * received.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class KnowledgeBaseCodesIT {

    private static final File STARTER_SET = new File("target/data/ike-starter-set-reasoned-pb.zip");

    /** A value of the record de-OuzUhJWlcv whose name the repository hides, by its LOINC answer code. */
    private static final String HIDDEN_ANSWER = "LA33-6";

    private Path records;

    @BeforeAll
    void startStore(@TempDir Path folder) throws Exception {
        assertTrue(STARTER_SET.exists(), "The starter set must be at " + STARTER_SET.getAbsolutePath());
        try {
            HeadlessFx.select();
            Platform.startup(() -> { });
        } catch (IllegalStateException alreadyStarted) {
            // the store's own tasks need the toolkit, and one that runs already serves
        }
        ServiceProperties.set(ServiceKeys.DATA_STORE_ROOT, Files.createDirectory(folder.resolve("store")).toFile());
        PrimitiveData.selectControllerByName("Open 64-bit SpinedArrayStore");
        PrimitiveData.start();
        assertTrue(new LoadEntitiesFromProtobufFile(STARTER_SET).compute().getTotalCount() > 0);
        records = Path.of(CdeImport.class.getResource("records/SOURCES.tsv").toURI()).getParent();

        try (StampedWriter writer = StampedWriter.open("Codes of a test", State.ACTIVE, KernelConcept.USER,
                KernelConcept.SOLOR_MODULE, KernelConcept.DEVELOPMENT_PATH)) {
            PublicId loinc = concept(writer, "LOINC Code");
            PublicId nci = concept(writer, "NCI Thesaurus Code");
            PublicId other = concept(writer, "Another terminology code");
            identified(writer, concept(writer, "Yes, of this knowledge base"), loinc, HIDDEN_ANSWER);
            identified(writer, concept(writer, "An answer of a longer code"), loinc, "LA33-60");
            identified(writer, concept(writer, "A concept of the NCI Thesaurus"), nci, "C99999901");
            identified(writer, concept(writer, "The same code in another terminology"), other, "C99999902");
            identified(writer, concept(writer, "A concept since retired"), nci, "C99999905");
            identified(writer, concept(writer, "One of two with a code"), nci, "C99999903");
            identified(writer, concept(writer, "The other of two with a code"), nci, "C99999903");
            PublicId snomed = PublicIds.of(UuidUtil.fromSNOMED("840539006"));
            writer.concept(snomed);
            writer.fullyQualifiedName(snomed, "A concept of SNOMED CT");
            writer.commit();
        }
        try (StampedWriter writer = StampedWriter.open("A code withdrawn", State.INACTIVE, KernelConcept.USER,
                KernelConcept.SOLOR_MODULE, KernelConcept.DEVELOPMENT_PATH)) {
            identified(writer, id("A concept of the NCI Thesaurus"), id("NCI Thesaurus Code"), "C99999904");
            writer.concept(id("A concept since retired"));
            writer.commit();
        }
    }

    @AfterAll
    void stopStore() {
        PrimitiveData.stop();
    }

    private static PublicId id(String name) {
        return PublicIds.of(UUID.nameUUIDFromBytes(("KnowledgeBaseCodesIT " + name).getBytes(StandardCharsets.UTF_8)));
    }

    private static PublicId concept(StampedWriter writer, String name) {
        PublicId id = id(name);
        writer.concept(id);
        writer.fullyQualifiedName(id, name);
        return id;
    }

    private static void identified(StampedWriter writer, PublicId concept, PublicId source, String code) {
        writer.semantic(id(code + " of " + concept.idString()), KernelPattern.IDENTIFIER_PATTERN.publicId(), concept,
                EntityProxy.Concept.make(source), code);
    }

    private static List<String> named(String system, String code) {
        return new KnowledgeBaseCodes(Calculators.View.Default()).of(system, code).stream()
                .map(concept -> concept.name() + (concept.active() ? "" : ", not active")).sorted().toList();
    }

    @Test
    void aCodeIsFoundByItsValueAndItsTerminology() {
        assertEquals(List.of("Yes, of this knowledge base"), named("LOINC", HIDDEN_ANSWER));
        assertEquals(List.of("An answer of a longer code"), named("LOINC", "LA33-60"));
        for (String nci : List.of("NCI Thesaurus", "NCI", "NCIt")) {
            assertEquals(List.of("A concept of the NCI Thesaurus"), named(nci, "C99999901"), nci);
        }
        assertEquals(List.of("A concept of SNOMED CT"), named("SNOMEDCT US", "840539006"), "by the UUID that a SNOMED CT identifier gives");
        assertEquals(List.of(id("Yes, of this knowledge base").asUuidArray()[0]),
                new KnowledgeBaseCodes(Calculators.View.Default()).of("LOINC", HIDDEN_ANSWER).stream().map(CodeConcepts.Concept::id).toList());
        assertEquals(List.of("One of two with a code", "The other of two with a code"), named("NCI Thesaurus", "C99999903"), "each concept that has the code");
        assertEquals(List.of("A concept since retired, not active"), named("NCI Thesaurus", "C99999905"));
    }

    @Test
    void aCodeThatTheKnowledgeBaseLacksFindsNone() {
        assertEquals(List.of(), named("LOINC", "LA33-7"), "no concept has it");
        assertEquals(List.of(), named("LOINC", "LA33"), "a part of a code is not the code");
        assertEquals(List.of(), named("LOINC", "la33-6"), "a code is compared letter for letter");
        assertEquals(List.of(), named("UMLS", HIDDEN_ANSWER), "the code of one terminology is not a code of another");
        assertEquals(List.of(), named("NCI Thesaurus", "C99999902"), "only another terminology has the code");
        assertEquals(List.of(), named("NCI Thesaurus", "C99999904"), "the identifier is not active");
        assertEquals(List.of(), named("NCI Thesaurus", "C99999901:C99999903"), "a code of several parts is not looked up part by part");
        assertEquals(List.of(), named("NCI Thesaurus", "or"));
        assertEquals(List.of(), named("NCI Thesaurus", "::"));
        assertEquals(List.of(), named("NCI Thesaurus", "\"C99999901\" OR *"), "search syntax in a code is no search");
        assertEquals(List.of(), named("SNOMED CT", "999999990989121104"), "an identifier that the knowledge base does not have");
        assertFalse(PrimitiveData.get().hasPublicId(PublicIds.of(UuidUtil.fromSNOMED("999999990989121104"))), "and asking for it gives it no place");
    }

    @Test
    void anImportWritesTheNameItFoundAndAnExportGivesTheRecordAsReceived() throws Exception {
        Path file = records.resolve("de-OuzUhJWlcv.xml");
        CdeExchange.Brought brought = CdeExchange.bring(new CdeExchange.RecordFile(file), Coordinates.Edit.Default());
        String document = String.join("\n", KeptHereDocuments.lines(brought.document()).orElseThrow());
        String block = DocumentBlocks.blocks(document).getFirst().text();
        assertTrue(block.contains("choice: \"Yes, of this knowledge base\" code="), block);
        assertTrue(block.contains("choice: \"LA32-8\" code="), "a hidden name that the knowledge base lacks stays the permissible value:\n" + block);

        String received = String.join("\n", KeptHereDocuments.lines(brought.received()).orElseThrow());
        List<String> rows = ReceivedRecords.report(received).orElseThrow();
        assertTrue(rows.stream().anyMatch(row -> row.startsWith("de-OuzUhJWlcv\tconcept\tLOINC:LA33-6\t1\t\"Yes, of this knowledge base\" ")), String.join("\n", rows));
        assertTrue(rows.stream().anyMatch(row -> row.startsWith("de-OuzUhJWlcv\tno-concept\tLOINC:LA32-8\t1")), String.join("\n", rows));
        assertTrue(brought.list().orElseThrow().contains("- Codes: 9 of the record's 10 codes have no concept in this knowledge base (LOINC 2, NCIt 7)."),
                brought.list().orElseThrow());

        CdeExport.Exported exported = CdeExport.of(document, KeptHereDocuments.identity(brought.document()), received);
        assertFalse(exported.kept());
        assertEquals(Files.readString(file), exported.xml(), "written with no edit, the record as received");
    }
}
