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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import network.ike.komet.document.KonceptTokens;

/**
 * Runs the Send button of the sidebar's composer ({@link AssistantPane}), and keeps the messages
 * written while the assistant is answering. It is not a control of its own: the composer makes the
 * button and hands it over, and places the strip of queued messages this makes.
 *
 * <p>While a reply is on its way the control is the stop control, a white square on the blue plate.
 * Once something is written in the compose surface it is Send again: the message is then
 * <em>queued</em>, shown in a strip over the compose surface. The chat {@linkplain #take takes} what
 * is queued at the assistant's next step, between two of its tool calls, so the reply on its way
 * answers it too. What is still queued when the reply lands is sent then, as a message of its own;
 * several go one at a time, each after the reply to the one before it.
 *
 * <p>A reply that is stopped or fails sends nothing: what is queued waits, and goes after the next
 * reply that lands (a Retry's among them), or when Send is pressed with the conversation idle. Each
 * queued message can be taken back out of the strip. The queue is each conversation's own and is
 * not saved with it.
 *
 * <p>All of it is for the JavaFX thread, but {@link #take}, which the thread a reply is asked on calls.
 *
 * <p>This is the sidebar's own; a card in a Komet window keeps its Send and Stop buttons. It knows
 * the card only as a {@link Chat}, and is styled by the pane's stylesheet
 * ({@code assistant-pane.css}).
 */
final class AssistantPaneSendHelper {

    /** The chat the control sends in: the card, as far as the control needs it. */
    interface Chat {

        /** @return the conversation on screen, or {@code null} before there is one */
        Object conversation();

        /**
         * @param conversation one of the chat's conversations
         * @return whether the assistant is answering in it
         */
        boolean busy(Object conversation);

        /** @return what is written in the compose surface, trimmed; empty for nothing */
        String draft();

        /** Empties the compose surface. */
        void clearDraft();

        /**
         * Sends a message in a conversation the assistant is not answering in.
         *
         * @param conversation one of the chat's conversations
         * @param text         the message
         * @return whether it was sent; {@code false} when the chat could not send it, as without a key
         */
        boolean send(Object conversation, String text);

        /** Stops the reply on its way in the conversation on screen. */
        void stop();
    }

    private static final String STOP = "assistant-pane-stop";

    private final Chat chat;
    private final Button button;
    private final Label caption = new Label();
    private final VBox rows = new VBox(2);
    private final VBox queuedView = new VBox(4, caption, rows);
    /**
     * The messages waiting in each conversation, oldest first; a conversation that is gone takes its own
     * along. Read and changed only while holding it, and never held across a call to the chat.
     */
    private final Map<Object, List<String>> queued = new WeakHashMap<>();
    /** The conversation and messages the strip was last drawn for. */
    private Object shownFor;
    private List<String> shown = List.of();

    /**
     * Takes over a composer's Send button.
     *
     * @param button the composer's Send button, which this takes over
     * @param chat   the chat it sends in
     */
    AssistantPaneSendHelper(Button button, Chat chat) {
        this.button = button;
        this.chat = chat;
        button.setId("assistantPaneSend");
        button.setOnAction(e -> pressed());
        caption.getStyleClass().add("assistant-pane-queued-caption");
        queuedView.setId("assistantPaneQueued");
        queuedView.getStyleClass().add("assistant-pane-queued");
        queuedView.setVisible(false);
        queuedView.setManaged(false);
    }

    /** @return the strip of queued messages, which goes over the compose surface; it takes no room while empty */
    Node queuedView() {
        return queuedView;
    }

    /**
     * Enter in the compose surface: sends what is written, or queues it while the assistant is
     * answering. It never stops a reply.
     */
    void submit() {
        Object conversation = chat.conversation();
        if (conversation == null) {
            return;
        }
        String text = chat.draft();
        if (chat.busy(conversation)) {
            if (!text.isEmpty()) {
                add(conversation, text);
                chat.clearDraft();
                refresh();
            }
            return;
        }
        if (waiting(conversation).isEmpty()) {
            if (!text.isEmpty() && chat.send(conversation, text)) {
                chat.clearDraft();
            }
            return;
        }
        // What was queued goes first, in the order it was written.
        if (!text.isEmpty()) {
            add(conversation, text);
            chat.clearDraft();
        }
        sendNext(conversation);
    }

    /**
     * A reply has ended in a conversation.
     *
     * @param conversation the conversation
     * @param landed       whether the reply landed; {@code false} when it was stopped or failed
     */
    void settled(Object conversation, boolean landed) {
        if (landed) {
            sendNext(conversation);
        } else {
            refresh();
        }
    }

    /**
     * Takes what is queued in a conversation, for the reply on its way there to answer too. The
     * strip follows on the JavaFX thread. This is the one method for another thread: the one the
     * reply is asked on.
     *
     * @param conversation the conversation the assistant is answering in
     * @return the queued messages, oldest first, no longer queued; empty for none
     */
    List<String> take(Object conversation) {
        List<String> taken;
        synchronized (queued) {
            List<String> waiting = queued.get(conversation);
            if (waiting == null || waiting.isEmpty()) {
                return List.of();
            }
            taken = List.copyOf(waiting);
            waiting.clear();
        }
        Platform.runLater(this::refresh);
        return taken;
    }

    /** Shows the control and the strip as the conversation on screen, and what is written, now ask. */
    void refresh() {
        Object conversation = chat.conversation();
        boolean busy = conversation != null && chat.busy(conversation);
        boolean stops = busy && chat.draft().isEmpty();
        showStop(stops);
        if (!stops) {
            button.setTooltip(busy ? new Tooltip("Send to the assistant at its next step") : null);
        }
        List<String> waiting = waiting(conversation);
        caption.setText(busy ? "Queued: goes to the assistant at its next step" : "Queued: press Send to send");
        if (conversation != shownFor || !waiting.equals(shown)) {
            shownFor = conversation;
            shown = waiting;
            rows.getChildren().clear();
            for (int i = 0; i < shown.size(); i++) {
                rows.getChildren().add(row(conversation, i, shown.get(i)));
            }
        }
        queuedView.setVisible(!shown.isEmpty());
        queuedView.setManaged(!shown.isEmpty());
    }

    private void pressed() {
        Object conversation = chat.conversation();
        if (conversation != null && chat.busy(conversation) && chat.draft().isEmpty()) {
            chat.stop();
        } else {
            submit();
        }
    }

    /** @return a copy of what is queued in a conversation, oldest first */
    private List<String> waiting(Object conversation) {
        synchronized (queued) {
            List<String> waiting = conversation == null ? null : queued.get(conversation);
            return waiting == null ? List.of() : List.copyOf(waiting);
        }
    }

    private void add(Object conversation, String text) {
        synchronized (queued) {
            queued.computeIfAbsent(conversation, _ -> new ArrayList<>()).add(text);
        }
    }

    /**
     * Sends the oldest queued message of an idle conversation, if there is one; it stays queued when
     * the chat cannot send it.
     */
    private void sendNext(Object conversation) {
        String next;
        synchronized (queued) {
            List<String> waiting = queued.get(conversation);
            next = waiting == null || waiting.isEmpty() ? null : waiting.remove(0);
        }
        if (next != null && !chat.send(conversation, next)) {
            synchronized (queued) {
                queued.computeIfAbsent(conversation, _ -> new ArrayList<>()).add(0, next);
            }
        }
        refresh();
    }

    /** One queued message: its text on one line, and the control that takes it back out. */
    private Node row(Object conversation, int index, String text) {
        // Chips read as their labels, as in the transcript; a message of several lines shows as one.
        Label message = new Label(KonceptTokens.display(text).replaceAll("\\s+", " "));
        message.getStyleClass().add("assistant-pane-queued-text");
        message.setMinWidth(0);
        message.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(message, Priority.ALWAYS);
        Button remove = new Button();
        remove.setGraphic(PaneIcons.line(PaneIcons.CLOSE, 12));
        remove.getStyleClass().add("assistant-pane-row-action");
        remove.setTooltip(new Tooltip("Do not send this message"));
        remove.setFocusTraversable(false);
        remove.setOnAction(e -> {
            synchronized (queued) {
                // Only if it is still there: the assistant may have taken it since the row was drawn.
                List<String> waiting = queued.get(conversation);
                if (waiting != null && index < waiting.size() && waiting.get(index).equals(text)) {
                    waiting.remove(index);
                }
            }
            refresh();
        });
        HBox row = new HBox(6, message, remove);
        row.getStyleClass().add("assistant-pane-queued-row");
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    /** Shows the control as the stop control (a white square on the blue plate), or as Send. */
    private void showStop(boolean stops) {
        if (stops == button.getStyleClass().contains(STOP)) {
            return;
        }
        if (stops) {
            Region square = new Region();
            square.getStyleClass().add("assistant-pane-stop-glyph");
            button.setGraphic(square);
            button.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            button.setTooltip(new Tooltip("Stop generating"));
            button.getStyleClass().add(STOP);
        } else {
            button.setGraphic(null);
            button.setContentDisplay(ContentDisplay.TEXT_ONLY);
            button.getStyleClass().remove(STOP);
        }
    }
}
