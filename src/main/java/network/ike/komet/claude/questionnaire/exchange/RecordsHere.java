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

import dev.ikm.tinkar.common.id.PublicId;
import network.ike.komet.document.DocumentTrash;
import network.ike.komet.document.GitDocumentMaterializer;
import network.ike.komet.document.KeptHereDocuments;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * What earlier imports of one record left in this knowledge base: the IKE Documents whose header
 * names the record, each with the document that keeps the record as it was received.
 *
 * <p>A document counts as one that is here only when an import can compare it: not when it is in
 * the Trash, and not when the document that keeps its record is missing, is in the Trash, or was
 * changed. Those are given apart, so that the import can say why it made another.
 *
 * @param pairs         the documents that can be compared, the one received last first
 * @param notComparable the titles of the documents whose record as received is not here, or was changed
 * @param inTrash       how many documents made from the record are in the Trash
 */
record RecordsHere(List<Pair> pairs, List<String> notComparable, int inTrash) {

    private static final Logger LOG = LoggerFactory.getLogger(RecordsHere.class);

    /** For a record of which nothing is here. */
    static final RecordsHere NONE = new RecordsHere(List.of(), List.of(), 0);

    RecordsHere {
        pairs = List.copyOf(pairs);
        notComparable = List.copyOf(notComparable);
    }

    /**
     * The two documents of an earlier import.
     *
     * @param document the anchor of the IKE Document
     * @param received the anchor of the document that keeps its record as received
     * @param text     that document's text
     */
    record Pair(PublicId document, PublicId received, String text) {

        /** @return the title the IKE Document has now */
        String title() {
            return KeptHereDocuments.titleOf(document);
        }

        /**
         * Whether a questionnaire that a record in a file keeps is here already: it is the one the IKE Document
         * has as last saved, as when the file was written from it, or the one the record as received keeps, as
         * when the document was brought in from that file and edited since.
         *
         * @param questionnaire the text of the questionnaire
         * @param record        the record's identifier
         * @return whether it is
         */
        boolean has(String questionnaire, String record) {
            String wanted = questionnaire.strip();
            return ReceivedRecords.own(ReceivedRecords.read(text), record).flatMap(own -> CdeToQuestionnaire.keptBlock(own.record().root()))
                    .filter(kept -> kept.strip().equals(wanted)).isPresent()
                    || DocumentBlocks.blocks(textOf(document).orElse("")).stream().anyMatch(block -> block.text().strip().equals(wanted));
        }

        /** @return how many elements' records could not be read when the record was brought in, as the report kept with it says */
        long notRead() {
            return ReceivedRecords.report(text).orElse(List.of()).stream().filter(row -> row.matches("[^\t]+\tnot-read\t.*")).count();
        }
    }

    /**
     * Finds them by the header of every document of the knowledge base, a file's too: an IKE
     * Document that was moved to a file since is still the one made from the record.
     *
     * @param id   the record's identifier at the repository
     * @param kind whether it is a form or an element, where that is known: a document of the other kind is of another record
     * @return them
     */
    static RecordsHere of(String id, Optional<CdeRecord.Kind> kind) {
        String record = CdeToQuestionnaire.REGISTRY + id;
        List<Pair> pairs = new ArrayList<>();
        List<String> notComparable = new ArrayList<>();
        int inTrash = 0;
        for (PublicId document : GitDocumentMaterializer.storedDocumentsByPath().values().stream().flatMap(List::stream).toList()) {
            String header = String.join("\n", KeptHereDocuments.header(document));
            if (CdeExport.recordOf(header).filter(record::equals).isEmpty() || ReceivedRecords.keepsRecords(header)) {
                continue;
            }
            if (DocumentTrash.contains(document)) {
                inTrash++;
                continue;
            }
            Optional<PublicId> received = CdeExport.receivedDocumentOf(header).flatMap(KeptHereDocuments::find);
            Optional<String> text = received.flatMap(RecordsHere::textOf);
            try {
                Optional<ReceivedRecords.Received> own = text.flatMap(kept -> ReceivedRecords.own(ReceivedRecords.read(kept), id));
                if (own.isEmpty()) {
                    notComparable.add(KeptHereDocuments.titleOf(document));
                } else if (kind.isEmpty() || own.get().record().kind() == kind.get()) {
                    pairs.add(new Pair(document, received.orElseThrow(), text.orElseThrow()));
                }
            } catch (RuntimeException changed) {
                LOG.info("The record that {} was made from cannot be compared: {}", document.idString(), changed.getMessage());
                notComparable.add(KeptHereDocuments.titleOf(document));
            }
        }
        pairs.sort(Comparator.comparing((Pair pair) -> ReceivedRecords.when(pair.text()).orElse(Instant.MIN)).reversed());
        return new RecordsHere(pairs, notComparable, inTrash);
    }

    private static Optional<String> textOf(PublicId document) {
        return KeptHereDocuments.lines(document).map(lines -> String.join("\n", lines) + "\n");
    }
}
