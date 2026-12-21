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

import dev.ikm.komet.framework.view.ViewProperties;
import dev.ikm.komet.markdown.richtext.BlockPiece;
import dev.ikm.tinkar.common.id.LongIdSet;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.application.Platform;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import jfx.incubator.scene.control.richtext.model.StyleAttributeMap;
import network.ike.komet.claude.block.Tokens;
import network.ike.komet.claude.questionnaire.ElementReference;
import network.ike.komet.claude.questionnaire.QuestionnaireAnswers;
import network.ike.komet.claude.questionnaire.QuestionnaireChecks;
import network.ike.komet.claude.questionnaire.QuestionnaireExpansions;
import network.ike.komet.claude.questionnaire.QuestionnaireExplication;
import network.ike.komet.claude.questionnaire.QuestionnaireText;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Choice;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Choices;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Entry;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Form;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Group;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Quantity;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Stated;
import network.ike.komet.claude.questionnaire.QuestionnaireWrites;
import network.ike.komet.claude.tools.GraphTools;
import network.ike.komet.document.BlockRewriter;
import network.ike.komet.document.SegmentedControl;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Desktop;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.UnaryOperator;
import java.util.concurrent.CompletableFuture;

/**
 * A {@code questionnaire} fenced block: a form drawn as questions a person answers, each answer
 * written into the block's text and, from there, into the knowledge base as an ANF statement
 * (ike-lab-documents topic {@code dev-explication-plan-forms}; a first slice of parts 14 and 15).
 *
 * <p>An entry answered by a few short choices is one segmented control; one with more or longer
 * choices is a list of radio items; one that takes a number is a field with its unit. An answer
 * is used as it is given: it is written into the block's text at once, with no button to apply
 * it, and the block's edit is a pending one that the document's Discard takes back. Beneath an
 * answer stand the ANF statements it states, one or several, each as the line an {@code anf}
 * block draws, which unfolds to the statement's tree; an answer that states nothing says so. So
 * the statements appear, change and go as the form is filled in. A switch at the head of the
 * block shows the questions alone, or every statement unfolded to all it says.
 *
 * <p>An entry that adds to another entry's statement ({@code adds=}) has no statement of its own.
 * That statement stands beneath the entry it is of, with the added fields in it. Beneath the
 * adding entry a sentence says what its answer does: the fields it adds and whose statement they
 * are in, or that nothing is written for it while that entry states no statement. An adding
 * answer that writes a field another answer writes with another value is marked as a
 * disagreement, in both views, and is left out of the statement until one of the two changes.
 *
 * <p>A statement an answer states as not determined is a follow-up question beneath the answer,
 * in both views: its words, then Yes and No. Its answer is written into the block's text as the
 * entry's own answer is, and the statement it is about is then known; Clear beside it makes the
 * statement not determined again. A follow-up goes when the answer that raised it changes.
 *
 * <p>A reference to a data element is a chip beside what it is the element of: the form, a group,
 * an entry, a list of answers. The chip shows the element's name when the form declares it, and
 * what the form says of its record rests under the pointer. A click opens the element in its
 * registry. The questions of a group whose labels are short stand in one column, their controls
 * beside them; a long question takes the width of its row, and its control stands beneath it.
 * A few short choices are one segmented control; more of them, or longer ones, are radio buttons,
 * side by side and wrapping when each is short, one beneath another when any is long.
 *
 * <p>The answers are read against the knowledge base's hierarchy ({@link QuestionnaireChecks}):
 * where one entry's topic is a kind of another's, two answers that cannot both hold are marked
 * beneath both, and an answer that follows from another is named beneath the entry it is for.
 *
 * <p>A questionnaire keeps its answers in its own text, or apart from it. A
 * {@code questionnaire-answers} block is one set of answers to a questionnaire of its own document
 * or of another ({@link QuestionnaireAnswers}), and this renderer draws it too: the questionnaire
 * it names is read from the knowledge base, the set's answers are read against it, and the
 * questions that are answered stand with the statements their answers state. Its switch shows
 * those statements as lines or whole, or every question of the questionnaire, to answer there.
 * While a set of answers is drawn, the questionnaire it answers shows the set's answers and takes
 * answers for it: an answer given in the questionnaire is written into the set's block, in the
 * set's document, and the statements it states are written about that block and appear there as
 * the answer is given ({@link AnswerSets}). A questionnaire with several sets drawn, or with
 * answers of its own, says where its answers are kept and lets a person choose.
 *
 * <p>Parsing is string work, done when the block is rendered to decide whether it is a form; the
 * control is built on the JavaFX application thread. A block that is not one form declines, and
 * is shown as its text.
 */
final class QuestionnaireBlockRenderer implements network.ike.komet.document.StructuredBlockKind.FenceRenderer {

    private static final Logger LOG = LoggerFactory.getLogger(QuestionnaireBlockRenderer.class);

    /** The most choices one segmented control has. */
    private static final int MOST_SEGMENTS = 5;
    /** The most letters the choices of one segmented control have together. */
    private static final int MOST_SEGMENT_LETTERS = 44;
    /** The longest choice, in letters, of a list whose choices stand side by side and wrap; a longer one makes the list a column. */
    private static final int LONGEST_WRAPPED_CHOICE = 30;
    /** The longest question, in letters, that stands in a column beside its control; a longer one takes the row's width. */
    private static final int LONGEST_COLUMN_QUESTION = 34;

    /** The key a chip keeps what it says under its pointer by, for a reader that cannot rest a pointer on it. */
    static final String ELEMENT_SAYS = "questionnaire-element-says";

    private static final String INK = "#282040";
    private static final String MUTED = "#666";
    private static final String SLATE = "#34465f";
    private static final String WARNING = "#a33";

    /** What stands beneath the questions. */
    enum Show {
        /** The questions and their answers alone. */
        QUESTIONS("Questions", "The questions and their answers"),
        /** Beneath each answer, each statement it states, as a line that unfolds. */
        STATEMENTS("Statements", "Beneath each answer, the ANF statements it states, each as a line that unfolds"),
        /** Beneath each answer, each statement it states, unfolded to all it says. */
        WHOLE("Whole statements", "Beneath each answer, the ANF statements it states, each unfolded to all it says");

        private final String label;
        private final String tip;

        Show(String label, String tip) {
            this.label = label;
            this.tip = tip;
        }

        /** @return true when the statements stand beneath the answers, as lines or whole */
        boolean statements() {
            return this != QUESTIONS;
        }
    }

    /** How a set of answers lists its statements. */
    enum Listing {
        /** Each answered question, with its answer, and beneath it the statements that came from it. */
        QUESTION("By question", "Each answered question with its answer, and beneath it the ANF statements that came from it"),
        /** The statements alone, in the order of the questions they came from. */
        ALONE("Statements alone", "The ANF statements alone, in the order of the questions they came from"),
        /** Every question of the questionnaire, answered or not, each with the statements that came from it. */
        EVERY("Every question", "Every question of the questionnaire, to answer here, each with the ANF statements that came from it");

        private final String label;
        private final String tip;

        Listing(String label, String tip) {
            this.label = label;
            this.tip = tip;
        }
    }

    /**
     * One thing beneath an answered question: a statement the answer states, or an additional
     * question it raises.
     *
     * @param question whether it is an additional question; a statement otherwise
     * @param name     the statement's name, which is also the name of the additional question that settles it
     * @param beneath  for a statement: whether it stands beneath an additional question, as what came from that question
     * @param depth    how many additional questions it stands within: none for a question the answer itself raised,
     *                 one for a question the answer to that one raised
     */
    record Placed(boolean question, String name, boolean beneath, int depth) {
        /** Something the answer itself raised, within no additional question. */
        Placed(boolean question, String name, boolean beneath) {
            this(question, name, beneath, 0);
        }
    }

    /**
     * What stands beneath an answered question, in order, so that each statement stands with the
     * question it came from: first the statements the answer itself makes known, then each
     * additional question with, beneath it, the statements its answer makes known, and then the
     * questions that answer raised in its turn, each with its own. A statement came from the
     * question of its own name, or else from the nearest question it is named within, as
     * {@code whole/member} is named within {@code whole}. With the statements alone, they stand
     * in the order the answer states them, and no question is listed.
     *
     * @param stated     the names of the statements the answer states, in order
     * @param questions  the names of the additional questions the answer raises, in order, each
     *                   after the question whose answer raised it
     * @param statements whether statements are shown
     * @param alone      whether the statements are listed alone, with no question
     * @return what is drawn, in order
     */
    static List<Placed> placed(List<String> stated, List<String> questions, boolean statements, boolean alone) {
        List<Placed> order = new ArrayList<>();
        if (statements) {
            for (String each : stated) {
                if (alone || from(each, questions).isEmpty()) {
                    order.add(new Placed(false, each, false));
                }
            }
        }
        if (!alone) {
            for (String question : questions) {
                int depth = 0;
                for (Optional<String> above = above(question).flatMap(name -> from(name, questions)); above.isPresent();
                     above = above(above.get()).flatMap(name -> from(name, questions))) {
                    depth++;
                }
                order.add(new Placed(true, question, false, depth));
                if (statements) {
                    for (String each : stated) {
                        if (from(each, questions).equals(Optional.of(question))) {
                            order.add(new Placed(false, each, true, depth));
                        }
                    }
                }
            }
        }
        return order;
    }

    /** The additional question a statement came from: the one of its name, else the nearest one it is named within. */
    private static Optional<String> from(String name, List<String> questions) {
        for (Optional<String> at = Optional.of(name); at.isPresent(); at = above(at.get())) {
            if (questions.contains(at.get())) {
                return at;
            }
        }
        return Optional.empty();
    }

    /** The name a statement's name is within, as {@code whole} for {@code whole/member}; empty for a name within none. */
    private static Optional<String> above(String name) {
        int at = name.lastIndexOf(QuestionnaireExplication.WITHIN);
        return at < 0 ? Optional.empty() : Optional.of(name.substring(0, at));
    }

    private final ViewCalculator viewCalc;
    private final ViewProperties viewProperties;
    private final double base;
    private final ProfileBlocks context;
    private BlockRewriter rewriter;
    /** The stored block this renderer draws, by which its statements take their identities; empty for a block that is not a stored document's. */
    private OptionalLong element = OptionalLong.empty();
    /** How a form's questions about Complex Concepts are given their expansions: from the knowledge base, under this renderer's view. */
    private UnaryOperator<Form> expansions;
    /** How a questionnaire and the sets of answers to it find each other: in the knowledge base. */
    private QuestionnairePlaces.Places places = QuestionnairePlaces.STORE;

    /**
     * What each block last showed beneath its questions, by its element's nid, while Komet runs: a
     * block that is drawn again, as a set of answers is when an answer reaches it from its
     * questionnaire's document, shows what the person chose. Never saved.
     */
    private static final Map<Long, Show> SHOWN = new java.util.concurrent.ConcurrentHashMap<>();
    /** How each set of answers last listed its statements, by its element's nid, while Komet runs. Never saved. */
    private static final Map<Long, Listing> LISTED = new java.util.concurrent.ConcurrentHashMap<>();
    /**
     * Where each questionnaire's answers are kept, as a person chose it, while Komet runs: the
     * name of a set of answers, or the empty name for the questionnaire's own block. Never saved.
     */
    private static final Map<AnswerSets.Key, String> KEPT = new java.util.concurrent.ConcurrentHashMap<>();

    QuestionnaireBlockRenderer(ViewCalculator viewCalc, ViewProperties viewProperties, double base, ProfileBlocks context) {
        this.expansions = form -> QuestionnaireExpansions.expand(form, viewCalc);
        this.viewCalc = viewCalc;
        this.viewProperties = viewProperties;
        this.base = base;
        this.context = context == null ? new ProfileBlocks() : context;
    }

    /**
     * Says how the forms this renderer draws are expanded, in place of reading the specifications
     * of their Complex Concepts from the knowledge base.
     *
     * @param expansions gives a form's entries their expansions
     */
    void setExpansions(UnaryOperator<Form> expansions) {
        this.expansions = Objects.requireNonNull(expansions, "expansions");
    }

    /**
     * Says how a questionnaire and the sets of answers to it find each other, in place of reading
     * the knowledge base's documents.
     *
     * @param places finds the blocks
     */
    void setPlaces(QuestionnairePlaces.Places places) {
        this.places = Objects.requireNonNull(places, "places");
    }

    /**
     * Says which stored block this renderer draws, so the statements its answers state are known
     * by the identities the knowledge base gives them.
     *
     * @param element the stored block's nid, or empty
     */
    void setElement(OptionalLong element) {
        this.element = element == null ? OptionalLong.empty() : element;
    }

    /** Where an answer goes when it is written back to the document; null shows the form and takes no answer. */
    @Override
    public void setRewriter(BlockRewriter rewriter) {
        this.rewriter = rewriter;
    }

    @Override
    public List<BlockPiece> render(String info, String literal, StyleAttributeMap baseStyle) {
        String body = literal == null ? "" : literal;
        if (QuestionnaireAnswers.isTagged(info)) {
            QuestionnaireAnswers.Answers answers = QuestionnaireAnswers.parse(body);
            // a block that names no questionnaire is not a set of answers, and is shown as its text
            if (answers.block().isEmpty() && answers.given().isEmpty()) {
                return List.of();
            }
            return List.of(new BlockPiece(() -> new Card(info, body, true).column, body.stripTrailing()));
        }
        if (!QuestionnaireText.isTagged(info)) {
            return List.of();
        }
        if (QuestionnaireText.parse(body).items().isEmpty()) {
            return List.of();
        }
        return List.of(new BlockPiece(() -> new Card(info, body, false).column, body.stripTrailing()));
    }

    /** The block's {@code id=}, by which its statements are named; empty when it has none. */
    static String idOf(String info) {
        for (String word : Tokens.words(info == null ? "" : info.replace(',', ' '))) {
            if (word.startsWith("id=")) {
                return Tokens.unquote(word.substring(3));
            }
        }
        return "";
    }

    /** The name a document's other blocks know an entry's statement by: the block's id, then the entry's. */
    static String statementName(String blockId, String entry) {
        return blockId.isEmpty() ? entry : blockId + "-" + entry;
    }

    /**
     * The name a document's other blocks know a statement of an answer by: the block's id, the
     * entry's, and for a further statement of the answer its own name within its choice.
     *
     * @param blockId the block's id; empty when it has none
     * @param entry   the entry's name
     * @param name    the further statement's name; empty for the entry's own statement
     * @return the name
     */
    static String statementName(String blockId, String entry, String name) {
        // a statement raised for another is named within it, as whole/member: an id has no slash
        return statementName(blockId, name.isEmpty() ? entry : entry + "-" + name.replace(QuestionnaireExplication.WITHIN, "-"));
    }

    // ── The card (JavaFX application thread) ────────────────────────────

    /** Where a questionnaire's answers may be kept: its own block, or a set of answers that is drawn. */
    private record Keeper(String name, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    /**
     * One rendering of a block: a questionnaire as it stands, or a set of answers read against the
     * questionnaire it answers, and a row for each entry.
     */
    private final class Card implements AnswerSets.Drawn {
        final String info;
        final String blockId;
        /** True for a set of answers kept apart from its questionnaire; false for a questionnaire. */
        final boolean apart;
        /** What the ids of the card's nodes begin with: a questionnaire's, or those of a set of answers. */
        final String stem;
        final VBox column = new VBox(4);
        final VBox findings = new VBox(1);
        final Label nothing;
        final Map<String, Row> rows = new LinkedHashMap<>();
        /** Each group's box with the names of its entries: a group none of whose entries is drawn is not drawn. */
        final Map<Node, List<String>> groups = new LinkedHashMap<>();
        /** The block's own content: a questionnaire with the answers it keeps itself, or a set of answers. */
        String own;
        /** The questionnaire's content as it is drawn, each answer written into it. */
        String current;
        Form form;
        Show show;
        /** The statements this card unfolded to show them whole, by name: folded again when the switch leaves that. */
        final java.util.Set<String> unfolded = new java.util.HashSet<>();

        /** A set of answers: the answers, as the card now has them. */
        QuestionnaireAnswers.Answers answers;
        /** A set of answers: the questionnaire it names, as it was last read; empty when the knowledge base lacks it. */
        Optional<QuestionnairePlaces.Found> named = Optional.empty();
        /** A set of answers: what it contains that its questionnaire does not ask. */
        List<String> strays = List.of();
        /** A set of answers: the title of its own document. */
        final String where;

        /** A questionnaire: the name its sets of answers know it by; empty for one that no set can name. */
        Optional<AnswerSets.Key> key = Optional.empty();
        /** A questionnaire: the set whose answers it shows and takes; null when it keeps its answers itself. */
        AnswerSets.Drawn kept;
        HBox keeperRow;
        ChoiceBox<Keeper> keeper;
        /** A questionnaire: what became of the last new set of answers a person asked for. */
        Label started;
        /** The switch between what the card shows. */
        SegmentedControl<Show> shownSwitch;
        /** A set of answers: how its statements are listed. */
        Listing listing = Listing.QUESTION;
        /** The heading of each group, which is not drawn where the statements stand alone. */
        final Map<Node, Node> headings = new HashMap<>();
        /** A questionnaire: the sets that were drawn when a person asked for a new one; null when none is awaited. */
        java.util.Set<String> before;
        /** Set while the chooser is given the place the answers are kept, so that is not taken for a person's choice. */
        boolean choosing;
        /** Held here, since the list of what is drawn holds them weakly. */
        final Runnable setsChanged = this::follow;
        final Runnable questionnaireChanged = this::readQuestionnaire;

        Card(String info, String body, boolean apart) {
            this.info = info;
            this.blockId = idOf(info);
            this.apart = apart;
            this.stem = apart ? "answers" : "questionnaire";
            this.own = body;
            this.where = apart ? places.where(element) : "";
            Show remembered = element.isPresent() ? SHOWN.get(element.getAsLong()) : null;
            this.show = remembered != null && shows().contains(remembered) ? remembered : Show.STATEMENTS;
            if (apart && element.isPresent()) {
                this.listing = LISTED.getOrDefault(element.getAsLong(), Listing.QUESTION);
            }
            this.nothing = small("No question is answered yet. Answer the questionnaire, or choose Every question to answer here.", MUTED);
            nothing.getStyleClass().add("questionnaire-nothing-answered");
            column.getStyleClass().add("questionnaire-block");
            if (apart) {
                column.getStyleClass().add("questionnaire-answers-block");
            }
            column.setId(blockId.isEmpty() ? null : stem + "-" + blockId);
            column.setCursor(Cursor.DEFAULT);
            column.setFillWidth(true);
            column.setPadding(new Insets(4, 0, 6, 0));
            if (apart) {
                answers = QuestionnaireAnswers.parse(body);
                readQuestionnaire();
            } else {
                current = body;
                form = read(body);
                key = places.questionnaire(element, blockId);
                build();
            }
            // while it stands in a scene, a set of answers is listed for its questionnaire, and a questionnaire follows its sets
            column.sceneProperty().subscribe(scene -> {
                if (scene == null) {
                    if (this.apart && named.isPresent()) {
                        AnswerSets.left(this);
                    }
                } else if (this.apart) {
                    named.ifPresent(found -> {
                        AnswerSets.followQuestionnaire(found.key(), questionnaireChanged);
                        AnswerSets.drawn(this);
                    });
                } else {
                    key.ifPresent(mine -> {
                        AnswerSets.follow(mine, setsChanged);
                        follow();
                        AnswerSets.questionnaireDrawn(mine);
                    });
                }
            });
            // a block is read again once its answer is saved and its statements written: the statements may have their identities now
            column.parentProperty().subscribe(parent -> {
                if (parent != null) {
                    refresh();
                }
            });
        }

        /** What the card's switch offers: a set of answers has no view of the questions alone, and offers every question instead. */
        private List<Show> shows() {
            return apart ? List.of(Show.STATEMENTS, Show.WHOLE) : List.of(Show.QUESTIONS, Show.STATEMENTS, Show.WHOLE);
        }

        /**
         * Draws the header and a row for each entry of the questionnaire as it was read: when the
         * card is made, and when the questionnaire a set of answers names was read again.
         */
        private void build() {
            rows.clear();
            groups.clear();
            headings.clear();
            List<Node> drawn = new ArrayList<>();
            drawn.add(header());
            for (QuestionnaireText.Item item : form.items()) {
                switch (item) {
                    case Entry entry -> drawn.add(row(entry, false, false).box);
                    case Group group -> drawn.add(group(group));
                }
            }
            drawn.add(nothing);
            drawn.add(findings);
            column.getChildren().setAll(drawn);
            refresh();
        }

        /** The form's title, what it was taken from, the switch that shows the statements, and where the answers are kept. */
        private Node header() {
            Label title = new Label(form.title().isBlank() && apart ? answers.title() : form.title());
            title.getStyleClass().add("questionnaire-title");
            title.setFont(Font.font(null, FontWeight.BOLD, base * 1.05));
            title.setTextFill(Color.web(INK));
            title.setWrapText(true);
            WrappedRow titled = new WrappedRow(8, 2);
            List<Node> pieces = new ArrayList<>(List.of(title));
            form.source().ifPresent(source -> pieces.add(chip(form, source, ElementReference.Target.FORM)));
            titled.show(null, pieces);
            HBox.setHgrow(titled, Priority.ALWAYS);
            SegmentedControl<Show> shown = new SegmentedControl<>(shows(), each -> each.label, each -> each.tip,
                    each -> stem + "-show-" + each.name().toLowerCase(java.util.Locale.ROOT)).light(base * 0.8);
            shown.select(show);
            shownSwitch = shown;
            // the switch keeps its words whole: a long title wraps beside it instead
            shown.setMinWidth(Region.USE_PREF_SIZE);
            shown.valueProperty().subscribe(value -> {
                if (value != null && value != show) {
                    if (show == Show.WHOLE) {
                        // what the switch unfolded it folds again; a statement a person unfolded stays as they left it
                        unfolded.forEach(name -> context.setStatementOpen(name, false));
                        unfolded.clear();
                    }
                    show = value;
                    element.ifPresent(block -> SHOWN.put(block, value));
                    refresh();
                }
            });
            HBox top = new HBox(8, titled, shown);
            top.setAlignment(Pos.TOP_LEFT);
            VBox header = new VBox(2, top);
            header.setPadding(new Insets(0, 0, 2, 0));
            if (apart) {
                header.getChildren().add(answered());
                // the statements stand with the questions they came from, or alone
                SegmentedControl<Listing> listed = new SegmentedControl<>(List.of(Listing.values()), each -> each.label, each -> each.tip,
                        each -> stem + "-list-" + each.name().toLowerCase(java.util.Locale.ROOT)).light(base * 0.8);
                listed.select(listing);
                listed.setMinWidth(Region.USE_PREF_SIZE);
                listed.valueProperty().subscribe(value -> {
                    if (value != null && value != listing) {
                        listing = value;
                        element.ifPresent(block -> LISTED.put(block, value));
                        refresh();
                    }
                });
                HBox row = new HBox(listed);
                row.setAlignment(Pos.CENTER_LEFT);
                row.setPadding(new Insets(2, 0, 0, 0));
                header.getChildren().add(row);
            } else {
                header.getChildren().add(keeper());
            }
            return header;
        }

        /** Beneath a set's title: which questionnaire it answers, or that the knowledge base does not contain it. */
        private Node answered() {
            String block = answers.block().isEmpty() ? "it names" : answers.block();
            Label said;
            if (named.isEmpty()) {
                said = small("⚠ The questionnaire " + block + (answers.document().isPresent()
                        ? " of the document " + answers.document().get() : " of this document")
                        + " is not in this knowledge base. The answers are kept as they are, and state nothing until it is.", WARNING);
            } else if (answers.document().isEmpty()) {
                said = small("Answers to the questionnaire " + block + " of this document.", MUTED);
            } else {
                String in = named.get().where().isBlank() ? "another document" : "“" + named.get().where() + "”";
                said = small("Answers to the questionnaire " + block + " of " + in + ".", MUTED);
            }
            said.getStyleClass().add("questionnaire-answers-of");
            said.setId(blockId.isEmpty() ? null : stem + "-" + blockId + "-of");
            return said;
        }

        /** Beneath a questionnaire's title: where its answers are kept, once a set of answers to it is drawn. */
        private Node keeper() {
            Label words = small("Answers are kept in", MUTED);
            words.setMinWidth(Region.USE_PREF_SIZE);
            keeper = new ChoiceBox<>();
            keeper.setId(blockId.isEmpty() ? null : stem + "-" + blockId + "-kept-in");
            keeper.getStyleClass().add("questionnaire-kept-in");
            keeper.setStyle("-fx-font-size: " + Math.round(base * 0.85) + "px;");
            keeper.setTooltip(new Tooltip("Where the answers given here are written: in this block, or in a set of answers to this"
                    + " questionnaire that is open"));
            keeper.valueProperty().subscribe(chosen -> {
                if (!choosing && chosen != null && key.isPresent()) {
                    KEPT.put(key.get(), chosen.name());
                    follow();
                }
            });
            keeperRow = new HBox(6, words, keeper);
            keeperRow.setAlignment(Pos.CENTER_LEFT);
            keeperRow.setVisible(false);
            keeperRow.setManaged(false);
            VBox holder = new VBox(1, keeperRow);
            // a set of answers is a document of its own: only where a person edits, in a knowledge base
            if (rewriter != null && key.isPresent()) {
                Label another = small("New set of answers", SLATE);
                another.setId(blockId.isEmpty() ? null : stem + "-" + blockId + "-new-answers");
                another.getStyleClass().add("questionnaire-new-answers");
                another.setUnderline(true);
                another.setCursor(Cursor.HAND);
                Tooltip.install(another, new Tooltip("Make a document of its own that keeps one set of answers to this questionnaire,"
                        + " with the ANF statements they state, and show it beside this one"));
                started = small("", MUTED);
                started.getStyleClass().add("questionnaire-new-answers-said");
                started.setVisible(false);
                started.setManaged(false);
                another.setOnMouseClicked(e -> {
                    e.consume();
                    said("Writing a new set of answers in the knowledge base \u2026");
                    // the set this makes is where the answers are kept from then on: it was asked for here
                    java.util.Set<String> drawn = new java.util.HashSet<>();
                    AnswerSets.of(key.get()).forEach(each -> drawn.add(each.name()));
                    before = drawn;
                    places.newAnswers(element, blockId, form.title(), viewCalc,
                                    viewProperties == null ? null : viewProperties.nodeView().editCoordinate().toEditCoordinateRecord())
                            .whenComplete((started, failure) -> Platform.runLater(() -> {
                                if (failure != null || !started.made()) {
                                    before = null;
                                }
                                said(failure != null ? String.valueOf(failure.getMessage()) : started.said());
                                follow();
                            }));
                });
                holder.getChildren().addAll(another, started);
            }
            return holder;
        }

        /** Says what became of a new set of answers, beneath the control that asked for it. */
        private void said(String sentence) {
            started.setText(sentence);
            started.setVisible(!sentence.isBlank());
            started.setManaged(!sentence.isBlank());
        }

        /** A group: what its entries are asked under, then the entries, each question in a column of one width. */
        private Node group(Group group) {
            Label heading = new Label(group.label());
            heading.getStyleClass().add("questionnaire-group");
            heading.setFont(Font.font(null, FontWeight.BOLD, base * 0.95));
            heading.setTextFill(Color.web(INK));
            heading.setWrapText(true);
            WrappedRow stemRow = new WrappedRow(8, 2);
            List<Node> pieces = new ArrayList<>(List.of(heading));
            group.element().ifPresent(reference -> pieces.add(chip(form, reference, ElementReference.Target.ELEMENT)));
            // the element a shared list of answers is the values of is named once, here, not on every row
            List<String> lists = new ArrayList<>();
            for (Entry entry : group.entries()) {
                if (entry.answering() instanceof Choices offered && offered.element().isPresent()
                        && !lists.contains(offered.element().get())) {
                    lists.add(offered.element().get());
                }
            }
            for (String reference : lists) {
                pieces.add(chip(form, reference, ElementReference.Target.ELEMENT));
            }
            stemRow.show(null, pieces);
            VBox box = new VBox(3, stemRow);
            box.setPadding(new Insets(4, 0, 0, 0));
            boolean aligned = group.entries().stream().allMatch(entry -> entry.label().length() <= LONGEST_COLUMN_QUESTION);
            for (Entry entry : group.entries()) {
                box.getChildren().add(row(entry, true, aligned).box);
            }
            groups.put(box, group.entries().stream().map(Entry::id).toList());
            headings.put(box, stemRow);
            return box;
        }

        private Row row(Entry entry, boolean grouped, boolean aligned) {
            Row row = new Row(entry, grouped, aligned);
            rows.put(entry.id(), row);
            return row;
        }

        /**
         * Sets an entry's answer: into the questionnaire's content, which is read again since its
         * lines have moved, and out to where the answers are kept.
         */
        void answer(String id, Optional<String> answer) {
            Optional<Entry> entry = form.entry(id);
            if (entry.isEmpty() || entry.get().answer().equals(answer)) {
                return;
            }
            change(QuestionnaireText.withAnswer(current, entry.get(), answer));
        }

        /**
         * Answers one follow-up question of an entry, or takes its answer away: the answer is written
         * into the questionnaire's content beneath the entry's own, and the statement it is about becomes known.
         *
         * @param id     the entry's name
         * @param name   the name of the statement the question is about
         * @param answer the answer; empty to leave the statement not determined
         */
        void followUp(String id, String name, Optional<QuestionnaireText.Settled> answer) {
            Optional<Entry> entry = form.entry(id);
            if (entry.isEmpty() || entry.get().settled(name).equals(answer)) {
                return;
            }
            change(QuestionnaireText.withFollowUp(current, entry.get(), name, answer));
        }

        /**
         * Takes the questionnaire's content as an answer left it: shows it, and keeps the answers
         * where they are kept. A questionnaire that keeps its own writes its block's text; one that
         * shows a set of answers hands them to the set, whose own control writes them into its own
         * document; a set of answers writes its block's text and tells the questionnaires that show it.
         */
        private void change(String after) {
            String before = current;
            if (after.equals(before)) {
                return;
            }
            current = after;
            form = read(current);
            refresh();
            if (apart) {
                keep();
            } else if (kept != null) {
                kept.take(current);
            } else {
                own = current;
                if (rewriter != null) {
                    rewriter.rewrite(info, before, info, current);
                }
            }
        }

        /** Whether an answer given in this card is taken: where the answers are kept is a block a person may edit. */
        /** @return whether this is a set of answers that lists its statements alone, with no question */
        boolean alone() {
            return apart && listing == Listing.ALONE;
        }

        boolean takesAnswersHere() {
            return apart ? takesAnswers() : kept != null ? kept.takesAnswers() : rewriter != null;
        }

        // ── a set of answers ────────────────────────────────────────────

        /**
         * Finds the questionnaire a set of answers names, and reads the answers against it as it now
         * is. Nothing is drawn again when the questionnaire is as it was last read.
         */
        private void readQuestionnaire() {
            Optional<QuestionnairePlaces.Found> found = places.questionnaireOf(answers, element);
            if (form != null && found.map(QuestionnairePlaces.Found::content).equals(named.map(QuestionnairePlaces.Found::content))) {
                return;
            }
            boolean listed = named.isPresent();
            named = found;
            merge();
            build();
            if (!listed && found.isPresent() && showing()) {
                AnswerSets.followQuestionnaire(found.get().key(), questionnaireChanged);
                AnswerSets.drawn(this);
            }
        }

        /** Reads a set's answers against its questionnaire: the questionnaire's content with these answers in it. */
        private void merge() {
            if (named.isPresent()) {
                QuestionnaireAnswers.Merged merged = QuestionnaireAnswers.merge(named.get().content(), answers);
                current = merged.content();
                strays = merged.notes();
                form = read(current);
            } else {
                current = "";
                strays = List.of();
                form = new Form(answers.title(), Optional.empty(), List.of(), List.of(), List.of());
            }
        }

        /**
         * Writes a set's answers, as the questionnaire's content now contains them, into the set's own
         * block, and tells the questionnaires that show them.
         */
        private void keep() {
            String was = own;
            QuestionnaireAnswers.Answers taken = QuestionnaireAnswers.taken(current, answers);
            boolean same = QuestionnaireAnswers.write(taken).equals(QuestionnaireAnswers.write(answers));
            answers = taken;
            if (same) {
                return;
            }
            own = QuestionnaireAnswers.write(answers);
            if (rewriter != null) {
                rewriter.rewrite(info, was, info, own);
            }
            if (named.isPresent()) {
                AnswerSets.changed(this);
            }
        }

        @Override
        public AnswerSets.Key questionnaire() {
            return named.map(QuestionnairePlaces.Found::key).orElse(null);
        }

        @Override
        public String name() {
            return element.isPresent() ? Long.toString(element.getAsLong()) : blockId;
        }

        @Override
        public String blockId() {
            return blockId;
        }

        @Override
        public OptionalLong block() {
            return element;
        }

        @Override
        public String where() {
            return where.isBlank() ? (blockId.isEmpty() ? "a set of answers" : blockId) : where;
        }

        @Override
        public QuestionnaireAnswers.Answers answers() {
            return answers;
        }

        @Override
        public boolean takesAnswers() {
            return rewriter != null && named.isPresent();
        }

        @Override
        public boolean showing() {
            javafx.scene.Scene scene = column.getScene();
            return scene != null && (scene.getWindow() == null || scene.getWindow().isShowing());
        }

        /** An answer given in the questionnaire's own control: the set takes it, shows it and writes it into its block. */
        @Override
        public void take(String content) {
            QuestionnaireAnswers.Answers taken = QuestionnaireAnswers.taken(content, answers);
            if (QuestionnaireAnswers.write(taken).equals(QuestionnaireAnswers.write(answers))) {
                return;
            }
            String was = own;
            answers = taken;
            own = QuestionnaireAnswers.write(answers);
            merge();
            refresh();
            if (rewriter != null) {
                rewriter.rewrite(info, was, info, own);
            }
            AnswerSets.changed(this);
        }

        // ── a questionnaire ─────────────────────────────────────────────

        /**
         * Shows the answers where they are kept: the questionnaire's own, or those of the set of
         * answers a person chose among the sets that are drawn. With no choice made, a
         * questionnaire that contains no answer of its own shows the one set that is drawn, when
         * that set takes answers.
         */
        private void follow() {
            if (key.isEmpty()) {
                return;
            }
            List<AnswerSets.Drawn> sets = AnswerSets.of(key.get());
            if (before != null) {
                // the new set a person asked for here, once its document is drawn
                Optional<AnswerSets.Drawn> made = sets.stream().filter(each -> !before.contains(each.name()) && each.takesAnswers()).findFirst();
                if (made.isPresent()) {
                    KEPT.put(key.get(), made.get().name());
                    before = null;
                }
            }
            String chosen = KEPT.get(key.get());
            AnswerSets.Drawn next = null;
            if (chosen != null && !chosen.isEmpty()) {
                next = sets.stream().filter(each -> each.name().equals(chosen)).findFirst().orElse(null);
            }
            // the set the answers are kept in stays that while it is drawn, whatever other set is drawn beside it
            if (next == null && !"".equals(chosen) && kept != null && sets.contains(kept)) {
                next = kept;
            }
            // no choice made, or the set chosen is no longer drawn: the one set that is drawn, for a questionnaire with no answer of its own
            if (next == null && !"".equals(chosen) && sets.size() == 1 && sets.getFirst().takesAnswers()
                    && QuestionnaireText.parse(own).entries().stream().noneMatch(entry -> entry.answer().isPresent())) {
                next = sets.getFirst();
            }
            boolean moved = (kept == null) != (next == null);
            kept = next;
            // a questionnaire whose answers are kept in a document of their own shows its questions, and
            // that document the statements; what a person chose to see stays as they chose it
            if (moved && (element.isEmpty() || !SHOWN.containsKey(element.getAsLong()))) {
                show = kept != null ? Show.QUESTIONS : Show.STATEMENTS;
                if (shownSwitch != null) {
                    shownSwitch.select(show);
                }
            }
            String content = kept == null ? own : QuestionnaireAnswers.merge(own, kept.answers()).content();
            if (!content.equals(current)) {
                current = content;
                form = read(current);
            }
            offer(sets);
            refresh();
        }

        /** Shows where the answers are kept, with the sets of answers that are drawn to choose among; nothing with no set drawn. */
        private void offer(List<AnswerSets.Drawn> sets) {
            if (keeper == null) {
                return;
            }
            choosing = true;
            try {
                List<Keeper> offered = new ArrayList<>();
                Keeper here = new Keeper("", "this block");
                offered.add(here);
                Keeper now = here;
                for (AnswerSets.Drawn each : sets) {
                    String label = each.where();
                    long same = sets.stream().filter(other -> other.where().equals(each.where())).count();
                    Keeper place = new Keeper(each.name(), same > 1 && !each.blockId().isEmpty() ? label + " · " + each.blockId() : label);
                    offered.add(place);
                    if (each == kept) {
                        now = place;
                    }
                }
                keeper.getItems().setAll(offered);
                keeper.setValue(now);
            } finally {
                choosing = false;
            }
            keeperRow.setVisible(!sets.isEmpty());
            keeperRow.setManaged(!sets.isEmpty());
        }

        /** The form the block's text states, each question about a Complex Concept with that concept's expansion. */
        private Form read(String content) {
            return expansions.apply(QuestionnaireText.parse(content));
        }

        /** Draws what stands beneath each entry, and the block's findings, for the form as it now is. */
        void refresh() {
            Map<String, List<QuestionnaireChecks.Note>> notes = notes();
            // a set of answers shows the questions that are answered, unless every question is asked for;
            // with the statements alone, an answer that states nothing has nothing to show
            boolean every = !apart || listing == Listing.EVERY;
            boolean alone = alone();
            int drawn = 0;
            boolean answered = false;
            for (Row row : rows.values()) {
                Optional<Entry> entry = form.entry(row.id);
                entry.ifPresent(read -> row.show(read, notes.getOrDefault(read.id(), List.of())));
                boolean has = entry.flatMap(Entry::answer).isPresent();
                answered |= has;
                boolean visible = alone ? has && !row.under.getChildren().isEmpty() : every || has;
                row.box.setVisible(visible);
                row.box.setManaged(visible);
                if (visible) {
                    drawn++;
                }
            }
            groups.forEach((box, entries) -> {
                boolean any = entries.stream().anyMatch(id -> rows.containsKey(id) && rows.get(id).box.isVisible());
                box.setVisible(any);
                box.setManaged(any);
                Node heading = headings.get(box);
                if (heading != null) {
                    heading.setVisible(!alone);
                    heading.setManaged(!alone);
                }
            });
            boolean none = apart && named.isPresent() && drawn == 0;
            nothing.setText(answered ? "The answers given state no statement."
                    : "No question is answered yet. Answer the questionnaire, or choose Every question to answer here.");
            nothing.setVisible(none);
            nothing.setManaged(none);
            List<String> found = new ArrayList<>(form.problems());
            found.addAll(QuestionnaireText.statementProblems(form));
            if (apart) {
                found.addAll(answers.problems());
                found.addAll(strays);
            }
            findings.getChildren().clear();
            if (!found.isEmpty()) {
                Label heading = small(found.size() == 1 ? "Finding" : "Findings", WARNING);
                heading.setFont(Font.font(null, FontWeight.BOLD, base * 0.85));
                findings.getChildren().add(heading);
                for (String each : found) {
                    Label finding = small("• " + each, WARNING);
                    finding.getStyleClass().add("questionnaire-finding");
                    findings.getChildren().add(finding);
                }
            }
            findings.setVisible(!found.isEmpty());
            findings.setManaged(!found.isEmpty());
        }

        /** The notes the answers give rise to, by the entry each stands beneath; none without a view. */
        private Map<String, List<QuestionnaireChecks.Note>> notes() {
            Map<String, List<QuestionnaireChecks.Note>> byEntry = new HashMap<>();
            if (viewCalc == null) {
                return byEntry;
            }
            try {
                List<QuestionnaireChecks.Asked> asked = QuestionnaireChecks.asked(form, identifier ->
                        GraphTools.resolveConcept(identifier, viewCalc).map(grounded -> OptionalLong.of(grounded.nid()))
                                .orElse(OptionalLong.empty()));
                // nid-keyed: the ancestors of each topic are asked for once in a reading
                Map<Long, LongIdSet> ancestors = new HashMap<>();
                for (QuestionnaireChecks.Note note : QuestionnaireChecks.notes(asked, (concept, other) ->
                        ancestors.computeIfAbsent(concept, viewCalc::ancestorsOf).contains(other))) {
                    byEntry.computeIfAbsent(note.entry(), entry -> new ArrayList<>()).add(note);
                }
            } catch (RuntimeException unreadable) {
                LOG.warn("The questionnaire {} could not be read against the hierarchy", blockId, unreadable);
            }
            return byEntry;
        }

        /**
         * The line of a statement an answer states, as an anf block draws it; null when it cannot be
         * drawn. A further statement is known to the document's other blocks by its entry's name
         * and then its own.
         */
        private Node statementLine(Entry entry, Stated stated) {
            if (viewCalc == null) {
                return null;
            }
            String name = statementName(blockId, entry.id(), stated.name());
            if (show == Show.WHOLE && !context.statementOpen(name)) {
                context.setStatementOpen(name, true);
                unfolded.add(name);
            }
            // the statements are about the block that keeps the answers: this one, or the set of answers this questionnaire shows
            OptionalLong about = kept != null ? kept.block() : element;
            if (about.isPresent()) {
                QuestionnaireWrites.written(about.getAsLong(), entry.id(), stated.name(), viewCalc)
                        .ifPresent(identity -> context.defineStatementIdentity(name, identity));
            }
            String statementInfo = stated.info() + " id=" + name;
            AnfBlockRenderer anf = new AnfBlockRenderer(viewCalc, viewProperties, base, context);
            anf.setShownOnly(true);
            // the statement names who it is about once, in the form's own fields: the line has no heading of its own
            anf.setGrouping(false);
            try {
                List<BlockPiece> pieces = anf.render(statementInfo, stated.body(), null);
                return pieces.isEmpty() ? null : pieces.getFirst().node().get();
            } catch (RuntimeException unreadable) {
                Label said = small("The statement could not be drawn: " + unreadable.getMessage(), WARNING);
                return said;
            }
        }

        /**
         * A statement's line with the word for how it stands among the statements of its answer
         * before it, as focus, precondition or member, or the relation another statement has to it,
         * as due to; the line alone for a statement with no such word.
         */
        private Node roled(Stated stated, Node line) {
            if (stated.word().isEmpty()) {
                return line;
            }
            Label word = small(stated.word(), SLATE);
            word.getStyleClass().add("questionnaire-role");
            word.setMinWidth(Region.USE_PREF_SIZE);
            HBox row = new HBox(6, word, line);
            row.setAlignment(Pos.TOP_LEFT);
            HBox.setHgrow(line, Priority.ALWAYS);
            return row;
        }

        /** One entry: its question, the control that answers it, and what its answer states. */
        private final class Row {
            final String id;
            final VBox box = new VBox(1);
            final VBox under = new VBox(1);
            /** The question and the control that answers it, which are not drawn where the statements stand alone. */
            final List<Node> asking = new ArrayList<>();
            final Label clear = small("Clear", SLATE);
            SegmentedControl<Choice> segments;
            ToggleGroup radios;
            final List<RadioButton> radioItems = new ArrayList<>();
            TextField number;
            /** Set while the control is given the answer the block's text has, so that is not taken for a person's answer. */
            boolean setting;
            /** Whether each control takes the keyboard when the card takes answers, as it was made. */
            final Map<Node, Boolean> traversable = new HashMap<>();

            /**
             * @param entry   the entry
             * @param grouped whether it stands in a group, beneath the group's heading
             * @param aligned whether its question stands in a column of one width, its control beside it
             */
            Row(Entry entry, boolean grouped, boolean aligned) {
                this.id = entry.id();
                box.getStyleClass().add("questionnaire-entry");
                box.setId(stem + "-entry-" + id);
                box.setPadding(new Insets(grouped ? 1 : 4, 0, 1, grouped ? base * 0.9 : 0));
                Label question = new Label(entry.label());
                question.getStyleClass().add("questionnaire-question");
                question.setFont(Font.font(base * 0.95));
                question.setTextFill(Color.web(INK));
                question.setWrapText(true);
                // what the question asks about is a permissible value of its group's element: the steward's code for it
                entry.code().ifPresent(code -> Tooltip.install(question, new Tooltip(code)));
                List<Node> pieces = new ArrayList<>();
                Node list = null;
                switch (entry.answering()) {
                    case Choices offered when asSegments(offered) -> {
                        // one width for the short questions of a group, so their controls stand in a column
                        if (aligned) {
                            question.setMinWidth(base * 17);
                            question.setPrefWidth(base * 17);
                            question.setMaxWidth(base * 17);
                        }
                        pieces.add(question);
                        pieces.add(segments(offered));
                    }
                    case Choices offered -> {
                        pieces.add(question);
                        list = radios(offered);
                    }
                    case Quantity quantity -> {
                        pieces.add(question);
                        pieces.add(number(quantity));
                    }
                }
                clear.setId(stem + "-" + id + "-clear");
                clear.setUnderline(true);
                clear.setCursor(Cursor.HAND);
                Tooltip.install(clear, new Tooltip("Take this answer away"));
                clear.setOnMouseClicked(e -> {
                    answer(id, Optional.empty());
                    e.consume();
                });
                // beside a control in the row, Clear follows the control; with the choices beneath, it follows the element
                if (list == null) {
                    pieces.add(clear);
                }
                entry.element().ifPresent(reference -> pieces.add(chip(form, reference, ElementReference.Target.ELEMENT)));
                if (!grouped && entry.answering() instanceof Choices offered) {
                    offered.element().ifPresent(reference -> pieces.add(chip(form, reference, ElementReference.Target.ELEMENT)));
                }
                if (list != null) {
                    pieces.add(clear);
                }
                WrappedRow top = new WrappedRow(8, 2);
                top.show(null, pieces);
                box.getChildren().add(top);
                asking.add(top);
                if (list != null) {
                    box.getChildren().add(list);
                    asking.add(list);
                }
                under.setPadding(new Insets(0, 0, 2, base * 0.6));
                box.getChildren().add(under);
                for (Node control : controls()) {
                    traversable.put(control, control.isFocusTraversable());
                }
            }

            /** The controls a person answers with. */
            private List<Node> controls() {
                List<Node> controls = new ArrayList<>(radioItems);
                if (segments != null) {
                    controls.add(segments);
                }
                if (number != null) {
                    controls.add(number);
                }
                return controls;
            }

            /** Whether a list of choices is few and short enough to stand as one segmented control. */
            private boolean asSegments(Choices offered) {
                int letters = offered.choices().stream().mapToInt(choice -> choice.label().length()).sum();
                return offered.choices().size() <= MOST_SEGMENTS && letters <= MOST_SEGMENT_LETTERS;
            }

            private Node segments(Choices offered) {
                segments = SegmentedControl.unanswered(offered.choices(), Choice::label, Row::tip,
                        choice -> stem + "-" + id + "-" + QuestionnaireText.slug(choice.label())).light(base * 0.85);
                segments.getStyleClass().add("questionnaire-choices");
                segments.valueProperty().subscribe(chosen -> {
                    if (!setting && chosen != null) {
                        answer(id, Optional.of(chosen.label()));
                    }
                });
                return segments;
            }

            /**
             * The choices as radio buttons: side by side, wrapping to the width they are given, when each
             * is short; one beneath another when any is long.
             */
            private Node radios(Choices offered) {
                radios = new ToggleGroup();
                boolean wrapped = offered.choices().stream().allMatch(choice -> choice.label().length() <= LONGEST_WRAPPED_CHOICE);
                Pane list = wrapped ? new FlowPane(base * 1.3, 3) : new VBox(2);
                list.getStyleClass().add("questionnaire-choices");
                list.setPadding(new Insets(1, 0, 1, base * 0.9));
                for (Choice choice : offered.choices()) {
                    RadioButton item = new RadioButton(choice.label());
                    item.setId(stem + "-" + id + "-" + QuestionnaireText.slug(choice.label()));
                    item.setUserData(choice);
                    item.setToggleGroup(radios);
                    item.setFont(Font.font(base * 0.92));
                    item.setWrapText(!wrapped);
                    if (wrapped) {
                        item.setMinWidth(Region.USE_PREF_SIZE);
                    }
                    item.setTooltip(new Tooltip(tip(choice)));
                    radioItems.add(item);
                    list.getChildren().add(item);
                }
                radios.selectedToggleProperty().subscribe(chosen -> {
                    if (!setting && chosen != null && chosen.getUserData() instanceof Choice choice) {
                        answer(id, Optional.of(choice.label()));
                    }
                });
                return list;
            }

            private Node number(Quantity quantity) {
                number = new TextField();
                number.setId(stem + "-" + id + "-number");
                number.setPrefColumnCount(6);
                number.setFont(Font.font(base * 0.92));
                Runnable take = () -> {
                    String written = number.getText() == null ? "" : number.getText().strip();
                    if (written.isEmpty()) {
                        answer(id, Optional.empty());
                    } else if (QuestionnaireText.number(written).isPresent()) {
                        answer(id, Optional.of(Tokens.number(QuestionnaireText.number(written).get())));
                    }
                    number.setStyle(written.isEmpty() || QuestionnaireText.number(written).isPresent() ? "" : "-fx-text-fill: " + WARNING + ";");
                };
                // the number is used when the person is done with it: at Return, and when the keyboard leaves the field.
                // Only a change of focus counts: the field as first made has no focus and no number yet, and taking
                // its empty text then would take away the answer the block's text already has
                number.setOnAction(e -> take.run());
                number.focusedProperty().subscribe((had, has) -> {
                    if (had && !has && !setting) {
                        take.run();
                    }
                });
                Label unit = new Label(Tokens.concept(quantity.unit()).map(Tokens.Concept::label).orElse(quantity.unit()));
                unit.setFont(Font.font(base * 0.92));
                unit.setTextFill(Color.web(INK));
                HBox field = new HBox(5, number, unit);
                field.setAlignment(Pos.CENTER_LEFT);
                return field;
            }

            /** What rests under the pointer on a choice: the code its steward gave it, and whether it states anything. */
            private static String tip(Choice choice) {
                String code = choice.code().orElse("No code");
                return choice.states().isEmpty() ? code + " · states nothing" : code;
            }

            /** Shows the entry as the form has it: its answer in its control, and beneath it what the answer states. */
            void show(Entry entry, List<QuestionnaireChecks.Note> notes) {
                setting = true;
                try {
                    Optional<String> answer = entry.answer();
                    if (segments != null && entry.answering() instanceof Choices offered) {
                        Optional<Choice> chosen = answer.flatMap(offered::choice);
                        if (chosen.isPresent()) {
                            segments.select(chosen.get());
                        } else {
                            segments.clear();
                        }
                    }
                    if (radios != null) {
                        RadioButton chosen = radioItems.stream()
                                .filter(item -> answer.isPresent() && item.getText().equals(answer.get())).findFirst().orElse(null);
                        radios.selectToggle(chosen);
                    }
                    if (number != null && !number.isFocused()) {
                        number.setText(answer.orElse(""));
                    }
                } finally {
                    setting = false;
                }
                // a card that takes no answer, where its answers are kept, shows the form as it was answered
                boolean taking = takesAnswersHere();
                for (Node control : controls()) {
                    control.setMouseTransparent(!taking);
                    control.setFocusTraversable(taking && traversable.getOrDefault(control, true));
                }
                boolean answered = entry.answer().isPresent();
                clear.setVisible(answered && taking);
                clear.setManaged(answered && taking);
                under.getChildren().clear();
                boolean alone = alone();
                for (Node each : asking) {
                    each.setVisible(!alone);
                    each.setManaged(!alone);
                }
                under.setPadding(new Insets(0, 0, 2, alone ? 0 : base * 0.6));
                // the answer's explication: the statements it states, and the additional questions it raises
                QuestionnaireExplication.Explicated explicated = QuestionnaireExplication.of(form, entry);
                List<Stated> stated = explicated.statements();
                Optional<QuestionnaireText.Addition> addition = QuestionnaireText.addition(form, entry);
                Optional<String> withheld = QuestionnaireText.withheld(form, entry);
                List<QuestionnaireText.FollowUp> questions = explicated.questions();
                // each statement stands with the question it came from: what the answer itself makes known beneath the
                // answer, and what an additional question makes known beneath that question
                List<Placed> order = addition.isPresent() ? List.of()
                        : placed(stated.stream().map(Stated::name).toList(), questions.stream().map(QuestionnaireText.FollowUp::name).toList(),
                        show.statements(), alone);
                // an answer its Complex Concept cannot state of each member says so, in both views
                if (!alone) {
                    withheld.ifPresent(why -> {
                        Label said = small("\u26a0 " + why, WARNING);
                        said.getStyleClass().add("questionnaire-withheld");
                        under.getChildren().add(said);
                    });
                }
                if (addition.isPresent()) {
                    if (!alone) {
                        adds(addition.get());
                    }
                } else if (show.statements() && !stated.isEmpty()) {
                    // the entry's own statement, then each further statement its answer states, then each its Complex Concept states
                    for (Placed each : order) {
                        if (!each.question() && !each.beneath()) {
                            place(entry, stated, each);
                        }
                    }
                } else if (show.statements() && answered && withheld.isEmpty() && !alone) {
                    Label nothing = small("This answer states nothing, so no statement is written for it.", MUTED);
                    nothing.getStyleClass().add("questionnaire-states-nothing");
                    under.getChildren().add(nothing);
                }
                if (!alone) {
                    // what the answer makes known and not which member it is true of, and then a question for each
                    // statement it leaves not determined: in both views, since they are questions
                    QuestionnaireText.unsettled(form, entry).ifPresent(said -> {
                        Label note = small((said.warning() ? "\u26a0 " : "") + said.sentence(), said.warning() ? WARNING : MUTED);
                        note.getStyleClass().add("questionnaire-unsettled");
                        under.getChildren().add(note);
                    });
                    for (Placed each : order) {
                        if (each.question()) {
                            questions.stream().filter(question -> question.name().equals(each.name())).findFirst()
                                    .ifPresent(question -> under.getChildren().add(followUp(question, each.depth())));
                        } else if (each.beneath()) {
                            place(entry, stated, each);
                        }
                    }
                    for (QuestionnaireChecks.Note note : notes) {
                        Label said = small(switch (note.kind()) {
                            case DISAGREES -> "⚠ " + note.text();
                            case FOLLOWS -> "→ " + note.text();
                        }, note.kind() == QuestionnaireChecks.Kind.DISAGREES ? WARNING : SLATE);
                        said.getStyleClass().add(note.kind() == QuestionnaireChecks.Kind.DISAGREES
                                ? "questionnaire-disagrees" : "questionnaire-follows");
                        under.getChildren().add(said);
                    }
                }
                under.setVisible(!under.getChildren().isEmpty());
                under.setManaged(!under.getChildren().isEmpty());
            }

            /** Draws one statement of the entry's answer where it is placed: beneath the answer, or beneath its additional question. */
            private void place(Entry entry, List<Stated> stated, Placed placed) {
                Optional<Stated> found = stated.stream().filter(each -> each.name().equals(placed.name())).findFirst();
                if (found.isEmpty()) {
                    return;
                }
                Node line = statementLine(entry, found.get());
                if (line == null) {
                    return;
                }
                Node drawn = roled(found.get(), line);
                if (placed.beneath()) {
                    // beneath its question, and within it
                    VBox within = new VBox(drawn);
                    within.setPadding(new Insets(0, 0, 2, base * (1.8 + 0.9 * placed.depth())));
                    within.getStyleClass().add("questionnaire-follow-up-statement");
                    drawn = within;
                }
                under.getChildren().add(drawn);
            }

            /**
             * One additional question beneath an answered entry: its words, Yes and No, and Clear once
             * it is answered. Each control has the entry's name and the statement's in its id, as
             * {@code questionnaire-entry-statement-yes}. A question the answer to another one raised
             * stands further in, beneath that one.
             *
             * @param question the question
             * @param depth    how many additional questions it stands within
             */
            private Node followUp(QuestionnaireText.FollowUp question, int depth) {
                // a question another one's answer raised is named within it, as whole/member: an id has no slash
                String stem = Card.this.stem + "-" + id + "-" + question.name().replace(QuestionnaireExplication.WITHIN, "-");
                Label words = small(question.words(), INK);
                words.getStyleClass().add("questionnaire-follow-up-question");
                SegmentedControl<QuestionnaireText.Settled> choices = SegmentedControl.unanswered(
                        List.of(QuestionnaireText.Settled.values()), QuestionnaireText.Settled::word,
                        each -> each == QuestionnaireText.Settled.YES ? "States it as present" : "States it as absent",
                        each -> stem + "-" + each.word().toLowerCase(Locale.ROOT)).light(base * 0.8);
                choices.getStyleClass().add("questionnaire-follow-up-choices");
                // long words wrap; Yes and No keep their width beside them
                words.setWrapText(true);
                choices.setMinWidth(Region.USE_PREF_SIZE);
                question.answer().ifPresent(choices::select);
                // only a change counts: the control as first made shows the answer the block's text has
                choices.valueProperty().subscribe((was, chosen) -> {
                    if (chosen != null) {
                        Card.this.followUp(id, question.name(), Optional.of(chosen));
                    }
                });
                HBox row = new HBox(6, words, choices);
                row.setAlignment(Pos.CENTER_LEFT);
                row.setPadding(new Insets(1, 0, 1, base * 0.9 * (1 + depth)));
                row.getStyleClass().add("questionnaire-follow-up");
                if (depth > 0) {
                    row.getStyleClass().add("questionnaire-follow-up-within");
                }
                row.setId(stem);
                choices.setMouseTransparent(!takesAnswersHere());
                if (question.answer().isPresent() && takesAnswersHere()) {
                    Label away = small("Clear", SLATE);
                    away.setId(stem + "-clear");
                    away.setUnderline(true);
                    away.setCursor(Cursor.HAND);
                    away.setMinWidth(Region.USE_PREF_SIZE);
                    Tooltip.install(away, new Tooltip("Take this answer away: the statement is not determined again"));
                    away.setOnMouseClicked(e -> {
                        Card.this.followUp(id, question.name(), Optional.empty());
                        e.consume();
                    });
                    row.getChildren().add(away);
                }
                return row;
            }

            /**
             * What stands beneath an answered entry that adds to another entry's statement. A
             * disagreement is shown in both views; what the answer adds, with the statements.
             */
            private void adds(QuestionnaireText.Addition addition) {
                String of = "the statement of \u201c" + addition.to().label() + "\u201d";
                switch (addition.standing()) {
                    case DISAGREES -> {
                        for (QuestionnaireText.Disagreement each : addition.disagreements()) {
                            String other = form.entry(each.with()).map(Entry::label).orElse(each.with());
                            Label said = small("\u26a0 This answer sets the " + plain(each.word()) + " of " + of + ", and the answer to \u201c"
                                    + other + "\u201d sets it to something else. It is left out of the statement until one of the two changes.",
                                    WARNING);
                            said.getStyleClass().add("questionnaire-disagrees");
                            under.getChildren().add(said);
                        }
                    }
                    case ADDED -> {
                        if (show.statements()) {
                            List<String> fields = new ArrayList<>();
                            for (QuestionnaireText.Field field : addition.fields()) {
                                fields.add(plain(field.word()) + ": "
                                        + Tokens.concept(field.value()).map(Tokens.Concept::label).orElse(field.value()));
                            }
                            Label said = small("In " + of + ": " + String.join("; ", fields) + ".", SLATE);
                            said.getStyleClass().add("questionnaire-adds");
                            under.getChildren().add(said);
                        }
                    }
                    case NO_STATEMENT -> {
                        if (show.statements()) {
                            Label said = small(addition.to().answer().isEmpty()
                                    ? "This answer adds to " + of + ", which is not answered, so nothing is written for it yet."
                                    : "This answer adds to " + of + ", whose answer states nothing, so nothing is written for it.", MUTED);
                            said.getStyleClass().add("questionnaire-states-nothing");
                            under.getChildren().add(said);
                        }
                    }
                    case ADDS_NOTHING -> {
                        if (show.statements()) {
                            Label said = small("This answer states nothing, so it adds nothing to " + of + ".", MUTED);
                            said.getStyleClass().add("questionnaire-states-nothing");
                            under.getChildren().add(said);
                        }
                    }
                }
            }
        }
    }

    /** A field's word as a person reads it: {@code specimen_type} as specimen type. */
    private static String plain(String word) {
        return word.replace('_', ' ');
    }

    /**
     * A reference to a data element or a form, as a chip that opens it in its registry: by the
     * name the form declares for it, or by its place in the registry when the form declares none.
     */
    private Node chip(Form form, String written, ElementReference.Target target) {
        ElementReference reference = ElementReference.parse(written);
        Optional<QuestionnaireText.Element> declared = form.element(written);
        Label chip = new Label(declared.map(QuestionnaireText.Element::name).filter(name -> !name.isBlank()).orElse(reference.text()));
        chip.getStyleClass().add("questionnaire-element");
        chip.setFont(Font.font(base * 0.78));
        chip.setTextFill(Color.web(SLATE));
        chip.setMinWidth(Region.USE_PREF_SIZE);
        chip.setStyle("-fx-border-color: #9aa6b8; -fx-border-radius: 8; -fx-background-radius: 8; -fx-padding: 0 6 0 6;"
                + " -fx-background-color: #f4f6f9;");
        Optional<String> url = reference.url(target);
        StringBuilder says = new StringBuilder(target == ElementReference.Target.FORM
                ? "The form this was taken from: " : "The data element this is for: ").append(reference.text());
        declared.ifPresent(element -> element.facts().forEach((fact, value) ->
                says.append('\n').append(fact.label()).append(": ").append(value)));
        url.ifPresent(address -> says.append("\nClick to open ").append(address));
        Tooltip tip = new Tooltip(says.toString());
        tip.setWrapText(true);
        tip.setMaxWidth(base * 34);
        Tooltip.install(chip, tip);
        chip.getProperties().put(ELEMENT_SAYS, says.toString());
        if (url.isPresent()) {
            chip.setCursor(Cursor.HAND);
            chip.setOnMouseClicked(e -> {
                browse(url.get());
                e.consume();
            });
        }
        return chip;
    }

    /** Opens an address in the person's browser, off the application thread. */
    private static void browse(String url) {
        CompletableFuture.runAsync(() -> {
            try {
                Desktop.getDesktop().browse(new URI(url));
            } catch (Exception e) {
                LOG.warn("Could not open {} in the browser", url, e);
            }
        });
    }

    private Label small(String text, String colour) {
        Label label = new Label(text);
        label.setFont(Font.font(base * 0.85));
        label.setTextFill(Color.web(colour));
        label.setWrapText(true);
        return label;
    }
}
