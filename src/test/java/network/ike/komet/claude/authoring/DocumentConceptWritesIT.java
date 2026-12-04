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
package network.ike.komet.claude.authoring;

import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.id.PublicIds;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.edit.EditCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.terms.KernelPattern;
import network.ike.komet.claude.HeadlessFx;
import network.ike.komet.document.DocumentConceptWriter;
import network.ike.komet.document.LocalConcepts;
import network.ike.komet.document.SemanticVersions;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.File;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * One concept a document names, written ahead of its block from the list a partner journal shows: it is
 * written the way a block writes the concepts it names, under the identity its name derives, with its
 * names, not yet published; the document plugin finds the writer as a service; and a concept the
 * knowledge base has is not written again.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DocumentConceptWritesIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");

    private EditCoordinateRecord edit;
    private ViewCalculator view;

    @BeforeAll
    void setup() {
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
    void teardown() {
        PrimitiveData.stop();
    }

    private static PublicId derived(String fqn) {
        return PublicIds.of(LocalConcepts.uuid(fqn));
    }

    /** The texts of a concept's names, in the order they were written. */
    private static List<String> names(PublicId concept) {
        return EntityService.get().semanticsForComponentOfPattern(PrimitiveData.nid(concept), KernelPattern.DESCRIPTION_PATTERN.nid()).toList()
                .stream().map(s -> (String) ((SemanticEntityVersion) s.versions().get(0)).fieldValues().get(1)).toList();
    }

    @Test
    void theDocumentPluginFindsTheWriterAsAService() {
        assertTrue(DocumentConceptWriter.provided().isPresent(), "the plugin that writes concepts provides the writer");
        assertEquals(DocumentConceptWrites.class, DocumentConceptWriter.provided().orElseThrow().getClass());
    }

    @Test
    void aConceptADocumentNamesIsWrittenUnderTheIdentityItsNameDerives() {
        String fqn = "Wear particles from a polymer bearing surface in a joint (document concept test)";
        PublicId concept = derived(fqn);
        assertFalse(SemanticVersions.exists(concept, view), "the knowledge base lacks it first");

        String sentence = new DocumentConceptWrites().write(concept, fqn, List.of("Polymer wear particles (document concept test)"),
                view, edit, edit.getDefaultModuleNid());

        assertTrue(sentence.contains(fqn), sentence);
        assertTrue(SemanticVersions.exists(concept, view), "the view sees it, not yet published");
        assertTrue(PublicId.equals(concept, LocalConcepts.identity(fqn, view)), "and its name names it");
        List<String> names = names(concept);
        assertEquals(fqn, names.getFirst(), "its fully qualified name first");
        assertTrue(names.contains("Polymer wear particles (document concept test)"), "the other label the document gives it is a name too: " + names);
        assertEquals(3, names.size(), "a fully qualified name, and a regular name for it and for the other label: " + names);
        long stamp = view.latest(PrimitiveData.nid(concept)).get().stamp().time();
        assertEquals(Long.MAX_VALUE, stamp, "uncommitted: the person publishes it or discards it");
    }

    @Test
    void aStatementIsGivenTheComplexConceptItsSentenceNames() {
        String sentence = "83 to 95 of every 100 patients did well after the disc was removed (document concept test)";
        PublicId concept = derived(sentence);
        assertFalse(SemanticVersions.exists(concept, view), "the knowledge base lacks it first");

        String said = new DocumentConceptWrites().writeComplex(concept, sentence, List.of(), view, edit);

        assertTrue(said.contains("complex concept") && said.contains("no specification"), said);
        assertTrue(SemanticVersions.exists(concept, view), "the view sees it, not yet published");
        assertEquals(sentence, names(concept).getFirst(), "the sentence is its fully qualified name");
        var latest = view.latest(PrimitiveData.nid(concept)).get();
        assertEquals(network.ike.foundation.ike.bindings.IkeConcept.COMPLEX_CONCEPTS_MODULE.nid(), latest.stamp().moduleNid(),
                "written where complex concepts are written");
        assertEquals(Long.MAX_VALUE, latest.stamp().time(), "uncommitted: the person publishes it or discards it");
    }

    @Test
    void aConceptTheKnowledgeBaseHasIsNotWrittenAgain() {
        String fqn = "Bearing surface under the load of the jaw (document concept test)";
        PublicId concept = derived(fqn);
        DocumentConceptWrites writer = new DocumentConceptWrites();
        writer.write(concept, fqn, List.of(), view, edit, edit.getDefaultModuleNid());
        int names = names(concept).size();

        IllegalStateException refused = assertThrows(IllegalStateException.class,
                () -> writer.write(concept, fqn, List.of(), view, edit, edit.getDefaultModuleNid()));

        assertTrue(refused.getMessage().contains("already has"), refused.getMessage());
        assertEquals(names, names(concept).size(), "nothing more was written");
    }
}
