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

/**
 * Komet Claude Plugin — an in-Komet assistant contributed as a knowledge-layout
 * {@link dev.ikm.komet.layout.area.KlToolArea tool area} and summoned as a window in
 * the Journal workspace.
 *
 * <p>It is <em>outbound-only</em>: Komet holds the API key and runs the Anthropic
 * tool-use loop; Claude's read-only tools read the open knowledge base through the
 * journal view injected into the area. There is no inbound network surface. The area is
 * discovered via {@link java.util.ServiceLoader} (see the {@code provides} clauses):
 * {@code KlToolArea.Factory} surfaces it on the Journal "+" menu, and
 * {@code KlArea.Factory} surfaces it in the knowledge-layout editor palette.
 */
module komet.claude {
    // Knowledge-layout SPI: KlToolArea / KlSupplementalArea + SupplementalAreaBlueprint,
    // KlArea, AreaGridSettings, KlPreferencesFactory, the area lifecycle/context base.
    // The stamped document, its block surface and the structured block kinds the assistant's
    // profiles provide (IKE-Network/ike-issues#1351).
    requires komet.stamped.document;
    requires dev.ikm.komet.layout;
    // ViewProperties (the journal view the host injects into the tool area).
    requires dev.ikm.komet.framework;
    // The KL axiom control (KLReadOnlyDiTreeControl) a proposed definition renders in
    // (ike-issues#1292); kview ships in the Komet runtime.
    requires dev.ikm.komet.kview;
    // KometPreferences + PreferencesService (per-OS-user API-key storage).
    requires dev.ikm.komet.preferences;

    // Tinkar: calculators and the StampedWriter for commit comments, the narrator identity and
    // the conversation journal (entity), ids/UUID utils (common), and the local Lucene
    // Searcher (fallback when gRPC mode is not active).
    requires dev.ikm.tinkar.entity;
    requires dev.ikm.tinkar.common;
    requires dev.ikm.tinkar.provider.search;
    // gRPC search singleton — checked via GrpcSearchService.isActive() at runtime.
    requires dev.ikm.tinkar.provider.grpc;

    // Tinkar events: CommitEvent + EvtBus (FrameworkTopics.COMMIT_TOPIC) drive the headless
    // commit narrator.
    requires dev.ikm.tinkar.events;

    // slf4j: error logging routed to Komet's log4j2 backend (the image has no
    // log4j-jpl bridge, so System.Logger would miss the canonical ~/Solor/komet/logs).
    requires org.slf4j;

    // ImmutableList helpers used by the graph tools.
    requires org.eclipse.collections.api;

    // Hand-rolled Anthropic Messages client.
    requires java.net.http;
    // The reader of a record of the NIH CDE Repository as XML (network.ike.komet.claude.questionnaire.exchange).
    requires java.xml;

    // Problem reports (Help > Report a Problem… and Reported Problems): the tools draft into the window of the
    // shared desktop library and read the reports it lists. The library is in Komet's runtime, never staged here.
    requires network.ike.desktop;

    // JavaFX UI: controls/layout (transitively graphics+base for Platform, Color)
    // and the incubator RichTextArea chat transcript.
    requires javafx.controls;
    // Toolbar glyphs; Ikonli and its packs are in the Komet runtime already (komet framework requires them).
    requires org.kordamp.ikonli.javafx;
    requires jfx.incubator.richtext;

    // Shared Markdown → RichTextArea renderer (#585): MarkdownRichTextRenderer +
    // InlineDecorator + MarkdownStyledModel. Brings the incubator richtext model
    // transitively; the plugin supplies a ConceptChipInlineDecorator for grounding.
    requires dev.ikm.komet.markdown.richtext;
    // The journal splits each turn into the shared block model with commonmark's source spans
    // (IKE-Network/ike-issues#844); both modules are already in the runtime through the renderer.
    requires org.commonmark;
    requires org.commonmark.ext.gfm.tables;

    // Rule engine: author Evrete rules (RulesBase) and actions (AbstractAction*)
    // contributed via the RuleProvider SPI; org.evrete.dsl for the rule annotations.
    requires dev.ikm.komet.rules;
    // Komet actions (dev-komet-actions, IKE-Network/ike-issues#1306): the plugin implements the
    // starter set's Edit document block, which the STAMPed Document card's Save performs.
    requires dev.ikm.komet.actions;
    requires org.evrete.dsl.java;
    // The explication of a questionnaire's answers runs in an Evrete session of its own, built with the rule
    // builder (network.ike.komet.claude.questionnaire.QuestionnaireExplication).
    requires org.evrete.core;

    // STAMP-in-git engine: history walk, affirmations, identity adapter (ike-issues#468).
    // Its dev.ikm.jpms.jgit and roaringbitmap requirements resolve from the Komet boot image.
    requires stamp.adoc.core;
    // Komet's bindings of the IKE starter set's terms: the document, journal and annotation vocabulary.
    requires dev.ikm.komet.terms;
    // LifeHash identicon (toucan) → PNG bytes for the Zulip Koncept badge upload.
    // Already in the komet runtime (framework requires it), so no extra staging.
    requires com.sparrowwallet.toucan;

    // Vendored json4j references java.beans.Introspector (java.desktop) and
    // java.sql.Timestamp (java.sql) in serializer code paths we don't exercise
    // (we use records + Maps only). Candidate to trim so these can be dropped.
    requires java.desktop;
    requires java.sql;

    exports network.ike.komet.claude;
    // The ANF lift area lives here. The layout engine's SupplementalAreaRenderer
    // instantiates the Factory reflectively (Constructor.newInstance) rather than via
    // ServiceLoader, so the package must be exported for that access to be legal —
    // exactly as network.ike.komet.claude is for the other area factories.
    exports network.ike.komet.claude.anf;
    // The ANF expression stack (IKE-Network/ike-issues#1312): the statement as a tree in the
    // starter set's ANF statement pattern, its typed adaptors, builder and identity table.
    exports network.ike.komet.claude.anf.model;
    // The ANF statement editor, a control hosts embed (the document surface, a card, a tool).
    exports network.ike.komet.claude.anf.editor;
    exports network.ike.komet.claude.complexconcept.model;
    // The complex concept editor, a control hosts embed (the document surface, a card, a tool).
    exports network.ike.komet.claude.complexconcept.editor;
    // The concept set specification's adaptor layer (IKE-Network/ike-issues#1445, a member of the
    // family of #1312): the tree that says which concepts are in the set a concept names. Free of
    // JavaFX.
    exports network.ike.komet.claude.conceptset.model;
    // The concept set specification as an expression constraint of SNOMED CT's Expression
    // Constraint Language, version 2.3: a reader and a writer over the adaptor layer. Free of JavaFX.
    exports network.ike.komet.claude.conceptset.text;
    // The concept set specification evaluated: a specification and a view give a set of concepts.
    // Free of JavaFX.
    exports network.ike.komet.claude.conceptset.evaluation;
    // The concept set specification editor (IKE-Network/ike-issues#1445): a control hosts embed, its
    // tool area, and the field that edits a specification where its semantic is shown. Exported for
    // the reflective Factory instantiation the layout engine uses, as the other areas' are.
    exports network.ike.komet.claude.conceptset.editor;
    // The Semantic Lift area lives here; exported for the same reflective Factory instantiation
    // the layout engine's SupplementalAreaRenderer uses (as for network.ike.komet.claude.anf).
    exports network.ike.komet.claude.semantic;
    // Git-derived STAMPs as Tinkar terms, for the Document surface and the assistant's tools.
    // What the open knowledge base is made of (#1304): the composition card and its reader.
    exports network.ike.komet.claude.composition;

    // The vendored json4j (Json) discovers optional Serializer/Deserializer providers via
    // ServiceLoader in its static initializer; in a named module that REQUIRES a matching
    // `uses` declaration, or the load throws ServiceConfigurationError (an Error) on first
    // use. We register no providers, so these resolve to empty lists.
    uses network.ike.komet.claude.json.Json.Serializer;
    uses network.ike.komet.claude.json.Json.Deserializer;
    // Structured block kinds of the document surface (IKE-Network/ike-issues#1312): a listing block
    // whose style a kind names reads through the kind's control and edits in its editor.

    // The Komet Assistant is contributed as a first-class CARD (a KlCardProvider): the Journal
    // discovers it for the "+" menu and hosts it natively in a CardKlWindow — its own chrome and
    // sandboxed per-instance prefs-node storage — rather than inside a generic tool host.
    // ServiceLoader instantiates the provider via its public no-arg constructor.
    provides dev.ikm.komet.layout_engine.host.KlCardProvider
            with network.ike.komet.claude.ClaudeCard.Factory,
                 network.ike.komet.claude.instructions.InstructionEditorCard.Factory,
                 network.ike.komet.claude.composition.KnowledgeBaseCompositionCard.Factory,
                 network.ike.komet.claude.rules.RulesCard.Factory;
    // The same assistant in the sidebar of every top-level window (journal, landing page, KL editor).
    provides dev.ikm.komet.layout.sidebar.KlAssistantPaneProvider
            with network.ike.komet.claude.AssistantPane.Provider;
    // KlArea.Factory makes the embeddable areas available in the knowledge-layout editor palette.
    provides dev.ikm.komet.layout.KlArea.Factory
            with network.ike.komet.claude.ClaudeCheckArea.Factory,
                 network.ike.komet.claude.ChatArea.Factory,
                 network.ike.komet.claude.anf.AnfArea.Factory,
                 network.ike.komet.claude.semantic.SemanticLiftArea.Factory,
                 network.ike.komet.claude.conceptset.editor.ConceptSetSpecificationArea.Factory;
    // Placeable supplemental areas surfaced in the knowledge-layout editor's "Controls" palette.
    provides dev.ikm.komet.layout.area.KlSupplementalArea.Factory
            with network.ike.komet.claude.ClaudeCheckArea.Factory,
                 network.ike.komet.claude.ChatArea.Factory,
                 network.ike.komet.claude.anf.AnfArea.Factory,
                 network.ike.komet.claude.semantic.SemanticLiftArea.Factory,
                 network.ike.komet.claude.conceptset.editor.ConceptSetSpecificationArea.Factory;
    // Standalone tool areas summoned from the Journal "+" (add) menu, with NO entity focus:
    // the ANF narrative lift and the concept set specification editor. Hosted in a generic ToolCard —
    // no entity badge, no "No concept in focus" chrome.
    provides dev.ikm.komet.layout.area.KlToolArea.Factory
            with network.ike.komet.claude.anf.AnfArea.Factory,
                 network.ike.komet.claude.semantic.SemanticLiftArea.Factory,
                 network.ike.komet.claude.conceptset.editor.ConceptSetSpecificationArea.Factory;
    // The editor of a concept set specification's tree wherever its semantic is shown: found by
    // pattern, where the field helper once tested for the stated definition alone
    // (IKE-Network/ike-issues#1445).
    provides dev.ikm.komet.kview.klfields.KlDiTreeEditorFieldFactory
            with network.ike.komet.claude.conceptset.editor.ConceptSetSpecificationFieldFactory;

    // Plugin-contributed Evrete rules (discovered by EvreteRulesService via the
    // RuleProvider SPI): a "Post state + history to Zulip" component-focus rule.
    // Living in the plugin, the rule + action update without a new komet release (#620).
    provides dev.ikm.komet.framework.rulebase.RuleProvider
            with network.ike.komet.claude.zulip.rules.ZulipRuleProvider;

    // The plugin's Komet actions, found through PluggableService like Komet's own. Class-path
    // tests find them through META-INF/services, which lists the same classes.
    provides dev.ikm.komet.actions.KometAction
            with network.ike.komet.claude.anf.AddAnfStatement,
                 network.ike.komet.claude.anf.EditAnfStatement,
                 network.ike.komet.claude.complexconcept.PromoteToComplexConcept,
                 network.ike.komet.claude.conceptset.AddConceptSet,
                 network.ike.komet.claude.conceptset.AddConceptSetName,
                 network.ike.komet.claude.conceptset.AddConceptSetSpecification,
                 network.ike.komet.claude.conceptset.EditConceptSetSpecification;

    provides dev.ikm.komet.framework.controls.KonceptDisclosure
            with network.ike.komet.claude.complexconcept.ComplexConceptDisclosure;

    // Headless commit narrator: started once at app startup (after datastore load) by the
    // ServiceLifecycle machinery, regardless of whether the assistant UI is opened. The rule sets
    // the knowledge base keeps are put in use the same way (IKE-Network/ike-issues#1391).
    provides dev.ikm.tinkar.common.service.ServiceLifecycle
            with network.ike.komet.claude.narrator.CommitNarratorLifecycle,
                 network.ike.komet.claude.rules.StoredRulesLifecycle;
    // The conversations and instruction sets the plugin's cards moved to Komet's Trash, which the
    // journal's Trash lists and Komet empties as it quits.
    // The conversations the Storage window lists, and what their export and import add (IKE-Network/ike-issues#1313).
    provides dev.ikm.komet.layout.storage.KlStorageProvider
            with network.ike.komet.claude.ConversationStorage;
    provides dev.ikm.komet.layout.trash.KlTrashProvider
            with network.ike.komet.claude.trash.PluginTrashProvider;

    // The way one concept a document names is written ahead of its block: Komet's one way of writing a concept.
    provides network.ike.komet.document.DocumentConceptWriter
            with network.ike.komet.claude.authoring.DocumentConceptWrites;

    // A concept set and a questionnaire block, as the document plugin's export of an HL7 guide reads them.
    provides network.ike.komet.document.guide.GuideSetReader
            with network.ike.komet.claude.conceptset.GuideSetReads;
    provides network.ike.komet.document.guide.GuideFormReader
            with network.ike.komet.claude.questionnaire.GuideFormReads;

    // The decision blocks as structured kinds of a stored document: a [decision-tree],
    // [complex-concept], [anf], [calculator] or [calculate] listing block draws on the stamped
    // surface through the transcript's renderers (ike-lab-documents dev-decision-document).
    provides network.ike.komet.document.StructuredBlockKind
            with network.ike.komet.claude.ui.DocumentBlockKinds.DecisionTree,
                    network.ike.komet.claude.ui.DocumentBlockKinds.GraphletModel,
                    network.ike.komet.claude.ui.DocumentBlockKinds.Tornado,
                    network.ike.komet.claude.ui.DocumentBlockKinds.ComplexConcept,
                    network.ike.komet.claude.ui.DocumentBlockKinds.Anf,
                    network.ike.komet.claude.ui.DocumentBlockKinds.Questionnaire,
                    network.ike.komet.claude.ui.DocumentBlockKinds.QuestionnaireAnswers,
                    network.ike.komet.claude.ui.DocumentBlockKinds.Calculator,
                    network.ike.komet.claude.ui.DocumentBlockKinds.Calculation,
                    network.ike.komet.claude.ui.DocumentBlockKinds.ValueTree,
                    network.ike.komet.claude.ui.DocumentBlockKinds.EffectsTable,
                    network.ike.komet.claude.ui.DocumentBlockKinds.ForestPlot,
                    network.ike.komet.claude.ui.DocumentBlockKinds.DeviceRecord,
                    network.ike.komet.claude.ui.DocumentBlockKinds.Findings,
                    network.ike.komet.claude.ui.DocumentBlockKinds.FindingsLookup,
                    network.ike.komet.claude.ui.DocumentBlockKinds.KonceptTree,
                    network.ike.komet.claude.ui.DocumentBlockKinds.KonceptDefinition;

    // The identity tables of ANF statement, complex concept specification and decision trees, which
    // tinkar-core's write path correlates by
    // (IKE-Network/ike-issues#1310, #1312).
    provides dev.ikm.tinkar.entity.graph.VertexIdentityTable
            with network.ike.komet.claude.anf.model.AnfIdentityTable,
                 network.ike.komet.claude.complexconcept.model.ComplexConceptIdentityTable,
                 network.ike.komet.claude.decision.DecisionTreeIdentityTable,
                 network.ike.komet.claude.conceptset.model.ConceptSetSpecificationIdentityTable;

    // The exchange of an IKE Document with a record of the NIH CDE Repository: New Document from NIH CDE Record…
    // in the Documents tray, and Export NIH CDE XML… and Compare with NIH CDE Record in the document card's More menu.
    provides network.ike.komet.document.DocumentCommand
            with network.ike.komet.claude.questionnaire.exchange.CdeImportCommand,
                 network.ike.komet.claude.questionnaire.exchange.CdeExportCommand,
                 network.ike.komet.claude.questionnaire.exchange.CdeCompareCommand;

    // Evrete accesses the rule class via MethodHandles. Like komet/rules (an
    // `open module`), the rule package must be opened UNQUALIFIED — a qualified
    // `opens … to org.evrete.*` is NOT sufficient for Evrete's lookup (otherwise a
    // runtime IllegalAccessException unreflecting the rule method breaks the engine).
    opens network.ike.komet.claude.zulip.rules;

    // The Encodable framework (dev.ikm.tinkar.common) reflectively invokes PrintSettings'
    // static @Decoder to restore print settings from the preferences byte array. That invoke
    // needs the package open (the exported AreaGridSettings gets this via `exports`; this
    // internal settings type uses `opens` so it stays off the public API surface).
}
