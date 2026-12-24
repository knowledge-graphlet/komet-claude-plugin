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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * Writes the record of the NIH CDE Repository that an IKE Document was made from. The writer
 * starts from the record as received and adds only what the author added in the document's
 * questionnaire block.
 *
 * <ul>
 *   <li>The fields of the registry are written as received. A line that an import writes from a
 *       field, and that the document has in other words, is a {@code reworded} row of the report:
 *       a name, a definition, a steward, a status, a question, the title of a group, the label or
 *       the code of an answer. The author's words stay in the block.</li>
 *   <li>Everything else the author did has no place in a record: the topic of a question, the
 *       result an answer states, a further statement, an entry or a choice of the author's own.
 *       When the document's block is not the one the import wrote, the block's
 *       text is kept whole in one entry of the record's {@code properties}, with the key
 *       {@value CdeToQuestionnaire#PROPERTY_KEY} and the source
 *       {@value CdeToQuestionnaire#PROPERTY_SOURCE}. The block's id is one entry of the record's
 *       {@code ids} with the same source, and the public id of the document is the entry after
 *       it. An import of that record gives the document the same block under the same id.</li>
 *   <li>A part of the record that the document does not have is written as received, and is a
 *       {@code not-in-document} row.</li>
 * </ul>
 * A document with no edit therefore gives the record back as it was received. The export of a
 * form changes no element's record.
 */
final class QuestionnaireToCde {

    private QuestionnaireToCde() {
    }

    /**
     * What an export gives.
     *
     * @param record   the record the document was made from, as it is written
     * @param property whether the block's text is kept in the record's properties
     * @param report   the report
     */
    record Result(CdeRecord record, boolean property, CdeExchangeReport report) {
    }

    /**
     * Writes the record of one questionnaire block.
     *
     * @param block      the text of the document's block
     * @param blockId    the id of the block in the document
     * @param documentId the public id of the document; empty for a document that has none
     * @param received   the record the block was made from, a form or an element
     * @param elements   the record of an element by its identifier, as received
     * @param written    the block that the import wrote from the fields of the record, and its id, where it was kept;
     *                   without it the document is compared with what those fields give now
     * @return the record as it is written, and the report
     * @throws IllegalArgumentException when the block cannot be read, or names another record as its source
     */
    static Result export(String block, String blockId, Optional<UUID> documentId, CdeRecord received,
                         Function<String, Optional<CdeRecord>> elements, Optional<CdeToQuestionnaire.Block> written) {
        boolean form = received.kind() == CdeRecord.Kind.FORM;
        CdeExchangeReport report = new CdeExchangeReport((form ? "form-" : "de-") + received.tinyId());
        ExchangeBlock.Block document = ExchangeBlock.read(block);
        String named = form ? CdeToQuestionnaire.REGISTRY + received.tinyId() : "";
        if (!document.problems().isEmpty()) {
            throw new IllegalArgumentException("the block cannot be read: " + document.problems().getFirst());
        }
        if (form && !named.equals(document.source())) {
            throw new IllegalArgumentException("the block names " + (document.source().isEmpty() ? "no source" : document.source())
                    + ", and the record is " + named);
        }

        // every change is made in a copy; the record as received is not touched
        CdeRecord copy = copy(received);
        CdeToQuestionnaire.Block imported = written.orElseGet(
                () -> (form ? CdeToQuestionnaire.fields(copy, elements) : CdeToQuestionnaire.fieldsOfElement(copy)).ofFields());

        BlockDifference difference = BlockDifference.between(ExchangeBlock.read(imported.text()), document);
        report.count("lines of the document's block", lines(block));
        report.count("lines that are the author's", difference.authorLines());
        report.count("texts of the registry that the document has as received", difference.same());
        difference.notes().forEach(note -> report.note(note.kind(), note.item(), note.detail()));
        difference.changes().forEach(change -> reworded(change, report));

        // the block is kept in the record only when it is not the one the import wrote, text and id
        boolean property = !imported.text().equals(block) || !imported.id().equals(blockId);
        if (imported.text().equals(block) && property) {
            report.count("the block kept for its id alone, which is not the one an import gives");
        }
        boolean had = CdeToQuestionnaire.keptBlock(copy.root()).isPresent();
        if (property) {
            keep(copy.root(), block, blockId, documentId);
            report.count(had ? "the block kept in the record's properties, in place of the one it had" : "the block kept in the record's properties");
        } else {
            if (had) {
                drop(copy.root());
                report.count("the kept block taken out of the record's properties, an import writing the same block without it");
            }
            report.count("the document's block is the one the import wrote, so no property is written");
        }
        return new Result(copy, property, report);
    }

    private static CdeRecord copy(CdeRecord record) {
        return new CdeRecord(record.kind(), record.format(), record.root().copy(), record.unknownLists());
    }

    private static int lines(String text) {
        return (int) text.lines().filter(line -> !line.isBlank()).count();
    }

    // ---- one change -----------------------------------------------------------------------------

    /** A text of the registry that the document has in other words: reported, and the field written as received. */
    static void reworded(BlockDifference.Change change, CdeExchangeReport report) {
        String words = "the record has \"" + change.from() + "\", the document \"" + change.to() + "\"";
        switch (change) {
            case BlockDifference.FormTitle title -> report.note("reworded", "the title of the form", words);
            case BlockDifference.ElementText text -> report.note("reworded", "the " + text.what() + " of an element", text.reference() + ": " + words);
            case BlockDifference.GroupTitle title -> report.note("reworded", "the title of a group", words);
            case BlockDifference.EntryQuestion question -> report.note("reworded", "the question of an entry", "entry " + question.entry() + ": " + words);
            case BlockDifference.ChoiceLabel label -> report.note("reworded", "the label of a choice", "entry " + label.entry() + ": " + words);
            case BlockDifference.ChoiceCode code -> report.note("reworded", "the code of a choice", "entry " + code.entry() + ": " + words);
        }
    }

    /** Sets a text of an object. */
    private static void set(Node object, String field, String text) {
        if (!(object instanceof Node.Obj(Map<String, Node> fields))) {
            throw new IllegalStateException("no place for " + field);
        }
        fields.put(field, new Node.Val(text, Node.Kind.TEXT));
    }

    /**
     * Puts the block's text into the record's properties, and the block's id and the document's
     * public id into its ids, each in place of what was kept before. The ids with the source IKE
     * stand together and in that order, so an import tells them apart by their place.
     */
    private static void keep(Node root, String block, String blockId, Optional<UUID> documentId) {
        Map<String, Node> fields = ((Node.Obj) root).fields();
        boolean kept = false;
        for (Node property : root.list("properties")) {
            if (CdeToQuestionnaire.PROPERTY_KEY.equals(property.text("key")) && CdeToQuestionnaire.PROPERTY_SOURCE.equals(property.text("source"))) {
                set(property, "value", block);
                kept = true;
            }
        }
        if (!kept) {
            Map<String, Node> property = new LinkedHashMap<>();
            property.put("key", new Node.Val(CdeToQuestionnaire.PROPERTY_KEY, Node.Kind.TEXT));
            property.put("value", new Node.Val(block, Node.Kind.TEXT));
            property.put("source", new Node.Val(CdeToQuestionnaire.PROPERTY_SOURCE, Node.Kind.TEXT));
            // a record with no properties gets the list where NLM's records have it: after the classification
            add(fields, "properties", new Node.Obj(property),
                    fields.containsKey("classification") ? "classification" : fields.containsKey("registrationState") ? "registrationState" : "");
        }
        if (fields.get("ids") instanceof Node.Arr(List<Node> items)) {
            items.removeIf(id -> CdeToQuestionnaire.PROPERTY_SOURCE.equals(id.text("source")));
        }
        add(fields, "ids", id(blockId), "properties");
        documentId.ifPresent(document -> add(fields, "ids", id(document.toString()), "properties"));
    }

    private static Node id(String id) {
        Map<String, Node> fields = new LinkedHashMap<>();
        fields.put("source", new Node.Val(CdeToQuestionnaire.PROPERTY_SOURCE, Node.Kind.TEXT));
        fields.put("id", new Node.Val(id, Node.Kind.TEXT));
        return new Node.Obj(fields);
    }

    /** Adds an item to a list of a record; a record with no such list gets it after the field named. */
    private static void add(Map<String, Node> fields, String list, Node item, String after) {
        if (fields.get(list) instanceof Node.Arr(List<Node> items)) {
            items.add(item);
            return;
        }
        List<Node> items = new ArrayList<>();
        items.add(item);
        Map<String, Node> ordered = new LinkedHashMap<>();
        fields.forEach((name, value) -> {
            if (!name.equals(list)) {
                ordered.put(name, value);
            }
            if (name.equals(after)) {
                ordered.put(list, new Node.Arr(items));
            }
        });
        ordered.putIfAbsent(list, new Node.Arr(items));
        fields.clear();
        fields.putAll(ordered);
    }

    /** Takes a kept block and its id out of a record. A list that was not in the record as received is taken out with them. */
    static void drop(Node root) {
        Map<String, Node> fields = ((Node.Obj) root).fields();
        if (fields.get("properties") instanceof Node.Arr(List<Node> items)) {
            items.removeIf(property -> CdeToQuestionnaire.PROPERTY_KEY.equals(property.text("key"))
                    && CdeToQuestionnaire.PROPERTY_SOURCE.equals(property.text("source")));
            if (items.isEmpty()) {
                fields.remove("properties");
            }
        }
        if (fields.get("ids") instanceof Node.Arr(List<Node> items)) {
            items.removeIf(id -> CdeToQuestionnaire.PROPERTY_SOURCE.equals(id.text("source")));
        }
    }
}
