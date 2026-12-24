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
package network.ike.komet.claude.questionnaire.exchange;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Compares the block that an import writes from a record with the block of an IKE Document that
 * was made from that record and then edited.
 *
 * <p>The lines of the two are paired, and only where the pair is certain.
 * <ul>
 *   <li>An element with the element of the same reference.</li>
 *   <li>An entry with the entry of the same id and element; or else with an entry of the same
 *       element that asks the same question.</li>
 *   <li>A choice with the choice at the same place, where the two entries have as many choices;
 *       or else with the choice of the same label or code.</li>
 *   <li>A group with the group of the same title; or else with the group whose entries are the
 *       pairs of its own, all of them.</li>
 * </ul>
 * A paired line whose text differs is a {@link Change}: the document has a text of the registry
 * in other words. A line of the document with no pair is the author's own, and a line of the
 * record with no pair is a part of the record that the document does not have. Those two are
 * {@link Note}s. Nothing here changes a record.
 */
final class BlockDifference {

    /** A text of the registry that the document has in other words. The places are those of the record's block. */
    sealed interface Change permits FormTitle, ElementText, GroupTitle, EntryQuestion, ChoiceLabel, ChoiceCode {
        String from();

        String to();
    }

    record FormTitle(String from, String to) implements Change {
    }

    /** @param what name, definition, steward or status; {@code from} is empty where the record's block has no such line */
    record ElementText(String reference, String what, String from, String to) implements Change {
    }

    /** @param group the place of the group among the groups of the record's block */
    record GroupTitle(int group, String from, String to) implements Change {
    }

    /** @param entry the id of the entry in the record's block */
    record EntryQuestion(String entry, String from, String to) implements Change {
    }

    /** @param choice the place of the choice among the answers of the entry */
    record ChoiceLabel(String entry, int choice, String from, String to) implements Change {
    }

    record ChoiceCode(String entry, int choice, String from, String to) implements Change {
    }

    /** A part with no pair: the kind is {@code author} or {@code not-in-document}. */
    record Note(String kind, String item, String detail) {
    }

    private final List<Change> changes = new ArrayList<>();
    private final List<Note> notes = new ArrayList<>();
    private int same;
    private int authorLines;

    private BlockDifference() {
    }

    List<Change> changes() {
        return changes;
    }

    List<Note> notes() {
        return notes;
    }

    /** How many paired texts are the same in both. */
    int same() {
        return same;
    }

    /** How many lines of the document are the author's: lines an import does not write. */
    int authorLines() {
        return authorLines;
    }

    /**
     * Compares two blocks.
     *
     * @param record   the block an import writes from the record
     * @param document the block of the IKE Document
     */
    static BlockDifference between(ExchangeBlock.Block record, ExchangeBlock.Block document) {
        BlockDifference difference = new BlockDifference();
        difference.authorLines = document.authorLineCount();
        document.authorLines().forEach((word, lines) -> difference.notes.add(new Note("author", "lines of the author's: " + word, lines + " lines")));
        difference.text(new FormTitle(record.title(), document.title()));
        difference.elements(record, document);
        difference.entries(record, document);
        return difference;
    }

    private void text(Change change) {
        if (Objects.equals(change.from(), change.to())) {
            same++;
        } else {
            changes.add(change);
        }
    }

    private void elements(ExchangeBlock.Block record, ExchangeBlock.Block document) {
        document.elements().forEach((reference, written) -> {
            ExchangeBlock.Element received = record.elements().get(reference);
            if (received == null) {
                notes.add(new Note("author", "an element the document declares that the record's form does not ask", reference + " \"" + written.name() + "\""));
                return;
            }
            text(new ElementText(reference, "name", received.name(), written.name()));
            fact(reference, "definition", received.definition(), written.definition());
            fact(reference, "steward", received.steward(), written.steward());
            fact(reference, "status", received.status(), written.status());
        });
        record.elements().forEach((reference, received) -> {
            if (!document.elements().containsKey(reference)) {
                notes.add(new Note("not-in-document", "an element line", reference + " \"" + received.name() + "\""));
            }
        });
    }

    private void fact(String reference, String what, String received, String written) {
        if (written == null) {
            if (received != null) {
                notes.add(new Note("not-in-document", "the " + what + " of an element", reference));
            }
            return;
        }
        text(new ElementText(reference, what, received == null ? "" : received, written));
    }

    private void entries(ExchangeBlock.Block record, ExchangeBlock.Block document) {
        // pair the entries: the same id and element first, then the same element and question
        Map<ExchangeBlock.Entry, ExchangeBlock.Entry> pairs = new IdentityHashMap<>();
        Set<ExchangeBlock.Entry> taken = new HashSet<>();
        Map<String, ExchangeBlock.Entry> byId = new HashMap<>();
        record.entries().forEach(entry -> byId.putIfAbsent(entry.id(), entry));
        for (ExchangeBlock.Entry written : document.entries()) {
            ExchangeBlock.Entry received = byId.get(written.id());
            if (received != null && !written.id().isEmpty() && received.element().equals(written.element()) && taken.add(received)) {
                pairs.put(written, received);
            }
        }
        for (ExchangeBlock.Entry written : document.entries()) {
            if (pairs.containsKey(written) || written.own() || written.element().isEmpty()) {
                continue;
            }
            for (ExchangeBlock.Entry received : record.entries()) {
                if (received.element().equals(written.element()) && received.question().equals(written.question())
                        && !taken.contains(received)) {
                    taken.add(received);
                    pairs.put(written, received);
                    break;
                }
            }
        }

        Set<String> listsCompared = new HashSet<>();
        for (ExchangeBlock.Entry written : document.entries()) {
            ExchangeBlock.Entry received = pairs.get(written);
            if (received == null) {
                notes.add(new Note("author", "an entry of the author's", "\"" + written.question() + "\" id=" + written.id()
                        + (written.element().isEmpty() ? "" : " element=" + written.element())));
                continue;
            }
            text(new EntryQuestion(received.id(), received.question(), written.question()));
            boolean again = !written.answers().isEmpty() && !received.answers().isEmpty()
                    && !listsCompared.add(received.answers() + "\n" + written.answers());
            choices(received, received.choices(), written.choices(), !again);
        }
        for (ExchangeBlock.Entry received : record.entries()) {
            if (!taken.contains(received)) {
                notes.add(new Note("not-in-document", "a question that the record's block has as an entry",
                        "\"" + received.question() + "\" id=" + received.id() + " element=" + received.element()));
            }
        }

        // a group of the document is the record's group of the same title, or else the one whose entries are its own, all of them
        Map<ExchangeBlock.Group, ExchangeBlock.Group> groups = new IdentityHashMap<>();
        Set<ExchangeBlock.Group> groupsTaken = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        for (ExchangeBlock.Group written : document.groups()) {
            for (ExchangeBlock.Group candidate : record.groups()) {
                if (candidate.title().equals(written.title()) && groupsTaken.add(candidate)) {
                    groups.put(written, candidate);
                    break;
                }
            }
        }
        for (ExchangeBlock.Group written : document.groups()) {
            if (groups.containsKey(written)) {
                continue;
            }
            for (ExchangeBlock.Group candidate : record.groups()) {
                if (!groupsTaken.contains(candidate) && sameEntries(record, candidate, document, written, pairs)) {
                    groupsTaken.add(candidate);
                    groups.put(written, candidate);
                    break;
                }
            }
        }
        for (ExchangeBlock.Group written : document.groups()) {
            ExchangeBlock.Group received = groups.get(written);
            if (received == null) {
                notes.add(new Note("author", "a group of the author's", "\"" + written.title() + "\""));
            } else {
                text(new GroupTitle(indexOfIdentity(record.groups(), received), received.title(), written.title()));
            }
        }
        for (ExchangeBlock.Group received : record.groups()) {
            if (!groupsTaken.contains(received)) {
                notes.add(new Note("not-in-document", "a group", "\"" + received.title() + "\""));
            }
        }
    }

    /** Whether every entry of one group is paired with an entry of the other, both ways, and there is at least one. */
    private static boolean sameEntries(ExchangeBlock.Block record, ExchangeBlock.Group received, ExchangeBlock.Block document, ExchangeBlock.Group written,
                                       Map<ExchangeBlock.Entry, ExchangeBlock.Entry> pairs) {
        int inWritten = 0;
        for (ExchangeBlock.Entry entry : document.entries()) {
            if (entry.group() == written) {
                ExchangeBlock.Entry pair = pairs.get(entry);
                if (pair == null || pair.group() != received) {
                    return false;
                }
                inWritten++;
            }
        }
        int inReceived = 0;
        for (ExchangeBlock.Entry entry : record.entries()) {
            if (entry.group() == received) {
                inReceived++;
            }
        }
        return inWritten > 0 && inWritten == inReceived;
    }

    private void choices(ExchangeBlock.Entry entry, List<ExchangeBlock.Choice> received, List<ExchangeBlock.Choice> written, boolean withNotes) {
        int[] pair = new int[written.size()];
        java.util.Arrays.fill(pair, -1);
        boolean[] taken = new boolean[received.size()];
        if (received.size() == written.size()) {
            for (int i = 0; i < pair.length; i++) {
                pair[i] = i;
                taken[i] = true;
            }
        } else {
            // the same label and code, then the same label, then the same code
            for (int pass = 0; pass < 3; pass++) {
                for (int i = 0; i < written.size(); i++) {
                    if (pair[i] >= 0) {
                        continue;
                    }
                    for (int j = 0; j < received.size(); j++) {
                        if (taken[j]) {
                            continue;
                        }
                        boolean label = received.get(j).label().equals(written.get(i).label());
                        boolean code = received.get(j).code().equals(written.get(i).code());
                        boolean match = switch (pass) {
                            case 0 -> label && code;
                            case 1 -> label;
                            default -> code && !written.get(i).code().isEmpty();
                        };
                        if (match) {
                            pair[i] = j;
                            taken[j] = true;
                            break;
                        }
                    }
                }
            }
        }
        for (int i = 0; i < written.size(); i++) {
            if (pair[i] < 0) {
                if (withNotes) {
                    notes.add(new Note("author", "a choice of the author's", "\"" + written.get(i).label() + "\" beneath the entry " + entry.id()));
                }
                continue;
            }
            text(new ChoiceLabel(entry.id(), pair[i], received.get(pair[i]).label(), written.get(i).label()));
            text(new ChoiceCode(entry.id(), pair[i], received.get(pair[i]).code(), written.get(i).code()));
        }
        for (int j = 0; j < received.size(); j++) {
            if (!taken[j] && withNotes) {
                notes.add(new Note("not-in-document", "an answer that the record's block offers", "\"" + received.get(j).label() + "\" beneath the entry " + entry.id()));
            }
        }
    }

    private static int indexOfIdentity(List<ExchangeBlock.Group> groups, ExchangeBlock.Group group) {
        for (int i = 0; i < groups.size(); i++) {
            if (groups.get(i) == group) {
                return i;
            }
        }
        return -1;
    }
}
