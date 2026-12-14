/*
 * Copyright © 2015 Integrated Knowledge Management (support@ikm.dev)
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
package network.ike.komet.claude.help;

import dev.ikm.komet.layout.help.KlHelp;
import dev.ikm.komet.layout.help.KlHelpProvider;
import javafx.application.Platform;
import network.ike.komet.claude.HeadlessFx;
import network.ike.komet.claude.anthropic.AnthropicTool;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The assistant's help tools over two books of the IKE user guide, Using Komet and Using the IKE Dashboard, read
 * from the released books as Komet reads Using Komet.
 */
class HelpToolsTest {

    private final List<KlHelpProvider> books = List.of(GuideBook.USING_KOMET, GuideBook.DASHBOARD);
    private final List<AnthropicTool> tools = HelpTools.tools(() -> books);

    @AfterEach
    void forgetWhereHelpIsShown() {
        KlHelp.presenter(null);
    }

    @Test
    void thePromptListsEveryBookAndTopicWithWhatItCovers() {
        String section = HelpTools.promptSection(books);
        assertTrue(section.startsWith("## Komet's help\n"), section);
        assertTrue(section.contains("### Using Komet (book `using-komet`)"), section);
        assertTrue(section.contains("### Using the IKE Dashboard (book `ike-dashboard`)"), section);
        assertTrue(section.contains("- `komet-stamped-document` The IKE Document card: Read an AsciiDoc document kept in "
                + "git with the STAMP of every line, and choose how the IKE Document card shows it."), section);
        assertTrue(section.contains("\n  - `komet-opening-a-document` Opening an AsciiDoc document: "),
                "a nested topic is indented: " + section);
        for (KlHelpProvider book : books) {
            for (KlHelpProvider.Entry entry : book.contents()) {
                assertTrue(section.contains("`" + entry.topicId() + "` " + entry.title()), entry.topicId() + " is listed");
            }
        }
        assertEquals(section, HelpTools.promptSection(books), "the same books make the same section, so the prompt's cache holds");
        assertEquals("", HelpTools.promptSection(List.of()));
    }

    @Test
    void aTopicIsReadAsItsAsciiDoc() {
        String read = run("read_help_topic", Map.of("book", "using-komet", "topic", "komet-stores"));
        assertTrue(read.startsWith("Help: Using Komet › Persistent and memory-only stores (book `using-komet`, "
                + "topic `komet-stores`)."), read);
        assertTrue(read.contains("= Persistent and memory-only stores\n"), read);
        assertEquals(read, run("read_help_topic", Map.of("book", "Using Komet", "topic", "xref:komet-stores.adoc[Stores]")),
                "a book by its title and a topic as a cross reference names it are read the same");
    }

    @Test
    void aBookOrTopicThatIsNotThereIsAnsweredWithWhatIs() {
        String noBook = run("read_help_topic", Map.of("book", "no-such-book", "topic", "komet-stores"));
        assertTrue(noBook.startsWith("Komet has no help book `no-such-book`."), noBook);
        assertTrue(noBook.contains("`using-komet` (Using Komet)"), noBook);
        String noTopic = run("read_help_topic", Map.of("book", "using-komet", "topic", "no-such-topic"));
        assertTrue(noTopic.contains("has no topic `no-such-topic`"), noTopic);
        assertTrue(noTopic.contains("`komet-assistant` (The Komet Assistant card)"), noTopic);
        assertTrue(run("show_help", Map.of("book", "using-komet")).startsWith("Error: give `book` and `topic`"));
    }

    @Test
    void aSearchFindsTopicsInEveryBookOrInOne() {
        String found = run("search_help", Map.of("words", "Komet"));
        assertTrue(found.contains("book `using-komet`"), found);
        assertTrue(found.contains("book `ike-dashboard`"), found);
        assertFalse(found.contains("xref:"), "snippets are text: " + found);
        String inKomet = run("search_help", Map.of("words", "memory-only", "book", "using-komet"));
        assertTrue(inKomet.contains("- Persistent and memory-only stores (Using Komet: book `using-komet`, "
                + "topic `komet-stores`): "), inKomet);
        assertFalse(inKomet.contains("book `ike-dashboard`"), inKomet);
        assertTrue(run("search_help", Map.of("words", "zyzzyva")).startsWith("No help topic uses every word of “zyzzyva”."));
    }

    @Test
    void whereKometShowsNoHelpTheAssistantSaysWhereToFindIt() {
        String shown = run("show_help", Map.of("book", "using-komet", "topic", "komet-stores"));
        assertEquals("Komet cannot open a help window here. Tell the person the topic's title, “Persistent and "
                + "memory-only stores”, and that Help › Using Komet in the menu bar opens its book.", shown);
    }

    @Test
    void aTopicIsShownWhereKometShowsHelpOnItsOwnThread() throws InterruptedException {
        startJavaFx();
        List<String> shown = Collections.synchronizedList(new ArrayList<>());
        KlHelp.presenter((book, topicId) -> {
            assertTrue(Platform.isFxApplicationThread(), "help is shown on the JavaFX thread");
            shown.add(book.bookId() + "/" + topicId);
        });
        String result = run("show_help", Map.of("book", "using-komet", "topic", "komet-rules.adoc"));
        assertEquals(List.of("using-komet/komet-rules"), shown);
        assertTrue(result.startsWith("Opened “The Rules card” in the help window of Using Komet"), result);
    }

    @Test
    void everyCardOfThisPluginOpensATopicUsingKometHas() {
        for (var topic : List.of(HelpTopics.KOMET_ASSISTANT, HelpTopics.INSTRUCTION_EDITOR,
                HelpTopics.KNOWLEDGE_BASE_COMPOSITION, HelpTopics.RULES)) {
            assertEquals(GuideBook.USING_KOMET.bookId(), topic.bookId(), topic.toString());
            assertTrue(GuideBook.USING_KOMET.source(topic.topicId()).isPresent(), topic.topicId() + " is in Using Komet");
        }
    }

    @Test
    void topicIdentifiersAreReadAsCrossReferencesGiveThem() {
        assertEquals("stores", HelpTools.topicId(" xref:stores.adoc#persistent[Stores] "));
        assertEquals("stores", HelpTools.topicId("stores.adoc"));
        assertEquals("stores", HelpTools.topicId("stores"));
    }

    private String run(String name, Map<String, Object> input) {
        return tools.stream().filter(tool -> tool.name().equals(name)).findFirst().orElseThrow().execute(input);
    }

    private static void startJavaFx() throws InterruptedException {
        HeadlessFx.select();
        CountDownLatch started = new CountDownLatch(1);
        try {
            Platform.startup(started::countDown);
        } catch (IllegalStateException alreadyRunning) {
            started.countDown();
        }
        assertTrue(started.await(10, TimeUnit.SECONDS), "the JavaFX toolkit did not start");
        Platform.setImplicitExit(false);
    }
}
