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

import java.util.List;
import java.util.Objects;

/**
 * The clinical detail of an {@link AnfStatement}, as exactly one of three direction-of-fit
 * kinds — a {@link Performance} (what was observed or done), a {@link Request} (what is
 * asked for), or a {@link Narrative} (content that resists formalization). This sealed XOR
 * is ANF's central structural invariant: a statement carries <strong>precisely one</strong>
 * circumstance, and the impossible states (a request with a measured result, a narrative
 * with a priority) are made unrepresentable rather than merely discouraged. See
 * {@code anf-structural-definition}.
 *
 * <p>Every concept reference is an {@link AnfValue} (grounded, candidate, or clarify) and
 * every measured value is an {@link AnfStatement.Result}; nothing here is free text except
 * the narrative escape valve. Per IKE's no-post-coordination rule, each value names exactly
 * one pre-coordinated concept — the typed modifier fields (body site, method, laterality,
 * …) are first-class <em>circumstance</em> attributes, never refinements composed into the
 * topic. Compositional meaning belongs inside a concept's definition, not in a statement.
 *
 * <p>This is the typed home for what the lift's earlier (Demo&nbsp;0) model flattened to a
 * top-level {@code result}/{@code status}/{@code narrative}; the sealed kind lets the
 * renderer and the {@code emit_anf} tool switch over it exhaustively, so a new circumstance
 * is a compile error until handled everywhere.
 */
public sealed interface Circumstance
        permits Circumstance.Performance, Circumstance.Request, Circumstance.Narrative {

    /**
     * When the circumstance occurred or is requested — a time-valued measure; null when the
     * narrative leaves timing indeterminate.
     *
     * @return the timing measure, or null
     */
    AnfStatement.Result timing();

    /**
     * Why the performance was done or the request made — zero or more grounded purpose
     * concepts; never null (possibly empty).
     *
     * @return the purpose values
     */
    List<AnfValue> purpose();

    /**
     * The place of service: the place where the action was, or is to be, carried out. On a
     * performance it is where the action was done; on a request, where it is asked to be done;
     * on a narrative, where what is told took place. The value is a concept for a place: a
     * general one, such as a pharmacy, a hospital laboratory, a clinic or the patient's home, or
     * a particular one, such as the laboratory of one named hospital, which is a kind of each
     * general place that describes it. It is never free text, and never a part of the body,
     * which is the body site of a {@link Performance#bodySite() performance} or a
     * {@link Request#bodySite() request}. Who did it, such as a named pharmacist or technician,
     * is a participant, and the instrument or kit used is the device. Null when not stated.
     *
     * @return the place of service, or null
     */
    AnfValue placeOfService();

    /**
     * The performance circumstance: the clinical detail of an action or observation that has
     * occurred. The {@code result} is what was determined — a measured interval, or a
     * presence/absence result on the Presence scale — and the typed modifiers locate and
     * qualify the determination. Only the attributes relevant to the clinical element need be
     * populated; absent attributes are null.
     *
     * @param timing      when the determination occurred; null when not stated
     * @param purpose     why it was done; never null (possibly empty)
     * @param disposition what became of the act: not sought, sought but not obtained, in
     *                    progress with an interim result, or performed; a value, or null when
     *                    not stated (a statement carries no status: that is STAMP's word)
     * @param result      what was determined; null when the circumstance carries no result
     * @param healthRisk  the clinical-risk classification of the result (e.g. low, high,
     *                    critically high); a value, or null when not stated
     * @param normalRange the reference range of normal values for the determination; null
     *                    when not stated
     * @param bodySite    where on the body it was done; a value, or null when not stated
     * @param method      how the determination was made; a value, or null when not stated
     * @param laterality  left / right / bilateral; a value, or null when not stated
     * @param device      the instrument used; a value, or null when not stated
     * @param approach    the surgical approach or access route; a value, or null when not stated
     * @param specimenType       the kind of specimen; a value, or null when not stated
     * @param specimenSourceSite where the specimen came from; a value, or null when not stated
     * @param placeOfService the place where it was done, such as a pharmacy, a hospital
     *                    laboratory or a clinic; a value, or null when not stated
     * @param participants who performed or assisted; never null (possibly empty)
     */
    record Performance(
            AnfStatement.Result timing,
            List<AnfValue> purpose,
            AnfValue disposition,
            AnfStatement.Result result,
            AnfValue healthRisk,
            AnfStatement.Result normalRange,
            AnfValue bodySite,
            AnfValue method,
            AnfValue laterality,
            AnfValue device,
            AnfValue approach,
            AnfValue specimenType,
            AnfValue specimenSourceSite,
            AnfValue placeOfService,
            List<AnfStatement.Participant> participants) implements Circumstance {

        /** Defensively copies {@code purpose} and {@code participants}. */
        public Performance {
            purpose = (purpose == null) ? List.of() : List.copyOf(purpose);
            participants = (participants == null) ? List.of() : List.copyOf(participants);
        }

        /**
         * A performance with the attributes the lift has always carried, and none beyond them.
         *
         * @param timing      when the determination occurred
         * @param purpose     why it was done
         * @param disposition what became of the act
         * @param result      what was determined
         * @param healthRisk  the clinical-risk classification of the result
         * @param normalRange the reference range
         * @param bodySite    where on the body it was done
         * @param method      how the determination was made
         * @param laterality  left / right / bilateral
         */
        public Performance(AnfStatement.Result timing, List<AnfValue> purpose, AnfValue disposition,
                           AnfStatement.Result result, AnfValue healthRisk, AnfStatement.Result normalRange,
                           AnfValue bodySite, AnfValue method, AnfValue laterality) {
            this(timing, purpose, disposition, result, healthRisk, normalRange, bodySite, method, laterality,
                    null, null, null, null, null, List.of());
        }
    }

    /**
     * The request circumstance: the clinical detail of something asked for or ordered. The
     * {@code requestedResult} is the result sought; {@code repetition} carries a
     * frequency/duration schedule; {@code conditionalTrigger} carries the conditions for
     * execution as concept values (the nested associated-statement form is deferred). A request
     * names where on the body it is asked to be done as a performance names where it was done:
     * the body site and its laterality. Only relevant attributes are populated; absent attributes
     * are null/empty.
     *
     * @param timing             when execution is requested; null when not stated
     * @param purpose            the clinical indication; never null (possibly empty)
     * @param priority           routine / urgent / stat; a value, or null when not stated
     * @param requestedResult    the result sought; null when not stated
     * @param repetition         the frequency/duration schedule; null when not stated
     * @param conditionalTrigger conditions for execution, each a concept value; never null
     *                           (possibly empty)
     * @param method             how the request should be carried out; a value, or null
     * @param disposition        what became of the order: active, on hold, cancelled, completed;
     *                           a value, or null when not stated
     * @param device             the instrument to use; a value, or null when not stated
     * @param bodySite           where on the body it is asked to be done; a value, or null when
     *                           not stated
     * @param laterality         left / right / bilateral; a value, or null when not stated
     * @param placeOfService     the place where it is asked to be done, such as a pharmacy,
     *                           a hospital laboratory or a clinic; a value, or null
     * @param specimenType       the kind of specimen to collect; a value, or null when not stated
     * @param specimenSourceSite where the specimen is to come from; a value, or null
     * @param participants       who should perform; never null (possibly empty)
     */
    record Request(
            AnfStatement.Result timing,
            List<AnfValue> purpose,
            AnfValue priority,
            AnfStatement.Result requestedResult,
            Repetition repetition,
            List<AnfValue> conditionalTrigger,
            AnfValue method,
            AnfValue disposition,
            AnfValue device,
            AnfValue bodySite,
            AnfValue laterality,
            AnfValue placeOfService,
            AnfValue specimenType,
            AnfValue specimenSourceSite,
            List<AnfStatement.Participant> participants) implements Circumstance {

        /** Defensively copies {@code purpose}, {@code conditionalTrigger} and {@code participants}. */
        public Request {
            purpose = (purpose == null) ? List.of() : List.copyOf(purpose);
            conditionalTrigger = (conditionalTrigger == null) ? List.of() : List.copyOf(conditionalTrigger);
            participants = (participants == null) ? List.of() : List.copyOf(participants);
        }

        /**
         * A request with the attributes the lift has always carried, and none beyond them.
         *
         * @param timing             when execution is requested
         * @param purpose            the clinical indication
         * @param priority           routine / urgent / stat
         * @param requestedResult    the result sought
         * @param repetition         the frequency/duration schedule
         * @param conditionalTrigger conditions for execution
         * @param method             how the request should be carried out
         */
        public Request(AnfStatement.Result timing, List<AnfValue> purpose, AnfValue priority,
                       AnfStatement.Result requestedResult, Repetition repetition, List<AnfValue> conditionalTrigger,
                       AnfValue method) {
            this(timing, purpose, priority, requestedResult, repetition, conditionalTrigger, method,
                    null, null, null, null, null, null, null, List.of());
        }
    }

    /**
     * The narrative circumstance: the escape valve for clinical content that resists
     * structured representation. Its {@code text} is the only required content; timing,
     * purpose and place of service remain available because even unstructured content may be
     * situated in time, intent and place. Intended for infrequent use as a fallback, never as a
     * general-purpose text field.
     *
     * @param timing   when the narrative content applies; null when not stated
     * @param purpose  why it is recorded; never null (possibly empty)
     * @param text     the unstructured content; never null
     * @param placeOfService the place where what is told took place, such as a pharmacy, a
     *                 hospital laboratory or a clinic; a value, or null when not stated
     */
    record Narrative(
            AnfStatement.Result timing,
            List<AnfValue> purpose,
            String text,
            AnfValue placeOfService) implements Circumstance {

        /**
         * Validates and defensively copies the narrative circumstance.
         *
         * @throws NullPointerException if {@code text} is null
         */
        public Narrative {
            Objects.requireNonNull(text, "text");
            purpose = (purpose == null) ? List.of() : List.copyOf(purpose);
        }

        /**
         * A narrative that states no place of service.
         *
         * @param timing  when the narrative content applies
         * @param purpose why it is recorded
         * @param text    the unstructured content
         */
        public Narrative(AnfStatement.Result timing, List<AnfValue> purpose, String text) {
            this(timing, purpose, text, null);
        }
    }

    /**
     * A repetition schedule for a {@link Request} — the temporal pattern of recurring
     * execution, each component a time-valued {@link AnfStatement.Result} measure (the ANF
     * request-control model). All components are optional and null when not stated.
     *
     * @param periodStart     when the schedule begins
     * @param periodDuration  how long the schedule runs
     * @param eventSeparation the gap between successive events
     * @param eventDuration   how long each event lasts
     * @param eventFrequency  how often events occur
     */
    record Repetition(
            AnfStatement.Result periodStart,
            AnfStatement.Result periodDuration,
            AnfStatement.Result eventSeparation,
            AnfStatement.Result eventDuration,
            AnfStatement.Result eventFrequency) {
    }
}
