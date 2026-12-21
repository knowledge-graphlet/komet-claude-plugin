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
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.Coordinates;
import dev.ikm.tinkar.coordinate.edit.EditCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.SemanticEntity;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import dev.ikm.tinkar.terms.ConceptFacade;
import dev.ikm.tinkar.terms.State;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.foundation.ike.bindings.IkePattern;
import network.ike.komet.claude.HeadlessFx;
import network.ike.komet.claude.questionnaire.QuestionnaireAnswers;
import network.ike.komet.claude.questionnaire.QuestionnaireWrites;
import network.ike.komet.document.GitDocumentMaterializer;
import network.ike.komet.document.GitDocumentMaterializer.StoredBlock;
import network.ike.komet.document.GitDocumentMaterializer.StoredDocument;
import network.ike.komet.document.StructuredBlockKind;
import network.ike.komet.document.StructuredBlocks;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A questionnaire in one stored document and a set of answers to it in another, against the
 * starter set in a store of its own: the set finds its questionnaire by the public id of the
 * questionnaire's document, the statements its answers state are written about the set's own
 * block and never about the questionnaire's, a changed answer and an answer taken away are
 * written as a questionnaire's own are, and a set whose questionnaire the store lacks writes
 * nothing and retires nothing. The topics and the scale are concepts of the starter set that
 * stand in for clinical ones, which the starter set does not have.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class QuestionnaireAnswersIT {

    private static final File PB_STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");

    @TempDir
    Path root;

    private EditCoordinateRecord edit;
    private ViewCalculator view;

    @BeforeAll
    void startStore() {
        assertTrue(PB_STARTER_DATA.exists(), "Starter data must be present at " + PB_STARTER_DATA.getAbsolutePath());
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
        try {
            HeadlessFx.select();
            javafx.application.Platform.startup(() -> { });
        } catch (IllegalStateException alreadyStarted) {
            // the toolkit outlives a test class
        }
        new LoadEntitiesFromProtobufFile(PB_STARTER_DATA).compute();
        edit = Coordinates.Edit.Default();
        view = Calculators.View.Default();
    }

    @AfterAll
    void stopStore() {
        PrimitiveData.stop();
    }

    /** A concept's identifier as a block writes it: every UUID of its public id. */
    private static String id(ConceptFacade concept) {
        return concept.publicId().asUuidList().stream().map(UUID::toString).collect(Collectors.joining(","));
    }

    /** A document that contains a questionnaire of two entries, with an answer of its own to the first. */
    private static String questionnaireDocument(Optional<UUID> identity) {
        String scale = "k:Scale[scale] @id=" + id(IkeConcept.ANF_MEASURE_RESOLUTION);
        return identity.map(named -> ":document-id: " + named + "\n").orElse("")
                + "= A questionnaire\n\n"
                + "[questionnaire,id=trial]\n"
                + "----\n"
                + "form: \"A form\"\n"
                + "  answers: yes-no\n"
                + "    choice: \"Yes\"\n"
                + "      result = [1,1] " + scale + "\n"
                + "    choice: \"No\"\n"
                + "      result = [0,0] " + scale + "\n"
                + "    choice: \"Not reported\"\n"
                + "  entry: \"First\" id=first answers=yes-no\n"
                + "    topic = k:First[first] @id=" + id(IkeConcept.STATEMENT_SUPPORTS) + "\n"
                + "    answer = No\n"
                + "  entry: \"Second\" id=second answers=yes-no\n"
                + "    topic = k:Second[second] @id=" + id(IkeConcept.STATEMENT_AMENDS) + "\n"
                + "----\n";
    }

    /** A document that contains one set of answers. */
    private static String answersDocument(UUID identity, String set) {
        return ":document-id: " + identity + "\n"
                + "= The first patient\n\n"
                + "[questionnaire-answers,id=first-patient]\n"
                + "----\n"
                + set
                + "----\n";
    }

    /** A set of answers to the questionnaire {@code trial} of a document, as its block writes it. */
    private static String set(Optional<UUID> questionnaire, String first, String second) {
        return "questionnaire: \"A form\"" + questionnaire.map(named -> " document=" + named).orElse("") + " block=trial\n"
                + (first == null ? "" : "  entry: first\n    answer = " + first + "\n")
                + (second == null ? "" : "  entry: second\n    answer = " + second + "\n");
    }

    private StoredBlock block(PublicId anchor, String style) {
        StoredDocument document = GitDocumentMaterializer.load(anchor, true).orElseThrow();
        return document.blocks().values().stream()
                .filter(each -> StructuredBlocks.kindOf(each).filter(kind -> style.equals(kind.style())).isPresent())
                .findFirst().orElseThrow();
    }

    private static List<SemanticEntity<SemanticEntityVersion>> statements(long block) {
        return EntityService.get().semanticsForComponentOfPattern(block, IkePattern.ANF_STATEMENT_PATTERN.nid()).toList();
    }

    /** The versions of the statement of an entry that count: those not cancelled. */
    private static List<SemanticEntityVersion> standing(long block, String entry) {
        PublicId identity = QuestionnaireWrites.statementOf(PrimitiveData.publicId(block), entry);
        if (!PrimitiveData.get().hasPublicId(identity)) {
            return List.of();
        }
        long nid = EntityService.get().nidForPublicId(identity);
        return statements(block).stream().filter(semantic -> semantic.nid() == nid)
                .flatMap(semantic -> semantic.versions().stream()).filter(version -> !version.stamp().canceled()).toList();
    }

    /** What the set's block kind writes for a set of answers as its block's text. */
    private String write(StoredBlock block, String set) {
        StructuredBlockKind kind = StructuredBlocks.kindOf(block).orElseThrow();
        return kind.write(StructuredBlockKind.Source.of("[questionnaire-answers,id=first-patient]\n----\n" + set + "----\n"),
                block.nid(), Optional.empty(), view, edit).orElseThrow();
    }

    @Test
    void aSetOfAnswersFindsItsQuestionnaireByTheDocumentsPublicIdAndStatesItsAnswersAboutItsOwnBlock() throws Exception {
        UUID questionnaireId = UUID.fromString("6f1c2c1e-9a0b-4c57-8d3e-2b7a4f5e6d10");
        UUID answersId = UUID.fromString("0d3b7a52-41c8-4e0f-9a6d-1f2e3c4b5a69");
        Path dir = repository("two-documents");
        PublicId questionnaireAnchor = materialize(dir, "questionnaire.adoc", questionnaireDocument(Optional.of(questionnaireId)));
        PublicId answersAnchor = materialize(dir, "answers.adoc",
                answersDocument(answersId, set(Optional.of(questionnaireId), "Yes", null)));

        // a document is found by its public id, and says its own
        assertEquals(questionnaireAnchor, StructuredBlocks.documentOf(questionnaireId).orElseThrow().anchor());
        assertEquals(Optional.of(questionnaireId), StructuredBlocks.identityOf(questionnaireAnchor));
        assertEquals(Optional.of(answersId), StructuredBlocks.identityOf(answersAnchor));
        assertEquals("The first patient", StructuredBlocks.titleOf(answersAnchor));
        assertEquals(Optional.empty(), StructuredBlocks.documentOf(UUID.fromString("00000000-0000-4000-8000-000000000001")),
                "the store contains no document of an id no document has");

        StoredBlock questionnaire = block(questionnaireAnchor, "questionnaire");
        StoredBlock answers = block(answersAnchor, "questionnaire-answers");
        StructuredBlockKind.Source source = StructuredBlocks.source(GitDocumentMaterializer.load(answersAnchor, true).orElseThrow(), answers);
        QuestionnaireAnswers.Answers read = QuestionnaireAnswers.parse(source.content());
        assertEquals(List.of(), read.problems());

        // the set finds the questionnaire it names, under the name the questionnaire's own control is known by
        QuestionnairePlaces.Found found = QuestionnairePlaces.STORE.questionnaireOf(read, OptionalLong.of(answers.nid())).orElseThrow();
        assertTrue(found.content().startsWith("form: \"A form\""), found.content());
        assertEquals("A questionnaire", found.where());
        assertEquals(Optional.of(questionnaireId), found.document());
        assertEquals(Optional.of(found.key()), QuestionnairePlaces.STORE.questionnaire(OptionalLong.of(questionnaire.nid()), "trial"));
        assertEquals("The first patient", QuestionnairePlaces.STORE.where(OptionalLong.of(answers.nid())));

        // its answers are stated about its own block
        assertEquals("The set of answers first-patient: 1 statement written in uncommitted versions; commit to keep them.",
                write(answers, source.content() + "\n"));
        assertEquals(1, statements(answers.nid()).size());
        assertEquals(0, statements(questionnaire.nid()).size(), "nothing is stated about the questionnaire's block: it is a model");
        List<SemanticEntityVersion> first = standing(answers.nid(), "first");
        assertEquals(1, first.size());
        assertEquals(State.ACTIVE, first.getFirst().stamp().state());
        assertTrue(QuestionnaireWrites.written(answers.nid(), "first", view).isPresent());
        // the questionnaire's own text answers the first entry No: that answer is not this set's, which says Yes
        assertEquals("The set of answers first-patient: its statements already agree with its answers.",
                write(answers, set(Optional.of(questionnaireId), "Yes", null)));

        // a changed answer and a further one
        assertEquals("The set of answers first-patient: 2 statements written in uncommitted versions; commit to keep them.",
                write(answers, set(Optional.of(questionnaireId), "No", "Yes")));
        assertEquals(2, statements(answers.nid()).size());
        assertEquals(1, standing(answers.nid(), "first").size(), "the change replaced the pending version");
        assertEquals(1, standing(answers.nid(), "second").size());

        // an answer taken away
        assertEquals("The set of answers first-patient: 1 statement retired in uncommitted versions; commit to keep them.",
                write(answers, set(Optional.of(questionnaireId), null, "Yes")));
        assertEquals(List.of(), standing(answers.nid(), "first"));
        assertEquals(1, standing(answers.nid(), "second").size());

        // a set that names a document the store lacks writes nothing, and retires nothing
        UUID elsewhere = UUID.fromString("00000000-0000-4000-8000-000000000002");
        assertEquals("The set of answers first-patient wrote no statement: the questionnaire it answers is not in this knowledge base.",
                write(answers, set(Optional.of(elsewhere), "Yes", null)));
        assertEquals(1, standing(answers.nid(), "second").size(), "what the set stated stands until its questionnaire is found again");
        assertEquals(List.of(), standing(answers.nid(), "first"));
        assertEquals(0, statements(questionnaire.nid()).size());
    }

    @Test
    void aSetOfAnswersInTheQuestionnairesOwnDocumentNamesNoDocument() throws Exception {
        Path dir = repository("one-document");
        // no document id: the document is known by its folder and path, and other documents cannot name it
        String text = questionnaireDocument(Optional.empty())
                + "\n[questionnaire-answers,id=first-patient]\n----\n" + set(Optional.empty(), null, "No") + "----\n";
        PublicId anchor = materialize(dir, "both.adoc", text);
        assertEquals(Optional.empty(), StructuredBlocks.identityOf(anchor));

        StoredBlock questionnaire = block(anchor, "questionnaire");
        StoredBlock answers = block(anchor, "questionnaire-answers");

        QuestionnairePlaces.Found found = QuestionnairePlaces.STORE.questionnaireOf(
                QuestionnaireAnswers.parse(set(Optional.empty(), null, "No")), OptionalLong.of(answers.nid())).orElseThrow();
        assertEquals(Optional.empty(), found.document());
        assertEquals(Optional.of(found.key()), QuestionnairePlaces.STORE.questionnaire(OptionalLong.of(questionnaire.nid()), "trial"));
        assertEquals("The set of answers first-patient: 1 statement written in uncommitted versions; commit to keep them.",
                write(answers, set(Optional.empty(), null, "No")));
        assertEquals(1, standing(answers.nid(), "second").size());
        assertEquals(0, statements(questionnaire.nid()).size());
        assertEquals(Optional.empty(), QuestionnairePlaces.STORE.questionnaireOf(
                        QuestionnaireAnswers.parse("questionnaire: \"A form\" block=another\n"), OptionalLong.of(answers.nid())),
                "a block name the document does not have finds nothing");
    }

    private PublicId materialize(Path dir, String name, String text) throws Exception {
        Files.writeString(dir.resolve(name), text);
        git(dir, "add", name);
        git(dir, "commit", "-q", "--no-gpg-sign", "--date=2026-03-01T12:00:00", "-m", "Add " + name);
        return GitDocumentMaterializer.materialize(dir, dir.resolve(name)).anchor();
    }

    private Path repository(String name) throws Exception {
        Path dir = Files.createDirectories(root.resolve(name));
        git(dir, "init", "-q", "-b", "main");
        git(dir, "config", "user.name", "author");
        git(dir, "config", "user.email", "author@example.test");
        git(dir, "config", "commit.gpgsign", "false");
        return dir;
    }

    private static void git(Path dir, String... args) throws Exception {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(args));
        Process process = new ProcessBuilder(command).directory(dir.toFile()).redirectErrorStream(true).start();
        String out = new String(process.getInputStream().readAllBytes());
        if (process.waitFor() != 0) {
            throw new IllegalStateException("git " + String.join(" ", args) + " failed: " + out);
        }
    }
}
