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

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.StackPane;
import network.ike.komet.claude.HeadlessFx;
import network.ike.komet.claude.conceptset.editor.ConceptSetMemberList.Found;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetMembers.Member;
import org.eclipse.collections.api.factory.primitive.LongSets;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * The list of the members of a concept set ({@link ConceptSetMemberList}): every member by name
 * whatever the size of the set, only the rows in view drawn, and a field that searches within the
 * members, by the name a row shows at once and by what the text index finds once typing rests;
 * and, where the host gives an editor for it, a switch from that simple search to an advanced one
 * that keeps the members the host's clauses match.
 *
 * <p>The list is in a scene that is never shown, so no window opens.</p>
 */
class ConceptSetMemberListTest {

    @BeforeAll
    static void start() {
        try {
            HeadlessFx.select();
            Platform.startup(() -> { });
        } catch (IllegalStateException alreadyStarted) {
            // Started by another test class in this JVM.
        } catch (RuntimeException | Error noToolkit) {
            Assumptions.abort("no JavaFX toolkit here: " + noToolkit);
        }
    }

    @Test
    void everyMemberOfALargeSetIsListedByNameAndOnlyTheRowsInViewAreDrawn() throws Exception {
        int size = 300_000;
        ConceptSetMemberList list = list();
        fx(() -> list.show(LongStream.rangeClosed(1, size).toArray(), nid -> String.format("Member %06d", size - nid)));
        await("the names of every member", () -> list.getShown().size() == size);

        assertEquals("Member 000000", onFx(() -> list.getShown().getFirst().name()));
        assertEquals(String.format("Member %06d", size - 1), onFx(() -> list.getShown().getLast().name()));
        assertEquals("A–Z", summary(list));
        assertEquals("", message(list));
        // The rows drawn are the rows in view: a handful, of the three hundred thousand listed.
        List<String> drawn = drawn(list);
        assertTrue(drawn.size() >= 3 && drawn.size() <= 30, drawn.size() + " rows are drawn");
        assertEquals("Member 000000", drawn.getFirst());
        assertEquals("Member 000001", drawn.get(1));

        // A search within them is by the name shown, at once.
        fx(() -> search(list).setText("member 1234"));
        assertEquals(100, onFx(() -> list.getShown().size()), "Member 123400 to Member 123499");
        assertEquals("100 of 300,000 · A–Z", summary(list));
        assertEquals("Member 123400", drawn(list).getFirst());
    }

    @Test
    void aLineSaysTheNamesAreBeingReadUntilTheRowsAreThere() throws Exception {
        ConceptSetMemberList list = list();
        CountDownLatch read = new CountDownLatch(1);
        fx(() -> list.show(new long[] {1, 2}, nid -> {
            awaitQuietly(read);
            return "Member " + nid;
        }));

        assertEquals("Reading the names of the members…", message(list));
        assertEquals("", summary(list));
        assertTrue(onFx(() -> search(list).isDisabled()), "there is nothing to search within yet");
        assertEquals(List.of(), drawn(list));

        read.countDown();
        await("the names", () -> list.getShown().size() == 2);
        assertEquals("", message(list));
        assertFalse(onFx(() -> search(list).isDisabled()));
        assertEquals(List.of("Member 1", "Member 2"), drawn(list));
    }

    @Test
    void theFieldKeepsTheMembersWithWhatIsTypedInTheNameShownLetterCaseAside() throws Exception {
        ConceptSetMemberList list = shown("Heart disease", "heart failure", "Lung disease", "Renal failure");

        fx(() -> search(list).setText("HEART"));
        assertEquals(List.of("Heart disease", "heart failure"), names(list));
        assertEquals("2 of 4 · A–Z", summary(list));

        fx(() -> search(list).setText("t dis"));
        assertEquals(List.of("Heart disease"), names(list), "what is typed is looked for anywhere in the name");

        fx(() -> search(list).setText("spleen"));
        assertEquals(List.of(), names(list));
        assertEquals("No member has that in a name.", message(list));
        assertEquals("0 of 4 · A–Z", summary(list));

        fx(() -> search(list).setText("  "));
        assertEquals(List.of("Heart disease", "heart failure", "Lung disease", "Renal failure"), names(list));
        assertEquals("A–Z", summary(list));
        assertEquals("", message(list));
    }

    @Test
    void onceTypingRestsTheMembersTheTextIndexFindsAreKeptAsWell() throws Exception {
        ConceptSetMemberList list = shown("Heart disease", "Lung disease", "Renal failure");
        List<String> asked = new CopyOnWriteArrayList<>();
        // The index finds the third member by another of its names, and a concept that is no member.
        fx(() -> list.searcherProperty().set(typed -> {
            asked.add(typed);
            return new Found(LongSets.immutable.of(3, 99), false);
        }));

        fx(() -> search(list).setText("kidney"));
        assertEquals(List.of(), names(list), "no name shown has it");
        await("the answer of the text index", () -> list.getShown().size() == 1);
        assertEquals(List.of("Renal failure"), names(list));
        assertEquals("1 of 3 · A–Z", summary(list));
        assertEquals("", message(list));
        assertEquals(List.of("kidney"), asked, "the index is asked once, when typing rests");

        // Nothing typed: every member, and the index is not asked.
        fx(() -> search(list).setText(""));
        assertEquals(3, names(list).size());
        Thread.sleep(600);
        assertEquals(List.of("kidney"), asked);
    }

    @Test
    void anAnswerTheIndexCutShortIsSaid() throws Exception {
        ConceptSetMemberList list = shown("Heart disease", "Lung disease");
        fx(() -> list.searcherProperty().set(typed -> new Found(LongSets.immutable.of(2), true)));

        fx(() -> search(list).setText("disease"));
        assertEquals("A–Z", summary(list), "every member has it in the name shown");
        await("the answer of the text index",
                () -> ((Label) list.lookup(".ec-member-summary")).getText().contains("text index"));
        assertEquals("A–Z · the text index gave only its first matches", summary(list));

        // What is typed next is searched afresh.
        fx(() -> list.searcherProperty().set(typed -> new Found(LongSets.immutable.empty(), false)));
        fx(() -> search(list).setText("lung"));
        assertEquals("1 of 2 · A–Z", summary(list));
    }

    @Test
    void anAnswerToWhatWasTypedBeforeIsDropped() throws Exception {
        ConceptSetMemberList list = shown("Heart disease", "Lung disease", "Renal failure");
        CountDownLatch slow = new CountDownLatch(1);
        fx(() -> list.searcherProperty().set(typed -> {
            if (typed.equals("first")) {
                awaitQuietly(slow);
                return new Found(LongSets.immutable.of(1), false);
            }
            return new Found(LongSets.immutable.of(3), false);
        }));

        fx(() -> search(list).setText("first"));
        Thread.sleep(600);
        fx(() -> search(list).setText("second"));
        await("the answer to what is typed now", () -> list.getShown().size() == 1);
        slow.countDown();
        Thread.sleep(300);

        assertEquals(List.of("Renal failure"), names(list), "the late answer to the first text changed nothing");
    }

    @Test
    void aListShownAgainStopsTheReadingOfTheOneBefore() throws Exception {
        ConceptSetMemberList list = list();
        CountDownLatch never = new CountDownLatch(1);
        fx(() -> list.show(new long[] {1, 2, 3}, nid -> {
            awaitQuietly(never);
            return "of the set before " + nid;
        }));
        fx(() -> list.show(new long[] {7, 8}, nid -> "Member " + nid));
        await("the names of the members now", () -> list.getShown().size() == 2);
        never.countDown();
        Thread.sleep(300);

        assertEquals(List.of("Member 7", "Member 8"), names(list));

        fx(list::clear);
        assertEquals(List.of(), names(list));
        assertEquals("", summary(list));
        assertEquals("", message(list));
    }

    @Test
    void aRowIsWhatTheHostDrawsForItsMemberAndIsDrawnAgainWhenTheHostChangesHowItDraws() throws Exception {
        ConceptSetMemberList list = shown("Heart disease", "Lung disease");
        assertEquals(List.of("Heart disease", "Lung disease"), drawn(list), "with no host, a row is the name");

        fx(() -> list.rowFactoryProperty().set((nid, name) -> new Label(nid + " as the host draws " + name)));
        assertEquals(List.of("1 as the host draws Heart disease", "2 as the host draws Lung disease"), drawn(list));

        fx(() -> list.rowFactoryProperty().set((nid, name) -> new Label("another way: " + name)));
        assertEquals(List.of("another way: Heart disease", "another way: Lung disease"), drawn(list));
    }

    @Test
    void whatIsTypedIsAskedOfTheIndexAsWordsEachRequiredAndTheLastAsTheStartOfAWord() {
        assertEquals("+heart*", ConceptSetMemberSearch.query("Heart"));
        assertEquals("+heart +dis*", ConceptSetMemberSearch.query("  Heart   dis "));
        // Punctuation is a word break, never search syntax.
        assertEquals("+concept +set +ikefoundation*", ConceptSetMemberSearch.query("Concept set (IkeFoundation"));
        assertEquals("+a +and +b*", ConceptSetMemberSearch.query("\"a\" AND +b*"));
        assertEquals("", ConceptSetMemberSearch.query(" (\" "));
        assertEquals("", ConceptSetMemberSearch.query(null));
    }

    @Test
    void theListSearchesByWordsAloneUntilTheHostGivesAnEditorForAnAdvancedSearch() throws Exception {
        ConceptSetMemberList list = shown("Heart disease", "Lung disease");
        assertFalse(onFx(() -> list.lookup(".ec-search-kind").isVisible()), "no editor, no switch");
        assertTrue(onFx(() -> search(list).isVisible()));
        assertFalse(onFx(() -> list.advancedProperty().get()));

        fx(() -> list.advancedEditorProperty().set(() -> new Label("the host's clauses")));

        assertTrue(onFx(() -> list.lookup(".ec-search-kind").isVisible()));
        assertEquals("Simple", onFx(() -> kind(list, "simple").getText()));
        assertEquals("Advanced", onFx(() -> kind(list, "advanced").getText()));
        assertTrue(onFx(() -> kind(list, "simple").isSelected()), "the list starts on the simple search");
        assertFalse(onFx(() -> kind(list, "advanced").isSelected()));
        assertTrue(onFx(() -> search(list).isVisible()), "and the field is still there");
        assertEquals(List.of(), withinTexts(list), "the editor is not made until it is asked for");
    }

    @Test
    void advancedPutsTheHostsEditorInTheFieldsPlaceAndKeepsTheMembersItsClausesMatch() throws Exception {
        ConceptSetMemberList list = shown("Heart disease", "Heart failure", "Lung disease", "Renal failure");
        AtomicInteger made = new AtomicInteger();
        fx(() -> list.advancedEditorProperty().set(() -> new Label("the host's clauses " + made.incrementAndGet())));

        fx(() -> kind(list, "advanced").fire());

        assertTrue(onFx(() -> list.advancedProperty().get()));
        assertTrue(onFx(() -> kind(list, "advanced").isSelected()));
        assertFalse(onFx(() -> kind(list, "simple").isSelected()));
        assertFalse(onFx(() -> search(list).isVisible()), "the editor stands in the field's place");
        assertEquals(List.of("the host's clauses 1"), withinTexts(list));
        // Until a clause is complete the host gives nothing, and every member is listed.
        assertEquals(List.of("Heart disease", "Heart failure", "Lung disease", "Renal failure"), names(list));
        assertEquals("A–Z", summary(list));

        // The host gives the concepts its clauses match, members or not; the members among them are kept.
        fx(() -> list.advancedKeptProperty().set(LongSets.immutable.of(2, 4, 99)));
        assertEquals(List.of("Heart failure", "Renal failure"), names(list));
        assertEquals("2 of 4 · A–Z", summary(list));
        assertEquals(List.of("Heart failure", "Renal failure"), drawn(list));

        fx(() -> list.advancedKeptProperty().set(LongSets.immutable.of(99)));
        assertEquals(List.of(), names(list));
        assertEquals("No member matches the clauses.", message(list));
        assertEquals("0 of 4 · A–Z", summary(list));

        // A line of the host's is said in place of the count: that it is working, or why it could not.
        fx(() -> {
            list.advancedKeptProperty().set(null);
            list.advancedSaysProperty().set("Working out which members match…");
        });
        assertEquals("Working out which members match…", summary(list));
        assertEquals(4, names(list).size());
        fx(() -> list.advancedSaysProperty().set(null));
        assertEquals("A–Z", summary(list));

        // Choosing the segment that is chosen already leaves it chosen.
        fx(() -> kind(list, "advanced").fire());
        assertTrue(onFx(() -> kind(list, "advanced").isSelected()));
        assertEquals(1, made.get(), "the editor is made once");
    }

    @Test
    void theTwoSearchesAreOneOrTheOtherAndEachKeepsWhatWasPutInIt() throws Exception {
        ConceptSetMemberList list = shown("Heart disease", "Heart failure", "Lung disease", "Renal failure");
        fx(() -> list.advancedEditorProperty().set(() -> new Label("the host's clauses")));
        fx(() -> search(list).setText("heart"));
        assertEquals(List.of("Heart disease", "Heart failure"), names(list));

        // Advanced: what is typed no longer counts, only what the clauses match.
        fx(() -> {
            kind(list, "advanced").fire();
            list.advancedKeptProperty().set(LongSets.immutable.of(3, 4));
        });
        assertEquals(List.of("Lung disease", "Renal failure"), names(list));
        assertEquals("2 of 4 · A–Z", summary(list));

        // Back on Simple: the words typed before are there and count again; the clauses do not.
        fx(() -> kind(list, "simple").fire());
        assertFalse(onFx(() -> list.advancedProperty().get()));
        assertTrue(onFx(() -> search(list).isVisible()));
        assertEquals("heart", onFx(() -> search(list).getText()));
        assertEquals(List.of("Heart disease", "Heart failure"), names(list));
        assertEquals(List.of(), withinTexts(list), "the editor is out of sight");

        // And on Advanced again the clauses are as they were left.
        fx(() -> kind(list, "advanced").fire());
        assertEquals(List.of("Lung disease", "Renal failure"), names(list));
        assertEquals(List.of("the host's clauses"), withinTexts(list));
    }

    @Test
    void whenTheHostTakesItsEditorAwayTheListIsBackOnTheSimpleSearch() throws Exception {
        ConceptSetMemberList list = shown("Heart disease", "Lung disease");
        fx(() -> {
            list.advancedEditorProperty().set(() -> new Label("the host's clauses"));
            kind(list, "advanced").fire();
            list.advancedKeptProperty().set(LongSets.immutable.of(2));
        });
        assertEquals(List.of("Lung disease"), names(list));

        fx(() -> list.advancedEditorProperty().set(null));

        assertFalse(onFx(() -> list.advancedProperty().get()));
        assertFalse(onFx(() -> list.lookup(".ec-search-kind").isVisible()));
        assertTrue(onFx(() -> search(list).isVisible()));
        assertEquals(List.of("Heart disease", "Lung disease"), names(list));
    }

    // ── the list, and reads of it ────────────────────────────────────────

    private static ConceptSetMemberList list() throws Exception {
        return onFx(() -> {
            ConceptSetMemberList list = new ConceptSetMemberList();
            new Scene(new StackPane(list), 600, 400);
            return list;
        });
    }

    /** A list of members of these names, numbered from one in the order given, once its rows are there. */
    private static ConceptSetMemberList shown(String... names) throws Exception {
        ConceptSetMemberList list = list();
        Map<Long, String> named = new HashMap<>();
        for (String name : names) {
            named.put(named.size() + 1L, name);
        }
        fx(() -> list.show(LongStream.rangeClosed(1, names.length).toArray(), named::get));
        await("the names", () -> list.getShown().size() == names.length);
        return list;
    }

    private static List<String> names(ConceptSetMemberList list) throws Exception {
        return onFx(() -> list.getShown().stream().map(Member::name).toList());
    }

    /** The text of the rows drawn, top to bottom. */
    private static List<String> drawn(ConceptSetMemberList list) throws Exception {
        return onFx(() -> {
            // The scene is never shown, so nothing gives its root a size or lays it out but this.
            Parent root = list.getScene().getRoot();
            root.resize(list.getScene().getWidth(), list.getScene().getHeight());
            for (int pass = 0; pass < 2; pass++) {
                root.applyCss();
                root.layout();
            }
            return list.lookupAll(".ec-member").stream().map(ListCell.class::cast)
                    .filter(cell -> !cell.isEmpty() && cell.isVisible())
                    .sorted(Comparator.comparingInt(ListCell::getIndex))
                    .map(cell -> assertInstanceOf(Label.class, (Node) cell.getGraphic()).getText()).toList();
        });
    }

    /** A segment of the switch between the two searches: {@code simple} or {@code advanced}. */
    private static ToggleButton kind(ConceptSetMemberList list, String which) {
        return (ToggleButton) list.lookup(".ec-search-" + which);
    }

    /** The text of the host's editor of the advanced search where it is in sight; none where it is not. */
    private static List<String> withinTexts(ConceptSetMemberList list) throws Exception {
        return onFx(() -> {
            Node box = list.lookup(".ec-search-within");
            if (!box.isVisible()) {
                return List.<String>of();
            }
            return ((Parent) box).getChildrenUnmodifiable().stream().map(Label.class::cast).map(Label::getText).toList();
        });
    }

    private static TextField search(ConceptSetMemberList list) {
        return (TextField) list.lookup(".ec-member-search");
    }

    private static String summary(ConceptSetMemberList list) throws Exception {
        return onFx(() -> ((Label) list.lookup(".ec-member-summary")).getText());
    }

    /** The line said in place of the rows, empty when the rows are shown. */
    private static String message(ConceptSetMemberList list) throws Exception {
        return onFx(() -> {
            Label line = (Label) list.lookup(".ec-member-message");
            return line.isVisible() ? line.getText() : "";
        });
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(30, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static <T> T onFx(Callable<T> work) throws Exception {
        CompletableFuture<T> result = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                result.complete(work.call());
            } catch (Throwable failure) {
                result.completeExceptionally(failure);
            }
        });
        return result.get(30, TimeUnit.SECONDS);
    }

    private static void fx(Runnable work) throws Exception {
        onFx(() -> {
            work.run();
            return null;
        });
    }

    /** Waits for something that happens off the FX thread and is then shown on it. */
    private static void await(String what, Callable<Boolean> shown) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        while (!onFx(shown)) {
            if (System.nanoTime() > deadline) {
                fail("Not within a minute: " + what);
            }
            Thread.sleep(50);
        }
    }
}
