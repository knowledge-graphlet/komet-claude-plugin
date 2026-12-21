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
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.VBox;
import network.ike.komet.claude.HeadlessFx;
import network.ike.komet.claude.questionnaire.QuestionnaireAnswers;
import network.ike.komet.claude.questionnaire.QuestionnaireText;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A questionnaire in one document and a set of answers to it in another, each with its real
 * control on the FX thread and no knowledge base: what the set draws, where an answer is written,
 * and how each control shows an answer given in the other. Where the questionnaire is found, which
 * a knowledge base says, is said here by each test.
 */
class QuestionnaireAnswersRendererTest {

    private static final UUID DOCUMENT = UUID.fromString("6f1c2c1e-9a0b-4c57-8d3e-2b7a4f5e6d10");

    /** A questionnaire that contains no answer of its own. */
    private static final String BLANK = """
            form: "Complications"
              answers: occurrence
                choice: "Yes"
                  result = [1,1] k:Presence[presence] @id=705057003
                choice: "No"
                  result = [0,0] k:Presence[presence] @id=705057003
              group: "Did the patient have any of these?"
                entry: "Bleeding" id=bleeding answers=occurrence
                  topic = k:Bleeding[Bleeding] @id=131148009
                entry: "Shock" id=shock answers=occurrence
                  topic = k:Shock[Shock] @id=27942005
              entry: "Multisystem inflammatory syndrome in children?" id=mis-c
                topic = k:MisC[MIS-C] @id=895448002
                choice: "Yes"
                  result = [1,1] k:Presence[presence] @id=705057003
                  statement: crp asks="Was C-reactive protein raised?"
                    topic = k:Crp[C-reactive protein raised] @id=crp
                    result = [0,1] k:Presence[presence] @id=705057003
                choice: "No"
                  result = [0,0] k:Presence[presence] @id=705057003
            """;

    /** The same questionnaire with an answer of its own. */
    private static final String ANSWERED = BLANK.replace("""
                  topic = k:Bleeding[Bleeding] @id=131148009
            """, """
                  topic = k:Bleeding[Bleeding] @id=131148009
                  answer = Yes
            """);

    /**
     * Where one test's questionnaire is: in a document of its own, under a block name no other
     * test uses, since the questionnaires and sets that are drawn are listed for all of Komet.
     */
    private static final class Shelf implements QuestionnairePlaces.Places {
        final String block;
        /** The questionnaire's content as the knowledge base has it; null when it does not contain the questionnaire. */
        String content;

        Shelf(String block, String content) {
            this.block = block;
            this.content = content;
        }

        AnswerSets.Key key() {
            return new AnswerSets.Key("the-document-of-" + block, block);
        }

        @Override
        public Optional<AnswerSets.Key> questionnaire(OptionalLong element, String blockId) {
            return block.equals(blockId) ? Optional.of(key()) : Optional.empty();
        }

        @Override
        public Optional<QuestionnairePlaces.Found> questionnaireOf(QuestionnaireAnswers.Answers answers, OptionalLong element) {
            return content != null && block.equals(answers.block())
                    ? Optional.of(new QuestionnairePlaces.Found(key(), content, "COVID-19 complications", Optional.of(DOCUMENT)))
                    : Optional.empty();
        }

        @Override
        public String where(OptionalLong element) {
            return "The first patient";
        }

        /** What a new set of answers is, where a test says: its control, drawn as its document would draw it. */
        Supplier<Node> made;
        /** The new set's control, held as its card would hold it. */
        Node madeNode;

        @Override
        public CompletableFuture<QuestionnairePlaces.Started> newAnswers(OptionalLong element, String blockId, String title,
                                                    dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator view,
                                                    dev.ikm.tinkar.coordinate.edit.EditCoordinate edit) {
            if (made == null) {
                return CompletableFuture.completedFuture(new QuestionnairePlaces.Started(false, "No document is made without a knowledge base."));
            }
            madeNode = made.get();
            return CompletableFuture.completedFuture(new QuestionnairePlaces.Started(true, "Answers to " + title + " 2 is a new document."));
        }

        /** A set of answers to the questionnaire, as its block writes it. */
        String set(String... lines) {
            StringBuilder text = new StringBuilder(QuestionnaireAnswers.blank("Complications", Optional.of(DOCUMENT), block));
            for (String line : lines) {
                text.append('\n').append(line);
            }
            return text.append('\n').toString();
        }
    }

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

    /** A block drawn in a scene of its own, as a document's card draws it; every rewrite it asks for recorded. */
    private static Node drawn(Shelf shelf, String info, String body, List<String> rewrites) {
        QuestionnaireBlockRenderer renderer = new QuestionnaireBlockRenderer(null, null, 13, new ProfileBlocks());
        renderer.setPlaces(shelf);
        if (rewrites != null) {
            renderer.setRewriter((was, literal, newInfo, newLiteral) -> {
                assertEquals(info, was);
                assertEquals(info, newInfo, "an answer never changes a block's attribute line");
                rewrites.add(newLiteral);
            });
        }
        List<BlockPiece> pieces = renderer.render(info, body, null);
        assertEquals(1, pieces.size());
        Node node = pieces.getFirst().node().get();
        new Scene(new VBox(node), 700, 600);
        node.applyCss();
        return node;
    }

    /** The questionnaire, drawn in its own document. */
    private static Node questionnaire(Shelf shelf, String body, List<String> rewrites) {
        return drawn(shelf, "questionnaire id=" + shelf.block, body, rewrites);
    }

    /** A set of answers named {@code first-patient}, drawn in a document of its own. */
    private static Node answers(Shelf shelf, String body, List<String> rewrites) {
        return drawn(shelf, "questionnaire-answers id=first-patient", body, rewrites);
    }

    /** Lets what was queued on the FX thread run. */
    private static void settle() throws Exception {
        onFx(() -> null);
        onFx(() -> null);
    }

    @SuppressWarnings("unchecked")
    private static <N extends Node> N node(Node card, String id) {
        N found = (N) card.lookup("#" + id);
        assertNotNull(found, "the card has a node " + id);
        return found;
    }

    private static boolean selected(Node card, String id) {
        return ((ToggleButton) node(card, id)).isSelected();
    }

    private static void choose(Node card, String id) {
        ((ToggleButton) node(card, id)).fire();
    }

    private static javafx.scene.input.MouseEvent click() {
        return new javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_CLICKED, 0, 0, 0, 0,
                javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, true, false, false, null);
    }

    /** Whether a node and everything it stands in are shown. */
    private static boolean showing(Node node) {
        for (Node each = node; each != null; each = each.getParent()) {
            if (!each.isVisible()) {
                return false;
            }
        }
        return node != null;
    }

    /** Which of the set's entries are drawn, by name. */
    private static List<String> entriesDrawn(Node card) {
        List<String> found = new ArrayList<>();
        for (String entry : List.of("bleeding", "shock", "mis-c")) {
            Node row = card.lookup("#answers-entry-" + entry);
            if (row != null && row.isVisible() && row.getParent().isVisible()) {
                found.add(entry);
            }
        }
        return found;
    }

    @Test
    void aNewSetOfAnswersNamesItsQuestionnaireByTheDocumentsPublicIdAndTheBlocksId() {
        String block = QuestionnairePlaces.newAnswersBlock("COVID-19 complications", DOCUMENT, "complications");

        assertEquals("""
                [questionnaire-answers, id=complications-answers]
                ----
                questionnaire: "COVID-19 complications" document=6f1c2c1e-9a0b-4c57-8d3e-2b7a4f5e6d10 block=complications
                ----
                """, block);
        QuestionnaireAnswers.Answers answers = QuestionnaireAnswers.parse(block.lines().skip(2).findFirst().orElseThrow());
        assertEquals(List.of(), answers.problems());
        assertEquals(Optional.of(DOCUMENT), answers.document());
        assertEquals("complications", answers.block());
    }

    @Test
    void eachStatementStandsWithTheQuestionItCameFrom() {
        List<String> stated = List.of("", "fever", "age", "crp", "infection");
        List<String> questions = List.of("crp", "infection");
        var statement = new Object() {
            QuestionnaireBlockRenderer.Placed of(String name, boolean beneath) {
                return new QuestionnaireBlockRenderer.Placed(false, name, beneath);
            }
        };
        var question = new Object() {
            QuestionnaireBlockRenderer.Placed of(String name) {
                return new QuestionnaireBlockRenderer.Placed(true, name, false);
            }
        };

        // by question: what the answer itself makes known, then each additional question with the statement it settles
        assertEquals(List.of(statement.of("", false), statement.of("fever", false), statement.of("age", false),
                        question.of("crp"), statement.of("crp", true), question.of("infection"), statement.of("infection", true)),
                QuestionnaireBlockRenderer.placed(stated, questions, true, false));
        // the questions alone
        assertEquals(List.of(question.of("crp"), question.of("infection")),
                QuestionnaireBlockRenderer.placed(stated, questions, false, false));
        // the statements alone, in the order the answer states them
        assertEquals(List.of(statement.of("", false), statement.of("fever", false), statement.of("age", false),
                        statement.of("crp", false), statement.of("infection", false)),
                QuestionnaireBlockRenderer.placed(stated, questions, true, true));

        // a question the answer to another one raised stands within it, with the statement it makes known; a
        // statement that has no question of its own stands with the nearest question it is named within
        List<String> deep = List.of("", "upper", "upper/nausea", "upper/vomiting", "diarrhea");
        List<String> asked = List.of("upper", "upper/nausea", "upper/vomiting", "diarrhea");
        assertEquals(List.of(new QuestionnaireBlockRenderer.Placed(false, "", false, 0),
                        new QuestionnaireBlockRenderer.Placed(true, "upper", false, 0),
                        new QuestionnaireBlockRenderer.Placed(false, "upper", true, 0),
                        new QuestionnaireBlockRenderer.Placed(true, "upper/nausea", false, 1),
                        new QuestionnaireBlockRenderer.Placed(false, "upper/nausea", true, 1),
                        new QuestionnaireBlockRenderer.Placed(true, "upper/vomiting", false, 1),
                        new QuestionnaireBlockRenderer.Placed(false, "upper/vomiting", true, 1),
                        new QuestionnaireBlockRenderer.Placed(true, "diarrhea", false, 0),
                        new QuestionnaireBlockRenderer.Placed(false, "diarrhea", true, 0)),
                QuestionnaireBlockRenderer.placed(deep, asked, true, false));
        assertEquals(List.of(statement.of("", false), question.of("upper"), statement.of("upper/nausea", true),
                        statement.of("upper/vomiting", true), question.of("diarrhea"), statement.of("diarrhea", true)),
                QuestionnaireBlockRenderer.placed(List.of("", "upper/nausea", "upper/vomiting", "diarrhea"),
                        List.of("upper", "diarrhea"), true, false));
        // a question raised for a statement that asked none of its own stands within no question
        assertEquals(List.of(statement.of("", false), statement.of("test", false), question.of("test/marker"),
                        statement.of("test/marker", true)),
                QuestionnaireBlockRenderer.placed(List.of("", "test", "test/marker"), List.of("test/marker"), true, false));
    }

    @Test
    void aSetOfAnswersListsItsStatementsAloneWhenAskedToWithNoQuestion() throws Exception {
        Shelf shelf = new Shelf("complications-alone", BLANK);
        List<Object> seen = onFx(() -> {
            Node card = answers(shelf, shelf.set("  entry: shock", "    answer = Yes", "  entry: mis-c", "    answer = Yes"), new ArrayList<>());
            List<Object> found = new ArrayList<>();
            found.add(selected(card, "answers-list-question"));
            found.add(entriesDrawn(card));
            found.add(showing(node(card, "answers-mis-c-crp")) + " " + showing(card.lookup(".questionnaire-group")));
            choose(card, "answers-list-alone");
            // no question, no control that answers one, no additional question and no group heading; this test has
            // no knowledge base to draw a statement with, so nothing is left to show
            found.add(entriesDrawn(card));
            found.add((card.lookup("#answers-mis-c-crp") == null) + " " + showing(card.lookup(".questionnaire-group")));
            found.add(((Label) card.lookup(".questionnaire-nothing-answered")).getText());
            choose(card, "answers-list-question");
            found.add(entriesDrawn(card));
            return found;
        });

        assertEquals(List.of(true, List.of("shock", "mis-c"), "true true", List.of(), "true false",
                "The answers given state no statement.", List.of("shock", "mis-c")), seen);
    }

    @Test
    void aBlockThatNamesNoQuestionnaireIsShownAsItsText() {
        QuestionnaireBlockRenderer renderer = new QuestionnaireBlockRenderer(null, null, 13, new ProfileBlocks());

        assertTrue(renderer.render("questionnaire-answers id=first-patient", "some words\n", null).isEmpty());
        assertEquals(1, renderer.render("questionnaire-answers id=first-patient",
                "questionnaire: \"Complications\" block=complications\n", null).size());
    }

    @Test
    void aSetOfAnswersShowsTheQuestionsThatAreAnsweredAndEveryQuestionWhenAskedTo() throws Exception {
        Shelf shelf = new Shelf("complications-shown", ANSWERED);
        List<String> rewrites = new ArrayList<>();
        List<Object> seen = onFx(() -> {
            Node card = answers(shelf, shelf.set("  entry: shock", "    answer = No"), rewrites);
            List<Object> found = new ArrayList<>();
            found.add(((Label) node(card, "answers-first-patient-of")).getText());
            // the questionnaire's own text answers bleeding: that is another set of answers, not this one
            found.add(entriesDrawn(card));
            found.add(selected(card, "answers-shock-no"));
            found.add(card.lookup(".questionnaire-nothing-answered").isVisible());
            choose(card, "answers-list-every");
            found.add(entriesDrawn(card));
            found.add(selected(card, "answers-bleeding-yes"));
            choose(card, "answers-list-question");
            found.add(entriesDrawn(card));
            return found;
        });

        assertEquals(List.of("Answers to the questionnaire complications-shown of “COVID-19 complications”.",
                List.of("shock"), true, false, List.of("bleeding", "shock", "mis-c"), false, List.of("shock")), seen);
        assertEquals(List.of(), rewrites, "a set that is only drawn is not written");
    }

    @Test
    void aSetWithNothingAnsweredSaysSo() throws Exception {
        Shelf shelf = new Shelf("complications-nothing", BLANK);
        List<Object> seen = onFx(() -> {
            Node card = answers(shelf, shelf.set(), new ArrayList<>());
            List<Object> found = new ArrayList<>();
            Label nothing = (Label) card.lookup(".questionnaire-nothing-answered");
            found.add(entriesDrawn(card));
            found.add(nothing.isVisible() + " " + nothing.getText());
            choose(card, "answers-list-every");
            found.add(entriesDrawn(card));
            found.add(nothing.isVisible());
            return found;
        });

        assertEquals(List.of(List.of(),
                "true No question is answered yet. Answer the questionnaire, or choose Every question to answer here.",
                List.of("bleeding", "shock", "mis-c"), false), seen);
    }

    @Test
    void anAnswerGivenInTheSetIsWrittenIntoTheSetsOwnBlock() throws Exception {
        Shelf shelf = new Shelf("complications-own", BLANK);
        List<String> rewrites = new ArrayList<>();
        List<Object> seen = onFx(() -> {
            Node card = answers(shelf, shelf.set("  entry: bleeding", "    answer = Yes"), rewrites);
            List<Object> found = new ArrayList<>();
            choose(card, "answers-list-every");
            choose(card, "answers-shock-no");
            choose(card, "answers-list-question");
            found.add(entriesDrawn(card));
            Label clear = node(card, "answers-bleeding-clear");
            clear.getOnMouseClicked().handle(click());
            found.add(entriesDrawn(card));
            return found;
        });

        assertEquals(List.of(List.of("bleeding", "shock"), List.of("shock")), seen);
        assertEquals(2, rewrites.size(), "one rewrite for the answer given and one for the answer taken away");
        assertEquals("""
                questionnaire: "Complications" document=6f1c2c1e-9a0b-4c57-8d3e-2b7a4f5e6d10 block=complications-own
                  entry: bleeding
                    answer = Yes
                  entry: shock
                    answer = No""", rewrites.getFirst(), "the set's block contains the answers and names the questionnaire: no question is copied");
        QuestionnaireAnswers.Answers last = QuestionnaireAnswers.parse(rewrites.getLast());
        assertEquals(List.of(), last.problems());
        assertEquals(List.of("shock"), last.given().stream().map(QuestionnaireAnswers.Given::entry).toList());
    }

    @Test
    void anAnswerGivenInTheQuestionnaireIsKeptInTheSetThatIsDrawnAndShownThereAtOnce() throws Exception {
        Shelf shelf = new Shelf("complications-live", BLANK);
        List<String> questionnaireRewrites = new ArrayList<>();
        List<String> setRewrites = new ArrayList<>();
        List<Object> seen = onFx(() -> {
            Node questionnaire = questionnaire(shelf, BLANK, questionnaireRewrites);
            ChoiceBox<?> keptIn = node(questionnaire, "questionnaire-complications-live-kept-in");
            List<Object> found = new ArrayList<>();
            found.add("with no set drawn, where the answers are kept is not said: " + keptIn.getParent().isVisible());
            Node set = answers(shelf, shelf.set(), setRewrites);
            found.add(keptIn.getParent().isVisible() + " " + keptIn.getItems() + " " + keptIn.getValue());
            // an answer in the questionnaire's document
            choose(questionnaire, "questionnaire-shock-yes");
            found.add(entriesDrawn(set));
            found.add(selected(set, "answers-shock-yes"));
            // a follow-up question it raises, answered there too
            choose(questionnaire, "questionnaire-mis-c-yes");
            choose(questionnaire, "questionnaire-mis-c-crp-no");
            found.add(selected(set, "answers-mis-c-crp-no"));
            // an answer in the set's document
            choose(set, "answers-list-every");
            choose(set, "answers-bleeding-no");
            found.add(selected(questionnaire, "questionnaire-bleeding-no"));
            // an answer taken away in the questionnaire's document
            Label clear = node(questionnaire, "questionnaire-shock-clear");
            clear.getOnMouseClicked().handle(click());
            found.add(selected(set, "answers-shock-yes"));
            choose(set, "answers-list-question");
            found.add(entriesDrawn(set));
            return found;
        });

        assertEquals(List.of("with no set drawn, where the answers are kept is not said: false",
                "true [this block, The first patient] The first patient",
                List.of("shock"), true, true, true, false, List.of("bleeding", "mis-c")), seen);
        assertEquals(List.of(), questionnaireRewrites, "the questionnaire's own block is not written: it stays a model");
        assertEquals(5, setRewrites.size(), "each answer, given in either document, is written into the set's block");
        assertEquals("""
                questionnaire: "Complications" document=6f1c2c1e-9a0b-4c57-8d3e-2b7a4f5e6d10 block=complications-live
                  entry: shock
                    answer = Yes""", setRewrites.getFirst());
        assertEquals("""
                questionnaire: "Complications" document=6f1c2c1e-9a0b-4c57-8d3e-2b7a4f5e6d10 block=complications-live
                  entry: bleeding
                    answer = No
                  entry: mis-c
                    answer = Yes
                    follow_up = crp No""", setRewrites.getLast());
    }

    @Test
    void theSetTheAnswersAreKeptInStaysThatWhenASecondSetIsDrawn() throws Exception {
        Shelf shelf = new Shelf("complications-two-sets", BLANK);
        List<String> first = new ArrayList<>();
        List<String> second = new ArrayList<>();
        List<Object> seen = onFx(() -> {
            Node questionnaire = questionnaire(shelf, BLANK, new ArrayList<>());
            Node one = answers(shelf, shelf.set(), first);
            Node two = drawn(shelf, "questionnaire-answers id=second-patient", shelf.set(), second);
            ChoiceBox<?> keptIn = node(questionnaire, "questionnaire-complications-two-sets-kept-in");
            choose(questionnaire, "questionnaire-shock-yes");
            // both sets are held until the test has read them
            return List.of(String.valueOf(keptIn.getItems()), String.valueOf(keptIn.getValue()), one.isVisible() && two.isVisible());
        });

        assertEquals(List.of("[this block, The first patient · first-patient, The first patient · second-patient]",
                "The first patient · first-patient", true), seen, "two sets of one document are told apart by their blocks' ids");
        assertEquals(1, first.size(), "the answer goes to the set the answers were kept in");
        assertEquals(List.of(), second);
    }

    @Test
    void aNewSetOfAnswersAskedForInTheQuestionnaireIsWhereTheAnswersAreKeptOnceItIsDrawn() throws Exception {
        Shelf shelf = new Shelf("complications-new-set", BLANK);
        List<String> first = new ArrayList<>();
        List<String> second = new ArrayList<>();
        Node[] cards = new Node[2];
        onFx(() -> {
            cards[0] = questionnaire(shelf, BLANK, new ArrayList<>());
            cards[1] = answers(shelf, shelf.set(), first);
            choose(cards[0], "questionnaire-shock-yes");
            shelf.made = () -> drawn(shelf, "questionnaire-answers id=second-patient", shelf.set(), second);
            Label another = node(cards[0], "questionnaire-complications-new-set-new-answers");
            another.getOnMouseClicked().handle(click());
            return null;
        });
        settle();
        List<Object> seen = onFx(() -> {
            ChoiceBox<?> keptIn = node(cards[0], "questionnaire-complications-new-set-kept-in");
            List<Object> found = new ArrayList<>();
            found.add(String.valueOf(keptIn.getValue()));
            found.add(((Label) cards[0].lookup(".questionnaire-new-answers-said")).getText());
            // the new set contains no answer, so the questionnaire shows none
            found.add(selected(cards[0], "questionnaire-shock-yes"));
            choose(cards[0], "questionnaire-bleeding-no");
            return found;
        });

        assertEquals(List.of("The first patient · second-patient", "Answers to Complications 2 is a new document.", false), seen);
        assertEquals(1, first.size(), "the first set keeps the answer it was given, and takes no more");
        assertEquals(List.of("""
                questionnaire: "Complications" document=6f1c2c1e-9a0b-4c57-8d3e-2b7a4f5e6d10 block=complications-new-set
                  entry: bleeding
                    answer = No"""), second);
        assertNotNull(shelf.madeNode);
    }

    @Test
    void aQuestionnaireWhoseAnswersAreKeptInASetShowsItsQuestionsUntilAPersonChoosesWhatToSee() throws Exception {
        Shelf shelf = new Shelf("complications-questions", BLANK);
        List<Object> seen = onFx(() -> {
            Node questionnaire = questionnaire(shelf, BLANK, new ArrayList<>());
            List<Object> found = new ArrayList<>();
            found.add(selected(questionnaire, "questionnaire-show-statements"));
            Node set = answers(shelf, shelf.set(), new ArrayList<>());
            found.add(selected(questionnaire, "questionnaire-show-questions"));
            found.add(selected(set, "answers-show-statements"));
            return found;
        });

        assertEquals(List.of(true, true, true), seen, "the questions in one document, the statements in the other");
    }

    @Test
    void aQuestionnaireWithAnswersOfItsOwnKeepsThemUntilAPersonChoosesTheSet() throws Exception {
        Shelf shelf = new Shelf("complications-chosen", ANSWERED);
        List<String> questionnaireRewrites = new ArrayList<>();
        List<String> setRewrites = new ArrayList<>();
        List<Object> seen = onFx(() -> {
            Node questionnaire = questionnaire(shelf, ANSWERED, questionnaireRewrites);
            Node set = answers(shelf, shelf.set(), setRewrites);
            ChoiceBox<Object> keptIn = node(questionnaire, "questionnaire-complications-chosen-kept-in");
            List<Object> found = new ArrayList<>();
            found.add(keptIn.getParent().isVisible() + " " + keptIn.getValue());
            choose(questionnaire, "questionnaire-shock-no");
            found.add(questionnaireRewrites.size() + " " + setRewrites.size());
            // the person chooses the set: its answers are shown, and it takes the answers given from then on
            keptIn.setValue(keptIn.getItems().get(1));
            found.add(selected(questionnaire, "questionnaire-bleeding-yes") + " " + selected(questionnaire, "questionnaire-shock-no"));
            choose(questionnaire, "questionnaire-bleeding-no");
            found.add(questionnaireRewrites.size() + " " + setRewrites.size());
            found.add(entriesDrawn(set));
            // and back: the questionnaire's own answers stand as they were left
            keptIn.setValue(keptIn.getItems().get(0));
            found.add(selected(questionnaire, "questionnaire-bleeding-yes") + " " + selected(questionnaire, "questionnaire-shock-no"));
            choose(questionnaire, "questionnaire-mis-c-no");
            found.add(questionnaireRewrites.size() + " " + setRewrites.size());
            return found;
        });

        assertEquals(List.of("true this block", "1 0", "false false", "1 1", List.of("bleeding"), "true true", "2 1"), seen);
        QuestionnaireText.Form own = QuestionnaireText.parse(questionnaireRewrites.getLast());
        assertEquals(Optional.of("Yes"), own.entry("bleeding").orElseThrow().answer(), "the set's answer never reached the questionnaire's text");
        assertEquals(Optional.of("No"), own.entry("mis-c").orElseThrow().answer());
    }

    @Test
    void aSetThatLeavesItsDocumentIsNoLongerWhereTheAnswersAreKept() throws Exception {
        Shelf shelf = new Shelf("complications-left", BLANK);
        List<String> questionnaireRewrites = new ArrayList<>();
        List<String> setRewrites = new ArrayList<>();
        List<Node> cards = onFx(() -> {
            Node questionnaire = questionnaire(shelf, BLANK, questionnaireRewrites);
            Node set = answers(shelf, shelf.set(), setRewrites);
            choose(questionnaire, "questionnaire-shock-yes");
            // the set's document is closed: its control leaves its scene
            ((VBox) set.getParent()).getChildren().clear();
            return List.of(questionnaire, set);
        });
        // the leaving is taken up once the reading that caused it is done
        List<Object> seen = onFx(() -> {
            Node questionnaire = cards.getFirst();
            ChoiceBox<?> keptIn = node(questionnaire, "questionnaire-complications-left-kept-in");
            List<Object> found = new ArrayList<>();
            found.add(keptIn.getParent().isVisible());
            found.add(selected(questionnaire, "questionnaire-shock-yes"));
            choose(questionnaire, "questionnaire-bleeding-yes");
            return found;
        });

        assertEquals(List.of(false, false), seen, "the answers it showed were the set's, and are not shown without it");
        assertEquals(1, setRewrites.size());
        assertEquals(1, questionnaireRewrites.size(), "with no set drawn, an answer is the questionnaire's own again");
    }

    @Test
    void aSetWhoseControlIsKeptWhileItsDocumentIsReadAgainStaysWhereTheAnswersAreKept() throws Exception {
        Shelf shelf = new Shelf("complications-kept", BLANK);
        List<String> setRewrites = new ArrayList<>();
        List<Node> cards = onFx(() -> {
            Node questionnaire = questionnaire(shelf, BLANK, new ArrayList<>());
            Node set = answers(shelf, shelf.set(), setRewrites);
            // the set's document is read again after a save: the control leaves its place and stands in it again
            VBox holder = (VBox) set.getParent();
            holder.getChildren().clear();
            holder.getChildren().add(set);
            return List.of(questionnaire, set);
        });
        List<Object> seen = onFx(() -> {
            Node questionnaire = cards.getFirst();
            ChoiceBox<?> keptIn = node(questionnaire, "questionnaire-complications-kept-kept-in");
            choose(questionnaire, "questionnaire-shock-yes");
            return List.of(keptIn.getParent().isVisible(), String.valueOf(keptIn.getValue()));
        });

        assertEquals(List.of(true, "The first patient"), seen);
        assertEquals(1, setRewrites.size());
    }

    @Test
    void aSetWhoseQuestionnaireTheKnowledgeBaseLacksSaysSoAndIsLeftAsItIs() throws Exception {
        Shelf shelf = new Shelf("complications-missing", null);
        List<String> rewrites = new ArrayList<>();
        List<Object> seen = onFx(() -> {
            Node card = answers(shelf, shelf.set("  entry: bleeding", "    answer = Yes"), rewrites);
            List<Object> found = new ArrayList<>();
            found.add(((Label) node(card, "answers-first-patient-of")).getText());
            found.add(card.lookupAll(".questionnaire-entry").size());
            found.add(card.lookup(".questionnaire-nothing-answered").isVisible());
            return found;
        });

        assertEquals(List.of("⚠ The questionnaire complications-missing of the document " + DOCUMENT
                + " is not in this knowledge base. The answers are kept as they are, and state nothing until it is.", 0, false), seen);
        assertEquals(List.of(), rewrites);
    }

    @Test
    void anAnswerToAQuestionTheQuestionnaireNoLongerAsksIsAFindingAndIsKeptWhenAnotherAnswerIsGiven() throws Exception {
        Shelf shelf = new Shelf("complications-stray", BLANK);
        List<String> rewrites = new ArrayList<>();
        List<String> seen = onFx(() -> {
            Node card = answers(shelf, shelf.set("  entry: rash", "    answer = Yes"), rewrites);
            choose(card, "answers-list-every");
            choose(card, "answers-shock-no");
            return card.lookupAll(".questionnaire-finding").stream().map(each -> ((Label) each).getText()).toList();
        });

        assertEquals(List.of("• The answers contain an answer to rash, which the questionnaire does not ask. It is kept, and states nothing."), seen);
        assertEquals(1, rewrites.size());
        assertTrue(rewrites.getFirst().endsWith("\n  entry: shock\n    answer = No\n  entry: rash\n    answer = Yes"), rewrites.getFirst());
    }

    @Test
    void aQuestionnaireThatChangedIsReadByItsSetWhenItIsDrawnAgain() throws Exception {
        Shelf shelf = new Shelf("complications-changed", BLANK);
        List<String> rewrites = new ArrayList<>();
        List<Object> seen = onFx(() -> {
            Node set = answers(shelf, shelf.set("  entry: bleeding", "    answer = Yes"), rewrites);
            choose(set, "answers-list-every");
            List<Object> found = new ArrayList<>();
            found.add(set.lookup("#answers-entry-fever") == null);
            // a question is added to the questionnaire, and its document draws its block again
            String more = BLANK + """
                      entry: "Fever?" id=fever answers=occurrence
                        topic = k:Fever[Fever] @id=386661006
                    """;
            shelf.content = more;
            questionnaire(shelf, more, new ArrayList<>());
            found.add(set.lookup("#answers-entry-fever") != null && set.lookup("#answers-entry-fever").isVisible());
            found.add(selected(set, "answers-bleeding-yes"));
            found.add(selected(set, "answers-list-every"));
            choose(set, "answers-fever-no");
            return found;
        });

        assertEquals(List.of(true, true, true, true), seen);
        assertEquals(1, rewrites.size(), "reading the questionnaire again writes nothing; the answer to the new question does");
        assertTrue(rewrites.getFirst().contains("  entry: fever\n    answer = No"), rewrites.getFirst());
    }

    @Test
    void aSetThatTakesNoEditIsNotWhereAnswersGoUnlessAPersonChoosesItAndThenNoAnswerIsTaken() throws Exception {
        Shelf shelf = new Shelf("complications-read-only", BLANK);
        List<String> questionnaireRewrites = new ArrayList<>();
        List<Object> seen = onFx(() -> {
            Node questionnaire = questionnaire(shelf, BLANK, questionnaireRewrites);
            Node set = answers(shelf, shelf.set("  entry: shock", "    answer = Yes"), null);
            ChoiceBox<Object> keptIn = node(questionnaire, "questionnaire-complications-read-only-kept-in");
            List<Object> found = new ArrayList<>();
            found.add(String.valueOf(keptIn.getValue()));
            found.add(node(set, "answers-shock-yes").getParent().isMouseTransparent());
            keptIn.setValue(keptIn.getItems().get(1));
            found.add(selected(questionnaire, "questionnaire-shock-yes"));
            found.add(node(questionnaire, "questionnaire-shock-yes").getParent().isMouseTransparent());
            found.add(node(questionnaire, "questionnaire-shock-clear").isVisible());
            keptIn.setValue(keptIn.getItems().get(0));
            found.add(node(questionnaire, "questionnaire-shock-yes").getParent().isMouseTransparent());
            return found;
        });

        assertEquals(List.of("this block", true, true, true, false, false), seen);
        assertEquals(List.of(), questionnaireRewrites);
    }

    @Test
    void aQuestionnaireOfNoStoredDocumentFollowsNoSet() throws Exception {
        Shelf shelf = new Shelf("complications-elsewhere", BLANK);
        List<Object> seen = onFx(() -> {
            // drawn under another name than its sets know it by, as a block with no id is
            Node questionnaire = drawn(shelf, "questionnaire", BLANK, new ArrayList<>());
            answers(shelf, shelf.set(), new ArrayList<>());
            return List.of(questionnaire.lookup(".questionnaire-kept-in").getParent().isVisible());
        });

        assertEquals(List.of(false), seen);
    }
}
