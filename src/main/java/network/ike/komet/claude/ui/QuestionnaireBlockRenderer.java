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
import javafx.scene.Cursor;
import javafx.scene.Node;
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
import network.ike.komet.claude.questionnaire.QuestionnaireChecks;
import network.ike.komet.claude.questionnaire.QuestionnaireExpansions;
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

    private final ViewCalculator viewCalc;
    private final ViewProperties viewProperties;
    private final double base;
    private final ProfileBlocks context;
    private BlockRewriter rewriter;
    /** The stored block this renderer draws, by which its statements take their identities; empty for a block that is not a stored document's. */
    private OptionalLong element = OptionalLong.empty();
    /** How a form's questions about Complex Concepts are given their expansions: from the knowledge base, under this renderer's view. */
    private UnaryOperator<Form> expansions;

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
        if (!QuestionnaireText.isTagged(info)) {
            return List.of();
        }
        String body = literal == null ? "" : literal;
        if (QuestionnaireText.parse(body).items().isEmpty()) {
            return List.of();
        }
        return List.of(new BlockPiece(() -> new Card(info, body).column, body.stripTrailing()));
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
        return statementName(blockId, name.isEmpty() ? entry : entry + "-" + name);
    }

    // ── The card (JavaFX application thread) ────────────────────────────

    /** One rendering of the block: the form as it stands, and a row for each entry. */
    private final class Card {
        final String info;
        final String blockId;
        final VBox column = new VBox(4);
        final VBox findings = new VBox(1);
        final Map<String, Row> rows = new LinkedHashMap<>();
        /** The block's content as it stands, each answer written into it. */
        String current;
        Form form;
        Show show = Show.STATEMENTS;
        /** The statements this card unfolded to show them whole, by name: folded again when the switch leaves that. */
        final java.util.Set<String> unfolded = new java.util.HashSet<>();

        Card(String info, String body) {
            this.info = info;
            this.blockId = idOf(info);
            this.current = body;
            this.form = read(body);
            column.getStyleClass().add("questionnaire-block");
            column.setId(blockId.isEmpty() ? null : "questionnaire-" + blockId);
            column.setCursor(Cursor.DEFAULT);
            column.setFillWidth(true);
            column.setPadding(new Insets(4, 0, 6, 0));
            column.getChildren().add(header());
            for (QuestionnaireText.Item item : form.items()) {
                switch (item) {
                    case Entry entry -> column.getChildren().add(row(entry, false, false).box);
                    case Group group -> column.getChildren().add(group(group));
                }
            }
            column.getChildren().add(findings);
            refresh();
            // a block is read again once its answer is saved and its statements written: the statements may have their identities now
            column.parentProperty().subscribe(parent -> {
                if (parent != null) {
                    refresh();
                }
            });
        }

        /** The form's title, what it was taken from, and the switch that shows the statements. */
        private Node header() {
            Label title = new Label(form.title());
            title.getStyleClass().add("questionnaire-title");
            title.setFont(Font.font(null, FontWeight.BOLD, base * 1.05));
            title.setTextFill(Color.web(INK));
            title.setWrapText(true);
            WrappedRow titled = new WrappedRow(8, 2);
            List<Node> pieces = new ArrayList<>(List.of(title));
            form.source().ifPresent(source -> pieces.add(chip(form, source, ElementReference.Target.FORM)));
            titled.show(null, pieces);
            HBox.setHgrow(titled, Priority.ALWAYS);
            SegmentedControl<Show> shown = new SegmentedControl<>(List.of(Show.values()), each -> each.label, each -> each.tip,
                    each -> "questionnaire-show-" + each.name().toLowerCase(java.util.Locale.ROOT)).light(base * 0.8);
            shown.select(show);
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
                    refresh();
                }
            });
            HBox header = new HBox(8, titled, shown);
            header.setAlignment(Pos.TOP_LEFT);
            header.setPadding(new Insets(0, 0, 2, 0));
            return header;
        }

        /** A group: what its entries are asked under, then the entries, each question in a column of one width. */
        private Node group(Group group) {
            Label stem = new Label(group.label());
            stem.getStyleClass().add("questionnaire-group");
            stem.setFont(Font.font(null, FontWeight.BOLD, base * 0.95));
            stem.setTextFill(Color.web(INK));
            stem.setWrapText(true);
            WrappedRow stemRow = new WrappedRow(8, 2);
            List<Node> pieces = new ArrayList<>(List.of(stem));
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
            return box;
        }

        private Row row(Entry entry, boolean grouped, boolean aligned) {
            Row row = new Row(entry, grouped, aligned);
            rows.put(entry.id(), row);
            return row;
        }

        /**
         * Sets an entry's answer: into the block's content, which is read again since its lines
         * have moved, and out to the document when the block is one a person may edit.
         */
        void answer(String id, Optional<String> answer) {
            Optional<Entry> entry = form.entry(id);
            if (entry.isEmpty() || entry.get().answer().equals(answer)) {
                return;
            }
            String before = current;
            current = QuestionnaireText.withAnswer(current, entry.get(), answer);
            form = read(current);
            refresh();
            if (rewriter != null) {
                rewriter.rewrite(info, before, info, current);
            }
        }

        /**
         * Answers one follow-up question of an entry, or takes its answer away: the answer is written
         * into the block's text beneath the entry's own, and the statement it is about becomes known.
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
            String before = current;
            String after = QuestionnaireText.withFollowUp(current, entry.get(), name, answer);
            if (after.equals(before)) {
                return;
            }
            current = after;
            form = read(current);
            refresh();
            if (rewriter != null) {
                rewriter.rewrite(info, before, info, current);
            }
        }

        /** The form the block's text states, each question about a Complex Concept with that concept's expansion. */
        private Form read(String content) {
            return expansions.apply(QuestionnaireText.parse(content));
        }

        /** Draws what stands beneath each entry, and the block's findings, for the form as it now is. */
        void refresh() {
            Map<String, List<QuestionnaireChecks.Note>> notes = notes();
            for (Row row : rows.values()) {
                form.entry(row.id).ifPresent(entry -> row.show(entry, notes.getOrDefault(entry.id(), List.of())));
            }
            List<String> found = new ArrayList<>(form.problems());
            found.addAll(QuestionnaireText.statementProblems(form));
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
            if (element.isPresent()) {
                QuestionnaireWrites.written(element.getAsLong(), entry.id(), stated.name(), viewCalc)
                        .ifPresent(identity -> context.defineStatementIdentity(name, identity));
            }
            String statementInfo = stated.info() + " id=" + name;
            AnfBlockRenderer anf = new AnfBlockRenderer(viewCalc, viewProperties, base, context);
            anf.setShownOnly(true);
            // the statement names who it is about once, in the form's own fields: the line does not head itself with it
            anf.setGroupBefore(StatementLines.read(statementInfo, List.of(stated.body().split("\n", -1))).group());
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
         * before it, as focus, precondition or member; the line alone for a statement with no such word.
         */
        private Node roled(Stated stated, Node line) {
            if (stated.role().word().isEmpty()) {
                return line;
            }
            Label word = small(stated.role().word(), SLATE);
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
            final Label clear = small("Clear", SLATE);
            SegmentedControl<Choice> segments;
            ToggleGroup radios;
            final List<RadioButton> radioItems = new ArrayList<>();
            TextField number;
            /** Set while the control is given the answer the block's text has, so that is not taken for a person's answer. */
            boolean setting;

            /**
             * @param entry   the entry
             * @param grouped whether it stands in a group, beneath the group's heading
             * @param aligned whether its question stands in a column of one width, its control beside it
             */
            Row(Entry entry, boolean grouped, boolean aligned) {
                this.id = entry.id();
                box.getStyleClass().add("questionnaire-entry");
                box.setId("questionnaire-entry-" + id);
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
                clear.setId("questionnaire-" + id + "-clear");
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
                if (list != null) {
                    box.getChildren().add(list);
                }
                under.setPadding(new Insets(0, 0, 2, base * 0.6));
                box.getChildren().add(under);
                if (rewriter == null) {
                    // a surface that takes no edit shows the form as it was answered
                    for (Node control : controls()) {
                        control.setMouseTransparent(true);
                        control.setFocusTraversable(false);
                    }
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
                        choice -> "questionnaire-" + id + "-" + QuestionnaireText.slug(choice.label())).light(base * 0.85);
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
                    item.setId("questionnaire-" + id + "-" + QuestionnaireText.slug(choice.label()));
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
                number.setId("questionnaire-" + id + "-number");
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
                boolean answered = entry.answer().isPresent();
                clear.setVisible(answered && rewriter != null);
                clear.setManaged(answered && rewriter != null);
                under.getChildren().clear();
                List<Stated> stated = QuestionnaireText.statements(form, entry);
                Optional<QuestionnaireText.Addition> addition = QuestionnaireText.addition(form, entry);
                Optional<String> withheld = QuestionnaireText.withheld(form, entry);
                // an answer its Complex Concept cannot state of each member says so, in both views
                withheld.ifPresent(why -> {
                    Label said = small("\u26a0 " + why, WARNING);
                    said.getStyleClass().add("questionnaire-withheld");
                    under.getChildren().add(said);
                });
                if (addition.isPresent()) {
                    adds(addition.get());
                } else if (show.statements() && !stated.isEmpty()) {
                    // the entry's own statement, then each further statement its answer states, then each its Complex Concept states
                    for (Stated each : stated) {
                        Node line = statementLine(entry, each);
                        if (line != null) {
                            under.getChildren().add(roled(each, line));
                        }
                    }
                } else if (show.statements() && answered && withheld.isEmpty()) {
                    Label nothing = small("This answer states nothing, so no statement is written for it.", MUTED);
                    nothing.getStyleClass().add("questionnaire-states-nothing");
                    under.getChildren().add(nothing);
                }
                // what the answer makes known and not which member it is true of, and then a question for each
                // statement it leaves not determined: in both views, since they are questions
                QuestionnaireText.unsettled(form, entry).ifPresent(said -> {
                    Label note = small((said.warning() ? "\u26a0 " : "") + said.sentence(), said.warning() ? WARNING : MUTED);
                    note.getStyleClass().add("questionnaire-unsettled");
                    under.getChildren().add(note);
                });
                for (QuestionnaireText.FollowUp question : QuestionnaireText.followUps(form, entry)) {
                    under.getChildren().add(followUp(question));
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
                under.setVisible(!under.getChildren().isEmpty());
                under.setManaged(!under.getChildren().isEmpty());
            }

            /**
             * One follow-up question beneath an answered entry: its words, Yes and No, and Clear once
             * it is answered. Each control has the entry's name and the statement's in its id, as
             * {@code questionnaire-entry-statement-yes}.
             */
            private Node followUp(QuestionnaireText.FollowUp question) {
                String stem = "questionnaire-" + id + "-" + question.name();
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
                row.setPadding(new Insets(1, 0, 1, base * 0.9));
                row.getStyleClass().add("questionnaire-follow-up");
                row.setId(stem);
                if (question.answer().isPresent() && rewriter != null) {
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
