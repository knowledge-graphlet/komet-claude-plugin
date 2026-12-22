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

import dev.ikm.komet.framework.dnd.KometClipboard;
import dev.ikm.komet.kview.controls.ComponentItemNode;
import dev.ikm.komet.kview.events.MakeConceptWindowEvent;
import dev.ikm.komet.kview.events.ShowNavigationalPanelEvent;
import dev.ikm.komet.kview.mvvm.viewmodel.ViewModelKey;
import dev.ikm.komet.markdown.richtext.BlockPiece;
import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.events.EvtBusFactory;
import dev.ikm.tinkar.events.Subscriber;
import dev.ikm.tinkar.terms.ConceptFacade;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.event.Event;
import javafx.event.EventHandler;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TextInputControl;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.robot.Robot;
import javafx.stage.PopupWindow;
import javafx.stage.Stage;
import javafx.stage.Window;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.komet.claude.HeadlessFx;
import network.ike.komet.claude.anf.editor.AnfStatementControl;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A statement another block states, as an answer of a questionnaire is, unfolded to its tree:
 * the tree is drawn to be read, with nothing in it that takes an edit, a drop or a place in
 * the tab order, and a concept in it can be looked into in three ways. It can be dragged out
 * of the statement as a copy, and a right-click on it opens the concept's own menu, which shows
 * the concept in the hierarchy of the journal the statement stands in, or opens it in a window
 * of that journal. The concepts are concepts of the starter set that stand in for clinical
 * ones, which the starter set does not have.
 *
 * <p>The drag and the right-click are real ones, made by a pointer of the test's own on the
 * headless screen, since only the scene decides which node a press reaches: a tree the mouse
 * passes through is not found by any handler called directly. The headless screen does not
 * follow a press of the secondary button with a request for a menu, as a real screen does, so
 * the test makes that request at the node the scene found for the press.</p>
 *
 * <p>The pointer moves as a hand does, for two reasons found when this test failed beside
 * other work on the same machine. The scene hears of no pointer movement while a concept is
 * dragged, so at the next frame it takes the pointer to be where it was last told of it. A
 * drag that began after the pointer had left the concept, or a pointer that stays where it
 * let go, therefore leaves the dragged concept pointed at, and half a second later its
 * definition opens over the statement and over the next concept pressed. So a drag here begins
 * with a short move within the concept, and after letting go the pointer moves on to a place
 * of rest. The test also says that nothing opened over the statement.</p>
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ShownStatementIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");
    private static final double BASE = 13;
    private static final ConceptFacade TOPIC = IkeConcept.STATEMENT_SUPPORTS;
    private static final ConceptFacade SUBJECT = IkeConcept.STATEMENT_AMENDS;
    private static final ConceptFacade UNIT = IkeConcept.ANF_MEASURE_RESOLUTION;
    private static final String INFO = "anf type=performance id=shown-answer";

    private ViewCalculator view;

    @BeforeAll
    void start() {
        HeadlessFx.select();
        try {
            Platform.startup(() -> { });
        } catch (IllegalStateException alreadyRunning) {
            // started by another test
        }
        Platform.setImplicitExit(false);                             // each test closes its window, and the next opens one
        assertTrue(PB_STARTER_DATA.exists(), "Starter data must be present at " + PB_STARTER_DATA.getAbsolutePath());
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
        new LoadEntitiesFromProtobufFile(PB_STARTER_DATA).compute();
        view = Calculators.View.Default();
    }

    @AfterAll
    void stop() {
        PrimitiveData.stop();
    }

    /** A concept's identifier as a block writes it: every UUID of its public id. */
    private static String id(ConceptFacade concept) {
        return concept.publicId().asUuidList().stream().map(UUID::toString).collect(Collectors.joining(","));
    }

    /** A statement whose topic, subject of information and result's unit are each a concept the knowledge base has. */
    private static String statement() {
        return "topic:: k:Topic[topic] @id=" + id(TOPIC) + "\n"
                + "subject_of_information:: k:Subject[subject] @id=" + id(SUBJECT) + "\n"
                + "result:: [3,5] k:Unit[unit] @id=" + id(UNIT) + "\n";
    }

    /**
     * What a test looks at: the window, the statement's tree, what was dragged over and dropped on the place beside it,
     * and each window that opened over the first, such as a concept's definition, with the listener that notes them.
     */
    private record Shown(Stage stage, AnfStatementControl tree, Region beside, List<String> over, List<String> dropped,
                         List<String> opened, ListChangeListener<Window> watch) {
    }

    /** The statement's block in a window, unfolded to its tree, with a place beside it that takes a concept dropped on it. */
    private Shown show(boolean shownOnly) throws Exception {
        List<String> over = new CopyOnWriteArrayList<>();
        List<String> dropped = new CopyOnWriteArrayList<>();
        List<String> opened = new CopyOnWriteArrayList<>();
        ListChangeListener<Window> watch = change -> {
            while (change.next()) {
                change.getAddedSubList().stream().filter(PopupWindow.class::isInstance)
                        .forEach(window -> opened.add(window.getClass().getSimpleName()));
            }
        };
        Shown shown = onFx(() -> {
            AnfBlockRenderer renderer = new AnfBlockRenderer(view, BASE, new ProfileBlocks());
            renderer.setShownOnly(shownOnly);
            List<BlockPiece> pieces = renderer.render(INFO, statement(), null);
            assertEquals(1, pieces.size(), "a block renders as one piece");
            Node block = pieces.getFirst().node().get();
            VBox statements = new VBox(block);
            statements.setPrefWidth(560);
            Region beside = new Region();
            beside.setPrefSize(220, 400);
            beside.setOnDragOver(event -> {
                if (event.getDragboard().hasContent(KometClipboard.COMPONENT_DRAG_FORMAT)) {
                    over.add(event.getDragboard().getTransferModes().toString());
                    event.acceptTransferModes(TransferMode.COPY);
                }
                event.consume();
            });
            beside.setOnDragDropped(event -> {
                dropped.add(event.getTransferMode() + " " + event.getDragboard().getContent(KometClipboard.COMPONENT_DRAG_FORMAT));
                event.setDropCompleted(true);
                event.consume();
            });
            Stage stage = new Stage();
            stage.setX(0);
            stage.setY(0);
            stage.setScene(new Scene(new HBox(statements, beside), 800, 420));
            stage.show();
            Window.getWindows().addListener(watch);
            // a click on the statement's line unfolds its tree
            block.lookup("#anf-shown-answer").getOnMouseClicked().handle(null);
            AnfStatementControl tree = ((Parent) block).getChildrenUnmodifiable().stream()
                    .filter(AnfStatementControl.class::isInstance).map(AnfStatementControl.class::cast).findFirst().orElseThrow();
            return new Shown(stage, tree, beside, over, dropped, opened, watch);
        });
        pulses();
        return shown;
    }

    private static void collect(Node node, List<Node> into) {
        into.add(node);
        if (node instanceof Parent parent) {
            parent.getChildrenUnmodifiable().forEach(child -> collect(child, into));
        }
    }

    private static List<Node> within(Node node) {
        List<Node> all = new ArrayList<>();
        collect(node, all);
        return all;
    }

    /** The concepts drawn in the tree, in the order drawn. */
    private static List<ComponentItemNode> concepts(AnfStatementControl tree) {
        return within(tree).stream().filter(ComponentItemNode.class::isInstance).map(ComponentItemNode.class::cast).toList();
    }

    /** The concept box that shows a concept. */
    private static ComponentItemNode box(AnfStatementControl tree, ConceptFacade concept) {
        return concepts(tree).stream().filter(box -> PublicId.equals(box.getComponentItem().getPublicId(), concept.publicId()))
                .findFirst().orElseThrow(() -> new AssertionError("no box for " + concept));
    }

    @Test
    void aStatementAnotherBlockStatesIsDrawnToBeRead() throws Exception {
        Shown shown = show(true);
        try {
            assertEquals(3, (int) onFx(() -> concepts(shown.tree()).size()), "the topic, the subject of information and the result's unit");
            assertEquals(List.of(), onFx(() -> within(shown.tree()).stream().filter(TextInputControl.class::isInstance)
                    .map(Node::toString).toList()), "no field to type a bound in");
            assertEquals(List.of(), onFx(() -> within(shown.tree()).stream()
                    .filter(node -> node.isFocusTraversable() && !node.isDisabled()).map(Node::toString).toList()),
                    "nothing the Tab key stops at");
            assertFalse(onFx(() -> shown.tree().isMouseTransparent()), "the mouse reaches the tree, or no concept could be dragged out of it");
        } finally {
            close(shown);
        }

        // the same statement in its own block is its form, which a person edits
        Shown own = show(false);
        try {
            assertEquals(2, (int) onFx(() -> (int) within(own.tree()).stream().filter(TextInputControl.class::isInstance).count()),
                    "a block's own statement has a field for each bound of its result");
        } finally {
            close(own);
        }
    }

    @Test
    void aConceptIsDraggedOutOfItAsACopyAndNothingDroppedOnItChangesIt() throws Exception {
        // a robot on a real screen would move the person's pointer
        Assumptions.assumeTrue("Monocle".equals(System.getProperty("glass.platform")), "a pointer of the test's own");
        Shown shown = show(true);
        try {
            DiTreeEntity before = onFx(() -> shown.tree().getValue());
            Bounds beside = onFx(() -> onScreen(shown.beside()));
            for (ConceptFacade concept : List.of(TOPIC, SUBJECT, UNIT)) {
                shown.over().clear();
                shown.dropped().clear();
                Bounds from = onFx(() -> onScreen(box(shown.tree(), concept)));
                drag(from, beside, beside);
                assertEquals(List.of(), List.copyOf(shown.opened()), "nothing opened over the statement while " + concept + " was dragged");
                assertFalse(shown.over().isEmpty(), "the drag of " + concept + " came over the place beside the statement");
                assertEquals("[COPY]", shown.over().getFirst(), "a concept leaves the statement as a copy, never moved out of it");
                assertEquals(List.of("COPY " + KometClipboard.encodePublicId(concept.publicId())), List.copyOf(shown.dropped()));
            }

            // a concept dropped on another of the statement's concepts replaces nothing: the tree takes no drop
            Bounds topic = onFx(() -> onScreen(box(shown.tree(), TOPIC)));
            Bounds unit = onFx(() -> onScreen(box(shown.tree(), UNIT)));
            drag(topic, unit, beside);
            assertEquals(List.of(), List.copyOf(shown.opened()), "nothing opened over the statement, so the drop was on the statement itself");
            assertEquals(before, onFx(() -> shown.tree().getValue()), "the statement is as it was");
            assertEquals(3, (int) onFx(() -> concepts(shown.tree()).size()));
        } finally {
            close(shown);
        }
    }

    @Test
    void aConceptIsShownInTheHierarchyOrOpenedInAWindowFromItsOwnMenuAlone() throws Exception {
        // a robot on a real screen would move the person's pointer
        Assumptions.assumeTrue("Monocle".equals(System.getProperty("glass.platform")), "a pointer of the test's own");
        // what a journal hears on its own topic: a concept to show in its hierarchy, a concept to open in a window
        UUID journal = UUID.randomUUID();
        List<PublicId> inHierarchy = new CopyOnWriteArrayList<>();
        List<PublicId> inWindow = new CopyOnWriteArrayList<>();
        Subscriber<ShowNavigationalPanelEvent> hierarchy = asked -> {
            assertEquals(ShowNavigationalPanelEvent.SHOW_CONCEPT_NAVIGATIONAL_FROM_CONCEPT, asked.getEventType());
            inHierarchy.add(asked.getConceptFacade().publicId());
        };
        Subscriber<MakeConceptWindowEvent> window = asked -> {
            assertEquals(MakeConceptWindowEvent.OPEN_ENTITY_COMPONENT, asked.getEventType());
            inWindow.add(asked.getEntityFacade().publicId());
        };
        EvtBusFactory.getDefaultEvtBus().subscribe(journal, ShowNavigationalPanelEvent.class, hierarchy);
        EvtBusFactory.getDefaultEvtBus().subscribe(journal, MakeConceptWindowEvent.class, window);
        Shown shown = show(true);
        try {
            // The statement stands in a journal, and in something that has a menu of its own for a right-click
            // nothing else answered, as a block of a document has.
            List<String> around = new CopyOnWriteArrayList<>();
            onFx(() -> {
                Parent root = shown.stage().getScene().getRoot();
                root.getProperties().put(ViewModelKey.CURRENT_JOURNAL_WINDOW_TOPIC, journal);
                root.setOnContextMenuRequested(request -> {
                    around.add(String.valueOf(request.getTarget()));
                    request.consume();
                });
                return null;
            });
            DiTreeEntity before = onFx(() -> shown.tree().getValue());
            Bounds rest = onFx(() -> onScreen(shown.beside()));
            for (ConceptFacade concept : List.of(TOPIC, SUBJECT, UNIT)) {
                for (String way : List.of("Open in Concept Navigator", "Open in Journal")) {
                    inHierarchy.clear();
                    inWindow.clear();
                    Bounds at = onFx(() -> onScreen(box(shown.tree(), concept)));
                    rightClick(shown, at);
                    List<ContextMenu> menus = menusAfterRightClick(1);
                    assertEquals(1, menus.size(), "one menu opens on " + concept);
                    assertEquals(List.of("Open in Concept Navigator", "Open in Journal", "Copy to clipboard"),
                            onFx(() -> menus.getFirst().getItems().stream().map(MenuItem::getText).filter(Objects::nonNull).toList()),
                            "the concept's own menu");
                    assertEquals(List.of(), List.copyOf(around),
                            "the right-click on " + concept + " stops at the concept's menu: what the statement stands in opens no menu of its own");
                    choose(menus.getFirst(), way, rest);
                    if (way.equals("Open in Concept Navigator")) {
                        assertEquals(List.of(concept.publicId()), List.copyOf(inHierarchy), "the journal is asked to show " + concept + " in its hierarchy");
                        assertEquals(List.of(), List.copyOf(inWindow));
                    } else {
                        assertEquals(List.of(concept.publicId()), List.copyOf(inWindow), "the journal is asked to open " + concept + " in a window");
                        assertEquals(List.of(), List.copyOf(inHierarchy));
                    }
                }
            }

            // a right-click on the statement where there is no concept is still for what the statement stands in
            Bounds bounds = onFx(() -> onScreen(within(shown.tree()).stream()
                    .filter(node -> node instanceof Label label && label.getText() != null && label.getText().startsWith("["))
                    .findFirst().orElseThrow(() -> new AssertionError("the result's bounds are drawn as text"))));
            rightClick(shown, bounds);
            assertEquals(List.of(), menusAfterRightClick(0), "no concept's menu where there is no concept");
            assertEquals(1, around.size(), "a right-click on the result's bounds reaches what the statement stands in");

            assertEquals(before, onFx(() -> shown.tree().getValue()), "the statement is as it was");
        } finally {
            EvtBusFactory.getDefaultEvtBus().unsubscribe(journal, ShowNavigationalPanelEvent.class, hierarchy);
            EvtBusFactory.getDefaultEvtBus().unsubscribe(journal, MakeConceptWindowEvent.class, window);
            close(shown);
        }
    }

    // ── The pointer, and waiting ──────────────────────────────────────────

    /** A node's place on the screen. */
    private static Bounds onScreen(Node node) {
        return node.localToScreen(node.getBoundsInLocal());
    }

    /**
     * Presses in the middle of one place, moves a little within it so that the drag begins there,
     * moves to the middle of another place in steps, lets go, and moves on to a place of rest.
     * Once the drag has begun the toolkit runs a loop of its own inside the turn that began it,
     * until the button is let go; so no step waits for the one before it to return. The move to
     * rest is asked for in the turn that lets go, so that it is the next thing the scene hears.
     */
    private static void drag(Bounds from, Bounds to, Bounds rest) throws Exception {
        double x0 = from.getCenterX();
        double y0 = from.getCenterY();
        double x1 = to.getCenterX();
        double y1 = to.getCenterY();
        Platform.runLater(() -> {
            Robot robot = new Robot();
            robot.mouseMove(x0, y0);
            robot.mousePress(MouseButton.PRIMARY);
        });
        Thread.sleep(120);
        double within = x0 + Math.min(30, from.getWidth() / 2 - 4);
        Platform.runLater(() -> new Robot().mouseMove(within, y0));
        Thread.sleep(80);
        int steps = 8;
        for (int step = 1; step <= steps; step++) {
            double x = within + (x1 - within) * step / steps;
            double y = y0 + (y1 - y0) * step / steps;
            Platform.runLater(() -> new Robot().mouseMove(x, y));
            Thread.sleep(80);
        }
        Platform.runLater(() -> {
            new Robot().mouseRelease(MouseButton.PRIMARY);
            Platform.runLater(() -> new Robot().mouseMove(rest.getCenterX() + 2, rest.getCenterY() + 2));
        });
        Thread.sleep(120);
        pulses();
    }

    /**
     * Moves the pointer to the middle of a place and clicks the secondary button there, as a hand asks for a menu.
     * A real screen follows the press with a request for a menu at the node the scene found under the pointer.
     * The headless screen sends the press and no request, so the request is made here, at the node the scene
     * found for the press and in the turn after it.
     */
    private static void rightClick(Shown shown, Bounds at) throws Exception {
        // nothing that opened over the statement before is left over the place: a menu, or a concept's definition
        for (int tries = 0; tries < 25 && onFx(() -> Window.getWindows().stream().anyMatch(open -> open instanceof PopupWindow && open.isShowing())); tries++) {
            Thread.sleep(80);
        }
        Platform.runLater(() -> {
            Scene scene = shown.stage().getScene();
            scene.addEventFilter(MouseEvent.MOUSE_PRESSED, new EventHandler<>() {
                @Override
                public void handle(MouseEvent press) {
                    if (press.getButton() != MouseButton.SECONDARY) {
                        return;
                    }
                    scene.removeEventFilter(MouseEvent.MOUSE_PRESSED, this);
                    Node found = press.getPickResult().getIntersectedNode();
                    ContextMenuEvent request = new ContextMenuEvent(ContextMenuEvent.CONTEXT_MENU_REQUESTED,
                            press.getSceneX(), press.getSceneY(), press.getScreenX(), press.getScreenY(), false, press.getPickResult());
                    Platform.runLater(() -> Event.fireEvent(found, request));
                }
            });
            Robot robot = new Robot();
            robot.mouseMove(at.getCenterX(), at.getCenterY());
            robot.mouseClick(MouseButton.SECONDARY);
        });
        Thread.sleep(120);
    }

    /**
     * The menus open after a right-click. Waits until as many as are looked for are open, for two seconds at the
     * most, and a little longer when none is looked for, so that a menu that should not open has had time to.
     */
    private static List<ContextMenu> menusAfterRightClick(int lookedFor) throws Exception {
        List<ContextMenu> menus = List.of();
        for (int tries = 0; tries < 25; tries++) {
            pulses();
            menus = onFx(() -> Window.getWindows().stream().filter(ContextMenu.class::isInstance).map(ContextMenu.class::cast)
                    .filter(Window::isShowing).toList());
            if (lookedFor > 0 && menus.size() >= lookedFor) {
                break;
            }
            if (lookedFor == 0 && tries >= 1) {
                break;
            }
        }
        return menus;
    }

    /** Chooses a command of a menu by its name, which closes the menu, and moves the pointer on to a place of rest. */
    private static void choose(ContextMenu menu, String command, Bounds rest) throws Exception {
        onFx(() -> {
            MenuItem item = menu.getItems().stream().filter(each -> command.equals(each.getText())).findFirst()
                    .orElseThrow(() -> new AssertionError("no command " + command));
            item.fire();
            menu.hide();
            new Robot().mouseMove(rest.getCenterX() + 2, rest.getCenterY() + 2);
            return null;
        });
        pulses();
    }

    private static void close(Shown shown) throws Exception {
        onFx(() -> {
            Window.getWindows().removeListener(shown.watch());
            shown.stage().close();
            return null;
        });
    }

    private static void pulses() throws Exception {
        for (int i = 0; i < 8; i++) {
            Thread.sleep(40);
            onFx(() -> null);
        }
    }

    private static <T> T onFx(Callable<T> body) throws Exception {
        CompletableFuture<T> result = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                result.complete(body.call());
            } catch (Throwable t) {
                result.completeExceptionally(t);
            }
        });
        return result.get(1, TimeUnit.MINUTES);
    }
}
