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

import network.ike.komet.claude.anf.AnfAdoc;
import network.ike.komet.claude.anf.AnfFeedback;
import network.ike.komet.claude.block.BlockLines;
import network.ike.komet.claude.block.Tokens;
import network.ike.komet.claude.decision.DecisionTreeFeedback;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * A {@code questionnaire} block's text, read into the form it defines and the answers it contains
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
 *       result = [1,1] k:Presence[presence] &#64;id=…     what choosing it adds to the entry's statement
 *       statement: name type=request asks="question"     a further statement choosing it states
 *         topic = k:Key[label] &#64;id=…                  a field of that statement
 *   group: "what its entries are asked under" element=registry:id
 *     timing = [-5,0] k:Day[day] &#64;id=…                a field every statement of the group has
 *     entry: "question" id=name element=registry:id code=System:code answers=name
 *       topic = k:Key[label] &#64;id=…                    a field of this entry's statement
 *       answer = "label"                                 the answer a person gave
 *       follow_up = name Yes                             the answer to a follow-up question: the statement it settles, Yes or No
 *     entry: "question" id=name
 *       topic = k:Key[label] &#64;id=…
 *       unit = k:Key[label] &#64;id=…                     the entry takes a number, in this unit
 *       answer = 72.5
 *     entry: "question" id=other adds=name               its answer adds to the statement of the entry name
 *       choice: "label"
 *         device = k:Key[label] &#64;id=…                 the field choosing it adds to that statement
 *       answer = "label"
 * </pre>
 * A field is a line of an {@code anf} block, written with {@code =} in place of {@code ::}, and
 * is carried into the statement as written. A level's fields replace the fields of the same word
 * from the levels above it: the form's, then the group's, then the entry's, then the chosen
 * choice's.
 *
 * <h2>What an answer states</h2>
 * An answer states the ANF statements that say what it means, and there may be several
 * ({@link #statements(Form, Entry)}). The entry's own statement is stated when the entry's
 * fields, with those the chosen choice writes directly, name a topic. Each {@code statement:}
 * part beneath the chosen choice states one further statement, of its own type when it names one.
 * A further statement's fields stand over the fields every statement of the form and of the group
 * has, and not over the entry's own, since it is a statement about something else. It is known by
 * the block, the entry and its name, so it keeps its identity as answers change. A choice with no
 * fields and no further statement states nothing: the answer stays in the block's text, and no
 * statement is written for it. A number states the result {@code [n,n]} in the entry's unit, in
 * the entry's own statement.
 *
 * <p>So answers and statements are not one to one: one answer may state several statements, and
 * several questions may each add a field to one statement, as the parts below say.
 *
 * <h2>What an answer leaves unknown</h2>
 * An answer states what it makes known, and also what it makes relevant and does not settle. A
 * statement of the second kind is explicitly unknown: it is stated with the result that is not
 * determined, which on the Presence scale is {@code [0,1]}. “Yes” to a syndrome states the
 * syndrome present, and each marker its definition counts as not determined. Such a statement
 * is a {@code statement:} part written with that result, or a member of a Complex Concept whose
 * answer does not say which member it is true of.
 *
 * <p>Each explicitly unknown statement of the chosen answer is a follow-up question beneath the
 * entry ({@link #followUps(Form, Entry)}), asked in the words its {@code asks=} gives, or else by
 * the name of its topic. Its answer is a line of the entry, {@code follow_up = name Yes}, and
 * makes that same statement known: Yes is {@code [1,1]} and No is {@code [0,0]}, on the
 * statement's own scale and with its identity unchanged. Left unanswered, the statement stays
 * not determined. A follow-up belongs to the answer that raised it: when the entry's answer
 * changes or is taken away, its follow-up answers go with it. The entry's own statement is never
 * a follow-up, since the entry is the question about it.
 *
 * <h2>A question about a Complex Concept</h2>
 * A question's topic is a simple concept or a Complex Concept, and a Complex Concept's
 * specification says how an answer about it is expanded ({@link Expansion}; ike-lab-documents
 * topics {@code anf-complex-concept-architecture} and {@code anf-cif-expansion}). The form does
 * not write the expansion: it names the concept as its topic, and the reader of the knowledge
 * base supplies the specification ({@link Form#expanded}, {@link QuestionnaireExpansions}).
 * <ul>
 *   <li>A uniform expansion states the answer of every member: “No nausea, vomiting or
 *       diarrhea” is three statements, each absent. The entry then has no statement of its
 *       own. When the members are joined by OR and the answer is not the absent one, the answer
 *       says that at least one member has the value and not which. What is known is stated, one
 *       statement about the Complex Concept itself, and each member is stated as not determined
 *       and asked about in a follow-up question ({@link #unsettled(Form, Entry)}). On a scale
 *       that has no value for not determined, nothing is stated of the members and the block
 *       says so ({@link #withheld(Form, Entry)}).</li>
 *   <li>A focused expansion states the answer of the focus, in the entry's own statement, and
 *       each prerequisite beside it with its fixed value: a sitting systolic pressure of 120 is a
 *       systolic pressure of 120, and a sitting position that is present.</li>
 *   <li>A Complex Concept that asserts a relation of its own, as a complication is
 *       {@code Due to} a disease ({@link Expansion#asserted()}), is stated itself, whatever the
 *       answer: the entry's own statement is about the Complex Concept. An answer that affirms it
 *       also states what it entails: the focus with the answer's value, and the disease with its
 *       fixed value, to which the statement about the focus has that relation
 *       ({@link Stated#relation()}). An answer that does not affirm it states nothing more:
 *       “no thrombosis due to COVID-19” does not say there was no thrombosis, nor no COVID-19.
 *       Where every member of a concept joined by OR asserts the same, as every complication of
 *       one disease does, the concept joined is stated in the same way: present with its cause
 *       and each member not determined, or absent and nothing more.</li>
 * </ul>
 * An answer whose several statements have values of their own, as “Former smoker” is smoking
 * before now present and smoking now absent, fits neither expansion, and is written beneath its
 * choice with {@code statement:} parts.
 *
 * <h2>An entry that adds to another entry's statement</h2>
 * One thing a form asks about may take several questions: a test, then the specimen it was run
 * on, the device it was run with, and the place it was run at. An entry written with
 * {@code adds=name} names another entry of the block, anywhere in it, and states no statement of
 * its own: the fields of the choice chosen for it become fields of the statement of the entry it
 * names ({@link #stated(Form, Entry)}), after that entry's own fields and after those of any
 * adding entry written above it. The statement stays the named entry's own, known by the block
 * and that entry's name; an adding entry does not add to a further statement of a choice. An
 * adding entry is answered by a choice whose fields are what it adds, has no fields of its own
 * and no further statement, and names an entry that states a statement itself, never another
 * adding entry.
 *
 * <p>While the named entry states no statement, because it is not answered or its answer states
 * nothing, an adding entry's answer stays in the block's text and nothing is written for it.
 * Taking an adding entry's answer away leaves the statement without its fields. An adding answer
 * never replaces a field: where it writes a word that the named entry's statement, or another
 * adding answer, writes with another value, the two disagree, the adding answer is left out of
 * the statement whole, and the block says so ({@link #addition(Form, Entry)}). So a field of a
 * statement has one question that sets it.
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
        CHOICE,
        /** A further statement a choice states, beside the statement of the entry it answers. */
        STATEMENT;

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
        /** The answer a person gave to a follow-up question: the name of the statement it settles, then Yes or No. */
        FOLLOW_UP,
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
     * A further statement a choice states, beside the statement of the entry it answers: the
     * second thing an answer means, such as the test behind a confirmed case.
     *
     * @param name   its name within its choice, by which the statement keeps its identity
     * @param type   the type it is written with; empty when it takes the type of the entry answered
     * @param fields the fields it writes, over the fields every statement of the form and the group has
     * @param asks   the words of its follow-up question, asked while it is stated as not determined;
     *               empty when the question is the name of its topic
     * @param line   the number of its line in the block's content, from one
     */
    public record Further(String name, Optional<StatementType> type, List<Field> fields, Optional<String> asks, int line) {
        /** Copies the fields. */
        public Further {
            fields = List.copyOf(fields);
        }
    }

    /**
     * How one statement stands among the statements one answer states.
     */
    public enum Role {
        /** The entry's own statement. */
        OWN(""),
        /** A further statement a choice states, written beneath that choice. */
        FURTHER(""),
        /** The entry's own statement when its topic is a Complex Concept with a focused expansion: it is about the focus. */
        FOCUS("focus"),
        /** A prerequisite of a focused expansion, stated with its fixed value: a precondition of the focus statement. */
        PREREQUISITE("precondition"),
        /**
         * What a Complex Concept asserts beside its focus or its members, stated with its fixed
         * value: a prerequisite the focus has a relation of the knowledge base to, as its cause.
         * The statement names that relation ({@link Stated#relation()}), and the word a card
         * writes before it is the relation's name ({@link Stated#word()}).
         */
        RELATED("related"),
        /**
         * A member of a uniform expansion, stated with the value the answer gave, or as not
         * determined when the answer does not say which member it is true of.
         */
        MEMBER("member"),
        /**
         * The entry's own statement when it is about the Complex Concept itself, which is what the
         * answer makes known: a uniform expansion whose answer does not say which member it is
         * true of, or a Complex Concept that asserts a relation of its own, as its cause, whose
         * statement is kept whatever the answer.
         */
        WHOLE("whole");

        private final String word;

        Role(String word) {
            this.word = word;
        }

        /** @return the word a card writes before the statement; empty when it writes none */
        public String word() {
            return word;
        }
    }

    /**
     * How an answer about a Complex Concept is expanded into statements, as the concept's
     * specification in the knowledge base states it (ike-lab-documents topics
     * {@code anf-complex-concept-architecture}, {@code anf-cif-expansion} and
     * {@code anf-expansion-safety}). The specification belongs to the concept, so every form that
     * asks about the concept expands its answer the same way.
     */
    public sealed interface Expansion permits Focused, Uniform {

        /**
         * What a statement about the Complex Concept asserts beside its focus or its members: each
         * prerequisite the specification relates otherwise than as a precondition, as a cause.
         * A precondition is taken to be so when the question is asked. What is asserted is part of
         * the answer: "X due to Y" says that X is so, that Y is so, and that the one is due to the
         * other, so an answer that affirms it states all three, and an answer that does not affirm
         * it says none of them of X or of Y alone.
         *
         * @return the prerequisites asserted, in the specification's order; empty when it asserts none
         */
        List<Prerequisite> asserted();

        /** @return whether a statement about the Complex Concept asserts a relation of its own */
        default boolean asserts() {
            return !asserted().isEmpty();
        }
    }

    /**
     * A focused expansion: the answer is the result of the focus, and each prerequisite is stated
     * beside it with its fixed value, as a precondition of the focus statement.
     *
     * <p>Where a prerequisite is related to the focus otherwise than as a precondition, as its
     * cause, the Complex Concept asserts it ({@link #asserted()}). The statement about the Complex
     * Concept is then kept, and the focus and each prerequisite are stated beside it only where the
     * answer affirms it.
     *
     * @param focus         the focus, as a topic is written
     * @param prerequisites the prerequisites, in the specification's order
     * @param name          the name the statement about the focus keeps its identity by, within its
     *                      entry, where the statement about the Complex Concept is kept beside it
     * @param whole         the Complex Concept itself, as a topic is written with the identifier the
     *                      knowledge base has for it, which a kept statement is about; empty when
     *                      that statement is about the topic as the form writes it
     */
    public record Focused(String focus, List<Prerequisite> prerequisites, String name, Optional<String> whole) implements Expansion {
        /** Copies the prerequisites. */
        public Focused {
            prerequisites = List.copyOf(prerequisites);
        }

        /**
         * A focused expansion whose focus statement is named {@code focus}.
         *
         * @param focus         the focus, as a topic is written
         * @param prerequisites the prerequisites, in the specification's order
         */
        public Focused(String focus, List<Prerequisite> prerequisites) {
            this(focus, prerequisites, "focus", Optional.empty());
        }

        @Override
        public List<Prerequisite> asserted() {
            return prerequisites.stream().filter(each -> each.association().isPresent()).toList();
        }
    }

    /**
     * A prerequisite of a focused expansion.
     *
     * @param name        its name within its entry, by which its statement keeps its identity
     * @param topic       what it is about, as a topic is written
     * @param value       its fixed value, as a result is written; empty when the specification gives none
     * @param association the relation of the knowledge base the focus has to it, as a concept is
     *                    written, such as {@code Due to}; empty for a precondition of the focus
     */
    public record Prerequisite(String name, String topic, Optional<String> value, Optional<String> association) {

        /**
         * A precondition of the focus.
         *
         * @param name  its name within its entry
         * @param topic what it is about, as a topic is written
         * @param value its fixed value, as a result is written
         */
        public Prerequisite(String name, String topic, Optional<String> value) {
            this(name, topic, value, Optional.empty());
        }

        /** Whether another prerequisite asserts the same: the same topic, value and relation. */
        boolean same(Prerequisite other) {
            return topic.equals(other.topic) && value.equals(other.value) && association.equals(other.association);
        }
    }

    /**
     * A uniform expansion: the answer's value is stated of every member.
     *
     * @param conjunction whether the members are joined by AND or by OR
     * @param members     the members, in the specification's order
     * @param unsafe      what is done with an answer an OR conjunction cannot distribute
     * @param whole       the Complex Concept itself, as a topic is written with the identifier the
     *                    knowledge base has for it, which a statement about the whole is about;
     *                    empty when that statement is about the topic as the form writes it
     * @param asserted    what every member joined by OR asserts alike, which a statement about the
     *                    whole therefore asserts too, as the cause every complication of one disease
     *                    has; read from the members' specifications ({@link Form#expanded}), and
     *                    empty when the members assert nothing alike
     */
    public record Uniform(Conjunction conjunction, List<Member> members, Unsafe unsafe, Optional<String> whole,
                          List<Prerequisite> asserted) implements Expansion {
        /** Copies the members and what they assert alike. */
        public Uniform {
            members = List.copyOf(members);
            asserted = List.copyOf(asserted);
        }

        /**
         * A uniform expansion whose members assert nothing alike.
         *
         * @param conjunction whether the members are joined by AND or by OR
         * @param members     the members, in the specification's order
         * @param unsafe      what is done with an answer an OR conjunction cannot distribute
         * @param whole       the Complex Concept itself, as a topic is written with the identifier the knowledge base has for it
         */
        public Uniform(Conjunction conjunction, List<Member> members, Unsafe unsafe, Optional<String> whole) {
            this(conjunction, members, unsafe, whole, List.of());
        }

        /**
         * A uniform expansion whose statement about the whole is about the topic as the form writes it.
         *
         * @param conjunction whether the members are joined by AND or by OR
         * @param members     the members, in the specification's order
         * @param unsafe      what is done with an answer an OR conjunction cannot distribute
         */
        public Uniform(Conjunction conjunction, List<Member> members, Unsafe unsafe) {
            this(conjunction, members, unsafe, Optional.empty());
        }
    }

    /**
     * A member of a uniform expansion.
     *
     * @param name  its name within its entry, by which its statement keeps its identity
     * @param topic what it is about, as a topic is written
     */
    public record Member(String name, String topic) {
    }

    /** How the members of a uniform expansion are joined. */
    public enum Conjunction {
        /** Every member has the value given, so any value is stated of each. */
        AND,
        /** At least one member has the value given, so only the absent value is stated of each. */
        OR
    }

    /**
     * What a Complex Concept's specification says of a uniform expansion joined by OR and a value
     * that is not the absent one. On the Presence scale a form states the same for each: the
     * Complex Concept itself with the value, and each member as not determined, with a follow-up
     * question ({@link #unsettled(Form, Entry)}); the word changes only whether the form marks the
     * answer as wanting more. On a scale with no value for not determined it decides what is
     * stated ({@link #withheld(Form, Entry)}).
     */
    public enum Unsafe {
        /** The answer is not accepted as it stands: the form marks it until a member is known to have the value. */
        REFUSE,
        /** Every member is stated, each flagged as indeterminate positive. */
        FLAG,
        /** One statement is kept about the Complex Concept itself. */
        RETAIN
    }

    /** How a follow-up question is answered. */
    public enum Settled {
        /** What the statement asks about is so: its result becomes the present one, {@code [1,1]}. */
        YES("Yes"),
        /** It is not so: its result becomes the absent one, {@code [0,0]}. */
        NO("No");

        private final String word;

        Settled(String word) {
            this.word = word;
        }

        /** @return the word as the block writes it and the person reads it */
        public String word() {
            return word;
        }

        /** The answer a word writes, in any case; empty for any other word. */
        static Optional<Settled> of(String written) {
            for (Settled each : values()) {
                if (each.word.equalsIgnoreCase(written.strip())) {
                    return Optional.of(each);
                }
            }
            return Optional.empty();
        }
    }

    /**
     * The answer a person gave to a follow-up question, as a line of its entry writes it.
     *
     * @param name   the name of the statement it settles, within the entry
     * @param answer the answer
     * @param line   the number of its line in the block's content, from one
     */
    public record Followed(String name, Settled answer, int line) {
    }

    /**
     * A follow-up question of an answered entry: a statement the chosen answer states as
     * explicitly unknown, asked about so that it becomes known.
     *
     * @param name   the statement's name within its entry, by which the answer finds it
     * @param words  the question as the person reads it
     * @param answer the answer given; empty while the statement is not determined
     */
    public record FollowUp(String name, String words, Optional<Settled> answer) {
    }

    /**
     * What a form says of an answer about a Complex Concept that does not say which member it is
     * true of.
     *
     * @param sentence the sentence for the person
     * @param warning  true when the form marks the answer: its Complex Concept does not accept it
     *                 as it stands and no member is known to have the value yet, or the follow-up
     *                 answers say that no member has it
     */
    public record Unsettled(String sentence, boolean warning) {
    }

    /**
     * One permissible answer.
     *
     * @param label   what the person reads and chooses
     * @param code    the code its steward gave it, as {@code LOINC:LA33-6}; empty when it has none
     * @param states  the fields choosing it adds to the entry's own statement; empty when it adds none
     * @param further the further statements choosing it states, in the order written; empty when it has none
     */
    public record Choice(String label, Optional<String> code, List<Field> states, List<Further> further) {
        /** Copies the fields and the further statements. */
        public Choice {
            states = List.copyOf(states);
            further = List.copyOf(further);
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

    /** What stands directly beneath a form: an entry, or a group of entries. */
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
     * @param shared     the fields every statement of its form and its group has, which a further
     *                   statement of one of its choices stands over
     * @param answering  how it is answered
     * @param adds       the name of the entry whose statement its answer adds to; empty for an entry that
     *                   states a statement of its own
     * @param expansion  how its answer is expanded, when its topic is a Complex Concept whose specification the
     *                   knowledge base has; empty for a simple topic, and always empty as the text alone is read
     * @param answer     the answer given; empty when not answered
     * @param line       the number of its line in the block's content, from one
     * @param indent     its line's leading whitespace, in characters
     * @param answerLine the number of its answer's line; zero when it has none
     * @param followed   the answers given to its follow-up questions, in the order written
     */
    public record Entry(String id, String label, Optional<String> element, Optional<String> code, StatementType type,
                        List<Field> fields, List<Field> shared, Answering answering, Optional<String> adds,
                        Optional<Expansion> expansion, Optional<String> answer, int line, int indent,
                        int answerLine, List<Followed> followed) implements Item {
        /** Copies the fields and the follow-up answers. */
        public Entry {
            fields = List.copyOf(fields);
            shared = List.copyOf(shared);
            followed = List.copyOf(followed);
        }

        /**
         * @param name the name of a statement of this entry
         * @return the answer given to its follow-up question; empty when none is given
         */
        public Optional<Settled> settled(String name) {
            return followed.stream().filter(each -> each.name().equals(name)).map(Followed::answer).findFirst();
        }

        /**
         * @param given an answer
         * @return this entry as it would be with that answer
         */
        public Entry answered(String given) {
            // another answer has follow-up questions of its own, so none of this one's answers to them
            return new Entry(id, label, element, code, type, fields, shared, answering, adds, expansion, Optional.of(given), line,
                    indent, answerLine, answer.filter(given::equals).isPresent() ? followed : List.of());
        }

        /**
         * @param specified how an answer about this entry's topic is expanded
         * @return this entry with that expansion
         */
        public Entry expanding(Expansion specified) {
            return new Entry(id, label, element, code, type, fields, shared, answering, adds, Optional.of(specified), answer, line,
                    indent, answerLine, followed);
        }

        /** @return the topic the entry asks about before it is answered, as written; empty when it names none */
        public Optional<String> topic() {
            return fields.stream().filter(field -> field.word().equals("topic")).map(Field::value).findFirst();
        }

        /** @return the choice chosen for it; empty when it is not answered by one of its choices */
        public Optional<Choice> choice() {
            return answering instanceof Choices offered ? answer.flatMap(offered::choice) : Optional.empty();
        }

        /** @return the fields of the choice chosen for it; empty when it is not answered by a choice, or the choice has none */
        List<Field> chosen() {
            return choice().map(Choice::states).orElse(List.of());
        }
    }

    /** How the answer of an entry that adds to another entry's statement stands with that statement. */
    public enum Standing {
        /** Its fields are fields of the statement. */
        ADDED,
        /** The choice chosen for it has no fields, so it adds nothing. */
        ADDS_NOTHING,
        /** The entry it adds to states no statement as it is answered, so nothing is written for it. */
        NO_STATEMENT,
        /** It writes a field that another answer writes with another value, so it is left out of the statement. */
        DISAGREES
    }

    /**
     * One field that two answers write with different values.
     *
     * @param word the field's word, as {@code device}
     * @param with the name of the other entry whose answer writes it: the entry the statement is of, or
     *             another entry that adds to it
     */
    public record Disagreement(String word, String with) {
    }

    /**
     * What the answer of an entry that adds to another entry's statement does there.
     *
     * @param entry         the adding entry, answered
     * @param to            the entry whose statement it adds to
     * @param standing      how its answer stands with that statement
     * @param fields        the fields of the choice chosen for it; empty when the choice has none
     * @param disagreements the fields another answer writes with another value; empty unless it disagrees
     */
    public record Addition(Entry entry, Entry to, Standing standing, List<Field> fields, List<Disagreement> disagreements) {
        /** Copies the fields and the disagreements. */
        public Addition {
            fields = List.copyOf(fields);
            disagreements = List.copyOf(disagreements);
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
    public record Form(String title, Optional<String> source, List<Element> elements, List<Item> items, List<String> problems,
                       Map<String, Expansion> specifications) {
        /** Copies the elements, the items, the problems and the specifications. */
        public Form {
            elements = List.copyOf(elements);
            items = List.copyOf(items);
            problems = List.copyOf(problems);
            specifications = Map.copyOf(specifications);
        }

        /**
         * A form as its text alone says it, with no specification of a Complex Concept read.
         *
         * @param title    its title
         * @param source   the form in its registry it was taken from
         * @param elements what it declares of the data elements it uses
         * @param items    its entries and groups
         * @param problems what its text has wrong
         */
        public Form(String title, Optional<String> source, List<Element> elements, List<Item> items, List<String> problems) {
            this(title, source, elements, items, problems, Map.of());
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

        /**
         * This form with each entry whose topic is a Complex Concept given that concept's expansion.
         * An entry that adds to another entry's statement has no topic and is left as it is. What
         * an answer can reach beyond its entry's own topic is read as well: the topic of each
         * further statement a choice states, and of each member and prerequisite of an expansion,
         * so that a statement about a Complex Concept is expanded wherever an answer states one
         * ({@link #specifications()}).
         *
         * @param specified answers a topic, as written, with how an answer about it is expanded; empty
         *                  for a topic that is a simple concept
         * @return the form, its entries expanding where a specification says how
         */
        public Form expanded(Function<String, Optional<Expansion>> specified) {
            // each specification is read once, and says what its members assert alike
            Map<String, Optional<Expansion>> read = new HashMap<>();
            Function<String, Optional<Expansion>> once = topic -> {
                Optional<Expansion> known = read.get(topic);
                if (known == null) {
                    known = specified.apply(topic);
                    read.put(topic, known);
                }
                return known;
            };
            return expandedBy(topic -> once.apply(topic).map(expansion -> asserting(topic, expansion, once)));
        }

        /** A specification with what its members assert alike, when they are joined by OR. */
        private static Expansion asserting(String topic, Expansion expansion, Function<String, Optional<Expansion>> specified) {
            if (!(expansion instanceof Uniform uniform)) {
                return expansion;
            }
            Set<String> within = new HashSet<>();
            within.add(topic);
            return new Uniform(uniform.conjunction(), uniform.members(), uniform.unsafe(), uniform.whole(),
                    asserted(uniform, specified, within));
        }

        /**
         * What a statement about a Complex Concept asserts: a focused one, each prerequisite it
         * relates otherwise than as a precondition; one whose members are joined by OR, what every
         * member asserts alike, since whichever member is so, that is so. Members joined by AND
         * each state their own.
         *
         * @param within the Complex Concepts being read, so that one that names itself asserts nothing
         */
        private static List<Prerequisite> asserted(Expansion expansion, Function<String, Optional<Expansion>> specified,
                                                   Set<String> within) {
            if (!(expansion instanceof Uniform uniform)) {
                return expansion.asserted();
            }
            if (uniform.conjunction() != Conjunction.OR) {
                return List.of();
            }
            List<Prerequisite> alike = null;
            for (Member member : uniform.members()) {
                List<Prerequisite> of = List.of();
                if (within.add(member.topic())) {
                    of = specified.apply(member.topic()).map(each -> asserted(each, specified, within)).orElse(List.of());
                    within.remove(member.topic());
                }
                if (alike == null) {
                    alike = new ArrayList<>(of);
                } else {
                    List<Prerequisite> others = of;
                    alike.removeIf(each -> others.stream().noneMatch(each::same));
                }
                if (alike.isEmpty()) {
                    return List.of();
                }
            }
            return alike == null ? List.of() : List.copyOf(alike);
        }

        private Form expandedBy(Function<String, Optional<Expansion>> specified) {
            List<Item> expanding = new ArrayList<>();
            for (Item item : items) {
                expanding.add(switch (item) {
                    case Entry entry -> expanding(entry, specified);
                    case Group group -> new Group(group.label(), group.element(),
                            group.entries().stream().map(entry -> expanding(entry, specified)).toList());
                });
            }
            Form read = new Form(title, source, elements, expanding, problems);
            Map<String, Expansion> reached = new LinkedHashMap<>();
            Set<String> asked = new HashSet<>();
            Deque<String> topics = new ArrayDeque<>();
            for (Entry entry : read.entries()) {
                entry.expansion().ifPresent(expansion -> topics.addAll(topics(expansion)));
                if (entry.answering() instanceof Choices offered) {
                    for (Choice choice : offered.choices()) {
                        for (Further further : choice.further()) {
                            further.fields().stream().filter(field -> field.word().equals("topic")).map(Field::value).forEach(topics::add);
                        }
                    }
                }
            }
            while (!topics.isEmpty()) {
                String topic = topics.remove();
                if (asked.add(topic)) {
                    specified.apply(topic).ifPresent(expansion -> {
                        reached.put(topic, expansion);
                        topics.addAll(topics(expansion));
                    });
                }
            }
            return new Form(title, source, elements, expanding, problems, reached);
        }

        /** The topics an expansion states a statement about, beside the Complex Concept itself. */
        private static List<String> topics(Expansion expansion) {
            return switch (expansion) {
                case Focused focused -> {
                    // the focus as well: where the Complex Concept is kept, the statement about its focus is raised
                    // beside it, and a focus that is a Complex Concept is explicated in its turn
                    List<String> topics = new ArrayList<>();
                    topics.add(focused.focus());
                    focused.prerequisites().stream().map(Prerequisite::topic).forEach(topics::add);
                    yield topics;
                }
                case Uniform uniform -> {
                    List<String> topics = new ArrayList<>(uniform.members().stream().map(Member::topic).toList());
                    uniform.asserted().stream().map(Prerequisite::topic).forEach(topics::add);
                    yield topics;
                }
            };
        }

        private static Entry expanding(Entry entry, Function<String, Optional<Expansion>> specified) {
            if (entry.adds().isPresent()) {
                return entry;
            }
            return entry.topic().flatMap(specified).map(entry::expanding).orElse(entry);
        }
    }

    /**
     * The relation one statement of an answer has to another, as the specification of a Complex
     * Concept names it between its focus and a prerequisite: the statement about a complication
     * is {@code Due to} the statement about its cause. It is kept with the statement it leads to,
     * and written to the knowledge base as an associated statement of the one it leads from
     * (ike-lab-documents topic {@code anf-structural-definition}).
     *
     * @param association the relation, as a concept is written, such as SNOMED CT's {@code Due to}
     * @param from        the name, within its entry, of the statement that has the relation to
     *                    this one; empty for the entry's own statement
     */
    public record Relation(String association, String from) {

        /** @return the relation's name in lower case, as a card writes it; the relation as written when it has no name */
        public String word() {
            return Tokens.concept(association).map(Tokens.Concept::label).filter(label -> label != null && !label.isBlank())
                    .orElse(association).toLowerCase(Locale.ROOT);
        }
    }

    /**
     * A statement an answered entry states.
     *
     * @param name   its name within its entry: empty for the entry's own statement, and for any other
     *               the name it keeps its identity by
     * @param type   the statement's type
     * @param fields   its fields, in the order the block wrote them
     * @param role     how it stands among the statements of its answer
     * @param relation the relation another statement of the answer has to this one, as the
     *                 specification of a Complex Concept names it; empty for a statement no other
     *                 one is related to in that way
     */
    public record Stated(String name, StatementType type, List<Field> fields, Role role, Optional<Relation> relation) {
        /** Copies the fields. */
        public Stated {
            fields = List.copyOf(fields);
        }

        /**
         * A statement no other one is related to by a relation of the knowledge base.
         *
         * @param name   its name within its entry
         * @param type   the statement's type
         * @param fields its fields, in the order the block wrote them
         * @param role   how it stands among the statements of its answer
         */
        public Stated(String name, StatementType type, List<Field> fields, Role role) {
            this(name, type, fields, role, Optional.empty());
        }

        /**
         * @return the word a card writes before the statement: the name of the relation another
         *         statement has to it, in lower case, as {@code due to}; else the word of its role;
         *         empty when it has none
         */
        public String word() {
            return relation.map(Relation::word).filter(word -> !word.isBlank()).orElse(role.word());
        }

        /**
         * An entry's own statement when the name is empty, else a further statement of a choice.
         *
         * @param name   its name within its entry
         * @param type   the statement's type
         * @param fields its fields, in the order the block wrote them
         */
        public Stated(String name, StatementType type, List<Field> fields) {
            this(name, type, fields, name.isEmpty() ? Role.OWN : Role.FURTHER);
        }

        /**
         * An entry's own statement.
         *
         * @param type   the statement's type
         * @param fields its fields, in the order the block wrote them
         */
        public Stated(StatementType type, List<Field> fields) {
            this("", type, fields);
        }

        /** @return true for the entry's own statement, false for any other statement of its answer */
        public boolean own() {
            return name.isEmpty();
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
                case FORM, CHOICE, STATEMENT -> problems.add("line " + line.number() + ": " + line.word()
                        + ": does not stand directly beneath the form");
            }
        }
        Form read = new Form(Tokens.unquote(root.head()), root.attribute("source"), elements, items, List.of());
        for (Entry entry : read.entries()) {
            if (entry.adds().isEmpty()) {
                continue;
            }
            String named = entry.adds().get();
            Optional<Entry> to = read.entry(named);
            if (entry.answering() instanceof Choices offered) {
                offered.choices().stream().flatMap(choice -> choice.further().stream()).findFirst().ifPresent(further ->
                        problems.add("line " + further.line() + ": the entry " + entry.id() + " adds to another entry's statement,"
                                + " so its choices state no statement of their own: statement: " + further.name()
                                + " belongs to a choice of an entry that states one"));
            }
            if (named.equals(entry.id())) {
                problems.add("line " + entry.line() + ": the entry " + entry.id()
                        + " adds to its own statement; adds= names another entry of the form");
            } else if (to.isEmpty()) {
                problems.add("line " + entry.line() + ": the entry " + entry.id() + " adds to the entry " + named
                        + ", which the form does not have");
            } else if (to.get().adds().isPresent()) {
                problems.add("line " + entry.line() + ": the entry " + entry.id() + " adds to the entry " + named
                        + ", which itself adds to another entry's statement; name the entry whose statement it is");
            }
        }
        return new Form(read.title(), read.source(), elements, items, problems);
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
                problems.add("line " + child.number() + ": an element has its definition, steward and status, not " + child.word());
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
                problems.add("line " + child.number() + ": a group contains entries, not " + child.word() + ":");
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
        List<Followed> followed = new ArrayList<>();
        for (BlockLines.Line child : line.children()) {
            if (child.form() == BlockLines.Form.VERTEX) {
                if (Part.CHOICE.word().equals(child.word())) {
                    choices.add(choice(child, problems));
                } else {
                    problems.add("line " + child.number() + ": an entry contains choices, not " + child.word() + ":");
                }
            } else if (EntryValue.ANSWER.word().equals(child.word())) {
                answer = Optional.of(Tokens.unquote(child.rest()));
                answerLine = child.number();
            } else if (EntryValue.FOLLOW_UP.word().equals(child.word())) {
                followed(child, followed, problems).ifPresent(followed::add);
            } else if (EntryValue.UNIT.word().equals(child.word())) {
                unit = Optional.of(child.rest());
            } else {
                field(child, problems).ifPresent(own::add);
            }
        }
        Optional<String> adds = line.attribute("adds");
        if (adds.isPresent() && adds.get().isBlank()) {
            problems.add("line " + line.number() + ": adds= names the entry whose statement the entry " + id
                    + " adds to, as adds=first");
            adds = Optional.empty();
        }
        if (adds.isPresent()) {
            // what it adds is what its choices write: it states no statement, so it has no fields of its own
            if (!own.isEmpty()) {
                problems.add("line " + line.number() + ": the entry " + id + " adds to another entry's statement, so it has no"
                        + " fields of its own: " + own.getFirst().word() + " = belongs to one of its choices");
            }
            if (unit.isPresent()) {
                problems.add("line " + line.number() + ": the entry " + id + " adds to another entry's statement, so it is"
                        + " answered by a choice, not by a number");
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
        if (!followed.isEmpty() && (answer.isEmpty() || adds.isPresent())) {
            problems.add("line " + followed.getFirst().line() + ": a follow-up answer belongs to an answered entry that states"
                    + " statements of its own, and the entry " + id + " is not one");
            followed.clear();
        }
        return new Entry(id, label, line.attribute("element"), line.attribute("code"), type(line, type, problems),
                adds.isPresent() ? List.of() : over(above, own), above, answering, adds, Optional.empty(), answer,
                line.number(), line.indent(), answerLine, followed);
    }

    /** The answer to a follow-up question: the name of the statement it settles, then Yes or No. */
    private static Optional<Followed> followed(BlockLines.Line line, List<Followed> before, List<String> problems) {
        String[] written = line.rest().strip().split("\\s+", 2);
        Optional<Settled> answer = written.length == 2 ? Settled.of(Tokens.unquote(written[1])) : Optional.empty();
        if (written[0].isEmpty() || answer.isEmpty()) {
            problems.add("line " + line.number() + ": a follow-up answer names the statement it settles, then Yes or No, as "
                    + EntryValue.FOLLOW_UP.word() + " = test Yes");
            return Optional.empty();
        }
        if (before.stream().anyMatch(each -> each.name().equals(written[0]))) {
            problems.add("line " + line.number() + ": the follow-up question about " + written[0] + " is answered twice; keep one answer");
            return Optional.empty();
        }
        return Optional.of(new Followed(written[0], answer.get(), line.number()));
    }

    /** The choices beneath a list. */
    private static List<Choice> choices(BlockLines.Line list, List<String> problems) {
        List<Choice> choices = new ArrayList<>();
        for (BlockLines.Line child : list.children()) {
            if (child.form() == BlockLines.Form.VERTEX && Part.CHOICE.word().equals(child.word())) {
                choices.add(choice(child, problems));
            } else {
                problems.add("line " + child.number() + ": a list of answers contains choices, not " + child.word());
            }
        }
        return choices;
    }

    /** A choice: its label, its code, the fields it adds and the further statements it states. */
    private static Choice choice(BlockLines.Line line, List<String> problems) {
        List<Field> states = new ArrayList<>();
        List<Further> further = new ArrayList<>();
        for (BlockLines.Line child : line.children()) {
            if (child.form() == BlockLines.Form.VALUE) {
                field(child, problems).ifPresent(states::add);
            } else if (Part.STATEMENT.word().equals(child.word())) {
                further(child, further, problems).ifPresent(further::add);
            } else {
                problems.add("line " + child.number() + ": a choice contains the fields it states and its further statements, not "
                        + child.word() + ":");
            }
        }
        return new Choice(Tokens.unquote(line.head()), line.attribute("code"), states, further);
    }

    /** A further statement of a choice: its name, its type when it names one, and its fields. */
    private static Optional<Further> further(BlockLines.Line line, List<Further> before, List<String> problems) {
        String name = Tokens.unquote(line.head());
        if (!name.matches("[A-Za-z0-9][A-Za-z0-9._-]*")) {
            problems.add("line " + line.number() + ": a further statement has a name of letters, digits and hyphens, as statement: test");
            return Optional.empty();
        }
        if (before.stream().anyMatch(each -> each.name().equals(name))) {
            problems.add("line " + line.number() + ": two statements of one choice are named " + name + "; give one a name of its own");
            return Optional.empty();
        }
        List<Field> fields = new ArrayList<>();
        for (BlockLines.Line child : line.children()) {
            if (child.form() == BlockLines.Form.VALUE) {
                field(child, problems).ifPresent(fields::add);
            } else {
                problems.add("line " + child.number() + ": a statement contains the fields it states, not " + child.word() + ":");
            }
        }
        if (fields.isEmpty()) {
            problems.add("line " + line.number() + ": the statement " + name + " states no field; a statement names at least its topic");
            return Optional.empty();
        }
        Optional<String> asks = line.attribute("asks").map(Tokens::unquote).filter(words -> !words.isBlank());
        return Optional.of(new Further(name, Optional.ofNullable(type(line, null, problems)), fields, asks, line.number()));
    }

    /**
     * A value line as a field of a statement; an entry's own words are not fields. A place of
     * service written with the word it had before, {@code location}, is read as the place of
     * service, so two lines that set it are known to set one field.
     */
    private static Optional<Field> field(BlockLines.Line line, List<String> problems) {
        for (EntryValue value : EntryValue.values()) {
            if (value.word().equals(line.word())) {
                problems.add("line " + line.number() + ": " + line.word() + " = belongs to an entry");
                return Optional.empty();
            }
        }
        String word = AnfAdoc.PLACE_OF_SERVICE_FORMERLY.equals(line.word()) ? AnfAdoc.PLACE_OF_SERVICE : line.word();
        return Optional.of(new Field(word, line.rest()));
    }

    /** A field's word as a person reads it: {@code place_of_service} as place of service. */
    static String plain(String word) {
        return word.replace('_', ' ');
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
     * Every statement an entry states as its form is answered: its own, when it states one
     * ({@link #stated(Form, Entry)}), then each further statement of the choice chosen for it
     * ({@link #further(Entry)}), in the order written, then each statement its Complex Concept
     * states ({@link #expanded(Form, Entry)}), in the specification's order.
     *
     * @param form  the form
     * @param entry an entry of the form
     * @return the statements; empty when the answer states nothing, and for an entry that adds to
     *         another entry's statement
     */
    public static List<Stated> statements(Form form, Entry entry) {
        return QuestionnaireExplication.of(form, entry).statements();
    }

    /**
     * The statements the Complex Concept an entry asks about states when the entry is answered.
     * A focused expansion states each prerequisite with its fixed value, over the fields every
     * statement of the entry's form and group has; each is a precondition of the entry's own
     * statement, which is about the focus. A uniform expansion states each member with every
     * field of the answer, the fields other entries add included, and the entry then has no
     * statement of its own.
     *
     * @param form  the form
     * @param entry an entry of the form
     * @return the statements, each named, and each one a follow-up answer settles with the result
     *         that answer gives; a member of a uniform expansion whose answer does not say which
     *         member it is true of is stated as not determined ({@link #unsettled(Form, Entry)}).
     *         Empty for an entry whose topic is a simple concept, for one that is not answered, and
     *         for an answer a uniform expansion can state nothing of, which
     *         {@link #withheld(Form, Entry)} explains
     */
    public static List<Stated> expanded(Form form, Entry entry) {
        return QuestionnaireExplication.of(form, entry).expanded();
    }

    /** What comes before the name of a statement raised for another: nothing for the entry's own, else that one's name. */
    private static String within(Stated whole) {
        return whole.name().isEmpty() ? "" : whole.name() + QuestionnaireExplication.WITHIN;
    }

    /**
     * The statement a focused expansion raises about one prerequisite, beside a statement about
     * its Complex Concept: about the prerequisite, with the value the specification fixes, over
     * the fields every statement of the entry's form and group has. It is named within the
     * statement it is raised for, as {@code whole/prerequisite}.
     *
     * @param whole        a statement about the Complex Concept, as its answer gives it
     * @param prerequisite one prerequisite of the concept's specification
     * @param shared       the fields every statement of the entry's form and group has
     * @return the statement
     */
    static Stated ofPrerequisite(Stated whole, Prerequisite prerequisite, List<Field> shared) {
        return ofPrerequisite(whole, prerequisite, shared, whole.name());
    }

    /**
     * The statement raised about one prerequisite, beside a statement about its Complex Concept.
     * A precondition is stated as {@link #ofPrerequisite(Stated, Prerequisite, List)} states it.
     * A prerequisite the specification relates otherwise, as a cause, is stated with the relation
     * and the statement that has it: the one about the focus, or the one about the Complex Concept
     * itself where its members are joined and assert it alike.
     *
     * @param whole        a statement about the Complex Concept, as its answer gives it
     * @param prerequisite one prerequisite of the concept's specification, or one its members assert alike
     * @param shared       the fields every statement of the entry's form and group has
     * @param from         the name of the statement that has the relation to this one
     * @return the statement
     */
    static Stated ofPrerequisite(Stated whole, Prerequisite prerequisite, List<Field> shared, String from) {
        List<Field> fields = new ArrayList<>();
        fields.add(new Field("topic", prerequisite.topic()));
        prerequisite.value().ifPresent(value -> fields.add(new Field(resultWord(whole.type()), value)));
        String name = within(whole) + prerequisite.name();
        return prerequisite.association()
                .map(association -> new Stated(name, whole.type(), over(shared, fields), Role.RELATED,
                        Optional.of(new Relation(association, from))))
                .orElseGet(() -> new Stated(name, whole.type(), over(shared, fields), Role.PREREQUISITE));
    }

    /**
     * The name of the statement about the focus of a Complex Concept whose own statement is kept:
     * within the statement it is raised for, as {@code whole/focus}.
     *
     * @param whole   a statement about the Complex Concept
     * @param focused the concept's specification
     * @return the name
     */
    static String focusName(Stated whole, Focused focused) {
        return within(whole) + focused.name();
    }

    /**
     * The statement raised about the focus of a Complex Concept whose own statement is kept
     * beside it: with every field of that statement, about the focus.
     *
     * @param whole   a statement that affirms the Complex Concept
     * @param focused the concept's specification
     * @return the statement
     */
    static Stated ofFocus(Stated whole, Focused focused) {
        return new Stated(focusName(whole, focused), whole.type(), about(whole.fields(), focused.focus()), Role.FOCUS);
    }

    /**
     * Whether a statement's result is the absent one: {@code [0,0]}.
     *
     * @param statement a statement
     * @return true for the absent result; false for any other, and for a statement with no result
     */
    static boolean absent(Stated statement) {
        Optional<Tokens.Interval> interval = result(statement).flatMap(Tokens::intervalPrefix).map(Tokens.IntervalPrefix::interval);
        return interval.isPresent() && interval.get().lower() != null && interval.get().upper() != null
                && interval.get().lower() == 0 && interval.get().upper() == 0
                && interval.get().includeLower() && interval.get().includeUpper();
    }

    /**
     * Whether a statement affirms what it is about: it has a result, and the result is neither the
     * absent one nor not determined. What a Complex Concept asserts follows from a statement that
     * affirms it, and from no other: that "X due to Y" is absent does not say that X is absent,
     * nor that Y is.
     *
     * @param statement a statement
     * @return true when it affirms
     */
    static boolean affirmed(Stated statement) {
        return result(statement).isPresent() && !absent(statement) && undetermined(statement).isEmpty();
    }

    /**
     * The statement a uniform expansion raises about one member, beside a statement about its
     * Complex Concept: with every field of that statement where it is true of each member, and as
     * not determined, with every other field, where it does not say which member it is true of.
     * It is named within the statement it is raised for, as {@code whole/member}.
     *
     * @param whole   a statement about the Complex Concept, as its answer gives it
     * @param uniform the concept's specification
     * @param member  one member of it
     * @return the statement; empty where the statement does not say which member and its scale
     *         has no value for not determined
     */
    static Optional<Stated> ofMember(Stated whole, Uniform uniform, Member member) {
        String name = within(whole) + member.name();
        List<Field> fields = about(whole.fields(), member.topic());
        if (!undistributed(uniform, whole)) {
            return Optional.of(new Stated(name, whole.type(), fields, Role.MEMBER));
        }
        // the answer does not say which member: each is relevant and not settled, so each is stated as not
        // determined, with every other field of the answer
        String word = resultWord(whole.type());
        return notDetermined(whole).map(unknown -> new Stated(name, whole.type(),
                fields.stream().map(field -> field.word().equals(word) ? new Field(word, unknown) : field).toList(), Role.MEMBER));
    }

    /** A statement's result, as written; empty when it has none. */
    private static Optional<String> result(Stated statement) {
        return statement.fields().stream().filter(field -> field.word().equals(resultWord(statement.type())))
                .map(Field::value).findFirst();
    }

    /**
     * Whether a scale, as a result writes it, is the Presence scale. It is known by its label, as
     * the view of a statement knows it ({@code AnfStatementView}).
     */
    private static boolean presence(String scale) {
        String label = Tokens.concept(scale).map(Tokens.Concept::label).orElse(scale);
        return label.strip().toLowerCase(Locale.ROOT).startsWith("presence");
    }

    /**
     * The result that says a statement is not determined, on the scale of the statement given:
     * {@code [0,1]} on the Presence scale.
     *
     * @return the result as a field writes it; empty when the statement has no result, or its
     *         scale has no value for not determined
     */
    static Optional<String> notDetermined(Stated statement) {
        return result(statement).flatMap(Tokens::intervalPrefix).map(Tokens.IntervalPrefix::rest)
                .filter(QuestionnaireText::presence).map(scale -> "[0,1] " + scale);
    }

    /**
     * The scale of a statement that is stated as not determined: its result is {@code [0,1]} on
     * the Presence scale.
     *
     * @return the scale as written; empty for a statement whose result is known, or on another scale
     */
    static Optional<String> undetermined(Stated statement) {
        Optional<Tokens.IntervalPrefix> read = result(statement).flatMap(Tokens::intervalPrefix);
        if (read.isEmpty() || !presence(read.get().rest())) {
            return Optional.empty();
        }
        Tokens.Interval interval = read.get().interval();
        boolean whole = interval.lower() != null && interval.upper() != null && interval.lower() == 0 && interval.upper() == 1
                && interval.includeLower() && interval.includeUpper();
        return whole ? Optional.of(read.get().rest()) : Optional.empty();
    }

    /**
     * A statement that is stated as not determined, with the result an answer to its additional
     * question makes known. Its name, its type and its other fields stay, so it is the same
     * statement, now known.
     *
     * @param statement a statement
     * @param answer    the answer to its additional question
     * @return the statement, known; the statement as given when it was not stated as not determined
     */
    static Stated known(Stated statement, Settled answer) {
        Optional<String> scale = undetermined(statement);
        if (scale.isEmpty()) {
            return statement;
        }
        String bound = answer == Settled.YES ? "1" : "0";
        String word = resultWord(statement.type());
        Field known = new Field(word, "[" + bound + "," + bound + "] " + scale.get());
        return new Stated(statement.name(), statement.type(),
                statement.fields().stream().map(field -> field.word().equals(word) ? known : field).toList(), statement.role(),
                statement.relation());
    }

    /**
     * The additional questions of an answered entry: one for each statement its answer raises as
     * explicitly unknown, a further statement of the chosen choice first and then a statement of
     * its Complex Concept, in the order {@link #statements(Form, Entry)} lists them, and beneath
     * each one that is answered the questions its own Complex Concept raises. The entry's own
     * statement is never one.
     *
     * @param form  the form
     * @param entry an entry of the form
     * @return the questions, each with the answer given to it; empty when the answer leaves
     *         nothing unknown, and for an entry that adds to another entry's statement
     */
    public static List<FollowUp> followUps(Form form, Entry entry) {
        return QuestionnaireExplication.of(form, entry).questions();
    }

    /**
     * What a form says of an answer about a Complex Concept whose members are joined by OR, when
     * the answer is not the absent one and its scale is the Presence scale: the answer makes
     * known that at least one member has the value, and each member is stated as not determined
     * until its follow-up question is answered. Nothing is said once a member is known to have
     * the value; when every member is answered No, the follow-up answers and the answer disagree.
     *
     * @param form  the form
     * @param entry an entry of the form
     * @return the sentence, and whether the form marks the answer; empty when the answer is
     *         stated of each member, when a member is known to have the value, when the answer is
     *         itself not determined, and for an entry that asks about a simple concept
     */
    public static Optional<Unsettled> unsettled(Form form, Entry entry) {
        Optional<Stated> whole = whole(form, entry);
        Optional<Expansion> expansion = whole.flatMap(asked -> expansion(entry, asked));
        if (expansion.isEmpty() || !(expansion.get() instanceof Uniform uniform) || !undistributed(uniform, whole.get())
                || notDetermined(whole.get()).isEmpty() || undetermined(whole.get()).isPresent()) {
            return Optional.empty();
        }
        List<Optional<Settled>> answers = uniform.members().stream().map(member -> entry.settled(member.name())).toList();
        if (answers.contains(Optional.of(Settled.YES))) {
            return Optional.empty();
        }
        if (answers.stream().allMatch(Optional.of(Settled.NO)::equals)) {
            return Optional.of(new Unsettled("Each of " + listed(uniform, "and") + " is answered No, and this answer says that at"
                    + " least one of them has this value.", true));
        }
        return Optional.of(new Unsettled("This answer says that at least one of " + listed(uniform, "or")
                + " has this value, and not which one. Each is stated as not determined until its question here is answered.",
                uniform.unsafe() == Unsafe.REFUSE));
    }

    /** The members of a uniform expansion by name, as {@code A, B or C}. */
    private static String listed(Uniform uniform, String last) {
        List<String> names = uniform.members().stream()
                .map(member -> Tokens.concept(member.topic()).map(Tokens.Concept::label).orElse(member.name())).toList();
        return names.size() < 2 ? String.join("", names)
                : String.join(", ", names.subList(0, names.size() - 1)) + " " + last + " " + names.getLast();
    }

    /**
     * Why the Complex Concept an entry asks about states nothing of its members for the answer
     * given: its members are joined by OR, the answer is not the absent one, so it says that at
     * least one member has the value and not which (ike-lab-documents topic
     * {@code anf-expansion-safety}), and its scale has no value for not determined. On the
     * Presence scale each member is stated as not determined instead
     * ({@link #unsettled(Form, Entry)}).
     *
     * @param form  the form
     * @param entry an entry of the form
     * @return a sentence for the person; empty when the answer is expanded, when its members are
     *         stated as not determined, or the entry asks about a simple concept
     */
    public static Optional<String> withheld(Form form, Entry entry) {
        Optional<Stated> whole = whole(form, entry);
        Optional<Expansion> expansion = whole.flatMap(asked -> expansion(entry, asked));
        if (expansion.isEmpty() || !(expansion.get() instanceof Uniform uniform) || !undistributed(uniform, whole.get())
                || notDetermined(whole.get()).isPresent() || uniform.asserts()) {
            return Optional.empty();
        }
        String says = "This answer says that at least one of " + listed(uniform, "or") + " has this value, and not which one. ";
        return Optional.of(says + switch (uniform.unsafe()) {
            case REFUSE -> "Nothing is stated for it; answer a question about each.";
            case FLAG -> "Its Complex Concept asks for each to be flagged as indeterminate positive, which Komet does not"
                    + " write yet, so nothing is stated for it.";
            case RETAIN -> "One statement is kept about the whole, and none about each.";
        });
    }

    /** The expansion that applies to an entry's answer: none when the answer's topic is not the one the entry asks about. */
    static Optional<Expansion> expansion(Entry entry, Stated asked) {
        Optional<String> topic = asked.fields().stream().filter(field -> field.word().equals("topic")).map(Field::value).findFirst();
        return entry.expansion().filter(specified -> topic.isPresent() && topic.equals(entry.topic()));
    }

    /**
     * Whether a uniform expansion cannot distribute an answer: its members are joined by OR, and
     * the result is not the absent one. An answer with no result is as unknown of each member as
     * of the whole, and is distributed.
     */
    static boolean undistributed(Uniform uniform, Stated asked) {
        if (uniform.conjunction() != Conjunction.OR) {
            return false;
        }
        Optional<String> result = asked.fields().stream().filter(field -> field.word().equals(resultWord(asked.type())))
                .map(Field::value).findFirst();
        if (result.isEmpty()) {
            return false;
        }
        Optional<Tokens.Interval> interval = Tokens.intervalPrefix(result.get()).map(Tokens.IntervalPrefix::interval);
        return interval.isEmpty() || interval.get().lower() == null || interval.get().upper() == null
                || interval.get().lower() != 0 || interval.get().upper() != 0
                || !interval.get().includeLower() || !interval.get().includeUpper();
    }

    /** Some fields with their topic replaced. */
    static List<Field> about(List<Field> fields, String topic) {
        return fields.stream().map(field -> field.word().equals("topic") ? new Field("topic", topic) : field).toList();
    }

    /**
     * The statement of an entry as its form asks it, with what other entries add: one statement
     * about the entry's topic, before any expansion.
     */
    static Optional<Stated> whole(Form form, Entry entry) {
        Optional<Stated> asked = asked(entry);
        if (asked.isEmpty()) {
            return asked;
        }
        List<Field> fields = new ArrayList<>(asked.get().fields());
        for (Addition addition : additions(form, entry)) {
            if (addition.standing() == Standing.ADDED) {
                for (Field field : addition.fields()) {
                    // a field the statement already has, written the same, is not written twice
                    if (!fields.contains(field)) {
                        fields.add(field);
                    }
                }
            }
        }
        return Optional.of(new Stated(asked.get().type(), fields));
    }

    /**
     * What a statement about a topic is once the topic's Complex Concept is read: about the focus
     * of a focused expansion; not stated for a uniform one, whose members are stated instead,
     * unless the answer does not say which member it is true of. Then the statement about the
     * Complex Concept itself is what the answer makes known, and it is stated where the members
     * are stated as not determined, or else where the specification keeps the whole. An entry's
     * own statement is then the focus or the whole; a statement another one raised keeps how it
     * stands beside that one.
     *
     * @param whole     a statement about the topic, as its answer gives it
     * @param expansion the expansion of the topic's Complex Concept; empty for a simple concept
     * @return the statement to state; empty when its members are stated instead
     */
    static Optional<Stated> own(Stated whole, Optional<Expansion> expansion) {
        if (expansion.isEmpty()) {
            return Optional.of(whole);
        }
        return switch (expansion.get()) {
            // a Complex Concept that asserts a relation of its own is what the answer is about, whatever the answer
            case Focused focused when focused.asserts() -> Optional.of(kept(whole, focused.whole()));
            case Focused focused -> Optional.of(new Stated(whole.name(), whole.type(), about(whole.fields(), focused.focus()),
                    whole.own() ? Role.FOCUS : whole.role(), whole.relation()));
            case Uniform uniform when uniform.asserts() -> Optional.of(kept(whole, uniform.whole()));
            case Uniform uniform -> {
                // about the Complex Concept as the knowledge base identifies it: a form may write it by its name alone
                List<Field> fields = uniform.whole().map(topic -> about(whole.fields(), topic)).orElse(whole.fields());
                yield !undistributed(uniform, whole) ? Optional.empty()
                        : notDetermined(whole).isPresent()
                        ? Optional.of(new Stated(whole.name(), whole.type(), fields, whole.own() ? Role.WHOLE : whole.role()))
                        : uniform.unsafe() == Unsafe.RETAIN ? Optional.of(new Stated(whole.name(), whole.type(), fields, whole.role()))
                        : Optional.empty();
            }
        };
    }

    /**
     * A statement kept about its Complex Concept, as the knowledge base identifies the concept: a
     * form may write it by its name alone. An entry's own statement is then the whole.
     */
    private static Stated kept(Stated whole, Optional<String> concept) {
        return new Stated(whole.name(), whole.type(), concept.map(topic -> about(whole.fields(), topic)).orElse(whole.fields()),
                whole.own() ? Role.WHOLE : whole.role(), whole.relation());
    }

    private static Optional<Stated> expandedOwn(Entry entry, Stated whole) {
        return own(whole, expansion(entry, whole));
    }

    /**
     * The further statements of the choice chosen for an entry: each with its own fields over the
     * fields every statement of the entry's form and group has, and of the entry's type unless it
     * names its own.
     *
     * @param entry an entry
     * @return the further statements, each named, and each one a follow-up answer settles with the
     *         result that answer gives; one whose fields name no topic is left out, and
     *         {@link #statementProblems(Form)} says so. Empty when the entry is not answered by a
     *         choice that has any, and for an entry that adds to another entry's statement
     */
    public static List<Stated> further(Entry entry) {
        return furtherAsked(entry).stream()
                .map(each -> entry.settled(each.name()).map(answer -> known(each, answer)).orElse(each)).toList();
    }

    /**
     * The further statements of the choice chosen for an entry, each with what it states once the
     * Complex Concepts the form's answers reach are read.
     *
     * @param form  the form
     * @param entry an entry of the form
     * @return the statements, in the order written, each followed by the statements it raises
     */
    public static List<Stated> further(Form form, Entry entry) {
        return QuestionnaireExplication.of(form, entry).further();
    }

    /** The further statements of the choice chosen for an entry, as the choice writes them, before any follow-up answer. */
    static List<Stated> furtherAsked(Entry entry) {
        if (entry.adds().isPresent()) {
            return List.of();
        }
        List<Stated> statements = new ArrayList<>();
        for (Further each : entry.choice().map(Choice::further).orElse(List.of())) {
            List<Field> fields = over(entry.shared(), each.fields());
            if (fields.stream().anyMatch(field -> field.word().equals("topic"))) {
                statements.add(new Stated(each.name(), each.type().orElse(entry.type()), fields));
            }
        }
        return statements;
    }

    /**
     * The statement of its own that an entry states as its form is answered: its own fields and
     * its answer's, then the fields of every answered entry that adds to it and stands with it, in
     * the order written. When the entry asks about a Complex Concept with a focused expansion, the
     * statement is about the focus; with a uniform expansion the entry has no statement of its
     * own, and {@link #expanded(Form, Entry)} gives one for each member.
     *
     * @param form  the form
     * @param entry an entry of the form
     * @return the statement; empty when the entry adds to another entry's statement, when it is not
     *         answered, when its answer is not one it takes, when the choice writes no field of it,
     *         when no field names a topic, or when its Complex Concept states its members instead
     */
    public static Optional<Stated> stated(Form form, Entry entry) {
        return QuestionnaireExplication.of(form, entry).own();
    }

    /**
     * What the answer of an entry that adds to another entry's statement does there.
     *
     * @param form   the form
     * @param adding an entry of the form
     * @return how its answer stands; empty when the entry states a statement of its own, when it is
     *         not answered, or when it names no entry that states one
     */
    public static Optional<Addition> addition(Form form, Entry adding) {
        if (adding.adds().isEmpty() || adding.answer().isEmpty()) {
            return Optional.empty();
        }
        return form.entry(adding.adds().get()).filter(to -> to.adds().isEmpty() && !to.id().equals(adding.id()))
                .flatMap(to -> additions(form, to).stream().filter(each -> each.entry().id().equals(adding.id())).findFirst());
    }

    /**
     * Every answered entry that adds to an entry's statement, in the order written, with how each
     * answer stands. An answer disagrees when it writes a word that the entry's own statement, or
     * another adding answer, writes with another value; neither of two adding answers that disagree
     * is in the statement.
     */
    private static List<Addition> additions(Form form, Entry to) {
        List<Entry> adding = new ArrayList<>();
        for (Entry each : form.entries()) {
            if (each.answer().isPresent() && each.adds().filter(to.id()::equals).isPresent() && !each.id().equals(to.id())) {
                adding.add(each);
            }
        }
        if (adding.isEmpty()) {
            return List.of();
        }
        // what the entry asks, before its Complex Concept is read: an answer adds to that, and so to every statement of it
        Optional<Stated> own = asked(to);
        List<Addition> additions = new ArrayList<>();
        for (Entry each : adding) {
            List<Field> chosen = each.chosen();
            if (chosen.isEmpty()) {
                additions.add(new Addition(each, to, Standing.ADDS_NOTHING, chosen, List.of()));
                continue;
            }
            if (own.isEmpty()) {
                additions.add(new Addition(each, to, Standing.NO_STATEMENT, chosen, List.of()));
                continue;
            }
            List<Disagreement> disagreements = new ArrayList<>();
            for (String word : words(chosen)) {
                if (differ(values(own.get().fields(), word), values(chosen, word))) {
                    disagreements.add(new Disagreement(word, to.id()));
                }
                for (Entry other : adding) {
                    if (!other.id().equals(each.id()) && differ(values(other.chosen(), word), values(chosen, word))) {
                        disagreements.add(new Disagreement(word, other.id()));
                    }
                }
            }
            additions.add(new Addition(each, to, disagreements.isEmpty() ? Standing.ADDED : Standing.DISAGREES, chosen,
                    disagreements));
        }
        return additions;
    }

    /** The words some fields write, each once, in the order first written. */
    private static List<String> words(List<Field> fields) {
        List<String> words = new ArrayList<>();
        for (Field field : fields) {
            if (!words.contains(field.word())) {
                words.add(field.word());
            }
        }
        return words;
    }

    /** The values some fields write for one word, in the order written. */
    private static List<String> values(List<Field> fields, String word) {
        return fields.stream().filter(field -> field.word().equals(word)).map(field -> field.value().strip()).toList();
    }

    /** Whether two writings of one word are both there and not the same. */
    private static boolean differ(List<String> one, List<String> other) {
        return !one.isEmpty() && !other.isEmpty() && !one.equals(other);
    }

    /** The statement an entry states of itself, before any other entry adds to it, once its Complex Concept is read. */
    private static Optional<Stated> own(Entry entry) {
        return asked(entry).flatMap(whole -> expandedOwn(entry, whole));
    }

    /**
     * The statement an entry asks for, as the form writes it: about the entry's topic, before any
     * other entry adds to it and before any expansion.
     *
     * @return the statement; empty when the entry adds to another entry's statement, when it is not
     *         answered, when its answer is not one it takes, when the choice writes no field of it,
     *         or when no field names a topic
     */
    private static Optional<Stated> asked(Entry entry) {
        if (entry.answer().isEmpty() || entry.adds().isPresent()) {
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
    static String resultWord(StatementType type) {
        return switch (type) {
            case PERFORMANCE -> "result";
            case REQUEST -> "requested_result";
        };
    }

    /**
     * What the grammar of an {@code anf} block finds wrong with the statements a form can state:
     * each choice of each entry is read as if it were chosen, its further statements with it, so a
     * form is checked before anyone answers it. A further statement that names no topic is a
     * finding, since it would not be stated. A choice of an entry that adds to another entry's
     * statement is read in that statement, and a field that two questions of one statement can
     * write with different values is a finding as well.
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
                own(entry.answered(answer)).ifPresent(statement -> {
                    for (String problem : AnfFeedback.problems(new DecisionTreeFeedback.Block(statement.info(), statement.body()))) {
                        String finding = "the entry " + entry.id() + (entry.answering() instanceof Choices ? ", answered " + answer : "")
                                + ": " + problem;
                        if (seen.add(problem + "|" + (entry.answering() instanceof Choices offered && offered.list().isPresent()
                                ? offered.list().get() + "|" + answer : entry.id() + "|" + answer))) {
                            problems.add(finding);
                        }
                    }
                });
                if (entry.adds().isEmpty()) {
                    furtherProblems(entry.answered(answer), answer, seen, problems);
                    expandedProblems(form, entry.answered(answer), answer, seen, problems);
                }
            }
        }
        for (Entry adding : form.entries()) {
            Optional<Entry> to = adding.adds().flatMap(form::entry).filter(named -> named.adds().isEmpty());
            if (to.isEmpty() || !(adding.answering() instanceof Choices offered)) {
                continue;
            }
            addingProblems(form, adding, offered, to.get(), seen, problems);
        }
        return problems;
    }

    /**
     * What is wrong with the statements the Complex Concept of an entry states for one answer, and
     * a further statement of the choice that has the name of one of them.
     */
    private static void expandedProblems(Form form, Entry answered, String answer, Set<String> seen, List<String> problems) {
        String asking = answered.answering() instanceof Choices ? ", answered " + answer : "";
        List<Stated> expanded = expanded(form, answered);
        for (Stated statement : expanded) {
            String of = "the entry " + answered.id() + asking + ", " + statement.word() + " " + statement.name() + ": ";
            for (String problem : AnfFeedback.problems(new DecisionTreeFeedback.Block(statement.info(), statement.body()))) {
                if (seen.add("expanded|" + answered.id() + "|" + statement.name() + "|" + problem)) {
                    problems.add(of + problem);
                }
            }
        }
        for (Further each : answered.choice().map(Choice::further).orElse(List.of())) {
            if (expanded.stream().anyMatch(statement -> statement.name().equals(each.name()))
                    && seen.add("expanded|" + answered.id() + "|" + each.name() + "|name")) {
                problems.add("line " + each.line() + ": the statement " + each.name() + " has the name of a statement the Complex"
                        + " Concept of the entry " + answered.id() + " states; give it a name of its own");
            }
        }
    }

    /** What is wrong with the further statements of the choice an entry is answered with. */
    private static void furtherProblems(Entry answered, String answer, Set<String> seen, List<String> problems) {
        // a list several entries share is read once for each of its choices
        String key = "further|" + (answered.answering() instanceof Choices offered && offered.list().isPresent()
                ? offered.list().get() : answered.id()) + "|" + answer + "|";
        for (Further each : answered.choice().map(Choice::further).orElse(List.of())) {
            String of = "the entry " + answered.id() + ", answered " + answer + ", statement " + each.name() + ": ";
            List<Field> fields = over(answered.shared(), each.fields());
            if (fields.stream().noneMatch(field -> field.word().equals("topic"))) {
                if (seen.add(key + each.name() + "|topic")) {
                    problems.add(of + "it names no topic, so it is not stated");
                }
                continue;
            }
            Stated statement = new Stated(each.name(), each.type().orElse(answered.type()), fields);
            for (String problem : AnfFeedback.problems(new DecisionTreeFeedback.Block(statement.info(), statement.body()))) {
                if (seen.add(key + each.name() + "|" + problem)) {
                    problems.add(of + problem);
                }
            }
        }
    }

    /**
     * What is wrong with the choices of one entry that adds to another entry's statement: what the
     * grammar finds when a choice's fields are in that statement, and each word a choice writes
     * that the statement's own entry, or an adding entry written above this one, can write with
     * another value.
     */
    private static void addingProblems(Form form, Entry adding, Choices offered, Entry to, Set<String> seen, List<String> problems) {
        // the statement the choices are read in: the first one the named entry can state
        List<String> answers = switch (to.answering()) {
            case Choices named -> named.choices().stream().map(Choice::label).toList();
            case Quantity quantity -> List.of("0");
        };
        Optional<Stated> base = answers.stream().map(answer -> own(to.answered(answer))).flatMap(Optional::stream).findFirst();
        List<String> alone = base.map(statement -> AnfFeedback.problems(
                new DecisionTreeFeedback.Block(statement.info(), statement.body()))).orElse(List.of());
        // every writing of a word the statement can have without this entry: the named entry's, then the earlier adding entries'
        Map<String, List<Field>> others = new LinkedHashMap<>();
        List<Field> named = new ArrayList<>(to.fields());
        if (to.answering() instanceof Choices choices) {
            choices.choices().forEach(choice -> named.addAll(choice.states()));
        } else {
            named.add(new Field(resultWord(to.type()), ""));
        }
        others.put(to.id(), named);
        for (Entry earlier : form.entries()) {
            if (earlier.id().equals(adding.id())) {
                break;
            }
            if (earlier.adds().filter(to.id()::equals).isPresent() && earlier.answering() instanceof Choices choices) {
                List<Field> written = new ArrayList<>();
                choices.choices().forEach(choice -> written.addAll(choice.states()));
                others.put(earlier.id(), written);
            }
        }
        for (Choice choice : offered.choices()) {
            for (String word : words(choice.states())) {
                List<String> mine = values(choice.states(), word);
                others.forEach((entry, written) -> {
                    boolean can = written.stream().anyMatch(field -> field.word().equals(word)
                            && !mine.contains(field.value().strip()));
                    if (can && seen.add("adds|" + adding.id() + "|" + entry + "|" + word)) {
                        problems.add("the entries " + entry + " and " + adding.id() + " can both write the " + plain(word)
                                + " of one statement, with different values: a field of a statement has one question that sets it");
                    }
                });
            }
            if (base.isEmpty() || choice.states().isEmpty()) {
                continue;
            }
            // a word the statement already has is the finding above, not a second line of the field
            List<Field> fields = new ArrayList<>(base.get().fields());
            for (Field field : choice.states()) {
                if (values(base.get().fields(), field.word()).isEmpty()) {
                    fields.add(field);
                }
            }
            Stated statement = new Stated(base.get().type(), fields);
            for (String problem : AnfFeedback.problems(new DecisionTreeFeedback.Block(statement.info(), statement.body()))) {
                String list = offered.list().map(name -> name + "|").orElse(adding.id() + "|");
                if (!alone.contains(problem) && seen.add(problem + "|adds|" + list + choice.label())) {
                    problems.add("the entry " + adding.id() + ", answered " + choice.label() + ", in the statement of "
                            + to.id() + ": " + problem);
                }
            }
        }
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
        // a follow-up belongs to the answer that raised it: another answer, or none, takes its follow-up answers away
        List<Integer> gone = new ArrayList<>();
        if (!entry.answer().equals(answer)) {
            entry.followed().forEach(each -> gone.add(each.line()));
        }
        if (entry.answerLine() > 0) {
            int at = entry.answerLine() - 1;
            if (answer.isPresent()) {
                lines.set(at, indentOf(lines.get(at)) + answerLine(answer.get()));
            } else {
                gone.add(entry.answerLine());
            }
        } else if (answer.isPresent()) {
            lines.add(entry.line(), childIndent(lines, entry.line()) + answerLine(answer.get()));
        }
        // from the last line up, so a line's number is still its place when it is taken away
        gone.stream().sorted(Comparator.reverseOrder()).forEach(at -> lines.remove(at - 1));
        return String.join("\n", lines);
    }

    /**
     * The block's content with the answer to one follow-up question of an entry set, or taken
     * away. The answer is a line of the entry, written after the entry's answer and the follow-up
     * answers already beneath it.
     *
     * @param content the lines between the block's fences, as the entry was read from them
     * @param entry   the entry, which is answered
     * @param name    the name of the statement the follow-up question is about
     * @param answer  the answer to write; empty to leave the question unanswered
     * @return the new content; the content as it is when the entry is not answered
     */
    public static String withFollowUp(String content, Entry entry, String name, Optional<Settled> answer) {
        List<String> lines = new ArrayList<>(List.of(content.split("\n", -1)));
        Optional<Followed> was = entry.followed().stream().filter(each -> each.name().equals(name)).findFirst();
        // an additional question belongs to the answer that raised it: another answer, or none, takes the answers to
        // the questions it raised away
        List<Integer> gone = new ArrayList<>();
        if (!was.map(Followed::answer).equals(answer)) {
            entry.followed().stream().filter(each -> each.name().startsWith(name + QuestionnaireExplication.WITHIN))
                    .forEach(each -> gone.add(each.line()));
        }
        if (was.isPresent()) {
            int at = was.get().line() - 1;
            if (answer.isPresent()) {
                lines.set(at, indentOf(lines.get(at)) + followUpLine(name, answer.get()));
            } else {
                gone.add(was.get().line());
            }
        } else if (answer.isPresent() && entry.answerLine() > 0) {
            int after = Math.max(entry.answerLine(), entry.followed().stream().mapToInt(Followed::line).max().orElse(0));
            lines.add(after, indentOf(lines.get(entry.answerLine() - 1)) + followUpLine(name, answer.get()));
        }
        // from the last line up, so a line's number is still its place when it is taken away
        gone.stream().sorted(Comparator.reverseOrder()).forEach(at -> lines.remove(at - 1));
        return String.join("\n", lines);
    }

    /**
     * The block's content with the answers of some entries taken away: each one's answer, and the
     * answers to its follow-up questions.
     *
     * @param content the lines between the block's fences, as the entries were read from them
     * @param entries the entries whose answers go
     * @return the new content; the content as it is when none of them is answered
     */
    public static String withoutAnswers(String content, java.util.Collection<Entry> entries) {
        Set<Integer> gone = new HashSet<>();
        for (Entry entry : entries) {
            if (entry.answerLine() > 0) {
                gone.add(entry.answerLine());
            }
            entry.followed().forEach(each -> gone.add(each.line()));
        }
        if (gone.isEmpty()) {
            return content;
        }
        List<String> lines = new ArrayList<>(List.of(content.split("\n", -1)));
        // from the last line up, so a line's number is still its place when it is taken away
        gone.stream().sorted(Comparator.reverseOrder()).forEach(at -> lines.remove(at - 1));
        return String.join("\n", lines);
    }

    /** A line's leading whitespace. */
    static String indentOf(String line) {
        return line.substring(0, line.length() - line.stripLeading().length());
    }

    /**
     * The leading whitespace a new line beneath a line takes: that of the first line already
     * beneath it, so the new line is its sibling whatever unit the block indents by, or two
     * spaces more than the line's own when nothing stands beneath it. A line indented less than
     * the lines after it would become their parent.
     *
     * @param lines the block's lines
     * @param line  the number of the line the new one goes beneath, from one
     * @return the whitespace
     */
    static String childIndent(List<String> lines, int line) {
        String own = indentOf(lines.get(line - 1));
        for (int at = line; at < lines.size(); at++) {
            if (!lines.get(at).isBlank()) {
                String next = indentOf(lines.get(at));
                return next.length() > own.length() ? next : own + "  ";
            }
        }
        return own + "  ";
    }

    /** The answer to a follow-up question as its line writes it. */
    static String followUpLine(String name, Settled answer) {
        return EntryValue.FOLLOW_UP.word() + " = " + name + " " + answer.word();
    }

    /** An answer as its line writes it: quoted unless it is one plain word or a number. */
    static String answerLine(String answer) {
        boolean plain = answer.matches("[A-Za-z0-9][A-Za-z0-9._-]*");
        return EntryValue.ANSWER.word() + " = " + (plain ? answer : Tokens.quote(answer));
    }
}
