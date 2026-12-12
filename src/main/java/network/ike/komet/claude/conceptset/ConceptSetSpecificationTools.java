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

import dev.ikm.komet.actions.KometActionResult;
import dev.ikm.komet.actions.KometActions;
import dev.ikm.komet.framework.view.ViewProperties;
import dev.ikm.komet.terms.KometConcept;
import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.coordinate.edit.EditCoordinateRecord;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.ConceptEntity;
import dev.ikm.tinkar.entity.EntityHandle;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import dev.ikm.tinkar.entity.graph.DiTreeEntity;
import dev.ikm.tinkar.terms.EntityProxy;
import network.ike.foundation.ike.bindings.IkeConcept;
import network.ike.komet.claude.anthropic.AnthropicTool;
import network.ike.komet.claude.authoring.ProposedDefinition;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetSpecificationEvaluator;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetSpecificationResult;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationBuilder;
import network.ike.komet.claude.conceptset.model.ConceptSetSpecificationRefusal;
import network.ike.komet.claude.conceptset.text.EclReader;
import network.ike.komet.claude.conceptset.text.EclRefusal;
import network.ike.komet.claude.conceptset.text.EclWriter;
import network.ike.komet.claude.conceptset.text.ViewEclConcepts;
import network.ike.komet.document.ComponentText;
import network.ike.komet.document.StampNames;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The assistant's tools for concept set specifications (IKE-Network/ike-issues#1445):
 * {@code read_concept_set} reads the specification of a set, or evaluates ECL text without
 * writing it; {@code propose_concept_set_specification} writes a specification from ECL text,
 * uncommitted, for a set given by its name, which is made when no set has the name, or onto a
 * concept that is there already; and {@code propose_concept_set_name} gives a set a further name.
 *
 * <p>The assistant is a proposer, never a committer, and writes through the same Komet actions
 * a person does: {@link AddConceptSet} for a set that has no concept yet,
 * {@link AddConceptSetSpecification} for a concept with no specification,
 * {@link EditConceptSetSpecification} for one that has it, and {@link AddConceptSetName} for a
 * further name. What it writes is an uncommitted version
 * under the starter set's {@code Komet assistant} author, in the module and on the path the view
 * edits in, which waits in the Unpublished Changes tray of the journal for the person to publish
 * or discard. A specification is given and shown as an expression constraint of SNOMED CT's
 * Expression Constraint Language, with concepts named by their public identifiers.
 */
public final class ConceptSetSpecificationTools {

    /** A badge token an identifier may be given as: {@code k:sctid=…[label]}. */
    private static final Pattern TOKEN = Pattern.compile("^k:\\s*(sctid|uuid|id)\\s*=\\s*([^\\[\\]=\\s]+)\\s*(?:\\[[^\\]]*])?$");
    /** How many of the members are listed when the caller gives no limit. */
    private static final int LISTED = 25;
    /** The most concepts ever listed in one result. */
    private static final int MOST_LISTED = 200;

    private static final String ECL_FORM = "ECL 2.3 brief syntax. Name a concept by its SCTID where it has one, "
            + "otherwise as uuid#<UUID>, with the UUID a tool returned; its term may follow between bars, "
            + "uuid#3f2c… |Clinical finding|. The path filter is written {{ C pathId = … }}, which is ours and not "
            + "standard ECL. Description filters, member field filters and dialect filters are not read.";

    private final Supplier<ViewProperties> view;

    /**
     * @param view the assistant's view, under which a specification is read and evaluated and
     *             whose module and path a proposal is written in; may supply null before the card
     *             is bound
     */
    public ConceptSetSpecificationTools(Supplier<ViewProperties> view) {
        this.view = view;
    }

    /**
     * The tools to register with the Anthropic client.
     *
     * @return the three tools
     */
    public List<AnthropicTool> tools() {
        return List.of(readConceptSet(), proposeSpecification(), proposeName());
    }

    // ── read_concept_set ────────────────────────────────────────────────

    private AnthropicTool readConceptSet() {
        return tool("read_concept_set",
                "Read a concept set: its members, the concepts its specification matches under the view. Give "
                        + "ONE of 'name', 'concept' or 'ecl'. 'name' or 'concept' reads the stored specification of a "
                        + "set (its names, its ECL text, whether a version is waiting to be published and whose it "
                        + "is, and its members); 'ecl' shows which concepts a piece of ECL text matches without "
                        + "writing anything. The members are counted under the view, and the result names the "
                        + "view's path, position on path, modules and allowed states: under another view the same specification may have "
                        + "other members, so say which view a count is for. Use it before proposing or changing a "
                        + "specification, and to answer which concepts are in a set. Never state what a set "
                        + "contains from memory.",
                obj("type", "object",
                        "properties", obj(
                                "name", strProp("A name of the set, as the person gave it."),
                                "concept", strProp("The concept that names the set: SCTID, UUID or badge token."),
                                "ecl", strProp("ECL text to evaluate without writing it. " + ECL_FORM),
                                "limit", obj("type", "integer", "description", "How many of the members to "
                                        + "list, " + LISTED + " by default and at most " + MOST_LISTED + ". The count is "
                                        + "always of all of them."))),
                this::read);
    }

    private String read(Map<String, Object> input) {
        ViewCalculator calc = viewProperties().calculator();
        String name = string(input, "name");
        String conceptId = string(input, "concept");
        String ecl = string(input, "ecl");
        boolean byName = name != null && !name.isBlank();
        boolean byConcept = conceptId != null && !conceptId.isBlank();
        boolean byText = ecl != null && !ecl.isBlank();
        if ((byName ? 1 : 0) + (byConcept ? 1 : 0) + (byText ? 1 : 0) != 1) {
            throw new IllegalArgumentException("give one of 'name', 'concept' or 'ecl'");
        }
        int listed = Math.clamp(input.get("limit") instanceof Number number ? number.intValue() : LISTED, 0, MOST_LISTED);
        if (byText) {
            DiTreeEntity tree = readEcl(ecl, calc);
            return "Nothing is written. " + members(tree, calc, listed);
        }
        long concept;
        if (byName) {
            OptionalLong named = setNamed(name, calc);
            if (named.isEmpty()) {
                return "No concept set is named “" + name.strip() + "” under this view.";
            }
            concept = named.getAsLong();
        } else {
            concept = concept(conceptId);
        }
        Optional<SemanticEntityVersion> stored = ConceptSetSpecificationWrites.specificationOf(concept, calc);
        if (stored.isEmpty()) {
            return badge(calc, concept) + " has no concept set specification under this view.";
        }
        DiTreeEntity tree = ConceptSetSpecificationWrites.treeOf(stored.get());
        StringBuilder out = new StringBuilder("Concept set specification of ").append(badge(calc, concept)).append("\n");
        out.append("Names: ").append(String.join("; ", ConceptSetSpecificationWrites.names(EntityProxy.Concept.make(concept), calc)))
                .append("\n");
        out.append("Specification: ").append(ComponentText.identified(calc, stored.get().nid())).append("\n");
        out.append(state(stored.get(), calc)).append("\n");
        out.append(eclOrNeeds(tree, calc)).append("\n");
        out.append(members(tree, calc, listed));
        return out.toString();
    }

    // ── propose_concept_set_specification ───────────────────────────────

    private AnthropicTool proposeSpecification() {
        return tool("propose_concept_set_specification",
                "Write the specification of a concept set from ECL text, UNCOMMITTED, for the person to review in "
                        + "the Unpublished Changes tray of the journal and Publish or Discard there. Give the set by "
                        + "'name', the name the person gave it: when no set has that name a new one is made, a "
                        + "concept of that name that is a kind of Concept set, with the specification, in one "
                        + "change. Give 'concept' instead only to put a specification on a concept that is there "
                        + "already and is not yet a set. A set that has a specification gets a new version of it, "
                        + "which replaces the whole tree, so read it first with read_concept_set and give the whole "
                        + "new text. Nothing is committed by this tool: never say the set is made, specified or "
                        + "changed until they publish it. It is refused when someone else's edit of the "
                        + "specification is waiting. A 'name' that is the fully qualified name of a concept that is not a "
                        + "set is refused, since no second concept is made under it: to put the specification on that "
                        + "concept, pass it as 'concept'. The "
                        + "result says how many members the set has under the view. Use it only when "
                        + "the person asks you to make or change a concept set, and name in the text only concepts a "
                        + "tool returned.",
                obj("type", "object",
                        "properties", obj(
                                "name", strProp("The set's name, in the person's words. A set of that name is "
                                        + "changed; with none, a new set is made under that name."),
                                "concept", strProp("In place of 'name': an existing concept to put the specification "
                                        + "on, as SCTID, UUID or badge token. Any concept may be given one."),
                                "ecl", strProp("The whole specification. " + ECL_FORM)),
                        "required", List.of("ecl")),
                this::propose);
    }

    private String propose(Map<String, Object> input) {
        ViewCalculator calc = viewProperties().calculator();
        String name = string(input, "name");
        String conceptId = string(input, "concept");
        boolean byName = name != null && !name.isBlank();
        if (byName == (conceptId != null && !conceptId.isBlank())) {
            throw new IllegalArgumentException("give either 'name' or 'concept', one of them");
        }
        DiTreeEntity tree = readEcl(string(input, "ecl"), calc);
        EditCoordinateRecord edit = assistantCoordinate(calc);
        OptionalLong named = byName ? setNamed(name, calc) : OptionalLong.of(concept(conceptId));
        if (named.isEmpty()) {
            // no set has the name: the set is made, its concept and its specification in one change
            KometActionResult made = KometActions.expect(KometConcept.ADD_CONCEPT_SET)
                    .perform(AddConceptSet.input(name.strip(), tree), calc, edit);
            if (!made.completed()) {
                // the name of a concept that is no set: the assistant is given the concept to pass
                return "Not proposed: " + made.message() + AddConceptSet.named(name, calc)
                        .filter(nid -> !ConceptSetSpecificationWrites.isConceptSet(nid, calc))
                        .map(nid -> " That concept is " + badge(calc, nid) + "; with the person's word, pass it as"
                                + " 'concept' in place of 'name'.")
                        .orElse("");
            }
            String badge = AddConceptSet.named(name, calc).map(nid -> badge(calc, nid)).orElse("“" + name.strip() + "”");
            return "Proposed a new concept set, " + badge + ": " + made.message() + "\n"
                    + eclOrNeeds(tree, calc) + "\n"
                    + members(tree, calc, LISTED) + "\n"
                    + pendingUnder(calc, edit);
        }
        long concept = named.getAsLong();
        Optional<SemanticEntityVersion> stored = ConceptSetSpecificationWrites.specificationOf(concept, calc);
        KometActionResult result = stored.isPresent()
                ? KometActions.expect(KometConcept.EDIT_CONCEPT_SET_SPECIFICATION)
                        .perform(EditConceptSetSpecification.input(stored.get().nid(), tree), calc, edit)
                : KometActions.expect(KometConcept.ADD_CONCEPT_SET_SPECIFICATION)
                        .perform(AddConceptSetSpecification.input(concept, tree), calc, edit);
        if (!result.completed()) {
            return "Not proposed: " + result.message();
        }
        if (result.writtenVersion().isEmpty()) {
            return "Nothing to propose for " + badge(calc, concept) + ": " + result.message();
        }
        return "Proposed for " + badge(calc, concept) + ": " + result.message() + "\n"
                + eclOrNeeds(tree, calc) + "\n"
                + members(tree, calc, LISTED) + "\n"
                + pendingUnder(calc, edit);
    }

    private static String pendingUnder(ViewCalculator calc, EditCoordinateRecord edit) {
        return "It is pending under " + StampNames.name(calc, edit.getAuthorNidForChanges())
                + ", in the Unpublished Changes tray of the journal, for the person to Publish or Discard.";
    }

    // ── propose_concept_set_name ────────────────────────────────────────

    private AnthropicTool proposeName() {
        return tool("propose_concept_set_name",
                "Give a concept set a further name, UNCOMMITTED, for the person to Publish or Discard in the "
                        + "Unpublished Changes tray. The names of a set are the descriptions of the concept that "
                        + "names it, so this writes one more regular name and leaves the names it has. Give the set "
                        + "by 'set', a name it has now or its concept's identifier, and the further name in 'name'. "
                        + "A name added to a set that is not yet published is published with the set. It is refused "
                        + "when the set already has the name. Use it only when the person asks you to name a set.",
                obj("type", "object",
                        "properties", obj(
                                "set", strProp("The set: a name it has now, or its concept as SCTID, UUID or badge token."),
                                "name", strProp("The further name, in the person's words.")),
                        "required", List.of("set", "name")),
                this::proposeFurtherName);
    }

    private String proposeFurtherName(Map<String, Object> input) {
        ViewCalculator calc = viewProperties().calculator();
        String set = string(input, "set");
        String name = string(input, "name");
        if (set == null || set.isBlank()) {
            throw new IllegalArgumentException("the set is missing");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("the name is missing");
        }
        OptionalLong named = setNamed(set, calc);
        long concept;
        if (named.isPresent()) {
            concept = named.getAsLong();
        } else {
            try {
                concept = concept(set);
            } catch (RuntimeException notAnIdentifier) {
                throw new IllegalArgumentException("no concept set is named “" + set.strip()
                        + "” under this view, and it is not the identifier of a concept");
            }
        }
        EditCoordinateRecord edit = assistantCoordinate(calc);
        KometActionResult result = KometActions.expect(KometConcept.ADD_CONCEPT_SET_NAME)
                .perform(AddConceptSetName.input(concept, name), calc, edit);
        if (!result.completed()) {
            return "Not proposed: " + result.message();
        }
        return "Proposed for " + badge(calc, concept) + ": " + result.message() + "\n" + pendingUnder(calc, edit);
    }

    /**
     * The one set a name is the name of.
     *
     * @return the nid of its concept; empty when no set has the name
     * @throws IllegalArgumentException when more than one set has it, since the person must say which
     */
    private static OptionalLong setNamed(String name, ViewCalculator calc) {
        List<Long> found = ConceptSetSpecificationWrites.setsNamed(name, calc);
        if (found.size() > 1) {
            throw new IllegalArgumentException("more than one concept set is named “" + name.strip() + "”: "
                    + found.stream().map(nid -> badge(calc, nid)).toList() + ". Give the one meant by 'concept'");
        }
        return found.isEmpty() ? OptionalLong.empty() : OptionalLong.of(found.getFirst());
    }

    /** The assistant's edit coordinate: its own author, the module and the path the view edits in. */
    static EditCoordinateRecord assistantCoordinate(ViewCalculator calc) {
        return EditCoordinateRecord.make(IkeConcept.KOMET_ASSISTANT.nid(),
                calc.viewCoordinateRecord().getDefaultModuleNid(),
                calc.viewCoordinateRecord().getDefaultPathNid());
    }

    // ── what the results say ────────────────────────────────────────────

    private static DiTreeEntity readEcl(String ecl, ViewCalculator calc) {
        if (ecl == null || ecl.isBlank()) {
            throw new IllegalArgumentException("the ECL text is missing");
        }
        try {
            return EclReader.read(ecl, new ViewEclConcepts(calc));
        } catch (EclRefusal refusal) {
            throw new IllegalArgumentException("the ECL text is not read: " + refusal.getMessage());
        }
    }

    /** The specification as ECL text, or what it still needs when it has none yet. */
    private static String eclOrNeeds(DiTreeEntity tree, ViewCalculator calc) {
        List<String> missing = new ConceptSetSpecificationBuilder(tree).completeness();
        if (!missing.isEmpty()) {
            return "It is not complete and has no ECL text yet. It still needs: " + String.join("; ", missing) + ".";
        }
        try {
            return "ECL: " + EclWriter.write(tree, new ViewEclConcepts(calc));
        } catch (EclRefusal refusal) {
            return "It has no ECL text: " + refusal.getMessage();
        }
    }

    /** Whether the version read is published, or waiting, and whose it is. */
    private static String state(SemanticEntityVersion version, ViewCalculator calc) {
        String author = StampNames.name(calc, version.stamp().authorNid());
        return version.uncommitted()
                ? "State: a version written by " + author + " is waiting to be published; this is that version."
                : "State: published, last written by " + author + ".";
    }

    /**
     * How many members the set has, the STAMP of the view they were counted under, and the first of
     * them by name.
     */
    private static String members(DiTreeEntity tree, ViewCalculator calc, int listed) {
        if (!new ConceptSetSpecificationBuilder(tree).completeness().isEmpty()) {
            return "It has no members until it is complete.";
        }
        ConceptSetSpecificationResult result;
        try {
            result = new ConceptSetSpecificationEvaluator(calc).evaluate(tree);
        } catch (ConceptSetSpecificationRefusal refusal) {
            return "Not evaluated: " + refusal.getMessage();
        }
        int size = result.size();
        StringBuilder out = new StringBuilder(result.memberCount()).append(" under this view (")
                .append(result.viewStamp()).append(')');
        if (size == 0 || listed == 0) {
            return out.append('.').toString();
        }
        List<Long> nids = new ArrayList<>(size);
        result.conceptNids().forEach(nids::add);
        Map<Long, String> names = new LinkedHashMap<>();
        nids.forEach(nid -> names.put(nid, ComponentText.name(calc, nid)));
        nids.sort(Comparator.comparing((Long nid) -> names.get(nid), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Comparator.naturalOrder()));
        out.append(size > listed ? ", the first " + listed + " by name:" : ":");
        nids.stream().limit(listed).forEach(nid -> out.append("\n- ").append(badge(calc, nid)));
        return out.toString();
    }

    // ── plumbing ────────────────────────────────────────────────────────

    private ViewProperties viewProperties() {
        ViewProperties properties = view.get();
        if (properties == null) {
            throw new IllegalStateException("the assistant is not attached to a view yet");
        }
        return properties;
    }

    /** The nid of the existing concept an identifier names: an SCTID, a UUID, or a badge token. */
    private static long concept(String id) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("the concept is missing");
        }
        String value = id.strip();
        String kind = value.contains("-") ? "uuid" : "sctid";
        Matcher token = TOKEN.matcher(value);
        if (token.matches()) {
            kind = token.group(1);
            value = token.group(2);
        }
        PublicId pid = ProposedDefinition.resolve(kind, value);
        if (pid == null) {
            throw new IllegalArgumentException("the concept " + id + " is not in this knowledge base");
        }
        long nid = EntityProxy.Concept.make(pid).nid();
        if (!(EntityHandle.get(nid).orNull() instanceof ConceptEntity<?>)) {
            throw new IllegalArgumentException(id + " is not a concept");
        }
        return nid;
    }

    private static String badge(ViewCalculator calc, long nid) {
        return ComponentText.badge(calc, nid).orElseGet(() -> ComponentText.identified(calc, nid));
    }

    private static String string(Map<String, Object> map, String key) {
        Object value = map.get(key);
        return value == null ? null : value.toString();
    }

    private static Map<String, Object> obj(Object... keyValues) {
        LinkedHashMap<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            map.put((String) keyValues[i], keyValues[i + 1]);
        }
        return map;
    }

    private static Map<String, Object> strProp(String description) {
        return obj("type", "string", "description", description);
    }

    /** A tool whose refusals come back to the model as errors. */
    private static AnthropicTool tool(String name, String description, Map<String, Object> schema,
                                      Function<Map<String, Object>, String> body) {
        return new AnthropicTool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return description;
            }

            @Override
            public Map<String, Object> inputSchema() {
                return schema;
            }

            @Override
            public String execute(Map<String, Object> input) {
                try {
                    return body.apply(input);
                } catch (RuntimeException e) {
                    return "Error: " + (e.getMessage() == null ? e.toString() : e.getMessage());
                }
            }
        };
    }
}
