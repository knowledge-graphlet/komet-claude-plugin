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
import network.ike.komet.document.help.DocumentHelp;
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
 * The assistant's help tools over the two books Komet's own plugins provide, read from their jars' resources as
 * Komet reads them.
 */
class HelpToolsTest {

    private final List<KlHelpProvider> books = List.of(new DocumentHelp(), new PluginHelp());
    private final List<AnthropicTool> tools = HelpTools.tools(() -> books);

    @AfterEach
    void forgetWhereHelpIsShown() {
        KlHelp.presenter(null);
    }

    @Test
    void thePromptListsEveryBookAndTopicWithWhatItCovers() {
        String section = HelpTools.promptSection(books);
        assertTrue(section.startsWith("## Komet's help\n"), section);
        assertTrue(section.contains("### IKE documents (book `komet-stamped-document-plugin`)"), section);
        assertTrue(section.contains("### IKE plugin for Komet (book `komet-claude-plugin`)"), section);
        assertTrue(section.contains("- `stamped-document` The IKE Document card: The IKE Document card shows an AsciiDoc "
                + "document that is kept in git, as the knowledge base holds it."), section);
        assertTrue(section.contains("\n  - `opening-a-document` Opening an AsciiDoc document: "), "a nested topic is indented: " + section);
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
        String read = run("read_help_topic", Map.of("book", "komet-stamped-document-plugin", "topic", "stores"));
        assertTrue(read.startsWith("Help: IKE documents › Persistent and memory-only stores (book "
                + "`komet-stamped-document-plugin`, topic `stores`)."), read);
        assertTrue(read.contains("= Persistent and memory-only stores\n"), read);
        assertEquals(read, run("read_help_topic", Map.of("book", "IKE documents", "topic", "xref:stores.adoc[Stores]")),
                "a book by its title and a topic as a cross reference names it are read the same");
    }

    @Test
    void aBookOrTopicThatIsNotThereIsAnsweredWithWhatIs() {
        String noBook = run("read_help_topic", Map.of("book", "no-such-book", "topic", "stores"));
        assertTrue(noBook.startsWith("Komet has no help book `no-such-book`."), noBook);
        assertTrue(noBook.contains("`komet-claude-plugin` (IKE plugin for Komet)"), noBook);
        String noTopic = run("read_help_topic", Map.of("book", "komet-claude-plugin", "topic", "no-such-topic"));
        assertTrue(noTopic.contains("has no topic `no-such-topic`"), noTopic);
        assertTrue(noTopic.contains("`komet-assistant` (The Komet Assistant card)"), noTopic);
        assertTrue(run("show_help", Map.of("book", "komet-claude-plugin")).startsWith("Error: give `book` and `topic`"));
    }

    @Test
    void aSearchFindsTopicsInEveryBookOrInOne() {
        String found = run("search_help", Map.of("words", "trash"));
        assertTrue(found.contains("topic `trash`"), found);
        assertTrue(found.contains("book `komet-claude-plugin`"), found);
        assertFalse(found.contains("xref:"), "snippets are text: " + found);
        String inDocuments = run("search_help", Map.of("words", "memory-only", "book", "komet-stamped-document-plugin"));
        assertTrue(inDocuments.contains("- Persistent and memory-only stores (IKE documents: book "
                + "`komet-stamped-document-plugin`, topic `stores`): "), inDocuments);
        assertFalse(inDocuments.contains("book `komet-claude-plugin`"), inDocuments);
        assertTrue(run("search_help", Map.of("words", "zyzzyva")).startsWith("No help topic uses every word of “zyzzyva”."));
    }

    @Test
    void whereKometShowsNoHelpTheAssistantSaysWhereToFindIt() {
        String shown = run("show_help", Map.of("book", "komet-stamped-document-plugin", "topic", "stores"));
        assertEquals("Komet cannot open a help window here. Tell the person the topic's title, “Persistent and "
                + "memory-only stores”, and that Help › IKE documents in the menu bar opens its book.", shown);
    }

    @Test
    void aTopicIsShownWhereKometShowsHelpOnItsOwnThread() throws InterruptedException {
        startJavaFx();
        List<String> shown = Collections.synchronizedList(new ArrayList<>());
        KlHelp.presenter((book, topicId) -> {
            assertTrue(Platform.isFxApplicationThread(), "help is shown on the JavaFX thread");
            shown.add(book.bookId() + "/" + topicId);
        });
        String result = run("show_help", Map.of("book", "komet-claude-plugin", "topic", "rules.adoc"));
        assertEquals(List.of("komet-claude-plugin/rules"), shown);
        assertTrue(result.startsWith("Opened “The Rules card” in the help window of IKE plugin for Komet"), result);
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
