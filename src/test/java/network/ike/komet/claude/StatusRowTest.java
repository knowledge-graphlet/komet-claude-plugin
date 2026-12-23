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
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import network.ike.komet.claude.anthropic.AnthropicClient;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The assistant's status strip keeps its buttons whole in a narrow place. In the sidebar the row is
 * about 370 points wide; with a long line beside it the Continue button of a request paused at its
 * round limit was drawn 25 points wide, as "…", in the first check against the real assistant
 * (2026-12-22). The row is the one the card builds ({@link ClaudeCard#statusRow}), laid out here in
 * a scene that is never shown.
 */
class StatusRowTest {

    /** The width the sidebar gives the row, as measured in Komet with the sidebar at its default width. */
    private static final double SIDEBAR = 371;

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
    void aButtonKeepsItsWidthAndTheLineGivesWay() throws Exception {
        double[] widths = onFx(() -> {
            Label status = new Label("Failed after 3 min 12 s: the service did not answer, and what was sent is kept for Retry");
            status.setStyle("-fx-font-size: 11px;");
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            Button stop = new Button("Stop");
            stop.setVisible(false);
            stop.setManaged(false);
            Button retry = new Button("Retry");
            Button onward = new Button("Continue");
            HBox row = ClaudeCard.statusRow(status, spacer, stop, retry, onward);
            VBox pane = new VBox(row);
            new Scene(pane, SIDEBAR, 60);
            pane.applyCss();
            pane.layout();
            return new double[] {
                    onward.getWidth(), onward.prefWidth(-1), retry.getWidth(), retry.prefWidth(-1),
                    onward.getBoundsInParent().getMaxX(), row.getWidth(), status.getWidth(), status.prefWidth(-1)};
        });
        assertEquals(widths[1], widths[0], 0.5, "Continue is as wide as its text needs");
        assertEquals(widths[3], widths[2], 0.5, "and so is Retry beside it");
        assertTrue(widths[0] > 40, "which is a word, not an ellipsis: " + widths[0]);
        assertTrue(widths[4] <= widths[5] + 0.5, "Continue ends inside the row: " + widths[4] + " of " + widths[5]);
        assertTrue(widths[6] < widths[7], "the line is what gave way: " + widths[6] + " of " + widths[7]);
    }

    @Test
    void theLineOfAPausedRequestFitsBesideContinue() throws Exception {
        double[] widths = onFx(() -> {
            // the longest it gets: the limit itself, and a request that ran for minutes
            Label status = new Label(ClaudeCard.pausedOutcome(AnthropicClient.DEFAULT_MAX_TURNS, "12 min 48 s"));
            status.setStyle("-fx-font-size: 11px;");
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            Button onward = new Button("Continue");
            HBox row = ClaudeCard.statusRow(status, spacer, onward);
            VBox pane = new VBox(row);
            new Scene(pane, SIDEBAR, 60);
            pane.applyCss();
            pane.layout();
            return new double[] {status.getWidth(), status.prefWidth(-1), onward.getWidth(), onward.prefWidth(-1)};
        });
        assertEquals(widths[1], widths[0], 0.5, "the paused line is read whole in the sidebar");
        assertEquals(widths[3], widths[2], 0.5, "with Continue whole beside it");
    }

    private static <T> T onFx(Callable<T> work) throws Exception {
        CompletableFuture<T> done = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                done.complete(work.call());
            } catch (Throwable t) {
                done.completeExceptionally(t);
            }
        });
        return done.get(30, TimeUnit.SECONDS);
    }
}
