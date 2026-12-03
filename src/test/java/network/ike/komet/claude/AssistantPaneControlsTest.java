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
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.paint.Paint;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * The sections the card builds for the pane's settings: marked {@link AssistantPane#CARD_CONTROLS},
 * their stock controls take the pane's look, and nothing outside the mark does.
 */
class AssistantPaneControlsTest {

    private static final Color ACCENT = Color.web("#4A7AD2");

    @BeforeAll
    static void startJavaFx() {
        HeadlessFx.select();
        try {
            Platform.startup(() -> { });
        } catch (IllegalStateException alreadyRunning) {
            // started by another test
        }
    }

    @Test
    void aMarkedSectionDrawsItsControlsInThePanesLook() throws Exception {
        onFx(() -> {
            CheckBox checked = new CheckBox("Small caps");
            checked.setSelected(true);
            Button button = new Button("Open the Trash…");
            VBox section = new VBox(checked, button);
            section.getStyleClass().add(AssistantPane.CARD_CONTROLS);
            styled(section);
            assertEquals(ACCENT, fill((Region) checked.lookup(".box")), "a checked box is the accent blue");
            assertEquals(Color.WHITE, fill((Region) checked.lookup(".mark")), "with a white tick");
            assertEquals(ACCENT, button.getTextFill(), "a button's label is the accent blue");
        });
    }

    @Test
    void controlsOutsideTheMarkKeepTheirOwnLook() throws Exception {
        onFx(() -> {
            CheckBox checked = new CheckBox("Small caps");
            checked.setSelected(true);
            Button button = new Button("A+");
            styled(new VBox(checked, button));
            assertNotEquals(ACCENT, fill((Region) checked.lookup(".box")));
            assertNotEquals(ACCENT, button.getTextFill(), "the pane's own sections style their own buttons");
        });
    }

    /** Puts {@code section} in a pane that carries the assistant pane's stylesheet, and applies it. */
    private static void styled(VBox section) {
        VBox pane = new VBox(section);
        pane.getStyleClass().add("assistant-pane");
        pane.getStylesheets().add(AssistantPane.class.getResource("assistant-pane.css").toExternalForm());
        new Scene(pane, 380, 300);
        pane.applyCss();
        pane.layout();
    }

    private static Paint fill(Region region) {
        return region.getBackground().getFills().getFirst().getFill();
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
