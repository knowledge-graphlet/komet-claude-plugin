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
import dev.ikm.tinkar.common.id.PublicIds;
import network.ike.komet.claude.block.BlockLines;
import network.ike.komet.claude.block.Tokens;
import network.ike.komet.claude.decision.DecisionTreeText;
import network.ike.komet.claude.decision.ViewIdentities;
import network.ike.komet.document.StructuredBlockKind.Named;
import network.ike.komet.document.StructuredBlockKind.Naming;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the blocks of the decision profile name, for a document's list of its concepts
 * ({@link network.ike.komet.document.StructuredBlockKind#named}). A block names a concept and a statement
 * with the same token, {@code k:Key[label] @id=identifier}, and the line the token is on says which it
 * is. A statement is something stated with a value: a finding, which is the sentence of an anf block of
 * the document; a parameter of a tree, which is a chance or a cost with its range. A candidate is words
 * an anf block uses where it needs a concept and has none yet. Everything else a block names here is a
 * concept: a node of a tree, a material, a hazard, a unit.
 */
final class BlockNames {

    /** A token wherever it stands on a line. */
    private static final Pattern TOKEN = Pattern.compile("k:[^\\s\\[]*\\[([^\\]]*)\\]\\s+@id=(\\S+)");
    /** A value's interval at the head of a line's rest. */
    private static final Pattern INTERVAL = Pattern.compile("^\\s*([\\[(][^\\])]*[\\])])");
    /** An identifier of a component as a token writes one: UUIDs joined by commas, or the digits of a SNOMED CT identifier. */
    private static final Pattern IDENTIFIER = Pattern.compile(
            "\\d{6,18}|[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}(?:,[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12})*");
    /** A candidate as an anf block writes one, with its disposition when it gives one. */
    private static final Pattern CANDIDATE = Pattern.compile("candidate\\[([^\\]]*)\\](?:\\s+disp=([A-Za-z_]+))?");
    /** The field a line of an anf block states. */
    private static final Pattern FIELD = Pattern.compile("^\\s*([A-Za-z_]+)::");
    /** How a token names an anf block of the document in place of a concept. */
    private static final String STATEMENT_REFERENCE = "anf:";

    private static final Set<String> DEVICE_WORDS = Set.of("device", "material", "target", "family", "hazard");
    private static final Set<String> FINDING_WORDS = Set.of("material", "target", "hazard");
    private static final Set<String> VALUE_TREE_WORDS = Set.of("goal", "gate", "domain", "criterion");

    private BlockNames() {
    }

    /** Every token of a block names a concept: a complex concept's parts, an anf block's grounded values. */
    static List<Named> concepts(String body) {
        List<Named> named = new ArrayList<>();
        Matcher token = TOKEN.matcher(body);
        while (token.find()) {
            named.add(concept(token.group(2), token.group(1)));
        }
        return named;
    }

    /**
     * An anf block: the values it has grounded are concepts, by their identifiers; a candidate is words
     * standing where a concept is needed, with the field it stands in and what has been decided about it.
     */
    static List<Named> anf(String body) {
        List<Named> named = new ArrayList<>();
        for (String line : body.split("\\R")) {
            Matcher token = TOKEN.matcher(line);
            while (token.find()) {
                named.add(concept(token.group(2), token.group(1)));
            }
            Matcher candidate = CANDIDATE.matcher(line);
            while (candidate.find()) {
                String words = candidate.group(1).strip();
                if (words.isEmpty()) {
                    continue;
                }
                Matcher field = FIELD.matcher(line);
                String stands = field.find() ? fieldWords(field.group(1)) : "";
                String decided = (candidate.group(2) == null ? "PENDING" : candidate.group(2)).toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
                named.add(new Named(Naming.CANDIDATE, "", words, Optional.empty(), stands.isEmpty() ? decided : stands + ", " + decided));
            }
        }
        return named;
    }

    /** A field of a statement in words: a result's candidate is what the result measures. */
    private static String fieldWords(String field) {
        String words = field.replace('_', ' ');
        return words.endsWith("result") ? words + " measure" : words;
    }

    /** A device record: the device, its materials or targets, its family and its hazards are concepts. */
    static List<Named> deviceRecord(String body) {
        return ofLines(body, DEVICE_WORDS);
    }

    /** A value tree: its goal, its gates, its domains and its criteria are concepts. */
    static List<Named> valueTree(String body) {
        return ofLines(body, VALUE_TREE_WORDS);
    }

    /**
     * A findings block: each finding is a statement, the sentence of the anf block it names, whose result
     * is its value; the hazard and the material or target it is filed against are concepts.
     */
    static List<Named> findings(String body) {
        List<Named> named = new ArrayList<>();
        for (BlockLines.Line finding : BlockLines.parse(body).roots()) {
            Optional<Tokens.Concept> sentence = Tokens.concept(finding.head());
            if (!"finding".equals(finding.word()) || sentence.isEmpty()) {
                continue;
            }
            String states = "";
            for (BlockLines.Line child : finding.children()) {
                if ("statement".equals(child.word()) && child.head().startsWith(STATEMENT_REFERENCE)) {
                    states = child.head();
                }
            }
            named.add(new Named(Naming.STATEMENT, sentence.get().identifier().orElse(sentence.get().label()), sentence.get().label(),
                    Optional.empty(), states));
            for (BlockLines.Line child : finding.children()) {
                if (child.form() == BlockLines.Form.VERTEX && FINDING_WORDS.contains(child.word())) {
                    token(child).ifPresent(named::add);
                }
            }
        }
        return named;
    }

    /**
     * A decision tree or a graphlet model. The nodes of the tree are concepts: the decision, its
     * alternatives, the chances, their events and the outcomes. A parameter is a statement, a chance or a
     * cost with its range, and wherever a value comes {@code from} a parameter, or is derived {@code of}
     * parameters, those are that statement again. On any value's line, what a number is of and the unit
     * it is {@code in} are concepts.
     */
    static List<Named> tree(String body) {
        List<Named> named = new ArrayList<>();
        walk(BlockLines.parse(body).roots(), line -> {
            if (line.form() == BlockLines.Form.VERTEX) {
                if (DecisionTreeText.vertexWords().contains(line.word())) {
                    token(line).ifPresent(named::add);
                }
                return;
            }
            boolean parameter = "parameter".equals(line.word());
            String rest = line.rest();
            Matcher interval = INTERVAL.matcher(rest);
            String range = interval.find() ? interval.group(1) : "";
            List<Named> onLine = new ArrayList<>();
            String unit = "";
            Matcher token = TOKEN.matcher(rest);
            int from = 0;
            boolean derived = false;                              // after "from" or "of", the tokens are the parameters a value comes from
            boolean first = true;
            while (token.find()) {
                List<String> between = List.of(rest.substring(from, token.start()).strip().split("\\s+"));
                from = token.end();
                if (between.contains("in")) {
                    // the unit a value is in: a concept
                    unit = token.group(1);
                    onLine.add(concept(token.group(2), token.group(1)));
                    derived = false;
                } else if (derived || between.contains("from") || between.contains("of")) {
                    // a parameter this value comes from: a statement, named where it is stated
                    derived = true;
                    onLine.add(new Named(Naming.STATEMENT, token.group(2), token.group(1), Optional.empty(), ""));
                } else if (parameter && first) {
                    // the parameter itself: a statement, with the line's range
                    onLine.add(new Named(Naming.STATEMENT, token.group(2), token.group(1), Optional.empty(), range));
                } else {
                    // what a number is of: the thing counted, the currency
                    onLine.add(concept(token.group(2), token.group(1)));
                }
                first = false;
            }
            if (parameter && !onLine.isEmpty() && onLine.getFirst().naming() == Naming.STATEMENT && !range.isEmpty() && !unit.isEmpty()) {
                Named stated = onLine.getFirst();
                onLine.set(0, new Named(stated.naming(), stated.identifier(), stated.label(), stated.publicId(), range + " " + unit));
            }
            named.addAll(onLine);
        });
        return named;
    }

    /** The tokens of the lines that begin with one of these words name concepts. */
    private static List<Named> ofLines(String body, Set<String> words) {
        List<Named> named = new ArrayList<>();
        walk(BlockLines.parse(body).roots(), line -> {
            if (line.form() == BlockLines.Form.VERTEX && words.contains(line.word())) {
                token(line).ifPresent(named::add);
            }
        });
        return named;
    }

    /** The token at the head of a line: a concept, or a statement when it names an anf block of the document. */
    private static Optional<Named> token(BlockLines.Line line) {
        return Tokens.concept(line.head()).filter(token -> token.identifier().isPresent())
                .map(token -> concept(token.identifier().get(), token.label()));
    }

    private static Named concept(String identifier, String label) {
        if (identifier.startsWith(STATEMENT_REFERENCE)) {
            return new Named(Naming.STATEMENT, identifier, label, Optional.empty(), identifier);
        }
        // a symbol reads as a SNOMED CT identifier too, to a reader that asks the store next: only what is written as one is one
        List<UUID> uuids = IDENTIFIER.matcher(identifier).matches() ? ViewIdentities.uuids(identifier) : List.of();
        Optional<PublicId> id = uuids.isEmpty() ? Optional.empty() : Optional.of(PublicIds.of(uuids.toArray(UUID[]::new)));
        return new Named(Naming.CONCEPT, identifier, label, id, "");
    }

    private static void walk(List<BlockLines.Line> lines, Consumer<BlockLines.Line> each) {
        for (BlockLines.Line line : lines) {
            each.accept(line);
            walk(line.children(), each);
        }
    }
}
