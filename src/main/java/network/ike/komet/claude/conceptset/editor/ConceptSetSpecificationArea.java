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

import dev.ikm.komet.actions.KometActionResult;
import dev.ikm.komet.actions.KometActions;
import dev.ikm.komet.framework.controls.KonceptBadge;
import dev.ikm.komet.framework.settings.KonceptGlyphSettings;
import dev.ikm.komet.framework.view.ViewProperties;
import dev.ikm.komet.kview.controls.KLDiTreeControlFactory;
import dev.ikm.komet.layout.KlArea;
import dev.ikm.komet.layout.KlMenuIcons;
import dev.ikm.komet.layout.area.AreaGridSettings;
import dev.ikm.komet.layout.area.KlToolArea;
import dev.ikm.komet.layout.preferences.KlPreferencesFactory;
import dev.ikm.komet.layout_engine.blueprint.SupplementalAreaBlueprint;
import dev.ikm.komet.preferences.KometPreferences;
import dev.ikm.komet.terms.KometConcept;
import dev.ikm.tinkar.common.id.Nid;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.common.util.broadcast.Subscriber;
import dev.ikm.tinkar.coordinate.edit.EditCoordinateRecord;
import dev.ikm.tinkar.coordinate.logic.PremiseType;
import dev.ikm.tinkar.coordinate.stamp.calculator.Latest;
import dev.ikm.tinkar.coordinate.stamp.StateSet;
import dev.ikm.tinkar.coordinate.view.ViewCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculatorWithCache;
import dev.ikm.tinkar.entity.ConceptEntity;
import dev.ikm.tinkar.entity.Entity;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.EntityVersion;
import dev.ikm.tinkar.entity.SemanticEntity;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.terms.EntityFacade;
import dev.ikm.tinkar.terms.EntityProxy;
import dev.ikm.tinkar.terms.State;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Side;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.input.DragEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import javafx.util.Subscription;
import network.ike.foundation.ike.bindings.IkePattern;
import network.ike.komet.claude.conceptset.AddConceptSet;
import network.ike.komet.claude.conceptset.AddConceptSetName;
import network.ike.komet.claude.conceptset.AddConceptSetSpecification;
import network.ike.komet.claude.conceptset.ConceptSetMemberExport;
import network.ike.komet.claude.conceptset.ConceptSetMemberSave;
import network.ike.komet.claude.conceptset.ConceptSetSpecificationWrites;
import network.ike.komet.claude.conceptset.EditConceptSetSpecification;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetSpecificationEvaluator;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetSpecificationResult;
import network.ike.komet.claude.conceptset.text.EclConcepts;
import network.ike.komet.claude.conceptset.text.EclReader;
import network.ike.komet.claude.conceptset.text.EclRefusal;
import network.ike.komet.claude.conceptset.text.ViewEclConcepts;
import network.ike.komet.claude.anf.AnfValue;
import network.ike.komet.claude.tools.GraphTools;
import network.ike.komet.document.ComponentText;
import network.ike.komet.document.LocalConcepts;
import network.ike.komet.document.SemanticVersions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.LongFunction;

/**
 * The tool area of the concept set specification editor (IKE-Network/ike-issues#1445; plan
 * {@code notes/plan-2026-12-09-ecl-editor.adoc}): a place to build a specification, read one in from
 * ECL text, and see the members the set has under the view, shown in a journal as the ANF
 * statement's area is.
 *
 * <p>With no set named the area is a place to try a specification, and writes nothing to the
 * knowledge base. A person names the set by typing its name (ruled 2026-12-10): a set that goes
 * by the name is shown, and with none a new set is made under that name, its concept a kind of
 * {@code Concept set} and primitive, with the first thing built here. A specification may be put
 * on any concept (ruled 2026-12-10): the fully qualified name of a concept the knowledge base has
 * already is that concept, which is given what is built here and keeps its definition; the
 * concepts a search of the knowledge base finds for what is typed are offered under the field,
 * and a concept dropped on the name row names the set by it. A further name is a further
 * description of the concept, added beside the name. Once the set is named, each change is
 * written to its specification at once as the person's own version, not yet published, through
 * the starter set's actions, which are the actions the assistant writes through:
 * {@code Add concept set}, {@code Add concept set specification},
 * {@code Edit concept set specification} and {@code Add concept set name}. A run of changes is
 * one unpublished change, which the person publishes or discards in the journal's Unpublished
 * Changes. While someone else's edit of the specification is waiting there, the assistant's for
 * one, the outline is read-only and says whose it is.
 *
 * <p>The outline is the main presentation. One segmented control chooses how its operators are
 * named: by the view's own language, or with the ECL dialect first. The specification's ECL text,
 * which names concepts by their public identifiers and never by a nid, is what the area keeps
 * between sessions.
 */
public final class ConceptSetSpecificationArea extends SupplementalAreaBlueprint implements KlToolArea<BorderPane> {

    private static final Logger LOG = LoggerFactory.getLogger(ConceptSetSpecificationArea.class);

    /** Preference key of the specification last complete, as ECL text. */
    private static final String PREF_ECL = "concept-set-specification.ecl";
    /** Preference key of how operators are named. */
    private static final String PREF_NAMES = "concept-set-specification.operator-names";
    /** Preference key of the concept that names the set, as a UUID and never a nid. */
    private static final String PREF_NAMED_BY = "concept-set-specification.named-by";

    private ViewProperties toolViewProperties;
    /** Hears the view of the card the area is in; let go of when the area is unbound. */
    private Subscription toolViewChanges = Subscription.EMPTY;
    private Runnable onCloseRequest;

    private final ConceptSetSpecificationControl editor = new ConceptSetSpecificationControl();
    private final ToggleGroup namesGroup = new ToggleGroup();
    private OperatorNames names = OperatorNames.VIEW;
    private boolean restored;

    /** The most sets offered for what is typed. */
    private static final int MOST_OFFERED = 12;
    /** The most concepts a search of the knowledge base offers for what is typed. */
    private static final int MOST_SEARCHED = 8;
    /** Shows, while a component is dragged over the name row, that the row takes it. */
    private static final PseudoClass DROP_TARGET = PseudoClass.getPseudoClass("drop-target");

    /** How long typing rests before the knowledge base is searched, as in Komet's own search fields. */
    private final PauseTransition searchPause = new PauseTransition(Duration.millis(300));
    /** Counts what is typed, so that a search answers only what is still typed; on the screen's thread. */
    private long typedRound;

    /** The row that names the set, and under it the line that says where its specification stands. */
    private final HBox namedRow = new HBox(8);
    private final Label state = new Label();
    /** Where the set's name is typed: a set that goes by it is shown, or a new one is made under it. */
    private final TextField nameField = new TextField();
    /**
     * Under the name field: the sets that go by what is typed, the concepts the knowledge base has
     * under a name the search matches, and the choice of a new set.
     */
    private final ContextMenu offers = new ContextMenu();
    /** Opens the field a further name of the set is typed in. */
    private final Button addName = new Button("Add name");
    /** Where a further name of the named set is typed; there only while one is being typed. */
    private final TextField furtherName = new TextField();
    /** The other names the set goes by: read-only, and selectable as a field's text is. */
    private final TextField alsoNamed = new TextField();
    /** True while the area itself sets the name field's text: nothing is offered then. */
    private boolean settingName;
    /** The name typed for a set that is not made yet; it is made with the first thing built here. */
    private String newSetName;
    /** What the named set was last called, to make it again under that name should it be discarded. */
    private String namedAs;
    /** Every set under the view with what it is called; read again after the store changes. */
    private volatile Map<Long, List<String>> setNames;
    /** The nid of the concept that names the set; 0 while the area is a place to try a specification. */
    private volatile long namedConcept;
    /** The nid of the named concept's specification, once the store has one under the view; 0 before. */
    private volatile long storedSpecification;
    /** True while the area itself fills the outline: nothing is written then. */
    private boolean showing;
    /** Strong reference: the entity provider holds its subscribers weakly. */
    private final Subscriber<Long> storeChanges = this::storeChanged;
    private boolean followingStore;

    /**
     * Restore constructor.
     *
     * @param preferences the preferences node backing this area
     */
    public ConceptSetSpecificationArea(KometPreferences preferences) {
        super(preferences);
        buildUi();
    }

    /**
     * Create constructor.
     *
     * @param preferencesFactory factory for this area's preferences node
     * @param areaFactory        the factory creating this area
     */
    public ConceptSetSpecificationArea(KlPreferencesFactory preferencesFactory, KlArea.Factory areaFactory) {
        super(preferencesFactory, areaFactory);
        buildUi();
    }

    /**
     * The view the tool reads the knowledge base through: the names it shows, the sets it offers,
     * the specification a set has, and its ECL text. It is the card's view, but for a card whose
     * view allows no active version, as a view of retired concepts only: names, patterns and as a
     * rule a set's specification are active components, which such a view does not see, so they are
     * read with active versions allowed as well. The members are counted under the card's own view,
     * {@link #membersView()}, whose statuses decide which concepts are members and nothing else.
     */
    private ViewCalculator viewCalculator() {
        ViewCalculator card = membersView();
        ViewCoordinateRecord coordinate = card.viewCoordinateRecord();
        StateSet statuses = coordinate.stampCoordinate().allowedStates();
        if (statuses.contains(State.ACTIVE)) {
            return card;
        }
        EnumSet<State> withActive = statuses.toEnumSet();
        withActive.add(State.ACTIVE);
        return ViewCalculatorWithCache.getCalculator(coordinate.withStampCoordinate(
                coordinate.stampCoordinate().withAllowedStates(StateSet.of(withActive))));
    }

    /** The card's own view: the view the members of the set are counted under. */
    private ViewCalculator membersView() {
        if (toolViewProperties != null) {
            return toolViewProperties.calculator();
        }
        return calculatorForContext();
    }

    @Override
    public void setToolViewProperties(ViewProperties viewProperties) {
        this.toolViewProperties = viewProperties;
        hearToolView();
        Platform.runLater(this::followView);
    }

    /**
     * Hears the view of the card the area is in. A person changes it through the card's view
     * options with nothing else changing, and names, ECL text and the count are by the view, so
     * each change is followed: the count of a specification under a view of active concepts is
     * not the count under a view that allows retired ones.
     */
    private void hearToolView() {
        toolViewChanges.unsubscribe();
        toolViewChanges = toolViewProperties == null ? Subscription.EMPTY
                : toolViewProperties.nodeView().subscribe((was, is) -> Platform.runLater(this::followView));
    }

    @Override
    public void setOnCloseRequest(Runnable onCloseRequest) {
        this.onCloseRequest = onCloseRequest;
    }

    /** @return the editor this area shows */
    public ConceptSetSpecificationControl editor() {
        return editor;
    }

    private void buildUi() {
        BorderPane pane = fxObject();
        pane.getStyleClass().add("concept-set-specification-area");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        // How operators are named: the choices exclude each other, so one segmented control.
        HBox namesControl = new HBox();
        namesControl.getStyleClass().add("concept-set-specification-names");
        for (OperatorNames choice : OperatorNames.values()) {
            ToggleButton segment = new ToggleButton(choice.label());
            segment.getStyleClass().add("ec-segment");
            segment.setToggleGroup(namesGroup);
            segment.setUserData(choice);
            segment.setSelected(choice == names);
            segment.setOnAction(e -> {
                if (choice == names) {
                    segment.setSelected(true);
                    return;
                }
                names = choice;
                followView();
                if (restored) {
                    persist(editor.getEclText());
                }
            });
            namesControl.getChildren().add(segment);
        }
        Tooltip.install(namesControl, new Tooltip("How the operators of the specification are named"));

        Button undo = new Button("Undo");
        undo.setOnAction(e -> editor.undo());
        Button redo = new Button("Redo");
        redo.setOnAction(e -> editor.redo());
        Button clear = new Button("Start again");
        Tooltip.install(clear, new Tooltip("Take everything out of the specification; Undo brings it back"));
        clear.setOnAction(e -> editor.clear());

        HBox bar = new HBox(8, namesControl, spacer, undo, redo, clear);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setPadding(new Insets(6, 8, 6, 8));
        // The segments are styled by the control's own stylesheet, which the bar shares.
        bar.getStyleClass().add("concept-set-specification-control");
        bar.getStylesheets().add(ConceptSetSpecificationControlSkin.class
                .getResource("concept-set-specification-control.css").toExternalForm());

        Label namedLabel = new Label("Name");
        Tooltip.install(namedLabel, new Tooltip("The name of this set. Type a name and press Return: a set that"
                + " goes by it is shown, and with none a new set is made under that name. Concepts the knowledge"
                + " base has are offered under the field as well, and a concept dropped on this row names the set"
                + " by it: a specification may be put on any concept. Each change here is then written to the"
                + " set's specification as your own version, not yet published"));
        namedLabel.setMinWidth(Region.USE_PREF_SIZE);
        nameField.getStyleClass().add("concept-set-specification-name");
        nameField.setPromptText("Type a name for the set, or drop a concept here");
        nameField.setPrefWidth(340);
        nameField.textProperty().subscribe((was, typed) -> offer(typed));
        nameField.setOnAction(e -> name(nameField.getText()));
        // What is typed and not entered is not in force: leaving the field shows what is.
        nameField.focusedProperty().subscribe(focused -> {
            if (!focused) {
                offers.hide();
                showName(true);
            }
        });
        addName.getStyleClass().add("concept-set-specification-add-name");
        Tooltip.install(addName, new Tooltip("Give this set a further name. The names it has stay as they are"));
        addName.setMinWidth(Region.USE_PREF_SIZE);
        addName.setOnAction(e -> askFurtherName());
        furtherName.getStyleClass().add("concept-set-specification-further-name");
        furtherName.setPromptText("A further name, then Return");
        furtherName.setPrefWidth(260);
        furtherName.setOnAction(e -> addFurtherName(furtherName.getText()));
        furtherName.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ESCAPE) {
                closeFurtherName();
                e.consume();
            }
        });
        furtherName.focusedProperty().subscribe(focused -> {
            if (!focused && furtherName.getText().isBlank()) {
                closeFurtherName();
            }
        });
        closeFurtherName();
        namedRow.getChildren().addAll(namedLabel, nameField, addName, furtherName);
        namedRow.setAlignment(Pos.CENTER_LEFT);
        // A concept dropped on the row names the set by it, as choosing it under the field does,
        // from anywhere Komet drags one: a navigator, a search, a chip or a card.
        namedRow.getStyleClass().add("concept-set-specification-name-row");
        namedRow.setOnDragOver(e -> {
            if (carriesComponent(e)) {
                e.acceptTransferModes(TransferMode.COPY);
            }
            e.consume();
        });
        namedRow.setOnDragEntered(e -> {
            namedRow.pseudoClassStateChanged(DROP_TARGET, carriesComponent(e));
            e.consume();
        });
        namedRow.setOnDragExited(e -> {
            namedRow.pseudoClassStateChanged(DROP_TARGET, false);
            e.consume();
        });
        namedRow.setOnDragDropped(e -> {
            namedRow.pseudoClassStateChanged(DROP_TARGET, false);
            long component = droppedComponent(e);
            e.setDropCompleted(!Nid.isNone(component) && drop(component));
            e.consume();
        });
        // The other names of the set, on a line of their own: text a person can select and copy.
        alsoNamed.getStyleClass().add("concept-set-specification-also-named");
        alsoNamed.setEditable(false);
        alsoNamed.setFocusTraversable(false);
        alsoNamed.setMaxWidth(Double.MAX_VALUE);
        // Where the specification stands is said on a line of its own under the name, so that a
        // long sentence wraps there and never takes the room of the name.
        state.getStyleClass().add("ec-missing");
        state.setWrapText(true);
        state.setMinHeight(Region.USE_PREF_SIZE);
        state.setMaxWidth(Double.MAX_VALUE);
        say(null);
        showName(true);
        VBox namedBox = new VBox(4, namedRow, alsoNamed, state);
        namedBox.setPadding(new Insets(0, 8, 6, 8));
        namedBox.getStyleClass().addAll("concept-set-specification-control", "concept-set-specification-named");
        namedBox.getStylesheets().add(ConceptSetSpecificationControlSkin.class
                .getResource("concept-set-specification-control.css").toExternalForm());

        editor.setMaxWidth(Double.MAX_VALUE);
        editor.setValue(ConceptSetSpecificationControl.emptySpecification());
        editor.valueProperty().subscribe(() -> undoRedo(undo, redo));
        // A chip's search open in place of the chip is what Undo takes back first.
        editor.chipSearchOpenProperty().subscribe(open -> undoRedo(undo, redo));
        editor.valueProperty().subscribe((was, tree) -> write(tree));
        editor.readOnlyReasonProperty().subscribe(() -> undoRedo(undo, redo));
        clear.disableProperty().bind(editor.readOnlyReasonProperty().isNotNull());
        editor.eclTextProperty().subscribe(this::keep);
        undoRedo(undo, redo);

        ScrollPane scroll = new ScrollPane(editor);
        scroll.setFitToWidth(true);
        scroll.setPadding(new Insets(4, 8, 8, 8));
        pane.setTop(new VBox(bar, namedBox));
        pane.setCenter(scroll);
        followView();
    }

    private void undoRedo(Button undo, Button redo) {
        // After the value has settled: the edit path pushes its undo step once the value is set.
        Platform.runLater(() -> {
            boolean readOnly = editor.getReadOnlyReason() != null;
            undo.setDisable(readOnly || !editor.canUndo());
            redo.setDisable(readOnly || !editor.canRedo());
        });
    }

    /**
     * Wires the editor to the view: concept names, search and peeks by the view; operator names by
     * the view or with the ECL dialect first; ECL text and the count of concepts by the view. The
     * view may not be there yet while the area is being built; the host gives it before the area
     * is shown, and this runs again then and whenever the view changes.
     */
    private void followView() {
        ViewCalculator view;
        ViewCalculator members;
        try {
            view = viewCalculator();
            members = membersView();
        } catch (RuntimeException noViewYet) {
            return;
        }
        if (view == null) {
            return;
        }
        KLDiTreeControlFactory.configure(editor, view);
        // Titled by the pattern's own name under the view, without the tag a fully qualified name ends in.
        String title = ComponentText.name(view, IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.nid());
        editor.setTitle(title.replaceFirst("\\s*\\([^()]*\\)\\s*$", ""));
        editor.setDescriptionResolver(names.resolver(view));
        editor.setEclConcepts(new ViewEclConcepts(view));
        // The members are counted under the card's own view, whatever statuses it allows.
        editor.setEvaluator(new ConceptSetSpecificationEvaluator(members));
        // A member is listed as its concept badge, read by the view that reads names.
        editor.setMemberRowFactory((nid, name) -> memberRow(nid, name, view));
        editor.setMemberSearcher(ConceptSetMemberSearch::found);
        // The members are saved as an enumerated set by the view that reads names, as the person.
        editor.setMemberSaver(new MemberSaver(view));
        // The members are written to a file with the names and the statuses the list shows.
        editor.setMemberExporter(new MemberExporter(view));
        // names are by the view, and so is which sets it sees
        setNames = null;
        followStore();
        bringBack();
        showName(false);
        follow();
    }

    /**
     * A row of the list of members: the concept's badge, as the journal's side panels show one. Its
     * marks follow the settings for glyphs on components, and its identicon the Identicons setting
     * and its shortcut, for as long as the row is shown. The name is the one the list has, which
     * its order is by; the definition status and whether the concept is retired are read by the
     * view that reads names, since a view of retired concepts only reads neither.
     *
     * @param nid  the member's nid
     * @param name the name the list has for it
     * @param view the view that reads names
     * @return the badge
     */
    private static Node memberRow(long nid, String name, ViewCalculator view) {
        KonceptBadge badge = new KonceptBadge(nid, PrimitiveData.publicId(nid), name);
        badge.setStatus(KonceptBadge.computeStatus(nid, view, PremiseType.INFERRED));
        Latest<EntityVersion> latest = view.latest(nid);
        badge.setInactive(latest.isPresent() && !latest.get().active());
        badge.showIdenticonProperty().bind(
                KonceptGlyphSettings.showSidePanelIdenticons().when(KonceptGlyphSettings.liveFor(badge)));
        // The badge is as wide as its marks and its name, and no wider than the row.
        badge.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        return badge;
    }

    /*=========================================================================*
     *                                                                         *
     * The concept that names the set, and its specification in the store      *
     *                                                                         *
     *=========================================================================*/

    /** The view, or null while the host has not given one yet. */
    private ViewCalculator viewOrNull() {
        try {
            return viewCalculator();
        } catch (RuntimeException noViewYet) {
            return null;
        }
    }

    /** Hears the store, once: another writer's change is shown, and a new set is offered by its name. */
    private void followStore() {
        if (!followingStore) {
            Entity.provider().addSubscriberWithWeakReference(storeChanges);
            followingStore = true;
        }
    }

    /** What one offer under the name field is. */
    enum OfferKind {
        /** A set one of whose names has what is typed. */
        SET,
        /** A concept the knowledge base has under a name the search matches, that names no set yet. */
        CONCEPT,
        /** A new set of the name typed. */
        NEW_SET
    }

    /**
     * One thing the name field offers for what is typed.
     *
     * @param label   what the offer says
     * @param concept the nid of the concept offered; 0 for a new set of the name typed
     * @param kind    what the offer is
     */
    record Offer(String label, long concept, OfferKind kind) {
    }

    /**
     * What the name field offers for what is typed, with the knowledge base searched: the sets one
     * of whose names has it; then the concepts the knowledge base has under a name the search
     * matches, that name no set yet, since a specification may be put on any concept (ruled
     * 2026-12-10), the one whose fully qualified name is what is typed first; and, when no set and
     * no concept goes by exactly that name, a new set of that name.
     *
     * @param typed what is typed
     * @return the offers, in that order
     */
    List<Offer> offersFor(String typed) {
        ViewCalculator view = viewOrNull();
        return view == null ? List.of() : offersFor(typed, view, setNames(view), true);
    }

    /**
     * What the name field offers for what is typed.
     *
     * @param typed    what is typed
     * @param view     the view
     * @param setNames every set under the view with its names
     * @param search   false for the sets alone, read from what is held and so at once; true to
     *                 search the knowledge base as well, which is done off the screen's thread
     * @return the offers: sets, concepts, then a new set
     */
    private static List<Offer> offersFor(String typed, ViewCalculator view, Map<Long, List<String>> setNames,
                                         boolean search) {
        String wanted = typed == null ? "" : typed.strip();
        if (wanted.isEmpty()) {
            return List.of();
        }
        String lower = wanted.toLowerCase(Locale.ROOT);
        List<Offer> offered = new ArrayList<>();
        boolean exact = false;
        for (Map.Entry<Long, List<String>> set : setNames.entrySet()) {
            List<String> names = set.getValue();
            Optional<String> has = names.stream()
                    .filter(name -> name.toLowerCase(Locale.ROOT).contains(lower)).findFirst();
            if (has.isEmpty()) {
                continue;
            }
            exact |= names.stream().anyMatch(wanted::equalsIgnoreCase);
            String called = ComponentText.name(view, set.getKey());
            // a set found by another of its names says which
            offered.add(new Offer(called.toLowerCase(Locale.ROOT).contains(lower) ? called : called + "  (" + has.get() + ")",
                    set.getKey(), OfferKind.SET));
        }
        offered.sort(Comparator.comparing(Offer::label, String.CASE_INSENSITIVE_ORDER));
        if (offered.size() > MOST_OFFERED) {
            offered.subList(MOST_OFFERED, offered.size()).clear();
        }
        if (!search) {
            return offered;
        }
        Optional<Long> named = exact ? Optional.empty() : AddConceptSet.named(wanted, view);
        List<Long> found = new ArrayList<>();
        named.filter(concept -> !setNames.containsKey(concept)).ifPresent(found::add);
        String query = searchable(wanted);
        if (!query.isEmpty()) {
            for (AnfValue.Grounded hit : GraphTools.searchConcepts(query, view, MOST_SEARCHED * 2)) {
                if (found.size() >= MOST_SEARCHED) {
                    break;
                }
                long concept = hit.nid();
                if (!found.contains(concept) && !setNames.containsKey(concept)
                        && EntityHandle.get(concept).orNull() instanceof ConceptEntity<?>
                        && SemanticVersions.visible(concept, view)) {
                    found.add(concept);
                }
            }
        }
        // Two concepts that go by one name are told apart by their fully qualified names.
        List<String> called = found.stream().map(concept -> ComponentText.name(view, concept)).toList();
        for (int k = 0; k < found.size(); k++) {
            String label = called.get(k);
            if (called.indexOf(label) != called.lastIndexOf(label)) {
                label = ComponentText.fullyQualifiedName(view, found.get(k));
            }
            offered.add(new Offer(label, found.get(k), OfferKind.CONCEPT));
        }
        if (!exact && named.isEmpty()) {
            offered.add(new Offer("New set “" + wanted + "”", 0, OfferKind.NEW_SET));
        }
        return offered;
    }

    /**
     * What is typed as the search reads it: the words alone. A bracket or a quotation mark is
     * search syntax, and typing a name such as {@code Concept set (IkeFoundation)} passes through
     * an unclosed bracket; the search then finds nothing, and says so in the log as a fault.
     */
    private static String searchable(String typed) {
        return typed.replaceAll("\\p{Punct}", " ").replaceAll("\\s+", " ").strip().toLowerCase(Locale.ROOT);
    }

    /** Every set under the view with its names, read once and again after the store changes. */
    private Map<Long, List<String>> setNames(ViewCalculator view) {
        Map<Long, List<String>> names = setNames;
        if (names == null) {
            names = new LinkedHashMap<>();
            for (long set : ConceptSetSpecificationWrites.sets(view)) {
                names.put(set, ConceptSetSpecificationWrites.names(EntityProxy.Concept.make(set), view));
            }
            setNames = names;
        }
        return names;
    }

    /**
     * Shows, under the name field, what it offers for what is typed: the sets at once, from what
     * is held, and the concepts the knowledge base has once typing rests, searched off the
     * screen's thread, as Komet's own search fields do.
     */
    private void offer(String typed) {
        if (settingName) {
            return;
        }
        searchPause.stop();
        long round = ++typedRound;
        String wanted = typed == null ? "" : typed.strip();
        ViewCalculator view = viewOrNull();
        if (!nameField.isFocused() || wanted.isEmpty() || view == null) {
            offers.hide();
            return;
        }
        Map<Long, List<String>> names = setNames(view);
        showOffers(offersFor(wanted, view, names, false), wanted);
        searchPause.setOnFinished(e -> Thread.ofVirtual().name("concept-set-specification-name-search").start(() -> {
            List<Offer> all = offersFor(wanted, view, names, true);
            Platform.runLater(() -> {
                if (round == typedRound && nameField.isFocused()) {
                    showOffers(all, wanted);
                }
            });
        }));
        searchPause.playFromStart();
    }

    /** Puts the offers under the name field: sets, then concepts under a heading, then a new set. */
    private void showOffers(List<Offer> offered, String wanted) {
        offers.getItems().clear();
        OfferKind before = null;
        for (Offer offer : offered) {
            if (before != null && before != offer.kind()) {
                offers.getItems().add(new SeparatorMenuItem());
            }
            if (offer.kind() == OfferKind.CONCEPT && before != OfferKind.CONCEPT) {
                MenuItem heading = new MenuItem("Concepts that name no set yet");
                heading.setMnemonicParsing(false);
                heading.setDisable(true);
                offers.getItems().add(heading);
            }
            MenuItem item = new MenuItem(offer.label());
            // a name is shown as it is written, underscores and all
            item.setMnemonicParsing(false);
            item.setOnAction(e -> {
                if (offer.kind() == OfferKind.NEW_SET) {
                    newSet(wanted);
                } else {
                    chooseSet(offer.concept());
                }
            });
            offers.getItems().add(item);
            before = offer.kind();
        }
        if (offers.getItems().isEmpty()) {
            offers.hide();
        } else if (!offers.isShowing() && nameField.getScene() != null && nameField.getScene().getWindow() != null
                && nameField.getScene().getWindow().isShowing()) {
            offers.show(nameField, Side.BOTTOM, 0, 0);
        }
    }

    /**
     * Names the set by a component dropped on the name row, as choosing it under the field does:
     * a concept, or the concept a semantic belongs to, as a description dragged from a search.
     * A specification may be put on any concept (ruled 2026-12-10).
     *
     * @param component the nid of the component dropped
     * @return true when it named the set
     */
    boolean drop(long component) {
        ViewCalculator view = viewOrNull();
        long concept = LocalConcepts.conceptNid(component);
        if (view == null || !(EntityHandle.get(concept).orNull() instanceof ConceptEntity<?>)) {
            say("A set is named by a concept, and what was dropped is not one.");
            return false;
        }
        if (!SemanticVersions.visible(concept, view)) {
            say("What was dropped is a concept this view does not see.");
            return false;
        }
        offers.hide();
        searchPause.stop();
        typedRound++;
        chooseSet(concept);
        return true;
    }

    /** Whether a drag carries a component from any place Komet drags one from. */
    private boolean carriesComponent(DragEvent event) {
        return editor.getSkin() instanceof ConceptSetSpecificationControlSkin skin && skin.carriesComponent(event);
    }

    /** The nid of the component a drag carries; {@link Integer#MIN_VALUE} when it carries none. */
    private long droppedComponent(DragEvent event) {
        return editor.getSkin() instanceof ConceptSetSpecificationControlSkin skin
                ? skin.droppedComponent(event) : Integer.MIN_VALUE;
    }

    /**
     * Names the set, as typing the name and pressing Return does. The one set that goes by the
     * name is shown; with none, the set is new, and is made under that name with the first thing
     * built here, or at once when something is built already. A name that is the fully qualified
     * name of a concept that names no set is that concept, which is given what is built here. No
     * name leaves the area a place to try a specification.
     *
     * @param typed the name; blank for none
     */
    public void name(String typed) {
        offers.hide();
        String wanted = typed == null ? "" : typed.strip();
        ViewCalculator view = viewOrNull();
        if (wanted.isEmpty() || view == null) {
            chooseSet(0);
            return;
        }
        List<Long> sets = ConceptSetSpecificationWrites.setsNamed(wanted, view);
        if (sets.size() == 1) {
            chooseSet(sets.getFirst());
        } else if (sets.size() > 1) {
            // what is typed stays, to choose among the sets offered for it
            showName(false);
            say("More than one set goes by “" + wanted + "”. Choose one of those offered under the name.");
        } else {
            newSet(wanted);
        }
    }

    /**
     * Shows the set a concept names, as choosing the set by its name does. Any concept is taken:
     * a concept a source already has for a set, as SNOMED has one for each reference set, is
     * given its specification here.
     *
     * @param concept the concept that names the set; null for none
     */
    public void show(EntityFacade concept) {
        if (concept == null) {
            chooseSet(0);
        } else if (EntityHandle.get(concept.nid()).orNull() instanceof ConceptEntity<?>) {
            chooseSet(concept.nid());
        } else {
            say("A set is named by a concept, and that is not one.");
        }
    }

    /**
     * The person typed a name no set goes by. The set is made under it, its concept and its
     * specification in one unpublished change, with what is built here; with nothing built yet,
     * with the first thing that is. A tree that is the specification of the set shown until now
     * was not built for this one: it stays with its own set, and the new set starts empty. A name
     * that is the fully qualified name of a concept the knowledge base has is that concept,
     * whether or not it was made to name a set: no second concept is made under its name, and a
     * specification may be put on any concept.
     */
    private void newSet(String name) {
        offers.hide();
        ViewCalculator view = viewCalculator();
        Optional<Long> there = AddConceptSet.named(name, view);
        if (there.isPresent()) {
            chooseSet(there.get());
            return;
        }
        boolean anotherSets = namedConcept != 0 && !isEmpty(editor.getValue());
        editor.setReadOnlyReason(null);
        editor.setUnpublished(false);
        storedSpecification = 0;
        namedConcept = 0;
        newSetName = name;
        keepNamedBy();
        showName(true);
        if (anotherSets) {
            takeOut();
            say("“" + name + "” is a new set, and starts empty: the specification that was shown stays with its"
                    + " own set. It is made, under this name, with what is built here.");
        } else if (isEmpty(editor.getValue())) {
            say("“" + name + "” is a new set. It is made, under this name, with what is built here.");
        } else {
            write(editor.getValue());
        }
    }

    /**
     * Takes the tree shown out of the outline without writing anything: it is another set's, or
     * no longer in the store. Undo brings it back, as a thing the person then builds here.
     */
    private void takeOut() {
        showing = true;
        try {
            if (!editor.clear()) {
                editor.setValue(ConceptSetSpecificationControl.emptySpecification());
            }
        } finally {
            showing = false;
        }
    }

    /**
     * The person chose the set, or took the choice away. A set that has a specification shows it.
     * Over something built here that is one edit, so Undo brings back what was built, as a change
     * to that specification; with nothing built here there is nothing to undo. A concept that has
     * none is given what is built here, and is not given the specification of the set shown
     * until now.
     *
     * @param concept the nid of the concept that names the set; 0 for none
     */
    private void chooseSet(long concept) {
        offers.hide();
        boolean anotherSets = namedConcept != 0 && namedConcept != concept;
        editor.setReadOnlyReason(null);
        editor.setUnpublished(false);
        storedSpecification = 0;
        newSetName = null;
        namedAs = null;
        namedConcept = concept;
        keepNamedBy();
        showName(true);
        if (concept == 0) {
            say(null);
            return;
        }
        Optional<SemanticEntityVersion> stored = ConceptSetSpecificationWrites.specificationOf(namedConcept, viewCalculator());
        if (stored.isPresent()) {
            DiTreeEntity tree = ConceptSetSpecificationWrites.treeOf(stored.get());
            if (!tree.equals(editor.getValue())) {
                showing = true;
                try {
                    // What was built here stays one Undo away. With nothing built there is nothing
                    // to bring back, and the specification is shown with no history: an Undo would
                    // otherwise empty it, as the person's change.
                    if (isEmpty(editor.getValue()) || !editor.replace(tree)) {
                        editor.setValue(tree);
                    }
                } finally {
                    showing = false;
                }
            }
            follow();
        } else if (!isEmpty(editor.getValue()) && !anotherSets) {
            write(editor.getValue());
        } else {
            if (!isEmpty(editor.getValue())) {
                takeOut();
            }
            follow();
        }
    }

    /**
     * Shows the name in force in the name field, the named set's or a new set's or none, and the
     * other names the set goes by on the line under it.
     *
     * @param evenWhileTyping false when a change in the store is followed: what a person is
     *                        typing in the field is then left alone
     */
    private void showName(boolean evenWhileTyping) {
        ViewCalculator view = viewOrNull();
        String shown = "";
        List<String> others = List.of();
        if (namedConcept != 0 && view != null && SemanticVersions.visible(namedConcept, view)) {
            String called = ComponentText.name(view, namedConcept);
            namedAs = called;
            shown = called;
            others = ConceptSetSpecificationWrites.names(EntityProxy.Concept.make(namedConcept), view).stream()
                    .filter(name -> !name.equalsIgnoreCase(called)).toList();
        } else if (newSetName != null) {
            shown = newSetName;
        }
        if ((evenWhileTyping || !nameField.isFocused()) && !shown.equals(nameField.getText())) {
            settingName = true;
            try {
                nameField.setText(shown);
            } finally {
                settingName = false;
            }
        }
        alsoNamed.setText(others.isEmpty() ? "" : "Also named: " + String.join("; ", others));
        alsoNamed.setVisible(!others.isEmpty());
        alsoNamed.setManaged(!others.isEmpty());
        addName.setDisable(namedConcept == 0);
    }

    /** Opens the field a further name of the set is typed in. */
    private void askFurtherName() {
        if (namedConcept == 0) {
            return;
        }
        furtherName.clear();
        furtherName.setVisible(true);
        furtherName.setManaged(true);
        furtherName.requestFocus();
    }

    private void closeFurtherName() {
        furtherName.clear();
        furtherName.setVisible(false);
        furtherName.setManaged(false);
    }

    /**
     * Gives the named set a further name, as typing it after Add name and pressing Return does:
     * a further description of the concept that names the set, through the action a script and
     * the assistant use. A refusal is said under the name, and the field keeps what was typed.
     *
     * @param typed the further name
     * @return true when the name was added
     */
    public boolean addFurtherName(String typed) {
        if (namedConcept == 0 || typed == null || typed.isBlank()) {
            return false;
        }
        ViewCalculator view = viewCalculator();
        KometActionResult result = KometActions.expect(KometConcept.ADD_CONCEPT_SET_NAME)
                .perform(AddConceptSetName.input(namedConcept, typed.strip()), view, editCoordinate(view));
        if (!result.completed()) {
            say(result.message());
            return false;
        }
        closeFurtherName();
        setNames = null;
        follow();
        return true;
    }

    /** Called by the entity provider, on the thread of whoever wrote: another writer's change is shown. */
    private void storeChanged(long changedNid) {
        // a set may have been made, named again or discarded: its names are read again when asked for
        setNames = null;
        long named = namedConcept;
        if (named == 0) {
            return;
        }
        long stored = storedSpecification;
        if (changedNid == named || (stored != 0 ? changedNid == stored
                : EntityHandle.get(changedNid).orNull() instanceof SemanticEntity<?> semantic
                        && semantic.patternNid() == IkePattern.CONCEPT_SET_SPECIFICATION_PATTERN.nid()
                        && semantic.referencedComponentNid() == named)) {
            Platform.runLater(this::follow);
        }
    }

    /**
     * Shows the named concept's specification as the store has it under the view, and says where
     * it stands: published, the person's own change waiting to be published, or someone else's,
     * which leaves the outline read-only until it is published or discarded.
     */
    private void follow() {
        if (namedConcept == 0) {
            return;
        }
        ViewCalculator view;
        try {
            view = viewCalculator();
        } catch (RuntimeException noViewYet) {
            return;
        }
        if (view == null) {
            return;
        }
        Optional<SemanticEntityVersion> stored = ConceptSetSpecificationWrites.specificationOf(namedConcept, view);
        boolean gone = stored.isEmpty() && !SemanticVersions.visible(namedConcept, view);
        // A concept that is gone has no name to read: it is called what it was called when shown.
        String name = gone ? namedAs : ComponentText.name(view, namedConcept);
        if (stored.isEmpty()) {
            boolean discarded = storedSpecification != 0;
            storedSpecification = 0;
            editor.setReadOnlyReason(null);
            editor.setUnpublished(false);
            if (discarded && !isEmpty(editor.getValue())) {
                // What was shown is no longer in the store under this view, a discarded first version
                // for one: the outline shows what the store has, which is nothing. Undo brings the
                // tree back, and it is then added as the person's own.
                takeOut();
            }
            if (gone) {
                // The change that made the set was discarded, and its concept with it: the name is
                // that of a new set again, made with the next thing built here, Undo's tree for one.
                namedConcept = 0;
                newSetName = name;
                keepNamedBy();
                showName(false);
                say(name == null ? null : "“" + name + "” is no longer in the knowledge base under this view, as"
                        + " after its change is discarded. It is made again, under this name, with what is built here.");
                return;
            }
            showName(false);
            say(ConceptSetSpecificationWrites.isConceptSet(namedConcept, view)
                    ? name + " has no concept set specification under this view. What is built here is added to it."
                    : name + " is a concept the knowledge base has already, and has no concept set specification"
                            + " under this view. What is built here is added to it.");
            return;
        }
        showName(false);
        SemanticEntityVersion head = stored.get();
        storedSpecification = head.nid();
        DiTreeEntity tree = ConceptSetSpecificationWrites.treeOf(head);
        if (!tree.equals(editor.getValue())) {
            showing = true;
            try {
                editor.setValue(tree);
            } finally {
                showing = false;
            }
        }
        Optional<String> waiting = ConceptSetSpecificationWrites.waitingOn(head, authorOf(view), view);
        editor.setReadOnlyReason(waiting.orElse(null));
        editor.setUnpublished(head.uncommitted());
        if (waiting.isPresent()) {
            // the outline says whose edit is waiting
            say(null);
        } else if (head.uncommitted()) {
            say("Your changes to the specification of " + name
                    + " are waiting in Unpublished Changes, to publish or discard.");
        } else {
            say("The published specification of " + name
                    + ". A change here is written as your own version, not yet published.");
        }
    }

    /**
     * Writes a change the person made to the named concept's specification, through the action a
     * script and the assistant use: Add for a concept with no specification yet, Edit for one that
     * has it. A refusal is shown under the tree, and the outline keeps what the person did.
     */
    private void write(DiTreeEntity tree) {
        if (showing || tree == null || editor.getReadOnlyReason() != null) {
            return;
        }
        if (namedConcept == 0) {
            if (newSetName != null && !isEmpty(tree)) {
                make(newSetName, tree);
            }
            return;
        }
        ViewCalculator view = viewCalculator();
        Optional<SemanticEntityVersion> stored = ConceptSetSpecificationWrites.specificationOf(namedConcept, view);
        if (stored.isEmpty() ? isEmpty(tree) : tree.equals(ConceptSetSpecificationWrites.treeOf(stored.get()))) {
            // nothing to add yet, or the store already has it
            follow();
            return;
        }
        EditCoordinateRecord edit = editCoordinate(view);
        KometActionResult result = stored.isPresent()
                ? KometActions.expect(KometConcept.EDIT_CONCEPT_SET_SPECIFICATION)
                        .perform(EditConceptSetSpecification.input(stored.get().nid(), tree), view, edit)
                : KometActions.expect(KometConcept.ADD_CONCEPT_SET_SPECIFICATION)
                        .perform(AddConceptSetSpecification.input(namedConcept, tree), view, edit);
        if (!result.completed()) {
            editor.setLastRefusal(result.message());
            return;
        }
        follow();
    }

    /**
     * Makes the set the person named, its concept and its specification in one unpublished
     * change, through the action a script and the assistant use. A refusal is shown under the
     * tree, and the outline keeps what the person did.
     */
    private void make(String name, DiTreeEntity tree) {
        ViewCalculator view = viewCalculator();
        KometActionResult result = KometActions.expect(KometConcept.ADD_CONCEPT_SET)
                .perform(AddConceptSet.input(name, tree), view, editCoordinate(view));
        Optional<Long> made = result.completed() ? AddConceptSet.named(name, view) : Optional.empty();
        if (made.isEmpty()) {
            editor.setLastRefusal(result.message());
            return;
        }
        newSetName = null;
        namedConcept = made.get();
        setNames = null;
        keepNamedBy();
        showName(true);
        follow();
    }

    /**
     * Saves the members of the named set as an enumerated set: its own, or another the knowledge
     * base has. A specification that is of no named set has nowhere to save its members.
     */
    private final class MemberSaver implements ConceptSetMemberSaver {

        private final ViewCalculator view;

        private MemberSaver(ViewCalculator view) {
            this.view = view;
        }

        @Override
        public List<ConceptSetMemberSave.Target> targets() {
            long named = namedConcept;
            if (named == 0) {
                return List.of();
            }
            List<ConceptSetMemberSave.Target> targets = new ArrayList<>();
            targets.add(new ConceptSetMemberSave.Target(named, ComponentText.name(view, named)));
            for (ConceptSetMemberSave.Target set : ConceptSetMemberSave.enumeratedSets(view)) {
                if (set.concept() != named) {
                    targets.add(set);
                }
            }
            return targets;
        }

        @Override
        public ConceptSetMemberSave.Plan plan(ConceptSetMemberSave.Target target, ConceptSetSpecificationResult members,
                                              BooleanSupplier cancelled) {
            return ConceptSetMemberSave.plan(namedConcept, target.concept(), members, view, cancelled);
        }

        @Override
        public ConceptSetMemberSave.Saved save(ConceptSetMemberSave.Target target, ConceptSetSpecificationResult members,
                                               BooleanSupplier cancelled) {
            return ConceptSetMemberSave.save(namedConcept, target.concept(), members, view, editCoordinate(view),
                    cancelled);
        }

        @Override
        public Optional<ConceptSetMemberSave.SavedMembers> saved(BooleanSupplier cancelled) {
            long named = namedConcept;
            return named == 0 ? Optional.empty() : ConceptSetMemberSave.saved(named, view, cancelled);
        }
    }

    /**
     * Writes the members to a file of tab-separated text: of the set this area is specifying, with
     * the names and the statuses the list of members shows, read by the view that reads names.
     */
    private final class MemberExporter implements ConceptSetMemberExporter {

        private final ViewCalculator view;

        private MemberExporter(ViewCalculator view) {
            this.view = view;
        }

        @Override
        public String fileName() {
            long named = namedConcept;
            return ConceptSetMemberExport.fileName(named == 0 ? null : ComponentText.name(view, named));
        }

        @Override
        public ConceptSetMemberExport.Exported export(Path file, ConceptSetSpecificationResult members, String eclText,
                                                      LongFunction<String> names, BooleanSupplier cancelled) {
            return ConceptSetMemberExport.export(file, ConceptSetMemberExport.source(namedConcept, eclText, view),
                    members, names, view, cancelled);
        }
    }

    /** The person's edit coordinate: their own author, the module and the path the view edits in. */
    private static EditCoordinateRecord editCoordinate(ViewCalculator view) {
        return EditCoordinateRecord.make(authorOf(view),
                view.viewCoordinateRecord().getDefaultModuleNid(), view.viewCoordinateRecord().getDefaultPathNid());
    }

    private static long authorOf(ViewCalculator view) {
        return view.viewCoordinateRecord().getAuthorNidForChanges();
    }

    private static boolean isEmpty(DiTreeEntity tree) {
        return tree == null || tree.successors(tree.root()).isEmpty();
    }

    private void say(String text) {
        state.setText(text == null ? "" : text);
        // with nothing to say the line takes no room
        state.setVisible(text != null);
        state.setManaged(text != null);
    }

    /**
     * Keeps which concept names the set for the next session, by a UUID and never by a nid. The
     * name of a set that is not made yet is not kept: nothing of it is in the knowledge base.
     */
    private void keepNamedBy() {
        if (!restored) {
            return;
        }
        try {
            KometPreferences prefs = preferences();
            long named = namedConcept;
            if (named == 0) {
                prefs.remove(PREF_NAMED_BY);
            } else {
                UUID uuid = ComponentText.leastUuid(named)
                        .orElseGet(() -> EntityProxy.Concept.make(named).publicId().asUuidArray()[0]);
                prefs.put(PREF_NAMED_BY, uuid.toString());
            }
            prefs.flush();
        } catch (Exception keepFailed) {
            // best-effort, as keeping the specification is
        }
    }

    /**
     * KL context hook: when the view coordinate the area resolves changes, names, ECL text and
     * the count follow it.
     */
    @Override
    public void contextChanged() {
        Platform.runLater(this::followView);
    }

    /** Brings back the specification and the naming kept by the last session, once the view is there. */
    private void bringBack() {
        if (restored) {
            return;
        }
        restored = true;
        try {
            KometPreferences prefs = preferences();
            String kept = prefs.get(PREF_NAMES, OperatorNames.VIEW.name());
            for (OperatorNames choice : OperatorNames.values()) {
                if (choice.name().equals(kept) && choice != names) {
                    names = choice;
                    namesGroup.getToggles().forEach(toggle -> toggle.setSelected(toggle.getUserData() == choice));
                    editor.setDescriptionResolver(names.resolver(viewCalculator()));
                }
            }
            String ecl = prefs.get(PREF_ECL, "");
            if (!ecl.isBlank()) {
                DiTreeEntity tree = EclReader.read(ecl, editor.getEclConcepts());
                editor.setValue(tree);
            }
        } catch (EclRefusal notReadable) {
            // A specification kept by an earlier session that this knowledge base cannot read, since
            // a concept it names is not here: the area starts empty and says why in the log.
            LOG.info("The concept set specification kept by the last session is not read here: {}",
                    notReadable.getMessage());
            editor.setLastRefusal("The specification kept by the last session is not read here: "
                    + notReadable.getMessage());
        } catch (Exception restoreFailed) {
            // a missing or unreadable node just leaves the area empty
        }
        try {
            // The concept the set was named by, when this knowledge base has it. Its specification
            // is shown as the store has it; bringing an area back writes nothing.
            String kept = preferences().get(PREF_NAMED_BY, "");
            if (!kept.isBlank() && editor.getEclConcepts() != null) {
                // a set whose change was discarded since is not there to name
                editor.getEclConcepts().byAlternateIdentifier(EclConcepts.UUID_SCHEME, kept)
                        .filter(concept -> SemanticVersions.visible(concept.nid(), viewCalculator()))
                        .ifPresent(concept -> {
                            namedConcept = concept.nid();
                            showName(true);
                        });
            }
        } catch (Exception restoreFailed) {
            // the area comes back with no concept named
        }
    }

    /**
     * Keeps the specification, each time it is complete, and the naming, for the next session. A
     * specification under construction leaves the last complete one kept; one with everything taken
     * out is kept no longer.
     */
    private void keep(String ecl) {
        if (!restored) {
            return;
        }
        if (ecl != null) {
            persist(ecl);
            return;
        }
        DiTreeEntity tree = editor.getValue();
        if (tree == null || tree.successors(tree.root()).isEmpty()) {
            try {
                KometPreferences prefs = preferences();
                prefs.remove(PREF_ECL);
                prefs.flush();
            } catch (Exception forgetFailed) {
                // best-effort, as keeping is
            }
        }
    }

    private void persist(String ecl) {
        try {
            KometPreferences prefs = preferences();
            if (ecl != null) {
                prefs.put(PREF_ECL, ecl);
            }
            prefs.put(PREF_NAMES, names.name());
            prefs.flush();
        } catch (Exception persistFailed) {
            // best-effort; an unavailable store just means the specification is not kept
        }
    }

    @Override
    protected void subAreaRestoreFromPreferencesOrDefault() {
        // The view and the preferences node are ready by now.
        Platform.runLater(this::followView);
    }

    @Override
    protected void subAreaRevert() {
        // Nothing to revert.
    }

    @Override
    protected void subAreaSave() {
        if (restored) {
            persist(editor.getEclText());
        }
    }

    @Override
    public void knowledgeLayoutBind() {
        hearToolView();
        Platform.runLater(() -> this.lifecycleState.set(LifecycleState.BOUND));
    }

    @Override
    public void knowledgeLayoutUnbind() {
        if (restored) {
            persist(editor.getEclText());
        }
        toolViewChanges.unsubscribe();
        toolViewChanges = Subscription.EMPTY;
        // Stops a count that is still running.
        editor.setEvaluator(null);
        editor.setMemberSaver(null);
        editor.setMemberExporter(null);
    }

    /**
     * Returns a new factory for this area.
     *
     * @return a {@link Factory}
     */
    public static Factory factory() {
        return new Factory();
    }

    /**
     * Restores an area from preferences.
     *
     * @param preferences the preferences node
     * @return the restored area
     */
    public static ConceptSetSpecificationArea restore(KometPreferences preferences) {
        return factory().restore(preferences);
    }

    /**
     * Creates a new area with the given grid settings.
     *
     * @param preferencesFactory factory for the area's preferences node
     * @param areaGridSettings   the grid placement for the new area
     * @return the new area
     */
    public static ConceptSetSpecificationArea create(KlPreferencesFactory preferencesFactory,
                                                  AreaGridSettings areaGridSettings) {
        return factory().create(preferencesFactory, areaGridSettings);
    }

    /**
     * {@code ServiceLoader}-discoverable factory for {@link ConceptSetSpecificationArea}.
     */
    public static final class Factory implements SupplementalAreaBlueprint.Factory<ConceptSetSpecificationArea>,
            KlToolArea.Factory<BorderPane, ConceptSetSpecificationArea> {

        /**
         * The label shown for this tool on the Journal "+" (add) menu.
         *
         * @return the menu label
         */
        @Override
        public String toolName() {
            return "Concept Set Specification";
        }

        /**
         * The icon of this entry on the Journal "+" menu: set braces around members.
         *
         * @return the icon's SVG path on a 16 by 16 grid
         */
        @Override
        public String getMenuIconShape() {
            return KlMenuIcons.SET;
        }

        /**
         * Restores an area from preferences.
         *
         * @param preferences the preferences node
         * @return the restored area
         */
        @Override
        public ConceptSetSpecificationArea restore(KometPreferences preferences) {
            return new ConceptSetSpecificationArea(preferences);
        }

        /**
         * Creates a new area with the given grid settings.
         *
         * @param preferencesFactory factory for the area's preferences node
         * @param areaGridSettings   the grid placement for the new area
         * @return the new area
         */
        @Override
        public ConceptSetSpecificationArea create(KlPreferencesFactory preferencesFactory,
                                               AreaGridSettings areaGridSettings) {
            ConceptSetSpecificationArea area = new ConceptSetSpecificationArea(preferencesFactory, this);
            area.setAreaLayout(areaGridSettings.with(this.getClass()));
            return area;
        }
    }
}
