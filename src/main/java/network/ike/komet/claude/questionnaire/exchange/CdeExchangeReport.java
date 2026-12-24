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

/**
 * What one import did with one record: what it wrote, what the record has that the questionnaire
 * block has no line for, where a form's copy of an element differs from the element's own record,
 * and where every field of the record went. Nothing is left out without a row here.
 *
 * <p>The kinds of row:
 * <ul>
 *   <li>{@code count}: how many of a thing the import met or wrote;</li>
 *   <li>{@code no-line}: a part of the record that the block has no line for, one row for each;</li>
 *   <li>{@code changed}: a text the import did not write exactly as the record has it;</li>
 *   <li>{@code differs}: a place where the form's copy of an element is not the element's own record;</li>
 *   <li>{@code concept}: a code whose concept the knowledge base has, with the concept's name and its UUID;</li>
 *   <li>{@code no-concept}: a code that the knowledge base has no concept for;</li>
 *   <li>{@code field}: a field of the record, how many values it has, and where they stand in the document.</li>
 * </ul>
 * An export adds three kinds:
 * <ul>
 *   <li>{@code reworded}: a text of the registry that the document has in other words; the field is written as received;</li>
 *   <li>{@code author}: a part of the document that the record has no place for, kept in the block's own text;</li>
 *   <li>{@code not-in-document}: a part of the record that the document does not have, written as received.</li>
 * </ul>
 */
public final class CdeExchangeReport {

    /** The names of a row's five columns, as the first line of the report written as a table. */
    public static final String HEADER = "record\tkind\titem\tcount\tdetail";

    /**
     * One row of a report.
     *
     * @param record the record the row is about, as {@code form-FJKBiPuDC}
     * @param kind   the kind of row
     * @param item   what the row counts or names
     * @param count  how many
     * @param detail the particular text, place or reason; empty for a plain count
     */
    public record Row(String record, String kind, String item, int count, String detail) {

        /** @return the row as one line of a table, its columns separated by tabs */
        public String line() {
            return String.join("\t", record, kind, oneLine(item), Integer.toString(count), oneLine(detail));
        }
    }

    private final String record;
    private final Map<String, Integer> counts = new LinkedHashMap<>();
    private final Map<String, Integer> noLines = new LinkedHashMap<>();
    private final List<Row> rows = new ArrayList<>();
    private final Map<String, Integer> notes = new LinkedHashMap<>();
    private int differences;
    private int changes;
    private int valuesPlaced;
    private int valuesNotPlaced;

    CdeExchangeReport(String record) {
        this.record = record;
    }

    void count(String item) {
        count(item, 1);
    }

    void count(String item, int by) {
        counts.merge(item, by, Integer::sum);
    }

    int counted(String item) {
        return counts.getOrDefault(item, 0);
    }

    /** A part of the record that the block has no line for. */
    void noLine(String item, String detail) {
        noLines.merge(item, 1, Integer::sum);
        rows.add(row("no-line", item, 1, detail));
    }

    int noLines(String item) {
        return noLines.getOrDefault(item, 0);
    }

    /** A text the import wrote in another way than the record has it. */
    void changed(String item, String detail) {
        changes++;
        rows.add(row("changed", item, 1, detail));
    }

    /** A place where the form's copy of an element is not the element's own record. */
    void differs(String item, String detail) {
        differences++;
        rows.add(row("differs", item, 1, detail));
    }

    /** A row of another kind: what the writer of stage 2 did, or found, for one line or one part. */
    void note(String kind, String item, String detail) {
        note(kind, item, 1, detail);
    }

    /** A row of another kind that says how many. */
    void note(String kind, String item, int count, String detail) {
        notes.merge(kind, 1, Integer::sum);
        rows.add(row(kind, item, count, detail));
    }

    /** How many rows of a kind were noted. */
    int noted(String kind) {
        return notes.getOrDefault(kind, 0);
    }

    /** How many rows of a kind the report has, whichever way they were added. */
    int of(String kind) {
        return (int) rows.stream().filter(row -> row.kind().equals(kind)).count();
    }

    /** A field of the record: how many values it has and where they stand in the document; an empty place is none. */
    void field(String of, String path, int values, String place) {
        if (place.isEmpty()) {
            valuesNotPlaced += values;
        } else {
            valuesPlaced += values;
        }
        rows.add(row("field", of + " " + path, values, place.isEmpty() ? "no place in the document" : place));
    }

    /** @return every row, the counts first */
    public List<Row> entries() {
        List<Row> all = new ArrayList<>();
        counts.forEach((item, count) -> all.add(row("count", item, count, "")));
        noLines.forEach((item, count) -> all.add(row("count", "no line: " + item, count, "")));
        all.add(row("count", "values of the records with a place in the document", valuesPlaced, ""));
        all.add(row("count", "values of the records with no place in the document", valuesNotPlaced, ""));
        all.addAll(rows);
        return all;
    }

    /** @return every row as one line of a table, the counts first, under the header */
    public List<String> rows() {
        List<String> all = new ArrayList<>();
        all.add(HEADER);
        entries().forEach(row -> all.add(row.line()));
        return all;
    }

    /** @return the record the report is about, as {@code form-FJKBiPuDC} */
    public String record() {
        return record;
    }

    /** @return one line on the import */
    public String summary() {
        StringBuilder noLine = new StringBuilder();
        noLines.forEach((item, count) -> noLine.append(noLine.isEmpty() ? "" : ", ").append(count).append(" ").append(item));
        return counted("questions in the record") + " questions, " + counted("entries written") + " written as entries with "
                + counted("choice lines written") + " choice lines, " + counted("elements declared") + " elements declared"
                + (noLine.isEmpty() ? "" : "; no line: " + noLine)
                + "; " + differences + " differences between the form's copy and the elements' own records"
                + "; " + changes + " texts written in another way"
                + "; " + valuesPlaced + " values with a place in the document, " + valuesNotPlaced + " with none";
    }

    private Row row(String kind, String item, int count, String detail) {
        return new Row(record, kind, item, count, detail);
    }

    private static String oneLine(String text) {
        return text.replace("\t", " ").replace("\r", "").replace("\n", "\\n");
    }
}
