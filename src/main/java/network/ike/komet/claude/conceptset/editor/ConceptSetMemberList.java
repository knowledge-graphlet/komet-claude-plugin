/*
 * Copyright © 2026 Knowledge Graphlet, LLC and IKE Network contributors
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
package network.ike.komet.claude.conceptset.editor;

import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Pos;
import javafx.scene.AccessibleRole;
import javafx.scene.Node;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetMembers;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetMembers.Member;
import org.eclipse.collections.api.set.primitive.LongSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.function.Supplier;

/**
 * The members of a concept set, listed by name, with a field that searches within them
 * (IKE-Network/ike-issues#1445).
 *
 * <p>A set may have hundreds of thousands of members, and every one of them is listed. The list
 * draws only the rows in view, each of one height. The names are read off the application thread
 * ({@link ConceptSetMembers#byName}) and a line says so until the rows are there; a list asked for
 * again, for another set or another view, stops the reading of the one before.
 *
 * <p>What a row is drawn as is the host's: {@link #rowFactoryProperty()} gives the node of a
 * member, a concept badge where there is a view to draw one by, and without it a row is the
 * member's name.
 *
 * <p>The field keeps the members that have what is typed in a name. The name a row shows is
 * compared at once, letter case aside. A member has other names than the one shown, which the
 * knowledge base's text index reads: once typing rests {@link #searcherProperty()} is asked, off
 * the application thread, which concepts the index finds for what is typed, and the members among
 * them are kept as well.
 *
 * <p>That search by words is the simple one, and the one the list starts on. Where the host gives
 * an editor for it ({@link #advancedEditorProperty()}), a switch, Simple or Advanced, stands before
 * the field (KEC, 2026-12-11). Advanced puts the editor in the field's place: a person builds
 * clauses there, and the list keeps the members the clauses match, which the host gives as
 * {@link #advancedKeptProperty()}. The two searches are one or the other, never both at once, and
 * each keeps what was last put in it while the other is chosen.
 */
public final class ConceptSetMemberList extends VBox {

    private static final Logger LOG = LoggerFactory.getLogger(ConceptSetMemberList.class);

    /** Said in place of the rows while the names are read. */
    static final String READING = "Reading the names of the members…";
    /** Said in place of the rows when no member has what is typed in a name. */
    static final String NONE_FOUND = "No member has that in a name.";
    /** The prompt of the search field. */
    static final String SEARCH_PROMPT = "Search the members";
    /** The order of the rows, said beside the field. */
    static final String ORDER = "A–Z";
    /** The search by words: the one the list starts on. */
    static final String SIMPLE = "Simple";
    /** The search by clauses, built in the host's editor. */
    static final String ADVANCED = "Advanced";
    /** Said in place of the rows when the clauses of the advanced search match no member. */
    static final String NONE_MATCH = "No member matches the clauses.";

    /** Every row is of this height, so the list places a row without measuring the ones before it. */
    private static final double ROW_HEIGHT = 30;
    /** How long typing rests before the text index is asked. */
    private static final Duration RESTS = Duration.millis(300);

    private final ObservableList<Member> members = FXCollections.observableArrayList();
    private final FilteredList<Member> shown = new FilteredList<>(members);
    private final ListView<Member> list = new ListView<>(shown);
    private final TextField search = new TextField();
    private final Label summary = new Label();
    private final Label message = new Label();
    private final PauseTransition rests = new PauseTransition(RESTS);
    /** Simple or Advanced: the two exclude each other, so one segmented control. */
    private final ToggleButton simpleChoice = new ToggleButton(SIMPLE);
    private final ToggleButton advancedChoice = new ToggleButton(ADVANCED);
    private final ToggleGroup searchKinds = new ToggleGroup();
    private final HBox searchKind = new HBox(simpleChoice, advancedChoice);
    /** Takes the room of the search field while Advanced is chosen. */
    private final Region inPlaceOfField = new Region();
    /** The host's editor of the advanced search, under the switch while Advanced is chosen. */
    private final VBox advancedBox = new VBox();

    private final ObjectProperty<BiFunction<Long, String, Node>> rowFactory =
            new SimpleObjectProperty<>(this, "rowFactory");
    private final ObjectProperty<Function<String, Found>> searcher = new SimpleObjectProperty<>(this, "searcher");
    private final ObjectProperty<Supplier<Node>> advancedEditor = new SimpleObjectProperty<>(this, "advancedEditor");
    private final ObjectProperty<LongSet> advancedKept = new SimpleObjectProperty<>(this, "advancedKept");
    private final ObjectProperty<String> advancedSays = new SimpleObjectProperty<>(this, "advancedSays");
    private final ReadOnlyBooleanWrapper advanced = new ReadOnlyBooleanWrapper(this, "advanced");

    /** Stops the reading of names started for the members before these. */
    private AtomicBoolean cancelled = new AtomicBoolean();
    /** True while the names of the members to list are being read. */
    private boolean reading;
    /** What the text index found for the text now in the field, or null: not asked, or not answered yet. */
    private Found found;
    /** Counts the searches asked of the index, so an answer to an earlier text is dropped. */
    private int asked;
    /** Counts the row factories set, so a row drawn by an earlier one is drawn again. */
    private int drawnBy;

    /**
     * What the text index found for what is typed.
     *
     * @param concepts the nids of the concepts found, members or not
     * @param cut      true when the index had more matches than it was asked for, so a member may
     *                 be missing from {@code concepts}
     */
    public record Found(LongSet concepts, boolean cut) {
    }

    /** An empty list. */
    public ConceptSetMemberList() {
        search.setPromptText(SEARCH_PROMPT);
        search.getStyleClass().add("ec-member-search");
        HBox.setHgrow(search, Priority.ALWAYS);
        summary.getStyleClass().addAll("ec-count", "ec-member-summary");
        summary.setMinWidth(Region.USE_PREF_SIZE);
        searchKind.getStyleClass().addAll("ec-segmented", "ec-search-kind");
        simpleChoice.getStyleClass().addAll("ec-segment", "ec-search-simple");
        advancedChoice.getStyleClass().addAll("ec-segment", "ec-search-advanced");
        for (ToggleButton choice : List.of(simpleChoice, advancedChoice)) {
            // One of a group of which one is always chosen: the arrow keys move the choice.
            choice.setToggleGroup(searchKinds);
            choice.setAccessibleRole(AccessibleRole.RADIO_BUTTON);
            choice.setMinWidth(Region.USE_PREF_SIZE);
        }
        simpleChoice.setSelected(true);
        searchKinds.selectedToggleProperty().subscribe((was, is) -> {
            if (is == null) {
                // The segment that is chosen was chosen again: it stays chosen.
                was.setSelected(true);
            } else {
                choose(is == advancedChoice);
            }
        });
        HBox.setHgrow(inPlaceOfField, Priority.ALWAYS);
        advancedBox.getStyleClass().add("ec-search-within");
        HBox searchRow = new HBox(8, searchKind, search, inPlaceOfField, summary);
        searchRow.setAlignment(Pos.CENTER_LEFT);

        message.getStyleClass().addAll("ec-count", "ec-member-message");
        message.setWrapText(true);

        list.getStyleClass().add("ec-selection");
        list.setFixedCellSize(ROW_HEIGHT);
        list.setCellFactory(_ -> new MemberCell());
        list.setPrefHeight(220);

        getChildren().addAll(searchRow, advancedBox, message, list);
        getStyleClass().add("ec-members");
        setSpacing(4);

        search.textProperty().subscribe((was, is) -> typed());
        rests.setOnFinished(_ -> ask());
        rowFactory.subscribe((was, is) -> {
            drawnBy++;
            list.refresh();
        });
        shown.subscribe(this::say);
        advancedEditor.subscribe((was, is) -> {
            // Another editor, or none: what was built in the one before is not this one's.
            advancedBox.getChildren().clear();
            choose(false);
        });
        advancedKept.subscribe((was, is) -> keep());
        advancedSays.subscribe((was, is) -> say());
        showKind();
        say();
    }

    /**
     * Lists the members of a set, by name. The names are read off the application thread; until
     * they are, a line says so in place of the rows.
     *
     * @param concepts the nids of the members
     * @param names    the name of a concept under the view; asked from several threads at once
     */
    public void show(long[] concepts, LongFunction<String> names) {
        cancelled.set(true);
        AtomicBoolean stopped = new AtomicBoolean();
        cancelled = stopped;
        members.clear();
        reading = true;
        say();
        Thread.ofVirtual().name("concept-set-member-names").start(() -> {
            List<Member> named;
            try {
                named = ConceptSetMembers.byName(concepts, names, stopped::get);
            } catch (CancellationException another) {
                // the members of another set, or under another view, are being listed in their place
                return;
            }
            Platform.runLater(() -> {
                if (!stopped.get()) {
                    reading = false;
                    members.setAll(named);
                    say();
                }
            });
        });
    }

    /** Lists nothing, and stops a reading of names still under way. */
    public void clear() {
        cancelled.set(true);
        reading = false;
        members.clear();
        say();
    }

    /** @return the members listed now, in the order of the rows: every member, or those the field keeps */
    public ObservableList<Member> getShown() {
        return shown;
    }

    /**
     * What a row is drawn as: given a member's nid and the name the list has for it, its node.
     * While it is null a row is the name.
     *
     * @return the property of the row factory
     */
    public ObjectProperty<BiFunction<Long, String, Node>> rowFactoryProperty() {
        return rowFactory;
    }

    /**
     * Asks the knowledge base's text index which concepts it finds for what is typed. It is called
     * off the application thread, once typing rests. While it is null only the names shown are
     * searched.
     *
     * @return the property of the searcher
     */
    public ObjectProperty<Function<String, Found>> searcherProperty() {
        return searcher;
    }

    /**
     * Makes the editor of the advanced search: asked once, when Advanced is first chosen, and the
     * node it gives is kept under the switch from then on. While it is null the list has no
     * switch, and searches by words alone.
     *
     * @return the property of what makes the editor
     */
    public ObjectProperty<Supplier<Node>> advancedEditorProperty() {
        return advancedEditor;
    }

    /**
     * The concepts the advanced search keeps, members or not: the list shows the members among
     * them while Advanced is chosen. While it is null every member is shown, as before a clause
     * is complete.
     *
     * @return the property of the concepts kept
     */
    public ObjectProperty<LongSet> advancedKeptProperty() {
        return advancedKept;
    }

    /**
     * A line about the advanced search, said beside the switch in place of the count while
     * Advanced is chosen: that the clauses are being worked out, or why they could not be. Null
     * when there is nothing to say.
     *
     * @return the property of the line
     */
    public ObjectProperty<String> advancedSaysProperty() {
        return advancedSays;
    }

    /** @return whether Advanced is chosen: the list keeps what the clauses match, and not what is typed */
    public ReadOnlyBooleanProperty advancedProperty() {
        return advanced.getReadOnlyProperty();
    }

    /*=========================================================================*
     *                                                                         *
     * Search                                                                  *
     *                                                                         *
     *=========================================================================*/

    /** Simple or Advanced. Advanced is chosen only where the host gives an editor for it. */
    private void choose(boolean isAdvanced) {
        Supplier<Node> editor = advancedEditor.get();
        boolean chosen = isAdvanced && editor != null;
        if (chosen && advancedBox.getChildren().isEmpty()) {
            advancedBox.getChildren().add(editor.get());
        }
        advanced.set(chosen);
        showKind();
        keep();
    }

    /** Shows the switch where there is an editor to switch to, and the field or the editor by what is chosen. */
    private void showKind() {
        boolean offered = advancedEditor.get() != null;
        boolean chosen = advanced.get();
        searchKinds.selectToggle(chosen ? advancedChoice : simpleChoice);
        searchKind.setVisible(offered);
        searchKind.setManaged(offered);
        search.setVisible(!chosen);
        search.setManaged(!chosen);
        inPlaceOfField.setVisible(chosen);
        inPlaceOfField.setManaged(chosen);
        advancedBox.setVisible(chosen);
        advancedBox.setManaged(chosen);
    }

    /** The names shown are searched at once; the text index is asked once typing rests. */
    private void typed() {
        asked++;
        found = null;
        keep();
        rests.stop();
        if (!wanted().isEmpty() && searcher.get() != null) {
            rests.playFromStart();
        }
    }

    private String wanted() {
        String text = search.getText();
        return text == null ? "" : text.strip();
    }

    private void ask() {
        Function<String, Found> by = searcher.get();
        String text = wanted();
        if (by == null || text.isEmpty()) {
            return;
        }
        int asking = ++asked;
        Thread.ofVirtual().name("concept-set-member-search").start(() -> {
            Found answer;
            try {
                answer = by.apply(text);
            } catch (RuntimeException notSearched) {
                LOG.warn("The text index could not be searched for the members of a concept set", notSearched);
                return;
            }
            Platform.runLater(() -> {
                if (asking == asked && answer != null) {
                    found = answer;
                    keep();
                }
            });
        });
    }

    /**
     * Keeps the members that have what is typed in the name shown, and those the index found; or,
     * while Advanced is chosen, the members among the concepts its clauses match.
     */
    private void keep() {
        if (advanced.get()) {
            LongSet matched = advancedKept.get();
            shown.setPredicate(matched == null ? null : member -> matched.contains(member.nid()));
            say();
            return;
        }
        String text = wanted();
        Found also = found;
        shown.setPredicate(text.isEmpty() ? null
                : member -> has(member.name(), text) || also != null && also.concepts().contains(member.nid()));
        say();
    }

    /** Compares in place: lower-casing every name on each key typed would copy the whole list each time. */
    private static boolean has(String name, String text) {
        for (int start = 0, last = name.length() - text.length(); start <= last; start++) {
            if (name.regionMatches(true, start, text, 0, text.length())) {
                return true;
            }
        }
        return false;
    }

    /** Says how many members are listed, and a line in place of the rows when there are none to show. */
    private void say() {
        int all = members.size();
        int kept = shown.size();
        boolean byClauses = advanced.get();
        String line = reading ? READING : all > 0 && kept == 0 ? (byClauses ? NONE_MATCH : NONE_FOUND) : null;
        message.setText(line == null ? "" : line);
        message.setVisible(line != null);
        message.setManaged(line != null);
        list.setVisible(line == null);
        list.setManaged(line == null);
        search.setDisable(reading);
        searchKind.setDisable(reading);
        String said = reading || all == 0 ? ""
                : kept == all ? ORDER
                : String.format("%,d of %,d", kept, all) + " · " + ORDER;
        if (!said.isEmpty() && !byClauses && found != null && found.cut()) {
            said += " · the text index gave only its first matches";
        }
        String working = byClauses ? advancedSays.get() : null;
        summary.setText(working == null || working.isBlank() || reading ? said : working);
    }

    /*=========================================================================*
     *                                                                         *
     * Rows                                                                    *
     *                                                                         *
     *=========================================================================*/

    /** A row: the member as the host draws it, or its name. The node is kept while the row shows the same member. */
    private final class MemberCell extends ListCell<Member> {

        private Node row;
        private long rowNid;
        private int rowDrawnBy = -1;

        MemberCell() {
            // A row is as wide as the list, whatever the length of its name: a long name is cut, not scrolled to.
            setPrefWidth(0);
            setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            getStyleClass().add("ec-member");
        }

        @Override
        protected void updateItem(Member member, boolean empty) {
            super.updateItem(member, empty);
            if (empty || member == null) {
                row = null;
                setGraphic(null);
                return;
            }
            if (row == null || rowNid != member.nid() || rowDrawnBy != drawnBy) {
                row = draw(member);
                rowNid = member.nid();
                rowDrawnBy = drawnBy;
            }
            setGraphic(row);
        }

        private Node draw(Member member) {
            BiFunction<Long, String, Node> by = rowFactory.get();
            if (by != null) {
                try {
                    return by.apply(member.nid(), member.name());
                } catch (RuntimeException notDrawn) {
                    LOG.warn("A member of a concept set could not be drawn as the host draws it; its name is shown",
                            notDrawn);
                }
            }
            return new Label(member.name());
        }
    }
}
