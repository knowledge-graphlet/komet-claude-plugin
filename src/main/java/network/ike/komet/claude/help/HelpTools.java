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
import dev.ikm.komet.layout.help.KlResourceHelpProvider;
import javafx.application.Platform;
import network.ike.komet.claude.anthropic.AnthropicTool;
import network.ike.komet.document.help.HelpSearch;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.ServiceConfigurationError;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Komet's help, for the Komet Assistant (KEC 2026-12-13): "make the komet assistant able to open topics and
 * present them to the user". Before this the assistant could not read a word of the help books the Help menu
 * opens, and described Komet from what its prompt said.
 *
 * <p>{@link #promptSection(List)} is the help's contents in the system prompt: each book, and each topic by its
 * identifier, title and a line that says what it covers. A few dozen topics are a few thousand tokens, in the
 * part of the prompt that is cached, so the assistant knows which topic covers a question without a call.
 * {@link #tools(Supplier)} reads a topic ({@code read_help_topic}), searches the books with the help viewer's
 * own search ({@code search_help}), and opens a topic in Komet's help window for the person
 * ({@code show_help}). Each reads whatever books are loaded, so a plugin that adds a book adds it here.
 */
public final class HelpTools {

    private static final Logger LOG = LoggerFactory.getLogger(HelpTools.class);

    /** The most topics a search returns. */
    static final int MOST_HITS = 10;

    /** How long {@code show_help} waits for the help window to open. */
    private static final long SHOW_WAIT_SECONDS = 10;

    private HelpTools() {
    }

    /**
     * The system prompt's section listing the help's contents.
     *
     * @param books the help books, in the order the Help menu lists them
     * @return the section, or empty when no book has a topic
     */
    public static String promptSection(List<KlHelpProvider> books) {
        StringBuilder listed = new StringBuilder();
        for (KlHelpProvider book : books) {
            try {
                List<KlHelpProvider.Entry> contents = book.contents();
                if (contents.isEmpty()) {
                    continue;
                }
                listed.append("\n### ").append(book.title()).append(" (book `").append(book.bookId()).append("`)\n\n");
                for (KlHelpProvider.Entry entry : contents) {
                    listed.append("  ".repeat(Math.max(0, entry.depth() - 1)))
                            .append("- `").append(entry.topicId()).append("` ").append(entry.title());
                    book.summary(entry.topicId())
                            .filter(summary -> !summary.equals(entry.title()))
                            .ifPresent(summary -> listed.append(": ").append(summary));
                    listed.append('\n');
                }
            } catch (RuntimeException | ServiceConfigurationError e) {
                LOG.warn("Could not list the help book {} for the assistant", book.bookId(), e);
            }
        }
        if (listed.isEmpty()) {
            return "";
        }
        return "## Komet's help\n\n"
                + "The help books the person opens from Komet's Help menu. Each topic is listed by its identifier, its "
                + "title and what it covers, under its book; give both identifiers to `read_help_topic` or `show_help`.\n"
                + listed;
    }

    /**
     * The help tools.
     *
     * @param books the help books, read at each call
     * @return {@code read_help_topic}, {@code search_help} and {@code show_help}
     */
    public static List<AnthropicTool> tools(Supplier<List<KlHelpProvider>> books) {
        return List.of(readTool(books), searchTool(books), showTool(books));
    }

    private static AnthropicTool readTool(Supplier<List<KlHelpProvider>> books) {
        return tool("read_help_topic",
                "Read a topic of Komet's help: the books Komet's Help menu opens, which say how to use Komet's cards, "
                        + "menus, windows and stores. The system prompt lists every topic under Komet's help, by its book's "
                        + "identifier and its own. Read the topic that covers what the person asks before you tell them how "
                        + "to do something in Komet, and use its names for menus, buttons and cards. Returns the topic's "
                        + "AsciiDoc. It only reads; nothing is written or shown.",
                topicSchema(), input -> {
                    Located located = locate(books.get(), input);
                    if (located.error() != null) {
                        return located.error();
                    }
                    return "Help: " + located.book().title() + " › " + located.title() + " (book `"
                            + located.book().bookId() + "`, topic `" + located.topicId() + "`).\n"
                            + "Its AsciiDoc follows: `xref:<topic>.adoc[…]` names another topic of the same book, and "
                            + "`image::` a picture the person sees in the help window.\n\n"
                            + located.book().source(located.topicId()).orElse("");
                });
    }

    private static AnthropicTool searchTool(Supplier<List<KlHelpProvider>> books) {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("words", Map.of("type", "string",
                "description", "The words to find, separated by spaces: every one must appear in a topic, in any case."));
        properties.put("book", Map.of("type", "string",
                "description", "Optional: the identifier of the one book to search. Leave it out to search every book."));
        return tool("search_help",
                "Find the topics of Komet's help that use every word you give, best first, each with the text around "
                        + "the first word's first use. Use it when no title in the help's contents names what the person "
                        + "asks about, then read the topic with `read_help_topic`. Searches every book unless you name one. "
                        + "It only reads.",
                schema(properties, List.of("words")), input -> {
                    String words = text(input, "words");
                    if (words.isBlank()) {
                        return "Error: give `words` to find.";
                    }
                    List<KlHelpProvider> all = books.get();
                    List<KlHelpProvider> searched = all;
                    String wanted = text(input, "book");
                    if (!wanted.isBlank()) {
                        Optional<KlHelpProvider> book = book(all, wanted);
                        if (book.isEmpty()) {
                            return noBook(wanted, all);
                        }
                        searched = List.of(book.get());
                    }
                    List<HelpSearch.Hit> hits = HelpSearch.of(searched).find(words);
                    if (hits.isEmpty()) {
                        return "No help topic uses every word of “" + words.strip() + "”. Try fewer words, or other "
                                + "words for the same thing; the help's contents in the system prompt list every topic.";
                    }
                    Map<String, String> titles = searched.stream()
                            .collect(Collectors.toMap(KlHelpProvider::bookId, KlHelpProvider::title, (a, _) -> a));
                    StringBuilder out = new StringBuilder();
                    out.append(hits.size()).append(hits.size() == 1 ? " topic uses" : " topics use")
                            .append(" every word of “").append(words.strip()).append('”')
                            .append(hits.size() > MOST_HITS ? "; the first " + MOST_HITS + ", best first:\n" : ", best first:\n");
                    for (HelpSearch.Hit hit : hits.subList(0, Math.min(MOST_HITS, hits.size()))) {
                        out.append("- ").append(hit.title()).append(" (").append(titles.getOrDefault(hit.bookId(), hit.bookId()))
                                .append(": book `").append(hit.bookId()).append("`, topic `").append(hit.topicId())
                                .append("`): ").append(hit.snippet()).append('\n');
                    }
                    return out.toString();
                });
    }

    private static AnthropicTool showTool(Supplier<List<KlHelpProvider>> books) {
        return tool("show_help",
                "Open a topic of Komet's help in Komet's help window, where the person reads it beside their work: the "
                        + "book's window opens at the topic, or turns to it when it is open. Use it only when the person "
                        + "asks to see the help, or accepts your offer to show it, and still give the steps or the answer "
                        + "they asked for in your reply, since the window does not answer for you. Nothing opens "
                        + "without this call: never say a topic is open unless it returned Opened. Nothing is written.",
                topicSchema(), input -> {
                    Located located = locate(books.get(), input);
                    if (located.error() != null) {
                        return located.error();
                    }
                    Optional<KlHelp.Presenter> presenter = KlHelp.presenter();
                    if (presenter.isEmpty()) {
                        return "Komet cannot open a help window here. Tell the person the topic's title, “"
                                + located.title() + "”, and that Help › " + located.book().title()
                                + " in the menu bar opens its book.";
                    }
                    try {
                        present(presenter.get(), located.book(), located.topicId());
                    } catch (ExecutionException | TimeoutException | RuntimeException e) {
                        Throwable cause = e instanceof ExecutionException && e.getCause() != null ? e.getCause() : e;
                        LOG.warn("Could not open the help topic {}/{}", located.book().bookId(), located.topicId(), cause);
                        return "Error: Komet could not open the help window: "
                                + (cause.getMessage() == null ? cause.toString() : cause.getMessage());
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return "Error: stopped before the help window opened.";
                    }
                    return "Opened “" + located.title() + "” in the help window of " + located.book().title()
                            + ", in front of Komet's other windows. Your reply still answers what the person asked, in "
                            + "your own words with the steps they need, and then names the topic you opened; the window's "
                            + "back button returns to what it showed before.";
                });
    }

    /** Shows a topic on the JavaFX thread, and waits for it to be shown. */
    private static void present(KlHelp.Presenter presenter, KlHelpProvider book, String topicId)
            throws ExecutionException, TimeoutException, InterruptedException {
        if (Platform.isFxApplicationThread()) {
            presenter.present(book, topicId);
            return;
        }
        CompletableFuture<Void> shown = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                presenter.present(book, topicId);
                shown.complete(null);
            } catch (RuntimeException e) {
                shown.completeExceptionally(e);
            }
        });
        shown.get(SHOW_WAIT_SECONDS, TimeUnit.SECONDS);
    }

    /**
     * A topic a call names, or why it names none.
     *
     * @param book    the topic's book; null with an error
     * @param topicId the topic's identifier; null with an error
     * @param title   the topic's title; null with an error
     * @param error   what to tell the assistant instead; null when the topic was found
     */
    private record Located(KlHelpProvider book, String topicId, String title, String error) {
        static Located error(String error) {
            return new Located(null, null, null, error);
        }
    }

    private static Located locate(List<KlHelpProvider> books, Map<String, Object> input) {
        String wantedBook = text(input, "book");
        String wantedTopic = topicId(text(input, "topic"));
        if (wantedBook.isBlank() || wantedTopic.isBlank()) {
            return Located.error("Error: give `book` and `topic`, as the help's contents in the system prompt list them.");
        }
        Optional<KlHelpProvider> found = book(books, wantedBook);
        if (found.isEmpty()) {
            return Located.error(noBook(wantedBook, books));
        }
        KlHelpProvider book = found.get();
        Optional<String> source = book.source(wantedTopic);
        if (source.isEmpty()) {
            List<String> topics = book.contents().stream()
                    .map(entry -> "`" + entry.topicId() + "` (" + entry.title() + ")").toList();
            return Located.error("The book " + book.title() + " (`" + book.bookId() + "`) has no topic `" + wantedTopic
                    + "`. Its topics: " + (topics.isEmpty() ? "none" : String.join(", ", topics)) + ".");
        }
        String title = book.contents().stream()
                .filter(entry -> entry.topicId().equals(wantedTopic))
                .map(KlHelpProvider.Entry::title)
                .findFirst()
                .or(() -> KlResourceHelpProvider.documentTitle(source.get()))
                .orElse(wantedTopic);
        return new Located(book, wantedTopic, title, null);
    }

    /** A book by its identifier, or failing that by its identifier or title in any case. */
    private static Optional<KlHelpProvider> book(List<KlHelpProvider> books, String wanted) {
        String id = wanted.strip();
        for (KlHelpProvider book : books) {
            if (book.bookId().equals(id)) {
                return Optional.of(book);
            }
        }
        String lower = id.toLowerCase(Locale.ROOT);
        for (KlHelpProvider book : books) {
            if (book.bookId().toLowerCase(Locale.ROOT).equals(lower) || book.title().toLowerCase(Locale.ROOT).equals(lower)) {
                return Optional.of(book);
            }
        }
        return Optional.empty();
    }

    /** A topic's identifier as a cross reference may give it: without {@code xref:}, {@code .adoc} or a fragment. */
    static String topicId(String given) {
        String id = given.strip();
        if (id.startsWith("xref:")) {
            id = id.substring("xref:".length());
        }
        int bracket = id.indexOf('[');
        if (bracket >= 0) {
            id = id.substring(0, bracket);
        }
        int fragment = id.indexOf('#');
        if (fragment >= 0) {
            id = id.substring(0, fragment);
        }
        return id.endsWith(".adoc") ? id.substring(0, id.length() - ".adoc".length()) : id;
    }

    private static String noBook(String wanted, List<KlHelpProvider> books) {
        List<String> named = new ArrayList<>();
        for (KlHelpProvider book : books) {
            named.add("`" + book.bookId() + "` (" + book.title() + ")");
        }
        return "Komet has no help book `" + wanted.strip() + "`. Its books: "
                + (named.isEmpty() ? "none" : String.join(", ", named)) + ".";
    }

    private static Map<String, Object> topicSchema() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("book", Map.of("type", "string",
                "description", "The book's identifier, as the help's contents in the system prompt give it, such as "
                        + "`komet-stamped-document-plugin`."));
        properties.put("topic", Map.of("type", "string",
                "description", "The topic's identifier within the book, such as `opening-a-document`."));
        return schema(properties, List.of("book", "topic"));
    }

    private static Map<String, Object> schema(Map<String, Object> properties, List<String> required) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", required);
        return schema;
    }

    private static String text(Map<String, Object> input, String key) {
        Object value = input == null ? null : input.get(key);
        return value == null ? "" : value.toString();
    }

    /** What a tool does with its input. */
    @FunctionalInterface
    private interface Execution {
        String execute(Map<String, Object> input);
    }

    private static AnthropicTool tool(String name, String description, Map<String, Object> schema, Execution execution) {
        return new AnthropicTool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return description;
            }

            @Override
            public Map<String, Object> inputSchema() {
                return schema;
            }

            @Override
            public String execute(Map<String, Object> input) {
                try {
                    return execution.execute(input);
                } catch (RuntimeException | ServiceConfigurationError e) {
                    LOG.warn("The help tool {} failed", name, e);
                    return "Error: " + (e.getMessage() == null ? e.toString() : e.getMessage());
                }
            }
        };
    }
}
