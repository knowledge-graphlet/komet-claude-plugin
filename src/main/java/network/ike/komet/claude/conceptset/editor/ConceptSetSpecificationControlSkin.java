/*
 * Copyright © 2026 Knowledge Graphlet, LLC and IKE Network contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package network.ike.komet.claude.conceptset.editor;

import dev.ikm.komet.kview.controls.ComponentItemNode;
import dev.ikm.komet.kview.controls.KLComponentControl;
import dev.ikm.komet.kview.controls.skin.KLDiTreeControlSkin;
import dev.ikm.komet.terms.KometConcept;
import dev.ikm.tinkar.common.util.broadcast.CommitBroadcaster;
import dev.ikm.tinkar.common.util.broadcast.CommitBroadcaster.CommitNotification;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.graph.EntityVertex;
import dev.ikm.tinkar.terms.ConceptFacade;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.css.PseudoClass;
import javafx.geometry.Pos;
import javafx.geometry.Side;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.input.DragEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;
import network.ike.komet.claude.conceptset.ConceptSetMemberExport;
import network.ike.komet.claude.conceptset.ConceptSetMemberSave;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetSpecificationEvaluator;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetSpecificationResult;
import network.ike.komet.claude.conceptset.evaluation.LaterChanges;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AnyConcept;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AttributeCount;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AttributeGroup;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AttributeRefinement;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.ConceptReference;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.Difference;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.HistoryExtension;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.Projection;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.SetOperation;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.TimeFilter;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.Unary;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.ValueFilter;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationBuilder;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationExpression;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationRefusal;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationSemantic;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationSemantic.Shape;
import network.ike.komet.claude.conceptset.text.EclConcepts;
import network.ike.komet.claude.conceptset.text.EclReader;
import network.ike.komet.claude.conceptset.text.EclRefusal;
import network.ike.komet.claude.conceptset.text.EclWriter;
import network.ike.komet.document.ComponentText;

import java.io.File;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * The skin of {@link ConceptSetSpecificationControl}: the axiom control's editing skin with the
 * concept set specification adaptor layer (IKE-Network/ike-issues#1445; ike-lab-documents topic
 * {@code dev-ditree-editor-skin-family}). It overrides the vertex dispatch for the specification's
 * meanings and hands a concept's chip, search, drop, peek, structural move and undo to the parent.
 *
 * <p>A specification reads as an outline. A vertex is one row when everything beneath it can stand
 * in the row: a concept, any concept, and a hierarchy, top, bottom or membership operator over
 * such an operand, so {@code << 73211009} is an operator's name and a chip. Any other vertex is a
 * header with its children indented beneath it:
 *
 * <ul>
 *     <li>Set AND and Set OR: the two exclude each other, so the header carries them as one
 *     segmented control;</li>
 *     <li>an attribute refinement: its attribute, an equals sign and its value in one row when
 *     both can stand there; a compared literal is edited in place;</li>
 *     <li>an attribute group: its tests listed beneath it, and, when it has more than one, the
 *     Set AND or Set OR that joins them as the same segmented control in its header;</li>
 *     <li>a count, a filter, a projection, a history extension and a difference: the header names
 *     the operator and carries what belongs to it (the numbers, the allowed values, the time, the
 *     profile), with the set it works on beneath.</li>
 * </ul>
 *
 * <p>An operator's name comes from the control's description resolver, so it reads by the view's
 * language and dialects: with the ECL dialect first as ECL spells it, otherwise by its name. The
 * skin gives operators no names of its own. Clicking an operator's name opens its choices, which
 * exclude each other, as one segmented control beneath the row.
 *
 * <p>Every edit runs through {@link ConceptSetSpecificationBuilder}, whose refusals are shown under
 * the tree rather than reverted silently, and through the parent's tree-level edit path, so it can
 * be undone. Under the tree the control lists what the specification still needs, shows the
 * specification as ECL text that can be copied and read in again, and counts the members of the set
 * under the view, whose STAMP it names.
 *
 * <p>The whole specification is a list of clauses under Set AND or Set OR, which stands at the top
 * whatever the number of clauses, so a set is built from concepts one clause at a time with no ECL
 * typed (KEC, 2026-12-10). The clauses are numbered. One whose concept has no hierarchy operator
 * over it reads Self, and clicking that opens the operators as clicking an operator's name does.
 * A line beneath the top says the next step. Add clause opens a further clause with a search for
 * its concept, and Other kinds of clause adds any other meaning the whole admits. A set of one
 * operand is not complete, so until there are two clauses the choice at the top is held by the
 * skin and becomes the set that joins them when the second is added; a set whose operands are
 * taken away down to one gives way to that one, and the choice stays. Until the specification is
 * complete its ECL text is out of the way: a line says where the text will be, and a button opens
 * the box for ECL text a person has to paste in.
 */
public class ConceptSetSpecificationControlSkin extends KLDiTreeControlSkin {

    /** The item of a row's menu that opens the choices of a hierarchy operator. */
    static final String HIERARCHY_OPERATOR_ITEM = "Hierarchy operator…";
    /** Where the ECL text will be, said while the specification is not complete. */
    static final String ECL_WAITING = "The ECL text is shown here once the specification is complete.";
    /** The name of a clause with no hierarchy operator over its concept, as the operator's choices name it. */
    static final String SELF = "Self";
    /** The button that opens a further clause with a search for its concept. */
    static final String ADD_CLAUSE = "Add clause";
    /** The button whose menu adds a clause of any other kind. */
    static final String OTHER_CLAUSE = "Other kinds of clause";
    /** The next step once every clause is complete. */
    static final String NEXT_WHEN_COMPLETE = "Next: add a clause, or the set is complete as it is.";

    /** How an attribute's value compares with a literal, and a version's time with a time. */
    static final List<ConceptFacade> COMPARISONS = List.of(KometConcept.EQUAL_TO, KometConcept.LESS_THAN,
            KometConcept.LESS_THAN_OR_EQUAL_TO, KometConcept.GREATER_THAN, KometConcept.GREATER_THAN_OR_EQUAL_TO);
    /** The profiles of a history extension. */
    static final List<ConceptFacade> HISTORY_PROFILES = List.of(KometConcept.MINIMUM_HISTORY_PROFILE,
            KometConcept.MODERATE_HISTORY_PROFILE, KometConcept.MAXIMUM_HISTORY_PROFILE);
    /** Said in place of a count until there is a complete specification to count the members of. */
    static final String COUNTED_WHEN_COMPLETE = "The members are counted once the specification is complete.";
    /** The next step of a search within the members once every clause is complete. */
    static final String NEXT_WHEN_SEARCH_COMPLETE = "Next: add a clause, or the search is complete as it is.";
    /** Said beside the switch of the list's search while the clauses of the advanced search are worked out. */
    static final String WORKING_OUT_WITHIN = "Working out which members match…";
    /** Said by Save members… for a specification that is of no named set. */
    static final String NAME_THE_SET_TO_SAVE = "This specification is of no named set yet, so there is nowhere to save"
            + " its members. Name the set first.";

    private final Label readOnlyLabel;
    private final Label missingLabel;
    private final Label refusalLabel;
    private final VBox eclBox;
    private final TextArea eclArea;
    private final Button readButton;
    private final Label eclNote;
    /** The text of a complete specification and its Read button, under the heading ECL text. */
    private final HBox eclRow;
    /** Opens the ECL text of a specification not yet complete, for text a person pastes in. */
    private final Button pasteButton;
    private final HBox eclNoteRow;
    private final HBox countBox;
    private final Label countLabel;
    private final ToggleButton showSelection;
    private final Label stampLabel;
    /** Says the count may be out of date, with Count again: the view sees changes published after it. */
    private final HBox staleRow;
    private final Label staleLabel;
    private final Button countAgain;
    /** The members whose count the line about later changes is of; null when it says nothing. */
    private ConceptSetSpecificationResult staleFor;
    /** The newest change that line names, in epoch milliseconds. */
    private long staleSince;
    /** A line about saved members that changes were published after. */
    private static final PseudoClass OUT_OF_DATE = PseudoClass.getPseudoClass("out-of-date");
    /**
     * The members shown, for the commits heard off the JavaFX application thread: a change the
     * view sees, published after they were counted, may make them out of date.
     */
    private volatile ConceptSetSpecificationResult shown;
    /** Hears every commit, until the skin is disposed. Kept, to be let go of: the broadcaster holds it. */
    private final Consumer<CommitNotification> commits = this::committed;
    /** The saved members of the set being specified: how many, when they were counted, and whether they may be out of date. */
    private final Label savedLabel;
    /** Set when the reading of the saved members last started is no longer wanted. */
    private AtomicBoolean savedCancelled = new AtomicBoolean();
    /** Every member by name, with a field that searches within them. */
    private final ConceptSetMemberList memberList;
    /** Opens the panel that saves the members as an enumerated set. */
    private final Button saveMembers;
    private final VBox savePanel;
    /** The set the members are saved to: the set being specified, or another enumerated set. */
    private final ComboBox<ConceptSetMemberSave.Target> saveTo;
    /** What the save would do, why it is not made, or what it did. */
    private final Label saveSays;
    private final Button saveButton;
    private final Button saveCancel;
    /** Asks where a file of the members goes, and writes it: tab-separated text, a line for each member. */
    private final Button exportMembers;
    /** What the last export wrote and where, or why it wrote nothing. */
    private final Label exportSays;
    /** Set when the export last started is no longer wanted. */
    private AtomicBoolean exportCancelled = new AtomicBoolean();
    /** True while the members are being written to a file. */
    private boolean exporting;
    /** The members the export line is about; the line goes when the members are others. */
    private ConceptSetSpecificationResult exportedFor;
    /** Where the last file of members went, offered for the next one of the session. */
    private static volatile File lastExportFolder;
    /**
     * The editor of the advanced search within the members: clauses as the specification's own,
     * made when Advanced is first chosen in the list. Null until then.
     */
    private ConceptSetSpecificationControl within;
    /** One supplier, kept: the list makes its editor again whenever it is given another. */
    private final Supplier<Node> withinEditor = this::makeWithin;
    /** The clauses and the evaluator of the advanced search now shown or running. */
    private DiTreeEntity withinTree;
    private ConceptSetSpecificationEvaluator withinBy;
    private AtomicBoolean withinCancelled = new AtomicBoolean();
    /** Set when the work the save panel last started is no longer wanted. */
    private AtomicBoolean saveCancelled = new AtomicBoolean();
    /** The members the save panel is open for. */
    private ConceptSetSpecificationResult saveFor;
    /** True while the members are being written. */
    private boolean saving;
    /** True once a save has said what it did, until the panel is closed. */
    private boolean saveSaid;

    /** False while the parent's constructor renders, before this skin's own parts exist. */
    private final boolean ready;
    /** True while the specification shown has no expression: nothing is built yet. */
    private boolean nothingBuilt = true;
    /**
     * Set AND or Set OR, chosen at the top while there are fewer than two clauses: a set of one
     * operand is not complete, so the choice is held here and becomes the set that joins the
     * clauses when the second is added. Once the clauses are joined it follows that set.
     */
    private ConceptSetSpecificationSemantic join = ConceptSetSpecificationSemantic.SET_AND;
    /** True while a further clause is open, with a search for its concept, before it holds anything. */
    private boolean openClause;
    /** True once a person opened the ECL text to paste into, until the specification is complete. */
    private boolean pasting;
    /** Why the ECL text of a complete specification could not be written; null when it was. */
    private String eclRefused;
    /** The adaptor view of the tree last rendered; rebuilt only when the tree changes. */
    private ConceptSetSpecificationExpression renderedExpression;
    private DiTreeEntity renderedTree;
    /** The ECL text last put in the text area, so a re-render of the same tree keeps what was typed. */
    private String shownEcl;
    /** The tree and the evaluator of the count now shown or running. */
    private DiTreeEntity countedTree;
    private ConceptSetSpecificationEvaluator countedBy;
    private AtomicBoolean countCancelled = new AtomicBoolean();
    /** The members the list now shows or is reading the names of, and the names it was given; null when not listed. */
    private ConceptSetSpecificationResult listed;
    private LongFunction<String> listedBy;

    /**
     * @param control the control this skin attaches to
     */
    public ConceptSetSpecificationControlSkin(ConceptSetSpecificationControl control) {
        super(control);
        control.getStylesheets().add(ConceptSetSpecificationControlSkin.class
                .getResource("concept-set-specification-control.css").toExternalForm());

        // Each of these wraps, and keeps the height its lines need: a label that is given less than
        // that draws one line cut off with an ellipsis.
        readOnlyLabel = new Label();
        readOnlyLabel.getStyleClass().add("ec-read-only");
        readOnlyLabel.setWrapText(true);
        readOnlyLabel.setMinHeight(Region.USE_PREF_SIZE);
        missingLabel = new Label();
        missingLabel.getStyleClass().add("ec-missing");
        missingLabel.setWrapText(true);
        missingLabel.setMinHeight(Region.USE_PREF_SIZE);
        refusalLabel = new Label();
        refusalLabel.getStyleClass().add("ec-refusal");
        refusalLabel.setWrapText(true);
        refusalLabel.setMinHeight(Region.USE_PREF_SIZE);

        eclArea = new TextArea();
        eclArea.getStyleClass().add("ec-ecl-text");
        eclArea.setPrefRowCount(2);
        eclArea.setWrapText(true);
        eclArea.setPromptText("ECL text");
        HBox.setHgrow(eclArea, Priority.ALWAYS);
        readButton = new Button("Read");
        readButton.getStyleClass().add("ec-read-button");
        Tooltip.install(readButton, new Tooltip("Read this ECL text in as the specification"));
        readButton.setOnAction(e -> readEcl(eclArea.getText()));
        readButton.disableProperty().bind(Bindings.createBooleanBinding(() -> {
            String typed = eclArea.getText();
            return typed == null || typed.isBlank() || typed.strip().equals(control.getEclText());
        }, eclArea.textProperty(), control.eclTextProperty()));
        eclNote = new Label();
        eclNote.getStyleClass().add("ec-missing");
        eclNote.setWrapText(true);
        eclNote.setMinHeight(Region.USE_PREF_SIZE);
        eclRow = new HBox(6, eclArea, readButton);
        eclRow.setAlignment(Pos.TOP_LEFT);
        // Until the specification is complete there is no ECL text to show: the box stays closed,
        // and opens for a person who starts from ECL text they already have.
        pasteButton = new Button("Paste ECL text…");
        pasteButton.getStyleClass().add("ec-paste-button");
        pasteButton.setMinWidth(Region.USE_PREF_SIZE);
        Tooltip.install(pasteButton, new Tooltip("Opens a box for ECL text you already have. Read then makes it"
                + " the specification."));
        pasteButton.setOnAction(e -> openEclText());
        eclNoteRow = new HBox(8, eclNote, pasteButton);
        eclNoteRow.setAlignment(Pos.CENTER_LEFT);
        Label eclHeading = new Label("ECL text");
        eclHeading.getStyleClass().add("ec-heading");
        eclBox = new VBox(2, eclHeading, eclRow, eclNoteRow);
        eclBox.getStyleClass().add("ec-ecl");

        countLabel = new Label();
        countLabel.getStyleClass().add("ec-count");
        showSelection = new ToggleButton("List");
        showSelection.getStyleClass().add("ec-show-selection");
        saveMembers = new Button("Save members…");
        saveMembers.getStyleClass().add("ec-save-members");
        saveMembers.setMinWidth(Region.USE_PREF_SIZE);
        Tooltip.install(saveMembers, new Tooltip("Saves these members as an enumerated set: a membership on each"
                + " member, which Member of and other tools read without working the specification out again."));
        saveMembers.setOnAction(e -> openSave());
        showing(saveMembers, false);
        exportMembers = new Button("Export…");
        exportMembers.getStyleClass().add("ec-export-members");
        exportMembers.setMinWidth(Region.USE_PREF_SIZE);
        Tooltip.install(exportMembers, new Tooltip("Writes these members to a file of tab-separated text: a line for"
                + " each member, with its public identifier, its name and whether it is active, under lines that say"
                + " which specification and view they came from."));
        exportMembers.setOnAction(e -> askExport());
        showing(exportMembers, false);
        countBox = new HBox(8, countLabel, showSelection, saveMembers, exportMembers);
        countBox.setAlignment(Pos.CENTER_LEFT);
        exportSays = new Label();
        exportSays.getStyleClass().addAll("ec-count", "ec-export-says");
        exportSays.setWrapText(true);
        exportSays.setMinHeight(Region.USE_PREF_SIZE);
        showing(exportSays, false);
        // The members are the members under a view: its path, position, modules and allowed states
        // are said under the count, named as the view's STAMP coordinate menu names them.
        stampLabel = new Label();
        stampLabel.getStyleClass().addAll("ec-count", "ec-view-stamp");
        stampLabel.setWrapText(true);
        stampLabel.setMinHeight(Region.USE_PREF_SIZE);
        showing(stampLabel, false);
        // A count is of the store as it was when the count began: a change the view sees, published
        // after that, may make it out of date. It is said, and counted again only when asked: a
        // large set takes a while to count.
        staleLabel = new Label();
        staleLabel.getStyleClass().addAll("ec-count", "ec-stale");
        staleLabel.setWrapText(true);
        staleLabel.setMinHeight(Region.USE_PREF_SIZE);
        HBox.setHgrow(staleLabel, Priority.ALWAYS);
        countAgain = new Button("Count again");
        countAgain.getStyleClass().add("ec-count-again");
        countAgain.setMinWidth(Region.USE_PREF_SIZE);
        Tooltip.install(countAgain, new Tooltip("Works the members out again, from the knowledge base as it is now"));
        countAgain.setOnAction(e -> countAgain());
        staleRow = new HBox(8, staleLabel, countAgain);
        staleRow.setAlignment(Pos.CENTER_LEFT);
        showing(staleRow, false);
        savedLabel = new Label();
        savedLabel.getStyleClass().addAll("ec-count", "ec-saved-members");
        savedLabel.setWrapText(true);
        savedLabel.setMinHeight(Region.USE_PREF_SIZE);
        showing(savedLabel, false);
        memberList = new ConceptSetMemberList();
        memberList.rowFactoryProperty().bind(control.memberRowFactoryProperty());
        memberList.searcherProperty().bind(control.memberSearcherProperty());
        showing(memberList, false);

        Label saveToLabel = new Label("Save to");
        saveToLabel.getStyleClass().add("ec-heading");
        saveToLabel.setMinWidth(Region.USE_PREF_SIZE);
        saveTo = new ComboBox<>();
        saveTo.getStyleClass().add("ec-save-to");
        saveTo.setConverter(new StringConverter<>() {
            @Override
            public String toString(ConceptSetMemberSave.Target target) {
                return target == null ? "" : target.name();
            }

            @Override
            public ConceptSetMemberSave.Target fromString(String name) {
                return null;
            }
        });
        saveTo.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(saveTo, Priority.ALWAYS);
        saveTo.valueProperty().subscribe(this::planSave);
        HBox saveToRow = new HBox(8, saveToLabel, saveTo);
        saveToRow.setAlignment(Pos.CENTER_LEFT);
        saveSays = new Label();
        saveSays.getStyleClass().addAll("ec-count", "ec-save-says");
        saveSays.setWrapText(true);
        saveSays.setMinHeight(Region.USE_PREF_SIZE);
        saveButton = new Button("Save");
        saveButton.getStyleClass().add("ec-save-button");
        saveButton.setOnAction(e -> save());
        saveCancel = new Button("Cancel");
        saveCancel.getStyleClass().add("ec-save-cancel");
        saveCancel.setOnAction(e -> cancelSave());
        HBox saveButtons = new HBox(8, saveButton, saveCancel);
        saveButtons.setAlignment(Pos.CENTER_LEFT);
        savePanel = new VBox(4, saveToRow, saveSays, saveButtons);
        savePanel.getStyleClass().add("ec-save-panel");
        showing(savePanel, false);

        VBox statusBox = new VBox(readOnlyLabel, missingLabel, refusalLabel, eclBox, countBox, staleRow, stampLabel,
                savedLabel, exportSays, savePanel, memberList);
        statusBox.getStyleClass().add("ec-status");
        mainContainer.getChildren().add(statusBox);

        control.lastRefusalProperty().subscribe(message -> {
            refusalLabel.setText(message == null ? "" : message);
            showing(refusalLabel, message != null);
        });
        control.getMissing().subscribe(this::showMissing);
        control.selectionProperty().subscribe(this::showCount);
        showSelection.selectedProperty().subscribe(() -> showCount(control.getSelection()));
        control.memberSaverProperty().subscribe(() -> showCount(control.getSelection()));
        control.memberSaverProperty().subscribe(this::showSaved);
        control.memberExporterProperty().subscribe(() -> showCount(control.getSelection()));
        CommitBroadcaster.subscribe(commits);
        // The advanced search of the list is worked out by the evaluator the members are, so under the same view.
        memberList.advancedProperty().subscribe((was, is) -> searchWithin());
        control.evaluatorProperty().subscribe((was, is) -> searchWithin());
        control.componentSlotFactoryProperty().subscribe((was, is) -> offerWithin());
        control.componentItemResolverProperty().subscribe((was, is) -> offerWithin());
        control.searchWithinProperty().subscribe((was, is) -> rebuildTree(control.getValue()));
        offerWithin();
        ready = true;
        // The tree is drawn again without its editing parts while there is a reason it is read-only.
        showReadOnly(control.getReadOnlyReason());
        control.readOnlyReasonProperty().subscribe((was, reason) -> {
            showReadOnly(reason);
            rebuildTree(control.getValue());
        });
        control.eclConceptsProperty().subscribe(() -> rebuildTree(control.getValue()));
        control.evaluatorProperty().subscribe(() -> rebuildTree(control.getValue()));
        control.descriptionResolverProperty().subscribe(() -> rebuildTree(control.getValue()));
        // The parent rendered once while this skin was still being constructed.
        rebuildTree(control.getValue());
    }

    @Override
    public void dispose() {
        CommitBroadcaster.unsubscribe(commits);
        shown = null;
        countCancelled.set(true);
        saveCancelled.set(true);
        exportCancelled.set(true);
        withinCancelled.set(true);
        savedCancelled.set(true);
        memberList.clear();
        super.dispose();
    }

    private ConceptSetSpecificationControl ecControl() {
        return (ConceptSetSpecificationControl) getSkinnable();
    }

    private void showReadOnly(String reason) {
        readOnlyLabel.setText(reason == null ? "" : reason);
        showing(readOnlyLabel, reason != null);
    }

    /** Editing as the parent decides it, and not while the host gives a reason it is read-only. */
    @Override
    protected boolean isEditable() {
        return super.isEditable() && ecControl().getReadOnlyReason() == null;
    }

    /** True while the host gives a reason the specification is read-only: no edit is applied then. */
    private boolean readOnly() {
        return ecControl().getReadOnlyReason() != null;
    }

    /** Every edit of the tree goes through here, the parent's own included; none is applied while read-only. */
    @Override
    protected void applyTreeEdit(UnaryOperator<DiTreeEntity> edit) {
        if (!readOnly()) {
            super.applyTreeEdit(edit);
        }
    }

    @Override
    public boolean undo() {
        return !readOnly() && super.undo();
    }

    /**
     * Whether a drag carries a component from any place Komet drags one from: the tool's name row
     * takes a dropped concept as the outline's chips do.
     *
     * @param event the drag
     * @return true when it carries a component
     */
    boolean carriesComponent(DragEvent event) {
        return hasDroppableComponent(event);
    }

    /**
     * The component a drag carries, read as the outline's chips read it.
     *
     * @param event the drag
     * @return its nid; {@link Integer#MIN_VALUE} when the drag carries none
     */
    long droppedComponent(DragEvent event) {
        return extractDroppedNid(event);
    }

    @Override
    public boolean redo() {
        return !readOnly() && super.redo();
    }

    @Override
    public boolean canUndo() {
        return !readOnly() && super.canUndo();
    }

    @Override
    public boolean canRedo() {
        return !readOnly() && super.canRedo();
    }

    private static void showing(Node node, boolean show) {
        node.setVisible(show);
        node.setManaged(show);
    }

    private static boolean isSpecification(EntityVertex vertex) {
        return ConceptSetSpecificationSemantic.covers(vertex.getMeaningNid());
    }

    private ConceptSetSpecificationExpression expressionOf(DiTreeEntity tree) {
        if (tree != renderedTree) {
            renderedTree = tree;
            renderedExpression = tree == null ? null : ConceptSetSpecificationExpression.from(tree);
        }
        return renderedExpression;
    }

    private EntityVertex vertexOf(ConceptSetSpecification node) {
        return renderedTree.vertex(node.vertexIndex());
    }

    /**
     * The name a meaning shows: the description the control's resolver gives it, so the name of
     * the view's language and dialects, without the trailing tag a fully qualified name ends in.
     *
     * @param meaning an operator, a comparison or a history profile
     * @return its name
     */
    String nameOf(ConceptFacade meaning) {
        LongFunction<String> names = getSkinnable().getDescriptionResolver();
        String name = names == null ? null : names.apply(meaning.nid());
        if (name == null || name.isBlank()) {
            name = meaning.description();
        }
        String plain = name.replaceFirst("\\s*\\([^()]*\\)\\s*$", "");
        return plain.isBlank() ? name : plain;
    }

    private String nameOfMeaning(ConceptSetSpecificationSemantic semantic) {
        return nameOf(semantic.meaning);
    }

    /*=========================================================================*
     *                                                                         *
     * Under the tree: what is missing, ECL text, the count                    *
     *                                                                         *
     *=========================================================================*/

    @Override
    protected boolean renderEmptyDefinition() {
        // A specification with no tree yet still shows the place to start one from.
        return isEditable();
    }

    @Override
    protected void decorateRootHeader(HBox header, VBox childrenBox) {
        // The parent's root row offers the stated definition's sets; a specification has none.
    }

    @Override
    protected void afterRebuild(DiTreeEntity tree) {
        super.afterRebuild(tree);
        if (!ready) {
            return;
        }
        ConceptSetSpecificationControl control = ecControl();
        boolean specification = tree != null && isSpecification(tree.root());
        boolean editable = isEditable();
        Optional<ConceptSetSpecification> expression = specification
                ? expressionOf(tree).root().expression() : Optional.empty();
        nothingBuilt = expression.isEmpty();
        if (tree == null && editable) {
            // No tree yet: the same top as an empty specification's, Set AND or Set OR and clause 1.
            treeContainer.getChildren().add(clauses(Optional.empty()));
        }
        List<String> missing = specification ? new ConceptSetSpecificationBuilder(tree).completeness() : List.of();
        control.setMissing(missing);
        showMissing();

        EclConcepts concepts = control.getEclConcepts();
        String ecl = null;
        eclRefused = null;
        if (concepts != null && specification && missing.isEmpty()) {
            try {
                ecl = EclWriter.write(tree, concepts);
            } catch (EclRefusal refusal) {
                eclRefused = refusal.getMessage();
            }
        }
        control.setEclText(ecl);
        if (ecl != null) {
            pasting = false;
        }
        showing(eclBox, concepts != null);
        eclArea.setEditable(editable);
        showing(readButton, editable);
        showEclText();
        if (!Objects.equals(ecl, shownEcl)) {
            shownEcl = ecl;
            eclArea.setText(ecl == null ? "" : ecl);
        }
        count(specification && missing.isEmpty() ? tree : null);
    }

    /**
     * What a specification under construction still needs. While nothing is built the next step at
     * the top says where to start, so the line is not drawn then.
     */
    private void showMissing() {
        List<String> missing = ecControl().getMissing();
        missingLabel.setText(missing.isEmpty() ? "" : "Still needs " + String.join(", ", missing) + ".");
        showing(missingLabel, !missing.isEmpty() && isEditable() && !nothingBuilt);
    }

    /**
     * The ECL text under its heading. A complete specification shows its text, which can be edited
     * and read in again. Before that a line says where the text will be, beside a button that opens
     * the box for ECL text a person has to paste in.
     */
    private void showEclText() {
        boolean editable = isEditable();
        boolean open = ecControl().getEclText() != null || (pasting && editable);
        showing(eclRow, open);
        String note = eclRefused != null ? eclRefused : open ? null : ECL_WAITING;
        eclNote.setText(note == null ? "" : note);
        showing(eclNote, note != null);
        boolean paste = editable && !open;
        showing(pasteButton, paste);
        showing(eclNoteRow, note != null || paste);
    }

    /** Opens the ECL text of a specification not yet complete, for text a person pastes in. */
    private void openEclText() {
        if (!isEditable()) {
            return;
        }
        pasting = true;
        showEclText();
        eclArea.requestFocus();
    }

    /**
     * Reads ECL text in as the specification, in place of the tree shown; the edit can be undone.
     *
     * @param text a specification in the syntax of ECL 2.3
     * @return true when the text is the specification now; false when it was refused, and the
     *         refusal is shown under the tree
     */
    boolean readEcl(String text) {
        ConceptSetSpecificationControl control = ecControl();
        EclConcepts concepts = control.getEclConcepts();
        if (concepts == null || !isEditable()) {
            control.setLastRefusal(concepts == null
                    ? "ECL text cannot be read here: nothing is set to find its concepts by"
                    : "This specification is shown read-only");
            return false;
        }
        try {
            DiTreeEntity read = EclReader.read(text == null ? "" : text, concepts);
            applyTreeEdit(tree -> read);
            control.setLastRefusal(null);
            return true;
        } catch (EclRefusal | ConceptSetSpecificationRefusal refusal) {
            control.setLastRefusal(refusal.getMessage());
            return false;
        }
    }

    /**
     * Puts a specification in place of the tree shown, as one edit that can be undone.
     *
     * @param tree the specification's tree
     * @return true when the tree is the specification now; false when the control is not editing
     */
    boolean replace(DiTreeEntity tree) {
        if (tree == null || !isEditable()) {
            return false;
        }
        applyTreeEdit(shown -> tree);
        ecControl().setLastRefusal(null);
        return true;
    }

    /**
     * Takes everything out of the specification, leaving its root; the top goes back to Set AND.
     *
     * @return true when there was an expression and it was taken out
     */
    boolean clear() {
        DiTreeEntity tree = getSkinnable().getValue();
        if (tree == null || !isSpecification(tree.root()) || tree.successors(tree.root()).isEmpty()) {
            return false;
        }
        join = ConceptSetSpecificationSemantic.SET_AND;
        openClause = false;
        return ecEdit(builder -> builder.root().expression().ifPresent(builder::remove));
    }

    /**
     * Works out, off the application thread, the members of the set: the concepts a complete
     * specification matches under the view. A count still running for an earlier tree is cancelled.
     *
     * @param tree the complete specification, or null when there is nothing to count
     */
    private void count(DiTreeEntity tree) {
        ConceptSetSpecificationControl control = ecControl();
        ConceptSetSpecificationEvaluator evaluator = control.getEvaluator();
        // Nothing built has nothing to count yet; the next step at the top is what to read then.
        showing(countBox, evaluator != null && !nothingBuilt);
        if (tree == countedTree && evaluator == countedBy) {
            return;
        }
        countedTree = tree;
        countedBy = evaluator;
        countCancelled.set(true);
        AtomicBoolean cancelled = new AtomicBoolean();
        countCancelled = cancelled;
        control.setSelection(null);
        if (evaluator == null || tree == null) {
            countLabel.setText(evaluator == null ? "" : COUNTED_WHEN_COMPLETE);
            return;
        }
        countLabel.setText("Counting…");
        Thread.ofVirtual().name("concept-set-specification-count").start(() -> {
            try {
                ConceptSetSpecificationResult result = evaluator.evaluate(tree, cancelled::get);
                Platform.runLater(() -> {
                    if (!cancelled.get()) {
                        control.setSelection(result);
                    }
                });
            } catch (CancellationException stopped) {
                // a later tree is being counted in its place
            } catch (RuntimeException notCounted) {
                Platform.runLater(() -> {
                    if (!cancelled.get()) {
                        countLabel.setText("Not counted: " + notCounted.getMessage());
                    }
                });
            }
        });
    }

    /**
     * Shows how many members the set has, the STAMP of the view they were counted under and, when
     * asked for, their names.
     */
    private void showCount(ConceptSetSpecificationResult result) {
        boolean another = result != shown;
        shown = result;
        if (result != staleFor) {
            // what the line said of changes after a count is of another count than this
            staleFor = null;
            staleLabel.setText("");
            showing(staleRow, false);
        }
        if (another && result != null) {
            laterThan(result);
        }
        if (another) {
            showSaved();
        }
        showing(showSelection, result != null && result.size() > 0);
        // A set counted to have no members is saved too: it retires the members a saved set has.
        showing(saveMembers, result != null && getSkinnable() != null && ecControl().getMemberSaver() != null);
        showing(exportMembers, result != null && result.size() > 0 && getSkinnable() != null
                && ecControl().getMemberExporter() != null);
        if (result != exportedFor && !exporting) {
            // what an export said was of other members than these
            exportedFor = null;
            exportSays.setText("");
            showing(exportSays, false);
        }
        if (savePanel.isVisible() && result != saveFor && !saving && !saveSaid) {
            // the members the panel was opened for are not the members now
            closeSave();
        }
        boolean list = result != null && result.size() > 0 && showSelection.isSelected();
        showing(memberList, list);
        showing(stampLabel, result != null);
        if (result == null) {
            stampLabel.setText("");
            listed = null;
            memberList.clear();
            return;
        }
        countLabel.setText(result.memberCount() + " · counted " + result.countedAtShown());
        stampLabel.setText(result.viewStamp());
        if (!list) {
            // Not listed: the names of a large set are not read until they are asked for.
            listed = null;
            memberList.clear();
            return;
        }
        LongFunction<String> names = getSkinnable().getDescriptionResolver();
        if (listed != result || listedBy != names) {
            listed = result;
            listedBy = names;
            memberList.show(result.conceptNids().toArray(), names == null ? ComponentText::identifier : names);
        }
    }

    /*=========================================================================*
     *                                                                         *
     * Changes published after a count, and the saved members                  *
     *                                                                         *
     *=========================================================================*/

    /**
     * Looks, off the application thread, for changes the view sees that were published after the
     * members were counted and before they were shown: a commit made while a count runs.
     */
    private void laterThan(ConceptSetSpecificationResult result) {
        Thread.ofVirtual().name("concept-set-later-changes").start(() -> {
            OptionalLong newest = LaterChanges.newestSeenAfter(result.view(), result.countedAt(), result.readsSets());
            newest.ifPresent(time -> Platform.runLater(() -> mayBeOutOfDate(result, time)));
        });
    }

    /**
     * A commit, heard on the committing thread: whether the view of the members shown sees a change
     * of it is worked out off that thread, which a commit is not kept waiting for. The saved members
     * are read again too: the commit may be of a save, or of a change after one.
     */
    private void committed(CommitNotification commit) {
        ConceptSetSpecificationResult result = shown;
        Thread.ofVirtual().name("concept-set-commit-heard").start(() -> {
            if (result != null) {
                LaterChanges.seenAfter(result.view(), result.countedAt(), commit, result.readsSets())
                        .ifPresent(time -> Platform.runLater(() -> mayBeOutOfDate(result, time)));
            }
            Platform.runLater(this::showSaved);
        });
    }

    /** Says the members shown may be out of date: the view sees a change published after their count. */
    private void mayBeOutOfDate(ConceptSetSpecificationResult result, long changed) {
        if (result != shown || getSkinnable() == null) {
            return;
        }
        if (staleFor == result && changed <= staleSince) {
            return;
        }
        staleFor = result;
        staleSince = changed;
        staleLabel.setText("May be out of date: changes were published at "
                + ConceptSetSpecificationResult.shown(changed) + ", after the count.");
        showing(staleRow, true);
    }

    /** Counts the members again, from the knowledge base as it is now. */
    private void countAgain() {
        DiTreeEntity again = countedTree;
        countedTree = null;
        count(again);
    }

    /**
     * Reads, off the application thread, the members the set being specified has saved, and says
     * how many, when they were counted and whether changes the view sees were published after that.
     * Says nothing for a set that has no saved members, and in the editor of a search within the
     * members, which saves none.
     */
    private void showSaved() {
        savedCancelled.set(true);
        AtomicBoolean cancelled = new AtomicBoolean();
        savedCancelled = cancelled;
        ConceptSetMemberSaver saver = getSkinnable() == null || within() ? null : ecControl().getMemberSaver();
        if (saver == null) {
            savedLabel.setText("");
            showing(savedLabel, false);
            return;
        }
        Thread.ofVirtual().name("concept-set-saved-members").start(() -> {
            String says;
            boolean outOfDate;
            try {
                Optional<ConceptSetMemberSave.SavedMembers> saved = saver.saved(cancelled::get);
                says = saved.map(ConceptSetMemberSave.SavedMembers::says).orElse("");
                outOfDate = saved.isPresent() && saved.get().mayBeOutOfDate();
            } catch (CancellationException stopped) {
                return;
            } catch (RuntimeException notRead) {
                says = "The saved members could not be read: " + notRead.getMessage();
                outOfDate = false;
            }
            String line = says;
            boolean stale = outOfDate;
            Platform.runLater(() -> {
                if (cancelled.get() || getSkinnable() == null) {
                    return;
                }
                savedLabel.setText(line);
                savedLabel.pseudoClassStateChanged(OUT_OF_DATE, stale);
                showing(savedLabel, !line.isEmpty());
            });
        });
    }

    /*=========================================================================*
     *                                                                         *
     * The advanced search within the members                                  *
     *                                                                         *
     *=========================================================================*/

    /** True for the editor of a search within the members of a set: it words its lines for a search. */
    private boolean within() {
        return getSkinnable() != null && ecControl().isSearchWithin();
    }

    /**
     * Offers the list of members its advanced search where this editor could edit one: where it
     * has what a chip's search and a concept's name are made by. The editor of a search offers
     * none of its own. A specification that is read-only here, as while someone else's edit of it
     * is waiting, is still searched within: the search is written nowhere.
     */
    private void offerWithin() {
        ConceptSetSpecificationControl control = ecControl();
        boolean can = control != null && !control.isSearchWithin()
                && control.getComponentSlotFactory() != null && control.getComponentItemResolver() != null;
        memberList.advancedEditorProperty().set(can ? withinEditor : null);
    }

    /**
     * Makes the editor of the advanced search (KEC, 2026-12-11): a concept set specification that
     * is applied within the members, built with the clause editor a specification is built with.
     * It reads names and searches for concepts as this editor does. It is of no set and is stored
     * nowhere, so it has no title, no ECL text and no count of its own; the list says how many
     * members it keeps.
     */
    private Node makeWithin() {
        ConceptSetSpecificationControl outer = ecControl();
        ConceptSetSpecificationControl editor = new ConceptSetSpecificationControl();
        editor.setSearchWithin(true);
        editor.setTitleVisible(false);
        editor.componentItemResolverProperty().bind(outer.componentItemResolverProperty());
        editor.descriptionResolverProperty().bind(outer.descriptionResolverProperty());
        editor.definitionResolverProperty().bind(outer.definitionResolverProperty());
        editor.componentSlotFactoryProperty().bind(outer.componentSlotFactoryProperty());
        editor.setMaxWidth(Double.MAX_VALUE);
        editor.setValue(ConceptSetSpecificationControl.emptySpecification());
        editor.valueProperty().subscribe((was, is) -> searchWithin());
        within = editor;
        Button again = new Button("Start the search again");
        again.getStyleClass().add("ec-search-start-again");
        Tooltip.install(again, new Tooltip("Take every clause out of the search; every member is listed again"));
        again.setOnAction(e -> editor.clear());
        VBox box = new VBox(4, editor, again);
        box.getStyleClass().add("ec-search-within-editor");
        return box;
    }

    /**
     * Works out, off the application thread, which concepts the clauses of the advanced search
     * match under the view, and gives them to the list, which keeps the members among them. While
     * the clauses are not complete, or Advanced is not chosen, the list keeps every member. A
     * search still running for earlier clauses is cancelled.
     */
    private void searchWithin() {
        ConceptSetSpecificationControl editor = within;
        ConceptSetSpecificationEvaluator evaluator = getSkinnable() == null ? null : ecControl().getEvaluator();
        DiTreeEntity clauses = editor == null || evaluator == null || !memberList.advancedProperty().get()
                ? null : editor.getValue();
        if (clauses != null && (!isSpecification(clauses.root()) || clauses.successors(clauses.root()).isEmpty()
                || !new ConceptSetSpecificationBuilder(clauses).completeness().isEmpty())) {
            clauses = null;
        }
        if (clauses == withinTree && evaluator == withinBy) {
            return;
        }
        DiTreeEntity tree = clauses;
        withinTree = tree;
        withinBy = evaluator;
        withinCancelled.set(true);
        AtomicBoolean cancelled = new AtomicBoolean();
        withinCancelled = cancelled;
        if (tree == null) {
            memberList.advancedSaysProperty().set(null);
            memberList.advancedKeptProperty().set(null);
            return;
        }
        memberList.advancedSaysProperty().set(WORKING_OUT_WITHIN);
        Thread.ofVirtual().name("concept-set-member-search-within").start(() -> {
            try {
                ConceptSetSpecificationResult matched = evaluator.evaluate(tree, cancelled::get);
                Platform.runLater(() -> {
                    if (!cancelled.get()) {
                        memberList.advancedSaysProperty().set(null);
                        memberList.advancedKeptProperty().set(matched.conceptNids());
                    }
                });
            } catch (CancellationException stopped) {
                // later clauses are being worked out in their place
            } catch (RuntimeException notWorkedOut) {
                Platform.runLater(() -> {
                    if (!cancelled.get()) {
                        memberList.advancedKeptProperty().set(null);
                        memberList.advancedSaysProperty().set("Not worked out: " + notWorkedOut.getMessage());
                    }
                });
            }
        });
    }

    /*=========================================================================*
     *                                                                         *
     * Writing the members to a file                                           *
     *                                                                         *
     *=========================================================================*/

    /** Asks a person where the file of the members goes, and writes it there. */
    private void askExport() {
        ConceptSetSpecificationControl control = ecControl();
        ConceptSetMemberExporter exporter = control.getMemberExporter();
        if (exporter == null || control.getSelection() == null || exporting) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export the members");
        chooser.setInitialFileName(exporter.fileName());
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Tab-separated text", "*.tsv", "*.txt"));
        File folder = lastExportFolder;
        if (folder != null && folder.isDirectory()) {
            chooser.setInitialDirectory(folder);
        }
        Scene scene = control.getScene();
        File file = chooser.showSaveDialog(scene == null ? null : scene.getWindow());
        if (file != null) {
            lastExportFolder = file.getParentFile();
            exportTo(file.toPath());
        }
    }

    /**
     * Writes the members to a file, off the application thread, and says under the count what was
     * written and where, or why nothing was.
     *
     * @param file the file to write; one that is there already is replaced
     * @return true when the export was started
     */
    boolean exportTo(Path file) {
        ConceptSetSpecificationControl control = ecControl();
        ConceptSetMemberExporter exporter = control.getMemberExporter();
        ConceptSetSpecificationResult members = control.getSelection();
        if (file == null || exporter == null || members == null || exporting) {
            return false;
        }
        exporting = true;
        exportedFor = members;
        exportMembers.setDisable(true);
        exportSays.setText("Writing the members to " + file.getFileName() + "…");
        showing(exportSays, true);
        String ecl = control.getEclText();
        LongFunction<String> resolver = control.getDescriptionResolver();
        LongFunction<String> names = resolver == null ? ComponentText::identifier : resolver;
        AtomicBoolean cancelled = new AtomicBoolean();
        exportCancelled = cancelled;
        Thread.ofVirtual().name("concept-set-member-export").start(() -> {
            ConceptSetMemberExport.Exported exported;
            try {
                exported = exporter.export(file, members, ecl, names, cancelled::get);
            } catch (RuntimeException e) {
                exported = new ConceptSetMemberExport.Exported(false, "The members could not be written: "
                        + e.getMessage());
            }
            ConceptSetMemberExport.Exported outcome = exported;
            Platform.runLater(() -> {
                exporting = false;
                exportMembers.setDisable(false);
                exportSays.setText(outcome.message());
                showing(exportSays, true);
            });
        });
        return true;
    }

    /*=========================================================================*
     *                                                                         *
     * Saving the members as an enumerated set                                 *
     *                                                                         *
     *=========================================================================*/

    /** The work the panel starts next; the work it started before is no longer wanted. */
    private AtomicBoolean nextSaveWork() {
        saveCancelled.set(true);
        saveCancelled = new AtomicBoolean();
        return saveCancelled;
    }

    /**
     * Opens the panel that saves the members as an enumerated set, and reads, off the application
     * thread, the sets they can be saved to: the set being specified first, which is chosen.
     */
    private void openSave() {
        ConceptSetSpecificationControl control = ecControl();
        ConceptSetMemberSaver saver = control.getMemberSaver();
        ConceptSetSpecificationResult members = control.getSelection();
        if (saver == null || members == null) {
            return;
        }
        saveFor = members;
        saveSaid = false;
        saveTo.getItems().clear();
        saveTo.setValue(null);
        saveTo.setDisable(true);
        saveButton.setDisable(true);
        showing(saveButton, true);
        saveCancel.setText("Cancel");
        saveCancel.setDisable(false);
        saveSays.setText("Reading the sets of the knowledge base…");
        saveMembers.setDisable(true);
        showing(savePanel, true);
        AtomicBoolean cancelled = nextSaveWork();
        Thread.ofVirtual().name("concept-set-member-save-targets").start(() -> {
            List<ConceptSetMemberSave.Target> targets;
            String notRead = null;
            try {
                targets = saver.targets();
            } catch (RuntimeException e) {
                targets = List.of();
                notRead = "The sets could not be read: " + e.getMessage();
            }
            List<ConceptSetMemberSave.Target> read = targets;
            String said = notRead;
            Platform.runLater(() -> {
                if (cancelled.get()) {
                    return;
                }
                if (read.isEmpty()) {
                    saveSays.setText(said == null ? NAME_THE_SET_TO_SAVE : said);
                    return;
                }
                saveTo.getItems().setAll(read);
                saveTo.setDisable(false);
                // Choosing the set works out what saving to it would change.
                saveTo.setValue(read.getFirst());
            });
        });
    }

    /**
     * Works out, off the application thread, what saving to the chosen set would change, and says
     * it: how many members are added, how many retired and how many stay. Nothing is written.
     */
    private void planSave(ConceptSetMemberSave.Target target) {
        ConceptSetMemberSaver saver = ecControl().getMemberSaver();
        ConceptSetSpecificationResult members = saveFor;
        if (target == null || saver == null || members == null || saving || !savePanel.isVisible()) {
            return;
        }
        saveSaid = false;
        showing(saveButton, true);
        saveCancel.setText("Cancel");
        saveButton.setDisable(true);
        saveSays.setText("Working out what would change…");
        AtomicBoolean cancelled = nextSaveWork();
        Thread.ofVirtual().name("concept-set-member-save-plan").start(() -> {
            ConceptSetMemberSave.Plan plan;
            try {
                plan = saver.plan(target, members, cancelled::get);
            } catch (CancellationException stopped) {
                return;
            } catch (RuntimeException e) {
                Platform.runLater(() -> {
                    if (!cancelled.get()) {
                        saveSays.setText("What would change could not be worked out: " + e.getMessage());
                    }
                });
                return;
            }
            Platform.runLater(() -> {
                if (!cancelled.get()) {
                    saveSays.setText(plan.says());
                    saveButton.setDisable(!plan.canSave());
                }
            });
        });
    }

    /**
     * Saves the members to the chosen set, off the application thread, as one unpublished change,
     * and says what was saved. Cancel while it runs gives the save up, which leaves nothing written.
     */
    private void save() {
        ConceptSetMemberSaver saver = ecControl().getMemberSaver();
        ConceptSetMemberSave.Target target = saveTo.getValue();
        ConceptSetSpecificationResult members = saveFor;
        if (target == null || saver == null || members == null || saving) {
            return;
        }
        saving = true;
        saveTo.setDisable(true);
        saveButton.setDisable(true);
        saveSays.setText("Saving…");
        AtomicBoolean cancelled = nextSaveWork();
        Thread.ofVirtual().name("concept-set-member-save").start(() -> {
            ConceptSetMemberSave.Saved saved;
            try {
                saved = saver.save(target, members, cancelled::get);
            } catch (RuntimeException e) {
                saved = new ConceptSetMemberSave.Saved(false, "The members could not be saved: " + e.getMessage());
            }
            ConceptSetMemberSave.Saved outcome = saved;
            // What a save did is said whether or not the person gave it up: it may have finished first.
            Platform.runLater(() -> {
                saving = false;
                saveSaid = true;
                saveSays.setText(outcome.message());
                showing(saveButton, false);
                saveTo.setDisable(false);
                saveCancel.setDisable(false);
                saveCancel.setText("Close");
            });
        });
    }

    /** Cancel: gives up a save that is running, or closes the panel. */
    private void cancelSave() {
        if (saving) {
            saveCancelled.set(true);
            saveCancel.setDisable(true);
            saveSays.setText("Giving up the save…");
            return;
        }
        closeSave();
    }

    private void closeSave() {
        saveCancelled.set(true);
        saveFor = null;
        saveSaid = false;
        showing(savePanel, false);
        saveMembers.setDisable(false);
    }

    /*=========================================================================*
     *                                                                         *
     * Edits                                                                   *
     *                                                                         *
     *=========================================================================*/

    /** Finds, in a builder over the tree as it stands when an edit runs, the vertex the edit is about. */
    @FunctionalInterface
    private interface Where extends Function<ConceptSetSpecificationBuilder, ConceptSetSpecification> {
    }

    private static Where at(UUID vertexId) {
        return builder -> in(builder, vertexId, ConceptSetSpecification.class);
    }

    /** The adaptor for a vertex in a builder's live view, by the vertex's identity. */
    private static <A extends ConceptSetSpecification> A in(ConceptSetSpecificationBuilder builder, UUID vertexId,
                                                         Class<A> type) {
        ConceptSetSpecification node = builder.expression().vertex(vertexId);
        if (!type.isInstance(node)) {
            throw new ConceptSetSpecificationRefusal("The tree changed under the edit; try it again");
        }
        return type.cast(node);
    }

    /**
     * Applies an edit through the specification's builder and the parent's tree-level edit path, so
     * it can be undone. A refusal leaves the tree as it was, re-renders it (closing any open
     * search control or choice) and is shown under the tree.
     *
     * @param edit the edit, applied to a builder over the current tree
     * @return true when the edit was applied; false when the builder refused it, and while the
     *         specification is read-only
     */
    protected boolean ecEdit(Consumer<ConceptSetSpecificationBuilder> edit) {
        if (readOnly()) {
            return false;
        }
        try {
            applyTreeEdit(tree -> {
                ConceptSetSpecificationBuilder builder = tree == null
                        ? new ConceptSetSpecificationBuilder()
                        : new ConceptSetSpecificationBuilder(tree);
                edit.accept(builder);
                return builder.asDiTree();
            });
            ecControl().setLastRefusal(null);
            return true;
        } catch (ConceptSetSpecificationRefusal refusal) {
            ecControl().setLastRefusal(refusal.getMessage());
            rebuildTree(getSkinnable().getValue());
            return false;
        }
    }

    /**
     * Adds a vertex of a meaning beneath a vertex, with no properties set yet.
     *
     * @param parentId the vertex it is to sit under
     * @param meaning  any meaning but the root and the concept reference
     * @return true when the vertex was added
     */
    boolean add(UUID parentId, ConceptSetSpecificationSemantic meaning) {
        return ecEdit(builder -> builder.add(target(builder, parentId), meaning));
    }

    /**
     * Adds a concept beneath a vertex.
     *
     * @param parentId   the vertex it is to sit under
     * @param conceptNid the concept
     * @return true when the concept was added
     */
    boolean addConcept(UUID parentId, long conceptNid) {
        return ecEdit(builder -> builder.concept(target(builder, parentId), ConceptFacade.make(conceptNid)));
    }

    /**
     * Where an addition to a vertex lands. An attribute group has one test or one set of them,
     * and the outline lists a group's tests beneath it with no row for the set between; so a
     * further test added to a group joins its first by Set AND, or goes into the set already
     * there.
     */
    private static ConceptSetSpecification target(ConceptSetSpecificationBuilder builder, UUID parentId) {
        ConceptSetSpecification parent = in(builder, parentId, ConceptSetSpecification.class);
        if (parent.semantic().shape == Shape.GROUP && parent.children().size() == 1) {
            ConceptSetSpecification within = parent.children().get(0);
            return within.semantic().shape == Shape.SET
                    ? within
                    : builder.wrap(within, ConceptSetSpecificationSemantic.SET_AND);
        }
        return parent;
    }

    /**
     * Where a clause added to the whole specification lands: as its expression when it has none,
     * into its expression when that is a Set AND or a Set OR, and otherwise beside its expression,
     * the two joined by the Set AND or Set OR chosen at the top.
     */
    private ConceptSetSpecification wholeTarget(ConceptSetSpecificationBuilder builder) {
        Optional<ConceptSetSpecification> expression = builder.root().expression();
        if (expression.isEmpty()) {
            return builder.root();
        }
        return expression.get().semantic().shape == Shape.SET
                ? expression.get()
                : builder.wrap(expression.get(), join);
    }

    /**
     * Adds a clause of a meaning to the whole specification: as its expression when it has none,
     * into its expression when that is a Set AND or a Set OR, and otherwise beside its
     * expression, the two joined by the Set AND or Set OR chosen at the top.
     *
     * @param meaning any meaning but the root and the concept reference
     * @return true when the vertex was added
     */
    boolean addToWhole(ConceptSetSpecificationSemantic meaning) {
        return ecEdit(builder -> builder.add(wholeTarget(builder), meaning));
    }

    /**
     * Adds a clause naming a concept to the whole specification, where {@link #addToWhole} would
     * put any other clause.
     *
     * @param conceptNid the concept
     * @return true when the concept was added
     */
    boolean addConceptToWhole(long conceptNid) {
        return ecEdit(builder -> builder.concept(wholeTarget(builder), ConceptFacade.make(conceptNid)));
    }

    /**
     * Chooses Set AND or Set OR at the top. When the clauses are joined the set that joins them
     * changes, and the edit can be undone; before that the choice is held until the second clause.
     *
     * @param meaning Set AND or Set OR
     * @return true when the choice was taken
     */
    boolean chooseJoin(ConceptSetSpecificationSemantic meaning) {
        if (meaning.shape != Shape.SET || readOnly()) {
            return false;
        }
        Optional<SetOperation> top = topSet();
        join = meaning;
        if (top.isPresent()) {
            if (top.get().semantic() == meaning) {
                return true;
            }
            UUID setId = top.get().vertexUUID();
            return ecEdit(builder -> builder.changeMeaning(in(builder, setId, ConceptSetSpecification.class), meaning));
        }
        rebuildTree(getSkinnable().getValue());
        return true;
    }

    /**
     * Opens a further clause: a numbered row with a search for its concept, which holds nothing
     * until a concept or an operator is chosen in it.
     *
     * @return true when the clause was opened
     */
    boolean openClause() {
        if (readOnly() || nothingBuilt) {
            // An empty specification has its first clause open already.
            return false;
        }
        openClause = true;
        rebuildTree(getSkinnable().getValue());
        return true;
    }

    /** The Set AND or Set OR that joins the clauses of the specification shown, when they are joined. */
    private Optional<SetOperation> topSet() {
        DiTreeEntity tree = getSkinnable().getValue();
        if (tree == null || !isSpecification(tree.root())) {
            return Optional.empty();
        }
        return expressionOf(tree).root().expression()
                .filter(SetOperation.class::isInstance).map(SetOperation.class::cast);
    }

    /**
     * Puts a new vertex in a vertex's place, with that vertex beneath it.
     *
     * @param vertexId the vertex to stand beneath the new one
     * @param meaning  the new vertex's meaning
     * @return true when the builder accepted it
     */
    boolean wrap(UUID vertexId, ConceptSetSpecificationSemantic meaning) {
        return ecEdit(builder -> builder.wrap(in(builder, vertexId, ConceptSetSpecification.class), meaning));
    }

    /**
     * Takes a vertex with one child away, its child standing in its place.
     *
     * @param vertexId the vertex to take away
     * @return true when the builder accepted it
     */
    boolean unwrap(UUID vertexId) {
        return ecEdit(builder -> builder.unwrap(in(builder, vertexId, ConceptSetSpecification.class)));
    }

    /**
     * Removes a vertex and everything beneath it. A set that joins a group's tests, and that the
     * outline gives no row of its own, goes with its last test and gives way to its one remaining
     * test, so a group is never left with a set of one. So does the set that joins the clauses of
     * the whole specification: one clause left stands alone, under the choice held at the top.
     *
     * @param vertexId the vertex to remove
     * @return true when the builder accepted it
     */
    boolean remove(UUID vertexId) {
        return ecEdit(builder -> {
            ConceptSetSpecification vertex = in(builder, vertexId, ConceptSetSpecification.class);
            Optional<UUID> joining = joiningSet(builder, vertex).or(() -> joiningClauses(builder, vertex));
            builder.remove(vertex);
            joining.ifPresent(setId -> giveWay(builder, setId));
        });
    }

    /** The set a vertex is in, when it is the set that joins the clauses of the whole specification. */
    private static Optional<UUID> joiningClauses(ConceptSetSpecificationBuilder builder,
                                                 ConceptSetSpecification vertex) {
        return builder.expression().parentOf(vertex)
                .filter(set -> set.semantic().shape == Shape.SET)
                .filter(set -> builder.expression().parentOf(set)
                        .map(parent -> parent.semantic().shape == Shape.ROOT).orElse(false))
                .map(ConceptSetSpecification::vertexUUID);
    }

    /** The set a vertex is in, when it is the set that joins an attribute group's tests. */
    private static Optional<UUID> joiningSet(ConceptSetSpecificationBuilder builder, ConceptSetSpecification vertex) {
        return builder.expression().parentOf(vertex)
                .filter(set -> set.semantic().shape == Shape.SET)
                .filter(set -> builder.expression().parentOf(set)
                        .map(group -> group.semantic().shape == Shape.GROUP).orElse(false))
                .map(ConceptSetSpecification::vertexUUID);
    }

    /** A set that joined a group's tests goes with its last test, and gives way to its one remaining test. */
    private static void giveWay(ConceptSetSpecificationBuilder builder, UUID setId) {
        ConceptSetSpecification set = in(builder, setId, ConceptSetSpecification.class);
        if (set.children().isEmpty()) {
            builder.remove(set);
        } else if (set.children().size() == 1) {
            builder.unwrap(set);
        }
    }

    /**
     * Chooses the operator over a vertex from the choices that exclude each other: for a
     * hierarchy, top, bottom or membership operator, another of its kind, or none, which takes
     * the operator away; for any other vertex, a hierarchy operator to put over it.
     *
     * @param vertexId the operator, or the vertex to put one over
     * @param operator the operator chosen, or null for none
     * @return true when the builder accepted it
     */
    boolean chooseOperator(UUID vertexId, ConceptSetSpecificationSemantic operator) {
        return ecEdit(builder -> {
            ConceptSetSpecification vertex = in(builder, vertexId, ConceptSetSpecification.class);
            boolean isOperator = isOperator(vertex.semantic());
            if (!isOperator) {
                if (operator != null) {
                    builder.wrap(vertex, operator);
                }
            } else if (operator == null) {
                if (vertex.children().isEmpty()) {
                    builder.remove(vertex);
                } else {
                    builder.unwrap(vertex);
                }
            } else if (operator != vertex.semantic()) {
                builder.changeMeaning(vertex, operator);
            }
        });
    }

    private static boolean isOperator(ConceptSetSpecificationSemantic semantic) {
        return switch (semantic.shape) {
            case HIERARCHY, EXTREME, MEMBERSHIP -> true;
            case ROOT, CONCEPT, ANY, SET, DIFFERENCE, ATTRIBUTE, GROUP, COUNT, PROJECTION, HISTORY, VALUE_FILTER,
                 TIME_FILTER -> false;
        };
    }

    @Override
    protected void applyChipEdit(EntityVertex vertex, ChipKind kind, long newConceptNid) {
        if (!isSpecification(vertex)) {
            super.applyChipEdit(vertex, kind, newConceptNid);
            return;
        }
        UUID vertexId = vertex.asUuid();
        ecEdit(builder -> builder.setConcept(in(builder, vertexId, ConceptReference.class),
                ConceptFacade.make(newConceptNid)));
    }

    @Override
    protected boolean admitsChild(EntityVertex clause, EntityVertex child, DiTreeEntity tree) {
        if (!isSpecification(clause) || !isSpecification(child)) {
            return super.admitsChild(clause, child, tree);
        }
        // The builder is the one judge of a move: try it on a copy and see whether it refuses.
        try {
            move(new ConceptSetSpecificationBuilder(tree), child.asUuid(), clause.asUuid());
            return true;
        } catch (ConceptSetSpecificationRefusal refused) {
            return false;
        }
    }

    /**
     * Moves a vertex to the end of another vertex's children, as the outline shows them: a test
     * moved onto an attribute group joins the group's tests, a test moved onto its own group goes
     * to the end of them, and a test moved out of a group leaves no set of one behind.
     */
    private static void move(ConceptSetSpecificationBuilder builder, UUID childId, UUID targetId) {
        ConceptSetSpecification moving = in(builder, childId, ConceptSetSpecification.class);
        Optional<ConceptSetSpecification> parent = builder.expression().parentOf(moving);
        Optional<UUID> joining = joiningSet(builder, moving);
        boolean ownParent = parent.isPresent() && parent.get().vertexUUID().equals(targetId);
        boolean ownGroup = joining.isPresent() && builder.expression().parentOf(parent.get())
                .map(group -> group.vertexUUID().equals(targetId)).orElse(false);
        if (ownParent || ownGroup) {
            builder.move(moving, parent.get());
            return;
        }
        ConceptSetSpecification target = target(builder, targetId);
        builder.move(in(builder, childId, ConceptSetSpecification.class), target);
        joining.ifPresent(setId -> giveWay(builder, setId));
    }

    @Override
    protected Optional<EntityVertex> containerOf(EntityVertex clause, DiTreeEntity tree) {
        // A specification's vertex takes its children directly; there is no conjunction beneath it.
        return isSpecification(clause) ? Optional.of(clause) : super.containerOf(clause, tree);
    }

    @Override
    public boolean moveVertex(EntityVertex child, EntityVertex targetClause) {
        if (child == null || targetClause == null || !isSpecification(child) || !isSpecification(targetClause)) {
            return super.moveVertex(child, targetClause);
        }
        UUID childId = child.asUuid();
        UUID targetId = targetClause.asUuid();
        // Through the builder, so a move that breaks a rule is refused with its reason.
        return ecEdit(builder -> move(builder, childId, targetId));
    }

    /*=========================================================================*
     *                                                                         *
     * The outline                                                             *
     *                                                                         *
     *=========================================================================*/

    /** One row of the outline, with the place beneath it where a choice opens. */
    private static final class Line {
        final HBox row = new HBox();
        final VBox box = new VBox(row);
        private Node choice;

        Line(String styleClass) {
            row.getStyleClass().addAll(styleClass, "ec-row");
            row.setAlignment(Pos.CENTER_LEFT);
            box.getStyleClass().add("ec-line");
        }

        void add(Node... nodes) {
            row.getChildren().addAll(nodes);
        }

        /** Opens a choice beneath the row, or closes the one that is open. */
        void toggle(Supplier<Node> opened) {
            if (choice != null) {
                close();
            } else {
                choice = opened.get();
                box.getChildren().add(1, choice);
            }
        }

        void close() {
            if (choice != null) {
                box.getChildren().remove(choice);
                choice = null;
            }
        }
    }

    @Override
    protected Node buildVertex(EntityVertex vertex, DiTreeEntity tree) {
        if (!ready) {
            return new VBox();
        }
        if (!isSpecification(vertex)) {
            return super.buildVertex(vertex, tree);
        }
        ConceptSetSpecification node = expressionOf(tree).vertex(vertex.asUuid());
        return node == null ? super.buildVertex(vertex, tree) : outline(node);
    }

    /** Whether a vertex, with everything beneath it, can stand in one row. */
    private boolean inline(ConceptSetSpecification node) {
        return switch (node) {
            case ConceptReference _ -> true;
            case AnyConcept _ -> true;
            case Unary unary when isOperator(unary.semantic()) -> unary.operand().map(this::inline).orElse(true);
            default -> false;
        };
    }

    private Node outline(ConceptSetSpecification node) {
        if (node instanceof ConceptSetSpecification.Root root) {
            return wholeOutline(root);
        }
        if (inline(node)) {
            Line line = new Line("ditree-concept-row");
            lead(line, node, () -> line.box);
            inlineInto(line, node);
            trail(line, node, null);
            return line.box;
        }
        return switch (node) {
            case SetOperation set -> setClause(set);
            case AttributeRefinement refinement -> refinementOutline(refinement);
            case AttributeGroup group -> groupClause(group);
            case AttributeCount count -> countClause(count);
            case Difference difference -> orderedClause(difference, "ec-difference", difference.from(),
                    difference.without(), "−", "Choose the set taken from", "Choose the set taken away");
            case Projection projection -> orderedClause(projection, "ec-projection", projection.source(),
                    projection.attribute(), ".", "Choose the set whose attribute is read", "Choose the attribute");
            case ValueFilter filter -> orderedClause(filter, "ec-filter", filter.filtered(), filter.allowed(),
                    "=", "Choose the set to filter", "Choose what the filter allows");
            case HistoryExtension history -> historyClause(history);
            case TimeFilter filter -> timeClause(filter);
            case Unary operator -> operatorClause(operator);
            default -> throw new IllegalStateException("No outline for " + node.semantic());
        };
    }

    /** The whole specification: Set AND or Set OR at the top, the next step, and the clauses. */
    private Node wholeOutline(ConceptSetSpecification.Root root) {
        return clauses(root.expression());
    }

    /**
     * The whole specification as a list of clauses (KEC, 2026-12-10). When the expression is a Set
     * AND or a Set OR its operands are the clauses; otherwise the expression is the one clause. An
     * editable specification has the top always, with the next step under it, the clauses
     * numbered, a clause still open, and the buttons that add one; a read-only one has the top only
     * when its clauses are joined.
     *
     * @param expression the specification's expression, or empty when nothing is built
     */
    private Node clauses(Optional<ConceptSetSpecification> expression) {
        boolean editable = isEditable();
        SetOperation top = expression.filter(SetOperation.class::isInstance).map(SetOperation.class::cast)
                .orElse(null);
        if (top != null) {
            join = top.semantic();
        }
        VBox whole = new VBox();
        whole.getStyleClass().add("ec-specification");
        if (!editable && top == null) {
            expression.ifPresent(one -> whole.getChildren().add(outline(one)));
            return whole;
        }
        List<ConceptSetSpecification> clauses = top != null ? top.operands().castToList()
                : expression.map(List::of).orElse(List.of());
        whole.getChildren().add(topRow(top));
        if (editable) {
            Label next = new Label(nextStep(clauses, top));
            next.getStyleClass().add("ec-next");
            next.setWrapText(true);
            next.setMinHeight(Region.USE_PREF_SIZE);
            next.setMaxWidth(Double.MAX_VALUE);
            whole.getChildren().add(next);
        }
        int number = 0;
        for (ConceptSetSpecification clause : clauses) {
            whole.getChildren().add(numbered(++number, clause(clause)));
        }
        if (editable) {
            KLComponentControl openSearch = null;
            if (clauses.isEmpty() || openClause) {
                Line open = new Line("ditree-concept-row");
                openSearch = openClauseInto(open, !clauses.isEmpty());
                whole.getChildren().add(numbered(++number, open.box));
            }
            whole.getChildren().add(addButtons(top, expression.isEmpty(), openSearch));
        }
        return whole;
    }

    /**
     * The top: Set AND and Set OR as one segmented control, and a sentence that says what the one
     * chosen does. When the clauses are joined the control is the joining set's, and the row has
     * that set's menu and takes a clause moved onto it.
     *
     * @param top the set that joins the clauses, or null when there are fewer than two
     */
    private Node topRow(SetOperation top) {
        Line header = new Line("ec-whole-header");
        HBox joinChoice = segments(new ToggleGroup(), List.of(ConceptSetSpecificationSemantic.SET_AND,
                ConceptSetSpecificationSemantic.SET_OR), this::nameOfMeaning, join, this::chooseJoin);
        // The joining set's control is the one a set of operands has; a choice held for later has its own.
        joinChoice.getStyleClass().addAll(top != null ? "ec-and-or" : "ec-held-join", "ec-join");
        Label sentence = new Label(joinSentence(join, within()));
        sentence.getStyleClass().add("ec-join-sentence");
        sentence.setWrapText(true);
        sentence.setMinHeight(Region.USE_PREF_SIZE);
        header.add(joinChoice, sentence);
        if (top != null) {
            trail(header, top, null);
        }
        return header.box;
    }

    /** What Set AND or Set OR at the top does, in a sentence. */
    static String joinSentence(ConceptSetSpecificationSemantic join) {
        return joinSentence(join, false);
    }

    /**
     * What Set AND or Set OR at the top does, in a sentence: of a set, which concepts are in it;
     * of a search within the members of a set, which members are listed.
     *
     * @param join   Set AND or Set OR
     * @param within true for the editor of a search within the members
     */
    static String joinSentence(ConceptSetSpecificationSemantic join, boolean within) {
        boolean any = join == ConceptSetSpecificationSemantic.SET_OR;
        if (within) {
            return any ? "A member is listed when any clause matches it."
                    : "A member is listed when every clause matches it.";
        }
        return any ? "A concept is in the set when any clause matches it."
                : "A concept is in the set when every clause matches it.";
    }

    /**
     * The one next step, said under the top: the first clause not complete, then a clause still
     * open, then adding a clause.
     *
     * @param clauses the clauses
     * @param top     the set that joins them, or null
     */
    private String nextStep(List<ConceptSetSpecification> clauses, SetOperation top) {
        for (int i = 0; i < clauses.size(); i++) {
            ConceptSetSpecification clause = clauses.get(i);
            if (!ConceptSetSpecificationBuilder.completenessOf(clause).isEmpty()) {
                // A row of an operator over a concept lacks only its concept; anything else says below what it needs.
                return inline(clause) ? searchStep(i + 1) : "Next: finish clause " + (i + 1) + ".";
            }
        }
        if (clauses.isEmpty() || openClause) {
            return searchStep(clauses.size() + 1);
        }
        if (top != null && clauses.size() < 2) {
            return "Next: add a clause.";
        }
        return within() ? NEXT_WHEN_SEARCH_COMPLETE : NEXT_WHEN_COMPLETE;
    }

    static String searchStep(int clause) {
        return "Next: search for the concept of clause " + clause + ".";
    }

    /** A clause under its number. */
    private static Node numbered(int number, Node clause) {
        Label label = new Label(Integer.toString(number));
        label.getStyleClass().add("ec-clause-number");
        label.setMinWidth(Region.USE_PREF_SIZE);
        HBox row = new HBox(6, label, clause);
        row.setAlignment(Pos.TOP_LEFT);
        row.getStyleClass().add("ec-clause");
        HBox.setHgrow(clause, Priority.ALWAYS);
        return row;
    }

    /**
     * One clause. A concept with no hierarchy operator over it reads Self before its chip, and
     * clicking Self opens the operators, as clicking an operator's name does; any other clause is
     * drawn as the outline draws it anywhere.
     */
    private Node clause(ConceptSetSpecification clause) {
        if (clause instanceof ConceptReference reference && isEditable()) {
            Line line = new Line("ditree-concept-row");
            lead(line, reference, () -> line.box);
            UUID referenceId = reference.vertexUUID();
            line.add(choiceLabel(SELF, line, () -> hierarchyChoice(line, referenceId, null)));
            inlineInto(line, reference);
            trail(line, reference, null);
            return line.box;
        }
        return outline(clause);
    }

    /**
     * A clause still open: Self, which opens the operators, and a search for its concept. It holds
     * nothing until a concept or an operator is chosen, which adds it where Add clause puts a
     * clause, joined to the others by the choice at the top.
     *
     * @param line      the row
     * @param closeable whether the row can be closed again: not when it is the first clause
     * @return the row's search
     */
    private KLComponentControl openClauseInto(Line line, boolean closeable) {
        line.add(choiceLabel(SELF, line, () -> hierarchyChoice(line, (ConceptSetSpecificationSemantic) null, picked ->
                picked.ifPresent(operator -> closing(() -> addToWhole(operator))))));
        KLComponentControl search = newSlot();
        search.getStyleClass().add("ec-open-clause");
        Tooltip.install(search, new Tooltip("Search for the concept of this clause"));
        search.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(search, Priority.ALWAYS);
        search.entityProperty().subscribe((oldEntity, newEntity) -> {
            if (!KLComponentControl.isEmpty(newEntity)) {
                long conceptNid = newEntity.nid();
                closing(() -> addConceptToWhole(conceptNid));
            }
        });
        line.add(search);
        if (closeable) {
            onEscape(search, this::closeOpenClause);
            Label menuButton = new Label("⋯");
            menuButton.getStyleClass().add("ec-menu-button");
            Tooltip.install(menuButton, new Tooltip("What can be done with this row"));
            menuButton.setOnMouseClicked(e -> {
                if (e.getButton() == MouseButton.PRIMARY) {
                    ContextMenu menu = newMenu();
                    menu.getItems().add(item("Remove this clause", this::closeOpenClause));
                    menu.show(menuButton, Side.BOTTOM, 0, 2);
                    e.consume();
                }
            });
            line.add(menuButton);
        }
        return search;
    }

    /** An edit that fills the open clause: the clause is no longer open, unless the edit is refused. */
    private void closing(Supplier<Boolean> edit) {
        boolean wasOpen = openClause;
        openClause = false;
        if (!edit.get() && wasOpen) {
            openClause = true;
            rebuildTree(getSkinnable().getValue());
        }
    }

    private void closeOpenClause() {
        openClause = false;
        rebuildTree(getSkinnable().getValue());
    }

    /**
     * Add clause, which opens a further clause with a search for its concept, or goes to the clause
     * already open; and Other kinds of clause, whose menu has every other meaning the whole admits.
     *
     * @param top        the set that joins the clauses, or null
     * @param empty      whether nothing is built yet
     * @param openSearch the search of the clause open, or null when none is
     */
    private Node addButtons(SetOperation top, boolean empty, KLComponentControl openSearch) {
        Button addClause = new Button("+ " + ADD_CLAUSE);
        addClause.getStyleClass().add("ec-add-clause");
        addClause.setMinWidth(Region.USE_PREF_SIZE);
        Tooltip.install(addClause, new Tooltip("A further clause, with a search for its concept"));
        addClause.setOnAction(e -> {
            if (openSearch != null) {
                focusSlot(openSearch);
            } else {
                openClause();
            }
        });
        Button other = new Button(OTHER_CLAUSE + " ▾");
        other.getStyleClass().add("ec-other-clause");
        other.setMinWidth(Region.USE_PREF_SIZE);
        Tooltip.install(other, new Tooltip("A clause of another kind: a reference set, an attribute, a filter…"));
        ConceptSetSpecificationSemantic parentMeaning = empty ? ConceptSetSpecificationSemantic.ROOT
                : top != null ? top.semantic() : join;
        other.setOnAction(e -> addMenu(this::wholeTarget, parentMeaning, false, null)
                .show(other, Side.BOTTOM, 0, 2));
        HBox buttons = new HBox(8, addClause, other);
        buttons.getStyleClass().add("ec-clause-buttons");
        buttons.setAlignment(Pos.CENTER_LEFT);
        return buttons;
    }

    /*-------------------------------------------------------------------------*
     * Rows                                                                    *
     *-------------------------------------------------------------------------*/

    /**
     * The move handle that leads a vertex's row.
     *
     * @param picture what is pictured while the vertex is dragged: its row, or its whole clause
     */
    private void lead(Line line, ConceptSetSpecification node, Supplier<Node> picture) {
        if (isEditable()) {
            line.add(createMoveHandle(picture, vertexOf(node)));
        }
    }

    /**
     * What ends a vertex's row: the + button when the vertex takes a further child that is added
     * from its header, and the button of the row's own menu, which a right click opens too. The
     * row and what stands beneath it are one target of a structural move.
     *
     * @param line        the row
     * @param node        the row's vertex
     * @param childrenBox where a concept picked from the + menu is searched for; null for a row
     *                    with no + button
     */
    private void trail(Line line, ConceptSetSpecification node, VBox childrenBox) {
        if (!isEditable()) {
            return;
        }
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        line.add(spacer);
        UUID nodeId = node.vertexUUID();
        if (childrenBox != null) {
            StackPane addButton = createAddButton();
            line.add(addButton);
            boolean inGroup = renderedExpression.withinGroup(node);
            addButton.setOnMouseClicked(e -> {
                addMenu(builder -> target(builder, nodeId), node.semantic(), inGroup, childrenBox)
                        .show(addButton, Side.BOTTOM, 0, 2);
                e.consume();
            });
        }
        Label menuButton = new Label("⋯");
        menuButton.getStyleClass().add("ec-menu-button");
        Tooltip.install(menuButton, new Tooltip("What can be done with this row"));
        menuButton.setOnMouseClicked(e -> {
            if (e.getButton() == MouseButton.PRIMARY) {
                lineMenu(node, line).show(menuButton, Side.BOTTOM, 0, 2);
                e.consume();
            }
        });
        line.add(menuButton);
        line.row.setOnContextMenuRequested(e -> {
            if (e.getTarget() instanceof Node target && isWithinChip(target, line.row)) {
                return;
            }
            lineMenu(node, line).show(line.row, e.getScreenX(), e.getScreenY());
            e.consume();
        });
        markMoveTarget(line.row, childrenBox == null ? line.box : childrenBox, vertexOf(node));
    }

    private static boolean isWithinChip(Node target, Node stop) {
        for (Node node = target; node != null && node != stop; node = node.getParent()) {
            if (node instanceof ComponentItemNode || node instanceof KLComponentControl) {
                return true;
            }
        }
        return false;
    }

    /** Puts a vertex that can stand in a row into one. */
    private void inlineInto(Line line, ConceptSetSpecification node) {
        switch (node) {
            case ConceptReference reference -> line.add(conceptNode(line, reference));
            case AnyConcept any -> line.add(operatorLabel(nameOfMeaning(any.semantic())));
            case Unary operator -> {
                line.add(operatorChoice(line, operator));
                if (operator.operand().isPresent()) {
                    inlineInto(line, operator.operand().get());
                } else {
                    place(line, operator, "Choose the concept");
                }
            }
            default -> throw new IllegalStateException(node.semantic() + " does not stand in a row");
        }
    }

    /** A concept's chip: the parent's editing chip with this vertex's menu, or its search when unset. */
    private Node conceptNode(Line line, ConceptReference reference) {
        EntityVertex vertex = vertexOf(reference);
        if (reference.concept().isEmpty()) {
            if (!isEditable()) {
                return unstated();
            }
            KLComponentControl search = newSlot();
            search.entityProperty().subscribe((oldEntity, newEntity) -> {
                if (!KLComponentControl.isEmpty(newEntity)) {
                    applyChipEdit(vertex, ChipKind.CONCEPT_REFERENCE, newEntity.nid());
                }
            });
            return search;
        }
        Node chip = createChipNode(vertex, reference.concept().get().nid(), ChipKind.CONCEPT_REFERENCE);
        if (chip instanceof ComponentItemNode itemNode && isEditable()) {
            UUID vertexId = reference.vertexUUID();
            // The operator over a concept is its parent when that is a hierarchy operator.
            UUID operatorId = renderedExpression.parentOf(reference)
                    .filter(parent -> parent.semantic().shape == Shape.HIERARCHY)
                    .map(ConceptSetSpecification::vertexUUID).orElse(vertexId);
            ConceptSetSpecificationSemantic current = operatorId.equals(vertexId) ? null
                    : renderedExpression.vertex(operatorId).semantic();
            itemNode.setContextMenuItemsSupplier(() -> List.of(
                    item("Choose concept", () -> startChipEdit(itemNode, vertex, ChipKind.CONCEPT_REFERENCE)),
                    item(HIERARCHY_OPERATOR_ITEM, () -> line.toggle(() -> hierarchyChoice(line, operatorId, current))),
                    new SeparatorMenuItem(),
                    item("Remove " + nameOfMeaning(reference.semantic()), () -> remove(vertexId))));
        }
        return chip;
    }

    private Label unstated() {
        Label none = new Label("not stated");
        none.getStyleClass().add("ec-unstated");
        return none;
    }

    private Label operatorLabel(String name) {
        Label label = new Label(name);
        label.getStyleClass().add("ec-operator");
        label.setMinWidth(Region.USE_PREF_SIZE);
        return label;
    }

    /** A name that opens the choices it is one of when clicked. */
    private Label choiceLabel(String name, Line line, Supplier<Node> choice) {
        Label label = operatorLabel(name);
        if (isEditable()) {
            label.getStyleClass().add("ec-choosable");
            label.setOnMouseClicked(e -> {
                if (e.getButton() == MouseButton.PRIMARY) {
                    line.toggle(choice);
                    e.consume();
                }
            });
        }
        return label;
    }

    /** A hierarchy, top, bottom or membership operator's name, which opens the operators of its kind. */
    private Label operatorChoice(Line line, Unary operator) {
        UUID operatorId = operator.vertexUUID();
        ConceptSetSpecificationSemantic current = operator.semantic();
        return choiceLabel(nameOfMeaning(current), line, () -> switch (current.shape) {
            case HIERARCHY -> hierarchyChoice(line, operatorId, current);
            case EXTREME -> choice(line, List.of(List.of(ConceptSetSpecificationSemantic.TOP_OF,
                    ConceptSetSpecificationSemantic.BOTTOM_OF)), this::nameOfMeaning, current,
                    picked -> chooseOperator(operatorId, picked));
            case MEMBERSHIP -> choice(line, List.of(List.of(ConceptSetSpecificationSemantic.MEMBER_OF,
                    ConceptSetSpecificationSemantic.REFERENCE_SET_CONTAINING)), this::nameOfMeaning, current,
                    picked -> chooseOperator(operatorId, picked));
            default -> throw new IllegalStateException(current + " is not an operator with others of its kind");
        });
    }

    /**
     * The nine choices of a hierarchy operator, which exclude each other, as one segmented
     * control in three rows: the concepts themselves, the four operators that look below, and the
     * four that look above.
     *
     * @param line     the row the choice opens beneath
     * @param vertexId the operator, or the vertex to put one over
     * @param current  the operator now, or null when the vertex has none over it
     */
    private Node hierarchyChoice(Line line, UUID vertexId, ConceptSetSpecificationSemantic current) {
        return hierarchyChoice(line, current, picked -> chooseOperator(vertexId, picked.orElse(null)));
    }

    /**
     * The nine choices of a hierarchy operator, as {@link #hierarchyChoice(Line, UUID,
     * ConceptSetSpecificationSemantic)} draws them, with what a pick does given.
     *
     * @param line    the row the choice opens beneath
     * @param current the operator now, or null for none
     * @param pick    what a pick does: an operator, or empty for none
     */
    private Node hierarchyChoice(Line line, ConceptSetSpecificationSemantic current,
                                 Consumer<Optional<ConceptSetSpecificationSemantic>> pick) {
        List<Optional<ConceptSetSpecificationSemantic>> below = new ArrayList<>();
        List<Optional<ConceptSetSpecificationSemantic>> above = new ArrayList<>();
        for (ConceptSetSpecificationSemantic semantic : ConceptSetSpecificationSemantic.values()) {
            if (semantic.shape == Shape.HIERARCHY) {
                (semantic.upward ? above : below).add(Optional.of(semantic));
            }
        }
        return choice(line, List.of(List.of(Optional.<ConceptSetSpecificationSemantic>empty()), below, above),
                operator -> operator.map(this::nameOfMeaning).orElse(SELF), Optional.ofNullable(current), pick);
    }

    /**
     * Choices that exclude each other, opened beneath a row: one segmented control, in as many
     * rows as given. Picking one applies it; Escape closes the choice with nothing changed.
     */
    private <T> Node choice(Line line, List<List<T>> rows, Function<T, String> name, T selected, Consumer<T> pick) {
        ToggleGroup group = new ToggleGroup();
        VBox choice = new VBox(2);
        choice.getStyleClass().add("ec-choice");
        ToggleButton chosen = null;
        for (List<T> row : rows) {
            HBox segments = segments(group, row, name, selected, pick);
            choice.getChildren().add(segments);
            for (Node segment : segments.getChildren()) {
                if (segment instanceof ToggleButton toggle && toggle.isSelected()) {
                    chosen = toggle;
                }
            }
        }
        onEscape(choice, line::close);
        ToggleButton focused = chosen;
        Platform.runLater(() -> {
            if (focused != null && focused.getScene() != null) {
                focused.requestFocus();
            }
        });
        return choice;
    }

    /** One row of a segmented control: a toggle for each choice, in one group. */
    private <T> HBox segments(ToggleGroup group, List<T> choices, Function<T, String> name, T selected,
                              Consumer<T> pick) {
        HBox segments = new HBox();
        segments.getStyleClass().add("ec-segmented");
        for (T choice : choices) {
            ToggleButton segment = new ToggleButton(name.apply(choice));
            segment.getStyleClass().add("ec-segment");
            segment.setToggleGroup(group);
            segment.setMinWidth(Region.USE_PREF_SIZE);
            boolean isSelected = Objects.equals(choice, selected);
            segment.setSelected(isSelected);
            segment.setDisable(!isEditable());
            segment.setOnAction(e -> {
                if (isSelected) {
                    segment.setSelected(true);
                    return;
                }
                pick.accept(choice);
            });
            segments.getChildren().add(segment);
        }
        return segments;
    }

    /**
     * The place of a child a vertex still needs: a search control whose pick adds the concept,
     * when a concept may stand there, and the + button for anything else that may.
     *
     * @param line          the row the place stands in
     * @param parent        finds the vertex the child is added to
     * @param parentMeaning that vertex's meaning
     * @param inGroup       whether that vertex stands inside an attribute group
     * @param prompt        what to choose, for the tooltip
     */
    private void place(Line line, Where parent, ConceptSetSpecificationSemantic parentMeaning, boolean inGroup,
                       String prompt) {
        if (!isEditable()) {
            line.add(unstated());
            return;
        }
        if (admits(parentMeaning, inGroup, ConceptSetSpecificationSemantic.CONCEPT_REFERENCE)) {
            KLComponentControl search = newSlot();
            Tooltip.install(search, new Tooltip(prompt));
            search.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(search, Priority.ALWAYS);
            search.entityProperty().subscribe((oldEntity, newEntity) -> {
                if (!KLComponentControl.isEmpty(newEntity)) {
                    long conceptNid = newEntity.nid();
                    ecEdit(builder -> builder.concept(parent.apply(builder), ConceptFacade.make(conceptNid)));
                }
            });
            line.add(search);
        }
        StackPane addButton = createAddButton();
        addButton.getStyleClass().add("ec-place-add");
        Tooltip.install(addButton, new Tooltip(prompt));
        addButton.setOnMouseClicked(e -> {
            addMenu(parent, parentMeaning, inGroup, null).show(addButton, Side.BOTTOM, 0, 2);
            e.consume();
        });
        line.add(addButton);
    }

    /** The place of a child a vertex of the tree shown still needs. */
    private void place(Line line, ConceptSetSpecification parent, String prompt) {
        place(line, at(parent.vertexUUID()), parent.semantic(), renderedExpression.withinGroup(parent), prompt);
    }

    /** A row of its own for the place of a child a clause still needs. */
    private Node placeLine(ConceptSetSpecification parent, String prompt) {
        Line line = new Line("ditree-concept-row");
        place(line, parent, prompt);
        return line.box;
    }

    /** What comes after a part that is still missing. */
    private Label later() {
        Label label = new Label("…");
        label.getStyleClass().add("ec-unstated");
        return label;
    }

    private static boolean admits(ConceptSetSpecificationSemantic parent, boolean inGroup,
                                  ConceptSetSpecificationSemantic child) {
        return parent.admits(child) && (!inGroup || child.standsInGroup());
    }

    /*-------------------------------------------------------------------------*
     * Clauses                                                                 *
     *-------------------------------------------------------------------------*/

    private static VBox childrenBox() {
        VBox childrenBox = new VBox();
        childrenBox.getStyleClass().add("ditree-children");
        return childrenBox;
    }

    /** A clause's header: move handle, accent bar and, when it has children, the disclosure. */
    private Line clauseHeader(ConceptSetSpecification node, String barStyleClass, VBox childrenBox) {
        Line header = new Line("ditree-clause-header");
        lead(header, node, header.box::getParent);
        header.add(clauseBar(barStyleClass));
        if (!childrenBox.getChildren().isEmpty()) {
            header.add(createDisclosureWithChildren(childrenBox));
        }
        return header;
    }

    /**
     * Closes a clause: the end of its header, and the header over its indented children.
     *
     * @param addable whether further children are added from the header's + button
     */
    private Node clause(ConceptSetSpecification node, Line header, VBox childrenBox, boolean addable) {
        if (addable) {
            trail(header, node, childrenBox);
        } else {
            trail(header, node, null);
            if (isEditable()) {
                markMoveTarget(header.row, childrenBox, vertexOf(node));
            }
        }
        showing(childrenBox, !childrenBox.getChildren().isEmpty());
        VBox clause = new VBox(header.box, childrenBox);
        clause.getStyleClass().add("ditree-node");
        return clause;
    }

    /** A child drawn beneath its clause behind the sign of its place: the set taken away, a value. */
    private Node marked(String glyph, Node child) {
        HBox marked = new HBox(4, operator(glyph), child);
        marked.setAlignment(Pos.TOP_LEFT);
        marked.getStyleClass().add("ec-marked");
        HBox.setHgrow(child, Priority.ALWAYS);
        return marked;
    }

    /** Set AND or Set OR: the operands beneath a header that carries the two as one segmented control. */
    private Node setClause(SetOperation set) {
        VBox childrenBox = childrenBox();
        for (ConceptSetSpecification operand : set.operands()) {
            childrenBox.getChildren().add(outline(operand));
        }
        Line header = clauseHeader(set, set.and() ? "ec-and" : "ec-or", childrenBox);
        header.add(andOr(set));
        return clause(set, header, childrenBox, true);
    }

    /** Set AND and Set OR exclude each other: one segmented control. */
    private Node andOr(SetOperation set) {
        UUID setId = set.vertexUUID();
        HBox segments = segments(new ToggleGroup(), List.of(ConceptSetSpecificationSemantic.SET_AND,
                ConceptSetSpecificationSemantic.SET_OR), this::nameOfMeaning, set.semantic(), picked -> ecEdit(builder ->
                builder.changeMeaning(in(builder, setId, ConceptSetSpecification.class), picked)));
        segments.getStyleClass().add("ec-and-or");
        return segments;
    }

    /**
     * An attribute group: its tests listed beneath it. One test stands there as itself; a Set AND
     * or Set OR of tests gives its operands, and the header carries the two as the set's own
     * segmented control.
     */
    private Node groupClause(AttributeGroup group) {
        VBox childrenBox = childrenBox();
        SetOperation joined = group.operand().filter(SetOperation.class::isInstance)
                .map(SetOperation.class::cast).orElse(null);
        if (joined != null) {
            for (ConceptSetSpecification test : joined.operands()) {
                childrenBox.getChildren().add(outline(test));
            }
        } else {
            group.operand().ifPresent(test -> childrenBox.getChildren().add(outline(test)));
        }
        Line header = clauseHeader(group, "ec-group", childrenBox);
        header.add(operatorLabel(nameOfMeaning(group.semantic())));
        if (joined != null) {
            header.add(andOr(joined));
        }
        return clause(group, header, childrenBox, true);
    }

    /** An attribute refinement: one row when its attribute and its value can stand in it. */
    private Node refinementOutline(AttributeRefinement refinement) {
        boolean oneRow = refinement.attribute().map(this::inline).orElse(true)
                && refinement.value().map(this::inline).orElse(true);
        if (oneRow) {
            Line line = new Line("ditree-concept-row");
            lead(line, refinement, () -> line.box);
            if (refinement.attribute().isPresent()) {
                inlineInto(line, refinement.attribute().get());
            } else {
                place(line, refinement, "Choose the attribute");
            }
            if (refinement.comparison().isPresent()) {
                compared(line, refinement);
            } else {
                line.add(operator("="));
                if (refinement.value().isPresent()) {
                    inlineInto(line, refinement.value().get());
                } else if (refinement.attribute().isPresent()) {
                    place(line, refinement, "Choose the value");
                } else {
                    line.add(later());
                }
            }
            trail(line, refinement, null);
            return line.box;
        }
        VBox childrenBox = childrenBox();
        refinement.attribute().ifPresent(attribute -> childrenBox.getChildren().add(outline(attribute)));
        if (refinement.value().isPresent()) {
            childrenBox.getChildren().add(marked("=", outline(refinement.value().get())));
        } else if (refinement.comparison().isEmpty()) {
            childrenBox.getChildren().add(marked("=", placeLine(refinement, "Choose the value")));
        }
        Line header = clauseHeader(refinement, "ec-refinement", childrenBox);
        header.add(operatorLabel(nameOfMeaning(refinement.semantic())));
        if (refinement.comparison().isPresent()) {
            compared(header, refinement);
        }
        return clause(refinement, header, childrenBox, false);
    }

    /** A refinement's comparison, which opens the five comparisons, and its literal, edited in place. */
    private void compared(Line line, AttributeRefinement refinement) {
        UUID refinementId = refinement.vertexUUID();
        ConceptFacade comparison = refinement.comparison().orElse(KometConcept.EQUAL_TO);
        Object literal = refinement.literal().orElse(0);
        line.add(choiceLabel(nameOf(comparison), line, () -> choice(line, List.of(COMPARISONS), this::nameOf,
                matching(COMPARISONS, comparison), picked -> ecEdit(builder -> builder.setComparison(
                        in(builder, refinementId, AttributeRefinement.class), picked, literal)))));
        TextField field = valueField(literalText(literal), "ec-literal", 9, "A number, \"text\", true or false");
        commit(field, text -> ecEdit(builder -> builder.setComparison(
                in(builder, refinementId, AttributeRefinement.class), comparison, parseLiteral(text))));
        line.add(field);
    }

    private static ConceptFacade matching(List<ConceptFacade> choices, ConceptFacade concept) {
        for (ConceptFacade choice : choices) {
            if (concept != null && choice.nid() == concept.nid()) {
                return choice;
            }
        }
        return null;
    }

    /** A count: the least and the greatest number in its header, the refinement counted beneath. */
    private Node countClause(AttributeCount count) {
        VBox childrenBox = childrenBox();
        if (count.operand().isPresent()) {
            childrenBox.getChildren().add(outline(count.operand().get()));
        } else {
            childrenBox.getChildren().add(placeLine(count, "Add the attribute refinement counted"));
        }
        Line header = clauseHeader(count, "ec-count-bar", childrenBox);
        header.add(operatorLabel(nameOfMeaning(count.semantic())));
        UUID countId = count.vertexUUID();
        TextField least = valueField(count.least().isPresent() ? Integer.toString(count.least().getAsInt()) : "",
                "ec-least", 3, "The least number");
        TextField greatest = valueField(count.greatest().isPresent() ? Integer.toString(count.greatest().getAsInt())
                : "", "ec-greatest", 3, "The greatest number; empty for any number");
        greatest.setPromptText("*");
        Consumer<String> setCounts = text -> ecEdit(builder -> builder.setCounts(
                in(builder, countId, AttributeCount.class), wholeNumber(least.getText(), "The least count"),
                greatest.getText() == null || greatest.getText().isBlank() || greatest.getText().strip().equals("*")
                        ? null : Integer.valueOf(wholeNumber(greatest.getText(), "The greatest count"))));
        commit(least, setCounts);
        commit(greatest, setCounts);
        header.add(operator("["), least, operator(".."), greatest, operator("]"));
        return clause(count, header, childrenBox, false);
    }

    /**
     * A vertex whose two children are told apart by their place: the first is the set it works
     * on, beneath the header; the second stands in the header when it can stand in a row, and
     * otherwise beneath the first behind the sign of its place.
     */
    private Node orderedClause(ConceptSetSpecification node, String barStyleClass, Optional<ConceptSetSpecification> first,
                               Optional<ConceptSetSpecification> second, String glyph, String firstPrompt,
                               String secondPrompt) {
        VBox childrenBox = childrenBox();
        if (first.isPresent()) {
            childrenBox.getChildren().add(outline(first.get()));
        } else {
            childrenBox.getChildren().add(placeLine(node, firstPrompt));
        }
        boolean secondInHeader = second.map(this::inline).orElse(true);
        if (!secondInHeader) {
            childrenBox.getChildren().add(marked(glyph, outline(second.get())));
        }
        Line header = clauseHeader(node, barStyleClass, childrenBox);
        header.add(operatorLabel(nameOfMeaning(node.semantic())));
        if (secondInHeader) {
            if (second.isPresent()) {
                inlineInto(header, second.get());
            } else if (first.isPresent()) {
                place(header, node, secondPrompt);
            } else {
                header.add(later());
            }
        }
        return clause(node, header, childrenBox, false);
    }

    /** A history extension: its profile, which opens the choice of profiles, over its set. */
    private Node historyClause(HistoryExtension history) {
        VBox childrenBox = childrenBox();
        operandInto(childrenBox, history, "Choose the set to extend");
        Line header = clauseHeader(history, "ec-history", childrenBox);
        header.add(operatorLabel(nameOfMeaning(history.semantic())));
        UUID historyId = history.vertexUUID();
        Optional<ConceptFacade> profile = history.profile().map(named -> matching(HISTORY_PROFILES, named));
        List<Optional<ConceptFacade>> profiles = new ArrayList<>();
        profiles.add(Optional.empty());
        HISTORY_PROFILES.forEach(named -> profiles.add(Optional.of(named)));
        Function<Optional<ConceptFacade>, String> name = named -> named.map(this::nameOf).orElse("no profile");
        header.add(choiceLabel(name.apply(profile), header, () -> choice(header, List.of(profiles), name, profile,
                picked -> ecEdit(builder -> builder.setProfile(in(builder, historyId, HistoryExtension.class),
                        picked.orElse(null))))));
        return clause(history, header, childrenBox, false);
    }

    /** A filter on time: its comparison, which opens the five comparisons, and its time, over its set. */
    private Node timeClause(TimeFilter filter) {
        VBox childrenBox = childrenBox();
        operandInto(childrenBox, filter, "Choose the set to filter");
        Line header = clauseHeader(filter, "ec-filter", childrenBox);
        header.add(operatorLabel(nameOfMeaning(filter.semantic())));
        UUID filterId = filter.vertexUUID();
        ConceptFacade comparison = filter.comparison().map(named -> matching(COMPARISONS, named)).orElse(null);
        Optional<Instant> time = filter.time();
        header.add(choiceLabel(comparison == null ? "compares" : nameOf(comparison), header, () -> choice(header,
                List.of(COMPARISONS), this::nameOf, comparison, picked -> ecEdit(builder -> builder.setTime(
                        in(builder, filterId, TimeFilter.class), picked,
                        time.orElseGet(() -> LocalDate.now(ZoneOffset.UTC).atStartOfDay(ZoneOffset.UTC).toInstant()))))));
        TextField field = valueField(time.map(ConceptSetSpecificationControlSkin::timeText).orElse(""), "ec-time", 12,
                "A day, as 2026-01-31, or a time, as 2026-01-31T12:00:00Z");
        field.setPromptText("2026-01-31");
        commit(field, text -> ecEdit(builder -> builder.setTime(in(builder, filterId, TimeFilter.class),
                comparison == null ? KometConcept.EQUAL_TO : comparison, parseTime(text))));
        header.add(field);
        return clause(filter, header, childrenBox, false);
    }

    /** A hierarchy, top, bottom or membership operator over a set that takes rows of its own. */
    private Node operatorClause(Unary operator) {
        VBox childrenBox = childrenBox();
        operandInto(childrenBox, operator, "Choose the set");
        Line header = clauseHeader(operator, "ec-operator-bar", childrenBox);
        header.add(operatorChoice(header, operator));
        return clause(operator, header, childrenBox, false);
    }

    private void operandInto(VBox childrenBox, Unary vertex, String prompt) {
        if (vertex.operand().isPresent()) {
            childrenBox.getChildren().add(outline(vertex.operand().get()));
        } else {
            childrenBox.getChildren().add(placeLine(vertex, prompt));
        }
    }

    /*-------------------------------------------------------------------------*
     * Values edited in place                                                  *
     *-------------------------------------------------------------------------*/

    private TextField valueField(String text, String styleClass, int columns, String prompt) {
        TextField field = new TextField(text);
        field.getStyleClass().addAll("ditree-literal-field", "ec-value-field", styleClass);
        field.setPrefColumnCount(columns);
        field.setEditable(isEditable());
        Tooltip.install(field, new Tooltip(prompt));
        return field;
    }

    /**
     * Applies a field's text when Enter is pressed, and when focus leaves it with the text
     * changed. It applies once: an edit, applied or refused, re-renders the tree with a new field.
     */
    private static void commit(TextField field, Consumer<String> apply) {
        String shown = field.getText();
        AtomicBoolean applied = new AtomicBoolean();
        Runnable once = () -> {
            if (applied.compareAndSet(false, true)) {
                apply.accept(field.getText());
            }
        };
        field.setOnAction(e -> once.run());
        field.focusedProperty().subscribe(focused -> {
            if (!focused && field.isEditable() && !Objects.equals(shown, field.getText())) {
                once.run();
            }
        });
    }

    /**
     * A literal as it is typed: a whole number, a decimal, true or false, or text, which may
     * stand in double quotes so that text such as {@code "5"} is not read as a number.
     */
    static Object parseLiteral(String text) {
        String typed = text == null ? "" : text.strip();
        if (typed.isEmpty()) {
            throw new ConceptSetSpecificationRefusal("A compared literal is an integer, a decimal, text, or true or false");
        }
        if (typed.length() >= 2 && typed.startsWith("\"") && typed.endsWith("\"")) {
            return typed.substring(1, typed.length() - 1);
        }
        if (typed.equals("true") || typed.equals("false")) {
            return Boolean.valueOf(typed);
        }
        if (typed.matches("[-+]?\\d+")) {
            try {
                return Integer.valueOf(typed);
            } catch (NumberFormatException tooLong) {
                return new BigDecimal(typed);
            }
        }
        if (typed.matches("[-+]?\\d*\\.\\d+")) {
            return new BigDecimal(typed);
        }
        return typed;
    }

    static String literalText(Object literal) {
        return literal instanceof String text ? "\"" + text + "\"" : String.valueOf(literal);
    }

    private static int wholeNumber(String text, String what) {
        try {
            return Integer.parseInt(text == null ? "" : text.strip());
        } catch (NumberFormatException notANumber) {
            throw new ConceptSetSpecificationRefusal(what + " is a whole number");
        }
    }

    /** A time as it is typed: a day, which is its start in UTC, or an instant. */
    static Instant parseTime(String text) {
        String typed = text == null ? "" : text.strip();
        try {
            return typed.length() <= 10
                    ? LocalDate.parse(typed).atStartOfDay(ZoneOffset.UTC).toInstant()
                    : Instant.parse(typed);
        } catch (DateTimeParseException notATime) {
            throw new ConceptSetSpecificationRefusal("A time is a day, as 2026-01-31, or a time, as 2026-01-31T12:00:00Z");
        }
    }

    static String timeText(Instant time) {
        LocalDate day = time.atZone(ZoneOffset.UTC).toLocalDate();
        return day.atStartOfDay(ZoneOffset.UTC).toInstant().equals(time) ? day.toString() : time.toString();
    }

    /*-------------------------------------------------------------------------*
     * Menus                                                                   *
     *-------------------------------------------------------------------------*/

    private static MenuItem item(String text, Runnable action) {
        MenuItem item = new MenuItem(text);
        item.setOnAction(e -> action.run());
        return item;
    }

    /**
     * What may be added beneath a vertex: every meaning the admission table lets stand there.
     *
     * @param parent        finds the vertex added to
     * @param parentMeaning that vertex's meaning
     * @param inGroup       whether that vertex stands inside an attribute group
     * @param mount         where a concept is searched for; null where the place has its own
     *                      search control, so the menu offers no concept
     */
    private ContextMenu addMenu(Where parent, ConceptSetSpecificationSemantic parentMeaning, boolean inGroup,
                                VBox mount) {
        ContextMenu menu = newMenu();
        for (ConceptSetSpecificationSemantic meaning : ConceptSetSpecificationSemantic.values()) {
            if (!admits(parentMeaning, inGroup, meaning)) {
                continue;
            }
            if (meaning == ConceptSetSpecificationSemantic.CONCEPT_REFERENCE) {
                if (mount != null) {
                    menu.getItems().add(item(nameOfMeaning(meaning), () -> mountSearch(mount, parent)));
                }
            } else {
                menu.getItems().add(item(nameOfMeaning(meaning), () ->
                        ecEdit(builder -> builder.add(parent.apply(builder), meaning))));
            }
        }
        return menu;
    }

    /** A row with a search control whose pick adds the concept; Escape takes the row away. */
    private void mountSearch(VBox mount, Where parent) {
        KLComponentControl search = newSlot();
        search.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(search, Priority.ALWAYS);
        HBox row = new HBox(4, search);
        row.getStyleClass().addAll("ditree-concept-row", "ec-row", "ec-search-row");
        row.setAlignment(Pos.CENTER_LEFT);
        mount.getChildren().add(row);
        showing(mount, true);
        search.entityProperty().subscribe((oldEntity, newEntity) -> {
            if (!KLComponentControl.isEmpty(newEntity)) {
                long conceptNid = newEntity.nid();
                ecEdit(builder -> builder.concept(parent.apply(builder), ConceptFacade.make(conceptNid)));
            }
        });
        onEscape(search, () -> mount.getChildren().remove(row));
        focusSlot(search);
    }

    /** A row's own menu: its operator, what it can be put beneath, and its removal. */
    private ContextMenu lineMenu(ConceptSetSpecification node, Line line) {
        ContextMenu menu = newMenu();
        UUID nodeId = node.vertexUUID();
        ConceptSetSpecificationSemantic semantic = node.semantic();
        if (semantic.isLeaf() || semantic.shape == Shape.HIERARCHY) {
            ConceptSetSpecificationSemantic current = semantic.shape == Shape.HIERARCHY ? semantic : null;
            menu.getItems().add(item(HIERARCHY_OPERATOR_ITEM,
                    () -> line.toggle(() -> hierarchyChoice(line, nodeId, current))));
        }
        if (node instanceof AttributeRefinement refinement) {
            menu.getItems().add(refinement.comparison().isPresent()
                    ? item("Take a set of values", () -> ecEdit(builder ->
                            builder.clearComparison(in(builder, nodeId, AttributeRefinement.class))))
                    : item("Compare with a literal", () -> ecEdit(builder -> builder.setComparison(
                            in(builder, nodeId, AttributeRefinement.class), KometConcept.EQUAL_TO, 0))));
        }
        ConceptSetSpecification parent = renderedExpression.parentOf(node).orElse(null);
        if (parent != null) {
            boolean inGroup = renderedExpression.withinGroup(parent);
            Menu wrapIn = new Menu("Put beneath");
            for (ConceptSetSpecificationSemantic meaning : ConceptSetSpecificationSemantic.values()) {
                if (!meaning.isLeaf() && meaning != ConceptSetSpecificationSemantic.ROOT && meaning.admits(semantic)
                        && admits(parent.semantic(), inGroup, meaning)
                        && (meaning.shape != Shape.GROUP || semantic.standsInGroup())) {
                    wrapIn.getItems().add(item(nameOfMeaning(meaning), () -> wrap(nodeId, meaning)));
                }
            }
            if (!wrapIn.getItems().isEmpty()) {
                menu.getItems().add(wrapIn);
            }
        }
        if (node.children().size() == 1) {
            menu.getItems().add(item("Take away " + nameOfMeaning(semantic) + ", keep what is beneath it",
                    () -> unwrap(nodeId)));
        }
        if (!menu.getItems().isEmpty()) {
            menu.getItems().add(new SeparatorMenuItem());
        }
        menu.getItems().add(item("Remove " + nameOfMeaning(semantic), () -> remove(nodeId)));
        return menu;
    }
}
