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

import network.ike.komet.claude.block.Tokens;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Entry;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Expansion;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Field;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Focused;
import network.ike.komet.claude.questionnaire.QuestionnaireText.FollowUp;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Form;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Further;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Member;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Prerequisite;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Settled;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Stated;
import network.ike.komet.claude.questionnaire.QuestionnaireText.Uniform;
import org.evrete.Configuration;
import org.evrete.KnowledgeService;
import org.evrete.api.ActivationMode;
import org.evrete.api.Knowledge;
import org.evrete.api.StatefulSession;
import org.evrete.api.builders.RuleSetBuilder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * The explication of an answer: the statements it states and the additional questions it raises,
 * worked out by rules in an Evrete session.
 *
 * <p>The rules are driven by data. They name no form, no question and no concept: each one
 * matches facts in the session, and the facts are what the knowledge base contains. A Complex
 * Concept's specification, a semantic of the concept, is read as facts: its focus
 * ({@link FocusOf}) and each prerequisite ({@link PrerequisiteOf}), or how its members are joined
 * ({@link JoinedBy}) and each member ({@link MemberOf}). The answer, kept in the text of its
 * block, is read as facts as well: the statement it gives about the question's topic
 * ({@link Known}), the further statements of the choice chosen ({@link Raised}), and each answer
 * given to an additional question ({@link Given}). What another specification says, the same
 * rules do.
 *
 * <p>The rules carry an answer as far as the specifications go. A known statement about a Complex
 * Concept is stated as its specification says, and raises a statement about each prerequisite or
 * member. A raised statement that is not determined asks an additional question. An answer to
 * that question makes the statement known, and a statement that has become known is taken up by
 * the same rules in its turn. So an answer to one question raises additional questions to any
 * depth, each of them from a specification and none of them written in a rule.
 *
 * <p>A Complex Concept may assert a relation of its own: its specification relates a prerequisite
 * to its focus otherwise than as a precondition, as a complication is {@code Due to} a disease
 * ({@link QuestionnaireText.Expansion#asserted()}), or its members, joined by OR, all assert the
 * same. A statement about such a concept is kept, whatever its value, so an answer about it
 * always states the concept itself. Only a statement that affirms it raises its parts: the
 * statement about the focus, and the statement about what is asserted, to which the first has
 * the relation. "X due to Y is absent" does not say that X is absent, nor that Y is, so nothing
 * is said of either.
 *
 * <p>A statement that is not determined is not expanded until its question is answered: its parts
 * are asked about once it is known, not before. What the session contains when no rule has anything
 * left to do is what the answer states: each statement still raised and not determined, and each
 * known statement, whether a specification gave it or none applies to it.
 *
 * <p>A statement raised for another is named within it, as {@code whole/member}, and an answer to
 * its additional question is kept under that name.
 */
public final class QuestionnaireExplication {

    /** What stands between the name of a statement and the name of one raised for it. */
    public static final String WITHIN = "/";

    private static final String RESULT_GIVEN = "A raised statement whose result is given is known";
    private static final String ASKS = "A raised statement that is not determined asks an additional question";
    private static final String ANSWERED = "A raised statement that is not determined, whose additional question is answered, is"
            + " known as that answer says";
    private static final String FOCUS = "A known statement about a Complex Concept that has a focus is stated about the focus;"
            + " where the concept asserts a relation of its own, as its cause, it is stated about the concept itself";
    private static final String AFFIRMED_FOCUS = "A known statement that affirms a Complex Concept that has a focus and asserts a"
            + " relation of its own raises a statement about the focus, with its value";
    private static final String PREREQUISITE = "A known statement about a Complex Concept that has a prerequisite raises a"
            + " statement about the prerequisite, with the value the specification fixes; where the concept asserts a relation of"
            + " its own, only a statement that affirms it does";
    private static final String JOINED = "A known statement about a Complex Concept whose members are joined gives way to its"
            + " members, and is stated itself only where it does not say which member it is true of; where every member asserts"
            + " the same relation, it is stated itself whatever its value";
    private static final String MEMBER = "A known statement about a Complex Concept whose members are joined raises a statement"
            + " about each member: with its own value where that is true of each, and as not determined where it does not say"
            + " which; where every member asserts the same relation, only a statement that affirms the concept does";
    private static final String ASSERTED = "A known statement that affirms a Complex Concept whose members all assert the same"
            + " relation raises a statement about what they assert, with the value the specifications fix";

    private static final List<String> RULES = List.of(RESULT_GIVEN, ASKS, ANSWERED, FOCUS, AFFIRMED_FOCUS, PREREQUISITE, JOINED,
            MEMBER, ASSERTED);

    private QuestionnaireExplication() {
    }

    /**
     * What an answer explicates to.
     *
     * @param statements every statement it states, in order: the entry's own, then each further
     *                   statement of the chosen choice, then each its Complex Concept states, each
     *                   one followed by the statements raised for it
     * @param questions  the additional questions it raises, in the order of their statements,
     *                   each with the answer given to it
     * @param ofChoice   how many of the statements, after the entry's own, come from the further
     *                   statements of the chosen choice
     */
    public record Explicated(List<Stated> statements, List<FollowUp> questions, int ofChoice) {
        /** Copies the lists. */
        public Explicated {
            statements = List.copyOf(statements);
            questions = List.copyOf(questions);
        }

        private int first() {
            return !statements.isEmpty() && statements.getFirst().own() ? 1 : 0;
        }

        /** @return the entry's own statement; empty when the answer states none of its own */
        public Optional<Stated> own() {
            return first() == 1 ? Optional.of(statements.getFirst()) : Optional.empty();
        }

        /** @return every statement the answer states beside the entry's own, in order */
        public List<Stated> beside() {
            return statements.subList(first(), statements.size());
        }

        /** @return the statements that come from the further statements of the chosen choice */
        public List<Stated> further() {
            return statements.subList(first(), first() + ofChoice);
        }

        /** @return the statements the entry's Complex Concept states, beside the entry's own */
        public List<Stated> expanded() {
            return statements.subList(first() + ofChoice, statements.size());
        }
    }

    private static final Explicated NOTHING = new Explicated(List.of(), List.of(), 0);

    // ── What a Complex Concept's specification says, as facts ────────────────────────────────

    /**
     * A Complex Concept has a focus: a statement about the concept is a statement about the focus.
     *
     * @param concept the Complex Concept, as a statement writes its topic
     * @param focused its specification
     */
    public record FocusOf(String concept, Focused focused) {
    }

    /**
     * A Complex Concept has a prerequisite: what a statement about the concept takes to be so.
     *
     * @param concept      the Complex Concept, as a statement writes its topic
     * @param index        where the prerequisite stands among those of its specification
     * @param prerequisite the prerequisite, with the value the specification fixes
     */
    public record PrerequisiteOf(String concept, int index, Prerequisite prerequisite) {
    }

    /**
     * The members of a Complex Concept are joined, by AND or by OR.
     *
     * @param concept the Complex Concept, as a statement writes its topic
     * @param uniform its specification
     */
    public record JoinedBy(String concept, Uniform uniform) {
    }

    /**
     * A Complex Concept has a member.
     *
     * @param concept the Complex Concept, as a statement writes its topic
     * @param index   where the member stands among those of its specification
     * @param uniform the specification
     * @param member  the member
     */
    public record MemberOf(String concept, int index, Uniform uniform, Member member) {
    }

    /**
     * The members of a Complex Concept, joined by OR, all assert the same: whichever member a
     * statement that affirms the concept is true of, that is so.
     *
     * @param concept      the Complex Concept, as a statement writes its topic
     * @param index        where it stands among what the members assert alike
     * @param uniform      the specification
     * @param prerequisite what is asserted, with the value the members' specifications fix and the
     *                     relation they name
     */
    public record AssertedOf(String concept, int index, Uniform uniform, Prerequisite prerequisite) {
    }

    // ── What an answer says, as facts ────────────────────────────────────────────────────────

    /**
     * The fields every statement of the answer has: those of the entry's form and group.
     *
     * @param fields the fields
     */
    public record Shared(List<Field> fields) {
    }

    /**
     * A statement an answer or a specification raises, as it is first written, before any answer
     * to an additional question.
     *
     * @param stated the statement
     * @param place  where it stands among the statements of its answer
     * @param above  the Complex Concepts it was raised within
     * @param asks   the words of its additional question, where the form gives them
     */
    public record Raised(Stated stated, List<Integer> place, List<String> above, Optional<String> asks) {
        /** @return whether its result is not determined */
        public boolean notDetermined() {
            return QuestionnaireText.undetermined(stated).isPresent();
        }
    }

    /**
     * A statement whose result is known: the answer itself, a statement raised with its result
     * given, one an answer to its additional question made known, or one a specification gave in
     * place of another: about the focus, or about the Complex Concept itself where its members
     * are not known.
     *
     * @param stated   the statement
     * @param place    where it stands among the statements of its answer
     * @param above    the Complex Concepts it was raised within
     * @param explicit whether a specification gave it: no specification is applied to it again
     */
    public record Known(Stated stated, List<Integer> place, List<String> above, boolean explicit) {
        /**
         * A known statement no specification has been applied to.
         *
         * @param stated the statement
         * @param place  where it stands among the statements of its answer
         * @param above  the Complex Concepts it was raised within
         */
        public Known(Stated stated, List<Integer> place, List<String> above) {
            this(stated, place, above, false);
        }

        /**
         * Whether a specification of a concept says how this statement is explicated: the
         * statement is about that concept, no specification gave it, and it was not raised within
         * that concept's own expansion.
         *
         * @param concept the concept a specification is of
         * @return true when the specification applies
         */
        public boolean about(String concept) {
            return !explicit && topic(stated).filter(concept::equals).isPresent() && !above.contains(concept);
        }

        /** The statement a specification gives in place of this one. */
        private Known given(Stated by) {
            return new Known(by, place, above, true);
        }

        /**
         * Whether a specification that joins its members can say anything of this statement. It
         * cannot where the statement does not say which member it is true of and its scale has no
         * value for not determined. The answer itself then states nothing, and its card says why
         * ({@link QuestionnaireText#withheld}); a statement raised for another is stated as it is.
         */
        private boolean givesWayTo(Uniform uniform) {
            return stated.own() || uniform.asserts() || !QuestionnaireText.undistributed(uniform, stated)
                    || QuestionnaireText.notDetermined(stated).isPresent();
        }

        /** Where the statement at an index among those this one raises stands. */
        private List<Integer> at(int index) {
            // the statements the answer's own Complex Concept raises stand after the further statements of its choice
            List<Integer> at = new ArrayList<>(stated.own() ? List.of(2) : place);
            at.add(index);
            return List.copyOf(at);
        }

        /**
         * Where a statement stands that belongs next to the one at an index among those this one
         * raises: after that one, and before whatever that one raises in its turn, whose indexes
         * are zero or more.
         *
         * @param index  the index of the statement it stands next to
         * @param before a negative index among those that stand there, the least first
         */
        private List<Integer> beside(int index, int before) {
            List<Integer> beside = new ArrayList<>(at(index));
            beside.add(before);
            return List.copyOf(beside);
        }

        /** The Complex Concepts a statement this one raises is raised within. */
        private List<String> within() {
            List<String> within = new ArrayList<>(above);
            topic(stated).ifPresent(within::add);
            return List.copyOf(within);
        }
    }

    /**
     * An additional question: what a raised statement that is not determined asks.
     *
     * @param name  the statement's name, under which the answer is kept
     * @param words the question's words
     * @param place where its statement stands among the statements of its answer
     */
    public record Asked(String name, String words, List<Integer> place) {
    }

    /**
     * An answer given to an additional question.
     *
     * @param name   the name of the statement the question is about
     * @param answer the answer
     */
    public record Given(String name, Settled answer) {
    }

    private static final Comparator<List<Integer>> BY_PLACE = (one, other) -> {
        for (int i = 0; i < Math.min(one.size(), other.size()); i++) {
            int compared = Integer.compare(one.get(i), other.get(i));
            if (compared != 0) {
                return compared;
            }
        }
        return Integer.compare(one.size(), other.size());
    };

    /** The rules, read once and used for every answer. */
    private static final class Rules {
        private static final Knowledge KNOWLEDGE = build();

        private static Knowledge build() {
            Configuration configuration = new Configuration();
            // every condition and action here is Java, so the engine needs no compiler
            configuration.set(Configuration.DISABLE_LITERAL_DATA, "true");
            Knowledge knowledge = new KnowledgeService(configuration).newKnowledge();
            RuleSetBuilder<Knowledge> rules = knowledge.builder();

            rules.newRule(RESULT_GIVEN).forEach("$raised", Raised.class)
                    .where(one(Raised.class, raised -> !raised.notDetermined()), "$raised")
                    .execute(context -> {
                        Raised raised = context.get("$raised");
                        context.delete(raised);
                        context.insert(new Known(raised.stated(), raised.place(), raised.above()));
                    });
            rules.newRule(ASKS).forEach("$raised", Raised.class)
                    .where(one(Raised.class, Raised::notDetermined), "$raised")
                    .execute(context -> {
                        Raised raised = context.get("$raised");
                        context.insert(new Asked(raised.stated().name(), words(raised), raised.place()));
                    });
            rules.newRule(ANSWERED).forEach("$asked", Asked.class, "$raised", Raised.class, "$given", Given.class)
                    .where(both(Asked.class, Raised.class, (asked, raised) -> asked.name().equals(raised.stated().name())),
                            "$asked", "$raised")
                    .where(both(Asked.class, Given.class, (asked, given) -> asked.name().equals(given.name())), "$asked", "$given")
                    .execute(context -> {
                        Raised raised = context.get("$raised");
                        Given given = context.get("$given");
                        context.delete(raised);
                        context.insert(new Known(QuestionnaireText.known(raised.stated(), given.answer()), raised.place(), raised.above()));
                    });
            rules.newRule(FOCUS).forEach("$known", Known.class, "$focus", FocusOf.class)
                    .where(both(Known.class, FocusOf.class, (known, focus) -> known.about(focus.concept())), "$known", "$focus")
                    .execute(context -> {
                        Known known = context.get("$known");
                        FocusOf focus = context.get("$focus");
                        context.delete(known);
                        QuestionnaireText.own(known.stated(), Optional.of(focus.focused()))
                                .ifPresent(stated -> context.insert(known.given(stated)));
                    });
            rules.newRule(AFFIRMED_FOCUS).forEach("$known", Known.class, "$focus", FocusOf.class)
                    .where(both(Known.class, FocusOf.class, (known, focus) -> known.about(focus.concept())
                            && focus.focused().asserts() && QuestionnaireText.affirmed(known.stated())), "$known", "$focus")
                    .execute(context -> {
                        Known known = context.get("$known");
                        FocusOf focus = context.get("$focus");
                        // raised, not given: a focus that is a Complex Concept is explicated in its turn
                        context.insert(new Raised(QuestionnaireText.ofFocus(known.stated(), focus.focused()), known.at(0), known.within(),
                                Optional.empty()));
                    });
            rules.newRule(PREREQUISITE)
                    .forEach("$known", Known.class, "$prerequisite", PrerequisiteOf.class, "$focus", FocusOf.class, "$shared", Shared.class)
                    .where(both(Known.class, PrerequisiteOf.class, (known, prerequisite) -> known.about(prerequisite.concept())),
                            "$known", "$prerequisite")
                    .where(both(PrerequisiteOf.class, FocusOf.class, (prerequisite, focus) -> prerequisite.concept().equals(focus.concept())),
                            "$prerequisite", "$focus")
                    .where(both(Known.class, FocusOf.class,
                            (known, focus) -> !focus.focused().asserts() || QuestionnaireText.affirmed(known.stated())), "$known", "$focus")
                    .execute(context -> {
                        Known known = context.get("$known");
                        PrerequisiteOf prerequisite = context.get("$prerequisite");
                        FocusOf focus = context.get("$focus");
                        Shared shared = context.get("$shared");
                        // what is asserted is what the statement about the focus has the relation to; a precondition is one
                        // of the statement the concept is stated by
                        boolean asserts = focus.focused().asserts();
                        String from = asserts ? QuestionnaireText.focusName(known.stated(), focus.focused()) : known.stated().name();
                        // what the focus is related to stands next to the focus, before whatever the focus raises in its turn
                        List<Integer> place = asserts ? known.beside(0, prerequisite.index() - focus.focused().prerequisites().size())
                                : known.at(prerequisite.index() + 1);
                        context.insert(new Raised(QuestionnaireText.ofPrerequisite(known.stated(), prerequisite.prerequisite(),
                                shared.fields(), from), place, known.within(), Optional.empty()));
                    });
            rules.newRule(JOINED).forEach("$known", Known.class, "$joined", JoinedBy.class)
                    .where(both(Known.class, JoinedBy.class,
                            (known, joined) -> known.about(joined.concept()) && known.givesWayTo(joined.uniform())), "$known", "$joined")
                    .execute(context -> {
                        Known known = context.get("$known");
                        JoinedBy joined = context.get("$joined");
                        context.delete(known);
                        QuestionnaireText.own(known.stated(), Optional.of(joined.uniform()))
                                .ifPresent(stated -> context.insert(known.given(stated)));
                    });
            rules.newRule(MEMBER).forEach("$known", Known.class, "$member", MemberOf.class)
                    .where(both(Known.class, MemberOf.class,
                            (known, member) -> known.about(member.concept()) && known.givesWayTo(member.uniform())
                                    && (!member.uniform().asserts() || QuestionnaireText.affirmed(known.stated()))), "$known", "$member")
                    .execute(context -> {
                        Known known = context.get("$known");
                        MemberOf member = context.get("$member");
                        // what the members assert alike stands before them
                        int at = member.uniform().asserted().size() + member.index();
                        QuestionnaireText.ofMember(known.stated(), member.uniform(), member.member())
                                .ifPresent(stated -> context.insert(new Raised(stated, known.at(at), known.within(), Optional.empty())));
                    });
            rules.newRule(ASSERTED).forEach("$known", Known.class, "$asserted", AssertedOf.class, "$shared", Shared.class)
                    .where(both(Known.class, AssertedOf.class,
                            (known, asserted) -> known.about(asserted.concept()) && known.givesWayTo(asserted.uniform())
                                    && QuestionnaireText.affirmed(known.stated())), "$known", "$asserted")
                    .execute(context -> {
                        Known known = context.get("$known");
                        AssertedOf asserted = context.get("$asserted");
                        Shared shared = context.get("$shared");
                        // the statement about the concept itself is the one that has the relation to it
                        context.insert(new Raised(QuestionnaireText.ofPrerequisite(known.stated(), asserted.prerequisite(), shared.fields(),
                                known.stated().name()), known.at(asserted.index()), known.within(), Optional.empty()));
                    });
            rules.build();
            return knowledge;
        }

        private static <A> Predicate<Object[]> one(Class<A> type, Predicate<A> test) {
            return facts -> test.test(type.cast(facts[0]));
        }

        private static <A, B> Predicate<Object[]> both(Class<A> one, Class<B> other, BiPredicate<A, B> test) {
            return facts -> test.test(one.cast(facts[0]), other.cast(facts[1]));
        }
    }

    private static Optional<String> topic(Stated stated) {
        return stated.fields().stream().filter(field -> field.word().equals("topic")).map(Field::value).findFirst();
    }

    /** The words of the additional question about a raised statement: those its form gives it, else what it is about. */
    private static String words(Raised raised) {
        String topic = topic(raised.stated()).orElse("");
        return raised.asks().orElseGet(() -> Tokens.concept(topic).map(Tokens.Concept::label).orElse(topic));
    }

    /**
     * What the specification of a Complex Concept says, as facts: its focus and each prerequisite,
     * or how its members are joined, each member, and what the members assert alike.
     *
     * @param concept   the Complex Concept, as a statement writes its topic
     * @param expansion the concept's specification, as read from the knowledge base
     * @return the facts
     */
    public static List<Object> facts(String concept, Expansion expansion) {
        List<Object> facts = new ArrayList<>();
        switch (expansion) {
            case Focused focused -> {
                facts.add(new FocusOf(concept, focused));
                for (int i = 0; i < focused.prerequisites().size(); i++) {
                    facts.add(new PrerequisiteOf(concept, i, focused.prerequisites().get(i)));
                }
            }
            case Uniform uniform -> {
                facts.add(new JoinedBy(concept, uniform));
                for (int i = 0; i < uniform.members().size(); i++) {
                    facts.add(new MemberOf(concept, i, uniform, uniform.members().get(i)));
                }
                for (int i = 0; i < uniform.asserted().size(); i++) {
                    facts.add(new AssertedOf(concept, i, uniform, uniform.asserted().get(i)));
                }
            }
        }
        return facts;
    }

    /**
     * The name a statement's name is within, as {@code whole} for {@code whole/member}.
     *
     * @param name a statement's name within its entry
     * @return the name it is within; empty for a statement raised for the entry's own, whose name is empty
     */
    public static String above(String name) {
        int at = name.lastIndexOf(WITHIN);
        return at < 0 ? "" : name.substring(0, at);
    }

    /**
     * The rules, each by the sentence that says it, in the order they are declared.
     *
     * @return the sentences
     */
    public static List<String> rules() {
        return RULES;
    }

    /**
     * Explicates one entry's answer.
     *
     * @param form  the form, with the specifications of the Complex Concepts its answers reach
     *              ({@link Form#expanded})
     * @param entry an entry of the form, or the entry as it would be with another answer
     * @return what its answer states and asks; nothing for an entry that is not answered. An entry
     *         that adds to another entry's statement asks no additional question
     */
    public static Explicated of(Form form, Entry entry) {
        if (entry.answer().isEmpty()) {
            return NOTHING;
        }
        // what the knowledge base specifies: of each Complex Concept the form's answers reach, and of the one this
        // entry asks about
        Map<String, Expansion> specified = new LinkedHashMap<>(form.specifications());
        entry.expansion().ifPresent(expansion -> entry.topic().ifPresent(topic -> specified.put(topic, expansion)));
        List<Object> facts = new ArrayList<>();
        specified.forEach((concept, expansion) -> facts.addAll(facts(concept, expansion)));
        // what the answer says: the statement it gives, the further statements of its choice, and each answer to an
        // additional question
        facts.add(new Shared(entry.shared()));
        QuestionnaireText.whole(form, entry).ifPresent(whole -> facts.add(new Known(whole, List.of(0), List.of())));
        Map<String, String> asks = new LinkedHashMap<>();
        for (Further each : entry.choice().map(QuestionnaireText.Choice::further).orElse(List.of())) {
            each.asks().ifPresent(words -> asks.put(each.name(), words));
        }
        List<Stated> further = QuestionnaireText.furtherAsked(entry);
        for (int i = 0; i < further.size(); i++) {
            facts.add(new Raised(further.get(i), List.of(1, i), List.of(), Optional.ofNullable(asks.get(further.get(i).name()))));
        }
        entry.followed().forEach(each -> facts.add(new Given(each.name(), each.answer())));

        record Placed(Stated stated, List<Integer> place) {
        }
        List<Placed> stating = new ArrayList<>();
        List<Asked> asked = new ArrayList<>();
        // every rule on the agenda fires before the facts its actions raised are taken up: in the engine's default
        // mode the first action that raises a fact ends the agenda, and the rules after it never see theirs
        try (StatefulSession session = Rules.KNOWLEDGE.newStatefulSession(ActivationMode.CONTINUOUS)) {
            facts.forEach(session::insert);
            session.fire();
            // what the session contains now is what the answer states: what is still not determined, and what is known
            session.forEachFact(Raised.class, each -> stating.add(new Placed(each.stated(), each.place())));
            session.forEachFact(Known.class, each -> stating.add(new Placed(each.stated(), each.place())));
            session.forEachFact(Asked.class, asked::add);
        }
        stating.sort(Comparator.comparing(Placed::place, BY_PLACE));
        asked.sort(Comparator.comparing(Asked::place, BY_PLACE));
        List<FollowUp> questions = entry.adds().isPresent() ? List.of()
                : asked.stream().map(each -> new FollowUp(each.name(), each.words(), entry.settled(each.name()))).toList();
        int ofChoice = (int) stating.stream().filter(each -> each.place().getFirst() == 1).count();
        return new Explicated(stating.stream().map(Placed::stated).toList(), questions, ofChoice);
    }
}
