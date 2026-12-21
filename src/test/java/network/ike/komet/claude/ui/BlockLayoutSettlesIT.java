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

import dev.ikm.komet.framework.graphics.LayoutWatchdog;
import dev.ikm.komet.markdown.richtext.BlockPiece;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Control;
import javafx.scene.layout.VBox;
import network.ike.komet.document.LocalConcepts;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every kind of block comes to rest at any width a reader may give it. A block that does not lays
 * itself out on every pulse for as long as it shows, and costs a core with nothing on screen to
 * tell: a narrow window squeezed the health price field of a decision tree until its caret had no
 * room, and its skin then moved its text on every layout.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BlockLayoutSettlesIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");
    private static final double[] WIDTHS = {1200, 900, 700, 500, 350, 220};
    private static final double HEIGHT = 900;
    private static final double BASE = 13;
    /** How often the FX queue is let run, for the layouts a block posts to fit itself to its width. */
    private static final int ROUNDS = 12;

    /** A tree of consequences with a long name, whose header a link back to the tree below lengthens further. */
    private static final String CONSEQUENCES = """
            chance: k:Consequences[Consequences of an approval on uncertain evidence, as far as a rupture reaches] @id=settle-consequences
              event: k:Death[death] @id=settle-death
                p = [0.35,0.35]
                money = [50000,50000] k:Usd[US dollar] @id=settle-usd
                outcome: k:Dead[death] @id=settle-dead
              residual: k:Survival[survival] @id=settle-survival
                money = [200000,200000] k:Usd[US dollar] @id=settle-usd
                outcome: k:Survived[survival] @id=settle-survived
            """;
    private static final String FOLDING = """
            decision: k:Choice[First-of-kind device submission with no predicate, by the route the sponsor prefers] @id=settle-choice
              alternative: k:DoTreat[treat] @id=settle-do-treat
                money = [10000,10000] k:Usd[US dollar] @id=settle-usd
                outcome: k:Safe[safe] @id=settle-safe
              alternative: k:Wait[wait] @id=settle-wait
                chance: k:Ruptures[Rupture?] @id=settle-ruptures
                  event: k:Rupture[rupture] @id=settle-rupture
                    p = [0.1,0.1]
                    outcome: k:Ruptured[rupture] @id=settle-ruptured tree=settle-consequences
                  residual: k:Intact[intact] @id=settle-intact
                    outcome: k:Fine[fine] @id=settle-fine
            """;
    private static final String CALCULATOR = """
            calculator: k:Simple[A one-input calculator] @id=settle-simple source=paper
              output = k:Risk[Risk] @id=settle-risk in k:Pct[% over 10 years] @id=settle-pct domain [0,100] scale=100
              input: k:Age[Age] @id=settle-age in k:Year[year] @id=settle-year domain [40,79] required
              term = k:LnAge[ln age] @id=settle-ln-age from ln of k:Age[] @id=settle-age
              stratum: k:All[everyone] @id=settle-all
                coefficient = [1,1] k:LnAge[] @id=settle-ln-age basis=cited source=paper
                coefficient = [0.9,0.9] k:S0[baseline survival] @id=settle-s0 basis=cited
                coefficient = [5,5] k:Mean[mean] @id=settle-mean basis=cited
              formula = from CoxSurvival of k:S0[] @id=settle-s0 k:Mean[] @id=settle-mean
              band: k:Low[low] @id=settle-low when [0,10)
              band: k:High[high] @id=settle-high when [10,100]
            """;
    private static final String COMPLEX_CONCEPT = """
            concept: k:Perrla[PERRLA panel] @id=settle-perrla
              parent: k:AssessmentPanel[Clinical assessment panel] @id=settle-assessment-panel
              expansion: uniform and k:Presence[presence] @id=settle-presence
                member: k:PupilEquality[Pupil equality assessment] @id=settle-pupil-equality
                member: k:PupilRoundness[Pupil roundness assessment] @id=settle-pupil-roundness
            """;
    /**
     * Either of two, with what to do when one is present: its header has the conjunction, the
     * measurement domain and the three policies, more than a narrow card has room for on a line.
     */
    private static final String COMPLEX_CONCEPT_OF_EITHER = """
            concept: k:PupilFinding[Pupil equality or roundness finding] @id=settle-pupil-finding
              parent: k:AssessmentPanel[Clinical assessment panel] @id=settle-assessment-panel
              expansion: uniform or k:Presence[presence] @id=settle-presence unsafe=refuse
                member: k:PupilEquality[Pupil equality assessment] @id=settle-pupil-equality
                member: k:PupilRoundness[Pupil roundness assessment] @id=settle-pupil-roundness
            """;
    private static final String ANF = """
            topic::   candidate[clinical site inspection] disp=PENDING
            """;
    /** A document's own statement: a share of a group, from a report, within a time. */
    private static final String STATEMENT = """
            topic:: candidate[Removal of the implant] disp=PENDING
            subject_of_information:: candidate[The implant in the jaw joint, in patients] disp=PENDING
            result:: [0.8,0.8] candidate[Population share] disp=PENDING
            method:: candidate[Clinical report] disp=PENDING
            """;

    private ViewCalculator view;
    private Executor sweepsBefore;

    @BeforeAll
    void start() {
        try {
            Class.forName("com.sun.glass.ui.monocle.MonoclePlatformFactory");
            System.setProperty("glass.platform", "Monocle");
            System.setProperty("monocle.platform", "Headless");
            System.setProperty("prism.order", "sw");
            System.setProperty("prism.text", "t2k");
            System.setProperty("java.awt.headless", "true");
        } catch (ClassNotFoundException ignored) {
            // the default toolkit
        }
        try {
            Platform.startup(() -> { });
        } catch (IllegalStateException alreadyRunning) {
            // started by another test
        }
        assertTrue(PB_STARTER_DATA.exists(), "Starter data must be present at " + PB_STARTER_DATA.getAbsolutePath());
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
        new LoadEntitiesFromProtobufFile(PB_STARTER_DATA).compute();
        view = Calculators.View.Default();
        sweepsBefore = TornadoBlockRenderer.sweepExecutor;
        TornadoBlockRenderer.sweepExecutor = Runnable::run;
    }

    @AfterAll
    void stop() {
        TornadoBlockRenderer.sweepExecutor = sweepsBefore;
        PrimitiveData.stop();
    }

    @Test
    void aDecisionTreeComesToRest() throws Exception {
        String body;
        try (InputStream in = BlockLayoutSettlesIT.class.getResourceAsStream("/decision/rda-scan-tree.adoc")) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            body = text.substring(text.indexOf("----\n") + 5, text.lastIndexOf("----"));
        }
        settles("decision tree", () -> List.of(only(new DecisionTreeBlockRenderer(view, BASE, new ProfileBlocks())
                .render("decision-tree health-price=100000", body, null))));
    }

    /** The header that was squeezed: a long name and a link leave the price field no room at any ordinary width. */
    @Test
    void treesThatLinkToEachOtherComeToRest() throws Exception {
        settles("linked trees", () -> {
            DecisionTreeBlockRenderer renderer = new DecisionTreeBlockRenderer(view, BASE, new ProfileBlocks());
            return List.of(only(renderer.render("decision-tree", CONSEQUENCES, null)),
                    only(renderer.render("decision-tree", FOLDING, null)));
        });
    }

    @Test
    void aCalculatorComesToRest() throws Exception {
        settles("calculator", () -> List.of(only(new CalculatorBlockRenderer(view, BASE, new ProfileBlocks())
                .render("calculator", CALCULATOR, null))));
    }

    @Test
    void aComplexConceptComesToRest() throws Exception {
        settles("complex concept", () -> List.of(only(new ComplexConceptBlockRenderer(view, BASE, new ProfileBlocks())
                .render("complex-concept", COMPLEX_CONCEPT, null))));
    }

    @Test
    void aComplexConceptBeingEditedComesToRest() throws Exception {
        settles("complex concept in its editor", () -> List.of(inItsEditor(COMPLEX_CONCEPT)));
    }

    /** The header of an OR expansion wraps onto more lines in a narrow card; it must stop there. */
    @Test
    void aComplexConceptOfEitherMemberBeingEditedComesToRest() throws Exception {
        Node[] narrowest = new Node[1];
        settles("complex concept of either member in its editor",
                () -> List.of(narrowest[0] = inItsEditor(COMPLEX_CONCEPT_OF_EITHER)));
        assertEquals(5, (int) onFx(() -> narrowest[0].lookupAll(".cc-segment").size()),
                "the conjunction's two segments and the policy's three were laid out");
    }

    /** A Complex Concept block with its editor in place of the read-only form. */
    private Node inItsEditor(String text) {
        Node block = only(new ComplexConceptBlockRenderer(view, BASE, new ProfileBlocks())
                .render("complex-concept", text, null));
        if (block.lookup("#complexConceptEdit") instanceof Button edit) {
            edit.fire();
        }
        assertNotNull(block.lookup(".complex-concept-control"), "the editor is in place of the read-only form");
        return block;
    }

    /**
     * Drawing a block asks the store nothing it would have to remember: a concept named only in
     * the block takes a nid when the reader chooses to edit. A close would keep such a nid with no
     * record behind it, and every later session would have to answer for it.
     */
    @Test
    void aComplexConceptMintsNothingUntilItIsEdited() throws Exception {
        String block = """
                concept: k:Panel[Unminted panel] @id=unminted-panel
                  expansion: uniform and k:Scale[unminted scale] @id=unminted-scale
                    member: k:Member[unminted member] @id=unminted-member
                """;
        UUID scale = LocalConcepts.uuid("unminted scale");
        UUID member = LocalConcepts.uuid("unminted member");

        Node drawn = onFx(() -> only(new ComplexConceptBlockRenderer(view, BASE, new ProfileBlocks())
                .render("complex-concept", block, null)));

        assertFalse(PrimitiveData.get().hasUuid(scale), "drawing the block minted its scale");
        assertFalse(PrimitiveData.get().hasUuid(member), "drawing the block minted its member");
        assertNull(onFx(() -> drawn.lookup(".complex-concept-control")), "the tree holds nids, so it stays unbuilt");

        onFx(() -> {
            ((Button) drawn.lookup("#complexConceptEdit")).fire();
            return null;
        });

        assertNotNull(onFx(() -> drawn.lookup(".complex-concept-control")));
        assertNull(onFx(() -> drawn.lookup("#complexConceptEdit")), "the editor is open; there is nothing left to choose");
        assertTrue(PrimitiveData.get().hasUuid(scale));
    }

    @Test
    void anAnfStatementComesToRest() throws Exception {
        settles("ANF statement", () -> List.of(only(new AnfBlockRenderer(view, BASE, new ProfileBlocks())
                .render("anf type=request id=settle-request", ANF, null))));
    }

    /** A document's statement as the surface draws it, after a statement about a group, or after none. */
    private Node statement(String groupBefore) {
        AnfBlockRenderer renderer = new AnfBlockRenderer(view, BASE, new ProfileBlocks());
        renderer.setGroupBefore(groupBefore);
        return only(renderer.render("anf type=performance id=settle-removal", STATEMENT, null));
    }

    private static List<String> said(Node block, String styleClass) {
        return block.lookupAll("." + styleClass).stream().filter(Node::isManaged)
                .map(node -> ((javafx.scene.control.Label) node).getText()).toList();
    }

    /** How far a statement's line stands in from the left edge of its block. */
    private static double standsIn(Node block, String name) {
        return ((javafx.scene.layout.Region) block.lookup("#anf-" + name)).getPadding().getLeft();
    }

    /**
     * A document's statements are about the subject of its record unless one says otherwise: such
     * a statement has no heading. One about another subject stands under that subject, set in.
     */
    @Test
    void aStatementAboutTheSubjectOfItsRecordHasNoHeading() throws Exception {
        String ofRecord = STATEMENT.replace("subject_of_information:: candidate[The implant in the jaw joint, in patients] disp=PENDING",
                "subject_of_information:: k:SubjectOfRecord[Subject of record] @id=410604004");
        assertTrue(ofRecord.contains("@id=410604004"), ofRecord);
        settles("a statement about the subject of its record", () -> List.of(only(new AnfBlockRenderer(view, BASE, new ProfileBlocks())
                .render("anf type=performance id=settle-of-record", ofRecord, null))));
        Node record = onFx(() -> {
            Node block = only(new AnfBlockRenderer(view, BASE, new ProfileBlocks())
                    .render("anf type=performance id=settle-of-record", ofRecord, null));
            new Scene(new VBox(block), 700, 300);
            return block;
        });
        assertEquals(List.of(), onFx(() -> said(record, "anf-statement-group")), "the subject of the record is not a heading");
        assertFalse(onFx(() -> record.lookup(".anf-statement-group-line").isManaged()), "and no room is kept for one");
        assertEquals(List.of("Removal of the implant"), onFx(() -> said(record, "anf-statement-topic")));
        assertEquals(0.0, onFx(() -> standsIn(record, "settle-of-record")), 0.001, "the line is at the margin");
        List<String> every = onFx(() -> record.lookupAll(".label").stream().filter(Node::isVisible)
                .map(node -> ((javafx.scene.control.Label) node).getText()).toList());
        assertTrue(every.stream().noneMatch(text -> text != null && text.contains("Subject of record")), "the line does not name it: " + every);

        // a statement that names no subject of information reads the same
        Node unsaid = onFx(() -> {
            Node block = only(new AnfBlockRenderer(view, BASE, new ProfileBlocks()).render("anf type=performance id=settle-unsaid",
                    STATEMENT.replace("subject_of_information:: candidate[The implant in the jaw joint, in patients] disp=PENDING\n", ""), null));
            new Scene(new VBox(block), 700, 300);
            return block;
        });
        assertEquals(List.of(), onFx(() -> said(unsaid, "anf-statement-group")));
        assertEquals(0.0, onFx(() -> standsIn(unsaid, "settle-unsaid")), 0.001);

        // a statement about another subject stands under it, set in; the next about the same subject is set in with no heading
        Node first = onFx(() -> {
            Node block = statement(null);
            new Scene(new VBox(block), 700, 300);
            return block;
        });
        assertEquals(List.of("The implant in the jaw joint, in patients"), onFx(() -> said(first, "anf-statement-group")));
        double in = onFx(() -> standsIn(first, "settle-removal"));
        assertTrue(in > 8, "set in beneath its heading: " + in);
        Node next = onFx(() -> {
            Node block = statement("The implant in the jaw joint, in patients");
            new Scene(new VBox(block), 700, 300);
            return block;
        });
        assertEquals(List.of(), onFx(() -> said(next, "anf-statement-group")));
        assertEquals(in, onFx(() -> standsIn(next, "settle-removal")), 0.001, "the group reads as one");

        // its unfolded form stands in with it
        onFx(() -> {
            first.lookup("#anf-settle-removal").getOnMouseClicked().handle(null);
            return null;
        });
        Node form = onFx(() -> ((Parent) first).getChildrenUnmodifiable().stream()
                .filter(network.ike.komet.claude.anf.editor.AnfStatementControl.class::isInstance).findFirst().orElseThrow());
        assertEquals(in, onFx(() -> VBox.getMargin(form).getLeft()), 0.001);

        // a host whose own fields say who its statements are about has lines with no heading, at the margin
        Node hosted = onFx(() -> {
            AnfBlockRenderer renderer = new AnfBlockRenderer(view, BASE, new ProfileBlocks());
            renderer.setGrouping(false);
            Node block = only(renderer.render("anf type=performance id=settle-removal", STATEMENT, null));
            new Scene(new VBox(block), 700, 300);
            return block;
        });
        assertEquals(List.of(), onFx(() -> said(hosted, "anf-statement-group")));
        assertEquals(0.0, onFx(() -> standsIn(hosted, "settle-removal")), 0.001);
    }

    @Test
    void aDocumentsStatementIsALineInAReadersWords() throws Exception {
        settles("a document's statement", () -> List.of(statement(null)));
        Node first = onFx(() -> {
            Node block = statement(null);
            new Scene(new VBox(block), 700, 300);
            return block;
        });
        assertEquals(List.of("The implant in the jaw joint, in patients"), onFx(() -> said(first, "anf-statement-group")),
                "the group, above the first statement about it");
        assertEquals(List.of("Removal of the implant"), onFx(() -> said(first, "anf-statement-topic")), "what was observed, in plain words");
        assertEquals(List.of("80%"), onFx(() -> said(first, "anf-statement-result")), "the result in a reader's words");
        assertEquals(List.of("Clinical report"), onFx(() -> said(first, "anf-statement-detail")), "how it was known, beneath");
        List<String> every = onFx(() -> first.lookupAll(".label").stream().map(node -> ((javafx.scene.control.Label) node).getText()).toList());
        assertTrue(every.stream().noneMatch(text -> text != null && (text.contains("[") || text.contains("settle-removal"))),
                "no interval notation and no block name on the line: " + every);
        assertNotNull(onFx(() -> first.lookup("#anf-settle-removal")), "the line is found by the statement's name");
        assertNotNull(onFx(() -> first.lookup("#anf-settle-removal").lookup(".anf-statement-sign")), "the sign at its head says it is a statement");
        assertFalse(onFx(() -> ((javafx.scene.control.Label) first.lookup(".anf-statement-group")).getFont().getStyle()).toLowerCase().contains("italic"),
                "the group is not set apart by italics");
        assertEquals(2, (int) onFx(() -> first.lookupAll(".anf-words-mark").size()), "the group and the topic are words with no concept yet, and say so");
        assertEquals(0, (int) onFx(() -> first.lookupAll(".anf-complex-mark").size()), "one mark for a group's words and a topic's alike");
        Node sign = onFx(() -> first.lookup("#anf-settle-removal").lookup(".anf-statement-sign"));
        assertTrue(onFx(() -> sign.getStyleClass().contains("mark-tile")), "the sign is a tile");
        Node place = onFx(() -> first.lookup("#anf-settle-removal").lookup(".anf-statement-unassigned"));
        assertNotNull(place, "a statement the knowledge base does not have has an empty place where its identicon would stand");
        assertEquals(1, (int) onFx(() -> place.getParent().getChildrenUnmodifiable().indexOf(place)), "after its sign");
        assertNull(onFx(() -> first.lookup("#anf-settle-removal").lookup(".anf-statement-identicon")), "and no identicon");
        assertEquals(network.ike.komet.claude.anf.editor.MarkMeaning.NO_IDENTITY, network.ike.komet.claude.anf.editor.MarkMeaning.of(place));

        Node next = onFx(() -> {
            Node block = statement("The implant in the jaw joint, in patients");
            new Scene(new VBox(block), 700, 300);
            return block;
        });
        assertEquals(List.of(), onFx(() -> said(next, "anf-statement-group")), "a statement about the group of the one before does not name it again");
        Node other = onFx(() -> {
            Node block = statement("Jaw joints with the disc left in place, in patients");
            new Scene(new VBox(block), 700, 300);
            return block;
        });
        assertEquals(1, onFx(() -> said(other, "anf-statement-group")).size(), "a statement about another group names its own");

        // a click on the line unfolds the editable statement, as before
        onFx(() -> {
            first.lookup("#anf-settle-removal").getOnMouseClicked().handle(null);
            return null;
        });
        assertTrue(onFx(() -> ((Parent) first).getChildrenUnmodifiable().stream()
                .anyMatch(network.ike.komet.claude.anf.editor.AnfStatementControl.class::isInstance)), "the statement opens as its editable tree");
    }

    /** Whether a statement's block shows its form, the editable tree, beneath its line. */
    private static boolean unfolded(Node block) throws Exception {
        return onFx(() -> ((Parent) block).getChildrenUnmodifiable().stream()
                .anyMatch(network.ike.komet.claude.anf.editor.AnfStatementControl.class::isInstance));
    }

    /** Clicks a statement's line, as a person does to unfold or fold it. */
    private static void click(Node block) throws Exception {
        onFx(() -> {
            block.lookup("#anf-settle-removal").getOnMouseClicked().handle(null);
            return null;
        });
    }

    @Test
    void aStatementAPersonUnfoldedIsUnfoldedWhenItsBlockIsDrawnAgain() throws Exception {
        // one document: its blocks are drawn again, after an edit, in the context they were first drawn in
        ProfileBlocks document = new ProfileBlocks();
        Callable<Node> draw = () -> {
            Node block = only(new AnfBlockRenderer(view, BASE, document).render("anf type=performance id=settle-removal", STATEMENT, null));
            new Scene(new VBox(block), 700, 300);
            return block;
        };
        Node first = onFx(draw);
        assertFalse(unfolded(first), "a statement is folded until a person unfolds it");
        click(first);
        assertTrue(unfolded(first));

        Node again = onFx(draw);
        assertTrue(unfolded(again), "the block drawn again shows the form the person left open");
        click(again);
        assertFalse(unfolded(onFx(draw)), "and its line alone once the person has folded it");
        assertFalse(unfolded(onFx(() -> statement(null))), "a statement of the same name in another document is as it was");
    }

    @Test
    void aStatementsFormWritesEachEditAgainstTheTextLastWritten() throws Exception {
        List<String[]> written = new ArrayList<>();
        Node block = onFx(() -> {
            AnfBlockRenderer renderer = new AnfBlockRenderer(view, BASE, new ProfileBlocks());
            renderer.setRewriter((info, was, newInfo, now) -> written.add(new String[] {was, now}));
            Node drawn = only(renderer.render("anf type=performance id=settle-removal", STATEMENT, null));
            new Scene(new VBox(drawn), 700, 300);
            return drawn;
        });
        click(block);
        network.ike.komet.claude.anf.editor.AnfStatementControl form = onFx(() -> ((Parent) block).getChildrenUnmodifiable().stream()
                .filter(network.ike.komet.claude.anf.editor.AnfStatementControl.class::isInstance)
                .map(network.ike.komet.claude.anf.editor.AnfStatementControl.class::cast).findFirst().orElseThrow());
        String info = "anf type=performance id=settle-removal";
        java.util.function.Function<String, dev.ikm.tinkar.entity.graph.DiTreeEntity> tree = body -> network.ike.komet.claude.anf.AnfProjection
                .toTree(network.ike.komet.claude.anf.AnfAdoc.parse(AnfBlockRenderer.asAdoc(info, body), id -> java.util.Optional.empty()));

        // the form outlives a save: an edit, and then an edit back to what the block began with, are both written
        onFx(() -> {
            form.setValue(tree.apply(STATEMENT.replace("[0.8,0.8]", "[0.5,0.5]")));
            return null;
        });
        assertEquals(1, written.size(), "an edit in the form is written back");
        assertTrue(written.get(0)[1].contains("[0.5,0.5]"), written.get(0)[1]);
        assertEquals(STATEMENT.replace("[0.8,0.8]", "[0.5,0.5]").strip(), written.get(0)[1].strip(),
                "only what was edited is written otherwise: a candidate named by its label alone is written as it was");
        assertEquals(List.of("The implant in the jaw joint, in patients"), onFx(() -> said(block, "anf-statement-group")));
        onFx(() -> {
            form.setValue(tree.apply(STATEMENT));
            return null;
        });
        assertEquals(2, written.size(), "an edit back to where the block began is an edit of what was last written");
        assertEquals(written.get(0)[1], written.get(1)[0], "it is written against the text the first edit wrote");
        assertTrue(written.get(1)[1].contains("[0.8,0.8]"), written.get(1)[1]);
        assertEquals(List.of("80%"), onFx(() -> said(block, "anf-statement-result")), "and the line reads as the form now does");
    }

    private static Node only(List<BlockPiece> pieces) {
        assertEquals(1, pieces.size(), "a block renders as one piece");
        return pieces.getFirst().node().get();
    }

    private void settles(String name, Callable<List<Node>> blocks) throws Exception {
        for (double width : WIDTHS) {
            Parent root = onFx(() -> {
                VBox host = new VBox(blocks.call().toArray(Node[]::new));
                new Scene(host, width, HEIGHT);
                return host;
            });
            // every round, not only until one is clean: a block fitting itself rebuilds from the queue
            List<String> unsettled = List.of();
            for (int round = 0; round < ROUNDS; round++) {
                unsettled = onFx(() -> LayoutWatchdog.unsettled(root, width, HEIGHT));
            }
            assertEquals(List.of(), unsettled, name + " is still being laid out at width " + width);
            assertEquals(List.of(), onFx(() -> unstyled(root)), name + " was judged at width " + width + " with controls never styled");
        }
    }

    /** Controls with no skin: they have no size, so a scene holding them would come to rest for nothing. */
    private static List<String> unstyled(Node node) {
        List<String> found = new ArrayList<>();
        if (node instanceof Control control && control.getSkin() == null) {
            found.add(control.toString());
        }
        if (node instanceof Parent parent) {
            parent.getChildrenUnmodifiable().forEach(child -> found.addAll(unstyled(child)));
        }
        return found;
    }

    private static <T> T onFx(Callable<T> body) throws Exception {
        CompletableFuture<T> result = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                result.complete(body.call());
            } catch (Throwable t) {
                result.completeExceptionally(t);
            }
        });
        return result.get(2, TimeUnit.MINUTES);
    }
}
