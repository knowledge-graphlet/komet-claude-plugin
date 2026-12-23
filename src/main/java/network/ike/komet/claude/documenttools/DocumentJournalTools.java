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

import dev.ikm.komet.layout_engine.window.RevealWindowEvent;
import network.ike.komet.claude.anthropic.AnthropicTool;
import network.ike.komet.claude.authoring.ConceptProposalTools;
import network.ike.komet.document.DocumentJournalBody;
import network.ike.komet.document.StampedDocumentCard;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import static network.ike.komet.claude.documenttools.DocumentGraphTools.obj;
import static network.ike.komet.claude.documenttools.DocumentGraphTools.strProp;

/**
 * The assistant's tool for showing an IKE document in a journal of its own: a separate window the
 * document fills, in place of a card on a journal's canvas (ike-issues#1351). The journal the
 * assistant is in becomes that journal's partner, where what is opened from the document is placed.
 *
 * <p>The tool only asks: it publishes the same request the Documents tray's Open in Own Journal
 * button does, on the assistant's journal topic, and never sees either journal. A document shown on a
 * card is moved, since the card beside the assistant is where a paired document usually is: one
 * document, one place. Opening writes nothing; an uncommitted edit of the document stays in the
 * knowledge base and is pending in the new window as it was on the card.
 */
public final class DocumentJournalTools {

    private final StampTools.CardLocator card;
    private final DocumentGraphTools.Pairing pairing;
    private final Supplier<UUID> journalTopic;
    private final DocumentGraphTools.Journal journal;

    /**
     * @param card         locates the IKE Document card the tool defaults to
     * @param pairing      the conversation's document, which the tool defaults to before the card's
     * @param journalTopic the journal the assistant is in, which becomes the partner; may supply null
     */
    public DocumentJournalTools(StampTools.CardLocator card, DocumentGraphTools.Pairing pairing, Supplier<UUID> journalTopic) {
        this(card, pairing, journalTopic, DocumentGraphTools.Journal.NONE);
    }

    /**
     * @param card         locates the IKE Document card the tool defaults to
     * @param pairing      the conversation's document, which the tool defaults to before the card's
     * @param journalTopic the journal the assistant is in, which becomes the partner; may supply null
     * @param journal      the documents open in that journal, among which a name is looked for first
     */
    public DocumentJournalTools(StampTools.CardLocator card, DocumentGraphTools.Pairing pairing, Supplier<UUID> journalTopic,
            DocumentGraphTools.Journal journal) {
        this.card = card;
        this.pairing = pairing;
        this.journalTopic = journalTopic;
        this.journal = journal;
    }

    /**
     * The tools to register with the Anthropic client.
     *
     * @return the tools
     */
    public List<AnthropicTool> tools() {
        return List.of(openDocumentInOwnJournal());
    }

    private AnthropicTool openDocumentInOwnJournal() {
        return new DocumentGraphTools.Tool("open_document_in_own_journal",
                "Show an IKE document in a journal of its own: a separate window on the desktop that the document fills, "
                        + "with no card frame around it and no canvas of other windows, which the person can move, resize and "
                        + "put on another screen. Every Komet window is a journal, so this is the document in its own window: "
                        + "a window of its own, a separate or independent window, a window outside the journal. Komet has "
                        + "nothing more separate than it, so when the person asks whether you can open a document in an "
                        + "independent window, the answer is yes, with this tool. "
                        + "The journal you are in becomes that journal's partner: a concept or card opened from the document "
                        + "is placed here. Use it ONLY when the person asks for it, never on your own initiative. A document "
                        + "shown on a card is moved: its card closes and the document opens in its own journal, with any "
                        + "uncommitted edit still pending there. A document already in a journal of its own is brought to "
                        + "the front, and nothing new opens. A conversation paired with the document stays paired, so the "
                        + "document tools act on it as before. Opening writes nothing, commits nothing and publishes "
                        + "nothing. list_windows says which documents are in journals of their own.",
                obj("type", "object", "properties", obj(
                        "document", strProp("The document's name, title or recorded path. Omit for the paired document, or the one document open in this journal.")),
                        "required", List.of()),
                input -> {
                    UUID topic = journalTopic.get();
                    if (topic == null) {
                        throw new IllegalStateException("The assistant is not attached to a journal yet, so no journal "
                                + "can become the document's partner. Nothing was opened.");
                    }
                    DocumentGraphTools.Opened opened = DocumentGraphTools.open(card.get(), input, pairing, journal);
                    String name = journalName(opened);
                    return ConceptProposalTools.onFxThread(() -> {
                        StampedDocumentCard showing = StampedDocumentCard.showingDocument(opened.anchor());
                        if (showing != null && showing.fillsJournal()) {
                            RevealWindowEvent.reveal(showing.fxObject());
                            return "\"" + name + "\" is already in a journal of its own; its window was brought to the "
                                    + "front. Nothing new was opened.";
                        }
                        if (showing != null) {
                            showing.closeWindow();
                        }
                        DocumentJournalBody.open(this, topic, opened.anchor(), name);
                        return (showing != null ? "Moved \"" + name + "\" from its card into" : "Opened \"" + name + "\" in")
                                + " a journal of its own, named \"" + name + "\": a separate window the document fills. "
                                + "This journal is its partner, where what is opened from the document is placed. "
                                + "Nothing was written.";
                    });
                });
    }

    /**
     * The name the new journal goes by: the document's title, else the last part of the name the tools
     * know it by, without the file's ending.
     */
    static String journalName(DocumentGraphTools.Opened opened) {
        String title = opened.document().root() == null ? null : opened.document().root().title();
        if (title != null && !title.isBlank()) {
            return title.strip();
        }
        return journalName(opened.name());
    }

    /**
     * A journal's name from the name a document goes by, when the document has no title.
     *
     * @param documentName the chooser's name for the document, or its recorded path
     * @return the last part of it, without the file's ending; {@code Document} when there is none
     */
    static String journalName(String documentName) {
        String name = documentName == null ? "" : documentName.strip();
        name = name.substring(name.lastIndexOf('/') + 1).replaceFirst("\\.adoc$", "");
        return name.isBlank() ? "Document" : name;
    }
}
