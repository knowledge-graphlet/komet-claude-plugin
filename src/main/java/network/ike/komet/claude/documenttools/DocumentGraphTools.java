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
package network.ike.komet.claude.documenttools;

import network.ike.komet.document.AddDocumentBlock;
import network.ike.komet.document.CommitAuthors;
import network.ike.komet.document.CommitSummaries;
import network.ike.komet.document.DeleteDocumentBlock;
import network.ike.komet.document.DocumentAssembly;
import network.ike.komet.document.DocumentCommit;
import network.ike.komet.document.BlockKnowledge;
import network.ike.komet.document.DocumentEditor;
import network.ike.komet.document.DocumentLibrary;
import network.ike.komet.document.DocumentNarratives;
import network.ike.komet.document.DocumentOutline;
import network.ike.komet.document.EditDocumentBlock;
import network.ike.komet.document.EditDocumentSentence;
import network.ike.komet.document.GitDocumentMaterializer;
import network.ike.komet.document.StampNames;
import network.ike.komet.document.StampedDocumentCard;
import network.ike.komet.document.StructuredBlockKind;
import network.ike.komet.document.StructuredBlocks;

import dev.ikm.komet.actions.KometActionResult;
import design.knowledge.stamp.adoc.dialect.Block;
import dev.ikm.komet.actions.KometActions;
import dev.ikm.komet.terms.KometConcept;
import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.edit.EditCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.StampEntity;
import network.ike.komet.claude.anthropic.AnthropicTool;
import network.ike.komet.claude.anf.AnfValue;
import network.ike.komet.claude.tools.GraphTools;
import network.ike.komet.document.ComponentText;
import network.ike.komet.document.GitDocumentMaterializer.StoredDocument;
import network.ike.komet.claude.documenttools.DocumentFindings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The assistant's tools over the document graph (KEC 2026-10-20: the assistant reads the
 * STAMPed document in memory and proposes edits to it): a document materialized from git lives
 * in the store as semantics — its anchor, manifest, block tree, lines with the STAMPs that
 * introduced them, annotations and references — and these tools read that graph directly, with
 * no working tree and no git. {@code read_document} gives the outline and lines, a page at a
 * time; {@code read_block} one block with every line's full provenance; {@code find_in_document}
 * searches the lines; {@code propose_block_edit} replaces a block's text as the assistant's own
 * uncommitted edit, through the starter set's {@code Edit document block} action, under the
 * Komet assistant's author, so the card shows it pending and the person commits or discards it.
 *
 * <p>Blocks are named by path ({@code §3.2}) or by a line they hold ({@code L45}); a document by
 * the name the card's chooser shows, by its title, or by its recorded path. Without a name the
 * tools read the conversation's paired document, else the one document open in the journal.
 *
 * <p>The assistant reads any stored document, and proposes an edit only to one open on a card in
 * its {@link Journal} (KEC 2026-12-22): a name is looked for among the open documents before the
 * stored ones, so of two documents with one name the open one is meant, and an edit of a document
 * that is not open is refused with the list of those that are.
 */
public final class DocumentGraphTools {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneId.systemDefault());
    /** The outline's page size: blocks, and characters, so a page of the compendium stays a few thousand tokens. */
    static final int PAGE_BLOCKS = 80;
    static final int PAGE_CHARS = 24_000;

    private DocumentGraphTools() { }

    /**
     * @param card locates the Stamped Document card the tools default to
     * @param view the view names are read in; may answer {@code null} (the default view is used)
     * @return the four tools
     */
    public static List<AnthropicTool> tools(StampTools.CardLocator card, Supplier<ViewCalculator> view) {
        return tools(card, view, Pairing.NONE);
    }

    /**
     * @param card    locates the Stamped Document card the tools default to
     * @param view    the view names are read in; may answer {@code null} (the default view is used)
     * @param pairing the conversation's document, which the tools default to before the card's
     * @return the tools
     */
    public static List<AnthropicTool> tools(StampTools.CardLocator card, Supplier<ViewCalculator> view, Pairing pairing) {
        return tools(card, view, pairing, Journal.NONE);
    }

    /**
     * @param card    locates the Stamped Document card the tools default to
     * @param view    the view names are read in; may answer {@code null} (the default view is used)
     * @param pairing the conversation's document, which the tools default to before the card's
     * @param journal the documents open where the assistant works, the only ones it proposes edits to
     * @return the tools
     */
    public static List<AnthropicTool> tools(StampTools.CardLocator card, Supplier<ViewCalculator> view, Pairing pairing, Journal journal) {
        return List.of(readDocument(card, view, pairing, journal), readBlock(card, view, pairing, journal),
                findInDocument(card, view, pairing, journal), proposeBlockEdit(card, view, pairing, journal),
                proposeBlockEdits(card, view, pairing, journal), proposeSentenceEdit(card, view, pairing, journal),
                proposeBlockInsert(card, view, pairing, journal), proposeBlockDelete(card, view, pairing, journal),
                createDocument(card, pairing), openDocument(card, pairing, journal));
    }

    /** The document a conversation is paired with, which it holds by its anchor's public id, never by a nid. */
    public interface Pairing {

        /** No conversation: the tools default to the card's document. */
        Pairing NONE = new Pairing() {
            @Override
            public Optional<PublicId> document() {
                return Optional.empty();
            }

            @Override
            public void pair(PublicId anchor) {
                throw new IllegalStateException("no conversation to pair a document with");
            }
        };

        /** @return the anchor of the document the current request's conversation is paired with */
        Optional<PublicId> document();

        /**
         * Pairs the current request's conversation with a document and opens it beside the assistant.
         *
         * @param anchor the document's anchor
         */
        void pair(PublicId anchor);
    }

    /**
     * The documents open where the assistant works: each on a card a person can see in the
     * assistant's journal, or filling a journal of its own. The assistant proposes an edit only to
     * one of them (KEC 2026-12-22: "The ike editor should default to only editing documents that are
     * open in the journal, and the changes should be commit/cancel capable"): the card is where the
     * person sees the edit, and where its Save and Discard… are. Reading is not limited.
     */
    public interface Journal {

        /** No journal: nothing is on screen to limit the tools to, as when the tools are tested alone. */
        Journal NONE = new Journal() {
            @Override
            public boolean limits() {
                return false;
            }

            @Override
            public List<StampedDocumentCard> cards() {
                return List.of();
            }

            @Override
            public void show(PublicId anchor) {
                throw new IllegalStateException("the assistant is not in a journal, so there is no place to open a card");
            }
        };

        /** @return whether an edit is proposed only to a document open here */
        boolean limits();

        /** @return the cards on screen here that show a document, the most recently opened last */
        List<StampedDocumentCard> cards();

        /**
         * Opens a stored document on a card here, or brings the card that shows it to the front.
         * It may return before the card shows the document.
         *
         * @param anchor the document's anchor
         */
        void show(PublicId anchor);

        /**
         * The journal of a topic: the cards on screen whose journal has that topic, and those that
         * fill a journal of their own, which a person sees as well as any card.
         *
         * @param topic the assistant's journal topic; may answer {@code null} before it is in a journal
         * @param show  opens a document on a card of that journal
         * @return the journal
         */
        static Journal of(Supplier<UUID> topic, Consumer<PublicId> show) {
            return new Journal() {
                @Override
                public boolean limits() {
                    return true;
                }

                @Override
                public List<StampedDocumentCard> cards() {
                    UUID here = topic.get();
                    List<StampedDocumentCard> found = new ArrayList<>();
                    for (StampedDocumentCard card : StampedDocumentCard.onScreenCards()) {
                        if (card.fillsJournal() || (here != null && here.equals(card.getJournalTopic()))) {
                            found.add(card);
                        }
                    }
                    return found;
                }

                @Override
                public void show(PublicId anchor) {
                    show.accept(anchor);
                }
            };
        }
    }

    // ── the document addressed ────────────────────────────────────────────────

    /**
     * A document the tools read: its anchor, the name it goes by, the stored document with its
     * pending edit, the card when a card shows it (in a journal that limits edits, a card of that
     * journal), and a note for whoever reads it, empty as a rule.
     */
    record Opened(PublicId anchor, String name, StoredDocument document, StampedDocumentCard card, String note) {

        Opened(PublicId anchor, String name, StoredDocument document, StampedDocumentCard card) {
            this(anchor, name, document, card, "");
        }
    }

    /**
     * The document a call names, where a journal limits edits: a name is looked for among the
     * documents open in the journal before the stored ones; with no name it is the conversation's
     * paired document, else the one document open in the journal.
     */
    static Opened open(StampedDocumentCard card, Map<String, Object> input, Pairing pairing, Journal journal) {
        if (!journal.limits()) {
            return open(card, input, pairing);
        }
        String name = str(input, "document");
        if (name != null && !name.isBlank()) {
            Optional<StampedDocumentCard> shows = openNamed(name.strip(), journal);
            if (shows.isPresent()) {
                return shownOn(shows.get());
            }
            Opened stored;
            try {
                stored = open(null, name);
            } catch (IllegalArgumentException noSuchName) {
                // the documents a person most likely means are the ones in front of them: name those as well
                String open = openHere(journal);
                throw new IllegalArgumentException(noSuchName.getMessage() + ". "
                        + (open.startsWith("No ") ? open : "Open in this journal:\n" + open.stripTrailing()), noSuchName);
            }
            StampedDocumentCard here = cardShowing(stored.anchor(), journal);
            List<PublicId> sameName = GitDocumentMaterializer.storedDocumentsByName().getOrDefault(stored.name(), List.of());
            String note = here == null && sameName.size() > 1
                    ? "Note: this knowledge base contains " + sameName.size() + " documents named " + stored.name()
                            + ", none of them open in this journal; this is one of them.\n" : "";
            return new Opened(stored.anchor(), stored.name(), stored.document(), here, note);
        }
        Optional<PublicId> held = pairing.document();
        if (held.isPresent()) {
            PublicId anchor = held.get();
            return new Opened(anchor, GitDocumentMaterializer.recordedPath(anchor).orElse(""), load(anchor), cardShowing(anchor, journal));
        }
        List<StampedDocumentCard> open = documents(journal);
        if (open.isEmpty()) {
            throw new IllegalArgumentException("no IKE Document card in this journal shows a document; pass document to read one "
                    + "by name: the knowledge base contains " + examples());
        }
        if (open.size() > 1) {
            throw new IllegalArgumentException(open.size() + " documents are open in this journal; pass document, one of: " + names(open));
        }
        return shownOn(open.getFirst());
    }

    /** The journal's open documents, one card each: of two cards on one document, the later. */
    private static List<StampedDocumentCard> documents(Journal journal) {
        List<StampedDocumentCard> one = new ArrayList<>();
        for (StampedDocumentCard card : journal.cards()) {
            Optional<StoredDocument> shown = card.shown();
            if (shown.isEmpty()) {
                continue;
            }
            one.removeIf(earlier -> earlier.shown().map(d -> PublicId.equals(d.anchor(), shown.get().anchor())).orElse(true));
            one.add(card);
        }
        return one;
    }

    /** The journal's card that shows a document, the latest of several, or {@code null}. */
    private static StampedDocumentCard cardShowing(PublicId anchor, Journal journal) {
        StampedDocumentCard found = null;
        for (StampedDocumentCard card : journal.cards()) {
            if (card.shown().map(d -> PublicId.equals(d.anchor(), anchor)).orElse(false)) {
                found = card;
            }
        }
        return found;
    }

    private static Opened shownOn(StampedDocumentCard card) {
        PublicId anchor = card.shown().orElseThrow().anchor();
        return new Opened(anchor, nameOn(card), load(anchor), card);
    }

    /** The name a card's document goes by: the chooser's, else its recorded path. */
    private static String nameOn(StampedDocumentCard card) {
        String chooser = card.currentDocument().orElse("");
        return !chooser.isBlank() ? chooser
                : card.shown().flatMap(d -> GitDocumentMaterializer.recordedPath(d.anchor())).orElse("");
    }

    private static String titleOn(StampedDocumentCard card) {
        return card.shown().map(d -> d.root() == null || d.root().title() == null ? "" : d.root().title().strip()).orElse("");
    }

    /** What a card's document answers to: the chooser's name, its title, its recorded path and its file's name. */
    private static List<String> labels(StampedDocumentCard card) {
        List<String> labels = new ArrayList<>();
        labels.add(card.currentDocument().orElse(""));
        labels.add(titleOn(card));
        card.shown().flatMap(d -> GitDocumentMaterializer.recordedPath(d.anchor())).ifPresent(path -> {
            labels.add(path);
            String file = path.substring(path.lastIndexOf('/') + 1);
            labels.add(file);
            labels.add(file.replaceFirst("\\.adoc$", ""));
        });
        labels.removeIf(String::isBlank);
        return labels;
    }

    /**
     * The open document a name means: one whose chooser name, title, recorded path or file name is
     * the name exactly, else ignoring case, else contains it. Empty when no open document answers
     * to it; refused when several do.
     */
    private static Optional<StampedDocumentCard> openNamed(String wanted, Journal journal) {
        List<StampedDocumentCard> open = documents(journal);
        String lower = wanted.toLowerCase(Locale.ROOT);
        for (int pass = 0; pass < 3; pass++) {
            int how = pass;
            List<StampedDocumentCard> hits = open.stream().filter(card -> labels(card).stream().anyMatch(label -> switch (how) {
                case 0 -> label.equals(wanted);
                case 1 -> label.equalsIgnoreCase(wanted);
                default -> label.toLowerCase(Locale.ROOT).contains(lower);
            })).toList();
            if (hits.size() == 1) {
                return Optional.of(hits.getFirst());
            }
            if (hits.size() > 1) {
                throw new IllegalArgumentException("'" + wanted + "' names " + hits.size() + " documents open in this journal: "
                        + names(hits) + "; pass the whole name of one");
            }
        }
        return Optional.empty();
    }

    /** Open documents as a list a person and the assistant can both read: each by its name, with its title when that differs. */
    private static String names(List<StampedDocumentCard> cards) {
        List<String> each = new ArrayList<>();
        for (StampedDocumentCard card : cards) {
            String name = nameOn(card);
            String title = titleOn(card);
            each.add(title.isBlank() || title.equals(name) ? name : name + " (\"" + title + "\")");
        }
        return String.join(", ", each);
    }

    /**
     * The documents open in a journal, as the assistant is told them with each request and with each
     * refusal: each by name and title, with the buttons its card's bar has for a pending edit.
     *
     * @param journal the journal
     * @return one line a document, or a sentence saying that none is open
     */
    public static String openHere(Journal journal) {
        List<StampedDocumentCard> open = documents(journal);
        if (open.isEmpty()) {
            return "No document is open on a card in this journal.";
        }
        StringBuilder out = new StringBuilder();
        for (StampedDocumentCard card : open) {
            String name = nameOn(card);
            String title = titleOn(card);
            boolean commits = card.shown().map(DocumentEditor::committable).orElse(false);
            out.append("- `").append(name).append('`');
            if (!title.isBlank() && !title.equals(name)) {
                out.append(": \"").append(title).append('"');
            }
            out.append(card.fillsJournal() ? ", in a journal of its own" : "")
                    .append(commits ? "; in git, so its card has Save, Commit and Discard…" : "; not in git, so its card has Save and Discard…, and no Commit")
                    .append('\n');
        }
        return out.toString();
    }

    /**
     * Why an edit is not proposed for a document that is not open in the journal, with what the
     * assistant does instead; empty when the edit may go ahead.
     */
    static Optional<String> notOpenHere(Opened opened, Journal journal) {
        if (!journal.limits() || opened.card() != null) {
            return Optional.empty();
        }
        String open = openHere(journal);
        return Optional.of("Not proposed: " + opened.name() + " is not open on a card in this journal. An edit is proposed only for a "
                + "document the person has open here, where they see it and keep or discard it. "
                + (open.startsWith("No ") ? open : "Open in this journal:\n" + open)
                + "\nChange nothing. Tell the person which documents are open here, and ask whether to open " + opened.name()
                + " on a card in this journal; once they say yes, open_document opens it, and the edit can then be proposed. "
                + "If they meant one of the open documents, propose the edit again with that document's name.");
    }

    /** Whether the document's card has Commit beside Save; a document with no git history has Save alone. */
    private static boolean commits(Opened opened) {
        return DocumentEditor.committable(opened.document());
    }

    /**
     * How the person keeps or withdraws a pending edit, in the words of the bar on the document's
     * card, so the assistant says Save where the card says Save.
     *
     * @param opened      the document
     * @param discardDoes what Discard… does to this edit, as a verb phrase
     */
    static String keeping(Opened opened, String discardDoes) {
        return commits(opened)
                ? "Nothing is in git until the person commits it (Commit); Save writes it to the document's file without a commit; "
                        + "Discard… " + discardDoes + "."
                : "This document has no git history here, so its card has Save and no Commit: the person keeps the edit with Save, "
                        + "in the bar at the bottom of the card, and Discard… " + discardDoes + ". Say Save to them, never commit.";
    }

    /**
     * What an edit action did, without its clause on how the edit is kept: the action says that clause to the
     * person who ran it ("until you commit…"), and the assistant keeps nothing, so the tool says it once, after
     * this, as what the person does on the card.
     */
    private static String did(KometActionResult result, PublicId anchor) {
        String message = result.message() == null ? "" : result.message().strip();
        String until = "; " + DocumentEditor.untilKept(anchor);
        if (message.endsWith(until)) {
            return message.substring(0, message.length() - until.length());
        }
        return message.endsWith(".") ? message.substring(0, message.length() - 1) : message;
    }

    /** The refusal when another author's edit of the document is pending, with what settles it on this document's card. */
    private static String pendingRefusal(Opened opened, ViewCalculator view, long author) {
        return "Not proposed: an edit of " + opened.name() + " by " + StampNames.name(view, author)
                + " is pending in the card. A change is never made on top of a change nobody has settled: ask them to "
                + (commits(opened) ? "commit it in git (Commit) or discard it (Discard…)" : "save it (Save) or discard it (Discard…)")
                + ", then propose again.";
    }

    /** What every proposing tool's description says of where an edit goes and how the person keeps it. */
    private static final String WHERE_AND_HOW = " It is proposed only for a document open on a card in the journal you are in, "
            + "where the person sees it: for any other document the result names the documents that are open, and you change "
            + "nothing, tell the person, and ask whether to open it. The person keeps a pending edit or discards it (Discard…) in "
            + "the bar at the bottom of the card. The bar has Save, and Commit as well when the document is in git: the result "
            + "names the buttons this document's card has, and you use those words with the person. Never say commit of a "
            + "document whose card has no Commit.";

    /** The document a call names: its own, else the conversation's paired document, else the card's. */
    static Opened open(StampedDocumentCard card, Map<String, Object> input, Pairing pairing) {
        String name = str(input, "document");
        Optional<PublicId> held = pairing.document();
        if ((name != null && !name.isBlank()) || held.isEmpty()) {
            return open(card, name);
        }
        PublicId anchor = held.get();
        StampedDocumentCard showing = StampedDocumentCard.showing(anchor);
        return new Opened(anchor, GitDocumentMaterializer.recordedPath(anchor).orElse(""), load(anchor), showing);
    }

    /** Finds the document a call names: the card's when the name is blank, else by chooser name or recorded path. */
    static Opened open(StampedDocumentCard card, String name) {
        if (name == null || name.isBlank()) {
            if (card == null || card.shown().isEmpty()) {
                throw new IllegalArgumentException("no IKE Document card shows a document; pass document, a name the card's "
                        + "chooser shows: the store holds " + examples());
            }
            PublicId anchor = card.shown().get().anchor();
            return new Opened(anchor, card.currentDocument().orElse(""), load(anchor), card);
        }
        String wanted = name.strip();
        Map<String, PublicId> byName = GitDocumentMaterializer.storedDocuments();
        PublicId anchor = byName.get(wanted);
        if (anchor == null) {
            List<String> close = byName.keySet().stream().filter(n -> n.equalsIgnoreCase(wanted)).toList();
            if (close.isEmpty()) {
                close = byName.keySet().stream().filter(n -> n.toLowerCase(Locale.ROOT).contains(wanted.toLowerCase(Locale.ROOT))).toList();
            }
            if (close.size() == 1) {
                anchor = byName.get(close.getFirst());
            } else if (close.size() > 1) {
                throw new IllegalArgumentException("'" + wanted + "' names " + close.size() + " documents: " + String.join(", ", close.subList(0, Math.min(12, close.size()))));
            }
        }
        if (anchor == null) {
            List<PublicId> byPath = GitDocumentMaterializer.storedDocumentsByPath().get(wanted);
            if (byPath != null && !byPath.isEmpty()) {
                anchor = byPath.getFirst();
            }
        }
        if (anchor == null) {
            throw new IllegalArgumentException("the store holds no document named '" + wanted + "'; it holds " + examples());
        }
        PublicId found = anchor;
        StampedDocumentCard showing = card != null && card.shown().map(s -> s.anchor().equals(found)).orElse(false) ? card : StampedDocumentCard.showing(found);
        String shownName = byName.entrySet().stream().filter(e -> e.getValue().equals(found)).map(Map.Entry::getKey).findFirst().orElse(wanted);
        return new Opened(anchor, shownName, load(anchor), showing);
    }

    private static StoredDocument load(PublicId anchor) {
        return GitDocumentMaterializer.load(anchor, true)
                .orElseThrow(() -> new IllegalArgumentException("the store holds no manifest for that document"));
    }

    private static String examples() {
        List<String> names = new ArrayList<>(GitDocumentMaterializer.storedDocuments().keySet());
        if (names.isEmpty()) {
            return "no documents yet (Open file… in an IKE Document card materializes one)";
        }
        return names.size() + " document(s): " + String.join(", ", names.subList(0, Math.min(12, names.size()))) + (names.size() > 12 ? ", …" : "");
    }

    /** How STAMPs read for the assistant: short commit, day, author; an uncommitted one by its author. */
    static DocumentOutline.Describe describe(ViewCalculator view, CommitSummaries summaries) {
        return new DocumentOutline.Describe() {
            @Override
            public String stamp(StampEntity<?> stamp) {
                if (stamp == null) {
                    return "—";
                }
                String author = StampNames.name(view, stamp.authorNid());
                if (stamp.time() == Long.MAX_VALUE) {
                    return "uncommitted, " + author;
                }
                String sha = summaries.sha(stamp.nid()).map(s -> s.substring(0, Math.min(7, s.length()))).orElse("·······");
                return sha + " " + DAY.format(Instant.ofEpochMilli(stamp.time())) + " " + author;
            }

            @Override
            public Optional<String> summary(StampEntity<?> stamp) {
                return stamp == null ? Optional.empty() : summaries.summary(stamp.nid());
            }
        };
    }

    private static ViewCalculator viewOf(Supplier<ViewCalculator> view, StampedDocumentCard card) {
        ViewCalculator v = null;
        try {
            v = view == null ? null : view.get();
        } catch (RuntimeException ignored) {
            // the assistant card is not bound yet
        }
        if (v == null && card != null) {
            v = card.view();
        }
        return v != null ? v : Calculators.View.Default();
    }

    private static CommitSummaries summaries(Opened opened) {
        if (opened.card() != null) {
            return opened.card().summaries();
        }
        return CommitSummaries.read(opened.anchor(), null, null);
    }

    /** The document's header: name, title, commit, size, pending edit, and the documents it includes. */
    static String header(Opened opened, DocumentOutline graph, ViewCalculator view) {
        StoredDocument d = opened.document();
        StringBuilder out = new StringBuilder(opened.note());
        out.append("Document ").append(opened.name().isBlank() ? graph.title() : opened.name());
        if (!graph.title().isBlank() && !graph.title().equals(opened.name())) {
            out.append(" — \"").append(graph.title()).append('"');
        }
        out.append('\n');
        GitDocumentMaterializer.recordedPath(opened.anchor()).ifPresent(p -> out.append("Recorded path: ").append(p).append('\n'));
        out.append("Commit: ").append(d.commit().isEmpty() ? "?" : d.commit().substring(0, Math.min(7, d.commit().length())))
                .append("; ").append(d.lines().size()).append(" lines, ").append(graph.nodes().size()).append(" blocks, ")
                .append(d.manifestVersions()).append(" manifest version(s)\n");
        OptionalLong pending = DocumentEditor.pendingAuthor(opened.anchor());
        if (pending.isPresent()) {
            out.append("Pending edit (uncommitted, shown with the edited badge): by ").append(StampNames.name(view, pending.getAsLong()))
                    .append("; lines marked ✎\n");
        }
        if (opened.card() != null) {
            opened.card().assembly().ifPresent(assembly -> {
                List<String> included = new ArrayList<>();
                for (DocumentAssembly.Member m : assembly.members()) {
                    if (!m.host()) {
                        included.add(StampNames.name(view, PrimitiveData.nid(m.document().anchor())) + " (" + m.path() + ")");
                    }
                }
                if (!included.isEmpty()) {
                    out.append("Includes ").append(included.size()).append(" document(s), each read on its own with document=<name>: ")
                            .append(String.join(", ", included.subList(0, Math.min(40, included.size())))).append(included.size() > 40 ? ", …" : "")
                            .append('\n');
                }
            });
            out.append(StampTools.hasWorkingTree(opened.card())
                    ? "Working tree: " + opened.card().repoRoot() + " (annotations can be proposed)\n"
                    : "Working tree: none set in the card (reading and edit proposals need none; annotations need one: Open file… or Clone…)\n");
        }
        return out.toString();
    }

    // ── read_document ─────────────────────────────────────────────────────────

    static AnthropicTool readDocument(StampTools.CardLocator card, Supplier<ViewCalculator> view, Pairing pairing, Journal journal) {
        return new Tool("read_document",
                "Read an IKE document from the knowledge base's document graph — no git, no working tree needed: its "
                        + "title and commit, then its block tree in document order, each block named by its path (§3.2) with its "
                        + "kind, level, title and parameters and the line range it holds (L45-L52), and, unless outline_only, every "
                        + "line: its ordinal, the STAMP that introduced it (short commit, date, author; 'uncommitted, <author>' for a "
                        + "pending edit), review marks (✓ affirmed, ✗ refuted, … commented, ✎ uncommitted) and its AsciiDoc text. "
                        + "Defaults to the paired document, else the one document open in the journal you are in; pass document to "
                        + "read another by the name the card's chooser shows, its title or its recorded path. A name means the "
                        + "document open in this journal before any other of that name. Reading needs no card: any document the "
                        + "knowledge base contains can be read. Long documents come a page at a time: pass offset (the next block "
                        + "index the result names) to continue. Call this before saying what a document says, who wrote a part of "
                        + "it, or proposing an edit; its lines are all an edit needs, so do not read each block again with read_block "
                        + "unless you need its provenance.",
                obj("type", "object", "properties", obj(
                        "document", strProp("The document's name as the card's chooser shows it, its title, or its recorded path. Omit for the paired document, or the one document open in this journal."),
                        "offset", intProp("First block to show, 0-based, as a previous page named it. Default 0."),
                        "max_blocks", intProp("At most this many blocks on the page. Default " + PAGE_BLOCKS + "."),
                        "outline_only", boolProp("List the blocks without their lines, for a quick map of a long document."),
                        "resolve_identifiers", boolProp("Also list every SCTID or UUID the document writes as plain text, with the "
                                + "lines it is on and the concept it names in this knowledge base as a Koncept Badge token, ready "
                                + "to write in its place. Pass true when the request is to replace identifiers or names written "
                                + "as text with their concepts: it saves looking each one up.")),
                        "required", List.of()),
                input -> {
                    StampedDocumentCard c = card.get();
                    Opened opened = open(c, input, pairing, journal);
                    ViewCalculator v = viewOf(view, c);
                    DocumentOutline graph = new DocumentOutline(opened.document());
                    int offset = Math.max(0, integer(input, "offset", 0));
                    int max = Math.clamp(integer(input, "max_blocks", PAGE_BLOCKS), 1, 400);
                    boolean outline = Boolean.TRUE.equals(input.get("outline_only"));
                    DocumentOutline.Page page = graph.outline(offset, max, outline ? PAGE_CHARS * 2 : PAGE_CHARS, !outline, describe(v, summaries(opened)));
                    StringBuilder out = new StringBuilder(header(opened, graph, v));
                    out.append("Blocks ").append(page.from()).append('-').append(page.next() - 1).append(" of ").append(page.total())
                            .append(outline ? " (outline)" : "").append(":\n").append(page.text());
                    if (page.more()) {
                        out.append("… ").append(page.total() - page.next()).append(" more block(s): call read_document with offset=")
                                .append(page.next()).append(" to continue.\n");
                    }
                    if (Boolean.TRUE.equals(input.get("resolve_identifiers"))) {
                        out.append('\n').append(identifiers(opened.document(), v));
                    }
                    return out.toString();
                });
    }

    /** An SCTID or a UUID written as plain text: not part of a word, a path or a token that already names a concept. */
    private static final java.util.regex.Pattern IDENTIFIER = java.util.regex.Pattern.compile(
            "(?<![\\w=:/.-])(\\d{6,18}|[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})(?![\\w-])");

    /** At most this many identifiers are resolved for one reading of a document. */
    static final int IDENTIFIERS = 150;

    /**
     * The identifiers a document writes as plain text, each with the lines it is on and the concept
     * it names in the open knowledge base as a badge token, so that replacing text with concepts
     * takes one reading and no round of lookups. An identifier inside a token that already names a
     * concept ({@code k:sctid=…}, {@code @id=…}) is not text and is left out.
     *
     * @param document the document
     * @param view     the view the concepts are named in
     * @return the list, or a sentence saying the document writes none
     */
    static String identifiers(StoredDocument document, ViewCalculator view) {
        Map<String, List<Integer>> where = new LinkedHashMap<>();
        for (int i = 0; i < document.lines().size(); i++) {
            java.util.regex.Matcher found = IDENTIFIER.matcher(document.lines().get(i).text());
            while (found.find()) {
                List<Integer> lines = where.computeIfAbsent(found.group(1), k -> new ArrayList<>());
                if (lines.isEmpty() || lines.getLast() != i + 1) {
                    lines.add(i + 1);
                }
            }
        }
        if (where.isEmpty()) {
            return "Identifiers written as text: none (no SCTID or UUID stands in the document's lines as plain text).\n";
        }
        StringBuilder named = new StringBuilder();
        List<String> unknown = new ArrayList<>();
        int resolved = 0;
        for (Map.Entry<String, List<Integer>> one : where.entrySet()) {
            if (resolved + unknown.size() >= IDENTIFIERS) {
                break;
            }
            String lines = one.getValue().stream().limit(6).map(n -> "L" + n).collect(java.util.stream.Collectors.joining(", "))
                    + (one.getValue().size() > 6 ? ", …" : "");
            Optional<AnfValue.Grounded> concept = GraphTools.resolveConcept(one.getKey(), view);
            if (concept.isEmpty()) {
                unknown.add(one.getKey() + " (" + lines + ")");
                continue;
            }
            resolved++;
            named.append("- ").append(one.getKey()).append(" (").append(lines).append("): ")
                    .append(ComponentText.badge(view, concept.get().nid()).orElse(concept.get().label()))
                    .append(" — ").append(concept.get().label()).append('\n');
        }
        StringBuilder out = new StringBuilder("Identifiers written as text, resolved in this knowledge base (write the token after the colon "
                + "in place of the text, bare, as it stands here):\n").append(resolved == 0 ? "- none names an active concept\n" : named);
        if (!unknown.isEmpty()) {
            out.append("Not an active concept of this knowledge base, so left as text: ").append(String.join(", ", unknown)).append('\n');
        }
        if (where.size() > IDENTIFIERS) {
            out.append("… ").append(where.size() - IDENTIFIERS).append(" more identifiers were not looked up.\n");
        }
        return out.toString();
    }

    // ── read_block ────────────────────────────────────────────────────────────

    static AnthropicTool readBlock(StampTools.CardLocator card, Supplier<ViewCalculator> view, Pairing pairing, Journal journal) {
        return new Tool("read_block",
                "Read one block of an IKE document from the document graph, with every line's full provenance: the STAMP "
                        + "that introduced it and its commit summary, the latest version when it differs (an uncommitted edit), each "
                        + "affirmation, refutation and comment with its author, date and text, and the references on the line. Name "
                        + "the block by its path (§3.2) or by a line it holds (L45). The lines are the block's AsciiDoc source as "
                        + "propose_block_edit replaces it.",
                obj("type", "object", "properties", obj(
                        "block", strProp("The block's path (§3.2 or 3.2) or a line it holds (L45)."),
                        "document", strProp("The document's name, title or recorded path. Omit for the paired document, or the one document open in this journal.")),
                        "required", List.of("block")),
                input -> {
                    StampedDocumentCard c = card.get();
                    Opened opened = open(c, input, pairing, journal);
                    ViewCalculator v = viewOf(view, c);
                    DocumentOutline graph = new DocumentOutline(opened.document());
                    DocumentOutline.Node node = graph.find(str(input, "block"))
                            .orElseThrow(() -> new IllegalArgumentException("no block " + str(input, "block") + " in " + opened.name()
                                    + "; name it by its path (§3.2) or by a line it holds (L45), as read_document shows them"));
                    StringBuilder out = new StringBuilder();
                    out.append(opened.name()).append(": ");
                    graph.block(node, true, true, describe(v, summaries(opened)), out);
                    if (!node.editable()) {
                        out.append(node.blocks() > 0
                                ? "This block holds " + node.blocks() + " block(s); propose edits to them one at a time.\n"
                                : "This block holds no lines of its own.\n");
                    }
                    return out.toString();
                });
    }

    // ── find_in_document ──────────────────────────────────────────────────────

    static AnthropicTool findInDocument(StampTools.CardLocator card, Supplier<ViewCalculator> view, Pairing pairing, Journal journal) {
        return new Tool("find_in_document",
                "Search the lines and block titles of an IKE document in the document graph for a text, case-insensitively; "
                        + "each match names the block (§3.2), its kind and the line (L45) with its introducing STAMP and text. Use it "
                        + "to find where a document says something before reading the block around it.",
                obj("type", "object", "properties", obj(
                        "query", strProp("The text sought."),
                        "document", strProp("The document's name, title or recorded path. Omit for the paired document, or the one document open in this journal."),
                        "max_results", intProp("At most this many matches. Default 40.")),
                        "required", List.of("query")),
                input -> {
                    String query = str(input, "query");
                    if (query == null || query.isBlank()) {
                        throw new IllegalArgumentException("query is empty");
                    }
                    StampedDocumentCard c = card.get();
                    Opened opened = open(c, input, pairing, journal);
                    ViewCalculator v = viewOf(view, c);
                    DocumentOutline graph = new DocumentOutline(opened.document());
                    int max = Math.clamp(integer(input, "max_results", 40), 1, 400);
                    DocumentOutline.Matches matches = graph.search(query, max, describe(v, summaries(opened)));
                    if (matches.count() == 0) {
                        return "No line of " + opened.name() + " contains \"" + query + "\".";
                    }
                    return matches.count() + " match(es) for \"" + query + "\" in " + opened.name()
                            + (matches.count() > max ? " (first " + max + " shown)" : "") + ":\n" + matches.text();
                });
    }

    // ── propose_block_edit ────────────────────────────────────────────────────

    static AnthropicTool proposeBlockEdit(StampTools.CardLocator card, Supplier<ViewCalculator> view, Pairing pairing, Journal journal) {
        return new Tool("propose_block_edit",
                "Propose new text for one block of an IKE document: the block's lines are replaced with the text, written "
                        + "as an uncommitted edit under the Komet assistant's name — the same edit the card's Edit block makes for a "
                        + "person — so the card shows it pending with the edited badge." + WHERE_AND_HOW + " Read the block first: "
                        + "read_document gives every line's text, which is all an edit needs, and read_block adds provenance. The text "
                        + "replaces the block's AsciiDoc source lines exactly, one line per line (a listing keeps its ---- delimiters). "
                        + "Only blocks that hold lines and no blocks can be edited (paragraphs, list items, listings, table rows). "
                        + "Refused when another author's edit of the document is pending: theirs is settled first. To change several "
                        + "blocks of one document use propose_block_edits, one call for all of them; to add a whole paragraph or "
                        + "listing use propose_block_insert; to remove one, propose_block_delete.",
                obj("type", "object", "properties", obj(
                        "block", strProp("The block's path (§3.2) or a line it holds (L45), as read_document or read_block shows it."),
                        "text", strProp("The block's new AsciiDoc source, one line per line."),
                        "document", strProp("The document's name, title or recorded path. Omit for the paired document, or the one document open in this journal.")),
                        "required", List.of("block", "text")),
                input -> {
                    String text = str(input, "text");
                    if (text == null || text.isBlank()) {
                        throw new IllegalArgumentException("text is empty; a block keeps at least one line");
                    }
                    StampedDocumentCard c = card.get();
                    Opened opened = open(c, input, pairing, journal);
                    Optional<String> elsewhere = notOpenHere(opened, journal);
                    if (elsewhere.isPresent()) {
                        return elsewhere.get();
                    }
                    StampedDocumentCard at = opened.card() != null ? opened.card() : c;
                    ViewCalculator v = viewOf(view, at);
                    DocumentOutline graph = new DocumentOutline(opened.document());
                    DocumentOutline.Node node = graph.find(str(input, "block"))
                            .orElseThrow(() -> new IllegalArgumentException("no block " + str(input, "block") + " in " + opened.name()));
                    if (!node.editable()) {
                        throw new IllegalArgumentException("§" + node.path() + " is a " + node.block().kind()
                                + (node.blocks() > 0 ? " holding " + node.blocks() + " block(s); propose an edit to one of them" : " with no lines of its own"));
                    }
                    // an insertion moves the paths after it, and a stale path would put one block's text over another
                    Optional<String> style = StructuredBlocks.kindOf(node.block()).map(StructuredBlockKind::style);
                    if (style.isPresent() && !style.equals(StructuredBlocks.style(StructuredBlockKind.Source.of(text.strip()).parameters()))) {
                        throw new IllegalArgumentException("§" + node.path() + " is a " + style.get() + " block and the text is not; "
                                + "paths move when a block is inserted, so read the document again and name the block you mean");
                    }
                    EditCoordinateRecord edit = assistantCoordinate(at);
                    OptionalLong pending = DocumentEditor.blockingAuthor(opened.anchor(), edit);
                    if (pending.isPresent()) {
                        return pendingRefusal(opened, v, pending.getAsLong());
                    }
                    Optional<String> previous = Optional.of(node.lines().stream().map(GitDocumentMaterializer.StoredLine::text)
                            .collect(java.util.stream.Collectors.joining("\n")));
                    KometActionResult result = KometActions.expect(KometConcept.EDIT_DOCUMENT_BLOCK)
                            .perform(EditDocumentBlock.input(node.block().nid(), text.endsWith("\n") ? text : text + "\n"), v, edit);
                    if (!result.completed()) {
                        return "Not proposed: " + result.message();
                    }
                    if (opened.card() != null) {
                        reopen(opened.card(), opened.anchor());
                    }
                    return "Proposed for §" + node.path() + " of " + opened.name() + ": " + did(result, opened.anchor())
                            + ". It is pending under " + StampNames.name(v, edit.getAuthorNidForChanges())
                            + (opened.card() != null ? "; the card shows it with the edited badge" : "; open the document in an IKE Document card to see it")
                            + ". " + keeping(opened, "withdraws it")
                            + stated(opened, node.block().nid(), previous, text, v, edit);
                });
    }

    // ── propose_block_edits ───────────────────────────────────────────────────

    /** One edit of a call that makes several: the block as read before any of them, and its new text. */
    private record Planned(DocumentOutline.Node node, String text) { }

    static AnthropicTool proposeBlockEdits(StampTools.CardLocator card, Supplier<ViewCalculator> view, Pairing pairing, Journal journal) {
        return new Tool("propose_block_edits",
                "Propose new text for several blocks of one IKE document in one call: what propose_block_edit does, for each "
                        + "block named, as one pending edit. Use it whenever a request changes more than one block of a document: "
                        + "several rows of a table, several paragraphs, a table and the sentence above it. Every block is found "
                        + "from one reading of the document before any is written, so each path means what read_document showed, "
                        + "and nothing is written unless every block named can take its text." + WHERE_AND_HOW + " Each text "
                        + "replaces its block's AsciiDoc source lines exactly, one line per line. Only blocks that hold lines and "
                        + "no blocks can be edited (paragraphs, list items, listings, table rows). To add a block use "
                        + "propose_block_insert; to remove one, propose_block_delete.",
                obj("type", "object", "properties", obj(
                        "edits", obj("type", "array", "minItems", 1, "description", "The blocks to change, each with its new text.",
                                "items", obj("type", "object", "properties", obj(
                                        "block", strProp("The block's path (§3.2) or a line it holds (L45), as read_document shows it."),
                                        "text", strProp("The block's new AsciiDoc source, one line per line.")),
                                        "required", List.of("block", "text"))),
                        "document", strProp("The document's name, title or recorded path. Omit for the paired document, or the one document open in this journal.")),
                        "required", List.of("edits")),
                input -> {
                    if (!(input.get("edits") instanceof List<?> asked) || asked.isEmpty()) {
                        throw new IllegalArgumentException("edits is empty; pass a list, each entry a block and its new text");
                    }
                    StampedDocumentCard c = card.get();
                    Opened opened = open(c, input, pairing, journal);
                    Optional<String> elsewhere = notOpenHere(opened, journal);
                    if (elsewhere.isPresent()) {
                        return elsewhere.get();
                    }
                    StampedDocumentCard at = opened.card() != null ? opened.card() : c;
                    ViewCalculator v = viewOf(view, at);
                    DocumentOutline graph = new DocumentOutline(opened.document());
                    List<Planned> planned = new ArrayList<>();
                    for (Object one : asked) {
                        if (!(one instanceof Map<?, ?> entry)) {
                            throw new IllegalArgumentException("each entry of edits is an object with block and text");
                        }
                        String block = entry.get("block") == null ? "" : String.valueOf(entry.get("block"));
                        String text = entry.get("text") == null ? "" : String.valueOf(entry.get("text"));
                        if (text.isBlank()) {
                            throw new IllegalArgumentException("the text for " + block + " is empty; a block keeps at least one line");
                        }
                        DocumentOutline.Node node = graph.find(block)
                                .orElseThrow(() -> new IllegalArgumentException("no block " + block + " in " + opened.name()));
                        if (!node.editable()) {
                            throw new IllegalArgumentException("§" + node.path() + " is a " + node.block().kind()
                                    + (node.blocks() > 0 ? " holding " + node.blocks() + " block(s); propose an edit to one of them" : " with no lines of its own"));
                        }
                        if (planned.stream().anyMatch(earlier -> earlier.node().block().nid() == node.block().nid())) {
                            throw new IllegalArgumentException("§" + node.path() + " is named twice; give each block one text");
                        }
                        Optional<String> style = StructuredBlocks.kindOf(node.block()).map(StructuredBlockKind::style);
                        if (style.isPresent() && !style.equals(StructuredBlocks.style(StructuredBlockKind.Source.of(text.strip()).parameters()))) {
                            throw new IllegalArgumentException("§" + node.path() + " is a " + style.get() + " block and its text is not; "
                                    + "read the document again and name the block you mean");
                        }
                        planned.add(new Planned(node, text));
                    }
                    EditCoordinateRecord edit = assistantCoordinate(at);
                    OptionalLong pending = DocumentEditor.blockingAuthor(opened.anchor(), edit);
                    if (pending.isPresent()) {
                        return pendingRefusal(opened, v, pending.getAsLong());
                    }
                    List<String> done = new ArrayList<>();
                    StringBuilder wrote = new StringBuilder();
                    List<StructuredBlockKind.Written> written = new ArrayList<>();
                    boolean structured = false;
                    String stopped = null;
                    for (Planned one : planned) {
                        String text = one.text();
                        KometActionResult result = KometActions.expect(KometConcept.EDIT_DOCUMENT_BLOCK)
                                .perform(EditDocumentBlock.input(one.node().block().nid(), text.endsWith("\n") ? text : text + "\n"), v, edit);
                        if (!result.completed()) {
                            stopped = "§" + one.node().path() + " was not proposed: " + result.message();
                            break;
                        }
                        done.add("§" + one.node().path());
                        StructuredBlockKind.Source source = StructuredBlockKind.Source.of(text.strip());
                        Optional<StructuredBlockKind> kind = StructuredBlocks.style(source.parameters()).flatMap(StructuredBlocks::kindFor);
                        if (kind.isPresent()) {
                            structured = true;
                            Optional<String> previous = Optional.of(one.node().lines().stream().map(GitDocumentMaterializer.StoredLine::text)
                                    .collect(java.util.stream.Collectors.joining("\n")));
                            BlockKnowledge.write(opened.anchor(), kind.get(), source, one.node().block().nid(), previous, v, edit).ifPresent(w -> {
                                wrote.append(' ').append(told(w));
                                written.add(w);
                            });
                        }
                    }
                    tellBlocked(opened, written);
                    if (done.isEmpty()) {
                        return "Not proposed: " + stopped;
                    }
                    if (opened.card() != null) {
                        reopen(opened.card(), opened.anchor());
                    }
                    return "Proposed for " + done.size() + " of " + planned.size() + " block(s) of " + opened.name() + ": " + String.join(", ", done)
                            + (stopped == null ? "" : ". " + stopped + "; the blocks after it were not tried")
                            + ". They are one pending edit under " + StampNames.name(v, edit.getAuthorNidForChanges())
                            + (opened.card() != null ? "; the card shows them with the edited badge" : "; open the document in an IKE Document card to see them")
                            + ". " + keeping(opened, "withdraws them all") + wrote
                            + (structured ? "\n\n" + DocumentFindings.of(load(opened.anchor()), v).orElse("Komet read the document's structured blocks clean.") : "");
                });
    }

    // ── open_document ─────────────────────────────────────────────────────────

    /** How long open_document waits for the card to show the document before it says the card is still opening. */
    static final long OPEN_WAIT_MILLIS = 8_000;

    static AnthropicTool openDocument(StampTools.CardLocator card, Pairing pairing, Journal journal) {
        return new Tool("open_document",
                "Open a document the knowledge base contains on an IKE Document card in the journal you are in, where the "
                        + "person sees it and where an edit of it can be proposed. Use it when the person asks you to open a "
                        + "document, or says yes after you told them that the document they want changed is not open here. Never "
                        + "call it on your own to make a refused edit go through: the person decides what is open in their "
                        + "journal. A document already open here is brought to the front, and nothing new opens. Opening writes "
                        + "nothing, commits nothing and publishes nothing. Reading needs no card: read_document reads any "
                        + "document by name. For a separate window that the document fills, use open_document_in_own_journal.",
                obj("type", "object", "properties", obj(
                        "document", strProp("The document's name as a document chooser shows it, its title, or its recorded path.")),
                        "required", List.of("document")),
                input -> {
                    String name = str(input, "document");
                    if (name == null || name.isBlank()) {
                        throw new IllegalArgumentException("document is needed: the name, title or recorded path of the document to open");
                    }
                    if (!journal.limits()) {
                        throw new IllegalStateException("the assistant is not in a journal, so there is no place to open a card");
                    }
                    Opened opened = open(card.get(), input, pairing, journal);
                    String bar = commits(opened) ? "Its card has Save, Commit and Discard… for a pending edit."
                            : "Its card has Save and Discard… for a pending edit, and no Commit: this document has no git history here.";
                    boolean wasOpen = opened.card() != null;
                    journal.show(opened.anchor());
                    if (wasOpen) {
                        return opened.name() + " is already open in this journal"
                                + (opened.card().fillsJournal() ? ", in a journal of its own" : "")
                                + "; its window was brought to the front, and nothing new was opened. " + bar;
                    }
                    long until = System.currentTimeMillis() + OPEN_WAIT_MILLIS;
                    while (cardShowing(opened.anchor(), journal) == null && System.currentTimeMillis() < until) {
                        try {
                            Thread.sleep(100);
                        } catch (InterruptedException stoppedByThePerson) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                    return cardShowing(opened.anchor(), journal) != null
                            ? "Opened " + opened.name() + " on a card in this journal. Nothing was written. " + bar
                                    + " An edit of it can be proposed now."
                            : "Asked Komet to open " + opened.name() + " on a card in this journal, and the card does not show it "
                                    + "yet. Nothing was written. Propose no edit in this round: tell the person the card is opening.";
                });
    }

    // ── propose_block_insert ──────────────────────────────────────────────────

    static AnthropicTool proposeBlockInsert(StampTools.CardLocator card, Supplier<ViewCalculator> view, Pairing pairing, Journal journal) {
        return new Tool("propose_block_insert",
                "Propose a new paragraph, listing or structured block of an IKE document, inserted right after a chosen block: the "
                        + "new lines and the block land as an uncommitted insertion under the Komet assistant's name — the same "
                        + "insertion the card's Add paragraph after… makes for a person — so the card shows the new block pending "
                        + "with the edited mark." + WHERE_AND_HOW + " The block to insert after must hold lines and no blocks (a "
                        + "paragraph, a list item, a listing, a structured block): read the document first with read_document to "
                        + "pick it; the new block becomes its next sibling, after a blank line. The text is the block's AsciiDoc "
                        + "source, one line per line; a listing includes its ---- delimiters. A structured block starts with its "
                        + "style line: [decision-tree, cohort=100] then ---- for a listing, [anf,type=request,id=req-scan] then -- "
                        + "for an open block; what it states is written as an uncommitted version, and the result ends with what "
                        + "Komet found in the document's structured blocks, which you correct now. A text that would form two "
                        + "blocks is refused. Refused when another author's edit of an unpaired document is pending: theirs is "
                        + "settled first.",
                obj("type", "object", "properties", obj(
                        "after", strProp("The block to insert after: its path (§3.2) or a line it holds (L45), as read_document shows it."),
                        "kind", obj("type", "string", "enum", List.of("paragraph", "listing", "open"),
                                "description", "paragraph: prose lines; listing: a ---- delimited block, delimiters included in the text; open: a -- delimited structured block, an anf statement."),
                        "text", strProp("The new block's AsciiDoc source, one line per line."),
                        "document", strProp("The document's name, title or recorded path. Omit for the paired document, or the one document open in this journal.")),
                        "required", List.of("after", "kind", "text")),
                input -> {
                    String text = str(input, "text");
                    if (text == null || text.isBlank()) {
                        throw new IllegalArgumentException("text is empty; a new block has at least one line");
                    }
                    Block.Kind kind = switch (str(input, "kind") == null ? "" : str(input, "kind").strip().toLowerCase(Locale.ROOT)) {
                        case "paragraph" -> Block.Kind.PARAGRAPH;
                        case "listing" -> Block.Kind.LISTING;
                        case "open" -> Block.Kind.OPEN;
                        default -> throw new IllegalArgumentException("kind must be paragraph, listing or open, not " + str(input, "kind"));
                    };
                    StampedDocumentCard c = card.get();
                    Opened opened = open(c, input, pairing, journal);
                    Optional<String> elsewhere = notOpenHere(opened, journal);
                    if (elsewhere.isPresent()) {
                        return elsewhere.get();
                    }
                    StampedDocumentCard at = opened.card() != null ? opened.card() : c;
                    ViewCalculator v = viewOf(view, at);
                    DocumentOutline graph = new DocumentOutline(opened.document());
                    DocumentOutline.Node node = graph.find(str(input, "after"))
                            .orElseThrow(() -> new IllegalArgumentException("no block " + str(input, "after") + " in " + opened.name()));
                    if (!node.editable()) {
                        throw new IllegalArgumentException("§" + node.path() + " is a " + node.block().kind()
                                + (node.blocks() > 0 ? " holding " + node.blocks() + " block(s); insert after one of them" : " with no lines of its own"));
                    }
                    EditCoordinateRecord edit = assistantCoordinate(at);
                    OptionalLong pending = DocumentEditor.blockingAuthor(opened.anchor(), edit);
                    if (pending.isPresent()) {
                        return pendingRefusal(opened, v, pending.getAsLong());
                    }
                    KometActionResult result = KometActions.expect(KometConcept.ADD_DOCUMENT_BLOCK)
                            .perform(AddDocumentBlock.input(node.block().nid(), kind, text.endsWith("\n") ? text : text + "\n"), v, edit);
                    if (!result.completed()) {
                        return "Not proposed: " + result.message();
                    }
                    if (opened.card() != null) {
                        reopen(opened.card(), opened.anchor());
                    }
                    return "Proposed after §" + node.path() + " of " + opened.name() + ": " + did(result, opened.anchor())
                            + ". It is pending under " + StampNames.name(v, edit.getAuthorNidForChanges())
                            + (opened.card() != null ? "; the card shows the new block with the edited mark" : "; open the document in an IKE Document card to see it")
                            + ". " + keeping(opened, "withdraws it") + " The blocks after it "
                            + "have moved, so read their paths again before you edit by them."
                            + newBlock(opened, graph).map(block -> stated(opened, block, Optional.empty(), text, v, edit)).orElse("");
                });
    }

    /** The block an insertion added, the one the document holds now that the graph read before it did not. */
    private static Optional<Long> newBlock(Opened opened, DocumentOutline before) {
        Set<Long> known = before.nodes().stream().map(n -> n.block().nid()).collect(java.util.stream.Collectors.toSet());
        return new DocumentOutline(load(opened.anchor())).nodes().stream().map(n -> n.block().nid()).filter(nid -> !known.contains(nid)).findFirst();
    }

    /**
     * What a structured block's text comes to once it stands in the document: what it states
     * written as an uncommitted version, and the findings on the document's structured blocks,
     * read together, in the words the transcript's correction turn uses. Empty for a plain block.
     */
    private static String stated(Opened opened, long block, Optional<String> previous, String text, ViewCalculator view, EditCoordinateRecord edit) {
        StructuredBlockKind.Source source = StructuredBlockKind.Source.of(text.strip());
        Optional<StructuredBlockKind> kind = StructuredBlocks.style(source.parameters()).flatMap(StructuredBlocks::kindFor);
        if (kind.isEmpty()) {
            return "";
        }
        Optional<StructuredBlockKind.Written> written = BlockKnowledge.write(opened.anchor(), kind.get(), source, block, previous, view, edit);
        written.ifPresent(w -> tellBlocked(opened, List.of(w)));
        return written.map(w -> " " + told(w)).orElse("")
                + "\n\n" + DocumentFindings.of(load(opened.anchor()), view).orElse("Komet read the document's structured blocks clean.");
    }

    /**
     * What the model is told after a block's text was proposed while a change someone else has
     * pending kept what it states out of the knowledge base. Without it a reply has said that
     * nothing was proposed, while the card showed the edit pending.
     */
    static final String BLOCKED_TO_MODEL = "The block\u2019s text is pending in the document all the same, so the document now says"
            + " what the knowledge base does not. Tell the person both: the text edit is pending, and what it states was not written."
            + " Once the person has published or discarded the change in the way, in Unpublished changes, proposing the same text"
            + " for the block again writes what it states.";

    /**
     * A write's sentence in the words the model is answered with.
     *
     * @param written what writing a block's knowledge came to
     * @return its sentence, followed for a blocked write by what that leaves and what to tell the person
     */
    static String told(StructuredBlockKind.Written written) {
        return written.blocked() ? written.message() + " " + BLOCKED_TO_MODEL : written.message();
    }

    /**
     * Tells the person, not only the model, when a block's text was proposed while a change
     * someone else has pending kept what it states out of the knowledge base
     * (IKE-Network/ike-issues#1501): on the document's card when it is shown, and in Warnings and
     * Errors either way. The blocks of one proposal are told together.
     */
    private static void tellBlocked(Opened opened, List<StructuredBlockKind.Written> written) {
        List<String> blocked = written.stream().filter(StructuredBlockKind.Written::blocked)
                .map(StructuredBlockKind.Written::message).toList();
        if (blocked.isEmpty()) {
            return;
        }
        StampedDocumentCard card = opened.card();
        try {
            javafx.application.Platform.runLater(() -> {
                if (card != null) {
                    card.tellBlocked(written);
                } else {
                    BlockKnowledge.tellBlocked(null, blocked);
                }
            });
        } catch (IllegalStateException toolkitNotRunning) {
            BlockKnowledge.tellBlocked(null, blocked);   // headless: the lines alone
        }
    }

    // ── create_document ───────────────────────────────────────────────────────

    static AnthropicTool createDocument(StampTools.CardLocator card, Pairing pairing) {
        return new Tool("create_document",
                "Make a new AsciiDoc document in the working tree the person opened in an IKE Document card, store it, open "
                        + "it beside you and pair it with this conversation, so the document tools act on it from then on. The file "
                        + "holds the title and a first paragraph, and is committed locally as the document's first commit, because a "
                        + "document is stored from its git history: say so, and that nothing is pushed. Everything you add after is an "
                        + "uncommitted edit as usual, inserted after that first paragraph. Use it when the person asks for a decision "
                        + "written up and no document is paired. With no one working tree open it goes in the person's document library, "
                        + DocumentLibrary.shownRoot() + "; refused when the file exists.",
                obj("type", "object", "properties", obj(
                        "path", strProp("The new file's path in the working tree, ending in .adoc: decisions/site-inspection.adoc."),
                        "title", strProp("The document's title."),
                        "summary", strProp("Its first paragraph: what the document is for.")),
                        "required", List.of("path", "title", "summary")),
                input -> {
                    String path = str(input, "path");
                    String title = str(input, "title");
                    String summary = str(input, "summary");
                    if (path == null || title == null || summary == null || path.isBlank() || title.isBlank() || summary.isBlank()) {
                        throw new IllegalArgumentException("path, title and summary are all needed");
                    }
                    StampedDocumentCard c = card.get();
                    Path root;
                    try {
                        // With no one working tree in play, a new document goes where documents live.
                        Optional<Path> open = c != null && c.repoRoot() != null ? Optional.of(c.repoRoot()) : DocumentNarratives.onlyWorkingTree();
                        root = open.isPresent() ? open.get() : DocumentLibrary.ensure();
                    } catch (IOException e) {
                        throw new IllegalArgumentException("could not make " + DocumentLibrary.shownRoot() + ": " + e.getMessage());
                    }
                    Path file = root.resolve(path.strip()).normalize();
                    if (!file.startsWith(root) || !file.toString().endsWith(".adoc")) {
                        throw new IllegalArgumentException("path must be an .adoc file inside the working tree " + root);
                    }
                    if (Files.exists(file)) {
                        throw new IllegalArgumentException(root.relativize(file) + " already exists");
                    }
                    String relative = root.relativize(file).toString().replace('\\', '/');
                    try {
                        Files.createDirectories(file.getParent());
                        Files.writeString(file, "= " + title.strip() + "\n\n" + summary.strip() + "\n");
                        // The assistant wrote the file: its first commit is the assistant's, under the person (#1399).
                        Map<String, String> authors = CommitAuthors.assistantsWorkNow();
                        DocumentCommit.Result committed = DocumentCommit.first(root, relative, "Add " + title.strip() + "\n", authors);
                        if (!committed.ok()) {
                            Files.deleteIfExists(file);
                            return "Not created: " + committed.output();
                        }
                        PublicId anchor = GitDocumentMaterializer.materialize(root, file).anchor();
                        pairing.pair(anchor);
                        return "Created " + relative + " in " + root + " as a local first commit, " + committed.sha().substring(0, 7)
                                + CommitAuthors.described(authors)
                                + ", nothing pushed; it is stored, open beside you and paired with this conversation. Insert your "
                                + "blocks after its first paragraph with propose_block_insert.";
                    } catch (IOException e) {
                        throw new IllegalArgumentException("could not make " + relative + ": " + e.getMessage());
                    }
                });
    }

    // ── propose_block_delete ──────────────────────────────────────────────────

    static AnthropicTool proposeBlockDelete(StampTools.CardLocator card, Supplier<ViewCalculator> view, Pairing pairing, Journal journal) {
        return new Tool("propose_block_delete",
                "Propose removing one block of an IKE document: its lines leave the document as an uncommitted deletion under "
                        + "the Komet assistant's name — the same deletion the card's Delete block… makes for a person — so the card "
                        + "shows the document without it, pending." + WHERE_AND_HOW + " Only blocks that hold "
                        + "lines and no blocks can be deleted (paragraphs, list items, listings); a section is emptied block by "
                        + "block. Read the block first with read_block and tell the person what goes. Refused when another author's "
                        + "edit of the document is pending: theirs is settled first.",
                obj("type", "object", "properties", obj(
                        "block", strProp("The block's path (§3.2) or a line it holds (L45), as read_document or read_block shows it."),
                        "document", strProp("The document's name, title or recorded path. Omit for the paired document, or the one document open in this journal.")),
                        "required", List.of("block")),
                input -> {
                    StampedDocumentCard c = card.get();
                    Opened opened = open(c, input, pairing, journal);
                    Optional<String> elsewhere = notOpenHere(opened, journal);
                    if (elsewhere.isPresent()) {
                        return elsewhere.get();
                    }
                    StampedDocumentCard at = opened.card() != null ? opened.card() : c;
                    ViewCalculator v = viewOf(view, at);
                    DocumentOutline graph = new DocumentOutline(opened.document());
                    DocumentOutline.Node node = graph.find(str(input, "block"))
                            .orElseThrow(() -> new IllegalArgumentException("no block " + str(input, "block") + " in " + opened.name()));
                    if (!node.editable()) {
                        throw new IllegalArgumentException("§" + node.path() + " is a " + node.block().kind()
                                + (node.blocks() > 0 ? " holding " + node.blocks() + " block(s); delete those first" : " with no lines of its own"));
                    }
                    EditCoordinateRecord edit = assistantCoordinate(at);
                    OptionalLong pending = DocumentEditor.blockingAuthor(opened.anchor(), edit);
                    if (pending.isPresent()) {
                        return pendingRefusal(opened, v, pending.getAsLong());
                    }
                    KometActionResult result = KometActions.expect(KometConcept.DELETE_DOCUMENT_BLOCK)
                            .perform(DeleteDocumentBlock.input(node.block().nid()), v, edit);
                    if (!result.completed()) {
                        return "Not proposed: " + result.message();
                    }
                    if (opened.card() != null) {
                        reopen(opened.card(), opened.anchor());
                    }
                    return "Proposed for §" + node.path() + " of " + opened.name() + ": " + did(result, opened.anchor())
                            + ". It is pending under " + StampNames.name(v, edit.getAuthorNidForChanges())
                            + (opened.card() != null ? "; the card shows the document without the block, with the edited badge" : "; open the document in an IKE Document card to see it")
                            + ". " + keeping(opened, "brings the block back");
                });
    }

    // ── propose_sentence_edit ─────────────────────────────────────────────────

    static AnthropicTool proposeSentenceEdit(StampTools.CardLocator card, Supplier<ViewCalculator> view, Pairing pairing, Journal journal) {
        return new Tool("propose_sentence_edit",
                "Propose new text for one sentence of an IKE document stored as semantic vertices (IKE-Network/ike-issues#1313): "
                        + "only the lines the sentence changes are rewritten — the sentence goes on a line of its own, a part of it "
                        + "on one line whose words survive keeps that line, and changed text breaks after a clause or comma — and "
                        + "the sentence keeps its identity, with a new uncommitted version under the Komet assistant's name."
                        + WHERE_AND_HOW + " Name the sentence by its exact current text, whitespace "
                        + "collapsed, as read_block shows it. Refused when the new text would change the document's structure, or "
                        + "when another author's edit of the document is pending.",
                obj("type", "object", "properties", obj(
                        "sentence", strProp("The sentence's current text, exactly, whitespace collapsed to single spaces."),
                        "text", strProp("The sentence's new text."),
                        "document", strProp("The document's name, title or recorded path. Omit for the paired document, or the one document open in this journal.")),
                        "required", List.of("sentence", "text")),
                input -> {
                    String current = str(input, "sentence");
                    String text = str(input, "text");
                    if (current == null || current.isBlank() || text == null || text.isBlank()) {
                        throw new IllegalArgumentException("sentence and text are both required");
                    }
                    StampedDocumentCard c = card.get();
                    Opened opened = open(c, input, pairing, journal);
                    Optional<String> elsewhere = notOpenHere(opened, journal);
                    if (elsewhere.isPresent()) {
                        return elsewhere.get();
                    }
                    StampedDocumentCard at = opened.card() != null ? opened.card() : c;
                    ViewCalculator v = viewOf(view, at);
                    String wanted = design.knowledge.stamp.adoc.dialect.Segmenter.normalize(current);
                    List<GitDocumentMaterializer.StoredSentence> matches = opened.document().sentences().values().stream()
                            .flatMap(List::stream).filter(s -> s.text().equals(wanted)).toList();
                    if (matches.isEmpty()) {
                        throw new IllegalArgumentException(opened.document().sentences().isEmpty()
                                ? opened.name() + " has no stored sentences; rebuild it from git, or propose a block edit"
                                : "no sentence of " + opened.name() + " reads \"" + wanted + "\"");
                    }
                    if (matches.size() > 1) {
                        throw new IllegalArgumentException(matches.size() + " sentences of " + opened.name() + " read so; propose a block edit");
                    }
                    EditCoordinateRecord edit = assistantCoordinate(at);
                    OptionalLong pending = DocumentEditor.blockingAuthor(opened.anchor(), edit);
                    if (pending.isPresent()) {
                        return pendingRefusal(opened, v, pending.getAsLong());
                    }
                    KometActionResult result = KometActions.expect(KometConcept.EDIT_DOCUMENT_SENTENCE)
                            .perform(EditDocumentSentence.input(matches.getFirst().nid(), text), v, edit);
                    if (!result.completed()) {
                        return "Not proposed: " + result.message();
                    }
                    if (opened.card() != null) {
                        reopen(opened.card(), opened.anchor());
                    }
                    return "Proposed for " + opened.name() + ": " + did(result, opened.anchor()) + ". It is pending under "
                            + StampNames.name(v, edit.getAuthorNidForChanges()) + ". " + keeping(opened, "withdraws it");
                });
    }

    /** The assistant's edit coordinate: its own author, the card's module and path. */
    static EditCoordinateRecord assistantCoordinate(StampedDocumentCard card) {
        EditCoordinateRecord base = card != null ? card.editCoordinateForTools() : Coordinates.Edit.Default();
        return EditCoordinateRecord.make(KometConcept.KOMET_ASSISTANT.nid(), base.getDefaultModuleNid(), base.getDefaultPathNid());
    }

    private static void reopen(StampedDocumentCard card, PublicId anchor) {
        try {
            javafx.application.Platform.runLater(() -> card.open(anchor));
        } catch (IllegalStateException toolkitNotRunning) {
            // headless: nothing to redraw
        }
    }

    // ── plumbing ──────────────────────────────────────────────────────────────

    @FunctionalInterface
    interface Body {
        String run(Map<String, Object> input);
    }

    /** A tool whose body's refusals come back to the model as one line it can act on. */
    record Tool(String name, String description, Map<String, Object> inputSchema, Body body) implements AnthropicTool {

        @Override
        public String execute(Map<String, Object> input) {
            try {
                return body.run(input == null ? Map.of() : input);
            } catch (IllegalArgumentException e) {
                return "Error: " + e.getMessage();
            } catch (RuntimeException e) {
                return "Error: " + (e.getMessage() == null ? e.toString() : e.getMessage());
            }
        }
    }

    static Map<String, Object> obj(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    static Map<String, Object> strProp(String description) {
        return obj("type", "string", "description", description);
    }

    static Map<String, Object> intProp(String description) {
        return obj("type", "integer", "description", description);
    }

    static Map<String, Object> boolProp(String description) {
        return obj("type", "boolean", "description", description);
    }

    static String str(Map<String, Object> input, String key) {
        Object v = input.get(key);
        return v == null ? null : String.valueOf(v);
    }

    static int integer(Map<String, Object> input, String key, int fallback) {
        Object v = input.get(key);
        if (v instanceof Number n) {
            return n.intValue();
        }
        if (v instanceof String s && !s.isBlank()) {
            try {
                return Integer.parseInt(s.strip());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException(key + " must be a number, not " + s);
            }
        }
        return fallback;
    }
}
