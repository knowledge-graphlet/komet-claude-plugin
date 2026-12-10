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
package network.ike.komet.claude.conceptset.evaluation;

import dev.ikm.tinkar.common.service.PrimitiveData;
import dev.ikm.tinkar.coordinate.Calculators;
import dev.ikm.tinkar.coordinate.stamp.calculator.Latest;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.EntityService;
import dev.ikm.tinkar.entity.EntityVersion;
import dev.ikm.tinkar.entity.load.LoadEntitiesFromProtobufFile;
import network.ike.komet.claude.conceptset.evaluation.EvaluationTestSupport.Names;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.File;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

import static network.ike.komet.claude.conceptset.evaluation.EvaluationTestSupport.assertYields;
import static network.ike.komet.claude.conceptset.evaluation.EvaluationTestSupport.specification;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A concept set specification evaluated on the pizza knowledge base, as it was classified when it
 * was published (IKE-Network/ike-issues#1445).
 *
 * <p>The knowledge base is the teaching ontology of pizzas, toppings and bases. What the tests
 * read by hand from it:
 * <pre>
 * Pizza
 *   Cheesy Pizza           a pizza with a cheese topping
 *   Meaty Pizza            a pizza with a meat topping
 *   Spicy Pizza            a pizza with a spicy topping
 *   Thin and Crispy Pizza  a pizza with the thin and crispy base
 *   Named Pizza
 *     Cajun, Frutti di Mare
 *     Margherita           tomato and mozzarella
 *       American (below it American Hot), Capricciosa, Caprina, Fiorentina, Parmense,
 *       Polla Ad Astra, Prince Carlo, Rosa, Siciliana, Sloppy Guiseppe, Soho, Veneziana
 *       Mushroom           and below it Four Seasons, Giardiniera, La Reine
 * </pre>
 * The reasoner placed each named pizza under Cheesy, Meaty and Spicy Pizza by its toppings, so a
 * refinement on the toppings must yield what a hierarchy operator on those three yields. Each
 * attribute of a pizza is in a role group of its own.
 *
 * <p>The knowledge base is published where a build has to sign in, so the test is tagged
 * {@code external} and runs with {@code -Pexternal}, which copies it into {@code target/data}.
 */
@Tag("external")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ConceptSetSpecificationOnPizzaKbIT {

    private static final File STARTER_DATA = new File("target/data/ike-starter-set-reasoned-pb.zip");
    private static final File PIZZA_KB = new File("target/data/pizza-kb-reasoned-pb.zip");
    private static final String PIZZA_MODULE = "Pizza Knowledge Base Module";

    private static final String[] MEATY = {"American", "American Hot", "Capricciosa", "Four Seasons", "La Reine",
            "Parmense", "Polla Ad Astra", "Siciliana", "Sloppy Guiseppe"};
    private static final String[] WITH_OLIVES = {"Capricciosa", "Fiorentina", "Four Seasons", "Giardiniera", "La Reine",
            "Siciliana", "Soho", "Veneziana"};

    private ViewCalculator view;
    private Names names;

    @BeforeAll
    void load() {
        for (File data : new File[] {STARTER_DATA, PIZZA_KB}) {
            assertTrue(data.isFile(), data + " is missing; -Pexternal copies the pizza knowledge base into target/data");
        }
        PrimitiveData.selectControllerByName("Load Memory-Only 64-bit Store");
        PrimitiveData.start();
        new LoadEntitiesFromProtobufFile(STARTER_DATA).compute();
        new LoadEntitiesFromProtobufFile(PIZZA_KB).compute();
        view = Calculators.View.Default();

        Set<Long> modules = ConcurrentHashMap.newKeySet();
        EntityService.get().forEachConceptEntity(concept -> {
            Latest<EntityVersion> latest = view.latest(concept.nid());
            if (latest.isPresent()) {
                modules.add(latest.get().stamp().moduleNid());
            }
        });
        long pizzaModule = modules.stream().filter(module -> PIZZA_MODULE.equals(PrimitiveData.text(module)))
                .findFirst().orElseThrow(() -> new AssertionError("No concept is in the " + PIZZA_MODULE));
        names = Names.ofModule(view, pizzaModule).add(PIZZA_MODULE, pizzaModule);
    }

    @AfterAll
    void stop() {
        PrimitiveData.stop();
    }

    // ── The hierarchy ────────────────────────────────────────────────────────

    @Test
    void aHierarchyOperatorReadsTheClassifiedHierarchy() {
        yields("< `Meaty Pizza`", MEATY);
        yields("<! `Named Pizza`", "Cajun", "Frutti di Mare", "Margherita");
        yields(">! `American Hot`", "American", "Spicy Pizza");
        yields("> `American Hot` AND << `Pizza`",
                "American", "Spicy Pizza", "Margherita", "Meaty Pizza", "Cheesy Pizza", "Named Pizza", "Pizza");
        // The margheritas with no meat.
        yields("< `Margherita` MINUS < `Meaty Pizza`",
                "Caprina", "Fiorentina", "Giardiniera", "Mushroom", "Prince Carlo", "Rosa", "Soho", "Veneziana");
        yields("< `Meaty Pizza` AND < `Spicy Pizza`", "American Hot", "Polla Ad Astra", "Sloppy Guiseppe");
        yields("!!> (< `Pizza`)", "Cheesy Pizza", "Meaty Pizza", "Named Pizza", "Spicy Pizza", "Thin and Crispy Pizza");
        yields("!!< (< `Pizza`)",
                "American Hot", "Cajun", "Capricciosa", "Caprina", "Fiorentina", "Four Seasons", "Frutti di Mare",
                "Giardiniera", "La Reine", "Parmense", "Polla Ad Astra", "Prince Carlo", "Rosa", "Siciliana",
                "Sloppy Guiseppe", "Soho", "Thin and Crispy Pizza", "Veneziana");
        assertEquals(25, yielded("< `Pizza`").size(), "the kinds of pizza");
    }

    // ── Refinements ──────────────────────────────────────────────────────────

    @Test
    void aRefinementOnTheToppingsYieldsWhatTheReasonerInferredFromThem() {
        // A meaty pizza is a pizza with a meat topping: the refinement and the hierarchy agree.
        yields("<< `Pizza` : `Has Topping` = << `Meat Topping`", with("Meaty Pizza", MEATY));
        assertEquals(yielded("<< `Meaty Pizza`"), yielded("<< `Pizza` : `Has Topping` = << `Meat Topping`"));
        // A spicy pizza is a pizza with a spicy topping.
        yields("<< `Pizza` : `Has Topping` = << `Spicy Topping`",
                "Spicy Pizza", "American Hot", "Cajun", "Polla Ad Astra", "Sloppy Guiseppe");
        assertEquals(yielded("<< `Spicy Pizza`"), yielded("<< `Pizza` : `Has Topping` = << `Spicy Topping`"));
        // A cheesy pizza is a pizza with a cheese topping: every kind of pizza but these six.
        assertEquals(yielded("<< `Cheesy Pizza`"), yielded("<< `Pizza` : `Has Topping` = << `Cheese Topping`"));
        yields("<< `Pizza` MINUS (<< `Pizza` : `Has Topping` = << `Cheese Topping`)",
                "Pizza", "Named Pizza", "Meaty Pizza", "Spicy Pizza", "Thin and Crispy Pizza", "Frutti di Mare");
    }

    @Test
    void aRefinementTestsTheValueOfAnAttribute() {
        yields("< `Pizza` : `Has Topping` = `Mushroom Topping`", "Four Seasons", "Giardiniera", "La Reine", "Mushroom");
        yields("< `Pizza` : `Has Topping` = << `Fish Topping`",
                "Cajun", "Capricciosa", "Four Seasons", "Frutti di Mare", "Siciliana");
        yields("< `Pizza` : `Has Country of Origin` = `America`", "American", "American Hot");
        yields("* : `Has Country of Origin` = `Italy`", "Mozzarella Topping", "Veneziana");
        yields("< `Pizza` : `Has Base` = `Thin And Crispy Base`", "Thin and Crispy Pizza");
        yields("< `Pizza` : `Has Base` != `Pizza Base`", "Thin and Crispy Pizza");
        yields("< `Pizza Topping` : `Has Spiciness` = `Medium`",
                "Pepperoni Sausage Topping", "Garlic Topping", "Onion Topping", "Peperonata Topping",
                "Red Onion Topping", "Rocket Topping", "Sultana Topping");
        // Both, and either.
        yields("< `Pizza` : `Has Topping` = `Olive Topping`, `Has Topping` = `Garlic Topping`",
                "Fiorentina", "Siciliana", "Soho");
        yields("< `Pizza` : `Has Topping` = `Asparagus Topping` OR `Has Topping` = `Rocket Topping`", "Parmense", "Soho");
        // The value is a refinement of its own: the pizzas with a topping that is hot.
        yields("< `Pizza` : `Has Topping` = (< `Pizza Topping` : `Has Spiciness` = `Hot`)",
                "Spicy Pizza", "American Hot", "Cajun", "Polla Ad Astra", "Sloppy Guiseppe");
    }

    @Test
    void anAttributeGroupTestsTheAttributesOfOneGroupTogether() {
        yields("< `Pizza` : { `Has Topping` = `Olive Topping` }", WITH_OLIVES);
        // Olives and garlic are never in one group: each topping is in a group of its own.
        yields("< `Pizza` : { `Has Topping` = `Olive Topping`, `Has Topping` = `Garlic Topping` }");
        yields("< `Pizza` : { `Has Topping` = `Olive Topping` }, { `Has Topping` = `Garlic Topping` }",
                "Fiorentina", "Siciliana", "Soho");
        yields("< `Pizza` : { `Has Topping` = `Asparagus Topping` OR `Has Topping` = `Rocket Topping` }",
                "Parmense", "Soho");
    }

    @Test
    void aCountAsksHowManyAttributesMatch() {
        yields("< `Pizza` : [3..3] `Has Topping` = *", "American", "Caprina", "Frutti di Mare", "Mushroom", "Rosa");
        yields("< `Pizza` : [7..*] `Has Topping` = *",
                "Capricciosa", "Four Seasons", "Giardiniera", "Polla Ad Astra", "Siciliana", "Veneziana");
        yields("< `Pizza` : [0..0] `Has Topping` = *", "Named Pizza", "Thin and Crispy Pizza");
        yields("< `Pizza` : [2..*] `Has Topping` = << `Cheese Topping`",
                "Caprina", "Fiorentina", "Parmense", "Prince Carlo", "Rosa", "Soho");
        yields("< `Pizza` : [1..1] `Has Topping` = << `Cheese Topping`, [0..0] `Has Topping` = << `Vegetable Topping`",
                "Cheesy Pizza");
    }

    @Test
    void aProjectionYieldsTheValuesOfAnAttribute() {
        yields("`Margherita` . `Has Topping`", "Tomato Topping", "Mozzarella Topping");
        yields("`American Hot` . `Has Topping`",
                "Hot Green Pepper Topping", "Mozzarella Topping", "Jalapeno Pepper Topping", "Pepperoni Sausage Topping",
                "Tomato Topping");
        yields("(< `Mushroom`) . `Has Topping`",
                "Pepperoni Sausage Topping", "Tomato Topping", "Olive Topping", "Mozzarella Topping",
                "Mushroom Topping", "Anchovies Topping", "Caper Topping", "Peperonata Topping", "Petit Pois Topping",
                "Leek Topping", "Sliced Tomato Topping", "Ham Topping");
        // One projection after another: how spicy the toppings of an American are. The knowledge
        // base gives the mozzarella topping no spiciness.
        yields("`American` . `Has Topping` . `Has Spiciness`", "Mild", "Medium");
        // A reversed attribute: the countries some concept has as its origin.
        yields("< `Country` : R `Has Country of Origin` = *", "America", "Italy");
        yields("< `Pizza Topping` : R `Has Topping` = `Margherita`", "Tomato Topping", "Mozzarella Topping");
    }

    @Test
    void aModuleFilterKeepsTheConceptsOfTheKnowledgeBase() {
        assertEquals(97, names.size() - 1, "the concepts of the pizza knowledge base, without its module");
        assertEquals(97, yielded("* {{ C moduleId = `" + PIZZA_MODULE + "` }}").size());
        assertEquals(yielded("<< `Pizza`"), yielded("<< `Pizza` {{ C moduleId = `" + PIZZA_MODULE + "` }}"));
        yields("<< `Pizza` {{ C moduleId != `" + PIZZA_MODULE + "` }}");
    }

    private void yields(String template, String... expected) {
        assertYields(view, names, template, expected);
    }

    private Set<Long> yielded(String template) {
        Set<Long> yielded = new TreeSet<>();
        new ConceptSetSpecificationEvaluator(view).evaluate(specification(view, template, names)).conceptNids()
                .forEach(yielded::add);
        return yielded;
    }

    private static String[] with(String first, String[] rest) {
        String[] all = new String[rest.length + 1];
        all[0] = first;
        System.arraycopy(rest, 0, all, 1, rest.length);
        return all;
    }
}
