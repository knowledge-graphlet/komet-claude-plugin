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

import network.ike.komet.claude.block.Tokens;
import network.ike.komet.claude.questionnaire.QuestionnaireText;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Writes an IKE Document with one questionnaire block from a record of the NIH CDE Repository: a
 * form with the records of its elements, or one element alone. The block's lines are those of
 * {@link QuestionnaireText}. The import looks nothing up in the knowledge base, so it writes the
 * registry's lines only: the form, its elements, its sections as groups, its questions as entries
 * and its answers as choices with their codes. The topic of a question and the result an answer
 * states are the author's, added in Komet.
 *
 * <p>A question is written as an entry only when it is answered from a list. The block has no
 * entry for a text or a date, and an entry takes a number only in a unit that is a concept of the
 * knowledge base. Every question that is not written stands in a table beneath the block, and in
 * the report.
 *
 * <p>A record is text from outside, so no text of it can begin a line of the document: a title,
 * an attribute and a definition are each written on one line, a definition that would begin as an
 * AsciiDoc directive has a backslash before it, and a block that a record keeps is taken only when
 * the grammar reads every line of it.
 */
final class CdeToQuestionnaire {

    private CdeToQuestionnaire() {
    }

    /**
     * What an import gives.
     *
     * @param document the IKE Document
     * @param block    the block alone
     * @param blockId  the id of the block in the document
     * @param report   the report
     * @param origins  where the lines of the block came from in the record
     * @param kept     whether the block is the IKE Document's own, kept in the record's properties
     * @param ofFields the block as the fields of the record give it, and its id, whichever block the document has
     */
    record Result(String document, String block, String blockId, CdeExchangeReport report, Origins origins, boolean kept, Block ofFields) {

        private Result(String document, String block, String blockId, CdeExchangeReport report, Origins origins) {
            this(document, block, blockId, report, origins, false, new Block(block, blockId));
        }
    }

    /**
     * A questionnaire block.
     *
     * @param text its lines
     * @param id   its id
     */
    record Block(String text, String id) {
    }

    /**
     * Where the lines that an import writes came from in the record. The writer of stage 2 changes
     * these places when the author has changed the line.
     */
    static final class Origins {
        /** The question of each entry, by the entry's id; for one element alone the question has no place of its own. */
        final Map<String, CdeRecord.Question> entries = new LinkedHashMap<>();
        /** The section of each group, in the order the groups are written. */
        final List<CdeRecord.Section> groups = new ArrayList<>();
        /** The record of each element, by its identifier. */
        final Map<String, CdeRecord> elements = new LinkedHashMap<>();
    }

    /** The key and the source of the property that a record keeps an IKE Document's block under. */
    static final String PROPERTY_KEY = "IKE questionnaire";
    static final String PROPERTY_SOURCE = "IKE";

    /** The block of an IKE Document that a record keeps in its properties, when it keeps one. */
    static Optional<String> keptBlock(Node root) {
        for (Node property : root.list("properties")) {
            if (PROPERTY_KEY.equals(property.text("key")) && PROPERTY_SOURCE.equals(property.text("source"))) {
                return Optional.of(property.text("value"));
            }
        }
        return Optional.empty();
    }

    private static final Pattern BLOCK_ID = Pattern.compile("[A-Za-z0-9_.-]+");

    /** The ids a record has with the source IKE, in order: the id of the kept block, then the public id of its document. */
    private static List<String> keptIds(Node root) {
        List<String> ids = new ArrayList<>();
        for (Node id : root.list("ids")) {
            if (PROPERTY_SOURCE.equals(id.text("source")) && !id.text("id").isBlank()) {
                ids.add(id.text("id"));
            }
        }
        return ids;
    }

    /**
     * The id of the kept block: the first of the record's {@code ids} with the source IKE. An id
     * that could not stand in a block's header is not taken.
     */
    static Optional<String> keptBlockId(Node root) {
        return keptIds(root).stream().findFirst().filter(id -> BLOCK_ID.matcher(id).matches());
    }

    /**
     * The public id of the IKE Document the kept block came from: the second of the record's
     * {@code ids} with the source IKE, which an export in Komet writes after the block's id.
     */
    static Optional<UUID> keptDocumentId(Node root) {
        List<String> ids = keptIds(root);
        if (ids.size() < 2) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(ids.get(1)));
        } catch (IllegalArgumentException notOne) {
            return Optional.empty();
        }
    }

    /**
     * Whether a block that a record keeps can be taken into a document as it is: the grammar reads
     * every line of it. A line that is a delimiter or a header would end the block in the document,
     * so a text with one is not taken.
     */
    static boolean takes(String kept) {
        for (String line : kept.split("\n", -1)) {
            String stripped = line.strip();
            if (stripped.matches("-{2,}") || (stripped.startsWith("[") && stripped.endsWith("]"))) {
                return false;
            }
        }
        return !kept.isBlank() && !kept.contains("\r") && ExchangeBlock.read(kept).problems().isEmpty();
    }

    /** The id an import gives the block of a record: the record's name in lower case with hyphens. */
    static String blockId(CdeRecord record) {
        return slug(record.name());
    }

    /**
     * The import of a record that keeps an IKE Document's block: the document has that block
     * under its own id, and the report says where its lines are not what the record's fields give.
     */
    private static Result withKept(Result read, String kept, Optional<String> keptId) {
        CdeExchangeReport report = read.report();
        BlockDifference difference = BlockDifference.between(ExchangeBlock.read(read.block()), ExchangeBlock.read(kept));
        report.count("the block is the IKE Document's own, kept in the record's properties");
        report.count("lines of the kept block that are the author's", difference.authorLines());
        difference.changes().forEach(change -> QuestionnaireToCde.reworded(change, report));
        difference.notes().forEach(note -> report.note(note.kind(), note.item(), note.detail()));
        String id = keptId.orElse(read.blockId());
        String document = DocumentBlocks.withBlock(read.document(), 0, kept)
                .replace("[questionnaire, id=" + read.blockId() + "]\n", "[questionnaire, id=" + id + "]\n");
        return new Result(document, kept, id, report, read.origins(), true, read.ofFields());
    }

    /** How a block and a document name a record of the NIH CDE Repository: this, then the record's identifier. */
    static final String REGISTRY = "nih-cde:";

    /** The attribute of a document's header that names the record the document was made from. */
    static final String RECORD_ATTRIBUTE = "cde-record";

    /** A question with the section it stands in; the section is null directly beneath the form. */
    private record Placed(CdeRecord.Question question, CdeRecord.Section section) {
    }

    /** A row of the table of parts with no line: the part, its element, its kind of answer, and why. */
    private record Left(String part, String element, String kind, String why) {
    }

    // ---- a form ------------------------------------------------------------------------------

    /**
     * Reads a form.
     *
     * @param form     the form's record
     * @param elements the record of an element by its identifier, where it was fetched
     */
    static Result form(CdeRecord form, Function<String, Optional<CdeRecord>> elements) {
        return form(form, elements, CodeConcepts.NONE);
    }

    /**
     * Reads a form, with the names of answers that the repository hides from the knowledge base.
     *
     * @param form     the form's record
     * @param elements the record of an element by its identifier, where it was fetched
     * @param concepts finds the concept of a code
     */
    static Result form(CdeRecord form, Function<String, Optional<CdeRecord>> elements, CodeConcepts concepts) {
        return kept(fields(form, elements, concepts), form);
    }

    /** The import of a record with the block it keeps, when it keeps one that can be taken. */
    private static Result kept(Result read, CdeRecord record) {
        Optional<String> kept = keptBlock(record.root());
        if (kept.isEmpty()) {
            return read;
        }
        if (!takes(kept.get())) {
            read.report().changed("a block kept in the record's properties that is not read as a questionnaire",
                    "the document's block is written from the record's fields");
            return read;
        }
        return withKept(read, kept.get(), keptBlockId(record.root()));
    }

    /** Reads a form from the fields of its record alone, whatever block the record keeps in its properties. */
    static Result fields(CdeRecord form, Function<String, Optional<CdeRecord>> elements) {
        return fields(form, elements, CodeConcepts.NONE);
    }

    private static Result fields(CdeRecord form, Function<String, Optional<CdeRecord>> elements, CodeConcepts concepts) {
        CdeExchangeReport report = new CdeExchangeReport("form-" + form.tinyId());
        List<Placed> placed = new ArrayList<>();
        List<Left> left = new ArrayList<>();
        flatten(form.parts(), null, 0, placed, left, report);

        Map<String, String> names = new LinkedHashMap<>();
        for (Placed each : placed) {
            names.putIfAbsent(each.question().elementId(), each.question().elementName());
        }
        Map<String, CdeRecord> records = new LinkedHashMap<>();
        for (String id : names.keySet()) {
            Optional<CdeRecord> record = elements.apply(id);
            if (record.isPresent()) {
                records.put(id, record.get());
                report.count("element records read");
            } else {
                report.count("element records not found");
            }
        }
        for (Placed each : placed) {
            compare(each.question(), records.get(each.question().elementId()), report);
        }
        Origins origins = new Origins();
        String block = block(form.name(), Optional.of(REGISTRY + form.tinyId()), placed, names, records, left, report, origins, concepts);

        census(form.root(), "", FORM_PLACES, "form", report);
        Map<String, Integer> ofElements = new TreeMap<>();
        records.values().forEach(record -> tally(record.root(), "", ofElements));
        ofElements.forEach((path, values) -> report.field("elements", path, values, ELEMENT_OF_FORM_PLACES.getOrDefault(path, "")));
        return new Result(document(form, block, left), block, blockId(form), report, origins);
    }

    /** Walks the sections, keeping each question with the nearest section, and reports what a section has no line for. */
    private static void flatten(List<CdeRecord.Part> parts, CdeRecord.Section within, int depth, List<Placed> placed,
                                List<Left> left, CdeExchangeReport report) {
        for (CdeRecord.Part part : parts) {
            switch (part) {
                case CdeRecord.Section section -> {
                    report.count("sections in the record");
                    String named = section.label().isBlank() ? "a section with no label" : "\"" + section.label().strip() + "\"";
                    if (depth > 0) {
                        report.noLine("a section inside a section", named + " is written beside the section it stands in");
                    }
                    if (!section.instructions().isBlank()) {
                        report.noLine("instructions of a section", named + ": " + section.instructions());
                        left.add(new Left("Instructions of the section " + named + ": " + section.instructions().strip(), "", "",
                                "The block has no line for instructions."));
                    }
                    if (!section.node().text("repeat").isBlank()) {
                        report.noLine("a repeating section", named + ": " + section.node().text("repeat"));
                    }
                    if (!section.node().text("skipLogic", "condition").isBlank()) {
                        report.noLine("skip logic", named + ": " + section.node().text("skipLogic", "condition"));
                    }
                    flatten(section.parts(), section, depth + 1, placed, left, report);
                }
                case CdeRecord.Question question -> placed.add(new Placed(question, within));
                case CdeRecord.Other other -> {
                    report.noLine("a part that is neither a section nor a question", "elementType " + other.type());
                    left.add(new Left("A part of the kind \"" + other.type() + "\"", "", "", "The block has no line for it."));
                }
            }
        }
    }

    /** Where the form's copy of an element is not the element's own record. */
    private static void compare(CdeRecord.Question question, CdeRecord record, CdeExchangeReport report) {
        if (record == null) {
            return;
        }
        String id = REGISTRY + question.elementId();
        if (!question.elementName().equals(record.name())) {
            report.differs("the name of an element", id + ": the form has \"" + question.elementName() + "\", the element \"" + record.name() + "\"");
        }
        if (!question.datatype().equals(record.datatype())) {
            report.differs("the kind of answer", id + ": the form has " + question.datatype() + ", the element " + record.datatype());
        }
        if (!asksByName(question, record)) {
            record.questionText().filter(preferred -> !preferred.strip().equals(question.label().strip())).ifPresent(preferred ->
                    report.noLine("an element's preferred question text, where the form asks in words of its own",
                            id + ": \"" + preferred + "\"; the form asks \"" + question.label().strip() + "\""));
        }
        List<CdeRecord.Answer> copy = question.elementValues();
        List<CdeRecord.Answer> own = record.values();
        if (copy.size() != own.size()) {
            report.differs("the number of values", id + ": the form's copy has " + copy.size() + ", the element " + own.size());
        } else {
            for (int i = 0; i < copy.size(); i++) {
                if (!same(copy.get(i), own.get(i))) {
                    report.differs("a value", id + ": the form has " + show(copy.get(i)) + "; the element has " + show(own.get(i)));
                }
            }
        }
        if (question.answers().size() < copy.size()) {
            report.noLine("values of an element that the form does not offer",
                    id + ": " + (copy.size() - question.answers().size()) + " of " + copy.size());
        }
    }

    /** Whether two answers say the same: the value, the code, and the name where both show one. */
    private static boolean same(CdeRecord.Answer one, CdeRecord.Answer other) {
        String name = CdeRecord.shown(one.name()).strip();
        String otherName = CdeRecord.shown(other.name()).strip();
        boolean names = name.isEmpty() || otherName.isEmpty() || name.equals(otherName);
        return one.value().strip().equals(other.value().strip()) && names && one.codeToken().equals(other.codeToken());
    }

    private static String show(CdeRecord.Answer answer) {
        String name = CdeRecord.hidden(answer.name()) ? ", its name hidden" : answer.name().isBlank() ? "" : ", named \"" + answer.name() + "\"";
        return "\"" + answer.value() + "\"" + name + answer.codeToken().map(code -> ", " + code).orElse(", no code");
    }

    // ---- one element --------------------------------------------------------------------------

    /** Reads one element as a form of one question: its preferred question text, or its name. */
    static Result element(CdeRecord element) {
        return element(element, CodeConcepts.NONE);
    }

    /**
     * Reads one element, with the names of answers that the repository hides from the knowledge base.
     *
     * @param element  the element's record
     * @param concepts finds the concept of a code
     */
    static Result element(CdeRecord element, CodeConcepts concepts) {
        return kept(fieldsOfElement(element, concepts), element);
    }

    /** Reads one element from the fields of its record alone. */
    static Result fieldsOfElement(CdeRecord element) {
        return fieldsOfElement(element, CodeConcepts.NONE);
    }

    private static Result fieldsOfElement(CdeRecord element, CodeConcepts concepts) {
        CdeExchangeReport report = new CdeExchangeReport("de-" + element.tinyId());
        List<Node> units = element.unit().isBlank() ? List.of() : List.of(new Node.Val(element.unit(), Node.Kind.TEXT));
        CdeRecord.Question question = new CdeRecord.Question(element.questionText().orElse(element.name()), "", element.tinyId(),
                element.name(), element.datatype(), element.values(), element.values(), units, Node.NONE);
        List<Left> left = new ArrayList<>();
        Origins origins = new Origins();
        String block = block(element.name(), Optional.empty(), List.of(new Placed(question, null)),
                Map.of(element.tinyId(), element.name()), Map.of(element.tinyId(), element), left, report, origins, concepts);
        report.count("element records read");
        census(element.root(), "", ELEMENT_ALONE_PLACES, "element", report);
        return new Result(document(element, block, left), block, blockId(element), report, origins);
    }

    // ---- the block ----------------------------------------------------------------------------

    private static String block(String title, Optional<String> source, List<Placed> placed, Map<String, String> names,
                                Map<String, CdeRecord> records, List<Left> left, CdeExchangeReport report, Origins origins,
                                CodeConcepts concepts) {
        origins.elements.putAll(records);
        // each question: its choice lines, or nothing where the block has no entry for it
        List<List<String>> choices = new ArrayList<>();
        for (Placed each : placed) {
            CdeRecord.Question question = each.question();
            report.count("questions in the record");
            features(question, report);
            Optional<Left> none = noEntry(question, each.section(), asked(question, records.get(question.elementId())));
            if (none.isPresent()) {
                left.add(none.get());
                report.noLine(reason(question), "\"" + question.label().strip() + "\" " + REGISTRY + question.elementId());
                choices.add(null);
            } else {
                choices.add(choiceLines(question, report, concepts));
            }
        }
        // a list that several questions use is one named list
        Map<List<String>, List<Integer>> users = new LinkedHashMap<>();
        for (int i = 0; i < placed.size(); i++) {
            if (choices.get(i) != null) {
                users.computeIfAbsent(choices.get(i), lines -> new ArrayList<>()).add(i);
            }
        }
        Map<List<String>, String> lists = new LinkedHashMap<>();
        Set<String> listNames = new HashSet<>();
        users.forEach((lines, by) -> {
            if (by.size() > 1) {
                lists.put(lines, listName(lines, lists.size() + 1, listNames));
                report.count("lists of answers that several questions use");
            }
        });

        StringBuilder block = new StringBuilder();
        block.append("form: ").append(quote(title)).append(source.map(from -> " source=" + from).orElse("")).append('\n');
        names.forEach((id, copied) -> {
            CdeRecord record = records.get(id);
            block.append("  element: ").append(REGISTRY).append(id).append(' ').append(quote(record == null ? copied : record.name())).append('\n');
            report.count("elements declared");
            if (record != null) {
                if (!record.definition().isBlank()) {
                    block.append("    definition = ").append(quote(record.definition())).append('\n');
                }
                if (!record.steward().isBlank()) {
                    block.append("    steward = ").append(quote(record.steward())).append('\n');
                }
                if (!record.status().isBlank()) {
                    block.append("    status = ").append(quote(record.status())).append('\n');
                }
            }
        });
        lists.forEach((lines, name) -> {
            Set<String> of = new HashSet<>();
            users.get(lines).forEach(i -> of.add(placed.get(i).question().elementId()));
            block.append("  answers: ").append(name).append(of.size() == 1 ? " element=" + REGISTRY + of.iterator().next() : "").append('\n');
            lines.forEach(line -> block.append("    ").append(line).append('\n'));
            report.count("choice lines written", lines.size());
        });
        Set<String> ids = new HashSet<>();
        CdeRecord.Section group = null;
        for (int i = 0; i < placed.size(); i++) {
            List<String> lines = choices.get(i);
            if (lines == null) {
                continue;
            }
            CdeRecord.Question question = placed.get(i).question();
            CdeRecord.Section section = placed.get(i).section();
            String heading = section == null ? "" : section.label().strip();
            String indent = "  ";
            if (heading.isEmpty()) {
                group = null;
            } else {
                if (section != group) {
                    block.append("  group: ").append(quote(heading)).append('\n');
                    report.count("groups written");
                    origins.groups.add(section);
                    group = section;
                }
                indent = "    ";
            }
            String label = asked(question, records.get(question.elementId()));
            if (!label.equals(question.label().strip())) {
                report.count("questions asked in the element's preferred question text");
            }
            if (!question.label().equals(question.label().strip()) && !question.label().isBlank()) {
                report.changed("outer spaces taken off a question", "\"" + question.label() + "\"");
            }
            String id = unique(slug(question.elementName().isBlank() ? label : question.elementName()), ids);
            origins.entries.put(id, question);
            block.append(indent).append("entry: ").append(quote(label)).append(" id=").append(id)
                    .append(" element=").append(REGISTRY).append(question.elementId());
            report.count("entries written");
            if (lists.containsKey(lines)) {
                block.append(" answers=").append(lists.get(lines)).append('\n');
            } else {
                block.append('\n');
                for (String line : lines) {
                    block.append(indent).append("  ").append(line).append('\n');
                }
                report.count("choice lines written", lines.size());
            }
        }
        return block.toString();
    }

    /** Whether a form asks a question by nothing but the name of its element, as the bundles of Project 5 do. */
    private static boolean asksByName(CdeRecord.Question question, CdeRecord record) {
        String label = question.label().strip();
        return label.isEmpty() || label.equals(question.elementName().strip()) || (record != null && label.equals(record.name().strip()));
    }

    /**
     * The question of an entry: the form's label. Where the form's label is only the element's
     * name, it is the element's preferred question text, when its record has one; the name
     * itself stands on the element's line.
     */
    private static String asked(CdeRecord.Question question, CdeRecord record) {
        String label = question.label().strip();
        if (!asksByName(question, record)) {
            return label;
        }
        Optional<String> preferred = record == null ? Optional.empty()
                : record.questionText().map(String::strip).filter(text -> !text.isEmpty());
        return preferred.orElse(label.isEmpty() ? question.elementName().strip() : label);
    }

    /** What a question has that the block has no line for, whether or not the question itself is written. */
    private static void features(CdeRecord.Question question, CdeExchangeReport report) {
        Node node = question.node();
        Node asked = node.at("question");
        String named = "\"" + question.label().strip() + "\"";
        if (!question.instructions().isBlank()) {
            report.noLine("instructions of a question", named + ": " + question.instructions());
        }
        if (asked.yes("required")) {
            report.noLine("a required question", named);
        }
        if (asked.yes("multiselect")) {
            report.noLine("several answers to one question", named);
        }
        if (!node.text("skipLogic", "condition").isBlank()) {
            report.noLine("skip logic", named + ": " + node.text("skipLogic", "condition"));
        }
        if (asked.yes("invisible")) {
            report.noLine("a question that is not shown", named);
        }
        if (!asked.text("defaultAnswer").isBlank()) {
            report.noLine("a default answer", named + ": " + asked.text("defaultAnswer"));
        }
        if (!asked.at("datatypeNumber").isEmpty()) {
            report.noLine("limits of a number", named + ": " + asked.text("datatypeNumber", "minValue") + " to " + asked.text("datatypeNumber", "maxValue"));
        }
        if (!asked.at("datatypeDate").isEmpty()) {
            report.noLine("the precision of a date", named + ": " + asked.text("datatypeDate", "precision"));
        }
        if (!asked.at("datatypeText").isEmpty()) {
            report.noLine("limits of a text", named);
        }
        if (!node.list("formElements").isEmpty()) {
            report.noLine("parts beneath a question", named);
        }
    }

    /** The row for a question the block has no entry for; empty when the question is written. */
    private static Optional<Left> noEntry(CdeRecord.Question question, CdeRecord.Section section, String label) {
        String why = switch (reason(question)) {
            case "" -> "";
            case "a text answer" -> "No entry takes text.";
            case "a date" -> "No entry takes a date.";
            case "a number with no unit" -> "An entry takes a number only in a unit, and the record gives none.";
            case "a number in a unit" -> "The record's unit is a code. An entry's unit is a concept of the knowledge base, so this entry is written in Komet.";
            case "an answer list with no answers" -> "The record lists no answers.";
            default -> "No entry takes an answer of this kind.";
        };
        if (why.isEmpty()) {
            return Optional.empty();
        }
        Node asked = question.node().at("question");
        String kind = question.datatype();
        if (!asked.at("datatypeNumber").isEmpty()) {
            kind += ", " + asked.text("datatypeNumber", "minValue") + " to " + asked.text("datatypeNumber", "maxValue");
        }
        if (!question.units().isEmpty()) {
            List<String> units = new ArrayList<>();
            for (Node unit : question.units()) {
                units.add(unit instanceof Node.Val(String text, Node.Kind valueKind) ? text : (unit.text("system") + " " + unit.text("code")).strip());
            }
            kind += ", in " + String.join(" or ", units);
        }
        String within = section == null || section.label().isBlank() ? "" : " (in \"" + section.label().strip() + "\")";
        return Optional.of(new Left(label + within, REGISTRY + question.elementId(), kind, why));
    }

    /** Why the block has no entry for a question; empty when it has one. */
    private static String reason(CdeRecord.Question question) {
        return switch (question.datatype()) {
            case "Value List" -> question.answers().isEmpty() ? "an answer list with no answers" : "";
            case "Text" -> "a text answer";
            case "Date" -> "a date";
            case "Number" -> question.units().isEmpty() ? "a number with no unit" : "a number in a unit";
            default -> "an answer of the kind " + question.datatype();
        };
    }

    /** One choice line for each answer the question offers. A name that the repository hides is the knowledge base's, where it has one. */
    private static List<String> choiceLines(CdeRecord.Question question, CdeExchangeReport report, CodeConcepts concepts) {
        List<String> lines = new ArrayList<>();
        for (CdeRecord.Answer answer : question.answers()) {
            report.count("answers that the questions offer");
            Optional<String> found = concepts.hiddenName(answer);
            String label = found.orElse(answer.label());
            Optional<String> token = answer.codeToken();
            Optional<String> code = token.map(written -> written.replaceAll("\\s+", ""));
            if (token.isPresent() && !token.equals(code)) {
                report.changed("spaces taken out of a code", "\"" + label + "\": " + token.get());
            }
            if (answer.marksPrimary()) {
                report.changed("the mark (Primary) taken off a code", "\"" + label + "\": " + answer.conceptId());
            }
            answer.secondCode().ifPresent(second ->
                    report.noLine("a second code of an answer", "\"" + label + "\": " + second + " beside " + token.orElse("")));
            if (answer.hiddenFields() > 0) {
                report.count("texts of an answer hidden without sign-in", answer.hiddenFields());
                if (found.isPresent()) {
                    report.changed("the name of an answer read from this knowledge base, the repository's being hidden", "\"" + answer.value() + "\": \"" + label + "\"");
                } else if (CdeRecord.hidden(answer.name())) {
                    report.changed("the permissible value written as the label, its name being hidden", "\"" + label + "\"");
                }
            }
            String name = CdeRecord.shown(answer.name()).strip();
            if (!name.isEmpty() && !name.equals(answer.value().strip())) {
                report.noLine("a permissible value that is not its name", "value \"" + answer.value() + "\", name \"" + name + "\"");
            }
            if (code.isPresent()) {
                report.count("answers with a code");
                if (code.get().indexOf(':') != code.get().lastIndexOf(':')) {
                    report.count("answers with a code of several parts");
                }
            } else {
                report.count("answers with no code");
            }
            lines.add("choice: " + quote(label) + code.map(written -> " code=" + written).orElse(""));
        }
        return lines;
    }

    /** A list's name: its labels as one word when that is short, otherwise a number. */
    private static String listName(List<String> lines, int number, Set<String> taken) {
        StringBuilder labels = new StringBuilder();
        for (String line : lines) {
            int open = line.indexOf('"');
            int close = line.lastIndexOf('"');
            labels.append(' ').append(open >= 0 && close > open ? line.substring(open + 1, close) : "");
        }
        String word = slug(labels.toString());
        return unique(word.length() <= 32 && !"entry".equals(word) ? word : "answers-" + number, taken);
    }

    // ---- the document -------------------------------------------------------------------------

    private static String document(CdeRecord record, String block, List<Left> left) {
        StringBuilder document = new StringBuilder();
        document.append("= ").append(oneLine(record.name())).append('\n');
        document.append(':').append(RECORD_ATTRIBUTE).append(": ").append(REGISTRY).append(oneLine(record.tinyId())).append('\n');
        if (!record.steward().isBlank()) {
            document.append(":cde-steward: ").append(oneLine(record.steward())).append('\n');
        }
        if (!record.status().isBlank()) {
            document.append(":cde-status: ").append(oneLine(record.status())).append('\n');
        }
        record.updated().ifPresent(updated -> document.append(":cde-record-updated: ").append(updated).append('\n'));
        document.append('\n');
        if (!record.definition().isBlank() && !record.definition().strip().equals(record.name().strip())) {
            document.append(paragraph(record.definition())).append("\n\n");
        }
        document.append("[questionnaire, id=").append(blockId(record)).append("]\n----\n").append(block).append("----\n");
        if (!left.isEmpty()) {
            document.append("\n.Parts of the record that the form above has no line for\n");
            document.append("[cols=\"4,2,2,4\", options=\"header\"]\n|===\n");
            document.append("| Part | Element | Kind of answer | Why it is not in the form\n");
            for (Left row : left) {
                document.append('\n');
                for (String cell : List.of(row.part(), row.element(), row.kind(), row.why())) {
                    document.append("| ").append(cell.replace("|", "\\|").replace("\n", " ")).append('\n');
                }
            }
            document.append("|===\n");
        }
        return document.toString();
    }

    // ---- where each field of a record goes ----------------------------------------------------

    private static final String READ = "read: decides how the record is written";

    private static final Map<String, String> FORM_PLACES = Map.ofEntries(
            Map.entry("/tinyId", "block: form, source=; document: attribute cde-record"),
            Map.entry("/designations/designation (the first)", "block: form, its title; document: title"),
            Map.entry("/definitions/definition (the first)", "document: the paragraph under the title"),
            Map.entry("/stewardOrg/name", "document: attribute cde-steward"),
            Map.entry("/registrationState/registrationStatus", "document: attribute cde-status"),
            Map.entry("/nihEndorsed", "document: attribute cde-status"),
            Map.entry("/updated", "document: attribute cde-record-updated"),
            Map.entry("/elementType", READ),
            Map.entry("/formElements[section]/elementType", READ),
            Map.entry("/formElements[section]/label", "block: group, its title"),
            Map.entry("/formElements[section]/instructions/value", "document: the table of parts with no line"),
            Map.entry("/formElements[question]/elementType", READ),
            Map.entry("/formElements[question]/label", "block: entry, its question; or document: the table of parts with no line"),
            Map.entry("/formElements[question]/question/cde/tinyId", "block: entry, element=; block: element"),
            Map.entry("/formElements[question]/question/cde/name", "block: entry, id="),
            Map.entry("/formElements[question]/question/datatype", READ),
            Map.entry("/formElements[question]/question/datatypeNumber/minValue", "document: the table of parts with no line"),
            Map.entry("/formElements[question]/question/datatypeNumber/maxValue", "document: the table of parts with no line"),
            Map.entry("/formElements[question]/question/answers/permissibleValue", "block: choice, its label"),
            Map.entry("/formElements[question]/question/answers/valueMeaningName", "block: choice, its label"),
            Map.entry("/formElements[question]/question/answers/valueMeaningCode", "block: choice, code="),
            Map.entry("/formElements[question]/question/answers/codeSystemName", "block: choice, code="),
            Map.entry("/formElements[question]/question/answers/conceptId", "block: choice, code=, where it is the same code or the only one"),
            Map.entry("/formElements[question]/question/answers/conceptSource", "block: choice, code=, where it is the same code or the only one"));

    private static final Map<String, String> ELEMENT_OF_FORM_PLACES = Map.ofEntries(
            Map.entry("/tinyId", "block: element, its reference"),
            Map.entry("/designations/designation (the first)", "block: element, its name"),
            Map.entry("/designations/designation (the preferred question text)", "block: entry, its question, where the form asks by the element's name"),
            Map.entry("/definitions/definition (the first)", "block: element, definition ="),
            Map.entry("/stewardOrg/name", "block: element, steward ="),
            Map.entry("/registrationState/registrationStatus", "block: element, status ="),
            Map.entry("/nihEndorsed", "block: element, status ="),
            Map.entry("/elementType", READ));

    private static final Map<String, String> ELEMENT_ALONE_PLACES = Map.ofEntries(
            Map.entry("/tinyId", "block: element, its reference; entry, element=; document: attribute cde-record"),
            Map.entry("/designations/designation (the first)", "block: form, its title; element, its name; entry, id="),
            Map.entry("/designations/designation (the preferred question text)", "block: entry, its question"),
            Map.entry("/definitions/definition (the first)", "block: element, definition ="),
            Map.entry("/stewardOrg/name", "block: element, steward ="),
            Map.entry("/registrationState/registrationStatus", "block: element, status ="),
            Map.entry("/nihEndorsed", "block: element, status ="),
            Map.entry("/updated", "document: attribute cde-record-updated"),
            Map.entry("/elementType", READ),
            Map.entry("/valueDomain/datatype", READ),
            Map.entry("/valueDomain/uom", "document: the table of parts with no line"),
            Map.entry("/valueDomain/permissibleValues/permissibleValue", "block: choice, its label"),
            Map.entry("/valueDomain/permissibleValues/valueMeaningName", "block: choice, its label"),
            Map.entry("/valueDomain/permissibleValues/valueMeaningCode", "block: choice, code="),
            Map.entry("/valueDomain/permissibleValues/codeSystemName", "block: choice, code="),
            Map.entry("/valueDomain/permissibleValues/conceptId", "block: choice, code=, where it is the same code or the only one"),
            Map.entry("/valueDomain/permissibleValues/conceptSource", "block: choice, code=, where it is the same code or the only one"));

    private static void census(Node root, String path, Map<String, String> places, String of, CdeExchangeReport report) {
        Map<String, Integer> values = new TreeMap<>();
        tally(root, path, values);
        values.forEach((at, count) -> report.field(of, at, count, places.getOrDefault(at, "")));
    }

    /**
     * Counts the values of a record by path. The places in lists are left out; a part of a form
     * is counted under its kind whatever section it stands in; and the first name and the first
     * definition are counted apart from the others, because only they are written.
     */
    private static void tally(Node node, String path, Map<String, Integer> into) {
        switch (node) {
            case Node.Val value -> {
                if (!value.isEmpty()) {
                    into.merge(path, 1, Integer::sum);
                }
            }
            case Node.Arr(List<Node> items) -> {
                boolean firstMatters = path.equals("/designations") || path.equals("/definitions");
                for (int i = 0; i < items.size(); i++) {
                    Node item = items.get(i);
                    if (firstMatters && item instanceof Node.Obj(Map<String, Node> fields)) {
                        String field = path.equals("/designations") ? "designation" : "definition";
                        boolean preferred = item.list("tags").stream().anyMatch(tag -> "Preferred Question Text".equals(tag.text()));
                        String which = i == 0 ? " (the first)" : preferred ? " (the preferred question text)" : " (another)";
                        fields.forEach((name, value) -> tally(value, path + "/" + name + (name.equals(field) ? which : ""), into));
                    } else {
                        tally(item, path, into);
                    }
                }
            }
            case Node.Obj(Map<String, Node> fields) -> fields.forEach((name, value) -> {
                if (name.equals("formElements")) {
                    for (Node item : value.list()) {
                        tally(item, "/formElements[" + item.text("elementType") + "]", into);
                    }
                } else {
                    tally(value, path + "/" + name, into);
                }
            });
        }
    }

    // ---- words --------------------------------------------------------------------------------

    /** A text between quotation marks, as {@link Tokens#quote(String)} writes it, with no carriage return. */
    static String quote(String text) {
        return Tokens.quote(text.replace("\r", ""));
    }

    /** A name made from a label, as {@link QuestionnaireText#slug(String)} makes it. */
    static String slug(String label) {
        return QuestionnaireText.slug(label);
    }

    /** A text of a record on one line: each run of line breaks and spaces around them is one space. */
    static String oneLine(String text) {
        return text.strip().replaceAll("\\s*[\\r\\n]+\\s*", " ");
    }

    private static final Pattern BEGINS_A_BLOCK = Pattern.compile("^(?:[A-Za-z]+::|=+ |\\[|\\.[^ .]|\\||/{2,}|[-*+=_.]{2,}$|[-*.] |\\d+\\. |:[A-Za-z0-9_-]+:).*");

    /**
     * A text of a record as one paragraph of a document, on one line. A text that AsciiDoc would
     * read as something other than a paragraph, as a directive or the start of a block, has the
     * attribute {@code {empty}} before it, which writes nothing and makes the line a paragraph.
     */
    static String paragraph(String text) {
        String line = oneLine(text);
        return BEGINS_A_BLOCK.matcher(line).matches() ? "{empty}" + line : line;
    }

    private static String unique(String name, Set<String> taken) {
        String unique = name;
        for (int n = 2; !taken.add(unique); n++) {
            unique = name + "-" + n;
        }
        return unique;
    }
}
