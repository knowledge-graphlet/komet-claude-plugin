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

import network.ike.komet.claude.decision.DecisionTreeText;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The decision blocks as structured kinds of a stored document: an attribute line read as an info string. */
class DocumentBlockKindsTest {

    @Test
    void anAttributeLineReadsAsTheInfoStringTheRenderersRead() {
        String info = DocumentBlockKinds.info("[decision-tree, cohort=100, title=\"Inspect the site, or not?\"]");
        assertEquals("decision-tree cohort=100 title=\"Inspect the site, or not?\"", info, "a quoted comma stays in its value");
        assertTrue(DecisionTreeText.isTagged(info));
        assertEquals(Optional.of(100.0), DecisionTreeText.cohort(info));
        assertEquals("anf type=request id=req-inspection", DocumentBlockKinds.info("[anf,type=request,id=req-inspection]"));
        assertEquals("complex-concept", DocumentBlockKinds.info("[complex-concept]"));
        assertEquals("", DocumentBlockKinds.info(null));
    }

    @Test
    void anInfoStringReadsBackAsTheAttributeLineItCameFrom() {
        String line = "[decision-tree, health-price=50000, cohort=100, title=\"Inspect the site, or not?\"]";
        assertEquals(line, DocumentBlockKinds.attributeLine(DocumentBlockKinds.info(line)));
        assertEquals("[anf, type=request, id=req-inspection]",
                DocumentBlockKinds.attributeLine(DocumentBlockKinds.info("[anf,type=request,id=req-inspection]")),
                "spacing is the one thing not kept");
    }

    @Test
    void eachKindIsNamedByItsRenderersTag() {
        assertEquals(List.of("decision-tree", "complex-concept", "anf", "calculator", "calculate", "koncept-tree", "koncept-definition"),
                List.of(new DocumentBlockKinds.DecisionTree().style(), new DocumentBlockKinds.ComplexConcept().style(),
                        new DocumentBlockKinds.Anf().style(), new DocumentBlockKinds.Calculator().style(),
                        new DocumentBlockKinds.Calculation().style(), new DocumentBlockKinds.KonceptTree().style(),
                        new DocumentBlockKinds.KonceptDefinition().style()));
        assertEquals("Koncept tree", new DocumentBlockKinds.KonceptTree().menuName());
        assertEquals("ANF statement", new DocumentBlockKinds.Anf().menuName(), "a name already capitalized stays as it is");
    }

    /** The questionnaire is a provided kind: its skeleton is a form that reads clean, and it prints as questions beside answers. */
    @Test
    void theQuestionnaireIsAProvidedKindWhoseSkeletonIsAFormThatReadsClean() {
        DocumentBlockKinds.Questionnaire kind = new DocumentBlockKinds.Questionnaire();
        assertEquals("questionnaire", kind.style());
        assertEquals("Questionnaire", kind.menuName());
        assertTrue(kind.showsOwnEdits(), "the form shows each answer itself, so the surface keeps it across a save");
        assertTrue(network.ike.komet.document.StructuredBlocks.kinds().stream().anyMatch(each -> each.style().equals("questionnaire")),
                "the module provides it");
        network.ike.komet.document.StructuredBlockKind.Context context = new network.ike.komet.document.StructuredBlockKind.Context(null);
        network.ike.komet.document.StructuredBlockKind.Source skeleton =
                network.ike.komet.document.StructuredBlockKind.Source.of(kind.skeleton(context).orElseThrow().text());
        network.ike.komet.claude.questionnaire.QuestionnaireText.Form form =
                network.ike.komet.claude.questionnaire.QuestionnaireText.parse(skeleton.content());
        assertEquals(List.of(), form.problems());
        assertEquals(List.of(), network.ike.komet.claude.questionnaire.QuestionnaireText.statementProblems(form));
        assertEquals(List.of("first"), form.entries().stream().map(network.ike.komet.claude.questionnaire.QuestionnaireText.Entry::id).toList());

        network.ike.komet.document.StructuredBlockKind.Source answered = network.ike.komet.document.StructuredBlockKind.Source.of(
                skeleton.withContent(network.ike.komet.claude.questionnaire.QuestionnaireText.withAnswer(skeleton.content(),
                        form.entries().getFirst(), java.util.Optional.of("Yes"))));
        assertEquals(1, kind.figures(answered, context).size(), "a form prints as one figure, its questions beside their answers");
        assertTrue(kind.named(skeleton).isEmpty(), "the skeleton names no concept yet");
        assertEquals(List.of("Bleeding"), kind.named(network.ike.komet.document.StructuredBlockKind.Source.of(skeleton.withContent(
                "form: \"One\"\n  entry: \"Bleeding\" id=bleeding\n    topic = k:Bleeding[Bleeding] @id=131148009\n"
                        + "    unit = candidate[a unit] disp=PENDING\n"))).stream()
                .map(network.ike.komet.document.StructuredBlockKind.Named::label).toList());
    }

    /** A fence under another tag is no kind's to draw, so an ordinary listing stays a listing wherever Markdown is shown. */
    @Test
    void aListingOfJavaIsLeftAloneByEveryKind() {
        network.ike.komet.document.StructuredBlockKind.Context context = new network.ike.komet.document.StructuredBlockKind.Context(null);
        String java = "package authored.rules;\n\npublic class OfferActivation {\n}\n";
        for (network.ike.komet.document.StructuredBlockKind kind : network.ike.komet.document.StructuredBlocks.kinds()) {
            kind.fenceRenderer(context).ifPresent(renderer ->
                    assertEquals(List.of(), renderer.render("java", java, null), kind.style() + " draws a listing of Java"));
        }
    }

    /** The mock blocks of the proposed Device Extension: Insert never offers them. */
    private static final java.util.Set<String> MOCKS = java.util.Set.of("device-record", "findings", "findings-lookup");

    /**
     * Every kind the module provides offers Insert a skeleton, but the mocks, and the skeleton is one
     * block of the kind's style (dev-document-edit-menu).
     */
    @Test
    void everyProvidedKindOffersASkeletonThatParsesAsOneBlockOfItsStyle() {
        List<network.ike.komet.document.StructuredBlockKind> kinds = network.ike.komet.document.StructuredBlocks.kinds();
        assertTrue(kinds.size() >= 15, "the provided kinds: " + kinds.stream().map(network.ike.komet.document.StructuredBlockKind::style).toList());
        network.ike.komet.document.StructuredBlockKind.Context context = new network.ike.komet.document.StructuredBlockKind.Context(null);
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (network.ike.komet.document.StructuredBlockKind kind : kinds) {
            if (MOCKS.contains(kind.style())) {
                continue;
            }
            network.ike.komet.document.DocumentInserts.Insertion insertion = network.ike.komet.document.DocumentInserts.of(kind, context)
                    .orElseThrow(() -> new AssertionError(kind.style() + " offers Insert no skeleton"));
            assertTrue(ids.add(insertion.id()), "ids are distinct: " + insertion.id());
            List<String> lines = new java.util.ArrayList<>(List.of("= Title", "", "Lead.", ""));
            lines.addAll(insertion.text().lines().toList());
            design.knowledge.stamp.adoc.dialect.Document parsed = design.knowledge.stamp.adoc.dialect.IkeDialectParser.parse(lines);
            List<design.knowledge.stamp.adoc.dialect.Block> added = parsed.blocks().stream().filter(b -> b.firstLine() == 5).toList();
            assertEquals(1, added.size(), kind.style() + ": the skeleton forms one block starting at its attribute line");
            assertEquals(insertion.kind(), added.getFirst().kind(), kind.style() + ": the entry names the kind the text forms");
            assertTrue(added.getFirst().parameters().startsWith("[" + kind.style()), kind.style() + ": " + added.getFirst().parameters());
            assertEquals(lines.size(), added.getFirst().lastLine(), kind.style() + ": the block runs to the skeleton's last line");
        }
    }

    /**
     * The Device Extension's mock blocks are not on the Insert menu, yet each is still a kind the
     * module provides and draws, so a document that has one shows it as before.
     */
    @Test
    void theDeviceExtensionMocksAreDrawnButNotOfferedOnInsert() {
        network.ike.komet.document.StructuredBlockKind.Context context = new network.ike.komet.document.StructuredBlockKind.Context(null);
        java.util.Map<String, network.ike.komet.document.StructuredBlockKind> provided = new java.util.HashMap<>();
        for (network.ike.komet.document.StructuredBlockKind kind : network.ike.komet.document.StructuredBlocks.kinds()) {
            provided.put(kind.style(), kind);
        }
        for (String style : MOCKS) {
            network.ike.komet.document.StructuredBlockKind kind = provided.get(style);
            assertTrue(kind != null, style + " is still provided, so documents that have one show it");
            assertTrue(network.ike.komet.document.DocumentInserts.of(kind, context).isEmpty(), style + " is not on the Insert menu");
            assertTrue(kind.fenceRenderer(context).isPresent(), style + " is still drawn");
        }
    }

    /** A rendering names the model the document has, and draws at once; with no model it is a tree of its own, opened for editing. */
    @Test
    void aTreeOrTornadoNamesTheDocumentsModelWhenItHasOne() {
        network.ike.komet.document.StructuredBlockKind.Context none = new network.ike.komet.document.StructuredBlockKind.Context(null);
        network.ike.komet.document.StructuredBlockKind.Skeleton tree = new DocumentBlockKinds.DecisionTree().skeleton(none).orElseThrow();
        assertTrue(tree.opensForEditing());
        assertTrue(tree.text().contains("decision: k:Choice"));
        network.ike.komet.document.StructuredBlockKind.Skeleton tornado = new DocumentBlockKinds.Tornado().skeleton(none).orElseThrow();
        assertTrue(tornado.opensForEditing(), "with no model to name, the person has to name one");
        assertTrue(tornado.text().startsWith("[tornado, model=model-id]"));
    }
}
