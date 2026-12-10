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
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationBuilder;
import network.ike.komet.claude.conceptset.text.EclReader;
import network.ike.komet.claude.conceptset.text.EclRefusal;
import network.ike.komet.claude.conceptset.text.EclWriter;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static network.ike.komet.claude.conceptset.EclTestSupport.outline;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The ECL reader and writer against every example constraint of SNOMED's repository
 * (IKE-Network/ike-issues#1445): 121 files, the brief syntax of ECL 2.3. An example is read, or
 * it is refused by the name of the part that is left out; none is read as something else.
 *
 * <p>An example that is read gives a well formed and complete tree, is written as text that reads
 * as the same tree, and that text is written the same way again.
 */
class EclExamplesTest {

    private static final int EXAMPLES = 121;
    private static final int LEFT_OUT = 43;

    @BeforeAll
    static void startStore() {
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
    }

    @AfterAll
    static void stopStore() {
        PrimitiveData.stop();
    }

    /** The part an example uses that is left out, as its refusal begins; null for an example that is read. */
    private static String partLeftOut(String example) {
        if (example.startsWith("8.")) {
            return "A description filter";
        }
        if (example.startsWith("9.1.") || example.equals("9.2.2_ModuleFilter")) {
            return "A definition status filter";
        }
        if (example.startsWith("10.1.")) {
            return example.equals("10.1.4_MemberFilter") ? "A selection of reference set fields" : "A member filter";
        }
        return switch (example) {
            case "3.3_AttributeGroupCardinality", "3.4_AttributeGroupCardinality", "3.8_AttributeGroupCardinality",
                 "3.9_AttributeGroupCardinality", "3.12_AttributeGroupCardinality", "3.13_AttributeGroupCardinality" ->
                    "A cardinality on an attribute group";
            case "3.14_ReverseCardinalities" -> "A cardinality on a reversed attribute";
            case "9.3.2_EffectiveTimeFilter" -> "An effective time compared by not equal to";
            case "9.3.5_EffectiveTimeFilter", "9.3.6_EffectiveTimeFilter" -> "A set of effective times";
            case "9.3.7_EffectiveTimeFilter" -> "An effective time filter for what has no effective time";
            case "11.1.1_HistorySupplement" -> "A history supplement with reference sets of its own";
            default -> null;
        };
    }

    @Test
    void everyExampleIsReadOrRefusedByTheNameOfWhatIsLeftOut() {
        Map<String, String> examples = EclTestSupport.examples();
        assertEquals(EXAMPLES, examples.size(), "every file of the repository's examples folder");

        List<String> faults = new ArrayList<>();
        int read = 0;
        int refused = 0;
        for (Map.Entry<String, String> example : examples.entrySet()) {
            String name = example.getKey();
            String text = example.getValue();
            String part = partLeftOut(name);
            EclTestSupport.Minted concepts = new EclTestSupport.Minted();
            try {
                if (part != null) {
                    refused++;
                    try {
                        EclReader.read(text, concepts);
                        faults.add(name + ": read, though it uses " + part);
                    } catch (EclRefusal refusal) {
                        if (!refusal.leftOut() || !refusal.reason().startsWith(part)) {
                            faults.add(name + ": expected \"" + part + "\" as a part left out, and was refused with \""
                                    + refusal.getMessage() + "\"");
                        } else if (refusal.line() < 1 || refusal.column() < 1
                                || !refusal.getMessage().endsWith("(line " + refusal.line() + ", column "
                                + refusal.column() + ")")) {
                            faults.add(name + ": a refusal with no place: " + refusal.getMessage());
                        }
                    }
                    continue;
                }
                read++;
                DiTreeEntity tree = EclReader.read(text, concepts);
                List<String> broken = ConceptSetSpecificationBuilder.wellFormedness(tree);
                List<String> needed = new ConceptSetSpecificationBuilder(tree).completeness();
                if (!broken.isEmpty() || !needed.isEmpty()) {
                    faults.add(name + ": not well formed " + broken + ", or not complete " + needed);
                    continue;
                }
                String written = EclWriter.write(tree, concepts);
                DiTreeEntity again = EclReader.read(written, concepts);
                String first = outline(tree, concepts);
                String second = outline(again, concepts);
                if (!first.equals(second)) {
                    faults.add(name + ": written as [" + written + "], which reads as " + second + " and not as "
                            + first);
                    continue;
                }
                String rewritten = EclWriter.write(again, concepts);
                if (!rewritten.equals(written)) {
                    faults.add(name + ": written as [" + written + "] and then as [" + rewritten + "]");
                }
            } catch (RuntimeException fault) {
                faults.add(name + ": " + fault);
            }
        }
        assertTrue(faults.isEmpty(), () -> faults.size() + " examples went wrong:\n" + String.join("\n", faults));
        assertEquals(LEFT_OUT, refused, "the examples that use a part left out");
        assertEquals(EXAMPLES - LEFT_OUT, read, "the examples that are read");
    }

    /** What an example reads as, and how the tree is written without terms. */
    private record Reading(String outline, String written) {
    }

    private static Map<String, Reading> readings() {
        String valveStenosis = "ATTRIBUTE_REFINEMENT(363698007, DESCENDANT_OR_SELF_OF(39057004)), "
                + "ATTRIBUTE_REFINEMENT(116676008, DESCENDANT_OR_SELF_OF(415582006))";
        String ventricleHypertrophy = "ATTRIBUTE_REFINEMENT(363698007, DESCENDANT_OR_SELF_OF(53085002)), "
                + "ATTRIBUTE_REFINEMENT(116676008, DESCENDANT_OR_SELF_OF(56246009))";
        String lungAssociatedSite = "ATTRIBUTE_VALUE_PROJECTION(ATTRIBUTE_VALUE_PROJECTION("
                + "DESCENDANT_OF(19829001), DESCENDANT_OF(47429007)), 363698007)";

        Map<String, Reading> readings = new LinkedHashMap<>();
        readings.put("1.1_Self", new Reading("404684003", "404684003"));
        readings.put("1.2_DescendantOf", new Reading("DESCENDANT_OF(404684003)", "< 404684003"));
        readings.put("1.5_AncestorOrSelfOf", new Reading("ANCESTOR_OR_SELF_OF(40541001)", ">> 40541001"));
        readings.put("1.6_MemberOf", new Reading("MEMBER_OF(700043003)", "^ 700043003"));
        readings.put("1.7_Any", new Reading("*", "*"));
        readings.put("1.8_ChildOf", new Reading("CHILD_OF(404684003)", "<! 404684003"));
        readings.put("1.9_ParentOf", new Reading("PARENT_OF(40541001)", ">! 40541001"));
        readings.put("1.10_AlternateIdentifier",
                new Reading("DESCENDANT_OR_SELF_OF(LOINC#54486-6)", "<< LOINC#54486-6"));

        // A colon joins a focus to its refinement: one Set AND of the focus and each attribute.
        readings.put("2.3_Attribute", new Reading(
                "SET_AND(DESCENDANT_OF(404684003), " + valveStenosis + ")",
                "< 404684003 : 363698007 = << 39057004, 116676008 = << 415582006"));
        readings.put("2.4_Attribute", new Reading(
                "SET_AND(*, ATTRIBUTE_REFINEMENT(246075003, 387517004))",
                "* : 246075003 = 387517004"));
        readings.put("2.5_AttributeGroup", new Reading(
                "SET_AND(DESCENDANT_OF(404684003), ATTRIBUTE_GROUP(SET_AND(" + valveStenosis + ")), "
                        + "ATTRIBUTE_GROUP(SET_AND(" + ventricleHypertrophy + ")))",
                "< 404684003 : { 363698007 = << 39057004, 116676008 = << 415582006 }, "
                        + "{ 363698007 = << 53085002, 116676008 = << 56246009 }"));
        readings.put("2.7_AttributeConstraintOperator_2", new Reading(
                "SET_AND(DESCENDANT_OR_SELF_OF(404684003), "
                        + "ATTRIBUTE_REFINEMENT(ANCESTOR_OR_SELF_OF(246075003), DESCENDANT_OR_SELF_OF(267038008)))",
                "<< 404684003 : >> 246075003 = << 267038008"));
        readings.put("2.8_ConcreteValues", new Reading(
                "SET_AND(DESCENDANT_OF(27658006), ATTRIBUTE_REFINEMENT(411116001, DESCENDANT_OR_SELF_OF(385049006)), "
                        + "ATTRIBUTE_GROUP(ATTRIBUTE_REFINEMENT(111115, SET_AND(111115, "
                        + "ATTRIBUTE_REFINEMENT[>= #500](111115), ATTRIBUTE_REFINEMENT(111115, 258684004)))))",
                "< 27658006 : 411116001 = << 385049006, "
                        + "{ 111115 = (111115 : 111115 >= #500, 111115 = 258684004) }"));
        readings.put("2.10_ConcreteValues", new Reading(
                "SET_AND(DESCENDANT_OF(373873005), ATTRIBUTE_REFINEMENT[= \"PANADOL\"](111115))",
                "< 373873005 : 111115 = \"PANADOL\""));
        readings.put("2.11_ConcreteValues", new Reading(
                "SET_AND(DESCENDANT_OF(373873005), ATTRIBUTE_REFINEMENT[= true](859999999102))",
                "< 373873005 : 859999999102 = true"));
        readings.put("2.12_AnyAttributeNameValue", new Reading(
                "SET_AND(DESCENDANT_OF(404684003), ATTRIBUTE_REFINEMENT(*, 79654002))",
                "< 404684003 : * = 79654002"));

        // A reversed attribute and a dot are both the values of an attribute on a set.
        readings.put("2.14_ReverseAttributes", new Reading(
                "SET_AND(DESCENDANT_OF(105590001), ATTRIBUTE_VALUE_PROJECTION(111115, 127489000))",
                "< 105590001 AND (111115 . 127489000)"));
        readings.put("2.15_DottedAttributes", new Reading(
                "SET_AND(DESCENDANT_OF(91723000), ATTRIBUTE_VALUE_PROJECTION(DESCENDANT_OF(125605004), 363698007))",
                "< 91723000 AND (< 125605004 . 363698007)"));
        readings.put("2.19_DottedAttributes", new Reading(lungAssociatedSite, "< 19829001 . < 47429007 . 363698007"));
        readings.put("2.20_DottedAttributes", new Reading(lungAssociatedSite, "< 19829001 . < 47429007 . 363698007"));

        // A cardinality is a count over the attribute it stands before.
        readings.put("3.1_AttributeCardinality", new Reading(
                "SET_AND(DESCENDANT_OF(373873005), "
                        + "ATTRIBUTE_COUNT[0..1](ATTRIBUTE_REFINEMENT(127489000, DESCENDANT_OF(105590001))))",
                "< 373873005 : [0..1] 127489000 = < 105590001"));
        readings.put("3.7_AttributeCardinality", new Reading(
                "SET_AND(DESCENDANT_OF(404684003), ATTRIBUTE_GROUP("
                        + "ATTRIBUTE_COUNT[2..*](ATTRIBUTE_REFINEMENT(363698007, DESCENDANT_OF(91723000)))))",
                "< 404684003 : { [2..*] 363698007 = < 91723000 }"));

        readings.put("4.2_CompoundExpressionConstraints", new Reading(
                "SET_OR(DESCENDANT_OF(19829001), DESCENDANT_OF(301867009))",
                "< 19829001 OR < 301867009"));
        readings.put("4.4_CompoundExpressionConstraints", new Reading(
                "SET_AND(SET_AND(DESCENDANT_OF(19829001), DESCENDANT_OF(301867009)), MEMBER_OF(700043003))",
                "(< 19829001 AND < 301867009) AND ^ 700043003"));
        readings.put("4.6_AttributeConjunctionDisjunction", new Reading(
                "SET_AND(DESCENDANT_OF(404684003), " + valveStenosis + ")",
                "< 404684003 : 363698007 = << 39057004, 116676008 = << 415582006"));
        readings.put("4.7_AttributeConjunctionDisjunction", new Reading(
                "SET_AND(DESCENDANT_OF(404684003), SET_OR("
                        + "ATTRIBUTE_REFINEMENT(116676008, DESCENDANT_OR_SELF_OF(55641003)), "
                        + "ATTRIBUTE_REFINEMENT(42752001, DESCENDANT_OR_SELF_OF(22298006))))",
                "< 404684003 : 116676008 = << 55641003 OR 42752001 = << 22298006"));
        readings.put("4.8_AttributeConjunctionDisjunction", new Reading(
                "SET_AND(DESCENDANT_OF(404684003), SET_AND(" + valveStenosis + "), "
                        + "ATTRIBUTE_REFINEMENT(42752001, DESCENDANT_OR_SELF_OF(445238008)))",
                "< 404684003 : (363698007 = << 39057004, 116676008 = << 415582006), 42752001 = << 445238008"));
        readings.put("4.9_AttributeConjunctionDisjunction", new Reading(
                "SET_AND(DESCENDANT_OF(404684003), SET_OR(SET_AND(" + valveStenosis + "), "
                        + "ATTRIBUTE_REFINEMENT(42752001, DESCENDANT_OR_SELF_OF(445238008))))",
                "< 404684003 : (363698007 = << 39057004, 116676008 = << 415582006) OR 42752001 = << 445238008"));
        readings.put("4.10_AttributeGroupConjunctionDisjunction", new Reading(
                "SET_AND(DESCENDANT_OF(404684003), SET_OR(ATTRIBUTE_GROUP(SET_AND(" + valveStenosis + ")), "
                        + "ATTRIBUTE_GROUP(SET_AND(" + ventricleHypertrophy + "))))",
                "< 404684003 : { 363698007 = << 39057004, 116676008 = << 415582006 } OR "
                        + "{ 363698007 = << 53085002, 116676008 = << 56246009 }"));
        readings.put("4.12_AttributeValueConjunctionDisjunction", new Reading(
                "SET_AND(DESCENDANT_OF(404684003), ATTRIBUTE_REFINEMENT(116676008, "
                        + "SET_AND(DESCENDANT_OR_SELF_OF(56208002), DESCENDANT_OR_SELF_OF(50960005))))",
                "< 404684003 : 116676008 = (<< 56208002 AND << 50960005)"));

        // Not equal to before a concept set is every other concept.
        readings.put("5.1_ExclusionSimpleExpressions", new Reading(
                "SET_DIFFERENCE(DESCENDANT_OR_SELF_OF(19829001), DESCENDANT_OR_SELF_OF(301867009))",
                "<< 19829001 MINUS << 301867009"));
        readings.put("5.4_NotEqualToAttributeValue", new Reading(
                "SET_AND(DESCENDANT_OF(404684003), ATTRIBUTE_REFINEMENT(116676008, "
                        + "SET_DIFFERENCE(*, DESCENDANT_OR_SELF_OF(26036001))))",
                "< 404684003 : 116676008 = (* MINUS << 26036001)"));
        readings.put("5.6_NotEqualToAttributeValue", new Reading(
                "SET_AND(DESCENDANT_OF(404684003), ATTRIBUTE_COUNT[0..0](ATTRIBUTE_REFINEMENT(116676008, "
                        + "SET_DIFFERENCE(*, DESCENDANT_OR_SELF_OF(26036001)))))",
                "< 404684003 : [0..0] 116676008 = (* MINUS << 26036001)"));

        readings.put("6.1_Comment", new Reading(
                "SET_AND(DESCENDANT_OF(19829001), ATTRIBUTE_REFINEMENT(116676008, DESCENDANT_OR_SELF_OF(79654002)))",
                "< 19829001 : 116676008 = << 79654002"));

        readings.put("7.1_NestedConstraintOperators", new Reading(
                "DESCENDANT_OR_SELF_OF(MEMBER_OF(700043003))", "<< ^ 700043003"));
        readings.put("7.2_NestedMemberOfFunction", new Reading(
                "MEMBER_OF(DESCENDANT_OF(450973005))", "^ (< 450973005)"));
        readings.put("7.5_NestedDottedAttributes", new Reading(
                "ATTRIBUTE_VALUE_PROJECTION(SET_AND(DESCENDANT_OR_SELF_OF(17636008), "
                        + "ATTRIBUTE_REFINEMENT(424226004, DESCENDANT_OR_SELF_OF(19923001))), 363701004)",
                "(<< 17636008 : 424226004 = << 19923001) . 363701004"));
        readings.put("7.6_NestedRefinement", new Reading(
                "SET_AND(SET_OR(DESCENDANT_OR_SELF_OF(404684003), DESCENDANT_OR_SELF_OF(272379006)), "
                        + "ATTRIBUTE_REFINEMENT(255234002, DESCENDANT_OR_SELF_OF(71388002)))",
                "(<< 404684003 OR << 272379006) : 255234002 = << 71388002"));
        readings.put("7.7_NestedAttributeName", new Reading(
                "SET_AND(DESCENDANT_OR_SELF_OF(125605004), ATTRIBUTE_COUNT[0..0](ATTRIBUTE_REFINEMENT("
                        + "SET_DIFFERENCE(SET_DIFFERENCE(DESCENDANT_OR_SELF_OF(410662002), 363698007), 116676008), *)))",
                "<< 125605004 : [0..0] ((<< 410662002 MINUS 363698007) MINUS 116676008) = *"));

        // A filter and a history supplement wrap the sub-expression they follow.
        readings.put("9.2.1_ModuleFilter", new Reading(
                "MODULE_FILTER(DESCENDANT_OF(195967001), 731000124108)",
                "< 195967001 {{ C moduleId = 731000124108 }}"));
        readings.put("9.3.1_EffectiveTimeFilter", new Reading(
                "TIME_FILTER[= 2021-01-31T00:00:00Z](DESCENDANT_OF(125605004))",
                "< 125605004 {{ C effectiveTime = \"20210131\" }}"));
        readings.put("9.3.3_EffectiveTimeFilter", new Reading(
                "TIME_FILTER[>= 2019-07-31T00:00:00Z](DESCENDANT_OF(125605004))",
                "< 125605004 {{ C effectiveTime >= \"20190731\" }}"));
        readings.put("9.4.1_ActiveFilter", new Reading(
                "STATUS_FILTER(MEMBER_OF(816080008), active)", "^ 816080008 {{ C active = true }}"));
        readings.put("9.4.3_ActiveFilter", new Reading(
                "STATUS_FILTER(MEMBER_OF(816080008), inactive)", "^ 816080008 {{ C active = false }}"));
        readings.put("11.1.2_HistorySupplement", new Reading(
                "HISTORY_EXTENSION[MIN](DESCENDANT_OR_SELF_OF(195967001))", "<< 195967001 {{ + HISTORY-MIN }}"));
        readings.put("11.1.4_HistorySupplement", new Reading(
                "HISTORY_EXTENSION[MAX](DESCENDANT_OR_SELF_OF(195967001))", "<< 195967001 {{ + HISTORY-MAX }}"));

        readings.put("12.1_Top", new Reading(
                "TOP_OF(ATTRIBUTE_VALUE_PROJECTION(DESCENDANT_OF(386617003), 363698007))",
                "!!> (< 386617003 . 363698007)"));
        readings.put("12.2_Bottom", new Reading(
                "BOTTOM_OF(SET_AND(ANCESTOR_OR_SELF_OF(427089005), MEMBER_OF(816080008)))",
                "!!< (>> 427089005 AND ^ 816080008)"));
        return readings;
    }

    @Test
    void anExampleReadsAsTheTreeThePlanGivesAndIsWrittenInOneWay() {
        Map<String, String> examples = EclTestSupport.examples();
        List<String> faults = new ArrayList<>();
        for (Map.Entry<String, Reading> expected : readings().entrySet()) {
            String name = expected.getKey();
            String text = examples.get(name);
            assertNotNull(text, "no example named " + name);
            EclTestSupport.Minted concepts = new EclTestSupport.Minted();
            try {
                DiTreeEntity tree = EclReader.read(text, concepts);
                String outline = outline(tree, concepts);
                if (!expected.getValue().outline().equals(outline)) {
                    faults.add(name + " reads as\n    " + outline + "\n  and not as\n    " + expected.getValue().outline());
                }
                String written = EclWriter.write(tree, concepts);
                if (!expected.getValue().written().equals(written)) {
                    faults.add(name + " is written as\n    " + written + "\n  and not as\n    "
                            + expected.getValue().written());
                }
            } catch (RuntimeException fault) {
                faults.add(name + ": " + fault);
            }
        }
        assertTrue(faults.isEmpty(), () -> faults.size() + " examples went wrong:\n" + String.join("\n", faults));
    }
}
