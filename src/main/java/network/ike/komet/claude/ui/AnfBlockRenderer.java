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

import network.ike.komet.document.surface.MarkdownRichText;

import network.ike.komet.document.KonceptChips;

import network.ike.komet.document.BlockRewriter;

import dev.ikm.komet.framework.controls.KonceptBadge;
import dev.ikm.komet.framework.controls.KonceptLabelTypography;
import dev.ikm.komet.framework.view.ViewProperties;
import dev.ikm.komet.kview.controls.KLDiTreeControlFactory;
import dev.ikm.komet.markdown.richtext.BlockPiece;
import dev.ikm.komet.markdown.richtext.BlockRenderer;
import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.text.Font;
import javafx.scene.text.FontPosture;
import javafx.scene.text.FontWeight;
import jfx.incubator.scene.control.richtext.model.StyleAttributeMap;
import network.ike.komet.claude.anf.AnfAdoc;
import network.ike.komet.claude.anf.AnfProjection;
import network.ike.komet.claude.anf.AnfStatement;
import network.ike.komet.claude.anf.AnfStatementView;
import network.ike.komet.claude.anf.AnfValue;
import network.ike.komet.claude.anf.Circumstance;
import network.ike.komet.claude.anf.editor.AnfStatementControl;
import network.ike.komet.claude.anf.editor.MarkMeaning;
import network.ike.komet.claude.anf.editor.StatementSign;
import network.ike.komet.claude.anf.editor.WordsMark;
import network.ike.komet.claude.anf.element.ClinicalElement;
import network.ike.komet.claude.anf.element.ElementLevel;
import network.ike.komet.claude.anf.element.ElementText;
import network.ike.komet.claude.block.Tokens;
import network.ike.komet.document.ComponentText;
import network.ike.komet.document.SegmentedControl;
import network.ike.komet.claude.tools.GraphTools;

/**
 * The live rendering of an {@code anf} fenced block on the assistant surface
 * ({@code dev-anf-adoc-representation}, {@code dev-calculator-blocks}): a finding of the note,
 * inline with the narrative it was lifted from. Folded, it is one row: the narrative span the
 * fence names ({@code narrative="A 62-year-old man"}), the statement's topic as a Koncept chip,
 * and its result, each whole, on a second line where the region is narrow ({@link WrappedRow});
 * resting on it shows the whole statement, and a click unfolds the statement as
 * the editable ANF tree control the lift's editor uses, so the reader sees the narrative, the ANF
 * it became, and can correct the ANF in place. An edit is projected back to the block's text
 * through the surface's {@link BlockRewriter}, and the statement is re-published to the blocks
 * that read it, so a calculation beneath recomputes. A result the record does not determine is
 * written as the interval that says so, {@code [0,1]} on the Presence scale or an unbounded
 * measure, and renders as that, never as a guess.
 *
 * <p>A document's own statement, with no narrative span and no element, is drawn as the line a
 * page prints (KEC, 2026-11-13; {@link StatementLines}): what was observed in plain words, the
 * result beside it in a reader's words, and how and when it was known in small type beneath. A
 * statement about the subject of its record, as a document's statements are unless one says
 * otherwise, has no heading (KEC, 2026-12-20); a statement about anyone or anything else stands
 * under that subject, named once for a run of statements about it, and is set in beneath it. A
 * click unfolds the same editable tree. The fence names the statement for the document,
 * {@code anf type=performance id=stmt-sbp}, and a {@code calculate} block binds to it by that name
 * through the shared {@link ProfileBlocks}.
 */
final class AnfBlockRenderer implements network.ike.komet.document.StructuredBlockKind.FenceRenderer {

    private final ViewCalculator viewCalc;
    private final ViewProperties viewProperties;
    private final double base;
    private final ProfileBlocks context;
    private KonceptLabelTypography typography = KonceptLabelTypography.DEFAULT;
    private BlockRewriter rewriter;
    /** The stored block this renderer draws, by which its statement takes its identity; empty for a block that is not a stored document's. */
    private java.util.OptionalLong element = java.util.OptionalLong.empty();

    AnfBlockRenderer(ViewCalculator viewCalc, double base, ProfileBlocks context) {
        this(viewCalc, null, base, context);
    }

    AnfBlockRenderer(ViewProperties viewProperties, double base, ProfileBlocks context) {
        this(viewProperties == null ? null : viewProperties.calculator(), viewProperties, base, context);
    }

    AnfBlockRenderer(ViewCalculator viewCalc, ViewProperties viewProperties, double base, ProfileBlocks context) {
        this.viewCalc = viewCalc;
        this.viewProperties = viewProperties;
        this.base = base;
        this.context = context;
    }

    /**
     * Says which stored block this renderer draws, so the statement it states is known by the
     * identity the knowledge base gives it, and its identicon is drawn.
     *
     * @param element the stored block's nid, or empty
     */
    void setElement(java.util.OptionalLong element) {
        this.element = element == null ? java.util.OptionalLong.empty() : element;
    }

    public void setChipTypography(KonceptLabelTypography typography) {
        this.typography = typography == null ? KonceptLabelTypography.DEFAULT : typography;
    }

    /** Where an edit of the statement goes when it is written back to the document; null leaves the edit on the view. */
    public void setRewriter(BlockRewriter rewriter) {
        this.rewriter = rewriter;
    }

    /** Whether the statement's tree is shown and not edited: a statement another block states, whose text is that block's. */
    private boolean shownOnly;

    /**
     * Says the statement is another block's to state, as an answer of a questionnaire is: its
     * line unfolds to its tree, and the tree takes no edit, since an edit made there would be
     * written nowhere. It is drawn read-only, with no field to type in and nothing that takes a
     * drop. A concept in it can still be looked into: it can be dragged out of the statement as a
     * copy, and a right-click on it opens the concept's own menu, which shows the concept in the
     * journal's hierarchy or opens it in a window of the journal.
     *
     * @param shownOnly true to show the tree without editing it
     */
    void setShownOnly(boolean shownOnly) {
        this.shownOnly = shownOnly;
    }

    /** The group of the statement directly before this one in its document, as its block writes it; null when none stands there. */
    private String groupBefore;

    /**
     * Tells the renderer of the statement directly before the one it draws: a statement about
     * the group of the statement before it does not name the group again.
     *
     * @param group the group of the statement before, as its block writes it; null when no
     *              statement stands directly before
     */
    void setGroupBefore(String group) {
        this.groupBefore = group;
    }

    /** Whether a statement about another subject than its record's stands under that subject as a heading. */
    private boolean grouping = true;

    /**
     * Says whether the lines this renderer draws are grouped by who they are about. A host whose
     * own fields already say who its statements are about, as a questionnaire's do, turns it
     * off: its lines then have no heading and are not set in.
     *
     * @param grouping whether a statement about another subject than its record's stands under
     *                 that subject as a heading
     */
    void setGrouping(boolean grouping) {
        this.grouping = grouping;
    }

    @Override
    public List<BlockPiece> render(String info, String literal, StyleAttributeMap baseStyle) {
        if (viewCalc != null && isNotClinical(info)) {
            return List.of(new BlockPiece(() -> new NotClinical(info).block, ""));
        }
        if (viewCalc == null || !isTagged(info)) {
            return List.of();
        }
        String body = literal == null ? "" : literal;
        publish(info, body, viewCalc, context);
        if (element.isPresent()) {
            // the identity of the statement this block states, once the knowledge base has the statement
            idOf(info).ifPresent(name -> ModelDocument.writtenStatementOf(element.getAsLong(), viewCalc)
                    .ifPresent(identity -> context.defineStatementIdentity(name, identity)));
        }
        return List.of(new BlockPiece(() -> new Finding(info, body).column, body.stripTrailing()));
    }

    /**
     * Puts a named statement on the context at once, for the blocks that read it: a block's row is
     * built only when it is drawn, and a page never builds one.
     */
    static void publish(String info, String body, ViewCalculator view, ProfileBlocks context) {
        Optional<String> name = idOf(info);
        if (name.isEmpty() || body.isBlank()) {
            return;
        }
        try {
            context.defineStatement(name.get(), AnfAdoc.parse(asAdoc(info, body), id -> GraphTools.resolveConcept(id, view)));
        } catch (RuntimeException unreadable) {
            // the block's own row says it could not be read
        }
    }

    /** Whether a fence is an ANF block: its first word is {@code anf}, with or without a type after a comma or space. */
    static boolean isTagged(String info) {
        if (info == null) {
            return false;
        }
        String first = Tokens.words(info).stream().findFirst().orElse("");
        return first.equals("anf") || first.startsWith("anf,");
    }

    /** Whether a fence marks narrative text as carrying no clinical fact, {@code anf-not-clinical from="…"}. */
    static boolean isNotClinical(String info) {
        return info != null && Tokens.words(info).stream().findFirst().orElse("").startsWith("anf-not-clinical");
    }

    /** A not-clinical mark: one muted line naming the words it covers, shown with the elements. */
    private final class NotClinical {
        final HBox row = new HBox(6);
        /** The block node: the surface may bind its visibility to {@link #shown}, so the row inside is what this mark hides. */
        final VBox block = new VBox(row);
        final Consumer<ElementLevel> levelListener = this::show;
        final BooleanProperty shown = new SimpleBooleanProperty(true);

        NotClinical(String info) {
            Label word = stateTag("not clinical", "#f1efe8", "#5f5e5a");
            Label quote = new Label("“" + String.join(" … ", ElementText.quotes(attribute(info, "from").orElse(""))) + "”");
            quote.setFont(Font.font(null, FontPosture.ITALIC, base * 0.9));
            quote.setTextFill(Color.web("#888"));
            row.getChildren().addAll(word, quote);
            row.setAlignment(Pos.CENTER_LEFT);
            row.setPadding(new Insets(1, 0, 1, base));
            block.getProperties().put(MarkdownRichText.BLOCK_SHOWN, shown);
            block.getProperties().put(MarkdownRichText.BLOCK_NO_EXPAND, Boolean.TRUE);
            // the block is all that is kept of this mark: it holds the mark, and so its level listener
            block.getProperties().put(NotClinical.class, this);
            context.listenLevel(levelListener);
            show(context.elementLevel());
        }

        private void show(ElementLevel level) {
            boolean visible = level.shows(ElementLevel.ELEMENTS);
            row.setVisible(visible);
            row.setManaged(visible);
            shown.set(visible);
        }
    }

    /** The statement type the fence names, {@code type=performance|request|narrative}; performance when none. */
    static String typeOf(String info) {
        return attribute(info, "type").map(t -> t.toLowerCase(Locale.ROOT)).orElse("performance");
    }

    /** The name the fence gives the statement for the document, {@code id=…}; empty when it gives none. */
    static Optional<String> idOf(String info) {
        return attribute(info, "id");
    }

    /** The narrative span the statement was lifted from, {@code narrative="…"}; empty when the fence names none. */
    static Optional<String> narrativeOf(String info) {
        return attribute(info, "narrative");
    }

    private static Optional<String> attribute(String info, String name) {
        if (info == null) {
            return Optional.empty();
        }
        String value = ElementText.attributes(info).get(name);
        return value == null || value.isEmpty() ? Optional.empty() : Optional.of(value);
    }

    /** The element sentence the fence names, {@code element="…"} (dev-anf-element-isolation). */
    static Optional<String> elementOf(String info) {
        return attribute(info, "element");
    }

    /** The narrative words the fence quotes: {@code narrative="…"}, or the quotes of its {@code from} anchors. */
    static Optional<String> wordsOf(String info) {
        Optional<String> narrative = narrativeOf(info);
        if (narrative.isPresent()) {
            return narrative;
        }
        List<String> quotes = ElementText.quotes(attribute(info, "from").orElse(""));
        return quotes.isEmpty() ? Optional.empty() : Optional.of(String.join(" … ", quotes));
    }

    /** The block as the lift's parser reads it: the header line, the body between its delimiters. */
    static String asAdoc(String info, String body) {
        return "[anf,type=" + typeOf(info) + "]\n--\n" + body + (body.endsWith("\n") ? "" : "\n") + "--\n";
    }

    /** The body of a block the lift's writer produced: what lies between its delimiters. */
    static String bodyOf(String adoc) {
        List<String> lines = new ArrayList<>(List.of(adoc.split("\n", -1)));
        List<String> body = new ArrayList<>();
        boolean in = false;
        for (String line : lines) {
            if (line.strip().equals("--")) {
                in = !in;
                continue;
            }
            if (in) {
                body.add(line);
            }
        }
        return String.join("\n", body) + "\n";
    }

    /** One finding: folded to its line, or unfolded to the editable tree; an element's row follows the document's level. */
    private final class Finding {
        final String info;
        final VBox column = new VBox(2);
        /** The folded line. Its pieces stay whole: those that do not fit go to a line beneath. */
        final WrappedRow line = new WrappedRow(8, 2);
        /** Who the statement is about, on a row of its own: a group's name is long, and beside the topic it crushes both. */
        final WrappedRow subjectLine = new WrappedRow(6, 2);
        final Label fold = new Label("▸");
        final boolean element;
        final List<Node> spanNodes = new ArrayList<>();
        final List<Node> elementNodes = new ArrayList<>();
        final List<Node> anfNodes = new ArrayList<>();
        final List<Node> subjectNodes = new ArrayList<>();
        AnfStatement statement;
        AnfStatementControl control;
        SegmentedControl<ElementLevel> levelSwitch;
        boolean open;
        /** Whether the block is a document's own statement, with no narrative span and no element: drawn as a line under its group. */
        final boolean plain;
        /** The statement's text as it stands, which an edit restates. */
        String current;
        /** The statement's text as the document has it: the block's own text, then each edit written back. */
        String written;
        /** The statement as its block writes it, under its name, for the pointer at rest on the line. */
        final Tooltip tip = new Tooltip();
        /** The group a document's statement is about, when that is not the subject of its record: above its line when the statement before is about another. */
        final Label group = new Label();
        /** How far the line stands in: beneath its group's heading, or not at all for a statement about the subject of its record. */
        double groupedIn;
        /** The group as what it is: its words behind the mark of words that have no concept yet, or its concept's badge. */
        final HBox groupLine = new HBox(5);
        /** The sign at the head of the line that says the line is a statement. */
        final Node sign = StatementSign.node(base * 0.95);
        /** What was observed, with how and when it was known beneath it. */
        final VBox observed = new VBox(0);
        /** Whether the result stands beneath what was observed, as it does in a line too narrow for both side by side. */
        boolean stacked;
        /** The result, with its timing beneath it, in a column every statement of a run shares. */
        final VBox amounts = new VBox(0);
        final HBox statementRow = new HBox(8);
        /** Held here so the context's weak reference lives as long as this finding. */
        final Consumer<ElementLevel> levelListener = this::show;
        /** Whether the block shows at all: an element row hides at the Narrative level, unless it carries the switch. */
        final BooleanProperty shown = new SimpleBooleanProperty(true);

        Finding(String info, String body) {
            this.info = info;
            column.getStyleClass().add("anf-block");
            column.setPadding(new Insets(1, 0, 1, 0));
            column.setFillWidth(true);
            element = elementOf(info).isPresent();
            statement = element && body.isBlank() ? null : parse(body);
            current = body;
            written = body;
            plain = !element && wordsOf(info).isEmpty() && statement != null;
            idOf(info).ifPresent(name -> {
                if (statement != null) {
                    context.defineStatementCard(name, this::card);
                    context.defineStatement(name, statement);
                }
            });
            line.setCursor(Cursor.HAND);
            (plain ? statementRow : line).setId(idOf(info).map(name -> "anf-" + name).orElse(null));
            fold.setFont(Font.font(base * 0.9));
            fold.setTextFill(Color.web("#666"));
            fold.setMinWidth(base);
            if (element) {
                Circle dot = new Circle(base * 0.32,
                        Color.web(context.elementSpans().colour(info).orElse("#888888")));
                spanNodes.add(dot);
            }
            wordsOf(info).ifPresent(span -> {
                Label narrative = new Label("“" + span + "”");
                narrative.setFont(Font.font(null, FontPosture.ITALIC, base * 0.95));
                narrative.setTextFill(Color.web("#333"));
                narrative.setWrapText(true);
                spanNodes.add(narrative);
                spanNodes.add(arrow());
            });
            elementOf(info).ifPresent(sentence -> {
                Label fact = new Label(sentence);
                fact.setFont(Font.font(base * 0.95));
                fact.setTextFill(Color.web("#282040"));
                fact.setWrapText(true);
                elementNodes.add(fact);
            });
            if (plain) {
                // the group is named as what it is, a concept or words still without one, not set apart by italics
                group.getStyleClass().add("anf-statement-group");
                group.setFont(Font.font(null, FontWeight.BOLD, base * 0.92));
                group.setTextFill(Color.web("#333"));
                group.setWrapText(true);
                group.setMinWidth(0);
                groupLine.getStyleClass().add("anf-statement-group-line");
                groupLine.setAlignment(Pos.TOP_LEFT);
                groupLine.setPadding(new Insets(6, 0, 2, 0));
                groupLine.setMaxWidth(base * 46);
                groupLine.setCursor(Cursor.HAND);
                groupLine.setOnMouseClicked(e -> toggle());
                // set down a little, so it stands on the middle of the first line's letters
                HBox.setMargin(sign, new Insets(base * 0.12, 0, 0, 0));
                observed.setMinWidth(0);
                HBox.setHgrow(observed, Priority.ALWAYS);
                amounts.setMinWidth(base * 9.5);
                amounts.setPrefWidth(base * 9.5);
                amounts.setMaxWidth(base * 9.5);
                statementRow.getStyleClass().add("anf-statement-line");
                statementRow.getChildren().addAll(sign, fold, observed, amounts);
                // after the layout that gave the line its width, not within it
                statementRow.widthProperty().subscribe(width -> {
                    boolean narrow = width.doubleValue() > 0 && width.doubleValue() < base * (stacked ? 28 : 26);
                    if (narrow != stacked) {
                        javafx.application.Platform.runLater(this::arrange);
                    }
                });
                // the statement's identicon follows its sign, as a STAMP's follows its pentagon; a statement the
                // knowledge base does not have yet has an empty place there, which no identicon can be taken for
                statementRow.getChildren().add(1, identity());
                // a block is read again once its edit is saved and its statement written, and the line, kept as it
                // stands, is then put in the place the new reading has for it: the statement may have its identity now
                column.parentProperty().subscribe(parent -> {
                    if (parent != null && statementRow.getChildren().size() > 1) {
                        statementRow.getChildren().set(1, identity());
                    }
                });
                statementRow.setAlignment(Pos.TOP_LEFT);
                statementRow.setMaxWidth(base * 46);
                statementRow.setPadding(new Insets(1, 0, 3, groupedIn));
                statementRow.setStyle("-fx-border-color: transparent transparent #dcdcdc transparent; -fx-border-width: 0 0 1 0;");
                statementRow.setCursor(Cursor.HAND);
                statementRow.setOnMouseClicked(e -> toggle());
            }
            buildAnf();
            if (statement != null) {
                describe();
                tip.setFont(Font.font("Menlo", base * 0.85));
                Tooltip.install(line, tip);
                Tooltip.install(subjectLine, tip);
                Tooltip.install(statementRow, tip);
            }
            line.setOnMouseClicked(e -> toggle());
            subjectLine.setCursor(Cursor.HAND);
            subjectLine.setPadding(new Insets(0, 0, 0, base + 8));
            subjectLine.setOnMouseClicked(e -> toggle());
            if (element && context.elementSpans().isSwitchHost(info)) {
                column.getChildren().add(levelSwitch());
            }
            if (plain) {
                column.getChildren().addAll(groupLine, statementRow);
            } else {
                column.getChildren().addAll(line, subjectLine);
            }
            if (element) {
                column.getProperties().put(MarkdownRichText.BLOCK_SHOWN, shown);
                column.getProperties().put(MarkdownRichText.BLOCK_NO_EXPAND, Boolean.TRUE);
                column.getProperties().put(Finding.class, this);
                context.listenLevel(levelListener);
                show(context.elementLevel());
            } else {
                show(ElementLevel.ANF);
            }
            // a statement a person unfolded stays unfolded when its block is drawn again
            if (statement != null && idOf(info).map(context::statementOpen).orElse(false)) {
                toggle();
            }
        }

        /** Says the statement as its block writes it, under the name the document's trees and models read it by. */
        private void describe() {
            tip.setText(idOf(info).map(name -> "anf:" + name + "\n").orElse("") + AnfAdoc.toAdoc(statement).strip());
        }

        /** The ANF part of the row: the statement's topic and result, its name, or why there is none. */
        private void buildAnf() {
            anfNodes.clear();
            subjectNodes.clear();
            if (plain) {
                buildLine();
                return;
            }
            if (statement == null && element) {
                anfNodes.add(stateTag("not lifted", "#ece8f2", "#5e4b7e"));
                return;
            }
            if (statement == null) {
                Label gap = new Label("not read as an ANF statement");
                gap.setFont(Font.font(base * 0.9));
                gap.setStyle("-fx-text-fill: #8a5a00;");
                anfNodes.add(gap);
                return;
            }
            anfNodes.addAll(summary(statement));
            if (statement.subjectOfInformation() != null) {
                subjectNodes.add(muted("in"));
                subjectNodes.add(value(statement.subjectOfInformation()));
            }
            if (stale()) {
                anfNodes.add(stateTag("stale", "#fcebeb", "#a32d2d"));
            } else if (element && ClinicalElement.needsAttention(statement)) {
                anfNodes.add(stateTag("needs attention", "#faeeda", "#854f0b"));
            }
            idOf(info).ifPresent(name -> {
                Label named = new Label(name);
                named.setFont(Font.font(base * 0.78));
                named.setTextFill(Color.web("#999"));
                (subjectNodes.isEmpty() ? anfNodes : subjectNodes).add(named);
            });
        }

        /**
         * A document's statement as one line: what was observed, the result beside it in a
         * reader's words, and how and when it was known beneath. A statement about the subject of
         * its record has no heading; one about anyone or anything else has that subject above it
         * when the statement before is about another, and stands in beneath it. The words are the
         * page's ({@link StatementLines}); a concept of the knowledge base keeps its badge, and a
         * candidate is plain words.
         */
        private void buildLine() {
            StatementLines.Statement read = StatementLines.read(info, List.of(current.split("\n", -1)));
            // a statement about the subject of its record is in no group of its own, and a host that says who its statements are about has none;
            // the block's own words say so too, as a page reads them, where the knowledge base has no concept for the subject of record
            boolean ofRecord = statement.aboutSubjectOfRecord() || read.group().isEmpty();
            String about = !grouping || ofRecord ? "" : name(statement.subjectOfInformation());
            boolean named = !about.isEmpty() && !read.group().equals(groupBefore);
            boolean concept = statement.subjectOfInformation() instanceof AnfValue.Grounded;
            group.setText(about);
            group.setVisible(named && !concept);
            group.setManaged(named && !concept);
            groupLine.getChildren().clear();
            if (about.isEmpty()) {
                // no group, so nothing to name
            } else if (statement.subjectOfInformation() instanceof AnfValue.Grounded grounded) {
                groupLine.getChildren().add(chip(grounded));
            } else {
                if (wantsConcept(statement.subjectOfInformation())) {
                    // one mark, as a topic's words have: what the words become is settled when they are resolved
                    groupLine.getChildren().add(wordsMark(base * 0.92));
                }
                groupLine.getChildren().add(group);
            }
            groupLine.setVisible(named);
            groupLine.setManaged(named);
            // a statement in a group stands in beneath the group's heading, and its unfolded form with it
            groupedIn = about.isEmpty() ? 0 : base * 1.2;
            statementRow.setPadding(new Insets(1, 0, 3, groupedIn));
            if (control != null) {
                VBox.setMargin(control, new Insets(0, 0, 0, groupedIn));
            }
            observed.getChildren().setAll(observedAs(statement.topic()));
            String detail = StatementLines.detail(read);
            if (!detail.isEmpty()) {
                Label small = muted(detail);
                small.getStyleClass().add("anf-statement-detail");
                small.setWrapText(true);
                observed.getChildren().add(small);
            }
            amounts.getChildren().clear();
            String result = switch (statement.circumstance()) {
                case Circumstance.Performance p -> p.result() == null ? "" : StatementLines.measure(result(p.result()));
                case Circumstance.Request r -> r.requestedResult() == null ? "" : StatementLines.measure(result(r.requestedResult()));
                default -> "";
            };
            if (!result.isEmpty()) {
                Label amount = plain(result);
                amount.getStyleClass().add("anf-statement-result");
                amount.setWrapText(true);
                amounts.getChildren().add(amount);
            }
            if (!read.within().isEmpty()) {
                Label within = muted(read.within());
                within.getStyleClass().add("anf-statement-timing");
                within.setWrapText(true);
                amounts.getChildren().add(within);
            }
            arrange();
        }

        /**
         * Stands the result beside what was observed, or beneath it in a line too narrow for both:
         * side by side there, what was observed would be a column a word or two wide and many lines
         * tall. A line is that narrow in a narrow card, or in one whose document is magnified.
         */
        private void arrange() {
            double width = statementRow.getWidth();
            // a line whose width is not known yet is taken as wide; the two bounds apart, so a width at the edge does not flip it back and forth
            boolean narrow = width > 0 && width < base * (stacked ? 28 : 26);
            stacked = narrow;
            if (narrow && !observed.getChildren().contains(amounts)) {
                statementRow.getChildren().remove(amounts);
                amounts.setMinWidth(0);
                amounts.setPrefWidth(Region.USE_COMPUTED_SIZE);
                amounts.setMaxWidth(Double.MAX_VALUE);
                amounts.setPadding(new Insets(2, 0, 0, 0));
                observed.getChildren().add(amounts);
            } else if (!narrow && !statementRow.getChildren().contains(amounts)) {
                observed.getChildren().remove(amounts);
                amounts.setMinWidth(base * 9.5);
                amounts.setPrefWidth(base * 9.5);
                amounts.setMaxWidth(base * 9.5);
                amounts.setPadding(Insets.EMPTY);
                statementRow.getChildren().add(amounts);
            }
        }

        /** What a value is called: a concept by the view's name for it, a candidate by its label. */
        private String name(AnfValue v) {
            return switch (v) {
                case null -> "";
                case AnfValue.Grounded g -> unitName(g);
                case AnfValue.Candidate c -> c.provisionalLabel();
                case AnfValue.Clarify c -> "clarify " + c.field();
            };
        }

        /** What was observed: a concept of the knowledge base as its badge, anything else as plain words. */
        private Node observedAs(AnfValue v) {
            if (v instanceof AnfValue.Grounded g) {
                return chip(g);
            }
            Label words = plain(v == null ? "?" : name(v));
            words.getStyleClass().add("anf-statement-topic");
            words.setWrapText(true);
            words.setMinWidth(0);
            if (!wantsConcept(v)) {
                return words;
            }
            HBox marked = new HBox(5, wordsMark(base * 0.95), words);
            marked.setAlignment(Pos.TOP_LEFT);
            return marked;
        }

        /** Whether a value is words that still want a concept: a candidate not kept as words, or a question. */
        private boolean wantsConcept(AnfValue v) {
            return switch (v) {
                case AnfValue.Candidate candidate -> candidate.disposition() != AnfValue.Disposition.LEAVE_NARRATIVE;
                case AnfValue.Clarify clarify -> true;
                case null, default -> false;
            };
        }

        private boolean stale() {
            Optional<String> lifted = attribute(info, "lifted");
            return element && lifted.isPresent() && !lifted.equals(elementOf(info));
        }

        /** The element's state in a word, as the Elements level shows it beside the sentence. */
        private Label stateWord() {
            if (statement == null) {
                return stateTag("not lifted", "#ece8f2", "#5e4b7e");
            }
            if (stale()) {
                return stateTag("stale", "#fcebeb", "#a32d2d");
            }
            if (ClinicalElement.needsAttention(statement)) {
                return stateTag("needs attention", "#faeeda", "#854f0b");
            }
            return stateTag("lifted", "#e1f5ee", "#0f6e56");
        }

        /** The one switch over the note: Narrative, Elements, ANF, carried by its first element. */
        private Node levelSwitch() {
            levelSwitch = new SegmentedControl<>(List.of(ElementLevel.values()), ElementLevel::label,
                    ElementLevel::description, level -> "element-level-" + level.name().toLowerCase(Locale.ROOT))
                    .light(base * 0.8);
            levelSwitch.setId("element-level-switch");
            levelSwitch.select(context.elementLevel());
            levelSwitch.valueProperty().subscribe(level -> context.setElementLevel(level));
            Label show = new Label("Show");
            show.setFont(Font.font(base * 0.8));
            show.setTextFill(Color.web("#666"));
            HBox row = new HBox(6, show, levelSwitch);
            row.setAlignment(Pos.CENTER_LEFT);
            row.setPadding(new Insets(2, 0, 4, 0));
            return row;
        }

        /** Lays the row out for a level: nothing at Narrative, the sentence and state at Elements, the ANF at ANF. */
        private void show(ElementLevel level) {
            if (plain) {
                // a document's statement has one form, its line
                return;
            }
            if (levelSwitch != null && levelSwitch.getValue() != level) {
                levelSwitch.select(level);
            }
            boolean visible = !element || level.shows(ElementLevel.ELEMENTS);
            line.setVisible(visible);
            line.setManaged(visible);
            shown.set(visible || levelSwitch != null);
            boolean anf = !element || level.shows(ElementLevel.ANF);
            if (!anf && open) {
                toggle();
            }
            List<Node> nodes = new ArrayList<>();
            fold.setVisible(anf && statement != null);
            nodes.addAll(spanNodes);
            nodes.addAll(elementNodes);
            if (anf) {
                if (!elementNodes.isEmpty()) {
                    nodes.add(arrow());
                }
                nodes.addAll(anfNodes);
            } else {
                nodes.add(stateWord());
            }
            line.show(fold, nodes);
            line.setCursor(anf && statement != null ? Cursor.HAND : Cursor.DEFAULT);
            boolean subject = visible && anf && !subjectNodes.isEmpty();
            subjectLine.setVisible(subject);
            subjectLine.setManaged(subject);
            subjectLine.show(null, subjectNodes);
        }

        private Label arrow() {
            Label arrow = new Label("→");
            arrow.setFont(Font.font(base * 0.9));
            arrow.setTextFill(Color.web("#888"));
            return arrow;
        }

        private AnfStatement parse(String body) {
            AnfAdoc.ConceptResolver resolver = id -> GraphTools.resolveConcept(id, viewCalc);
            try {
                return AnfAdoc.parse(asAdoc(info, body), resolver);
            } catch (RuntimeException e) {
                return null;
            }
        }

        /** The folded line's pieces: the topic as a chip, then the result or the request. */
        private List<Node> summary(AnfStatement s) {
            List<Node> nodes = new ArrayList<>();
            Node topic = value(s.topic());
            nodes.add(topic);
            switch (s.circumstance()) {
                case Circumstance.Performance p -> {
                    if (p.result() != null) {
                        nodes.add(plain(result(p.result())));
                    }
                    if (p.bodySite() != null) {
                        nodes.add(muted("at"));
                        nodes.add(value(p.bodySite()));
                    }
                }
                case Circumstance.Request r -> {
                    nodes.add(muted("requested"));
                    if (r.requestedResult() != null) {
                        nodes.add(plain(result(r.requestedResult())));
                    }
                    if (r.bodySite() != null) {
                        nodes.add(muted("at"));
                        nodes.add(value(r.bodySite()));
                    }
                }
                case Circumstance.Narrative n -> {
                    Label quotation = muted("“" + n.text() + "”");
                    quotation.setWrapText(true);
                    nodes.add(quotation);
                }
            }
            return nodes;
        }

        private String result(AnfStatement.Result r) {
            String unit = r.measureSemantic() instanceof AnfValue.Grounded g ? unitName(g)
                    : r.measureSemantic() instanceof AnfValue.Candidate c ? c.provisionalLabel() : "";
            boolean unbounded = r.lowerBound() == null && r.upperBound() == null;
            String interval = unbounded ? "indeterminate"
                    : Tokens.interval(r.lowerBound(), r.upperBound(), r.includeLowerBound(), r.includeUpperBound());
            return unit.isBlank() ? interval : interval + " " + unit;
        }

        /**
         * A unit's name as the view gives it, the name its chip would show. A grounded value's own
         * label is its fully qualified name, which the statement keeps and the row has no room for.
         */
        private String unitName(AnfValue.Grounded g) {
            return viewCalc.getDescriptionText(g.nid()).filter(name -> !name.isBlank()).orElse(g.label());
        }

        private Node value(AnfValue v) {
            return switch (v) {
                case null -> muted("?");
                case AnfValue.Grounded g -> chip(g);
                case AnfValue.Candidate c -> localConcept(c.provisionalLabel());
                case AnfValue.Clarify c -> localConcept("clarify " + c.field());
            };
        }

        private Node chip(AnfValue.Grounded g) {
            Optional<PublicId> pid = ComponentText.publicId(g.nid());
            if (pid.isEmpty()) {
                return plain(g.label());
            }
            String sctid = ComponentText.sctid(viewCalc, g.nid()).orElse(null);
            Node chip = viewProperties != null
                    ? KonceptChips.chip(pid.get(), sctid, viewProperties, base, typography)
                    : KonceptChips.chip(pid.get(), sctid, viewCalc, base, typography);
            if (chip instanceof KonceptBadge badge) {
                badge.setStatusSlotReserved(true);
                // a name longer than the whole row wraps inside its chip, and is not cut short
                badge.setMultiLineLabel(true);
            }
            return chip;
        }

        /** Unfolds the statement as the editable tree, or folds it again. */
        private void toggle() {
            if (!open && element && !context.elementLevel().shows(ElementLevel.ANF)) {
                return;
            }
            open = !open;
            fold.setText(open ? "▾" : "▸");
            idOf(info).ifPresent(name -> context.setStatementOpen(name, open));
            if (!open) {
                if (control != null) {
                    column.getChildren().remove(control);
                }
                return;
            }
            if (statement == null) {
                return;
            }
            if (control == null) {
                control = tree();
            }
            if (!column.getChildren().contains(control)) {
                VBox.setMargin(control, new Insets(0, 0, 0, plain ? groupedIn : 0));
                column.getChildren().add(control);
            }
        }

        /**
         * The ANF tree over this statement: editable, writing each edit back to the block, or, for a
         * statement another block states, drawn to be read.
         */
        private AnfStatementControl tree() {
            AnfStatementControl tree = KLDiTreeControlFactory.configure(new AnfStatementControl(), viewCalc);
            tree.setCompactMode(true);
            tree.setShowsMissing(false);
            if (shownOnly) {
                // With no search slot the control draws the statement read-only: no field to type in, nothing
                // that takes a drop or a place in the tab order. Its concepts stay within the mouse's reach,
                // so each can be dragged out of the statement as a copy and has its own menu on a right-click,
                // as in any other place a concept is shown.
                tree.setComponentSlotFactory(null);
                tree.setFocusTraversable(false);
            } else if (viewProperties != null) {
                // a value with words and no concept can be made a concept, or given to one as a name, under the journal's edit coordinate
                tree.setConceptWriter(new network.ike.komet.claude.anf.AnfFormConcepts(viewCalc,
                        viewProperties.nodeView().editCoordinate().toEditCoordinateRecord()));
            }
            tree.setMaxWidth(Double.MAX_VALUE);
            tree.setPadding(new Insets(2, 0, 4, base * 1.5));
            DiTreeEntity start = AnfProjection.toTree(statement);
            tree.setValue(start);
            tree.valueProperty().subscribe((was, now) -> {
                if (now == null || now == start || now.equals(was)) {
                    return;
                }
                AnfStatement edited;
                try {
                    edited = AnfProjection.fromTree(now, AnfProjection.grounding(viewCalc));
                } catch (RuntimeException e) {
                    return;
                }
                statement = edited;
                current = bodyOf(AnfAdoc.toAdoc(edited));
                idOf(info).ifPresent(name -> context.defineStatement(name, edited));
                refold(edited);
                if (rewriter != null) {
                    // against the text last written, not the text the block began with: the form outlives a save,
                    // and an edit that goes back to where the block began is an edit too
                    String body = bodyOf(AnfAdoc.toAdoc(edited));
                    String before = written;
                    if (!body.equals(before) && !body.equals(before + "\n")) {
                        written = body;
                        rewriter.rewrite(info, before, info, body);
                    }
                }
            });
            return tree;
        }

        /**
         * What follows the statement's sign: its identicon once the knowledge base has the statement,
         * and until then the empty place of one. The knowledge base is asked each time, since a
         * statement is written when its block's edit is saved.
         */
        private Node identity() {
            Optional<String> name = idOf(info);
            java.util.OptionalLong stored = AnfBlockRenderer.this.element;
            if (stored.isPresent() && name.isPresent()) {
                ModelDocument.writtenStatementOf(stored.getAsLong(), viewCalc)
                        .ifPresent(written -> context.defineStatementIdentity(name.get(), written));
            }
            Node shown = StatementSign.identity(name.flatMap(context::statementIdentity), base);
            HBox.setMargin(shown, new Insets(base * 0.14, 0, 0, -3));
            return shown;
        }

        /** The statement's editable tree for a peek from another block, on a plain background, writing back as this block does. */
        private Node card() {
            AnfStatementControl tree = tree();
            tree.setPadding(new Insets(4));
            VBox card = new VBox(4, tree);
            card.setStyle("-fx-background-color: white;");
            card.getStyleClass().add("anf-statement-card");
            return card;
        }

        /** Redraws the folded line after an edit. */
        private void refold(AnfStatement edited) {
            buildAnf();
            show(element ? context.elementLevel() : ElementLevel.ANF);
            describe();
        }
    }

    /**
     * The mark of words the knowledge base has nothing for: one mark, whatever the words turn out
     * to be, a concept, a complex concept or a statement.
     */
    private Node wordsMark(double size) {
        return WordsMark.node(size, "Open the statement to find what the knowledge base has for them, or to make it.");
    }

    private Label stateTag(String word, String fill, String ink) {
        Label tag = new Label(word);
        tag.setFont(Font.font(base * 0.78));
        tag.setStyle("-fx-background-color: " + fill + "; -fx-text-fill: " + ink + "; -fx-background-radius: 4; -fx-padding: 1 6 1 6;");
        return tag;
    }

    private Label plain(String text) {
        Label label = new Label(text);
        label.setFont(Font.font(base * 0.95));
        return label;
    }

    private Label muted(String text) {
        Label label = new Label(text);
        label.setFont(Font.font(base * 0.85));
        label.setTextFill(Color.web("#666"));
        return label;
    }

    private Label localConcept(String text) {
        Label chip = new Label(text);
        chip.setFont(Font.font(base * 0.95));
        chip.setWrapText(true);
        chip.setStyle("-fx-background-color: #f4f2ec; -fx-background-radius: 9; -fx-padding: 1 7 1 7;"
                + " -fx-text-fill: #333; -fx-border-color: #b9b3a3; -fx-border-radius: 9; -fx-border-style: dashed;"
                + " -fx-border-width: 1;");
        return chip;
    }

    /** The read-only card, for a surface with no view to edit against; kept for the lift's own history. */
    static Node card(AnfStatement statement) {
        return AnfStatementView.render(statement);
    }
}
