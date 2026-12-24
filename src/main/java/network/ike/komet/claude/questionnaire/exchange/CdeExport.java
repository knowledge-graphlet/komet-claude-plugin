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

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The export of an IKE Document that was made from a record of the NIH CDE Repository, as text:
 * the record as NLM's own XML, and the report. Nothing here reads or writes a knowledge base;
 * {@link CdeExchange} reads the two documents from one.
 *
 * <p>The export starts from the record as received, which the second document of the import keeps
 * (decision 3 of {@code plan-2026-12-23-cde-xml-exchange}). The registry's fields are written as
 * received (decision 10). When the document's block is not the one the import wrote, the block's
 * text is one entry of the record's {@code properties}, and the block's id and the document's
 * public id are two entries of its {@code ids}, all with the source IKE (decision 4). The export
 * of a form writes the form's record, and changes no element's record.
 */
public final class CdeExport {

    private CdeExport() {
    }

    /**
     * What an export gives.
     *
     * @param fileName the name the record's file is offered under, as {@code form-FJKBiPuDC.xml}
     * @param xml      the record as NLM's XML
     * @param kept     whether the document's block is kept in the record's properties
     * @param report   the report
     */
    public record Exported(String fileName, String xml, boolean kept, CdeExchangeReport report) {
    }

    /** A document that is not exported, with the reason as its message. */
    public static final class Refused extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Refused(String reason) {
            super(reason);
        }
    }

    /**
     * @param document an IKE Document's text
     * @return the record it says it was made from, as {@code nih-cde:FJKBiPuDC}; empty when it names none
     */
    public static Optional<String> recordOf(String document) {
        return DocumentBlocks.attribute(document, CdeToQuestionnaire.RECORD_ATTRIBUTE)
                .filter(named -> named.startsWith(CdeToQuestionnaire.REGISTRY)
                        && ReceivedRecords.isIdentifier(named.substring(CdeToQuestionnaire.REGISTRY.length())));
    }

    /**
     * @param document an IKE Document's text
     * @return the public id of the document that keeps the record as received; empty when the header names none
     */
    public static Optional<UUID> receivedDocumentOf(String document) {
        return DocumentBlocks.attribute(document, ReceivedRecords.ATTRIBUTE).flatMap(named -> {
            try {
                return Optional.of(UUID.fromString(named));
            } catch (IllegalArgumentException notOne) {
                return Optional.empty();
            }
        });
    }

    /**
     * Writes the record of an IKE Document.
     *
     * @param document   the IKE Document's text
     * @param documentId the document's public id; empty for a document that has none
     * @param received   the text of the document that keeps the record as received
     * @return the record as XML, and the report
     * @throws Refused when the document names no record, when the record as received is not there or was changed,
     *                 or when the document has no block for the record or one that cannot be read
     */
    public static Exported of(String document, Optional<UUID> documentId, String received) {
        String named = recordOf(document).orElseThrow(() -> new Refused(
                "This document does not say which NIH CDE record it was made from: its header has no cde-record attribute."));
        String id = named.substring(CdeToQuestionnaire.REGISTRY.length());
        List<ReceivedRecords.Received> records;
        Optional<CdeToQuestionnaire.Block> written;
        try {
            records = ReceivedRecords.read(received);
            written = ReceivedRecords.written(received);
        } catch (ReceivedRecords.NotKept changed) {
            throw new Refused(changed.getMessage() + " Bring the record in again to export it.");
        }
        ReceivedRecords.Received own = ReceivedRecords.own(records, id)
                .orElseThrow(() -> new Refused("The record " + named + " as received is not in the document that should keep it."));
        CdeRecord record;
        try {
            record = own.record();
        } catch (RuntimeException notRead) {
            throw new Refused("The record " + named + " as received cannot be read: " + CdeToQuestionnaire.oneLine(String.valueOf(notRead.getMessage())));
        }
        boolean form = record.kind() == CdeRecord.Kind.FORM;
        List<DocumentBlocks.Found> blocks = DocumentBlocks.blocks(document);
        Optional<DocumentBlocks.Found> block = blocks.stream()
                .filter(each -> !form || named.equals(ExchangeBlock.read(each.text()).source())).findFirst();
        if (block.isEmpty()) {
            throw new Refused(blocks.isEmpty() ? "This document has no questionnaire block to export."
                    : "This document has no questionnaire block whose form names " + named + " as its source.");
        }
        QuestionnaireToCde.Result result;
        try {
            result = QuestionnaireToCde.export(block.get().text(), block.get().id(), documentId, record,
                    element -> ReceivedRecords.find(records, "de-" + element).map(ReceivedRecords.Received::record), written);
        } catch (IllegalArgumentException notExported) {
            throw new Refused("The questionnaire block cannot be exported: " + notExported.getMessage() + ".");
        }
        CdeRecordWriter.Written xml = CdeRecordWriter.write(result.record());
        CdeExchangeReport report = result.report();
        xml.leftOut().forEach((what, many) -> report.count("not written, as NLM's XML does not have it: " + what, many));
        if (xml.dates() > 0) {
            report.count("dates written in the clock form of NLM's XML", xml.dates());
        }
        return new Exported(own.name() + ".xml", xml.xml(), result.property(), report);
    }
}
