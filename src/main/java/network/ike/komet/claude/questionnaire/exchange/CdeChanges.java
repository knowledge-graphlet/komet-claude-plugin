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

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * What the NIH CDE Repository has changed in the records of an IKE Document since they were
 * received: the record the document was made from and the record of each element that was kept
 * with it, each compared with the record the repository gives now ({@link CdeComparison}). An
 * import from a file compares with the file's record in the same way.
 *
 * <p>Four answers are kept apart, for they are not the same: a record is as it was received, it
 * differs, the repository no longer has it, or it was not fetched. Of a record that was not
 * fetched nothing is known, and it is never counted as one that does not differ.
 *
 * @param title      the name of the record the document was made from, as received
 * @param record     that record, as {@code nih-cde:FJKBiPuDC}
 * @param received   when it was received; empty when the document that keeps it does not say
 * @param records    what was found of each record, the document's own first
 * @param sameBlock  whether an import of the records as they are now would write the questionnaire
 *                   that the fields of the records as received give; empty when a record was not
 *                   fetched or is gone, so that this is not known
 */
record CdeChanges(String title, String record, Optional<Instant> received, List<One> records, Optional<Boolean> sameBlock) {

    CdeChanges {
        records = List.copyOf(records);
    }

    /** How a record stands with what was received. */
    enum State { SAME, DIFFERS, GONE, NOT_FETCHED }

    /**
     * What was found of one record.
     *
     * @param name        its name here, as {@code form-FJKBiPuDC}
     * @param state       how it stands
     * @param differences what differs; empty but for {@link State#DIFFERS}
     * @param hidden      how many fields the repository hides from a reader who is not signed in, which were not compared
     * @param changed     when the repository says it was last changed, if that is after it was received
     * @param reason      why it was not fetched, in words for the person; empty but for {@link State#NOT_FETCHED}
     */
    record One(String name, State state, List<CdeComparison.Difference> differences, int hidden, Optional<Instant> changed, String reason) {
        One {
            differences = List.copyOf(differences);
        }

        static One of(String name, State state, String reason) {
            return new One(name, state, List.of(), 0, Optional.empty(), reason);
        }
    }

    /** @return the records that stand so */
    List<One> in(State state) {
        return records.stream().filter(one -> one.state() == state).toList();
    }

    /** @return whether every record was compared and none differs: the only answer that says nothing has changed */
    boolean nothingDiffers() {
        return in(State.SAME).size() == records.size();
    }

    /**
     * @param difference one more difference of the document's own record, that a comparison of the records' fields does not find
     * @return these changes with it; the questionnaire of an import now is then another
     */
    CdeChanges with(CdeComparison.Difference difference) {
        One own = records.getFirst();
        List<CdeComparison.Difference> differences = new ArrayList<>(own.differences());
        differences.add(difference);
        List<One> all = new ArrayList<>(records);
        all.set(0, new One(own.name(), State.DIFFERS, differences, own.hidden(), own.changed(), own.reason()));
        return new CdeChanges(title, record, received, all, sameBlock.map(same -> false));
    }

    /** @return how many differences there are, of all the records */
    int differences() {
        return records.stream().mapToInt(one -> one.differences().size()).sum();
    }

    /** @return how many fields were not compared because the repository hides them */
    int hidden() {
        return records.stream().mapToInt(One::hidden).sum();
    }

    /**
     * Compares the records a document keeps with those the repository gives now. Nothing is written.
     *
     * @param record     the record the IKE Document was made from, as {@code nih-cde:FJKBiPuDC}
     * @param document   the text of the document that keeps the records as received
     * @param repository a record by its kind and its identifier, as the repository has it now; empty when it has no such record
     * @return what differs
     * @throws CdeFetch.NotFetched      when the document's own record was not fetched, so that nothing is known
     * @throws ReceivedRecords.NotKept  when a record is no longer the text that was received, or is not there
     */
    static CdeChanges since(String record, String document, BiFunction<CdeRecord.Kind, String, Optional<CdeImport.Source>> repository) {
        String id = record.substring(CdeToQuestionnaire.REGISTRY.length());
        List<ReceivedRecords.Received> kept = ReceivedRecords.read(document);
        ReceivedRecords.Received own = ReceivedRecords.own(kept, id).orElseThrow(() -> new ReceivedRecords.NotKept(
                "The record " + record + " as received is not in the document that should keep it."));
        Optional<Instant> received = ReceivedRecords.when(document);

        Map<String, CdeRecord> before = new LinkedHashMap<>();
        Map<String, CdeRecord> after = new LinkedHashMap<>();
        List<One> records = new ArrayList<>();
        records.add(compared(own, received, repository, before, after, true));
        for (ReceivedRecords.Received each : kept) {
            if (!each.name().equals(own.name())) {
                records.add(compared(each, received, repository, before, after, false));
            }
        }
        Optional<Boolean> same = after.size() < records.size() ? Optional.empty()
                : Optional.of(block(own.name(), before).equals(block(own.name(), after)));
        return new CdeChanges(CdeToQuestionnaire.oneLine(before.get(own.name()).name()), record, received, records, same);
    }

    private static One compared(ReceivedRecords.Received kept, Optional<Instant> received, BiFunction<CdeRecord.Kind, String, Optional<CdeImport.Source>> repository,
                                Map<String, CdeRecord> before, Map<String, CdeRecord> after, boolean own) {
        CdeRecord then = asTheRepositoryGaveIt(kept.record());
        before.put(kept.name(), then);
        CdeRecord now;
        try {
            Optional<CdeImport.Source> source = repository.apply(then.kind(), then.tinyId());
            if (source.isEmpty()) {
                return One.of(kept.name(), State.GONE, "");
            }
            now = read(then, source.get());
        } catch (CdeFetch.NotFetched failure) {
            if (own) {
                throw failure;
            }
            return One.of(kept.name(), State.NOT_FETCHED, failure.getMessage());
        }
        after.put(kept.name(), now);
        CdeComparison.Found found = CdeComparison.between(then, now);
        Optional<Instant> changed = now.updated().filter(at -> received.isPresent() && at.isAfter(received.get()));
        return new One(kept.name(), found.differences().isEmpty() ? State.SAME : State.DIFFERS, found.differences(), found.hidden(), changed, "");
    }

    /** What was fetched, read as the record asked for: a text that is another thing says nothing about the record. */
    private static CdeRecord read(CdeRecord asked, CdeImport.Source source) {
        CdeRecord now;
        try {
            now = CdeRecordReader.read(source.text());
        } catch (RuntimeException notRead) {
            throw new CdeFetch.NotFetched(gave(source) + " is not a record that can be read.");
        }
        if (now.kind() != asked.kind() || !now.tinyId().equals(asked.tinyId())) {
            throw new CdeFetch.NotFetched(gave(source) + " is another record.");
        }
        return asTheRepositoryGaveIt(now);
    }

    /** A text that was fetched, or one that an import read from a file, as the subject of a sentence. */
    private static String gave(CdeImport.Source source) {
        return (source.from().startsWith("https://") ? "What the NIH CDE Repository gave at " : "What is in the file ") + source.from();
    }

    /**
     * A record without what an IKE Document's export added to it. An exported file keeps the
     * questionnaire and its ids, which the repository never had, whether the record was brought in
     * from that file or is compared with it.
     */
    private static CdeRecord asTheRepositoryGaveIt(CdeRecord kept) {
        CdeRecord record = new CdeRecord(kept.kind(), kept.format(), kept.root().copy(), kept.unknownLists());
        QuestionnaireToCde.drop(record.root());
        return record;
    }

    /** The questionnaire block that the fields of a document's records give. */
    private static String block(String own, Map<String, CdeRecord> records) {
        CdeRecord record = records.get(own);
        Function<String, Optional<CdeRecord>> elements = id -> Optional.ofNullable(records.get("de-" + id));
        return (record.kind() == CdeRecord.Kind.FORM ? CdeToQuestionnaire.fields(record, elements) : CdeToQuestionnaire.fieldsOfElement(record)).block();
    }
}
