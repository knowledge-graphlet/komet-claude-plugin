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
package network.ike.komet.claude.questionnaire;

import dev.ikm.komet.terms.KometConcept;
import dev.ikm.komet.terms.KometPattern;
import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.coordinate.edit.EditCoordinate;
import dev.ikm.tinkar.coordinate.stamp.StateSet;
import dev.ikm.tinkar.coordinate.stamp.calculator.Latest;
import dev.ikm.tinkar.coordinate.stamp.calculator.StampCalculatorWithCache;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.PublicIdentifierRecord;
import dev.ikm.tinkar.entity.RecordListBuilder;
import dev.ikm.tinkar.entity.SemanticEntity;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.SemanticRecord;
import dev.ikm.tinkar.entity.SemanticRecordBuilder;
import dev.ikm.tinkar.entity.SemanticVersionRecord;
import dev.ikm.tinkar.entity.SemanticVersionRecordBuilder;
import dev.ikm.tinkar.entity.StampEntity;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.entity.transaction.Transaction;
import dev.ikm.tinkar.terms.EntityProxy;
import dev.ikm.tinkar.terms.State;
import network.ike.komet.claude.anf.AnfAdoc;
import network.ike.komet.claude.anf.AnfProjection;
import network.ike.komet.claude.anf.AnfStatement;
import network.ike.komet.claude.anf.model.AnfExpressionBuilder;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Entry;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Form;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Stated;
import network.ike.komet.claude.tools.GraphTools;
import network.ike.komet.document.DocumentPairing;
import network.ike.komet.document.GitDocumentMaterializer;
import network.ike.komet.document.LocalConcepts;
import network.ike.komet.document.StampNames;
import network.ike.komet.document.StructuredBlockKind.Written;
import network.ike.komet.document.VertexReader;
import org.eclipse.collections.api.factory.Lists;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Writes the ANF statements a {@code questionnaire} block's answers state, as statements of the
 * block, uncommitted. The block's text is the canonical form, read by
 * {@link QuestionnaireText#parse}; each statement an answer states
 * ({@link QuestionnaireText#statements}) is one semantic of the {@code ANF statement pattern}
 * about the block. An entry's own statement has an identity derived from the block and the
 * entry's name, and any other statement of its answer one derived from the block, the entry's
 * name and the statement's, so each keeps its identity whatever the order of answering.
 *
 * <p>A question about a Complex Concept is expanded by that concept's specification in the
 * knowledge base ({@link QuestionnaireExpansions}). A uniform expansion writes one statement for
 * each member, with the answer's value. A focused expansion writes the entry's own statement
 * about the focus, and one statement for each prerequisite with its fixed value; a prerequisite's
 * statement has the focus statement as an associated statement, under the precondition
 * association its specification names. Where the specification relates a prerequisite to the focus
 * by a relation of the knowledge base, as {@code Due to}, the Complex Concept asserts it: the
 * statement about the Complex Concept is written whatever the answer, and an answer that affirms
 * it also writes the statement about the focus and the statement about the prerequisite, the first
 * with the second as an associated statement under that relation
 * ({@link QuestionnaireText.Expansion#asserted()}).
 *
 * <p>After each save of the block's text the statements are made to agree with it:
 * <ul>
 *   <li>an answer given for the first time has its statements added;</li>
 *   <li>an entry whose answer changed has each statement's tree replaced, in the author's pending
 *       version when there is one, as {@code Edit ANF statement} does;</li>
 *   <li>an entry whose answer was taken away, or now states nothing, has its statements retired:
 *       a statement added and not yet committed has its pending change cancelled, and a committed
 *       one is given an inactive version;</li>
 *   <li>a statement the answers no longer state, a further statement of a choice no longer chosen
 *       or a statement of an entry the form no longer has, is retired the same way.</li>
 * </ul>
 * A statement is written in its block's module under the edit coordinate's author and path, as
 * the statement of an {@code anf} block is. A pending change of a statement that someone else
 * made is left alone, and named.
 *
 * <p>The versions are written here, not through the starter set's {@code Add ANF statement} and
 * {@code Edit ANF statement} actions: neither gives a statement an identity of its own within a
 * block, and the starter set has no action that retires one. The checks are theirs: the block is
 * a block of a document, the tree is a well-formed statement, and every concept it names is in
 * the knowledge base.
 */
public final class QuestionnaireWrites {

    private QuestionnaireWrites() {
    }

    /** What became of one entry's statement. */
    private enum Outcome {
        /** A statement was added, or its tree replaced. */
        WRITTEN,
        /** The statement was retired, or its uncommitted addition cancelled. */
        RETIRED,
        /** The knowledge base already agreed with the block. */
        UNCHANGED
    }

    /** A change the writer would not make, with the reason for the person. */
    private static final class Refusal extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Refusal(String message) {
            super(message);
        }
    }

    /**
     * The identity of the statement an entry states, derived from the block and the entry's name.
     *
     * @param block the block's element semantic
     * @param entry the entry's name within the block
     * @return the statement's public id
     */
    public static PublicId statementOf(PublicId block, String entry) {
        return LocalConcepts.derived(block, "questionnaire-answer|" + entry);
    }

    /**
     * The identity of a further statement an entry's answer states, derived from the block, the
     * entry's name and the statement's name within its choice.
     *
     * @param block the block's element semantic
     * @param entry the entry's name within the block
     * @param name  the further statement's name; empty for the entry's own statement
     * @return the statement's public id
     */
    public static PublicId statementOf(PublicId block, String entry, String name) {
        // a name has no bar in it, so the last bar parts the entry from the name, and the word before the first
        // keeps a further statement apart from the own statement of an entry whose name has a bar
        return name.isEmpty() ? statementOf(block, entry)
                : LocalConcepts.derived(block, "questionnaire-answer-further|" + entry + "|" + name);
    }

    /**
     * The statement the knowledge base has for an entry now: the one of the entry's derived
     * identity, when its latest version, a pending one included, is active.
     *
     * @param block the nid of the block's element semantic
     * @param entry the entry's name within the block
     * @param view  the view
     * @return the statement's public id; empty when the entry has no statement, or a retired one
     */
    public static Optional<PublicId> written(long block, String entry, ViewCalculator view) {
        return written(block, entry, "", view);
    }

    /**
     * The statement the knowledge base has now for an entry's own statement or for a further
     * statement of its answer, when its latest version, a pending one included, is active.
     *
     * @param block the nid of the block's element semantic
     * @param entry the entry's name within the block
     * @param name  the further statement's name; empty for the entry's own statement
     * @param view  the view
     * @return the statement's public id; empty when there is no such statement, or a retired one
     */
    public static Optional<PublicId> written(long block, String entry, String name, ViewCalculator view) {
        if (!(EntityHandle.get(block).orNull() instanceof SemanticEntity<?> element)) {
            return Optional.empty();
        }
        PublicId statement = statementOf(element.publicId(), entry, name);
        if (!PrimitiveData.get().hasPublicId(statement)
                || !(EntityHandle.get(EntityService.get().nidForPublicId(statement)).orNull() instanceof SemanticRecord record)) {
            return Optional.empty();
        }
        return head(record, VertexReader.isDocumentPattern(element.patternNid()), view)
                .filter(version -> version.stamp().state() == State.ACTIVE).map(version -> statement);
    }

    /**
     * Makes the statements about a block agree with the block's text, after the text was saved.
     *
     * @param content the lines between the block's fences
     * @param id      the block's {@code id=}, for the person's sentence; empty when it names none
     * @param block   the nid of the block's element semantic
     * @param view    the view the block's identifiers are read under
     * @param edit    whose change it is, and on which path
     * @return what the write came to, with a sentence for the person; blocked when a pending change the writer may not
     *         replace left a statement as it is
     */
    public static Written write(String content, String id, long block, ViewCalculator view, EditCoordinate edit) {
        return writeNamed(id.isEmpty() ? "The questionnaire" : "The questionnaire " + id, content, block, view, edit);
    }

    /**
     * Makes the statements about a block agree with a questionnaire's content, as
     * {@link #write(String, String, long, ViewCalculator, EditCoordinate)} does, for a block that
     * is not the questionnaire's own: a set of answers kept apart from its questionnaire, whose
     * content is the questionnaire's with the set's answers in it. The statements are about the
     * block given, so each set of answers to one questionnaire has statements of its own.
     *
     * @param name    what the block is called in the person's sentence, as {@code The set of answers first-patient}
     * @param content a questionnaire's content, with answers
     * @param block   the nid of the element semantic of the block the statements are about
     * @param view    the view the content's identifiers are read under
     * @param edit    whose change it is, and on which path
     * @return what the write came to, with a sentence for the person; blocked when a pending change the writer may not
     *         replace left a statement as it is
     */
    public static Written writeNamed(String name, String content, long block, ViewCalculator view, EditCoordinate edit) {
        if (!(EntityHandle.get(block).orNull() instanceof SemanticEntity<?> element)
                || element.patternNid() != KometPattern.DOCUMENT_BLOCK_PATTERN.nid()
                && !VertexReader.isDocumentPattern(element.patternNid())) {
            return Written.of(name + " wrote no statement: it is not a block of a document.");
        }
        boolean document = VertexReader.isDocumentPattern(element.patternNid());
        Optional<SemanticEntityVersion> blockHead = head(element, document, view);
        if (blockHead.isEmpty()) {
            return Written.of(name + " wrote no statement: no version of its block is visible in this view.");
        }
        Form form = QuestionnaireExpansions.expand(QuestionnaireText.parse(content), view);
        if (form.items().isEmpty() && !form.problems().isEmpty()) {
            return Written.of(name + " wrote no statement: " + form.problems().getFirst() + ".");
        }
        int written = 0;
        int retired = 0;
        List<String> refused = new ArrayList<>();
        // whether a pending change the writer may not replace left a statement as it is
        boolean blocked = false;
        Set<Long> ofEntries = new HashSet<>();
        for (Entry entry : form.entries()) {
            // the entry's own statement, stated or not, then each further statement its answer states, then each
            // statement its Complex Concept states. An entry that adds to another entry's statement states none of
            // its own: its fields are in that one
            QuestionnaireExplication.Explicated explicated = QuestionnaireExplication.of(form, entry);
            Optional<Stated> own = explicated.own();
            List<Stated> further = explicated.beside();
            // a statement another one has a relation to is settled first: that one names it, so it is in the knowledge
            // base before that one is written
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < further.size(); i++) {
                if (further.get(i).relation().isPresent()) {
                    order.add(i);
                }
            }
            for (int i = -1; i < further.size(); i++) {
                if (i < 0 || further.get(i).relation().isEmpty()) {
                    order.add(i);
                }
            }
            for (int i : order) {
                Optional<Stated> stated = i < 0 ? own : Optional.of(further.get(i));
                String named = i < 0 ? "" : further.get(i).name();
                String of = named.isEmpty() ? entry.id() : entry.id() + " " + called(further.get(i));
                PublicId statement = statementOf(element.publicId(), entry.id(), named);
                Optional<DiTreeEntity> tree = Optional.empty();
                if (stated.isPresent()) {
                    try {
                        DiTreeEntity read = tree(stated.get(), view);
                        // a prerequisite is a precondition of the statement about its focus, settled before it: the
                        // entry's own statement, or for a Complex Concept another statement raised, that statement
                        if (stated.get().role() == QuestionnaireText.Role.PREREQUISITE) {
                            read = precondition(read, statementOf(element.publicId(), entry.id(), QuestionnaireExplication.above(named)));
                        }
                        // each statement of the answer this one has a relation to, as the cause of what it is about
                        for (Stated other : further) {
                            Optional<QuestionnaireText.Relation> relation = other.relation().filter(each -> each.from().equals(named));
                            if (relation.isPresent()) {
                                read = related(read, statementOf(element.publicId(), entry.id(), other.name()), relation.get(), view);
                            }
                        }
                        tree = Optional.of(read);
                    } catch (RuntimeException unreadable) {
                        refused.add("the answer of " + entry.id() + " states no statement"
                                + (named.isEmpty() ? "" : " " + called(further.get(i))) + ": " + unreadable.getMessage());
                    }
                }
                try {
                    if (PrimitiveData.get().hasPublicId(statement)) {
                        ofEntries.add(EntityService.get().nidForPublicId(statement));
                    }
                    switch (settle(statement, element, blockHead.get().moduleNid(), document, tree, view, edit)) {
                        case WRITTEN -> written++;
                        case RETIRED -> retired++;
                        case UNCHANGED -> { }
                    }
                    if (PrimitiveData.get().hasPublicId(statement)) {
                        ofEntries.add(EntityService.get().nidForPublicId(statement));
                    }
                } catch (Refusal refusal) {
                    blocked = true;
                    refused.add("the statement of " + of + " was left as it is: " + refusal.getMessage());
                }
            }
        }
        for (Entry entry : form.entries()) {
            QuestionnaireText.withheld(form, entry).ifPresent(why -> refused.add("the answer of " + entry.id()
                    + " is not stated of each member: " + Character.toLowerCase(why.charAt(0)) + why.substring(1)));
            QuestionnaireText.addition(form, entry)
                    .filter(addition -> addition.standing() == QuestionnaireText.Standing.DISAGREES)
                    .ifPresent(addition -> refused.add("the answer of " + entry.id() + " is not in the statement of "
                            + addition.to().id() + ": " + disagreement(addition)));
        }
        // a statement the answers no longer state: a further statement of a choice no longer chosen, or a statement
        // of an entry the form no longer has
        for (SemanticEntity<SemanticEntityVersion> statement : EntityService.get()
                .semanticsForComponentOfPattern(block, KometPattern.ANF_STATEMENT_PATTERN.nid()).toList()) {
            if (ofEntries.contains(statement.nid())) {
                continue;
            }
            try {
                if (settle(statement.publicId(), element, blockHead.get().moduleNid(), document, Optional.empty(), view, edit)
                        == Outcome.RETIRED) {
                    retired++;
                }
            } catch (Refusal refusal) {
                blocked = true;
                refused.add("a statement the answers no longer state was left as it is: " + refusal.getMessage());
            }
        }
        return new Written(sentence(name, written, retired, refused), blocked);
    }

    /**
     * Why an adding answer is left out of the statement it adds to: each field it writes that
     * another answer writes with another value, and whose answer that is.
     *
     * @param addition an adding answer that disagrees
     * @return the fields and the entries, as {@code device, which the answer of other also writes, with another value}
     */
    public static String disagreement(QuestionnaireText.Addition addition) {
        List<String> parts = new ArrayList<>();
        for (QuestionnaireText.Disagreement each : addition.disagreements()) {
            parts.add(each.word().replace('_', ' ') + ", which the answer of " + each.with() + " also writes, with another value");
        }
        return "it writes " + String.join("; and ", parts);
    }

    /** What was done, as one sentence, with whatever was left undone after it. */
    private static String sentence(String name, int written, int retired, List<String> refused) {
        StringBuilder sentence = new StringBuilder(name).append(": ");
        if (written == 0 && retired == 0) {
            sentence.append("its statements already agree with its answers");
        } else {
            List<String> parts = new ArrayList<>();
            if (written > 0) {
                parts.add(written + (written == 1 ? " statement" : " statements") + " written");
            }
            if (retired > 0) {
                parts.add(retired + (retired == 1 ? " statement" : " statements") + " retired");
            }
            sentence.append(String.join(", ", parts)).append(" in uncommitted versions; commit to keep them");
        }
        sentence.append('.');
        for (String each : refused) {
            sentence.append(' ').append(Character.toUpperCase(each.charAt(0))).append(each.substring(1));
            if (!each.endsWith(".")) {
                sentence.append('.');
            }
        }
        return sentence.toString();
    }

    /**
     * How a sentence names a statement of an answer that is not the entry's own: a further
     * statement by its name, and a statement its Complex Concept states by its role and what it
     * is about.
     */
    private static String called(Stated stated) {
        if (stated.word().isEmpty()) {
            return "named " + stated.name();
        }
        String about = stated.fields().stream().filter(field -> field.word().equals("topic")).findFirst()
                .flatMap(field -> network.ike.komet.claude.block.Tokens.concept(field.value()))
                .map(network.ike.komet.claude.block.Tokens.Concept::label).filter(label -> !label.isBlank()).orElse(stated.name());
        return "for the " + stated.word() + " " + about;
    }

    /**
     * A prerequisite's statement with its association: the focus statement as an associated
     * statement, under the precondition association.
     *
     * @param prerequisite the prerequisite's statement
     * @param focus        the identity of the statement about the focus
     * @return the prerequisite's statement, naming the focus statement
     * @throws IllegalArgumentException when the focus statement is not in the knowledge base
     */
    static DiTreeEntity precondition(DiTreeEntity prerequisite, PublicId focus) {
        if (!PrimitiveData.get().hasPublicId(focus)) {
            throw new IllegalArgumentException("the statement it is a precondition of is not written.");
        }
        AnfExpressionBuilder builder = new AnfExpressionBuilder(prerequisite);
        builder.associatedStatement(EntityProxy.Semantic.make(focus), KometConcept.PRECONDITION_ASSOCIATION);
        return builder.asDiTree();
    }

    /**
     * A statement with the relation it has to another statement of its answer: that statement as
     * an associated statement, under the relation the specification of a Complex Concept names,
     * as the statement about a complication is {@code Due to} the statement about its cause.
     *
     * @param statement the statement that has the relation
     * @param to        the identity of the statement it has the relation to
     * @param relation  the relation, as the specification names it
     * @param view      the view the relation's concept is read under
     * @return the statement, naming the other one
     * @throws IllegalArgumentException when the other statement is not in the knowledge base, or the
     *                                  relation names no concept of it
     */
    static DiTreeEntity related(DiTreeEntity statement, PublicId to, QuestionnaireText.Relation relation, ViewCalculator view) {
        if (!PrimitiveData.get().hasPublicId(to)) {
            throw new IllegalArgumentException("the statement it is " + relation.word() + " is not written.");
        }
        String identifier = network.ike.komet.claude.block.Tokens.concept(relation.association())
                .flatMap(network.ike.komet.claude.block.Tokens.Concept::identifier)
                .orElseThrow(() -> new IllegalArgumentException("its relation, " + relation.association() + ", names no concept."));
        if (!GraphTools.inStore(identifier)) {
            throw new IllegalArgumentException("it names " + identifier + ", which is not in this knowledge base.");
        }
        long concept = GraphTools.resolveConcept(identifier, view)
                .orElseThrow(() -> new IllegalArgumentException("its relation, " + relation.word() + ", is not active in this view."))
                .nid();
        AnfExpressionBuilder builder = new AnfExpressionBuilder(statement);
        builder.relatedStatement(EntityProxy.Semantic.make(to), dev.ikm.tinkar.terms.ConceptFacade.make(concept));
        return builder.asDiTree();
    }

    /**
     * The tree of the statement an answer states.
     *
     * @param stated the statement, as the fields the block wrote
     * @param view   the view its identifiers are read under
     * @return the statement's tree
     * @throws IllegalArgumentException when it names a concept the knowledge base lacks, or is not a well-formed statement
     */
    static DiTreeEntity tree(Stated stated, ViewCalculator view) {
        AnfStatement statement = AnfAdoc.parse(String.join("\n", stated.block()) + "\n", identifier -> {
            // a parse keeps an identifier that does not resolve, as a question to clarify; a write must not
            if (!GraphTools.inStore(identifier)) {
                throw new IllegalArgumentException("it names " + identifier + ", which is not in this knowledge base.");
            }
            return GraphTools.resolveConcept(identifier, view);
        });
        if (statement == null) {
            throw new IllegalArgumentException("it names no statement type.");
        }
        DiTreeEntity tree = AnfProjection.toTree(statement);
        List<String> broken = AnfExpressionBuilder.wellFormedness(tree);
        if (!broken.isEmpty()) {
            throw new IllegalArgumentException("it is not a well-formed ANF statement: " + String.join("; ", broken) + ".");
        }
        return tree;
    }

    /**
     * Makes one statement agree with what its entry now states.
     *
     * @param statement the statement's identity
     * @param block     the block's element semantic
     * @param module    the block's module, which a new statement is written in
     * @param document  whether the block is a stored document's own, read as the document reads it
     * @param tree      the tree the entry states; empty when it states nothing
     * @param view      the view
     * @param edit      whose change it is
     * @return what was done
     * @throws Refusal when someone else's pending change stands in the way
     */
    private static Outcome settle(PublicId statement, SemanticEntity<?> block, long module, boolean document,
                                  Optional<DiTreeEntity> tree, ViewCalculator view, EditCoordinate edit) {
        if (!PrimitiveData.get().hasPublicId(statement)
                || !(EntityHandle.get(EntityService.get().nidForPublicId(statement)).orNull() instanceof SemanticRecord record)) {
            if (tree.isEmpty()) {
                return Outcome.UNCHANGED;
            }
            Transaction transaction = Transaction.make("Questionnaire answer " + statement.idString());
            try {
                StampEntity<?> stamp = transaction.getStamp(State.ACTIVE, edit.getAuthorNidForChanges(), module, edit.getDefaultPathNid());
                writeNew(transaction, statement, block.nid(), stamp, tree.get());
                return Outcome.WRITTEN;
            } catch (RuntimeException failure) {
                transaction.cancel();
                throw failure;
            }
        }
        boolean cancelled = false;
        Optional<SemanticEntityVersion> head = head(record, document, view);
        if (head.isPresent() && head.get().uncommitted()) {
            SemanticEntityVersion pending = head.get();
            long author = pending.stamp().authorNid();
            if (author != edit.getAuthorNidForChanges() && !DocumentPairing.pairedBlock(block.nid())) {
                throw new Refusal("an edit of it by " + StampNames.name(view, author) + " is pending");
            }
            boolean active = pending.stamp().state() == State.ACTIVE;
            if (tree.isPresent() && active) {
                if (tree.get().equals(pending.fieldValues().get(0))) {
                    return Outcome.UNCHANGED;
                }
                // the author's pending version is rewritten in place: a run of answers is one uncommitted change
                Transaction transaction = Transaction.forVersion(pending)
                        .orElseGet(() -> Transaction.make("Questionnaire answer " + statement.idString()));
                writeVersion(transaction, record, pending.stamp(), tree.get());
                return Outcome.WRITTEN;
            }
            if (tree.isEmpty() && !active) {
                return Outcome.UNCHANGED;
            }
            // the pending change is of the other state: it is cancelled, and the statement settled from what was committed
            Transaction transaction = Transaction.forVersion(pending)
                    .orElseThrow(() -> new Refusal("its pending change belongs to no open change; commit or cancel it first"));
            transaction.cancel();
            cancelled = true;
            head = head(record, document, view);
        }
        if (head.isEmpty()) {
            // every version it had was cancelled: it reads as a statement never made
            if (tree.isEmpty()) {
                return cancelled ? Outcome.RETIRED : Outcome.UNCHANGED;
            }
            write(statement, record, State.ACTIVE, module, tree.get(), edit);
            return Outcome.WRITTEN;
        }
        SemanticEntityVersion committed = head.get();
        boolean active = committed.stamp().state() == State.ACTIVE;
        if (tree.isPresent()) {
            if (active && tree.get().equals(committed.fieldValues().get(0))) {
                return cancelled ? Outcome.WRITTEN : Outcome.UNCHANGED;
            }
            write(statement, record, State.ACTIVE, committed.moduleNid(), tree.get(), edit);
            return Outcome.WRITTEN;
        }
        if (!active) {
            return cancelled ? Outcome.RETIRED : Outcome.UNCHANGED;
        }
        write(statement, record, State.INACTIVE, committed.moduleNid(), (DiTreeEntity) committed.fieldValues().get(0), edit);
        return Outcome.RETIRED;
    }

    /** Writes a new uncommitted version of a statement the store has, in a change of its own. */
    private static void write(PublicId statement, SemanticRecord record, State state, long module, DiTreeEntity tree,
                              EditCoordinate edit) {
        Transaction transaction = Transaction.make("Questionnaire answer " + statement.idString());
        try {
            StampEntity<?> stamp = transaction.getStamp(state, edit.getAuthorNidForChanges(), module, edit.getDefaultPathNid());
            // read again: a cancelled change left the record as it was, and the record is what the version is added to
            SemanticRecord current = EntityHandle.get(record.nid()).orNull() instanceof SemanticRecord now ? now : record;
            writeVersion(transaction, current, stamp, tree);
        } catch (RuntimeException failure) {
            transaction.cancel();
            throw failure;
        }
    }

    /** Writes a version of a statement under a stamp, replacing the version that stamp already wrote. */
    private static void writeVersion(Transaction transaction, SemanticRecord record, StampEntity<?> stamp, DiTreeEntity tree) {
        SemanticRecord updated = record.with(new SemanticVersionRecord(record, stamp.nid(), Lists.immutable.of(tree))).build();
        transaction.addComponent(updated);
        EntityService.get().putEntity(updated);
    }

    /** Writes a statement's semantic with its one version, as {@code Add ANF statement} does, under the given identity. */
    private static void writeNew(Transaction transaction, PublicId statement, long block, StampEntity<?> stamp, DiTreeEntity tree) {
        long nid = EntityService.get().nidForSemantic(KometPattern.ANF_STATEMENT_PATTERN.publicId(), statement);
        PublicIdentifierRecord identifier = PublicIdentifierRecord.make(statement);
        RecordListBuilder<SemanticVersionRecord> versions = RecordListBuilder.make();
        SemanticRecord semantic = SemanticRecordBuilder.builder()
                .nid(nid)
                .mostSignificantBits(identifier.mostSignificantBits())
                .leastSignificantBits(identifier.leastSignificantBits())
                .additionalUuidLongs(identifier.additionalUuidLongs())
                .patternNid(KometPattern.ANF_STATEMENT_PATTERN.nid())
                .referencedComponentNid(block)
                .versions(versions)
                .build();
        versions.add(SemanticVersionRecordBuilder.builder().chronology(semantic).stampNid(stamp.nid())
                .fieldValues(Lists.immutable.of(tree)).build());
        SemanticRecord built = SemanticRecordBuilder.builder(semantic).versions(versions.toImmutable()).build();
        transaction.addComponent(built);
        EntityService.get().putEntity(built);
    }

    /**
     * The latest version of a block or of a statement about it, in either state: as the document
     * reads it for a stored document's own block, whose module a view need not see, and at the
     * view's position otherwise.
     *
     * @param semantic a block's element semantic, or a statement about one
     * @param document whether the block is a stored document's own
     * @param view     the view
     * @return the latest version, pending ones included; empty when there is none
     */
    static Optional<SemanticEntityVersion> head(SemanticEntity<?> semantic, boolean document, ViewCalculator view) {
        if (document) {
            @SuppressWarnings("unchecked")
            SemanticEntity<SemanticEntityVersion> versions = (SemanticEntity<SemanticEntityVersion>) semantic;
            return Optional.ofNullable(GitDocumentMaterializer.latest(versions, true));
        }
        Latest<SemanticEntityVersion> latest = StampCalculatorWithCache.getCalculator(
                view.viewCoordinateRecord().stampCoordinate().withAllowedStates(StateSet.ACTIVE_AND_INACTIVE)).latest(semantic.nid());
        return latest.isPresent() ? Optional.of(latest.get()) : Optional.empty();
    }
}
