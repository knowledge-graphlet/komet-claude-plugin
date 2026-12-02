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
package network.ike.komet.claude;

import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/** The sidebar's Text size section: the stepper, Reset to default and the preview. */
class AssistantPaneTextSizeTest {

    /** The owner of a size, as the card is: it holds the size and applies what it is handed. */
    private static final class Owner {
        double size;
        final List<Double> previewed = new ArrayList<>();

        Owner(double size) {
            this.size = size;
        }

        AssistantPaneTextSize section() {
            return new AssistantPaneTextSize(9, 28, 13, () -> size, wanted -> size = wanted, at -> {
                previewed.add(at);
                Region preview = new Region();
                preview.setPrefSize(298, 200);
                preview.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
                return preview;
            });
        }
    }

    @BeforeAll
    static void startJavaFx() {
        HeadlessFx.select();
        try {
            Platform.startup(() -> { });
        } catch (IllegalStateException alreadyRunning) {
            // started by another test
        }
    }

    private static Button button(AssistantPaneTextSize section, String id) {
        return (Button) section.lookup("#" + id);
    }

    private static String shown(AssistantPaneTextSize section) {
        return ((Label) section.lookup("#assistantTextSize")).getText();
    }

    @Test
    void aPressMovesTheSizeAPixelAndShowsIt() throws Exception {
        onFx(() -> {
            Owner owner = new Owner(13);
            AssistantPaneTextSize section = owner.section();
            assertEquals("13 px", shown(section));
            button(section, "assistantTextLarger").fire();
            assertEquals(14, owner.size, 1e-9);
            assertEquals("14 px", shown(section));
            button(section, "assistantTextSmaller").fire();
            button(section, "assistantTextSmaller").fire();
            assertEquals(12, owner.size, 1e-9);
            assertEquals("12 px", shown(section));
        });
    }

    @Test
    void thePreviewIsDrawnAgainAtEachSize() throws Exception {
        onFx(() -> {
            Owner owner = new Owner(13);
            AssistantPaneTextSize section = owner.section();
            button(section, "assistantTextLarger").fire();
            button(section, "assistantTextLarger").fire();
            assertEquals(List.of(13.0, 14.0, 15.0), owner.previewed, "once when made, then once a press");
        });
    }

    @Test
    void theStepperStopsAtTheEndsOfTheRange() throws Exception {
        onFx(() -> {
            Owner small = new Owner(10);
            AssistantPaneTextSize section = small.section();
            assertFalse(button(section, "assistantTextSmaller").isDisable());
            button(section, "assistantTextSmaller").fire();
            assertEquals(9, small.size, 1e-9);
            assertTrue(button(section, "assistantTextSmaller").isDisable(), "nothing smaller than the smallest");
            assertFalse(button(section, "assistantTextLarger").isDisable());

            Owner large = new Owner(28);
            AssistantPaneTextSize atTop = large.section();
            assertTrue(button(atTop, "assistantTextLarger").isDisable(), "nothing larger than the largest");
            assertFalse(button(atTop, "assistantTextSmaller").isDisable());
        });
    }

    @Test
    void resetReturnsToTheDefaultAndIsOffThere() throws Exception {
        onFx(() -> {
            Owner owner = new Owner(13);
            AssistantPaneTextSize section = owner.section();
            Button reset = button(section, "assistantTextSizeReset");
            assertTrue(reset.isDisable(), "nothing to reset at the default");
            button(section, "assistantTextLarger").fire();
            button(section, "assistantTextLarger").fire();
            assertFalse(reset.isDisable());
            reset.fire();
            assertEquals(13, owner.size, 1e-9);
            assertEquals("13 px", shown(section));
            assertTrue(reset.isDisable());
        });
    }

    /**
     * The pane's settings view gives a section the whole height of its body. The controls stay
     * under the view's head, and the preview takes the height that is left: nothing floats at
     * mid-height.
     */
    @Test
    void inATallPaneTheControlsSitAtTheTopAndThePreviewFillsTheRest() throws Exception {
        onFx(() -> {
            AssistantPaneTextSize section = new Owner(13).section();
            VBox.setVgrow(section, Priority.ALWAYS);
            VBox pane = new VBox(section);
            new Scene(pane, 380, 500);
            pane.applyCss();
            pane.layout();
            assertEquals(500, section.getHeight(), 1e-9, "the section is as tall as its pane");
            Bounds stepper = inPane(pane, button(section, "assistantTextSmaller"));
            assertTrue(stepper.getMaxY() < 60, "the stepper is at the top, not at " + stepper.getMinY());
            Node preview = section.lookup("#assistantTextSizePreview");
            assertEquals(500, inPane(pane, preview).getMaxY(), 1e-9, "the preview reaches the foot of the pane");
            assertTrue(inPane(pane, preview).getHeight() > 300, "and takes the height the controls leave");
        });
    }

    private static Bounds inPane(Node pane, Node node) {
        return pane.sceneToLocal(node.localToScene(node.getBoundsInLocal()));
    }

    private static void onFx(Runnable body) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Platform.runLater(() -> {
            try {
                body.run();
            } catch (Throwable thrown) {
                failure.set(thrown);
            } finally {
                done.countDown();
            }
        });
        if (!done.await(30, TimeUnit.SECONDS)) {
            fail("the JavaFX thread did not answer");
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
    }
}
