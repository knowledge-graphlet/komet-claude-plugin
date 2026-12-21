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

import network.ike.komet.claude.anf.AnfStatement;
import network.ike.komet.claude.block.Tokens;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Entry;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Field;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Form;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a form's answers against the knowledge base's hierarchy. A list of questions is flat, and
 * the concepts its entries ask about need not be: one may be a kind of another. Two answers then
 * bear on each other. A finding answered present under one entry is present under every entry
 * whose topic it is a kind of, so an answer of absent there disagrees with it, and an entry there
 * with no answer has one that follows.
 *
 * <p>Two answers bear on each other only when they are about the same subject of information: a
 * finding absent in a wild bird does not disagree with one present in the patient. An entry that
 * names no subject is about the subject of the record, as a statement that names none is
 * ({@link AnfStatement#isSubjectOfRecordAsWritten(String)}).
 *
 * <p>Only entries whose topic is a concept of the knowledge base take part, and only answers on
 * the presence scale: present, {@code [1,1]}, and absent, {@code [0,0]}. A further statement an
 * answer states takes part as the entry's own does, under the name of its topic, and its notes
 * stand beneath the entry whose answer states it. The hierarchy is asked
 * through a function, so the reading is the same under any view and in a test with no store.
 */
public final class QuestionnaireChecks {

    private QuestionnaireChecks() {
    }

    /** What an answer says of its entry's topic, on the presence scale. */
    public enum Presence {
        /** The topic was found. */
        PRESENT,
        /** The topic was looked for and not found. */
        ABSENT
    }

    /** What a note says of the two entries it is about. */
    public enum Kind {
        /** The two answers cannot both hold. */
        DISAGREES,
        /** The entry's answer follows from another entry's. */
        FOLLOWS
    }

    /**
     * Who or what an entry's statement is about, so that two can be compared: equal when they are
     * the same.
     *
     * @param concept the nid of the subject's concept; empty for the subject of the record, and for
     *                a subject the knowledge base has no concept for
     * @param written what a subject the knowledge base has no concept for is known by: its
     *                identifier, or its words; blank for any other
     */
    public record Subject(OptionalLong concept, String written) {
        /** The subject of the record: what an entry is about that names no subject, or names that one. */
        public static final Subject OF_RECORD = new Subject(OptionalLong.empty(), "");
    }

    /**
     * One entry as the check reads it.
     *
     * @param entry    the entry's name within its block
     * @param label    the entry's question; for a further statement of its answer, that statement's topic
     * @param topic    the nid of its topic's concept
     * @param subject  who or what its statement is about
     * @param presence what its answer says; empty when it is not answered on the presence scale
     */
    public record Asked(String entry, String label, long topic, Subject subject, Optional<Presence> presence) {
    }

    /**
     * A note beneath an entry.
     *
     * @param entry the name of the entry the note stands beneath
     * @param kind  what it says
     * @param text  the note, as a sentence for the person
     */
    public record Note(String entry, Kind kind, String text) {
    }

    /** Whether one concept is a kind of another, in the view the form is read under. */
    @FunctionalInterface
    public interface Hierarchy {
        /**
         * @param concept a concept's nid
         * @param other   another concept's nid
         * @return true when the first is a kind of the second and is not the second
         */
        boolean kindOf(long concept, long other);
    }

    /**
     * The entries of a form that take part in the check.
     *
     * @param form    the form
     * @param concept resolves a written identifier to a concept's nid; empty when the knowledge base lacks it
     * @return the entries whose topic is a concept, each with what its answer says
     */
    public static List<Asked> asked(Form form, Function<String, OptionalLong> concept) {
        List<Asked> asked = new ArrayList<>();
        for (Entry entry : form.entries()) {
            // the topic the entry states when answered, which a choice may set; else the entry's own.
            // An entry that adds to another entry's statement has no topic, and takes no part
            List<Field> fields = QuestionnaireText.stated(form, entry).map(QuestionnaireText.Stated::fields).orElse(entry.fields());
            Optional<String> identifier = field(fields, "topic").flatMap(Tokens::concept).flatMap(Tokens.Concept::identifier);
            if (identifier.isEmpty()) {
                continue;
            }
            OptionalLong topic = concept.apply(identifier.get());
            if (topic.isEmpty()) {
                continue;
            }
            Optional<Presence> presence = QuestionnaireText.stated(form, entry)
                    .flatMap(stated -> field(stated.fields(), "result")).flatMap(QuestionnaireChecks::presence);
            asked.add(new Asked(entry.id(), entry.label(), topic.getAsLong(), subject(fields, concept), presence));
        }
        // what an answer states beside its entry's own statement is read against the hierarchy as well
        for (Entry entry : form.entries()) {
            List<QuestionnaireText.Stated> beside = new ArrayList<>(QuestionnaireExplication.of(form, entry).beside());
            for (QuestionnaireText.Stated further : beside) {
                Optional<Tokens.Concept> written = field(further.fields(), "topic").flatMap(Tokens::concept);
                OptionalLong topic = written.flatMap(Tokens.Concept::identifier).map(concept).orElse(OptionalLong.empty());
                if (topic.isEmpty()) {
                    continue;
                }
                String label = written.map(Tokens.Concept::label).filter(name -> !name.isBlank()).orElse(entry.label());
                asked.add(new Asked(entry.id(), label, topic.getAsLong(), subject(further.fields(), concept),
                        field(further.fields(), "result").flatMap(QuestionnaireChecks::presence)));
            }
        }
        return asked;
    }

    /** Words that have no concept yet, as a field writes them; what follows them says what is to become of them. */
    private static final Pattern CANDIDATE = Pattern.compile("^candidate\\[([^\\]]*)]");

    /**
     * Who or what a statement with these fields is about. A subject the knowledge base has no concept
     * for is known by its identifier or its words, so it is the same as itself and as no other.
     */
    private static Subject subject(List<Field> fields, Function<String, OptionalLong> concept) {
        String written = field(fields, "subject_of_information").map(String::strip).orElse("");
        if (AnfStatement.isSubjectOfRecordAsWritten(written)) {
            return Subject.OF_RECORD;
        }
        Optional<String> identifier = Tokens.concept(written).flatMap(Tokens.Concept::identifier);
        OptionalLong nid = identifier.map(concept).orElse(OptionalLong.empty());
        if (nid.isPresent()) {
            return new Subject(nid, "");
        }
        Matcher words = CANDIDATE.matcher(written);
        return new Subject(OptionalLong.empty(), identifier.orElseGet(() -> words.find() ? words.group(1).strip() : written));
    }

    /** The value of the first field of a word. */
    private static Optional<String> field(List<Field> fields, String word) {
        return fields.stream().filter(field -> field.word().equals(word)).map(Field::value).findFirst();
    }

    /**
     * What a result says on the presence scale.
     *
     * @param result a result as a block writes it, an interval and its unit
     * @return present for {@code [1,1]} and absent for {@code [0,0]} of presence; empty for anything else
     */
    public static Optional<Presence> presence(String result) {
        Optional<Tokens.IntervalPrefix> read = Tokens.intervalPrefix(result);
        if (read.isEmpty()) {
            return Optional.empty();
        }
        Optional<Tokens.Concept> unit = Tokens.concept(read.get().rest());
        if (unit.isEmpty() || !unit.get().label().toLowerCase(Locale.ROOT).startsWith("presence")) {
            return Optional.empty();
        }
        Tokens.Interval interval = read.get().interval();
        if (interval.lower() == null || interval.upper() == null) {
            return Optional.empty();
        }
        if (interval.lower() == 1 && interval.upper() == 1) {
            return Optional.of(Presence.PRESENT);
        }
        if (interval.lower() == 0 && interval.upper() == 0) {
            return Optional.of(Presence.ABSENT);
        }
        return Optional.empty();
    }

    /**
     * The notes the answers give rise to. Only entries about the same subject are read against each other.
     *
     * @param asked     the entries that take part
     * @param hierarchy the knowledge base's hierarchy
     * @return the notes, in the order of the entries they stand beneath
     */
    public static List<Note> notes(List<Asked> asked, Hierarchy hierarchy) {
        List<Note> notes = new ArrayList<>();
        for (Asked entry : asked) {
            for (Asked other : asked) {
                if (entry == other || entry.topic() == other.topic() || !entry.subject().equals(other.subject())) {
                    continue;
                }
                boolean present = entry.presence().filter(Presence.PRESENT::equals).isPresent();
                boolean otherPresent = other.presence().filter(Presence.PRESENT::equals).isPresent();
                boolean absent = entry.presence().filter(Presence.ABSENT::equals).isPresent();
                boolean otherAbsent = other.presence().filter(Presence.ABSENT::equals).isPresent();
                if (present && otherAbsent && hierarchy.kindOf(entry.topic(), other.topic())) {
                    notes.add(new Note(entry.entry(), Kind.DISAGREES, entry.label() + " is a kind of " + other.label()
                            + " in this knowledge base, and " + other.label() + " is answered as absent."));
                } else if (absent && otherPresent && hierarchy.kindOf(other.topic(), entry.topic())) {
                    notes.add(new Note(entry.entry(), Kind.DISAGREES, other.label() + " is a kind of " + entry.label()
                            + " in this knowledge base, and " + other.label() + " is answered as present."));
                } else if (entry.presence().isEmpty() && otherPresent && !entry.entry().equals(other.entry())
                        && hierarchy.kindOf(other.topic(), entry.topic())) {
                    // one answer's statements are not said to follow from each other
                    notes.add(new Note(entry.entry(), Kind.FOLLOWS, "Present follows from " + other.label()
                            + ", which is a kind of " + entry.label() + " in this knowledge base."));
                }
            }
        }
        return notes;
    }
}
