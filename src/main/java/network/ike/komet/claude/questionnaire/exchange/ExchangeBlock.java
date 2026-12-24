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

import network.ike.komet.claude.block.BlockLines;
import network.ike.komet.claude.questionnaire.QuestionnaireText;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * A questionnaire block as the exchange reads it: the lines that an import writes from a record,
 * and how many lines beside them are the author's.
 *
 * <p>The block is read by the grammar, {@link QuestionnaireText#parse(String)}: its title, its
 * source, its elements, its groups, its entries and their choices are the grammar's, and so are
 * its problems. The grammar keeps an author's line as a field of a statement, a further statement
 * or an answer, and not as a line, so the author's lines are counted on the lines themselves, as
 * {@link BlockLines} reads them.
 *
 * <p>The lines an import writes are {@code form:}, {@code element:} with its {@code definition},
 * {@code steward} and {@code status}, {@code answers:}, {@code choice:}, {@code group:} and
 * {@code entry:}. Every other line is the author's: a field of a statement, a further statement,
 * a unit, an answer.
 */
final class ExchangeBlock {

    private ExchangeBlock() {
    }

    /**
     * A choice.
     *
     * @param label what the person reads and chooses
     * @param code  its code; empty when it has none
     */
    record Choice(String label, String code) {
    }

    /**
     * An element line; a text is null where the block has no line for it.
     *
     * @param reference  the element in its registry
     * @param name       its name
     * @param definition what it is
     * @param steward    who keeps it
     * @param status     where it stands in its registry
     */
    record Element(String reference, String name, String definition, String steward, String status) {
    }

    /**
     * A group.
     *
     * @param title what its entries are asked under
     * @param place its place among the block's groups, from zero
     */
    record Group(String title, int place) {
    }

    /**
     * An entry.
     *
     * @param question its question
     * @param id       its name in the block
     * @param element  the element it asks, as {@code nih-cde:} and an identifier; empty when it names none
     * @param answers  the name of the list it is answered from; empty when its choices are its own
     * @param own      whether it is the author's own: it adds to another entry, or it asks one coded value
     * @param choices  the choices it is answered from, its own or those of the list it names
     * @param group    the group it stands in; null directly beneath the form
     * @param line     the number of its line in the block
     */
    record Entry(String question, String id, String element, String answers, boolean own, List<Choice> choices, Group group, int line) {
    }

    /**
     * A block as the exchange reads it.
     *
     * @param title       the form's title
     * @param source      the record the form names as its source; empty when it names none
     * @param elements    its element lines, by reference
     * @param groups      its groups, in order
     * @param entries     its entries, in order
     * @param authorLines the lines that are the author's, counted by their first word
     * @param problems    what the grammar could not read, each naming its line
     */
    record Block(String title, String source, Map<String, Element> elements, List<Group> groups, List<Entry> entries,
                 Map<String, Integer> authorLines, List<String> problems) {

        /** @return how many lines are the author's */
        int authorLineCount() {
            return authorLines.values().stream().mapToInt(Integer::intValue).sum();
        }
    }

    /**
     * Reads a block.
     *
     * @param text the lines between the block's delimiters
     * @return the block
     */
    static Block read(String text) {
        QuestionnaireText.Form form = QuestionnaireText.parse(text);
        Map<String, Element> elements = new LinkedHashMap<>();
        for (QuestionnaireText.Element declared : form.elements()) {
            elements.putIfAbsent(declared.reference(), new Element(declared.reference(), declared.name(),
                    declared.facts().get(QuestionnaireText.ElementFact.DEFINITION),
                    declared.facts().get(QuestionnaireText.ElementFact.STEWARD),
                    declared.facts().get(QuestionnaireText.ElementFact.STATUS)));
        }
        List<Group> groups = new ArrayList<>();
        List<Entry> entries = new ArrayList<>();
        for (QuestionnaireText.Item item : form.items()) {
            switch (item) {
                case QuestionnaireText.Entry entry -> entries.add(entry(entry, null));
                case QuestionnaireText.Group read -> {
                    Group group = new Group(read.label(), groups.size());
                    groups.add(group);
                    read.entries().forEach(entry -> entries.add(entry(entry, group)));
                }
            }
        }
        return new Block(form.title(), form.source().orElse(""), elements, groups, entries, authorLines(text), form.problems());
    }

    private static Entry entry(QuestionnaireText.Entry entry, Group group) {
        List<Choice> choices = new ArrayList<>();
        String answers = "";
        if (entry.answering() instanceof QuestionnaireText.Choices offered) {
            answers = offered.list().orElse("");
            offered.choices().forEach(choice -> choices.add(new Choice(choice.label(), choice.code().orElse(""))));
        }
        boolean own = entry.adds().isPresent() || entry.code().isPresent();
        return new Entry(entry.label(), entry.id(), entry.element().orElse(""), answers, own, choices, group, entry.line());
    }

    // ---- the author's lines ---------------------------------------------------------------------

    private static final Set<QuestionnaireText.ElementFact> FACTS = EnumSet.allOf(QuestionnaireText.ElementFact.class);

    /** The lines an import does not write, counted by their first word; a line counts with every line beneath it. */
    private static Map<String, Integer> authorLines(String text) {
        Map<String, Integer> counted = new TreeMap<>();
        for (BlockLines.Line root : BlockLines.parse(text).roots()) {
            if (!part(root, QuestionnaireText.Part.FORM)) {
                continue;
            }
            for (BlockLines.Line line : root.children()) {
                if (part(line, QuestionnaireText.Part.ELEMENT)) {
                    Set<QuestionnaireText.ElementFact> written = EnumSet.noneOf(QuestionnaireText.ElementFact.class);
                    for (BlockLines.Line fact : line.children()) {
                        boolean ofRecord = fact.form() == BlockLines.Form.VALUE
                                && FACTS.stream().anyMatch(known -> known.word().equals(fact.word()) && written.add(known));
                        if (!ofRecord) {
                            author(fact, counted);
                        }
                    }
                } else if (part(line, QuestionnaireText.Part.ANSWERS) || part(line, QuestionnaireText.Part.ENTRY)) {
                    choices(line, counted);
                } else if (part(line, QuestionnaireText.Part.GROUP)) {
                    for (BlockLines.Line inner : line.children()) {
                        if (part(inner, QuestionnaireText.Part.ENTRY)) {
                            choices(inner, counted);
                        } else {
                            author(inner, counted);
                        }
                    }
                } else {
                    author(line, counted);
                }
            }
        }
        return counted;
    }

    private static boolean part(BlockLines.Line line, QuestionnaireText.Part part) {
        return line.form() == BlockLines.Form.VERTEX && part.word().equals(line.word());
    }

    /** Beneath a list of answers or an entry, a choice is an import's line and what stands beneath it is the author's. */
    private static void choices(BlockLines.Line owner, Map<String, Integer> counted) {
        for (BlockLines.Line line : owner.children()) {
            if (part(line, QuestionnaireText.Part.CHOICE)) {
                line.children().forEach(child -> author(child, counted));
            } else {
                author(line, counted);
            }
        }
    }

    /** Counts a line and every line beneath it as the author's, under the line's own first word. */
    private static void author(BlockLines.Line line, Map<String, Integer> counted) {
        counted.merge(line.word(), 1 + beneath(line), Integer::sum);
    }

    private static int beneath(BlockLines.Line line) {
        int lines = 0;
        for (BlockLines.Line child : line.children()) {
            lines += 1 + beneath(child);
        }
        return lines;
    }
}
