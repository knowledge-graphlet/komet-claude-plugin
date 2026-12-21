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
package network.ike.komet.claude.anf;

import dev.ikm.tinkar.common.util.uuid.UuidUtil;

import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The validated kernel of a clinical statement lifted into Analysis Normal Form — a typed,
 * sealed value that both downstream forms (the rich card and the ANF-in-AsciiDoc canonical
 * form) project from, so a statement and its document cannot disagree.
 *
 * <p>The envelope separates concept identity (the {@link #topic}) from assertion structure
 * (the {@link #circumstance}): the topic is exactly one pre-coordinated concept with no
 * polarity, subject, context, or temporality, and the circumstance is exactly one of
 * {@link Circumstance.Performance}, {@link Circumstance.Request}, or
 * {@link Circumstance.Narrative} — the {@code {XOR}} the canon repeats as its central
 * invariant. Polarity is a result on the Presence scale inside the circumstance, never a
 * negated topic (the SWEC resolution). See {@code dev-anf-narrative-lift} and
 * {@code anf-structural-definition}.
 *
 * <p>The envelope carries every axis the structural definition names except the associated
 * statements: the subject of record, the authors and the statement time sit beside the topic
 * and the subject of information. A note supplies the first three when a statement leaves them
 * out, so a lift from a note need not repeat them; a statement states them only where it differs.
 * Associated statements stay with the statement tree, which can reference another statement; the
 * record has no identity for one.
 *
 * @param statementType        whether the statement describes a performance, a request, or
 *                             unstructured narrative; must match the {@code circumstance}
 *                             kind
 * @param topic                the clinical topic — exactly one pre-coordinated concept (a
 *                             {@link AnfValue.Grounded}, or an {@link AnfValue.Candidate} when
 *                             none exists yet); carries no polarity, subject, context, or
 *                             temporality; may be null only for a pure narrative statement
 * @param subjectOfInformation who or what the statement is about when that is not the subject
 *                             of record — a family-member relationship (family history), a
 *                             fetus, a donor organ; null means the statement is about the
 *                             subject of record (defaulted)
 * @param circumstance         the clinical detail as exactly one performance, request, or
 *                             narrative circumstance; never null
 * @param subjectOfRecord      who the statement is about, with the participant's role; null
 *                             when the statement leaves it to its note
 * @param authors              who made the statement, each with a role; never null (empty when
 *                             the statement leaves it to its note)
 * @param statementTime        when the statement was made, a time-valued measure; null when the
 *                             statement leaves it to its note
 */
public record AnfStatement(
        Type statementType,
        AnfValue topic,
        AnfValue subjectOfInformation,
        Circumstance circumstance,
        Participant subjectOfRecord,
        List<Participant> authors,
        Result statementTime) {

    /**
     * Validates the statement.
     *
     * @throws NullPointerException     if {@code statementType} or {@code circumstance} is null
     * @throws IllegalArgumentException if {@code statementType} does not match the kind of
     *                                  {@code circumstance} (a cross-field invariant the
     *                                  record components cannot enforce individually)
     */
    public AnfStatement {
        Objects.requireNonNull(statementType, "statementType");
        Objects.requireNonNull(circumstance, "circumstance");
        authors = (authors == null) ? List.of() : List.copyOf(authors);
        boolean matches = switch (circumstance) {
            case Circumstance.Performance performance -> statementType == Type.PERFORMANCE;
            case Circumstance.Request request -> statementType == Type.REQUEST;
            case Circumstance.Narrative narrative -> statementType == Type.NARRATIVE;
        };
        if (!matches) {
            throw new IllegalArgumentException(
                    "statementType " + statementType + " does not match circumstance kind "
                            + circumstance.getClass().getSimpleName());
        }
    }

    /**
     * A statement whose envelope leaves the subject of record, the authors and the statement
     * time to its note.
     *
     * @param statementType        whether the statement describes a performance, a request, or
     *                             unstructured narrative
     * @param topic                the clinical topic
     * @param subjectOfInformation who or what the statement is about, when not the subject of
     *                             record
     * @param circumstance         the clinical detail
     */
    public AnfStatement(Type statementType, AnfValue topic, AnfValue subjectOfInformation, Circumstance circumstance) {
        this(statementType, topic, subjectOfInformation, circumstance, null, List.of(), null);
    }

    /**
     * This statement with another circumstance of the same kind, its envelope kept.
     *
     * @param replacement the circumstance
     * @return the statement
     */
    public AnfStatement withCircumstance(Circumstance replacement) {
        return new AnfStatement(statementType, topic, subjectOfInformation, replacement, subjectOfRecord, authors,
                statementTime);
    }

    /**
     * This statement with another topic, the rest kept.
     *
     * @param replacement the topic
     * @return the statement
     */
    public AnfStatement withTopic(AnfValue replacement) {
        return new AnfStatement(statementType, replacement, subjectOfInformation, circumstance, subjectOfRecord,
                authors, statementTime);
    }

    /**
     * This statement with another subject of information, the rest kept.
     *
     * @param replacement the subject of information
     * @return the statement
     */
    public AnfStatement withSubjectOfInformation(AnfValue replacement) {
        return new AnfStatement(statementType, topic, replacement, circumstance, subjectOfRecord, authors,
                statementTime);
    }

    /**
     * SNOMED CT's identifier of the concept "Subject of record": what a statement names as its
     * subject of information when it says outright that it is about the subject of its record.
     */
    public static final String SUBJECT_OF_RECORD_SCTID = "410604004";

    /** That concept's identity in a knowledge base, which a block writes when the concept has no SNOMED CT identifier there. */
    private static final String SUBJECT_OF_RECORD_UUID = UuidUtil.fromSNOMED(SUBJECT_OF_RECORD_SCTID).toString();

    /** The identifier a block writes after a concept, {@code @id=410604004}. */
    private static final Pattern WRITTEN_IDENTIFIER = Pattern.compile("@id=([^\\s\\]]+)");

    /**
     * Whether the statement is about the subject of its record: it names no subject of
     * information, or names the subject of record itself. A document's statements are about the
     * subject of its record unless one says otherwise, as the entries of a clinical document are
     * about its patient; such a statement is not set under a heading of its own.
     *
     * @return whether the statement is about the subject of its record
     */
    public boolean aboutSubjectOfRecord() {
        return isSubjectOfRecord(subjectOfInformation);
    }

    /**
     * Whether a subject of information is the subject of the record.
     *
     * @param subject the subject of information; null when a statement names none
     * @return true for none and for the concept "Subject of record"; false for any other
     *         concept, and for words that have no concept yet
     */
    public static boolean isSubjectOfRecord(AnfValue subject) {
        return switch (subject) {
            case null -> true;
            case AnfValue.Grounded grounded -> namesSubjectOfRecord(grounded.identifier())
                    || namesSubjectOfRecord(grounded.publicId());
            default -> false;
        };
    }

    /**
     * Whether a subject of information, as a block writes it, is the subject of the record: what
     * a reader of the text alone, with no knowledge base, goes by.
     *
     * @param written the field's value as written, {@code k:SubjectOfRecord[Subject of record]
     *                @id=410604004}; null or blank when the block names none
     * @return true for none and for the concept "Subject of record"
     */
    public static boolean isSubjectOfRecordAsWritten(String written) {
        if (written == null || written.isBlank()) {
            return true;
        }
        Matcher identifier = WRITTEN_IDENTIFIER.matcher(written);
        return identifier.find() && namesSubjectOfRecord(identifier.group(1));
    }

    /** Whether one of a concept's identifiers, written one after another with commas between, is that of "Subject of record". */
    private static boolean namesSubjectOfRecord(String identifiers) {
        for (String identifier : identifiers.split(",")) {
            String one = identifier.strip();
            if (one.equals(SUBJECT_OF_RECORD_SCTID) || one.equalsIgnoreCase(SUBJECT_OF_RECORD_UUID)) {
                return true;
            }
        }
        return false;
    }

    /**
     * A participant in a statement — its subject of record, an author, or one who performed or is
     * to perform it — as a concept with the role the participant takes.
     *
     * @param participant the participant concept; never null
     * @param role        the participant's role; null when not stated
     */
    public record Participant(AnfValue participant, AnfValue role) {
        /**
         * Validates the participant.
         *
         * @throws NullPointerException if {@code participant} is null
         */
        public Participant {
            Objects.requireNonNull(participant, "participant");
        }
    }

    /**
     * The direction-of-fit classification of a statement (a closed vocabulary), kept in
     * lockstep with the {@link Circumstance} kind by the constructor invariant.
     * <em>Performance</em> describes what was done or observed (the result is measured);
     * <em>Request</em> describes what is asked for (the result is sought); <em>Narrative</em>
     * is the escape valve for content not yet lifted.
     */
    public enum Type { PERFORMANCE, REQUEST, NARRATIVE }

    /**
     * A result as a bounded interval together with a grounded measure semantic (the unit or
     * coordinate system that makes the number meaningful). Presence is the interval
     * {@code [1, ∞)} on the Presence scale and absence is {@code [0, 0]} — a result, never a
     * negated concept (the SWEC resolution).
     *
     * @param lowerBound        the lower bound; null denotes an unbounded lower side
     * @param upperBound        the upper bound; null denotes an unbounded upper side
     * @param includeLowerBound whether the lower bound is inclusive
     * @param includeUpperBound whether the upper bound is inclusive
     * @param measureSemantic   the grounded unit / scale concept; never null
     * @param resolution        the significant digits or precision of the bounds; null when not
     *                          stated
     */
    public record Result(Double lowerBound, Double upperBound,
                         boolean includeLowerBound, boolean includeUpperBound,
                         AnfValue measureSemantic, Double resolution) {
        /**
         * Validates the result.
         *
         * @throws NullPointerException if {@code measureSemantic} is null
         */
        public Result {
            Objects.requireNonNull(measureSemantic, "measureSemantic");
        }

        /**
         * A result whose resolution is not stated.
         *
         * @param lowerBound        the lower bound; null denotes an unbounded lower side
         * @param upperBound        the upper bound; null denotes an unbounded upper side
         * @param includeLowerBound whether the lower bound is inclusive
         * @param includeUpperBound whether the upper bound is inclusive
         * @param measureSemantic   the grounded unit / scale concept; never null
         */
        public Result(Double lowerBound, Double upperBound, boolean includeLowerBound, boolean includeUpperBound,
                      AnfValue measureSemantic) {
            this(lowerBound, upperBound, includeLowerBound, includeUpperBound, measureSemantic, null);
        }
    }
}
