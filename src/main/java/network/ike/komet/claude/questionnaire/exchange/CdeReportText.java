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
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * The report of an import and of an export, and what a comparison found, in words for the author:
 * one sentence for the status line, and the list of what the author should know, which Komet
 * shows in Warnings and Errors.
 *
 * <p>The list has the rows of the report that say something was left out, written in another
 * way, or found to differ. The counts, and the row of each field of the record, are not in it.
 */
final class CdeReportText {

    /** The most rows a list has; beyond them it says how many more there are. */
    static final int ROWS = 40;

    /** The most lines the list of a comparison has: no document keeps them all, as it does the report of an import. */
    static final int DIFFERENCES = 200;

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
        List<String> lines = new ArrayList<>(notable(report).stream().map(row -> KINDS.get(row.kind()) + ": " + row.item()
                + (row.count() > 1 ? " (" + row.count() + ")" : "") + (row.detail().isBlank() ? "" : " — " + row.detail())).toList());
        codes(report).ifPresent(lines::add);
        if (lines.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(list(first, lines, ROWS));
    }

    /** The longest name of a terminology that a sentence says: a record can have a whole description where the name belongs. */
    private static final int TERMINOLOGY = 24;

    /** The terminology of a code of a report, as {@code NCIt} of {@code NCIt:C16210}. */
    private static String terminology(String code) {
        String named = code.substring(0, code.indexOf(':'));
        return named.length() > TERMINOLOGY ? "others" : named;
    }

    /**
     * One line for the codes that the knowledge base has no concept for: how many of how many, by
     * terminology. Each code is a row of the report that the document with the record keeps.
     */
    private static Optional<String> codes(CdeExchangeReport report) {
        Map<String, Integer> without = new TreeMap<>();
        report.entries().stream().filter(row -> row.kind().equals("no-concept"))
                .forEach(row -> without.merge(terminology(row.item()), 1, Integer::sum));
        if (without.isEmpty()) {
            return Optional.empty();
        }
        int missing = report.of("no-concept");
        int all = missing + report.of("concept");
        String many = missing == all ? all == 1 ? "the record's one code has" : "none of the record's " + all + " codes has"
                : missing + " of the record's " + all + " codes " + (missing == 1 ? "has" : "have");
        return Optional.of("Codes: " + many + (missing == all && all > 1 ? " a" : " no") + " concept in this knowledge base ("
                + without.entrySet().stream().map(each -> each.getKey() + " " + each.getValue()).collect(Collectors.joining(", "))
                + "). The report of the import names " + (missing == 1 ? "it" : "each") + ".");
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
            sentence.append("the record as received. The questionnaire is as the import wrote it, so nothing is added.");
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

    // ---- the import of a record that is here already --------------------------------------------

    /** Of the documents here that were made from the record, those that an import does not count as here, and why; empty when there are none. */
    static String notCounted(RecordsHere here) {
        List<String> said = new ArrayList<>();
        if (here.notComparable().size() == 1) {
            said.add(here.notComparable().getFirst() + ", made from this record before, was not compared: the document that keeps its record as received"
                    + " is not here, or was changed.");
        } else if (!here.notComparable().isEmpty()) {
            said.add(here.notComparable().size() + " documents made from this record before were not compared: the documents that keep their record as"
                    + " received are not here, or were changed.");
        }
        if (here.inTrash() > 0) {
            said.add(many(here.inTrash(), "document") + " made from this record before " + (here.inTrash() == 1 ? "is" : "are") + " in the Trash.");
        }
        return String.join(" ", said);
    }

    private static String opened(String title) {
        return "This record was here already, so no document was made, and " + title + " is opened as it is.";
    }

    /**
     * The sentence of an import that opened the document that was here, with nothing known of the record now.
     *
     * @param title  the title of the document
     * @param reason why the record was not fetched
     * @return the sentence
     */
    static String openedNotCompared(String title, String reason) {
        return opened(title) + " It was not compared, so whether the record has changed is not known. " + reason;
    }

    /**
     * The sentence of an import that opened the document that was here, after the comparison. That
     * nothing differs is said only when every record was compared.
     *
     * @param title   the title of the document
     * @param changes what the comparison found
     * @param file    the name of the file the record was read from; empty for a record of the repository
     * @param notRead how many elements' records could not be read when the document was made, and are not here
     * @param missing the elements that the record asks now and whose record could not be fetched, each with the reason
     * @return the sentence
     */
    static String opened(String title, CdeChanges changes, Optional<String> file, long notRead, Map<String, String> missing) {
        StringBuilder sentence = new StringBuilder(opened(title));
        boolean fetched = changes.in(CdeChanges.State.NOT_FETCHED).isEmpty();
        if (!fetched) {
            sentence.append(" It was not compared in full.");
        }
        sentence.append(' ').append(compared(changes, file, false));
        if (changes.differences() > 0 && !fetched) {
            sentence.append(" New documents are made of it only when every record of it can be fetched.");
        }
        if (!missing.isEmpty()) {
            sentence.append(" New documents were not made of it, for ").append(many(missing.size(), "element's record", "elements' records"))
                    .append(" could not be fetched. ").append(missing.values().iterator().next());
        }
        if (changes.nothingDiffers() && notRead > 0) {
            boolean one = notRead == 1;
            sentence.append(' ').append(many((int) notRead, "element's record", "elements' records")).append(" could not be read when it was brought in, and ")
                    .append(one ? "is" : "are").append(" not here. To have ").append(one ? "it" : "them")
                    .append(", move this document to the Trash and bring the record in again.");
        }
        return sentence.toString();
    }

    /**
     * The sentence of an import that made a second pair of documents, for what was received differs from the pair that was here.
     *
     * @param title   the title of the document that was here
     * @param changes what the comparison found
     * @param file    the name of the file the record was read from; empty for a record of the repository
     * @param brought the sentence of the import
     * @return the sentence
     */
    static String second(String title, CdeChanges changes, Optional<String> file, String brought) {
        return "This record was here already, and differs from what was received then, so two new documents were made beside " + title
                + ", which is as it was. " + compared(changes, file, true) + " " + brought;
    }

    // ---- the comparison with the record as it is now --------------------------------------------

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

    private static String day(Instant at) {
        return DAY.format(at.atZone(ZoneId.systemDefault()));
    }

    /**
     * The sentence of a comparison. That nothing differs is said only when every record was
     * fetched and compared.
     *
     * @param changes what the comparison found
     * @return the sentence
     */
    static String compared(CdeChanges changes) {
        return compared(changes, Optional.empty(), false);
    }

    /** As {@link #compared(CdeChanges)}, for a record that may be a file's, and after an import that wrote the records as they are now. */
    private static String compared(CdeChanges changes, Optional<String> file, boolean written) {
        String where = file.map(name -> "in the file " + name).orElse("at the NIH CDE Repository");
        String named = changes.title() + " (" + changes.record() + ")";
        String received = "received" + changes.received().map(at -> " on " + day(at)).orElse("");
        int records = changes.records().size();
        int elements = records - 1;
        int differing = changes.in(CdeChanges.State.DIFFERS).size();
        int notFetched = changes.in(CdeChanges.State.NOT_FETCHED).size();
        boolean ownGone = changes.records().getFirst().state() == CdeChanges.State.GONE;
        int elementsGone = changes.in(CdeChanges.State.GONE).size() - (ownGone ? 1 : 0);
        int compared = records - notFetched - elementsGone - (ownGone ? 1 : 0);

        List<String> said = new ArrayList<>();
        if (ownGone) {
            said.add("The NIH CDE Repository no longer has " + named + ", which was " + received + ".");
        }
        if (differing > 0) {
            String differences = many(changes.differences(), "difference") + (records == 1 ? "." : ", in " + differing + " of the " + many(compared, "record") + " compared.");
            said.add(ownGone ? "Its elements have " + differences : named + " differs " + where + " from the record " + received + ": " + differences);
            changes.sameBlock().ifPresent(same -> said.add((written ? "The record now gives " : "An import now would write ")
                    + (same ? "the same" : "another") + " questionnaire."));
        } else if (!ownGone && compared == records) {
            said.add("Nothing differs: " + named + " " + where + " is as it was " + received + (records == 1 ? "."
                    : elements == 1 ? ", and so is the record of its data element." : ", and so are the records of its " + elements + " data elements."));
        } else if (compared > 0) {
            said.add((ownGone ? "" : named + ": ") + (ownGone ? "No" : "no") + " difference in the " + many(compared, "record") + " that could be compared.");
        }
        if (elementsGone > 0) {
            said.add("The repository no longer has " + many(elementsGone, "element's record", "elements' records") + ".");
        }
        if (notFetched > 0) {
            said.add(many(notFetched, "element's record", "elements' records") + " could not be fetched, so whether "
                    + (notFetched == 1 ? "it has" : "they have") + " changed is not known.");
        }
        if (changes.hidden() > 0) {
            boolean one = changes.hidden() == 1;
            said.add(many(changes.hidden(), "text") + (one ? " is" : " are") + " not compared: the repository shows "
                    + (one ? "it" : "them") + " only to a reader who is signed in.");
        }
        return String.join(" ", said) + (differences(changes, file).isPresent() ? SEE_LIST : "");
    }

    /**
     * The list of a comparison: each difference, each record that is gone, and each that was not fetched.
     *
     * @param changes what the comparison found
     * @return the list, a line to a part; empty when there is nothing to list
     */
    static Optional<String> differences(CdeChanges changes) {
        return differences(changes, Optional.empty());
    }

    /** As {@link #differences(CdeChanges)}, for a record that may be a file's. */
    static Optional<String> differences(CdeChanges changes, Optional<String> file) {
        List<String> lines = new ArrayList<>();
        for (CdeChanges.One one : changes.records()) {
            boolean form = one.name().startsWith("form-");
            String named = (form ? "Form " : "Data element ") + one.name().substring(form ? 5 : 3) + ": ";
            switch (one.state()) {
                case GONE -> lines.add(named + "the repository no longer has it");
                case NOT_FETCHED -> lines.add(named + "not fetched, so whether it has changed is not known. " + one.reason());
                case SAME -> one.changed().ifPresent(at -> lines.add(named + "last changed on " + day(at) + ", as the repository says, and nothing that is compared differs"));
                case DIFFERS -> {
                    one.differences().forEach(difference -> lines.add(named + difference.what() + " \u2014 " + difference.detail()));
                    one.changed().ifPresent(at -> lines.add(named + "last changed on " + day(at) + ", as the repository says"));
                }
            }
        }
        return lines.isEmpty() ? Optional.empty() : Optional.of(list(changes.title() + " (" + changes.record() + "), as received"
                + changes.received().map(at -> " on " + day(at)).orElse("") + " and as the " + file.map(name -> "file " + name + " has it").orElse("NIH CDE Repository has it now")
                + ". Neither document was changed.", lines, DIFFERENCES));
    }

    /** A first sentence and the lines beneath it, at most so many of them. */
    private static String list(String first, List<String> lines, int most) {
        StringBuilder list = new StringBuilder(first);
        lines.stream().limit(most).forEach(line -> list.append("\n- ").append(line));
        if (lines.size() > most) {
            list.append("\n- and ").append(lines.size() - most).append(" more");
        }
        return list.toString();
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
