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
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/** The sidebar's Send control: stop during a reply, Send again once something is written, and the queue. */
class AssistantPaneSendHelperTest {

    /** A chat as the card is one: conversations that answer, a compose surface, and what was sent. */
    private static final class Chat implements AssistantPaneSendHelper.Chat {
        final Button button = new Button("Send");
        final AssistantPaneSendHelper send = new AssistantPaneSendHelper(button, this);
        Object onScreen = "first";
        final Set<Object> answering = new HashSet<>();
        String draft = "";
        boolean hasKey = true;
        int stops;
        final List<String> sent = new ArrayList<>();

        @Override
        public Object conversation() {
            return onScreen;
        }

        @Override
        public boolean busy(Object conversation) {
            return answering.contains(conversation);
        }

        @Override
        public String draft() {
            return draft;
        }

        @Override
        public void clearDraft() {
            write("");
        }

        @Override
        public boolean send(Object conversation, String text) {
            if (!hasKey || answering.contains(conversation)) {
                return false;
            }
            sent.add(conversation + ": " + text);
            answering.add(conversation);
            send.refresh();   // as the card shows the conversation answering
            return true;
        }

        @Override
        public void stop() {
            stops++;
        }

        /** The person writes in the compose surface. */
        void write(String text) {
            draft = text;
            send.refresh();
        }

        /** The reply on its way in a conversation ends. */
        void reply(Object conversation, boolean landed) {
            answering.remove(conversation);
            send.settled(conversation, landed);
        }

        boolean showsStop() {
            return button.getStyleClass().contains("assistant-pane-stop");
        }

        List<String> queuedShown() {
            Node strip = send.queuedView();
            if (!strip.isVisible()) {
                return List.of();
            }
            return strip.lookupAll(".assistant-pane-queued-text").stream()
                    .map(node -> ((Label) node).getText()).toList();
        }

        void removeQueued(int index) {
            List<Node> rows = new ArrayList<>(send.queuedView().lookupAll(".assistant-pane-queued-row"));
            ((Button) ((Parent) rows.get(index)).lookup(".assistant-pane-row-action")).fire();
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

    @Test
    void idleItSendsWhatIsWritten() throws Exception {
        onFx(() -> {
            Chat chat = new Chat();
            chat.write("What is asthma?");
            assertFalse(chat.showsStop());
            chat.button.fire();
            assertEquals(List.of("first: What is asthma?"), chat.sent);
            assertEquals("", chat.draft, "the compose surface is emptied");
            assertTrue(chat.showsStop(), "the reply can be stopped");
            assertEquals("Stop generating", chat.button.getTooltip().getText());
        });
    }

    @Test
    void duringAReplyItStopsUntilSomethingIsWritten() throws Exception {
        onFx(() -> {
            Chat chat = new Chat();
            chat.write("What is asthma?");
            chat.button.fire();
            chat.write("And");
            assertFalse(chat.showsStop(), "something is written: the control is Send again");
            assertEquals("Send to the assistant at its next step", chat.button.getTooltip().getText());
            chat.write("");
            assertTrue(chat.showsStop(), "nothing is written: it stops the reply");
            chat.button.fire();
            assertEquals(1, chat.stops);
            assertEquals(1, chat.sent.size(), "stopping sends nothing");
        });
    }

    @Test
    void aMessageWrittenDuringAReplyIsQueuedAndSentWhenTheReplyLands() throws Exception {
        onFx(() -> {
            Chat chat = new Chat();
            chat.write("What is asthma?");
            chat.button.fire();
            chat.write("And its   children?\nBriefly.");
            chat.button.fire();
            assertEquals(0, chat.stops, "Send does not stop the reply");
            assertEquals(1, chat.sent.size(), "nothing more is sent while the reply is on its way");
            assertEquals("", chat.draft);
            assertEquals(List.of("And its children? Briefly."), chat.queuedShown(), "shown on one line");
            assertTrue(chat.showsStop(), "with the compose surface empty again, the control stops");

            chat.reply("first", true);
            assertEquals(List.of("first: What is asthma?", "first: And its   children?\nBriefly."), chat.sent,
                    "sent as it was written");
            assertEquals(List.of(), chat.queuedShown());
        });
    }

    @Test
    void whatTheReplyOnItsWayTakesIsNotSentAgain() throws Exception {
        Chat chat = new Chat();
        AtomicReference<List<String>> taken = new AtomicReference<>();
        onFx(() -> {
            chat.write("Make up a concept");
            chat.button.fire();
            chat.write("name it xpto");
            chat.button.fire();
            chat.write("under Finding");
            chat.button.fire();
            assertEquals(List.of("name it xpto", "under Finding"), chat.queuedShown());
        });
        // As the thread the reply is asked on does, between two of the assistant's tool calls.
        Thread asking = new Thread(() -> taken.set(chat.send.take("first")));
        asking.start();
        asking.join();
        assertEquals(List.of("name it xpto", "under Finding"), taken.get(), "oldest first");
        onFx(() -> {
            assertEquals(List.of(), chat.queuedShown(), "the strip follows");
            assertEquals(List.of(), chat.send.take("first"), "taken once");
            chat.reply("first", true);
            assertEquals(List.of("first: Make up a concept"), chat.sent, "the reply answered them: nothing more is sent");
            assertFalse(chat.showsStop());
        });
    }

    @Test
    void aMessageTakenSinceItsRowWasDrawnIsNotRemovedTwice() throws Exception {
        onFx(() -> {
            Chat chat = new Chat();
            chat.write("one");
            chat.button.fire();
            chat.write("two");
            chat.button.fire();
            chat.write("three");
            chat.button.fire();
            Button removeTwo = (Button) ((Parent) new ArrayList<>(
                    chat.send.queuedView().lookupAll(".assistant-pane-queued-row")).get(0))
                    .lookup(".assistant-pane-row-action");
            assertEquals(List.of("two", "three"), chat.send.take("first"));
            chat.write("four");
            chat.button.fire();
            removeTwo.fire();   // its row is gone from the queue; "four" now sits where it was
            chat.send.refresh();
            assertEquals(List.of("four"), chat.queuedShown());
        });
    }

    @Test
    void enterQueuesButNeverStops() throws Exception {
        onFx(() -> {
            Chat chat = new Chat();
            chat.write("What is asthma?");
            chat.send.submit();
            assertEquals(1, chat.sent.size());
            chat.send.submit();
            assertEquals(0, chat.stops, "Enter on an empty compose surface does nothing");
            chat.write("And its children?");
            chat.send.submit();
            assertEquals(List.of("And its children?"), chat.queuedShown());
        });
    }

    @Test
    void queuedMessagesGoOneAtATimeInTheOrderWritten() throws Exception {
        onFx(() -> {
            Chat chat = new Chat();
            chat.write("one");
            chat.button.fire();
            chat.write("two");
            chat.button.fire();
            chat.write("three");
            chat.button.fire();
            assertEquals(List.of("two", "three"), chat.queuedShown());
            chat.reply("first", true);
            assertEquals(List.of("first: one", "first: two"), chat.sent);
            assertEquals(List.of("three"), chat.queuedShown());
            chat.reply("first", true);
            assertEquals(List.of("first: one", "first: two", "first: three"), chat.sent);
            chat.reply("first", true);
            assertEquals(3, chat.sent.size());
            assertFalse(chat.showsStop());
        });
    }

    @Test
    void aStoppedOrFailedReplySendsNothingAndSendThenSendsTheQueueFirst() throws Exception {
        onFx(() -> {
            Chat chat = new Chat();
            chat.write("one");
            chat.button.fire();
            chat.write("two");
            chat.button.fire();
            chat.reply("first", false);
            assertEquals(List.of("first: one"), chat.sent, "what is queued waits");
            assertEquals(List.of("two"), chat.queuedShown());
            assertFalse(chat.showsStop());

            chat.write("three");
            chat.button.fire();
            assertEquals(List.of("first: one", "first: two"), chat.sent, "the queued message goes first");
            assertEquals(List.of("three"), chat.queuedShown());
            assertEquals("", chat.draft);
        });
    }

    @Test
    void aQueuedMessageCanBeTakenBackOut() throws Exception {
        onFx(() -> {
            Chat chat = new Chat();
            chat.write("one");
            chat.button.fire();
            chat.write("two");
            chat.button.fire();
            chat.write("three");
            chat.button.fire();
            chat.removeQueued(0);
            assertEquals(List.of("three"), chat.queuedShown());
            chat.reply("first", true);
            assertEquals(List.of("first: one", "first: three"), chat.sent);
        });
    }

    @Test
    void theQueueIsEachConversationsOwn() throws Exception {
        onFx(() -> {
            Chat chat = new Chat();
            chat.write("one");
            chat.button.fire();
            chat.write("two");
            chat.button.fire();

            chat.onScreen = "second";
            chat.send.refresh();
            assertEquals(List.of(), chat.queuedShown(), "another conversation shows no queue");
            assertFalse(chat.showsStop(), "and is not answering");

            chat.reply("first", true);
            assertEquals(List.of("first: one", "first: two"), chat.sent, "sent in its own conversation, off screen");
            chat.onScreen = "first";
            chat.send.refresh();
            assertTrue(chat.showsStop());
        });
    }

    @Test
    void aMessageTheChatCannotSendStaysQueued() throws Exception {
        onFx(() -> {
            Chat chat = new Chat();
            chat.write("one");
            chat.button.fire();
            chat.write("two");
            chat.button.fire();
            chat.hasKey = false;
            chat.reply("first", true);
            assertEquals(List.of("first: one"), chat.sent);
            assertEquals(List.of("two"), chat.queuedShown());
        });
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
