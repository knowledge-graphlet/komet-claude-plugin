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

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * The texts that one import reads: the record the person asked for and the record of each data
 * element it asks. Each is fetched, or read from its file, once, so the records that were compared
 * with those received earlier are the records that are brought in.
 *
 * <p>The elements of a form that is read from a file are read from files beside it; an element with
 * no such file is fetched.
 */
final class RecordTexts {

    /** What the import reads from files beside the form's, and how much it fetched: rows of its report. */
    private int beside;
    private int fetched;
    /** The elements whose record the import asked for and did not get, each with the reason. */
    private final Map<String, String> missing = new LinkedHashMap<>();

    private final BiFunction<CdeRecord.Kind, String, Optional<CdeImport.Source>> repository;
    private final Function<String, Optional<CdeImport.Source>> files;
    private final Optional<CdeImport.Source> file;
    private final Optional<CdeRecord> read;
    private final Optional<String> id;

    private final Map<String, Optional<CdeImport.Source>> had = new HashMap<>();
    private final Map<String, String> notFetched = new HashMap<>();
    private final Set<String> fromFiles = new HashSet<>();

    private RecordTexts(BiFunction<CdeRecord.Kind, String, Optional<CdeImport.Source>> repository, Function<String, Optional<CdeImport.Source>> files,
                        Optional<CdeImport.Source> file, Optional<String> id) {
        this.repository = repository;
        this.files = files;
        this.file = file;
        this.read = file.flatMap(RecordTexts::read);
        this.id = id.or(() -> read.map(CdeRecord::tinyId).filter(ReceivedRecords::isIdentifier));
        read.ifPresent(record -> had.put(ReceivedRecords.name(record), file));
    }

    /**
     * The texts of a record of the repository.
     *
     * @param id         its identifier
     * @param repository a record by its kind and its identifier, as the repository has it now
     * @return the texts
     */
    static RecordTexts fetched(String id, BiFunction<CdeRecord.Kind, String, Optional<CdeImport.Source>> repository) {
        return new RecordTexts(repository, element -> Optional.empty(), Optional.empty(), Optional.of(id));
    }

    /**
     * The texts of a record in a file.
     *
     * @param file       the file's text and name
     * @param beside     the record of an element in a file beside it, by the element's identifier
     * @param repository a record by its kind and its identifier, as the repository has it now
     * @return the texts
     */
    static RecordTexts ofFile(CdeImport.Source file, Function<String, Optional<CdeImport.Source>> beside,
                              BiFunction<CdeRecord.Kind, String, Optional<CdeImport.Source>> repository) {
        return new RecordTexts(repository, beside, Optional.of(file), Optional.empty());
    }

    /** A file's text as a record; empty when it is none, which the import says. */
    private static Optional<CdeRecord> read(CdeImport.Source file) {
        try {
            return Optional.of(CdeRecordReader.read(file.text()));
        } catch (RuntimeException notARecord) {
            return Optional.empty();
        }
    }

    /** @return the record's identifier; empty for a file that is not a record or has none */
    Optional<String> id() {
        return id;
    }

    /** @return whether the record is a form or an element, where a file says it */
    Optional<CdeRecord.Kind> kind() {
        return read.map(CdeRecord::kind);
    }

    /** @return the name of the file the record is read from; empty for a record of the repository */
    Optional<String> fileName() {
        return file.map(CdeImport.Source::from);
    }

    /** @return the questionnaire of an IKE Document that the record in the file keeps, when it keeps one an import would take */
    Optional<String> questionnaire() {
        return read.flatMap(record -> CdeToQuestionnaire.keptBlock(record.root())).filter(CdeToQuestionnaire::takes);
    }

    /**
     * The record itself.
     *
     * @return its text and where it came from
     * @throws CdeFetch.NotFetched when the repository has no record of the identifier, or does not answer with one
     */
    CdeImport.Source record() {
        return file.orElseGet(() -> CdeFetch.record(this::of, id.orElseThrow()));
    }

    /**
     * A record by its kind and its identifier: the one the person gave, one in a file beside it, or the repository's.
     *
     * @param kind the kind of record
     * @param id   its identifier
     * @return its text and where it came from; empty when the repository has no such record
     * @throws CdeFetch.NotFetched when the repository does not answer with a record, each time it is asked for
     */
    Optional<CdeImport.Source> of(CdeRecord.Kind kind, String id) {
        String name = (kind == CdeRecord.Kind.FORM ? "form-" : "de-") + id;
        if (notFetched.containsKey(name)) {
            throw new CdeFetch.NotFetched(notFetched.get(name));
        }
        Optional<CdeImport.Source> text = had.get(name);
        if (text == null) {
            text = kind == CdeRecord.Kind.ELEMENT ? files.apply(id) : Optional.empty();
            if (text.isPresent()) {
                fromFiles.add(name);
            } else {
                try {
                    text = repository.apply(kind, id);
                } catch (CdeFetch.NotFetched failure) {
                    notFetched.put(name, failure.getMessage());
                    throw failure;
                }
            }
            had.put(name, text);
        }
        return text;
    }

    /**
     * The record of an element that the import asks for, counted for its report.
     *
     * @param id the element's identifier
     * @return its text and where it came from; empty when it is not to be had
     */
    Optional<CdeImport.Source> element(String id) {
        if (!ReceivedRecords.isIdentifier(id)) {
            return Optional.empty();
        }
        try {
            Optional<CdeImport.Source> text = of(CdeRecord.Kind.ELEMENT, id);
            if (text.isPresent()) {
                if (fromFiles.contains("de-" + id)) {
                    beside++;
                } else {
                    fetched++;
                }
            }
            return text;
        } catch (CdeFetch.NotFetched failure) {
            missing.put(id, failure.getMessage());
            return Optional.empty();
        }
    }

    /** @return the elements whose record the import asked for and could not be fetched, each with the reason */
    Map<String, String> missing() {
        return missing;
    }

    /** Adds to the report of the import where each element's record came from, and which could not be fetched. */
    void count(CdeExchangeReport report) {
        if (beside > 0) {
            report.count("element records read from files beside the form", beside);
        }
        if (fetched > 0) {
            report.count("element records fetched from the NIH CDE Repository", fetched);
        }
        missing.forEach((element, why) -> report.note("not-read", "the record of an element that could not be fetched",
                CdeToQuestionnaire.REGISTRY + element + ": " + why));
    }
}
