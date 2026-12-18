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
package network.ike.komet.claude.questionnaire;

import network.ike.komet.claude.anf.AnfFeedback;
import network.ike.komet.claude.block.BlockLines;
import network.ike.komet.claude.block.Tokens;
import network.ike.komet.claude.decision.DecisionTreeFeedback;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * A {@code questionnaire} block's text, read into the form it defines and the answers it holds
 * (ike-lab-documents topic {@code dev-explication-plan-forms}, parts 14 and 15; a first slice).
 * The block's text is the canonical form, as an {@code anf} block's is: the form's entries and
 * the answers a person gave are lines of it, and the ANF statements the answers state are derived
 * from it ({@link QuestionnaireWrites}).
 *
 * <h2>Grammar</h2>
 * The lines are those of {@link BlockLines}: {@code word: head attr=value} declares a part of the
 * form, {@code word = value} a value of the part above it.
 * <pre>
 * form: "title" source=registry:id type=performance
 *   element: registry:id "its name in the registry"      a data element the form uses, and what its record says
 *     definition = "what the element is"
 *     steward = "who keeps it"
 *     status = "where it stands in the registry"
 *   subject_of_information = k:Key[label] &#64;id=…       a field every statement of the form has
 *   answers: name element=registry:id                    a list of choices several entries share
 *     choice: "label" code=System:code
 *       result = [1,1] k:Presence[presence] &#64;id=…     what choosing it adds to the statement
 *   group: "what its entries are asked under" element=registry:id
 *     timing = [-5,0] k:Day[day] &#64;id=…                a field every statement of the group has
 *     entry: "question" id=name element=registry:id code=System:code answers=name
 *       topic = k:Key[label] &#64;id=…                    a field of this entry's statement
 *       answer = "label"                                 the answer a person gave
 *     entry: "question" id=name
 *       topic = k:Key[label] &#64;id=…
 *       unit = k:Key[label] &#64;id=…                     the entry takes a number, in this unit
 *       answer = 72.5
 * </pre>
 * A field is a line of an {@code anf} block, written with {@code =} in place of {@code ::}, and
 * is carried into the statement as written. A level's fields replace the fields of the same word
 * from the levels above it: the form's, then the group's, then the entry's, then the chosen
 * choice's.
 *
 * <h2>What an answer states</h2>
 * An answered entry states one ANF statement when its fields, with those of the choice, name a
 * topic. A choice with no fields states nothing: the answer stays in the block's text, and no
 * statement is written for it. A number states the result {@code [n,n]} in the entry's unit.
 *
 * <p>Reading is string work with no store: whether an identifier is in the knowledge base is the
 * writer's to say. A line the grammar does not know is a problem, reported and never thrown.
 */
public final class QuestionnaireText {

    /** The block's style. */
    public static final String STYLE = "questionnaire";

    private QuestionnaireText() {
    }

    /** The words that declare a part of a form. */
    public enum Part {
        /** The form, the block's one root. */
        FORM,
        /** A data element the form uses, declared once with what its record says. */
        ELEMENT,
        /** Entries asked under one heading, which may fix fields for them. */
        GROUP,
        /** One question. */
        ENTRY,
        /** A named list of choices. */
        ANSWERS,
        /** One permissible answer. */
        CHOICE;

        /** @return the word as the block writes it */
        public String word() {
            return name().toLowerCase(Locale.ROOT);
        }

        static Optional<Part> of(String word) {
            for (Part part : values()) {
                if (part.word().equals(word)) {
                    return Optional.of(part);
                }
            }
            return Optional.empty();
        }
    }

    /** The value lines of an entry that are not fields of its statement. */
    public enum EntryValue {
        /** The answer a person gave. */
        ANSWER,
        /** The unit of an entry that takes a number. */
        UNIT;

        /** @return the word as the block writes it */
        public String word() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** What a form says of a data element it uses, from the element's record in its registry. */
    public enum ElementFact {
        /** What the element is, as its record defines it. */
        DEFINITION("Definition"),
        /** Who keeps the element. */
        STEWARD("Steward"),
        /** Where the element stands in its registry. */
        STATUS("Status");

        private final String label;

        ElementFact(String label) {
            this.label = label;
        }

        /** @return the word as the block writes it */
        public String word() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** @return the fact's name, as a person reads it */
        public String label() {
            return label;
        }

        static Optional<ElementFact> of(String word) {
            for (ElementFact fact : values()) {
                if (fact.word().equals(word)) {
                    return Optional.of(fact);
                }
            }
            return Optional.empty();
        }
    }

    /**
     * A data element the form uses, as the form declares it.
     *
     * @param reference the element in its registry, as {@code nih-cde:OuzUhJWlcv}
     * @param name      the element's name in its registry; empty when the form gives none
     * @param facts     what the form says of it, in the order written
     */
    public record Element(String reference, String name, Map<ElementFact, String> facts) {
        /** Copies the facts, keeping their order. */
        public Element {
            facts = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(facts));
        }
    }

    /** The kinds of ANF statement a form may state. */
    public enum StatementType {
        /** Something done or observed. */
        PERFORMANCE,
        /** Something asked for. */
        REQUEST;

        /** @return the type as an {@code anf} block's attribute line writes it */
        public String word() {
            return name().toLowerCase(Locale.ROOT);
        }

        static Optional<StatementType> of(String word) {
            for (StatementType type : values()) {
                if (type.word().equals(word)) {
                    return Optional.of(type);
                }
            }
            return Optional.empty();
        }
    }

    /**
     * One field of an ANF statement, as a line of the block writes it.
     *
     * @param word  the field's word, as {@code topic} or {@code result}
     * @param value its value, as written
     */
    public record Field(String word, String value) {
    }

    /**
     * One permissible answer.
     *
     * @param label  what the person reads and chooses
     * @param code   the code its steward gave it, as {@code LOINC:LA33-6}; empty when it has none
     * @param states the fields choosing it adds to the entry's statement; empty when it states nothing
     */
    public record Choice(String label, Optional<String> code, List<Field> states) {
        /** Copies the fields. */
        public Choice {
            states = List.copyOf(states);
        }
    }

    /** How an entry is answered. */
    public sealed interface Answering permits Choices, Quantity {
    }

    /**
     * An entry answered by choosing one of a list.
     *
     * @param list    the name of the shared list the choices come from; empty when they are the entry's own
     * @param element the data element the shared list is the permissible values of; empty when none is named
     * @param choices the choices, in order
     */
    public record Choices(Optional<String> list, Optional<String> element, List<Choice> choices) implements Answering {
        /** Copies the choices. */
        public Choices {
            choices = List.copyOf(choices);
        }

        /**
         * @param label a choice's label
         * @return the choice of that label
         */
        public Optional<Choice> choice(String label) {
            return choices.stream().filter(choice -> choice.label().equals(label)).findFirst();
        }
    }

    /**
     * An entry answered by a number.
     *
     * @param unit the unit, as a concept token
     */
    public record Quantity(String unit) implements Answering {
    }

    /** What a form holds directly: an entry, or a group of entries. */
    public sealed interface Item permits Entry, Group {
    }

    /**
     * One question, with the answer a person gave.
     *
     * @param id         its name within the block, by which its statement keeps its identity
     * @param label      the question as the person reads it
     * @param element    the data element it is for, as {@code nih-cde:OuzUhJWlcv}; empty when none is named
     * @param code       the code its steward gave what the question asks about, as {@code NCIt:C49343}, when the
     *                   question is itself a permissible value of an element; empty when it has none
     * @param type       the type of the statement it states
     * @param fields     the fields of its statement before an answer: the form's, its group's and its own
     * @param answering  how it is answered
     * @param answer     the answer given; empty when not answered
     * @param line       the number of its line in the block's content, from one
     * @param indent     its line's leading whitespace, in characters
     * @param answerLine the number of its answer's line; zero when it has none
     */
    public record Entry(String id, String label, Optional<String> element, Optional<String> code, StatementType type,
                        List<Field> fields, Answering answering, Optional<String> answer, int line, int indent,
                        int answerLine) implements Item {
        /** Copies the fields. */
        public Entry {
            fields = List.copyOf(fields);
        }
    }

    /**
     * Entries asked under one heading.
     *
     * @param label   the heading
     * @param element the data element the heading is the question of; empty when none is named
     * @param entries its entries, in order
     */
    public record Group(String label, Optional<String> element, List<Entry> entries) implements Item {
        /** Copies the entries. */
        public Group {
            entries = List.copyOf(entries);
        }
    }

    /**
     * A form and its answers.
     *
     * @param title    the form's title
     * @param source   the form it was taken from, as {@code nih-cde:ENNdnKTGt}; empty when none is named
     * @param elements the data elements the form declares, in order
     * @param items    its entries and groups, in order
     * @param problems what could not be read, each naming its line
     */
    public record Form(String title, Optional<String> source, List<Element> elements, List<Item> items, List<String> problems) {
        /** Copies the elements, the items and the problems. */
        public Form {
            elements = List.copyOf(elements);
            items = List.copyOf(items);
            problems = List.copyOf(problems);
        }

        /**
         * @param reference a data element or a form in its registry, as an entry names it
         * @return what the form declares of it; empty when it declares nothing
         */
        public Optional<Element> element(String reference) {
            return elements.stream().filter(element -> element.reference().equals(reference)).findFirst();
        }

        /** @return every entry of the form, in order, those of its groups included */
        public List<Entry> entries() {
            List<Entry> entries = new ArrayList<>();
            for (Item item : items) {
                switch (item) {
                    case Entry entry -> entries.add(entry);
                    case Group group -> entries.addAll(group.entries());
                }
            }
            return entries;
        }

        /**
         * @param id an entry's name
         * @return the entry of that name
         */
        public Optional<Entry> entry(String id) {
            return entries().stream().filter(entry -> entry.id().equals(id)).findFirst();
        }
    }

    /**
     * The statement an answered entry states.
     *
     * @param type   the statement's type
     * @param fields its fields, in the order the block wrote them
     */
    public record Stated(StatementType type, List<Field> fields) {
        /** Copies the fields. */
        public Stated {
            fields = List.copyOf(fields);
        }

        /** @return the fields as the content of an {@code anf} block, one {@code word:: value} line each */
        public String body() {
            StringBuilder body = new StringBuilder();
            for (Field field : fields) {
                body.append(field.word()).append(":: ").append(field.value()).append('\n');
            }
            return body.toString();
        }

        /** @return the info string of the {@code anf} block that states it */
        public String info() {
            return "anf type=" + type.word();
        }

        /** @return the whole {@code anf} block, as the ANF reader takes it */
        public List<String> block() {
            List<String> lines = new ArrayList<>();
            lines.add("[anf,type=" + type.word() + "]");
            lines.add("--");
            for (Field field : fields) {
                lines.add(field.word() + ":: " + field.value());
            }
            lines.add("--");
            return lines;
        }
    }

    /**
     * Whether an info string names this block's style.
     *
     * @param info a fence's info string, or a block's attribute line read as one
     * @return true for a questionnaire block
     */
    public static boolean isTagged(String info) {
        if (info == null) {
            return false;
        }
        String first = info.strip().split("[\\s,]+", 2)[0];
        return STYLE.equals(first);
    }

    /**
     * Reads a block's content.
     *
     * @param content the lines between the block's fences
     * @return the form, with whatever could not be read listed as its problems
     */
    public static Form parse(String content) {
        BlockLines.Parsed lines = BlockLines.parse(content);
        List<String> problems = new ArrayList<>(lines.problems());
        if (lines.roots().size() != 1 || lines.roots().getFirst().form() != BlockLines.Form.VERTEX
                || !Part.FORM.word().equals(lines.roots().getFirst().word())) {
            problems.add("a questionnaire is one form: its first line is form: \"title\", and every other line is beneath it");
            return new Form("", Optional.empty(), List.of(), List.of(), problems);
        }
        BlockLines.Line root = lines.roots().getFirst();
        StatementType type = type(root, StatementType.PERFORMANCE, problems);
        List<Field> fixes = new ArrayList<>();
        Map<String, Choices> lists = new LinkedHashMap<>();
        // the lists first, wherever they stand, so an entry above a list may name it
        for (BlockLines.Line line : root.children()) {
            if (line.form() == BlockLines.Form.VERTEX && Part.ANSWERS.word().equals(line.word())) {
                String name = Tokens.unquote(line.head());
                if (name.isEmpty()) {
                    problems.add("line " + line.number() + ": a list of answers has a name, as answers: yes-no");
                } else if (lists.put(name, new Choices(Optional.of(name), line.attribute("element"), choices(line, problems))) != null) {
                    problems.add("line " + line.number() + ": the list " + name + " is declared twice");
                }
            }
        }
        List<Item> items = new ArrayList<>();
        List<Element> elements = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (BlockLines.Line line : root.children()) {
            if (line.form() == BlockLines.Form.VALUE) {
                field(line, problems).ifPresent(fixes::add);
                continue;
            }
            Optional<Part> part = Part.of(line.word());
            if (part.isEmpty()) {
                problems.add("line " + line.number() + ": " + line.word() + ": is not a part of a questionnaire");
                continue;
            }
            switch (part.get()) {
                case ANSWERS -> { }
                case ELEMENT -> element(line, problems).ifPresent(declared -> {
                    if (elements.stream().anyMatch(element -> element.reference().equals(declared.reference()))) {
                        problems.add("line " + line.number() + ": the element " + declared.reference() + " is declared twice");
                    } else {
                        elements.add(declared);
                    }
                });
                case ENTRY -> items.add(entry(line, type, fixes, lists, ids, problems));
                case GROUP -> items.add(group(line, type, fixes, lists, ids, problems));
                case FORM, CHOICE -> problems.add("line " + line.number() + ": " + line.word()
                        + ": does not stand directly beneath the form");
            }
        }
        return new Form(Tokens.unquote(root.head()), root.attribute("source"), elements, items, problems);
    }

    /** A declared data element: its reference, its name, and what the form says of it. */
    private static Optional<Element> element(BlockLines.Line line, List<String> problems) {
        List<String> words = line.words();
        if (words.isEmpty() || words.getFirst().startsWith("\"")) {
            problems.add("line " + line.number() + ": an element is named by its place in a registry, as element: nih-cde:OuzUhJWlcv \"its name\"");
            return Optional.empty();
        }
        String name = words.size() > 1 ? Tokens.unquote(String.join(" ", words.subList(1, words.size()))) : "";
        Map<ElementFact, String> facts = new LinkedHashMap<>();
        for (BlockLines.Line child : line.children()) {
            Optional<ElementFact> fact = child.form() == BlockLines.Form.VALUE ? ElementFact.of(child.word()) : Optional.empty();
            if (fact.isEmpty()) {
                problems.add("line " + child.number() + ": an element holds its definition, steward and status, not " + child.word());
            } else {
                facts.put(fact.get(), Tokens.unquote(child.rest()));
            }
        }
        return Optional.of(new Element(words.getFirst(), name, facts));
    }

    /** A group: its own fields over the form's, then its entries. */
    private static Group group(BlockLines.Line line, StatementType type, List<Field> above, Map<String, Choices> lists,
                               Set<String> ids, List<String> problems) {
        List<Field> own = new ArrayList<>();
        for (BlockLines.Line child : line.children()) {
            if (child.form() == BlockLines.Form.VALUE) {
                field(child, problems).ifPresent(own::add);
            }
        }
        List<Field> fields = over(above, own);
        StatementType groupType = type(line, type, problems);
        List<Entry> entries = new ArrayList<>();
        for (BlockLines.Line child : line.children()) {
            if (child.form() == BlockLines.Form.VALUE) {
                continue;
            }
            if (Part.ENTRY.word().equals(child.word())) {
                entries.add(entry(child, groupType, fields, lists, ids, problems));
            } else {
                problems.add("line " + child.number() + ": a group holds entries, not " + child.word() + ":");
            }
        }
        return new Group(Tokens.unquote(line.head()), line.attribute("element"), entries);
    }

    /** An entry: its fields over those above it, how it is answered, and its answer. */
    private static Entry entry(BlockLines.Line line, StatementType type, List<Field> above, Map<String, Choices> lists,
                               Set<String> ids, List<String> problems) {
        String label = Tokens.unquote(line.head());
        String id = line.attribute("id").filter(written -> !written.isBlank()).orElseGet(() -> slug(label));
        if (!ids.add(id)) {
            problems.add("line " + line.number() + ": two entries are named " + id + "; give one an id= of its own");
        }
        List<Field> own = new ArrayList<>();
        List<Choice> choices = new ArrayList<>();
        Optional<String> unit = Optional.empty();
        Optional<String> answer = Optional.empty();
        int answerLine = 0;
        for (BlockLines.Line child : line.children()) {
            if (child.form() == BlockLines.Form.VERTEX) {
                if (Part.CHOICE.word().equals(child.word())) {
                    choices.add(choice(child, problems));
                } else {
                    problems.add("line " + child.number() + ": an entry holds choices, not " + child.word() + ":");
                }
            } else if (EntryValue.ANSWER.word().equals(child.word())) {
                answer = Optional.of(Tokens.unquote(child.rest()));
                answerLine = child.number();
            } else if (EntryValue.UNIT.word().equals(child.word())) {
                unit = Optional.of(child.rest());
            } else {
                field(child, problems).ifPresent(own::add);
            }
        }
        Optional<String> list = line.attribute("answers");
        Answering answering;
        if (unit.isPresent()) {
            answering = new Quantity(unit.get());
            if (list.isPresent() || !choices.isEmpty()) {
                problems.add("line " + line.number() + ": the entry " + id + " takes a number in its unit, so it has no choices");
            }
        } else if (list.isPresent()) {
            Choices shared = lists.get(list.get());
            if (shared == null) {
                problems.add("line " + line.number() + ": the entry " + id + " names the list " + list.get() + ", which the form does not declare");
                shared = new Choices(list, Optional.empty(), List.of());
            }
            if (!choices.isEmpty()) {
                problems.add("line " + line.number() + ": the entry " + id + " names a list and has choices of its own; keep one");
            }
            answering = shared;
        } else {
            answering = new Choices(Optional.empty(), Optional.empty(), choices);
            if (choices.isEmpty()) {
                problems.add("line " + line.number() + ": the entry " + id + " has no choices and no unit, so it cannot be answered");
            }
        }
        if (answer.isPresent()) {
            String given = answer.get();
            switch (answering) {
                case Choices offered when offered.choice(given).isEmpty() -> problems.add("line " + answerLine
                        + ": the entry " + id + " is answered " + given + ", which is not one of its choices");
                case Quantity quantity when number(given).isEmpty() -> problems.add("line " + answerLine
                        + ": the entry " + id + " takes a number, and is answered " + given);
                default -> { }
            }
        }
        return new Entry(id, label, line.attribute("element"), line.attribute("code"), type(line, type, problems),
                over(above, own), answering, answer, line.number(), line.indent(), answerLine);
    }

    /** The choices beneath a list. */
    private static List<Choice> choices(BlockLines.Line list, List<String> problems) {
        List<Choice> choices = new ArrayList<>();
        for (BlockLines.Line child : list.children()) {
            if (child.form() == BlockLines.Form.VERTEX && Part.CHOICE.word().equals(child.word())) {
                choices.add(choice(child, problems));
            } else {
                problems.add("line " + child.number() + ": a list of answers holds choices, not " + child.word());
            }
        }
        return choices;
    }

    /** A choice: its label, its code and the fields it adds. */
    private static Choice choice(BlockLines.Line line, List<String> problems) {
        List<Field> states = new ArrayList<>();
        for (BlockLines.Line child : line.children()) {
            if (child.form() == BlockLines.Form.VALUE) {
                field(child, problems).ifPresent(states::add);
            } else {
                problems.add("line " + child.number() + ": a choice holds the fields it states, not " + child.word() + ":");
            }
        }
        return new Choice(Tokens.unquote(line.head()), line.attribute("code"), states);
    }

    /** A value line as a field of a statement; an entry's own words are not fields. */
    private static Optional<Field> field(BlockLines.Line line, List<String> problems) {
        for (EntryValue value : EntryValue.values()) {
            if (value.word().equals(line.word())) {
                problems.add("line " + line.number() + ": " + line.word() + " = belongs to an entry");
                return Optional.empty();
            }
        }
        return Optional.of(new Field(line.word(), line.rest()));
    }

    /** The statement type a line names with {@code type=}, or the one above it. */
    private static StatementType type(BlockLines.Line line, StatementType above, List<String> problems) {
        Optional<String> written = line.attribute("type");
        if (written.isEmpty()) {
            return above;
        }
        Optional<StatementType> type = StatementType.of(written.get());
        if (type.isEmpty()) {
            problems.add("line " + line.number() + ": type=" + written.get() + " is not performance or request");
        }
        return type.orElse(above);
    }

    /** The fields of a level over those above it: a word the level writes replaces every field of that word above. */
    static List<Field> over(List<Field> above, List<Field> own) {
        Set<String> replaced = new HashSet<>();
        for (Field field : own) {
            replaced.add(field.word());
        }
        List<Field> fields = new ArrayList<>();
        for (Field field : above) {
            if (!replaced.contains(field.word())) {
                fields.add(field);
            }
        }
        fields.addAll(own);
        return fields;
    }

    /**
     * A name made from a label: its letters and digits in lower case, joined by hyphens. An entry
     * with no {@code id=} is named so, and a control that stands for a choice takes its id from it.
     *
     * @param label a question, or a choice's label
     * @return the name; {@code entry} for a label with no letter or digit
     */
    public static String slug(String label) {
        String slug = label.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        return slug.isEmpty() ? "entry" : slug;
    }

    /**
     * @param written a number as a person wrote it
     * @return the number, empty when it is not one
     */
    public static Optional<Double> number(String written) {
        try {
            double value = Double.parseDouble(written.strip());
            return Double.isFinite(value) ? Optional.of(value) : Optional.empty();
        } catch (NumberFormatException notANumber) {
            return Optional.empty();
        }
    }

    /**
     * The statement an entry states as it is answered.
     *
     * @param entry an entry of a form
     * @return the statement; empty when the entry is not answered, when its answer is not one it
     *         takes, when the choice states nothing, or when no field names a topic
     */
    public static Optional<Stated> stated(Entry entry) {
        if (entry.answer().isEmpty()) {
            return Optional.empty();
        }
        List<Field> added;
        switch (entry.answering()) {
            case Choices offered -> {
                Optional<Choice> chosen = offered.choice(entry.answer().get());
                if (chosen.isEmpty() || chosen.get().states().isEmpty()) {
                    return Optional.empty();
                }
                added = chosen.get().states();
            }
            case Quantity quantity -> {
                Optional<Double> value = number(entry.answer().get());
                if (value.isEmpty()) {
                    return Optional.empty();
                }
                String written = Tokens.number(value.get());
                added = List.of(new Field(resultWord(entry.type()), "[" + written + "," + written + "] " + quantity.unit()));
            }
        }
        List<Field> fields = over(entry.fields(), added);
        if (fields.stream().noneMatch(field -> field.word().equals("topic"))) {
            return Optional.empty();
        }
        return Optional.of(new Stated(entry.type(), fields));
    }

    /** The field a number is the value of: what was found, or what is asked for. */
    private static String resultWord(StatementType type) {
        return switch (type) {
            case PERFORMANCE -> "result";
            case REQUEST -> "requested_result";
        };
    }

    /**
     * What the grammar of an {@code anf} block finds wrong with the statements a form can state:
     * each choice of each entry is read as if it were chosen, so a form is checked before anyone
     * answers it.
     *
     * @param form a form
     * @return the findings, each naming its entry and choice; empty when every statement reads clean
     */
    public static List<String> statementProblems(Form form) {
        List<String> problems = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Entry entry : form.entries()) {
            List<String> answers = switch (entry.answering()) {
                case Choices offered -> offered.choices().stream().map(Choice::label).toList();
                case Quantity quantity -> List.of("0");
            };
            for (String answer : answers) {
                Entry answered = new Entry(entry.id(), entry.label(), entry.element(), entry.code(), entry.type(),
                        entry.fields(), entry.answering(), Optional.of(answer), entry.line(), entry.indent(), entry.answerLine());
                stated(answered).ifPresent(statement -> {
                    for (String problem : AnfFeedback.problems(new DecisionTreeFeedback.Block(statement.info(), statement.body()))) {
                        String finding = "the entry " + entry.id() + (entry.answering() instanceof Choices ? ", answered " + answer : "")
                                + ": " + problem;
                        if (seen.add(problem + "|" + (entry.answering() instanceof Choices offered && offered.list().isPresent()
                                ? offered.list().get() + "|" + answer : entry.id() + "|" + answer))) {
                            problems.add(finding);
                        }
                    }
                });
            }
        }
        return problems;
    }

    /**
     * The block's content with one entry's answer set, or taken away.
     *
     * @param content the lines between the block's fences, as the entry was read from them
     * @param entry   the entry
     * @param answer  the answer to write; empty to leave the entry unanswered
     * @return the new content
     */
    public static String withAnswer(String content, Entry entry, Optional<String> answer) {
        List<String> lines = new ArrayList<>(List.of(content.split("\n", -1)));
        if (entry.answerLine() > 0) {
            int at = entry.answerLine() - 1;
            if (answer.isPresent()) {
                String was = lines.get(at);
                lines.set(at, was.substring(0, was.length() - was.stripLeading().length()) + answerLine(answer.get()));
            } else {
                lines.remove(at);
            }
        } else if (answer.isPresent()) {
            String entryLine = lines.get(entry.line() - 1);
            String indent = entryLine.substring(0, entryLine.length() - entryLine.stripLeading().length());
            lines.add(entry.line(), indent + "  " + answerLine(answer.get()));
        }
        return String.join("\n", lines);
    }

    /** An answer as its line writes it: quoted unless it is one plain word or a number. */
    private static String answerLine(String answer) {
        boolean plain = answer.matches("[A-Za-z0-9][A-Za-z0-9._-]*");
        return EntryValue.ANSWER.word() + " = " + (plain ? answer : Tokens.quote(answer));
    }
}
