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
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The report of an import and of an export in words for the author: one sentence for the status
 * line, and the list of what the author should know, which Komet shows in Warnings and Errors.
 *
 * <p>The list has the rows of the report that say something was left out, written in another
 * way, or found to differ. The counts, and the row of each field of the record, are not in it.
 */
final class CdeReportText {

    /** The most rows a list has; beyond them it says how many more there are. */
    static final int ROWS = 40;

    /** Where the list is, at the end of a sentence that has one. */
    static final String SEE_LIST = " The list is in Warnings and Errors.";

    /** The kinds of row an author should know of, each with the words that begin its line. */
    private static final Map<String, String> KINDS = Map.of(
            "refused", "Not brought in",
            "not-read", "Not read",
            "no-line", "No line in the questionnaire",
            "changed", "Written in another way",
            "differs", "The form's copy differs from the element's record",
            "reworded", "In other words in the document",
            "not-in-document", "In the record and not in the document");

    private static final List<String> ORDER = List.of("refused", "not-read", "no-line", "changed", "differs", "reworded", "not-in-document");

    private CdeReportText() {
    }

    /** @return the rows of a report that an author should know of, in the order of their kinds */
    static List<CdeExchangeReport.Row> notable(CdeExchangeReport report) {
        List<CdeExchangeReport.Row> rows = new ArrayList<>();
        for (String kind : ORDER) {
            report.entries().stream().filter(row -> row.kind().equals(kind)).forEach(rows::add);
        }
        return rows;
    }

    /**
     * The list for Warnings and Errors.
     *
     * @param first  the sentence the list begins with: what was brought in or written
     * @param report the report
     * @return the list, a line to a row; empty when no row is one an author should know of
     */
    static Optional<String> list(String first, CdeExchangeReport report) {
        List<CdeExchangeReport.Row> rows = notable(report);
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        StringBuilder list = new StringBuilder(first);
        rows.stream().limit(ROWS).forEach(row -> list.append("\n- ").append(KINDS.get(row.kind())).append(": ").append(row.item())
                .append(row.count() > 1 ? " (" + row.count() + ")" : "").append(row.detail().isBlank() ? "" : " — " + row.detail()));
        if (rows.size() > ROWS) {
            list.append("\n- and ").append(rows.size() - ROWS).append(" more");
        }
        return Optional.of(list.toString());
    }

    /**
     * The sentence of an import.
     *
     * @param imported    what the import gave
     * @param writtenFrom the title of the IKE Document of this knowledge base that the record was written from, if it names one
     * @return the sentence
     */
    static String brought(CdeImport.Imported imported, Optional<String> writtenFrom) {
        CdeExchangeReport report = imported.report();
        boolean form = report.record().startsWith("form-");
        StringBuilder sentence = new StringBuilder("Brought in ").append(imported.title()).append(" (").append(imported.record()).append(")");
        if (report.counted("the block is the IKE Document's own, kept in the record's properties") > 0) {
            sentence.append(", with the questionnaire that the record keeps from an IKE Document");
        } else if (form) {
            sentence.append(": ").append(many(report.counted("questions in the record"), "question")).append(", ")
                    .append(report.counted("entries written")).append(" written as ").append(report.counted("entries written") == 1 ? "an entry" : "entries");
        } else {
            sentence.append(report.counted("entries written") > 0 ? ", written as an entry" : ", which has no line in the questionnaire yet");
        }
        sentence.append('.');
        int noLine = report.of("no-line");
        int changed = report.of("changed");
        int differs = report.of("differs");
        int notRead = report.of("not-read");
        int reworded = report.of("reworded");
        List<String> said = new ArrayList<>();
        if (noLine > 0) {
            said.add(many(noLine, "part") + " of the record " + (noLine == 1 ? "has" : "have") + " no line in the questionnaire");
        }
        if (changed > 0) {
            said.add(many(changed, "text") + (changed == 1 ? " is" : " are") + " written in another way");
        }
        if (differs > 0) {
            said.add("the form's copy differs from an element's record in " + many(differs, "place"));
        }
        if (notRead > 0) {
            said.add(many(notRead, "element's record", "elements' records") + " could not be read");
        }
        if (reworded > 0) {
            said.add(many(reworded, "text") + " of the registry " + (reworded == 1 ? "is" : "are") + " in other words in the questionnaire");
        }
        if (!said.isEmpty()) {
            sentence.append(' ').append(capital(String.join(", ", said))).append('.').append(SEE_LIST);
        }
        writtenFrom.ifPresent(title -> sentence.append(" The record was written from ").append(title)
                .append(", which is in this knowledge base: this is a new document beside it."));
        sentence.append(" The record as received is kept in a second document, ").append(imported.receivedTitle())
                .append(". Both are saved only in this knowledge base.");
        return sentence.toString();
    }

    /**
     * The sentence of an export.
     *
     * @param exported what the export gave
     * @param file     where the record was written, as the person reads it
     * @return the sentence
     */
    static String exported(CdeExport.Exported exported, String file) {
        CdeExchangeReport report = exported.report();
        StringBuilder sentence = new StringBuilder("Wrote ").append(file).append(": ");
        if (!exported.kept()) {
            sentence.append("the record as received. Its fields give the questionnaire back, so nothing is added.");
            return sentence.toString();
        }
        sentence.append("the record as received, with the questionnaire kept in its properties and named in its ids.");
        int own = report.counted("lines that are the author's");
        int reworded = report.of("reworded");
        int missing = report.of("not-in-document");
        List<String> said = new ArrayList<>();
        if (own > 0) {
            said.add(many(own, "line") + (own == 1 ? " is" : " are") + " the author's");
        }
        if (reworded > 0) {
            said.add(many(reworded, "text") + " of the registry " + (reworded == 1 ? "is" : "are") + " in other words in the questionnaire, and "
                    + (reworded == 1 ? "is" : "are") + " written as received in the record's fields");
        }
        if (missing > 0) {
            said.add(many(missing, "part") + " of the record " + (missing == 1 ? "is" : "are") + " not in the questionnaire");
        }
        if (!said.isEmpty()) {
            sentence.append(' ').append(capital(String.join(", ", said))).append('.');
        }
        if (reworded + missing > 0) {
            sentence.append(SEE_LIST);
        }
        return sentence.toString();
    }

    private static String many(int count, String one) {
        return many(count, one, one + "s");
    }

    private static String many(int count, String one, String several) {
        return count + " " + (count == 1 ? one : several);
    }

    private static String capital(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
