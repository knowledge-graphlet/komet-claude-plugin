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

import dev.ikm.komet.markdown.richtext.BlockPiece;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.VBox;
import network.ike.komet.claude.HeadlessFx;
import network.ike.komet.claude.questionnaire.QuestionnaireText;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The questionnaire block's form, with its real controls on the FX thread and no knowledge base:
 * what it draws for each kind of entry, and what an answer writes back to the block's text. The
 * statement lines beneath the answers, which name concepts, are checked in a running Komet.
 */
class QuestionnaireBlockRendererTest {

    private static final String INFO = "questionnaire id=complications";

    private static final String FORM = """
            form: "Complications" source=nih-cde:ENNdnKTGt
              element: nih-cde:OuzUhJWlcv "COVID-19 Complication Occurrence Indicator"
                definition = "An indication of whether the patient experienced the complication."
                steward = "Project 5"
              answers: occurrence element=nih-cde:OuzUhJWlcv
                choice: "Yes" code=LOINC:LA33-6
                  result = [1,1] k:Presence[presence] @id=705057003
                choice: "No" code=LOINC:LA32-8
                  result = [0,0] k:Presence[presence] @id=705057003
                choice: "N/A or not reported"
              group: "Did the patient have any of these?" element=nih-cde:F7tUoFbu6W
                entry: "Bleeding" id=bleeding answers=occurrence
                  topic = k:Bleeding[Bleeding] @id=131148009
                  answer = Yes
                entry: "Shock" id=shock answers=occurrence
                  topic = k:Shock[Shock] @id=27942005
              entry: "How was the case classified?" id=classification element=nih-cde:QnDNUPpXA7
                topic = k:Covid19[COVID-19] @id=840539006
                choice: "Confirmed case, by a laboratory" code=NCIt:C178498
                  result = [1,1] k:Presence[presence] @id=705057003
                choice: "Probable case, by clinical criteria and an epidemiologic link" code=NCIt:C178499
                choice: "Not a case" code=NCIt:C178500
                  result = [0,0] k:Presence[presence] @id=705057003
              entry: "Body weight" id=weight
                topic = k:BodyWeight[Body weight] @id=27113001
                unit = k:Kilogram[kg] @id=258683005
            """;

    @BeforeAll
    static void startFx() throws Exception {
        HeadlessFx.select();
        CountDownLatch started = new CountDownLatch(1);
        try {
            Platform.startup(started::countDown);
        } catch (IllegalStateException alreadyStarted) {
            started.countDown();
        }
        assertTrue(started.await(30, TimeUnit.SECONDS), "the FX toolkit started");
    }

    private static <T> T onFx(Supplier<T> work) throws Exception {
        CompletableFuture<T> done = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                done.complete(work.get());
            } catch (Throwable t) {
                done.completeExceptionally(t);
            }
        });
        return done.get(30, TimeUnit.SECONDS);
    }

    /** The block drawn in a scene, every rewrite it asks for recorded. */
    private static Node drawn(String body, List<String> rewrites) {
        QuestionnaireBlockRenderer renderer = new QuestionnaireBlockRenderer(null, null, 13, new ProfileBlocks());
        if (rewrites != null) {
            renderer.setRewriter((info, literal, newInfo, newLiteral) -> {
                assertEquals(INFO, info);
                assertEquals(INFO, newInfo, "an answer never changes the block's attribute line");
                rewrites.add(newLiteral);
            });
        }
        List<BlockPiece> pieces = renderer.render(INFO, body, null);
        assertEquals(1, pieces.size());
        Node node = pieces.getFirst().node().get();
        new Scene(new VBox(node), 700, 600);
        node.applyCss();
        return node;
    }

    @SuppressWarnings("unchecked")
    private static <N extends Node> N node(Node card, String id) {
        return (N) card.lookup("#" + id);
    }

    @Test
    void onlyAFormUnderItsOwnTagIsDrawn() {
        QuestionnaireBlockRenderer renderer = new QuestionnaireBlockRenderer(null, null, 13, new ProfileBlocks());

        assertTrue(renderer.render("anf type=performance", FORM, null).isEmpty());
        assertTrue(renderer.render(INFO, "decision: k:X[x] @id=x\n", null).isEmpty(),
                "a block that is not one form falls through to its text");
        assertEquals(FORM.stripTrailing(), renderer.render(INFO, FORM, null).getFirst().plainText());
    }

    @Test
    void aStatementIsNamedByItsBlockAndItsEntry() {
        assertEquals("complications", QuestionnaireBlockRenderer.idOf("questionnaire id=complications"));
        assertEquals("", QuestionnaireBlockRenderer.idOf("questionnaire"));
        assertEquals("complications-bleeding", QuestionnaireBlockRenderer.statementName("complications", "bleeding"));
        assertEquals("bleeding", QuestionnaireBlockRenderer.statementName("", "bleeding"));
    }

    @Test
    void eachKindOfEntryHasItsControlShowingTheAnswerItHas() throws Exception {
        List<String> seen = onFx(() -> {
            Node card = drawn(FORM, new ArrayList<>());
            List<String> found = new ArrayList<>();
            // a few short choices: one segmented control
            ToggleButton yes = node(card, "questionnaire-bleeding-yes");
            ToggleButton no = node(card, "questionnaire-bleeding-no");
            found.add("bleeding " + yes.isSelected() + " " + no.isSelected());
            ToggleButton shockYes = node(card, "questionnaire-shock-yes");
            ToggleButton shockNo = node(card, "questionnaire-shock-no");
            ToggleButton shockNotReported = node(card, "questionnaire-shock-n-a-or-not-reported");
            found.add("shock " + shockYes.isSelected() + " " + shockNo.isSelected() + " " + shockNotReported.isSelected());
            found.add(shockYes.getTooltip().getText() + " | " + shockNotReported.getTooltip().getText());
            // longer choices: a list of radio items
            RadioButton confirmed = node(card, "questionnaire-classification-confirmed-case-by-a-laboratory");
            found.add("classification " + confirmed.getClass().getSimpleName() + " " + confirmed.isSelected());
            // a number: a field with its unit
            TextField weight = node(card, "questionnaire-weight-number");
            found.add("weight [" + weight.getText() + "]");
            // only an answered entry offers to take its answer away
            found.add("clear " + node(card, "questionnaire-bleeding-clear").isVisible() + " "
                    + node(card, "questionnaire-shock-clear").isVisible());
            return found;
        });

        assertEquals(List.of("bleeding true false", "shock false false false",
                "LOINC:LA33-6 | No code · states nothing",
                "classification RadioButton false", "weight []", "clear true false"), seen);
    }

    @Test
    void anElementIsAChipByItsDeclaredNameSayingWhatItsRecordSays() throws Exception {
        List<String> seen = onFx(() -> {
            Node card = drawn(FORM, new ArrayList<>());
            List<String> found = new ArrayList<>();
            for (Node chip : card.lookupAll(".questionnaire-element")) {
                found.add(((Label) chip).getText() + " => " + chip.getProperties().get(QuestionnaireBlockRenderer.ELEMENT_SAYS));
            }
            return found;
        });

        assertEquals(List.of(
                "NIH CDE ENNdnKTGt => The form this was taken from: NIH CDE ENNdnKTGt\n"
                        + "Click to open https://cde.nlm.nih.gov/formView?tinyId=ENNdnKTGt",
                "NIH CDE F7tUoFbu6W => The data element this is for: NIH CDE F7tUoFbu6W\n"
                        + "Click to open https://cde.nlm.nih.gov/deView?tinyId=F7tUoFbu6W",
                // the element a group's shared list of answers is the values of: once, at the group's heading
                "COVID-19 Complication Occurrence Indicator => The data element this is for: NIH CDE OuzUhJWlcv\n"
                        + "Definition: An indication of whether the patient experienced the complication.\n"
                        + "Steward: Project 5\n"
                        + "Click to open https://cde.nlm.nih.gov/deView?tinyId=OuzUhJWlcv",
                "NIH CDE QnDNUPpXA7 => The data element this is for: NIH CDE QnDNUPpXA7\n"
                        + "Click to open https://cde.nlm.nih.gov/deView?tinyId=QnDNUPpXA7"), seen);
    }

    @Test
    void anAnswerIsWrittenIntoTheBlocksTextAtOnce() throws Exception {
        List<String> rewrites = new ArrayList<>();
        List<String> seen = onFx(() -> {
            Node card = drawn(FORM, rewrites);
            List<String> found = new ArrayList<>();
            ((ToggleButton) node(card, "questionnaire-shock-no")).fire();
            found.add("clear " + node(card, "questionnaire-shock-clear").isVisible());
            ((RadioButton) node(card, "questionnaire-classification-not-a-case")).fire();
            TextField weight = node(card, "questionnaire-weight-number");
            weight.setText("72.5");
            weight.fireEvent(new javafx.event.ActionEvent());
            // a change of answer replaces the answer; the same answer again writes nothing
            ((ToggleButton) node(card, "questionnaire-bleeding-no")).fire();
            ((ToggleButton) node(card, "questionnaire-bleeding-no")).fire();
            return found;
        });

        assertEquals(List.of("clear true"), seen);
        assertEquals(4, rewrites.size(), "one rewrite for each answer given");
        QuestionnaireText.Form form = QuestionnaireText.parse(rewrites.getLast());
        assertEquals(List.of(), form.problems());
        assertEquals(Optional.of("No"), form.entry("shock").orElseThrow().answer());
        assertEquals(Optional.of("Not a case"), form.entry("classification").orElseThrow().answer());
        assertEquals(Optional.of("72.5"), form.entry("weight").orElseThrow().answer());
        assertEquals(Optional.of("No"), form.entry("bleeding").orElseThrow().answer());
        assertEquals(Optional.of("No"), QuestionnaireText.parse(rewrites.getFirst()).entry("shock").orElseThrow().answer(),
                "each answer is written as it is given");
        assertEquals(Optional.of("Yes"), QuestionnaireText.parse(rewrites.getFirst()).entry("bleeding").orElseThrow().answer());
    }

    @Test
    void clearTakesAnAnswerAwayAndLeavesTheControlUnanswered() throws Exception {
        List<String> rewrites = new ArrayList<>();
        List<String> seen = onFx(() -> {
            Node card = drawn(FORM, rewrites);
            Label clear = node(card, "questionnaire-bleeding-clear");
            clear.getOnMouseClicked().handle(click());
            ToggleButton yes = node(card, "questionnaire-bleeding-yes");
            return List.of("yes " + yes.isSelected(), "clear " + clear.isVisible());
        });

        assertEquals(List.of("yes false", "clear false"), seen);
        assertEquals(1, rewrites.size());
        assertTrue(QuestionnaireText.parse(rewrites.getFirst()).entry("bleeding").orElseThrow().answer().isEmpty());
        assertFalse(rewrites.getFirst().contains("answer ="), "the answer's line is gone from the text");
    }

    private static javafx.scene.input.MouseEvent click() {
        return new javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_CLICKED, 0, 0, 0, 0,
                javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, true, false, false, null);
    }

    @Test
    void anAnswerThatStatesNothingSaysSoAndTheSwitchShowsTheQuestionsAlone() throws Exception {
        List<String> seen = onFx(() -> {
            Node card = drawn(FORM.replace("answer = Yes", "answer = \"N/A or not reported\""), new ArrayList<>());
            List<String> found = new ArrayList<>();
            found.add("notes " + card.lookupAll(".questionnaire-states-nothing").size());
            ((ToggleButton) node(card, "questionnaire-show-questions")).fire();
            found.add("notes " + card.lookupAll(".questionnaire-states-nothing").size());
            ((ToggleButton) node(card, "questionnaire-show-statements")).fire();
            found.add("notes " + card.lookupAll(".questionnaire-states-nothing").size());
            return found;
        });

        assertEquals(List.of("notes 1", "notes 0", "notes 1"), seen);
    }

    @Test
    void whatTheFormCannotStateIsListedBeneathIt() throws Exception {
        List<String> seen = onFx(() -> {
            Node card = drawn(FORM.replace("answer = Yes", "answer = Perhaps"), new ArrayList<>());
            return card.lookupAll(".questionnaire-finding").stream().map(each -> ((Label) each).getText()).toList();
        });

        assertEquals(List.of("• line 14: the entry bleeding is answered Perhaps, which is not one of its choices"), seen);
    }

    @Test
    void aSurfaceThatTakesNoEditShowsTheFormAndOffersNoClear() throws Exception {
        List<String> seen = onFx(() -> {
            Node card = drawn(FORM, null);
            ToggleButton no = node(card, "questionnaire-bleeding-no");
            return List.of("mouse transparent " + no.getParent().isMouseTransparent(),
                    "clear " + node(card, "questionnaire-bleeding-clear").isVisible());
        });

        assertEquals(List.of("mouse transparent true", "clear false"), seen);
    }
}
