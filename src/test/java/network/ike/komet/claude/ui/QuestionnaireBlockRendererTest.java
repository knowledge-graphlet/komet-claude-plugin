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
import java.util.function.UnaryOperator;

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
        return drawn(body, rewrites, null);
    }

    /** The block drawn in a scene, its questions about Complex Concepts expanded as given. */
    private static Node drawn(String body, List<String> rewrites, UnaryOperator<QuestionnaireText.Form> expansions) {
        QuestionnaireBlockRenderer renderer = new QuestionnaireBlockRenderer(null, null, 13, new ProfileBlocks());
        if (expansions != null) {
            renderer.setExpansions(expansions);
        }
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
    void aNumberAlreadyAnsweredIsShownAndDrawingTheCardRewritesNothing() throws Exception {
        List<String> rewrites = new ArrayList<>();
        String answered = FORM.replace("""
                  entry: "Body weight" id=weight
                """, """
                  entry: "Body weight" id=weight
                    answer = 72.5
                """);
        assertTrue(answered.contains("answer = 72.5"), "the form has the number as its answer");
        List<String> seen = onFx(() -> {
            Node card = drawn(answered, rewrites);
            TextField weight = node(card, "questionnaire-weight-number");
            return List.of("weight [" + weight.getText() + "]", "clear " + node(card, "questionnaire-weight-clear").isVisible());
        });

        assertEquals(List.of("weight [72.5]", "clear true"), seen);
        assertEquals(List.of(), rewrites, "a card that is only drawn changes no answer");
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
            // with every statement shown whole, an answer that states nothing still says so
            ((ToggleButton) node(card, "questionnaire-show-whole")).fire();
            found.add("notes " + card.lookupAll(".questionnaire-states-nothing").size());
            return found;
        });

        assertEquals(List.of("notes 1", "notes 0", "notes 1", "notes 1"), seen);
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

    /** One test asked about in three questions: what it found, the device it was run with, and the place, asked twice. */
    private static final String ONE_TEST = """
            form: "SARS-CoV-2 test"
              entry: "Rapid antigen test" id=rapid-antigen
                topic = k:Detection[Detection of SARS-CoV-2 antigen] @id=871553007
                choice: "Detected"
                  result = [1,1] k:Presence[presence] @id=705057003
                choice: "Not done"
              entry: "Which device was used?" id=device adds=rapid-antigen
                choice: "Card"
                  device = k:Card[BinaxNOW COVID-19 Ag Card] @id=9eae8bcb-085f-5f16-8f49-2cc123f3add1
                choice: "Not recorded"
              entry: "Where was it done?" id=place adds=rapid-antigen
                choice: "Clinic"
                  place_of_service = k:Clinic[Clinic] @id=257585005
                choice: "Pharmacy"
                  place_of_service = k:Pharmacy[Pharmacy] @id=264372000
              entry: "Was it done at a pharmacy?" id=at-pharmacy adds=rapid-antigen
                choice: "Yes"
                  place_of_service = k:Pharmacy[Pharmacy] @id=264372000
                choice: "No"
            """;

    /** What stands beneath an entry: the words of each sentence, with the class that says what kind it is. */
    private static List<String> under(Node card, String entry) {
        List<String> found = new ArrayList<>();
        Node row = card.lookup("#questionnaire-entry-" + entry);
        for (String kind : List.of("questionnaire-adds", "questionnaire-states-nothing", "questionnaire-disagrees",
                "questionnaire-withheld", "questionnaire-unsettled", "questionnaire-follow-up-question")) {
            for (Node each : row.lookupAll("." + kind)) {
                if (each.isVisible() && each.getParent().isVisible()) {
                    found.add(kind + ": " + ((Label) each).getText());
                }
            }
        }
        return found;
    }

    @Test
    void anEntryThatAddsSaysWhatItsAnswerDoesInTheStatementOfTheEntryItNames() throws Exception {
        List<String> rewrites = new ArrayList<>();
        List<List<String>> seen = onFx(() -> {
            Node card = drawn(ONE_TEST, rewrites);
            List<List<String>> found = new ArrayList<>();
            // answered before the entry it adds to: nothing is written for it yet
            ((ToggleButton) node(card, "questionnaire-device-card")).fire();
            found.add(under(card, "device"));
            // the named entry answered: the device is a field of its statement, and the row beneath the device says so
            ((ToggleButton) node(card, "questionnaire-rapid-antigen-detected")).fire();
            found.add(under(card, "device"));
            // a choice with no fields adds nothing
            ((ToggleButton) node(card, "questionnaire-device-not-recorded")).fire();
            found.add(under(card, "device"));
            // the named entry's answer states nothing: nothing is written for the adding answer
            ((ToggleButton) node(card, "questionnaire-device-card")).fire();
            ((ToggleButton) node(card, "questionnaire-rapid-antigen-not-done")).fire();
            found.add(under(card, "device"));
            // with the questions alone, an adding answer that stands says nothing
            ((ToggleButton) node(card, "questionnaire-rapid-antigen-detected")).fire();
            ((ToggleButton) node(card, "questionnaire-show-questions")).fire();
            found.add(under(card, "device"));
            return found;
        });

        assertEquals(List.of(
                List.of("questionnaire-states-nothing: This answer adds to the statement of \u201cRapid antigen test\u201d, which is not"
                        + " answered, so nothing is written for it yet."),
                List.of("questionnaire-adds: In the statement of \u201cRapid antigen test\u201d: device: BinaxNOW COVID-19 Ag Card."),
                List.of("questionnaire-states-nothing: This answer states nothing, so it adds nothing to the statement of"
                        + " \u201cRapid antigen test\u201d."),
                List.of("questionnaire-states-nothing: This answer adds to the statement of \u201cRapid antigen test\u201d, whose answer"
                        + " states nothing, so nothing is written for it."),
                List.of()), seen);
        assertEquals(6, rewrites.size(), "each answer is written into the block's text, an adding entry's as any other's");
        assertEquals(Optional.of("Card"), QuestionnaireText.parse(rewrites.getLast()).entry("device").orElseThrow().answer());
    }

    @Test
    void twoAddingAnswersThatSetOneFieldDifferentlyAreMarkedInBothViews() throws Exception {
        List<List<String>> seen = onFx(() -> {
            Node card = drawn(ONE_TEST, new ArrayList<>());
            List<List<String>> found = new ArrayList<>();
            ((ToggleButton) node(card, "questionnaire-rapid-antigen-detected")).fire();
            ((ToggleButton) node(card, "questionnaire-place-clinic")).fire();
            ((ToggleButton) node(card, "questionnaire-at-pharmacy-yes")).fire();
            found.add(under(card, "place"));
            found.add(under(card, "at-pharmacy"));
            ((ToggleButton) node(card, "questionnaire-show-questions")).fire();
            found.add(under(card, "place"));
            // one of the two changed: they agree, and the mark is gone
            ((ToggleButton) node(card, "questionnaire-show-statements")).fire();
            ((ToggleButton) node(card, "questionnaire-place-pharmacy")).fire();
            found.add(under(card, "place"));
            found.add(under(card, "at-pharmacy"));
            return found;
        });

        String place = "questionnaire-disagrees: \u26a0 This answer sets the place of service of the statement of \u201cRapid antigen test\u201d,"
                + " and the answer to \u201cWas it done at a pharmacy?\u201d sets it to something else. It is left out of the statement"
                + " until one of the two changes.";
        assertEquals(List.of(
                List.of(place),
                List.of("questionnaire-disagrees: \u26a0 This answer sets the place of service of the statement of \u201cRapid antigen test\u201d,"
                        + " and the answer to \u201cWhere was it done?\u201d sets it to something else. It is left out of the statement"
                        + " until one of the two changes."),
                List.of(place),
                List.of("questionnaire-adds: In the statement of \u201cRapid antigen test\u201d: place of service: Pharmacy."),
                List.of("questionnaire-adds: In the statement of \u201cRapid antigen test\u201d: place of service: Pharmacy.")), seen);
    }

    @Test
    void aFieldTwoQuestionsCanSetIsAFindingOfTheForm() throws Exception {
        List<String> seen = onFx(() -> {
            Node card = drawn(ONE_TEST, new ArrayList<>());
            return card.lookupAll(".questionnaire-finding").stream().map(each -> ((Label) each).getText()).toList();
        });

        assertEquals(List.of("\u2022 the entries place and at-pharmacy can both write the place of service of one statement, with different values:"
                + " a field of a statement has one question that sets it"), seen);
    }

    @Test
    void aStatementOfAnAnswerIsNamedByItsEntryAndThenItsOwnName() {
        assertEquals("complications-classification", QuestionnaireBlockRenderer.statementName("complications", "classification", ""),
                "the entry's own statement keeps the name it always had");
        assertEquals("complications-classification-test",
                QuestionnaireBlockRenderer.statementName("complications", "classification", "test"),
                "a further statement of an answer, by the name it has within its choice");
        assertEquals("classification-test", QuestionnaireBlockRenderer.statementName("", "classification", "test"));
    }

    @Test
    void anAnswerThatStatesOnlyFurtherStatementsIsNotSaidToStateNothing() throws Exception {
        String form = """
                form: "Case classification"
                  entry: "How was the case classified?" id=classification
                    topic = k:Covid19[COVID-19] @id=840539006
                    choice: "Probable case"
                      statement: illness
                        topic = k:Covid19[COVID-19] @id=840539006
                        result = [0,1] k:Presence[presence] @id=705057003
                    choice: "Not reported"
                """;
        List<String> rewrites = new ArrayList<>();
        List<List<String>> seen = onFx(() -> {
            Node card = drawn(form, rewrites);
            List<List<String>> found = new ArrayList<>();
            ((ToggleButton) node(card, "questionnaire-classification-probable-case")).fire();
            found.add(under(card, "classification"));
            ((ToggleButton) node(card, "questionnaire-classification-not-reported")).fire();
            found.add(under(card, "classification"));
            return found;
        });

        // the further statement is stated as not determined, so a follow-up question asks about it
        assertEquals(List.of(List.of("questionnaire-follow-up-question: COVID-19"),
                List.of("questionnaire-states-nothing: This answer states nothing, so no statement is written for it.")), seen);
        assertEquals(List.of(), QuestionnaireText.statementProblems(QuestionnaireText.parse(rewrites.getFirst())));
    }

    @Test
    void anAnswerToAnAdditionalQuestionAboutAComplexConceptAsksThatConceptsOwnQuestionsBeneathIt() throws Exception {
        String form = """
                form: "Symptoms"
                  entry: "Any stomach or bowel symptom?" id=gi
                    topic = k:Gi[Stomach or bowel symptom] @id=gi
                    choice: "Yes"
                      result = [1,1] k:Presence[presence] @id=705057003
                    choice: "No"
                      result = [0,0] k:Presence[presence] @id=705057003
                """;
        // what a knowledge base would specify: either of two, one of which is itself either of two
        String upper = "k:Upper[Nausea or vomiting] @id=upper";
        UnaryOperator<QuestionnaireText.Form> specified = read -> read.expanded(topic -> topic.contains("@id=gi")
                ? Optional.of(new QuestionnaireText.Uniform(QuestionnaireText.Conjunction.OR, List.of(
                        new QuestionnaireText.Member("upper", upper),
                        new QuestionnaireText.Member("diarrhea", "k:Diarrhea[Diarrhea] @id=62315008")),
                        QuestionnaireText.Unsafe.REFUSE))
                : topic.equals(upper) ? Optional.of(new QuestionnaireText.Uniform(QuestionnaireText.Conjunction.OR, List.of(
                        new QuestionnaireText.Member("nausea", "k:Nausea[Nausea] @id=422587007"),
                        new QuestionnaireText.Member("vomiting", "k:Vomiting[Vomiting] @id=422400008")),
                        QuestionnaireText.Unsafe.REFUSE))
                : Optional.empty());
        List<String> rewrites = new ArrayList<>();
        List<List<String>> seen = onFx(() -> {
            Node card = drawn(form, rewrites, specified);
            List<List<String>> found = new ArrayList<>();
            ((ToggleButton) node(card, "questionnaire-gi-yes")).fire();
            found.add(questions(card, "gi"));
            // Yes to the question about a Complex Concept raises that concept's own questions, beneath it
            ((ToggleButton) node(card, "questionnaire-gi-upper-yes")).fire();
            found.add(questions(card, "gi"));
            found.add(List.of("within " + node(card, "questionnaire-gi-upper-nausea").getStyleClass().contains("questionnaire-follow-up-within"),
                    "first within " + node(card, "questionnaire-gi-upper").getStyleClass().contains("questionnaire-follow-up-within")));
            ((ToggleButton) node(card, "questionnaire-gi-upper-nausea-yes")).fire();
            found.add(List.of("kept " + rewrites.getLast().contains("follow_up = upper/nausea Yes"),
                    "nausea yes " + ((ToggleButton) node(card, "questionnaire-gi-upper-nausea-yes")).isSelected()));
            // No says it of each member: nothing is left to ask beneath it, and the answer kept there goes
            ((ToggleButton) node(card, "questionnaire-gi-upper-no")).fire();
            found.add(questions(card, "gi"));
            found.add(List.of("kept " + rewrites.getLast().contains("upper/nausea"), "no " + rewrites.getLast().contains("follow_up = upper No")));
            return found;
        });

        assertEquals(List.of("Nausea or vomiting", "Diarrhea"), seen.get(0));
        assertEquals(List.of("Nausea or vomiting", "Nausea", "Vomiting", "Diarrhea"), seen.get(1),
                "each question the answer raised stands beneath the question it answered");
        assertEquals(List.of("within true", "first within false"), seen.get(2));
        assertEquals(List.of("kept true", "nausea yes true"), seen.get(3));
        assertEquals(List.of("Nausea or vomiting", "Diarrhea"), seen.get(4));
        assertEquals(List.of("kept false", "no true"), seen.get(5));
    }

    @Test
    void aQuestionAboutAnyComplicationOfOneCauseIsStatedAsItStandsAndAsksWhichComplication() throws Exception {
        String form = """
                form: "A complication of COVID-19"
                  entry: "Did the patient develop a complication as a result of COVID-19?" id=complication
                    topic = k:Complication[Complication of COVID-19] @id=complication
                    choice: "Yes"
                      result = [1,1] k:Presence[presence] @id=705057003
                    choice: "No"
                      result = [0,0] k:Presence[presence] @id=705057003
                """;
        // what a knowledge base would specify: either of two complications, each a finding due to the disease, and one
        // of those findings is itself either of two
        String clot = "k:Clot[Thrombosis due to COVID-19] @id=clot";
        String brain = "k:Brain[Meningitis or encephalitis due to COVID-19] @id=brain";
        String either = "k:Either[Meningitis or encephalitis] @id=either";
        QuestionnaireText.Prerequisite cause = new QuestionnaireText.Prerequisite("covid", "k:Covid19[COVID-19] @id=840539006",
                Optional.of("[1,1] k:Presence[presence] @id=705057003"), Optional.of("k:DueTo[Due to] @id=42752001"));
        UnaryOperator<QuestionnaireText.Form> specified = read -> read.expanded(topic -> topic.contains("@id=complication")
                ? Optional.of(new QuestionnaireText.Uniform(QuestionnaireText.Conjunction.OR, List.of(
                        new QuestionnaireText.Member("clot", clot), new QuestionnaireText.Member("brain", brain)),
                        QuestionnaireText.Unsafe.RETAIN, Optional.empty()))
                : topic.equals(clot) ? Optional.of(new QuestionnaireText.Focused("k:Thrombosis[Thrombosis] @id=118927008",
                        List.of(cause), "thrombosis", Optional.empty()))
                : topic.equals(brain) ? Optional.of(new QuestionnaireText.Focused(either, List.of(cause), "either", Optional.empty()))
                : topic.equals(either) ? Optional.of(new QuestionnaireText.Uniform(QuestionnaireText.Conjunction.OR, List.of(
                        new QuestionnaireText.Member("meningitis", "k:Meningitis[Meningitis] @id=7180009"),
                        new QuestionnaireText.Member("encephalitis", "k:Encephalitis[Encephalitis] @id=45170000")),
                        QuestionnaireText.Unsafe.REFUSE))
                : Optional.empty());
        List<String> rewrites = new ArrayList<>();
        List<List<String>> seen = onFx(() -> {
            Node card = drawn(form, rewrites, specified);
            List<List<String>> found = new ArrayList<>();
            ((ToggleButton) node(card, "questionnaire-complication-yes")).fire();
            found.add(under(card, "complication"));
            // Yes to the complication whose finding is itself either of two asks which, beneath it
            ((ToggleButton) node(card, "questionnaire-complication-brain-yes")).fire();
            found.add(questions(card, "complication"));
            found.add(List.of("kept " + rewrites.getLast().contains("follow_up = brain Yes")));
            ((ToggleButton) node(card, "questionnaire-complication-no")).fire();
            found.add(under(card, "complication"));
            return found;
        });

        // the answer is a statement of its own, about the complication: it is not marked, and each member is asked about
        assertEquals(List.of("questionnaire-unsettled: This answer says that at least one of Thrombosis due to COVID-19 or"
                + " Meningitis or encephalitis due to COVID-19 has this value, and not which one. Each is stated as not determined"
                + " until its question here is answered.", "questionnaire-follow-up-question: Thrombosis due to COVID-19",
                "questionnaire-follow-up-question: Meningitis or encephalitis due to COVID-19"), seen.get(0));
        assertEquals(List.of("Thrombosis due to COVID-19", "Meningitis or encephalitis due to COVID-19", "Meningitis", "Encephalitis"),
                seen.get(1));
        assertEquals(List.of("kept true"), seen.get(2));
        assertEquals(List.of(), seen.get(3), "No is one statement, that the complication is absent: nothing is asked, and nothing is"
                + " said of a member");
    }

    /** The words of the additional questions beneath an entry, in the order drawn. */
    private static List<String> questions(Node card, String entry) {
        String mark = "questionnaire-follow-up-question: ";
        return under(card, entry).stream().filter(each -> each.startsWith(mark)).map(each -> each.substring(mark.length())).toList();
    }

    @Test
    void anAnswerThatDoesNotSayWhichMemberAsksAFollowUpQuestionAboutEach() throws Exception {
        String form = """
                form: "Symptoms"
                  entry: "Nausea, vomiting or diarrhea?" id=nvd
                    topic = k:Nvd[Nausea, vomiting or diarrhea] @id=nvd
                    choice: "Yes"
                      result = [1,1] k:Presence[presence] @id=705057003
                    choice: "No"
                      result = [0,0] k:Presence[presence] @id=705057003
                    choice: "Not asked"
                """;
        // what a knowledge base would specify for the question's Complex Concept: any of three, joined by OR
        UnaryOperator<QuestionnaireText.Form> specified = read -> read.expanded(topic -> topic.contains("@id=nvd")
                ? Optional.of(new QuestionnaireText.Uniform(QuestionnaireText.Conjunction.OR, List.of(
                        new QuestionnaireText.Member("nausea", "k:Nausea[Nausea] @id=422587007"),
                        new QuestionnaireText.Member("vomiting", "k:Vomiting[Vomiting] @id=422400008"),
                        new QuestionnaireText.Member("diarrhea", "k:Diarrhea[Diarrhea] @id=62315008")),
                        QuestionnaireText.Unsafe.REFUSE))
                : Optional.empty());
        List<String> rewrites = new ArrayList<>();
        List<List<String>> seen = onFx(() -> {
            Node card = drawn(form, rewrites, specified);
            List<List<String>> found = new ArrayList<>();
            ((ToggleButton) node(card, "questionnaire-nvd-yes")).fire();
            found.add(under(card, "nvd"));
            // a follow-up answer makes one member known
            ((ToggleButton) node(card, "questionnaire-nvd-nausea-yes")).fire();
            found.add(under(card, "nvd"));
            found.add(List.of("nausea yes " + ((ToggleButton) node(card, "questionnaire-nvd-nausea-yes")).isSelected(),
                    "clear nausea " + (card.lookup("#questionnaire-nvd-nausea-clear") != null),
                    "clear vomiting " + (card.lookup("#questionnaire-nvd-vomiting-clear") != null)));
            // Clear on the follow-up leaves the member not determined again
            Node clear = node(card, "questionnaire-nvd-nausea-clear");
            javafx.event.Event.fireEvent(clear, new javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_CLICKED,
                    0, 0, 0, 0, javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, true,
                    false, false, null));
            found.add(under(card, "nvd"));
            // another answer of the entry takes the follow-up answers away
            ((ToggleButton) node(card, "questionnaire-nvd-vomiting-no")).fire();
            ((ToggleButton) node(card, "questionnaire-nvd-no")).fire();
            found.add(under(card, "nvd"));
            ((ToggleButton) node(card, "questionnaire-nvd-not-asked")).fire();
            found.add(under(card, "nvd"));
            return found;
        });

        List<String> asked = List.of("questionnaire-unsettled: \u26a0 This answer says that at least one of Nausea, Vomiting or"
                + " Diarrhea has this value, and not which one. Each is stated as not determined until its question here is"
                + " answered.", "questionnaire-follow-up-question: Nausea", "questionnaire-follow-up-question: Vomiting",
                "questionnaire-follow-up-question: Diarrhea");
        assertEquals(asked, seen.get(0), "Yes does not say which of the three: the form says so and asks about each");
        assertEquals(asked.subList(1, 4), seen.get(1), "one member is known to have the value, so the answer is no longer marked");
        assertEquals(List.of("nausea yes true", "clear nausea true", "clear vomiting false"), seen.get(2));
        assertEquals(asked, seen.get(3));
        assertEquals(List.of(), seen.get(4), "No is stated of each member, and leaves nothing to ask");
        assertEquals(1, seen.get(5).size(), "an answer with no value states nothing, as for any question");
        assertTrue(seen.get(5).getFirst().startsWith("questionnaire-states-nothing: "), seen.get(5).getFirst());

        assertEquals(6, rewrites.size(), "one rewrite for each answer given or taken away");
        assertTrue(rewrites.get(1).contains("    answer = Yes\n    follow_up = nausea Yes\n"), rewrites.get(1));
        assertFalse(rewrites.get(2).contains("follow_up"), rewrites.get(2));
        assertTrue(rewrites.get(3).contains("    answer = Yes\n    follow_up = vomiting No\n"), rewrites.get(3));
        assertTrue(rewrites.get(4).contains("    answer = No\n") && !rewrites.get(4).contains("follow_up"), rewrites.get(4));
    }
}
