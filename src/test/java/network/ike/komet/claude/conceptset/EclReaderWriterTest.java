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
package network.ike.komet.claude.conceptset;

import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.terms.KernelConcept;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.AttributeRefinement;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.SetOperation;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecification.ValueFilter;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationBuilder;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationSemantic;
import network.ike.komet.claude.conceptset.text.EclReader;
import network.ike.komet.claude.conceptset.text.EclRefusal;
import network.ike.komet.claude.conceptset.text.EclWriter;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static network.ike.komet.claude.conceptset.EclTestSupport.outline;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The ECL reader and writer on what SNOMED's examples do not show (IKE-Network/ike-issues#1445):
 * the parts ECL 2.3 added, our path filter, literals, the places of refusals, and trees an editor
 * can build that no text gives.
 */
class EclReaderWriterTest {

    private final EclTestSupport.Minted concepts = new EclTestSupport.Minted();

    @BeforeAll
    static void startStore() {
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
    }

    @AfterAll
    static void stopStore() {
        PrimitiveData.stop();
    }

    /** Reads a text, checks the tree it gives, and checks that the tree is written as expected and read back the same. */
    private void reads(String text, String expectedOutline, String expectedWritten) {
        DiTreeEntity tree = EclReader.read(text, concepts);
        assertEquals(expectedOutline, outline(tree, concepts), text);
        String written = EclWriter.write(tree, concepts);
        assertEquals(expectedWritten, written, text);
        assertEquals(expectedOutline, outline(EclReader.read(written, concepts), concepts),
                "what is written reads as the same tree: " + written);
    }

    private EclRefusal refused(String text) {
        return assertThrows(EclRefusal.class, () -> EclReader.read(text, concepts), text);
    }

    private void leftOut(String text, String part, int line, int column) {
        EclRefusal refusal = refused(text);
        assertTrue(refusal.leftOut(), "refused as a part left out: " + refusal.getMessage());
        assertTrue(refusal.reason().startsWith(part), "expected \"" + part + "\", and it said: " + refusal.getMessage());
        assertEquals(line, refusal.line(), refusal.getMessage());
        assertEquals(column, refusal.column(), refusal.getMessage());
    }

    private void notEcl(String text, String part, int line, int column) {
        EclRefusal refusal = refused(text);
        assertFalse(refusal.leftOut(), "a fault in the text, not a part left out: " + refusal.getMessage());
        assertTrue(refusal.reason().contains(part), "expected \"" + part + "\", and it said: " + refusal.getMessage());
        assertEquals(line, refusal.line(), refusal.getMessage());
        assertEquals(column, refusal.column(), refusal.getMessage());
        assertTrue(refusal.getMessage().endsWith("(line " + line + ", column " + column + ")"), refusal.getMessage());
    }

    // ── What ECL 2.3 has beyond the examples ──────────────────────────────────

    @Test
    void everyConstraintOperatorIsReadAndWritten() {
        reads("<404684003", "DESCENDANT_OF(404684003)", "< 404684003");
        reads("<< 404684003", "DESCENDANT_OR_SELF_OF(404684003)", "<< 404684003");
        reads("<! 404684003", "CHILD_OF(404684003)", "<! 404684003");
        reads("<<! 404684003", "CHILD_OR_SELF_OF(404684003)", "<<! 404684003");
        reads("> 404684003", "ANCESTOR_OF(404684003)", "> 404684003");
        reads(">> 404684003", "ANCESTOR_OR_SELF_OF(404684003)", ">> 404684003");
        reads(">! 404684003", "PARENT_OF(404684003)", ">! 404684003");
        reads(">>! 404684003", "PARENT_OR_SELF_OF(404684003)", ">>! 404684003");
        reads("!!> (< 404684003)", "TOP_OF(DESCENDANT_OF(404684003))", "!!> (< 404684003)");
        // One operator stands before a focus; a second needs brackets.
        notEcl("!!> < 404684003", "Expected a concept, an asterisk or an opening bracket", 1, 5);
        reads("!!< (^ 700043003)", "BOTTOM_OF(MEMBER_OF(700043003))", "!!< ^ 700043003");
    }

    @Test
    void theReferenceSetsThatContainAConceptAreReadAndToldFromAnAlternateIdentifier() {
        reads("^R 195967001", "REFERENCE_SET_CONTAINING(195967001)", "^R 195967001");
        reads("^R (< 195967001 |Asthma|)", "REFERENCE_SET_CONTAINING(DESCENDANT_OF(195967001))", "^R (< 195967001)");
        reads("<< ^R 195967001", "DESCENDANT_OR_SELF_OF(REFERENCE_SET_CONTAINING(195967001))", "<< ^R 195967001");
        // An R that begins the alias of an alternate identifier is not the operator.
        reads("^RXNORM#1049502", "MEMBER_OF(RXNORM#1049502)", "^ RXNORM#1049502");
        reads("^ RXNORM#1049502", "MEMBER_OF(RXNORM#1049502)", "^ RXNORM#1049502");
    }

    @Test
    void conceptFiltersWrapWhatTheyFollowInTheOrderWritten() {
        reads("* {{ C active = * }}", "STATUS_FILTER(*, *)", "* {{ C active = * }}");
        reads("< 404684003 {{ c active != true }}", "STATUS_FILTER(DESCENDANT_OF(404684003), inactive)",
                "< 404684003 {{ C active = false }}");
        reads("* {{ C active = 1, moduleId = 900000000000207008, effectiveTime <= \"20200131\" }}",
                "TIME_FILTER[<= 2020-01-31T00:00:00Z](MODULE_FILTER(STATUS_FILTER(*, active), 900000000000207008))",
                "* {{ C active = true }} {{ C moduleId = 900000000000207008 }} {{ C effectiveTime <= \"20200131\" }}");
        reads("* {{ C moduleId != 900000000000207008 |core| }}",
                "MODULE_FILTER(*, SET_DIFFERENCE(*, 900000000000207008))",
                "* {{ C moduleId = (* MINUS 900000000000207008) }}");
        reads("* {{ C moduleId = (900000000000207008 731000124108) }}",
                "MODULE_FILTER(*, SET_OR(900000000000207008, 731000124108))",
                "* {{ C moduleId = (900000000000207008 OR 731000124108) }}");
        reads("* {{ C moduleId = << 900000000000443000 }}",
                "MODULE_FILTER(*, DESCENDANT_OR_SELF_OF(900000000000443000))",
                "* {{ C moduleId = << 900000000000443000 }}");
        // A filter stands after the operator's focus and filters what the operator gives.
        reads("(< 404684003 {{ C active = 0 }}) {{ C active = 1 }}",
                "STATUS_FILTER(STATUS_FILTER(DESCENDANT_OF(404684003), inactive), active)",
                "< 404684003 {{ C active = false }} {{ C active = true }}");
    }

    @Test
    void thePathFilterIsReadAndWrittenAsTheModuleFilterIs() {
        reads("< 404684003 {{ C pathId = 111115 |Development path| }}",
                "PATH_FILTER(DESCENDANT_OF(404684003), 111115)",
                "< 404684003 {{ C pathId = 111115 }}");
        reads("< 404684003 {{ C pathId = (111115 222226), active = 1 }}",
                "STATUS_FILTER(PATH_FILTER(DESCENDANT_OF(404684003), SET_OR(111115, 222226)), active)",
                "< 404684003 {{ C pathId = (111115 OR 222226) }} {{ C active = true }}");
    }

    @Test
    void aHistorySupplementComesLastAndKeepsItsProfile() {
        reads("<< 195967001 {{ + HISTORY }}", "HISTORY_EXTENSION(DESCENDANT_OR_SELF_OF(195967001))",
                "<< 195967001 {{ + HISTORY }}");
        reads("<< 195967001 {{+history_mod}}", "HISTORY_EXTENSION[MOD](DESCENDANT_OR_SELF_OF(195967001))",
                "<< 195967001 {{ + HISTORY-MOD }}");
        reads("<< 195967001 {{ C active = 0 }} {{ + HISTORY-MAX }}",
                "HISTORY_EXTENSION[MAX](STATUS_FILTER(DESCENDANT_OR_SELF_OF(195967001), inactive))",
                "<< 195967001 {{ C active = false }} {{ + HISTORY-MAX }}");
        reads("(<< 195967001 {{ + HISTORY }}) {{ C active = 1 }}",
                "STATUS_FILTER(HISTORY_EXTENSION(DESCENDANT_OR_SELF_OF(195967001)), active)",
                "(<< 195967001 {{ + HISTORY }}) {{ C active = true }}");
        notEcl("<< 195967001 {{ + HISTORY }} {{ C active = 1 }}", "A history supplement comes last", 1, 30);
        notEcl("<< 195967001 {{ + HISTORY-ALL }}", "A history profile is MIN, MOD or MAX", 1, 27);
    }

    // ── Literals and not equal to ─────────────────────────────────────────────

    @Test
    void numbersTextAndTruthAreReadAsWhatTheyAre() {
        reads("* : 111115 = #-5", "SET_AND(*, ATTRIBUTE_REFINEMENT[= #-5](111115))", "* : 111115 = #-5");
        reads("* : 111115 >= #+250", "SET_AND(*, ATTRIBUTE_REFINEMENT[>= #250](111115))", "* : 111115 >= #250");
        reads("* : 111115 < #3.140", "SET_AND(*, ATTRIBUTE_REFINEMENT[< #3.140 decimal](111115))", "* : 111115 < #3.140");
        reads("* : 111115 = #12345678901234567890",
                "SET_AND(*, ATTRIBUTE_REFINEMENT[= #12345678901234567890 decimal](111115))",
                "* : 111115 = #12345678901234567890");
        reads("* : 111115 = false", "SET_AND(*, ATTRIBUTE_REFINEMENT[= false](111115))", "* : 111115 = false");
        reads("* : 111115 = \"a \\\"quoted\\\" back\\\\slash and star\\*\"",
                "SET_AND(*, ATTRIBUTE_REFINEMENT[= \"a \"quoted\" back\\slash and star*\"](111115))",
                "* : 111115 = \"a \\\"quoted\\\" back\\\\slash and star\\*\"");
        // true#1 is an alternate identifier, not a truth value.
        reads("* : 111115 = true#1", "SET_AND(*, ATTRIBUTE_REFINEMENT(111115, true#1))", "* : 111115 = true#1");
    }

    @Test
    void notEqualToIsReadAsWhatTheTreeAlreadySays() {
        // Before a number: less than it, or greater than it.
        reads("< 404684003 : 111115 != #5",
                "SET_AND(DESCENDANT_OF(404684003), SET_OR(ATTRIBUTE_REFINEMENT[< #5](111115), "
                        + "ATTRIBUTE_REFINEMENT[> #5](111115)))",
                "< 404684003 : 111115 < #5 OR 111115 > #5");
        reads("< 404684003 : 222226 = 333337, 111115 != #5",
                "SET_AND(DESCENDANT_OF(404684003), ATTRIBUTE_REFINEMENT(222226, 333337), "
                        + "SET_OR(ATTRIBUTE_REFINEMENT[< #5](111115), ATTRIBUTE_REFINEMENT[> #5](111115)))",
                "< 404684003 : 222226 = 333337, (111115 < #5 OR 111115 > #5)");
        // Before true or false: the other one.
        reads("* : 111115 != true", "SET_AND(*, ATTRIBUTE_REFINEMENT[= false](111115))", "* : 111115 = false");
        // Before a concept set: any concept, less the set.
        reads("* : { 111115 != << 222226 }",
                "SET_AND(*, ATTRIBUTE_GROUP(ATTRIBUTE_REFINEMENT(111115, SET_DIFFERENCE(*, DESCENDANT_OR_SELF_OF(222226)))))",
                "* : { 111115 = (* MINUS << 222226) }");
        leftOut("* : [1..2] 111115 != #5", "A cardinality on a number compared by not equal to", 1, 5);
        leftOut("* : 111115 != \"PANADOL\"", "Text compared by not equal to", 1, 12);
    }

    @Test
    void whatIsLeftOutOfLiteralsIsRefusedByNameAndPlace() {
        leftOut("< 373873005 :\n    111115 = \"PAN*\"", "Text with a wild card", 2, 18);
        leftOut("< 373873005 : 111115 = (\"PANADOL\" \"TYLENOL\")", "A set of text values", 1, 24);
        notEcl("* : 111115 < true", "Text and true or false compare by equal to only", 1, 5);
        notEcl("* : 111115 >= << 222226", "A concept set is compared by = or != only", 1, 12);
        notEcl("* : 111115 = #", "Expected a number after the number sign", 1, 15);
        notEcl("* : 111115 = \"PANADOL", "Text that opens with a quotation mark closes with one", 1, 14);
        notEcl("* {{ C effectiveTime >= \"2021-01-31\" }}", "An effective time is a date of eight digits", 1, 25);
    }

    // ── Refinements ───────────────────────────────────────────────────────────

    @Test
    void aFocusInBracketsGivesItsOperandsToTheSetAndOfItsRefinement() {
        reads("(< 404684003 AND ^ 700043003) : 111115 = 222226",
                "SET_AND(DESCENDANT_OF(404684003), MEMBER_OF(700043003), ATTRIBUTE_REFINEMENT(111115, 222226))",
                "(< 404684003 AND ^ 700043003) : 111115 = 222226");
        // Bracketed twice, the focus stays a Set AND of its own.
        reads("((< 404684003 AND ^ 700043003)) : 111115 = 222226",
                "SET_AND(SET_AND(DESCENDANT_OF(404684003), MEMBER_OF(700043003)), ATTRIBUTE_REFINEMENT(111115, 222226))",
                "((< 404684003 AND ^ 700043003)) : 111115 = 222226");
        reads("< 404684003 : (111115 = 222226 OR 333337 = 444448), { 555559 = 666660 }",
                "SET_AND(DESCENDANT_OF(404684003), SET_OR(ATTRIBUTE_REFINEMENT(111115, 222226), "
                        + "ATTRIBUTE_REFINEMENT(333337, 444448)), ATTRIBUTE_GROUP(ATTRIBUTE_REFINEMENT(555559, 666660)))",
                "< 404684003 : (111115 = 222226 OR 333337 = 444448), { 555559 = 666660 }");
        reads("< 404684003 : ({ 111115 = 222226 } OR 333337 = 444448) AND 555559 = 666660",
                "SET_AND(DESCENDANT_OF(404684003), SET_OR(ATTRIBUTE_GROUP(ATTRIBUTE_REFINEMENT(111115, 222226)), "
                        + "ATTRIBUTE_REFINEMENT(333337, 444448)), ATTRIBUTE_REFINEMENT(555559, 666660))",
                "< 404684003 : ({ 111115 = 222226 } OR 333337 = 444448), 555559 = 666660");
        reads("< 404684003 : { 111115 = 222226 OR [1..3] 333337 = < 444448 }",
                "SET_AND(DESCENDANT_OF(404684003), ATTRIBUTE_GROUP(SET_OR(ATTRIBUTE_REFINEMENT(111115, 222226), "
                        + "ATTRIBUTE_COUNT[1..3](ATTRIBUTE_REFINEMENT(333337, DESCENDANT_OF(444448))))))",
                "< 404684003 : { 111115 = 222226 OR [1..3] 333337 = < 444448 }");
        // A reversed attribute that begins without white space after its flag.
        reads("< 105590001 : R127489000 = < 373873005, 111115 = 222226",
                "SET_AND(DESCENDANT_OF(105590001), ATTRIBUTE_VALUE_PROJECTION(DESCENDANT_OF(373873005), 127489000), "
                        + "ATTRIBUTE_REFINEMENT(111115, 222226))",
                "(< 105590001 AND (< 373873005 . 127489000)) : 111115 = 222226");
    }

    @Test
    void andOrAndMinusAreNotMixedWithoutBrackets() {
        notEcl("< 404684003 AND < 19829001 OR < 301867009", "not mixed without brackets", 1, 28);
        notEcl("< 404684003 MINUS < 19829001 MINUS < 301867009", "MINUS takes two sets", 1, 30);
        notEcl("* : 111115 = 222226 AND 333337 = 444448 OR 555559 = 666660", "not mixed in a refinement", 1, 5);
        notEcl("* : { 111115 = 222226, 333337 = 444448 OR 555559 = 666660 }", "not mixed in an attribute group", 1, 40);
        leftOut("* : { 111115 = 222226, R 333337 = 444448 }", "A reversed attribute inside an attribute group", 1, 24);
    }

    // ── Faults in a text ──────────────────────────────────────────────────────

    @Test
    void aFaultInATextIsNamedAtItsLineAndColumn() {
        notEcl("", "Expected a concept, an asterisk or an opening bracket, and found the end of the text", 1, 1);
        notEcl("< 404684003 |clinical finding|:\n    363698007 |finding site| = ",
                "Expected a concept, an asterisk or an opening bracket, and found the end of the text", 2, 32);
        notEcl("< 12345", "A SNOMED CT identifier has 6 to 18 digits and does not start with 0", 1, 3);
        notEcl("< 404684003 404684003", "or the end of the text, and found '404684003'", 1, 13);
        notEcl("< 404684003 |clinical finding", "A term that opens with a pipe closes with one", 1, 13);
        notEcl("(< 404684003", "Expected a closing bracket, and found the end of the text", 1, 13);
        notEcl("< 404684003 : [2..1] 111115 = *", "The greatest of a cardinality is not below its least", 1, 15);
        notEcl("< 404684003 /* a comment with no end", "A comment that opens closes with an asterisk and a slash", 1, 13);
        notEcl("* {{ C status = 1 }}", "Expected a concept filter: active, moduleId, effectiveTime or pathId", 1, 8);
        notEcl("< LOINC#", "An alternate identifier has a code after its number sign", 1, 9);
        assertThrows(IllegalArgumentException.class, () -> EclReader.read(null, concepts));
        assertThrows(IllegalArgumentException.class, () -> EclReader.read("*", null));
    }

    @Test
    void anIdentifierNoConceptHasIsRefusedAtItsPlace() {
        concepts.unknown("999999999").unknown("LOINC#0-0");
        notEcl("< 404684003 :\n  363698007 = << 999999999 |no such concept|", "No concept here has the identifier 999999999",
                2, 18);
        notEcl("<< \"LOINC#0-0\"", "No concept here has the identifier LOINC#0-0", 1, 4);
    }

    // ── Trees an editor can build that no text gives ──────────────────────────

    @Test
    void anAttributeTestWhereAConceptSetIsWantedIsWrittenAfterAnAsterisk() {
        ConceptSetSpecificationBuilder lone = new ConceptSetSpecificationBuilder();
        AttributeRefinement attribute = lone.attribute(lone.root());
        lone.concept(attribute, concepts.concept("111115"));
        lone.concept(attribute, concepts.concept("222226"));
        assertEquals("* : 111115 = 222226", EclWriter.write(lone.asDiTree(), concepts));
        assertEquals("SET_AND(*, ATTRIBUTE_REFINEMENT(111115, 222226))",
                outline(EclReader.read("* : 111115 = 222226", concepts), concepts),
                "the text reads back with Any concept joined to the test");

        ConceptSetSpecificationBuilder either = new ConceptSetSpecificationBuilder();
        SetOperation or = either.or(either.root());
        for (String name : new String[] {"111115", "333337"}) {
            AttributeRefinement test = either.attribute(or);
            either.concept(test, concepts.concept(name));
            either.anyConcept(test);
        }
        assertEquals("* : 111115 = * OR 333337 = *", EclWriter.write(either.asDiTree(), concepts));

        ConceptSetSpecificationBuilder mixed = new ConceptSetSpecificationBuilder();
        SetOperation union = mixed.or(mixed.root());
        mixed.concept(mixed.hierarchy(union, ConceptSetSpecificationSemantic.DESCENDANT_OF), concepts.concept("404684003"));
        AttributeRefinement test = mixed.attribute(union);
        mixed.concept(test, concepts.concept("111115"));
        mixed.anyConcept(test);
        assertEquals("< 404684003 OR (* : 111115 = *)", EclWriter.write(mixed.asDiTree(), concepts));
    }

    @Test
    void aVertexOutOfTheTextsOrderIsWrittenInBrackets() {
        ConceptSetSpecificationBuilder twice = new ConceptSetSpecificationBuilder();
        twice.concept(twice.hierarchy(twice.hierarchy(twice.root(), ConceptSetSpecificationSemantic.CHILD_OF),
                ConceptSetSpecificationSemantic.DESCENDANT_OF), concepts.concept("404684003"));
        assertEquals("<! (< 404684003)", EclWriter.write(twice.asDiTree(), concepts));
        assertEquals("CHILD_OF(DESCENDANT_OF(404684003))", outline(EclReader.read("<! (< 404684003)", concepts), concepts));

        ConceptSetSpecificationBuilder filtered = new ConceptSetSpecificationBuilder();
        ValueFilter filter = filtered.filter(filtered.hierarchy(filtered.root(), ConceptSetSpecificationSemantic.DESCENDANT_OF),
                ConceptSetSpecificationSemantic.STATUS_FILTER);
        filtered.concept(filter, concepts.concept("404684003"));
        filtered.concept(filter, KernelConcept.ACTIVE_STATE);
        assertEquals("< (404684003 {{ C active = true }})", EclWriter.write(filtered.asDiTree(), concepts));
        assertEquals("DESCENDANT_OF(STATUS_FILTER(404684003, active))",
                outline(EclReader.read("< (404684003 {{ C active = true }})", concepts), concepts));
    }

    @Test
    void aTermIsWrittenBetweenPipesAndAnIdentifierIsQuotedWhenItsCodeNeedsIt() {
        concepts.term("404684003", "Clinical finding").term("363698007", " Finding site ").term("39057004", "a | b");
        DiTreeEntity tree = EclReader.read("< 404684003 : 363698007 = << 39057004", concepts);
        assertEquals("< 404684003 |Clinical finding| : 363698007 |Finding site| = << 39057004",
                EclWriter.write(tree, concepts), "a term with a pipe in it is not written");

        reads("<< \"LOCAL#blood pressure/systolic\"", "DESCENDANT_OR_SELF_OF(LOCAL#blood pressure/systolic)",
                "<< \"LOCAL#blood pressure/systolic\"");
        reads("<< \"LOINC#54486-6\" |a term|", "DESCENDANT_OR_SELF_OF(LOINC#54486-6)", "<< LOINC#54486-6");
    }

    // ── What the writer refuses ───────────────────────────────────────────────

    @Test
    void aTreeWithNoEclTextIsRefusedWithTheReason() {
        ConceptSetSpecificationBuilder unfinished = new ConceptSetSpecificationBuilder();
        unfinished.hierarchy(unfinished.root(), ConceptSetSpecificationSemantic.DESCENDANT_OF);
        EclRefusal incomplete = assertThrows(EclRefusal.class, () -> EclWriter.write(unfinished.asDiTree(), concepts));
        assertTrue(incomplete.getMessage().contains("still needs the operand of Descendant of"), incomplete.getMessage());

        ConceptSetSpecificationBuilder timeOfDay = new ConceptSetSpecificationBuilder();
        timeOfDay.anyConcept(timeOfDay.timeFilter(timeOfDay.root(), IkeConcept.GREATER_THAN_OR_EQUAL_TO,
                Instant.parse("2026-01-31T08:30:00Z")));
        EclRefusal time = assertThrows(EclRefusal.class, () -> EclWriter.write(timeOfDay.asDiTree(), concepts));
        assertTrue(time.getMessage().contains("time of day"), time.getMessage());

        ConceptSetSpecificationBuilder otherStatus = new ConceptSetSpecificationBuilder();
        ValueFilter filter = otherStatus.filter(otherStatus.root(), ConceptSetSpecificationSemantic.STATUS_FILTER);
        otherStatus.anyConcept(filter);
        otherStatus.concept(filter, concepts.concept("111115"));
        EclRefusal status = assertThrows(EclRefusal.class, () -> EclWriter.write(otherStatus.asDiTree(), concepts));
        assertTrue(status.getMessage().contains("other than active, inactive or any status"), status.getMessage());

        assertThrows(IllegalArgumentException.class, () -> EclWriter.write(unfinished.asDiTree(), null));
    }

    @Test
    void theReaderGivesABuilderToGoOnEditing() {
        ConceptSetSpecificationBuilder builder = EclReader.builder("< 404684003 : 111115 = 222226", concepts);
        SetOperation and = (SetOperation) builder.root().expression().orElseThrow();
        AttributeRefinement more = builder.attribute(and);
        builder.concept(more, concepts.concept("333337"));
        builder.concept(builder.hierarchy(more, ConceptSetSpecificationSemantic.DESCENDANT_OR_SELF_OF),
                concepts.concept("444448"));
        assertEquals("< 404684003 : 111115 = 222226, 333337 = << 444448", EclWriter.write(builder.asDiTree(), concepts));
    }
}
