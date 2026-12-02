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

import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * The Text size section of the sidebar's settings ({@link AssistantPane}): one joined stepper
 * (smaller, the size, larger), a way back to the default, and a preview of a short exchange drawn
 * at the chosen size.
 *
 * <p>The sidebar's settings view replaces the conversation, so a change of size shows nowhere but
 * here: the preview is what the person sees change. The column sits at the top of the region the
 * view gives it and the preview takes the height that is left, so nothing floats at mid-height in
 * a tall pane.
 *
 * <p>This is the sidebar's own; the card's settings popup in a window keeps the card's section.
 * It knows nothing of the card: the size is read and set through what it is handed, and it is
 * styled by the pane's stylesheet ({@code assistant-pane.css}).
 */
final class AssistantPaneTextSize extends VBox {

    private final double min;
    private final double max;
    private final double defaultSize;
    private final DoubleSupplier size;
    private final DoubleFunction<? extends Node> preview;

    private final Button smaller = new Button("A−");
    private final Button larger = new Button("A+");
    private final Button reset = new Button("Reset to default");
    private final Label value = new Label();
    private final StackPane previewFrame = new StackPane();

    /**
     * Makes the section.
     *
     * @param min         the smallest size, in px
     * @param max         the largest size, in px
     * @param defaultSize the size Reset to default returns to, in px
     * @param size        reads the size now in use
     * @param setSize     takes a new size, which the owner applies and persists
     * @param preview     draws the preview at a size; asked again after each change
     */
    AssistantPaneTextSize(double min, double max, double defaultSize, DoubleSupplier size,
                          DoubleConsumer setSize, DoubleFunction<? extends Node> preview) {
        this.min = min;
        this.max = max;
        this.defaultSize = defaultSize;
        this.size = size;
        this.preview = preview;

        getStyleClass().add("assistant-pane-text-size");

        smaller.setId("assistantTextSmaller");
        smaller.getStyleClass().addAll("assistant-pane-text-size-step", "assistant-pane-text-size-smaller");
        smaller.setTooltip(new Tooltip("Smaller text"));
        smaller.setAccessibleText("Smaller text");
        smaller.setOnAction(e -> change(setSize, size.getAsDouble() - 1));

        larger.setId("assistantTextLarger");
        larger.getStyleClass().addAll("assistant-pane-text-size-step", "assistant-pane-text-size-larger");
        larger.setTooltip(new Tooltip("Larger text"));
        larger.setAccessibleText("Larger text");
        larger.setOnAction(e -> change(setSize, size.getAsDouble() + 1));

        value.setId("assistantTextSize");
        value.getStyleClass().add("assistant-pane-text-size-value");
        value.setMinWidth(Region.USE_PREF_SIZE);

        for (Region part : new Region[] {smaller, value, larger}) {
            part.setMaxHeight(Double.MAX_VALUE);
        }
        HBox stepper = new HBox(smaller, value, larger);
        stepper.getStyleClass().add("assistant-pane-text-size-stepper");
        stepper.setMaxWidth(Region.USE_PREF_SIZE);

        reset.setId("assistantTextSizeReset");
        reset.getStyleClass().add("assistant-pane-text-size-reset");
        reset.setMinWidth(Region.USE_PREF_SIZE);
        reset.setOnAction(e -> change(setSize, defaultSize));

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox controls = new HBox(10, stepper, spacer, reset);
        controls.setAlignment(Pos.CENTER_LEFT);

        Label hint = new Label("Applies to the conversation and the message box. "
                + Math.round(min) + " to " + Math.round(max) + " px.");
        hint.getStyleClass().add("assistant-pane-text-size-hint");
        hint.setWrapText(true);

        Label caption = new Label("Preview");
        caption.getStyleClass().add("assistant-pane-text-size-caption");
        previewFrame.setId("assistantTextSizePreview");
        previewFrame.getStyleClass().add("assistant-pane-text-size-preview");
        previewFrame.setMinHeight(0);
        VBox.setVgrow(previewFrame, Priority.ALWAYS);
        VBox previewBox = new VBox(6, caption, previewFrame);
        previewBox.setMinHeight(0);
        VBox.setVgrow(previewBox, Priority.ALWAYS);

        getChildren().addAll(controls, hint, previewBox);
        setAlignment(Pos.TOP_LEFT);
        setSpacing(12);
        show();
    }

    /** Hands the owner the new size, held to the range, then shows what the owner settled on. */
    private void change(DoubleConsumer setSize, double wanted) {
        setSize.accept(Math.max(min, Math.min(max, wanted)));
        show();
    }

    /** Shows the size in use: the figure, which controls can still move it, and the preview. */
    private void show() {
        double now = size.getAsDouble();
        value.setText(Math.round(now) + " px");
        smaller.setDisable(now <= min);
        larger.setDisable(now >= max);
        reset.setDisable(Math.round(now) == Math.round(defaultSize));
        previewFrame.getChildren().setAll(preview.apply(now));
    }
}
