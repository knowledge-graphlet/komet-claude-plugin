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
package network.ike.komet.claude.ui;

import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.coordinate.edit.EditCoordinate;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import javafx.application.Platform;
import network.ike.komet.claude.questionnaire.QuestionnaireAnswers;
import network.ike.komet.claude.questionnaire.QuestionnaireText;
import network.ike.komet.document.GitDocumentMaterializer.StoredBlock;
import network.ike.komet.document.GitDocumentMaterializer.StoredDocument;
import network.ike.komet.document.StructuredBlockKind;
import network.ike.komet.document.StructuredBlocks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Where a questionnaire and the sets of answers to it are: how a {@code questionnaire-answers}
 * block finds the questionnaire it names, in its own document or in another, and how a
 * {@code questionnaire} block is known to the sets that answer it.
 *
 * <p>A set of answers names its questionnaire by the public id of the questionnaire's document,
 * the id an include names a document by, and by the questionnaire block's {@code id=}. The
 * questionnaire is read from the knowledge base as it now stands, pending edits included, so a
 * change of the questionnaire's text is read by each set of answers the next time it reads.
 */
final class QuestionnairePlaces {

    private static final Logger LOG = LoggerFactory.getLogger(QuestionnairePlaces.class);

    private QuestionnairePlaces() {
    }

    /**
     * A questionnaire a set of answers names, as it was found.
     *
     * @param key      the questionnaire, as the sets of answers that are drawn are listed by it
     * @param content  the lines between its block's fences
     * @param where    the title of its document
     * @param document the public id other documents name its document by; empty when it has none
     */
    record Found(AnswerSets.Key key, String content, String where, Optional<UUID> document) {
    }

    /** How the blocks are found: in the knowledge base, or as a test says. */
    interface Places {
        /**
         * @param block   the nid of a questionnaire block's element; empty for a block of no stored document
         * @param blockId the block's {@code id=}; empty when it has none
         * @return the questionnaire's key; empty when the block is of no stored document, or has no id
         */
        Optional<AnswerSets.Key> questionnaire(OptionalLong block, String blockId);

        /**
         * @param answers a set of answers
         * @param block   the nid of the set's block element; empty for a block of no stored document
         * @return the questionnaire the set names; empty when the knowledge base does not contain it
         */
        Optional<Found> questionnaireOf(QuestionnaireAnswers.Answers answers, OptionalLong block);

        /**
         * @param block the nid of a block's element; empty for a block of no stored document
         * @return the title of the block's document; empty when it is of none
         */
        String where(OptionalLong block);

        /**
         * Starts a new set of answers to a questionnaire: a document of its own, kept in this
         * knowledge base, whose one block names the questionnaire by its document's public id,
         * shown on a card beside the questionnaire's. The document is written off the JavaFX
         * application thread, and shown on it.
         *
         * @param block   the nid of the questionnaire block's element
         * @param blockId the questionnaire block's {@code id=}
         * @param title   the questionnaire's title
         * @param view    the view the block is added under; null where there is no knowledge base
         * @param edit    whose answers they are; null where there is no knowledge base
         * @return what was done, or why nothing was, once it is known
         */
        CompletableFuture<Started> newAnswers(OptionalLong block, String blockId, String title, ViewCalculator view, EditCoordinate edit);
    }

    /**
     * What became of a new set of answers a person asked for.
     *
     * @param made whether its document was made
     * @param said what was done, or why nothing was, as a sentence for the person
     */
    record Started(boolean made, String said) {
        static CompletableFuture<Started> not(String why) {
            return CompletableFuture.completedFuture(new Started(false, why));
        }
    }

    /**
     * The block of a new set of answers to a questionnaire.
     *
     * @param title    the questionnaire's title
     * @param document the public id of the questionnaire's document
     * @param block    the questionnaire block's {@code id=}
     * @return the block's text, its attribute line and fences included
     */
    static String newAnswersBlock(String title, UUID document, String block) {
        return "[" + QuestionnaireAnswers.STYLE + ", id=" + block + "-answers]\n----\n"
                + QuestionnaireAnswers.blank(title, Optional.of(document), block) + "\n----\n";
    }

    /** The blocks as the knowledge base contains them. */
    static final Places STORE = new Places() {
        @Override
        public Optional<AnswerSets.Key> questionnaire(OptionalLong block, String blockId) {
            if (block.isEmpty() || blockId.isEmpty() || !PrimitiveData.running()) {
                return Optional.empty();
            }
            try {
                return StructuredBlocks.documentOf(block.getAsLong()).map(document -> AnswerSets.Key.of(document.anchor(), blockId));
            } catch (RuntimeException unread) {
                LOG.warn("The document of the questionnaire {} could not be read", blockId, unread);
                return Optional.empty();
            }
        }

        @Override
        public Optional<Found> questionnaireOf(QuestionnaireAnswers.Answers answers, OptionalLong block) {
            if (answers.block().isEmpty() || !PrimitiveData.running()) {
                return Optional.empty();
            }
            try {
                Optional<StoredDocument> document = answers.document().isPresent()
                        ? StructuredBlocks.documentOf(answers.document().get())
                        : block.isPresent() ? StructuredBlocks.documentOf(block.getAsLong()) : Optional.empty();
                if (document.isEmpty()) {
                    return Optional.empty();
                }
                for (StoredBlock stored : document.get().blocks().values()) {
                    if (StructuredBlocks.kindOf(stored).filter(kind -> QuestionnaireText.STYLE.equals(kind.style())).isEmpty()) {
                        continue;
                    }
                    StructuredBlockKind.Source source = StructuredBlocks.source(document.get(), stored);
                    if (answers.block().equals(QuestionnaireBlockRenderer.idOf(DocumentBlockKinds.info(source.parameters())))) {
                        return Optional.of(new Found(AnswerSets.Key.of(document.get().anchor(), answers.block()), source.content(),
                                StructuredBlocks.titleOf(document.get().anchor()), StructuredBlocks.identityOf(document.get().anchor())));
                    }
                }
            } catch (RuntimeException unread) {
                LOG.warn("The questionnaire {} could not be read for a set of answers to it", answers.block(), unread);
            }
            return Optional.empty();
        }

        @Override
        public String where(OptionalLong block) {
            if (block.isEmpty() || !PrimitiveData.running()) {
                return "";
            }
            try {
                return StructuredBlocks.documentOf(block.getAsLong()).map(document -> StructuredBlocks.titleOf(document.anchor())).orElse("");
            } catch (RuntimeException unread) {
                return "";
            }
        }

        @Override
        public CompletableFuture<Started> newAnswers(OptionalLong block, String blockId, String title, ViewCalculator view, EditCoordinate edit) {
            if (block.isEmpty() || view == null || edit == null || !PrimitiveData.running()) {
                return Started.not("A set of answers is to a questionnaire of a document in the knowledge base.");
            }
            if (blockId.isEmpty()) {
                return Started.not("A set of answers names its questionnaire by the block's id."
                        + " Give this block one, as [questionnaire, id=complications], and choose this again.");
            }
            Optional<StoredDocument> document = StructuredBlocks.documentOf(block.getAsLong());
            Optional<UUID> identity = document.flatMap(found -> StructuredBlocks.identityOf(found.anchor()));
            if (identity.isEmpty()) {
                return Started.not("This document has no ID another document can name it by."
                        + " Choose Add Document ID in the card's menu, commit the file, and choose this again.");
            }
            PublicId beside = document.get().anchor();
            record Made(PublicId anchor, String title) { }
            return CompletableFuture.supplyAsync(() -> {
                        // a second set of answers to the same questionnaire is told from the first by its number
                        String named = StructuredBlocks.titleNotInUse("Answers to " + (title.isBlank() ? blockId : title));
                        return new Made(StructuredBlocks.newDocumentWith(named, newAnswersBlock(title, identity.get(), blockId), view, edit), named);
                    })
                    .handle((made, failure) -> {
                        if (failure != null) {
                            Throwable cause = failure.getCause() != null ? failure.getCause() : failure;
                            if (!(cause instanceof IllegalStateException)) {
                                // a refusal says why as a sentence, and the person is told it; anything else is a fault
                                LOG.error("A set of answers to {} was not made", blockId, cause);
                            }
                            return Started.not(String.valueOf(cause.getMessage()));
                        }
                        CompletableFuture<Started> shown = new CompletableFuture<>();
                        Platform.runLater(() -> shown.complete(new Started(true, StructuredBlocks.showBeside(beside, made.anchor())
                                ? made.title() + " is a new document in this knowledge base, shown beside this one."
                                : made.title() + " is a new document in this knowledge base. Open it from the Documents tray.")));
                        return shown;
                    }).thenCompose(said -> said);
        }
    };
}
