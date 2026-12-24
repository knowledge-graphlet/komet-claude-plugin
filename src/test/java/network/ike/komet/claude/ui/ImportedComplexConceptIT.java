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
package network.ike.komet.claude.ui;

import dev.ikm.komet.terms.KometConcept;
import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.edit.EditCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.SemanticEntity;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.terms.ConceptFacade;
import network.ike.komet.claude.HeadlessFx;
import network.ike.komet.claude.complexconcept.ComplexConceptWrites;
import network.ike.komet.document.GitDocumentMaterializer;
import network.ike.komet.document.GitDocumentMaterializer.StoredBlock;
import network.ike.komet.document.GitDocumentMaterializer.StoredDocument;
import network.ike.komet.document.StructuredBlockKind;
import network.ike.komet.document.StructuredBlocks;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What an import of a document writes for its blocks, against the starter set in a store of its
 * own: the complex concept a block states is written as <em>Propose</em> writes it, unpublished,
 * once; a later text of the block is a version of its specification when the block stated what
 * the knowledge base has; and the other kinds of block are imported as their text alone
 * (decision 8 of {@code plan-2026-12-23-documents-as-an-artifact}, settled by KEC on 2026-12-23).
 * The import asks each block's kind through {@link StructuredBlockKind#writeOnImport}, as this
 * test does. The members and the scale are concepts of the starter set that stand in for clinical
 * ones, which the starter set does not have.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ImportedComplexConceptIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");

    @TempDir
    Path root;

    private EditCoordinateRecord edit;
    private ViewCalculator view;

    @BeforeAll
    void startStore() {
        assertTrue(PB_STARTER_DATA.exists(), "Starter data must be present at " + PB_STARTER_DATA.getAbsolutePath());
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
        try {
            HeadlessFx.select();
            javafx.application.Platform.startup(() -> { });
        } catch (IllegalStateException alreadyStarted) {
            // the toolkit outlives a test class
        }
        new LoadEntitiesFromProtobufFile(PB_STARTER_DATA).compute();
        edit = Coordinates.Edit.Default();
        view = Calculators.View.Default();
    }

    @AfterAll
    void stopStore() {
        PrimitiveData.stop();
    }

    /** A concept's identifier as a block writes it: every UUID of its public id. */
    private static String id(ConceptFacade concept) {
        return concept.publicId().asUuidList().stream().map(UUID::toString).collect(Collectors.joining(","));
    }

    /** A complex concept of either of two members, or of any of three, as its block's content. */
    private static String specification(String name, String symbol, boolean third) {
        return "concept: k:Symptoms[" + name + "] @id=" + symbol + "\n"
                + "  parent: k:Parent[parent] @id=" + id(KometConcept.STATEMENT_COMPOSES) + "\n"
                + "  expansion: uniform or k:Scale[scale] @id=" + id(KometConcept.ANF_MEASURE_RESOLUTION) + " unsafe=refuse\n"
                + "    member: k:One[first] @id=" + id(KometConcept.STATEMENT_SUPPORTS) + "\n"
                + "    member: k:Two[second] @id=" + id(KometConcept.STATEMENT_AMENDS) + "\n"
                + (third ? "    member: k:Three[third] @id=" + id(KometConcept.STATEMENT_REPLICATES) + "\n" : "");
    }

    /** A document whose one block of a style has a content. */
    private static String document(String title, String style, String content) {
        return "= " + title + "\n:document-id: " + UUID.randomUUID() + "\n\nA paragraph before the block.\n\n"
                + "[" + style + "]\n----\n" + content + "----\n";
    }

    @Test
    void anImportWritesTheComplexConceptOfABlockUnpublishedAndOnlyOnce() throws Exception {
        String name = "Either symptom of the import trial";
        PublicId anchor = materialize(repository("once"), "form.adoc",
                document("A form with a complex concept", "complex-concept", specification(name, "import-symptoms", false)));
        StoredDocument document = GitDocumentMaterializer.load(anchor, true).orElseThrow();
        StoredBlock block = block(document, "complex-concept");
        StructuredBlockKind kind = StructuredBlocks.kindOf(block).orElseThrow();
        assertEquals(DocumentBlockKinds.ComplexConcept.class, kind.getClass());
        StructuredBlockKind.Source source = StructuredBlocks.source(document, block);

        StructuredBlockKind.Stated first = kind.writeOnImport(source, block.nid(), Optional.empty(), view, edit).orElseThrow();
        assertTrue(first.stands(), first.message());
        assertTrue(first.wrote(), "this import wrote it");
        assertTrue(first.message().startsWith("Proposed the complex concept " + name + ", "), first.message());
        assertTrue(first.message().endsWith("; uncommitted, commit to keep it."), first.message());

        // it is in the knowledge base as Propose leaves it: one version of its specification, unpublished
        PublicId concept = ComplexConceptWrites.write(source.content(), view, edit, StructuredBlocks.context(block.nid(), Optional.empty()))
                .concept().orElseThrow();
        SemanticEntity<SemanticEntityVersion> specification = specificationOf(concept);
        assertEquals(1, specification.versions().size());
        assertTrue(specification.versions().getFirst().uncommitted(), "unpublished, for Unpublished changes to list");

        // a second import of the same text writes nothing, and says the knowledge base has it
        StructuredBlockKind.Stated second = kind.writeOnImport(source, block.nid(), Optional.empty(), view, edit).orElseThrow();
        assertTrue(second.stands(), second.message());
        assertFalse(second.wrote(), "nothing was written the second time");
        assertEquals("The complex concept " + name + " is already in the knowledge base as this block states it; nothing was written.",
                second.message());
        assertEquals(1, specificationOf(concept).versions().size());
    }

    @Test
    void aLaterTextOfTheBlockIsWrittenWhenTheBlockStatedWhatTheKnowledgeBaseHas() throws Exception {
        String name = "Any symptom of the later release";
        String earlier = specification(name, "later-symptoms", false);
        String later = specification(name, "later-symptoms", true);
        PublicId anchor = materialize(repository("later"), "form.adoc", document("A form whose complex concept changes", "complex-concept", later));
        StoredDocument document = GitDocumentMaterializer.load(anchor, true).orElseThrow();
        StoredBlock block = block(document, "complex-concept");
        StructuredBlockKind kind = StructuredBlocks.kindOf(block).orElseThrow();
        String earlierBlock = "[complex-concept]\n----\n" + earlier + "----";

        // the knowledge base has the earlier specification, as the first import of the document wrote it
        StructuredBlockKind.Stated first = kind.writeOnImport(StructuredBlockKind.Source.of(earlierBlock), block.nid(), Optional.empty(), view, edit)
                .orElseThrow();
        assertTrue(first.wrote(), first.message());

        // a document that never stated the earlier one is not taken to revise it: the two may be different concepts of one name
        StructuredBlockKind.Source source = StructuredBlocks.source(document, block);
        StructuredBlockKind.Stated unrelated = kind.writeOnImport(source, block.nid(), Optional.empty(), view, edit).orElseThrow();
        assertFalse(unrelated.stands());
        assertFalse(unrelated.wrote());
        assertTrue(unrelated.message().startsWith("The complex concept was not written: “" + name + "” already has a different specification"),
                unrelated.message());

        // the second import of the document gives the text its block had, and the later text is written
        StructuredBlockKind.Stated revised = kind.writeOnImport(source, block.nid(), Optional.of(earlierBlock), view, edit).orElseThrow();
        assertTrue(revised.stands(), revised.message());
        assertTrue(revised.wrote(), revised.message());
        assertEquals("Rewrote the specification of " + name + " in its uncommitted version; uncommitted, commit to keep it.", revised.message());
    }

    @Test
    void theOtherKindsOfBlockAreImportedAsTheirTextAlone() throws Exception {
        String scale = "k:Scale[scale] @id=" + id(KometConcept.ANF_MEASURE_RESOLUTION);
        String form = "form: \"A form\"\n"
                + "  entry: \"First\" id=first\n"
                + "    topic = k:First[first] @id=" + id(KometConcept.STATEMENT_SUPPORTS) + "\n"
                + "    choice: \"Yes\"\n"
                + "      result = [1,1] " + scale + "\n"
                + "    answer = Yes\n";
        PublicId anchor = materialize(repository("others"), "answered.adoc", document("An answered questionnaire", "questionnaire,id=trial", form));
        StoredDocument document = GitDocumentMaterializer.load(anchor, true).orElseThrow();
        StoredBlock block = block(document, "questionnaire");
        StructuredBlockKind kind = StructuredBlocks.kindOf(block).orElseThrow();

        assertEquals(Optional.empty(), kind.writeOnImport(StructuredBlocks.source(document, block), block.nid(), Optional.empty(), view, edit),
                "an import writes no statement for an answer: the person saves the block in Komet for that");
        assertEquals(0, EntityService.get().semanticsForComponentOfPattern(block.nid(),
                dev.ikm.komet.terms.KometPattern.ANF_STATEMENT_PATTERN.nid()).count());
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private static StoredBlock block(StoredDocument document, String style) {
        return document.blocks().values().stream()
                .filter(each -> StructuredBlocks.kindOf(each).filter(kind -> style.equals(kind.style())).isPresent())
                .findFirst().orElseThrow();
    }

    private SemanticEntity<SemanticEntityVersion> specificationOf(PublicId concept) {
        long nid = ComplexConceptWrites.specificationOf(concept, view).orElseThrow();
        return EntityService.get().semanticsForComponentOfPattern(EntityService.get().nidForPublicId(concept),
                dev.ikm.komet.terms.KometPattern.COMPLEX_CONCEPT_PATTERN.nid()).filter(semantic -> semantic.nid() == nid).findFirst().orElseThrow();
    }

    private PublicId materialize(Path dir, String name, String text) throws Exception {
        Files.writeString(dir.resolve(name), text);
        git(dir, "add", name);
        git(dir, "commit", "-q", "--no-gpg-sign", "--date=2026-03-01T12:00:00", "-m", "Add " + name);
        return GitDocumentMaterializer.materialize(dir, dir.resolve(name)).anchor();
    }

    private Path repository(String name) throws Exception {
        Path dir = Files.createDirectories(root.resolve(name));
        git(dir, "init", "-q", "-b", "main");
        git(dir, "config", "user.name", "author");
        git(dir, "config", "user.email", "author@example.test");
        git(dir, "config", "commit.gpgsign", "false");
        return dir;
    }

    private static void git(Path dir, String... args) throws Exception {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(args));
        Process process = new ProcessBuilder(command).directory(dir.toFile()).redirectErrorStream(true).start();
        String out = new String(process.getInputStream().readAllBytes());
        if (process.waitFor() != 0) {
            throw new IllegalStateException("git " + String.join(" ", args) + " failed: " + out);
        }
    }
}
