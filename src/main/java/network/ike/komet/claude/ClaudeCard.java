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
package network.ike.komet.claude;

import network.ike.komet.document.KonceptChipGestures;
import dev.ikm.komet.framework.controls.KonceptLabelTypography;
import dev.ikm.komet.framework.graphics.Icon;
import dev.ikm.komet.framework.view.ObservableView;
import dev.ikm.komet.framework.view.ObservableViewWithOverride;
import dev.ikm.komet.framework.view.ViewProperties;
import dev.ikm.komet.layout.KlArea;
import dev.ikm.komet.layout.KlMenuIcons;
import dev.ikm.komet.layout.area.AreaGridSettings;
import dev.ikm.komet.layout.controls.FilterOptionsPopup;
import dev.ikm.komet.layout.controls.SettingsPanePopup;
import dev.ikm.komet.layout.controls.ViewOptionsPopupHelper;
import dev.ikm.komet.layout.help.KlHelpTopic;
import dev.ikm.komet.layout.preferences.KlPreferencesFactory;
import dev.ikm.komet.layout_engine.blueprint.CardBlueprint;
import dev.ikm.komet.layout_engine.host.AbstractHostCard;
import dev.ikm.komet.layout_engine.host.KlCardProvider;
import dev.ikm.komet.layout_engine.host.MakeCardWindowEvent;
import dev.ikm.komet.preferences.KometPreferences;
import dev.ikm.komet.preferences.PreferencesService;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import javafx.scene.input.DataFormat;
import javafx.scene.input.DragEvent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.TransferMode;
import dev.ikm.komet.framework.dnd.KometClipboard;
import dev.ikm.tinkar.common.id.PublicId;
import dev.ikm.tinkar.common.id.PublicIds;
import dev.ikm.tinkar.events.EvtBusFactory;
import network.ike.komet.claude.trash.PluginTrash;
import dev.ikm.komet.kview.mvvm.view.trash.TrashTray;
import dev.ikm.komet.layout.trash.KlTrash;
import dev.ikm.tinkar.common.alert.AlertObject;
import dev.ikm.tinkar.common.alert.AlertStreams;
import java.util.LinkedHashMap;
import java.util.OptionalLong;
import network.ike.komet.claude.anthropic.AnthropicClient;
import network.ike.komet.claude.anthropic.AnthropicTool;
import network.ike.komet.claude.anthropic.AskListener;
import network.ike.komet.claude.block.BlockIdentities;
import network.ike.komet.claude.block.FencedBlocks;
import network.ike.komet.claude.block.Identities;
import network.ike.komet.claude.decision.DecisionTerms;
import network.ike.komet.claude.decision.DecisionTreeFeedback;
import network.ike.komet.claude.decision.ViewIdentities;
import javafx.util.Duration;
import network.ike.komet.document.surface.BlockFactory;
import network.ike.komet.document.surface.DocumentSurface;
import network.ike.komet.document.surface.DocumentSurfaceArea;
import network.ike.komet.document.surface.JournalStore;
import network.ike.komet.claude.help.HelpTopics;
import network.ike.komet.claude.json.Json;
import network.ike.komet.claude.terminology.TerminologyGuard;
import network.ike.komet.claude.tools.GraphTools;
import jfx.incubator.scene.control.richtext.RichTextArea;
import jfx.incubator.scene.control.richtext.TextPos;
import dev.ikm.komet.markdown.richtext.ConceptChipTextModel;
import dev.ikm.komet.markdown.richtext.TableColumnWidths;
import network.ike.komet.document.ComponentText;
import network.ike.komet.claude.ui.ComposeChips;
import network.ike.komet.document.KonceptTokens;
import network.ike.komet.document.MarkdownEditPane;
import network.ike.komet.document.surface.MarkdownRichText;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.prefs.BackingStoreException;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The Komet Assistant as a first-class {@link AbstractHostCard}: a chat over the open knowledge base,
 * contributed to the Journal workspace via {@link Factory} (a {@code KlCardProvider}). This is the
 * card-native successor to the legacy {@code ClaudeAssistantArea} tool — it owns its chrome, coordinate
 * context, lifecycle, and storage directly rather than being hosted inside a generic shell.
 *
 * <p><b>One chrome.</b> The card's own header (themed Anthropic coral via {@code claude-card.css}) carries the
 * title, the transient controls (conversations toggle, Save), and the settings sliders holding the durable
 * preferences (text size, system prompt, API key — ike-issues#1040); the close lives in the base chrome.
 * There is no doubled tab. Exchange expand/collapse live in the transcript panel's own header strip.
 *
 * <p><b>Sandboxed per instance.</b> Conversations are written as files in <em>this card's own preferences-node
 * {@linkplain KometPreferences#directory() directory}</em> — so two Claude cards never share a rail, and the
 * conversations are removed with the card when it is deleted. The API key and model stay in shared per-OS-user
 * preferences (one key for every card), never in the knowledge base.
 *
 * <p>Each send runs the Anthropic tool-use loop ({@link AnthropicClient#ask}) on a background thread; Claude's
 * read-only {@link GraphTools} execute in-process against this card's live coordinate
 * ({@link #getCardViewProperties()}), so answers are grounded in exactly the view the user sees.
 */
public final class ClaudeCard extends AbstractHostCard {

    /** Menu label and card title. */
    static final String CARD_NAME = "Komet Assistant";

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(ClaudeCard.class);

    /** Per-user preference keys (shared across cards, stored under {@link PreferencesService#userPreferences()}). */
    // PREF_API_KEY / PREF_MODEL are public so the headless commit narrator reads the same per-user config
    // (the key names, not the value, are shared).
    public static final String PREF_API_KEY = "network.ike.komet.claude.apiKey";
    public static final String PREF_MODEL = "network.ike.komet.claude.model";
    /** The effort level asked of the model; blank for the model's own default. */
    public static final String PREF_EFFORT = "network.ike.komet.claude.effort";
    private static final String PREF_FONT_SIZE = "network.ike.komet.claude.fontSize";
    /** The smallest and largest transcript font size, in px. */
    static final double MIN_TEXT_SIZE = 9;
    static final double MAX_TEXT_SIZE = 28;
    /** Chip-label typography (ike-issues#1050): small caps (default) vs plain text, and weight. */
    private static final String PREF_CHIP_SMALL_CAPS = "network.ike.komet.claude.chipSmallCaps";
    private static final String PREF_CHIP_BOLD = "network.ike.komet.claude.chipBold";
    private static final String PREF_RAIL_VISIBLE = "network.ike.komet.claude.railVisible";
    private static final String PREF_RAIL_DIVIDER = "network.ike.komet.claude.railDivider";

    /**
     * Card-node preference naming this card's edited system-prompt instruction layer's payload
     * file (ike-issues#1039) — the preferences entry IS the registration, per the preferences
     * doctrine (a dumb payload file the entry names; no discovery by hardcoded magic). Absent
     * entry: the bundled default instructions.
     */
    private static final String PREF_SYSTEM_INSTRUCTIONS_FILE =
            "network.ike.komet.claude.systemInstructionsFile";

    /** The instruction-layer payload file name within the card's preferences directory. */
    private static final String SYSTEM_INSTRUCTIONS_FILE = "system-instructions.md";

    /**
     * Card-node preference holding the id of the <em>titled instruction set</em> selected as
     * this card's system prompt (ike-issues#1044): the single-select attachment role. Blank
     * means the card-local layer — the legacy override file when present, else the bundled
     * default. Sets are resolved across the journal's Instruction Editor tiles at read time.
     */
    private static final String PREF_SYSTEM_PROMPT_SET =
            "network.ike.komet.claude.systemPromptSet";

    /**
     * Card-node preference holding the id of the Tool Contract set the card appends after its
     * instructions (KEC 2026-10-23); blank means the bundled contract.
     */
    private static final String PREF_TOOL_CONTRACT_SET =
            "network.ike.komet.claude.toolContractSet";

    /**
     * Card-node preference holding the keys of the skills the card leaves out, comma-separated;
     * every other skill, bundled or written in an Instruction Editor, is offered (KEC 2026-10-23).
     */
    private static final String PREF_EXCLUDED_SKILLS =
            "network.ike.komet.claude.excludedSkills";

    /**
     * The output cap of one request. Thinking counts against it, and an answer that restates a tree
     * with its statements and a linked tree runs long; 8,192 cut such answers off mid-block.
     */
    private static final int MAX_TOKENS = 32_000;

    /** The fixed tool-contract half of the system prompt (grounding, badges, koncept-tree). */
    private String promptCore;
    private String systemPrompt;
    private List<AnthropicTool> tools;
    /** Catches terms in a reply that misname IKE's own things, such as "ontology". */
    private final TerminologyGuard terminologyGuard = TerminologyGuard.fromDefaultResource();
    private final ExecutorService worker =
            Executors.newFixedThreadPool(4, r -> {
                Thread t = new Thread(r, "komet-claude-ask");
                t.setDaemon(true);
                return t;
            });
    /** Live ref to the active conversation's Save markdown (reassigned on switch). */
    private StringBuilder transcriptMarkdown;

    /** The printable document area (#839): a first-class KlArea wrapping the block-stack surface,
     *  owning its own preferences + the "expand to full surface" affordance (KlExpandable). */
    private DocumentSurfaceArea documentArea;
    /** The block-stack Document surface (#808), hosted by {@link #documentArea}; the card drives it. */
    private DocumentSurface surface;
    /** The chronology store the conversation journal persists through (#807). */
    private JournalStore journalStore;
    /** The rich compose surface (#789): prose with live inline concept chips, over {@link #composeModel}. */
    private RichTextArea input;
    /** The compose surface's editable model; chips serialize to k: tokens on send. */
    private ConceptChipTextModel composeModel;
    /** Prompt hint overlaid on the empty compose surface (RichTextArea has no prompt text). */
    private Label composeHint;
    /** The position the caret was last moved to while a concept hovers, to de-jitter drag tracking. */
    private TextPos dropHint;
    private Button sendButton;
    /** The model menu beside Send, over the shared model preference. */
    private MenuButton modelButton;
    private BorderPane content;
    private Label statusLabel;
    /** The rail's Trash button, showing how many conversations are in the Trash. */
    private Button trashButton;
    private final java.util.function.Consumer<PluginTrash.Entry> trashPutBack = this::putBackFromTrash;
    private final Runnable trashChanged = () -> Platform.runLater(this::refreshTrashButton);

    // Find-in-conversation state (🔍 / Cmd-Ctrl+F), over the document surface.
    private HBox findBar;
    private TextField findField;
    private Label findCount;
    private List<DocumentSurface.DocumentMatch> matches = List.of();
    private int matchPos = -1;

    /** The assistant's offers in the active conversation. */
    private javafx.scene.layout.FlowPane offersBar;
    private Button retryButton;
    /** Sends the request on after it paused at the round limit; shown only then. */
    private Button continueButton;

    /** What Continue sends: the person's go-ahead after a report at the round limit, shown as their turn. */
    static final String CONTINUE_MESSAGE = "Continue with what is left.";
    /** Stops the active conversation's in-flight generation (ike-issues#1028). */
    private Button stopButton;
    /** Journal tile selector above the conversation rail (ike-issues#1032). */
    private javafx.scene.control.ComboBox<TileRef> tileSelector;
    /** 1 Hz tick that advances the elapsed clock in the status strip while a request is in flight. */
    private Timeline statusTimer;
    /** All conversations (left rail); the active one drives the transcript. */
    private final ObservableList<Conversation> conversations = FXCollections.observableArrayList();
    private Conversation active;
    private ListView<Conversation> conversationList;
    private VBox conversationRail;
    private SplitPane split;
    private boolean railVisible = true;
    private double railDivider = 0.24;
    /** Live refs to the active conversation's collections (reassigned on switch). */
    private List<MarkdownRichText.Entry> entries;
    /** Transcript base font size (px); adjustable via the A−/A+ buttons, persisted. */
    private double baseFontSize = MarkdownRichText.DEFAULT_BASE;
    /** Chip-label typography (ike-issues#1050): small caps (the default) vs plain text. */
    private boolean chipSmallCaps = true;
    /** Chip-label weight (ike-issues#1050); regular by default. */
    private boolean chipBold;
    /** Each conversation's <em>equivalent place</em> (scroll + selection), by conversation id —
     *  held across re-renders and rail switches, persisted on save, restored on reopen (#943). */
    private final Map<String, DocumentSurface.Viewpoint> viewpoints = new HashMap<>();
    /** Conversation ids whose stored viewpoint is authoritative but not yet re-applied to the
     *  surface — loaded at reopen, or any restore still in flight. While an id is pending,
     *  captures must NOT overwrite its map entry: restoration is asynchronous (it waits for
     *  layout to settle), and a second refresh arriving mid-rebuild — renderContent's refresh
     *  after buildBody on reopen, or a repeated coordinate-change notification mid-session —
     *  would capture the collapsed, not-yet-restored stack (block 0 = top) and clobber the real
     *  place (#943/#945). */
    private final Set<String> pendingViewpointRestore = new HashSet<>();
    /** Child preferences node holding one encoded viewpoint per conversation id (#943). */
    private static final String VIEWPOINTS_NODE = "viewpoints";
    /** Child preferences node indexing this card's conversations (ike-issues#1032):
     *  one child node per conversation id, whose keys are the authoritative record —
     *  name, an explicit payload-file pointer, last-active, journal anchor, and move
     *  provenance. Payload JSON stays dumb transcript; nothing is discovered by
     *  filename convention. */
    static final String INDEX_NODE = "conversations";
    /** Marker key identifying an assistant card's node during tile enumeration. */
    static final String CARD_TYPE_KEY = "card-type";
    static final String CARD_TYPE_VALUE = "komet-assistant";
    /** Human label for this tile in other cards' tile selectors; set once at first open. */
    static final String TILE_LABEL_KEY = "tile-label";
    // Index-entry keys (per conversation child node).
    static final String KEY_NAME = "name";
    static final String KEY_FILE = "file";
    private static final String KEY_LAST_ACTIVE = "last-active";
    static final String KEY_ANCHOR = "journal-anchor";
    static final String KEY_MOVED_TO = "moved-to";
    private static final String KEY_MOVED_FROM = "moved-from";
    /** A conversation an earlier Delete hid; since the Trash (2026-10-23) such conversations
     *  are brought into it, and deleted when it is emptied. */
    static final String KEY_HIDDEN = "hidden";
    /** When a conversation was moved to the Trash (epoch milliseconds); it is out of the rail. */
    static final String KEY_TRASHED = "trashed";
    /** Child node of a conversation's index entry holding remembered table
     *  column widths (ike-issues#1034), keyed by table identity. */
    private static final String TABLE_WIDTHS_NODE = "table-widths";

    /** One named conversation: its display entries, clean API turns, and Save markdown. */
    private static final class Conversation {
        final String id;
        String name;
        boolean named;
        /** Home tile when browsed from another card's store (ike-issues#1032);
         *  null means this card owns it. An amend moves the conversation home
         *  to this card with provenance recorded both ways. */
        KometPreferences homeNode;
        Path homeDir;
        /** Whether a failed journal write has been alerted, so it is said once per conversation. */
        boolean journalFailureAlerted;
        /** Claude-generated exchange titles by zero-based ordinal (KEC design:
         *  numbered named turns); persisted in the payload, transcript content. */
        final Map<Integer, String> turnTitles = new LinkedHashMap<>();
        /** True once the user renamed it — generated titles then defer. */
        boolean userNamed;
        volatile boolean busy;
        /** Live transport activity shown in the status strip while busy (set off-thread, read on FX). */
        volatile String activity;
        /** {@link System#nanoTime()} when the in-flight request started, for the elapsed clock. */
        volatile long startNanos;
        /** Settled status after a request: "✓ Replied in …" or "✕ …"; null before the first send. */
        String outcome;
        /** Whether {@link #outcome} is a failure (drives the failed styling + the Retry button). */
        boolean outcomeFailed;
        /** The held user text of a failed send, re-dispatched by Retry; null when nothing is pending. */
        String pendingRetryText;
        /**
         * Whether the last request ended at the round limit with a report in place of an answer
         * (drives the Continue button). Not saved: a conversation opened again is continued by asking.
         */
        boolean pausedAtLimit;
        /** The in-flight worker task, so deleting a busy conversation can cancel it. */
        volatile java.util.concurrent.Future<?> task;
        /** Set by the Stop button before cancelling, so the interrupt reads as
         *  "■ Stopped" rather than a transport failure (ike-issues#1028);
         *  the prompt is still held for Retry. */
        volatile boolean stopRequested;
        /** Whether {@link #outcome} is a deliberate stop — neutral styling
         *  instead of the failure red, Retry still offered. */
        boolean outcomeStopped;
        final List<MarkdownRichText.Entry> entries = new ArrayList<>();
        final List<Map<String, Object>> apiMessages = new ArrayList<>();
        /** When each of {@link #apiMessages} was said, in the same order; null where that was not recorded. */
        final List<Instant> turnTimes = new ArrayList<>();
        final StringBuilder markdown = new StringBuilder();
        /** Turn index where the current exchange (the last user question) begins; scroll anchor. */
        int turnStartTurn;
        /** What the assistant offered and the person has not yet selected or dismissed. */
        final List<dev.ikm.komet.layout.storage.KlStorageOffer> offers = new ArrayList<>();
        /** The conversation's journal-anchor id (#807); set on the worker after the first
         *  persisted exchange, read on FX for save — hence volatile. Null until then. */
        volatile PublicId journalAnchor;
        /** The anchor of the document paired with this conversation, kept with it by its UUID; null when none. */
        volatile PublicId pairedDocument;
        /** The paired document's blocks as the assistant last read them, by block nid; null until a request reads it. */
        Map<Long, String> documentSeen;
        /** The Komet and the tools the latest reply was made with; null until a reply is, and for a conversation from a Komet that kept none. */
        ToolChanges.Made madeWith;
        /** Each change of Komet or of its tools since the conversation began, at the turn it came before. */
        final List<ToolChanges.Change> toolChanges = new ArrayList<>();

        Conversation(String id, String name) {
            this.id = id;
            this.name = name;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    /** Serialized form of a {@link Conversation} (json4j); {@code journalAnchor} is the journal's
     *  anchor UUID, or null for a conversation that predates (or never reached) the journal. */
    record ConversationDto(String id, String name, List<Map<String, Object>> turns,
                           String journalAnchor, Map<String, String> titles, String paired,
                           List<String> times, Map<String, Object> madeWith, List<Map<String, Object>> toolChanges) {
    }

    private ClaudeCard(KometPreferences preferences) {
        super(preferences);
        init();
    }

    private ClaudeCard(KlPreferencesFactory preferencesFactory, KlArea.Factory areaFactory) {
        super(preferencesFactory, areaFactory);
        init();
    }

    /*******************************************************************************
     *  Sidebar pane presentation                                                  *
     ******************************************************************************/

    /** The tile label of a card shown in a window's assistant sidebar. */
    private static final String PANE_TILE_LABEL = "Assistant Sidebar";

    /**
     * Whether this card is the content of a window's assistant sidebar ({@link AssistantPane}) rather than
     * a card on a journal's workspace: it then has no tab, toolbar, border or conversations rail of its own;
     * the pane's header carries its controls, and the rail is the pane's history view.
     */
    private boolean paneMode;
    /** Runs once the body is built, when the pane can take the card's controls and history. */
    private Runnable paneReady = () -> { };
    /** Runs when the conversation on screen, or its title, changes. */
    private Runnable paneChanged = () -> { };
    /** The conversation whose row shows the rename field in place of its title; {@code null} when none does. */
    private Conversation renaming;
    /** The field a conversation's row shows in place of its title while the conversation is renamed. */
    private final TextField renameField = new TextField();
    /** Names the window the pane is in, for the request's system prompt. */
    private java.util.function.Supplier<String> paneHostName = () -> "";
    /** The card's coordinate popup, which the pane's More menu opens; made with the card toolbar. */
    private FilterOptionsPopup coordinatePopup;
    /** A conversation of another tile to show once the body is built: the sidebar's "Open in a card". */
    private KometPreferences pendingOpenTile;
    private String pendingOpenConversation;
    /** A sidebar's Send control and the messages queued during a reply; null on a workspace card. */
    private AssistantPaneSendHelper paneSend;

    /**
     * Makes the assistant for a window's sidebar: the same card, conversations and settings as on a
     * journal's workspace, restored from the node when the sidebar has been opened in this window before.
     *
     * @param paneNode     the sidebar's preferences node; the card's own node is its child
     * @param journalTopic the journal the assistant's proposals open windows in, or {@code null}
     * @param hostName     names the window the pane is in
     * @return the card, to be bound once its parent context is seeded
     */
    static ClaudeCard forPane(KometPreferences paneNode, UUID journalTopic, java.util.function.Supplier<String> hostName) {
        boolean saved;
        try {
            saved = paneNode.nodeExists(ClaudeCard.class.getSimpleName());
        } catch (BackingStoreException e) {
            throw new IllegalStateException("Could not read the assistant sidebar's preferences", e);
        }
        Factory factory = new Factory();
        ClaudeCard card = (ClaudeCard) (saved ? factory.restoreCard(paneNode) : factory.createCard(paneNode, journalTopic));
        card.setJournalTopic(journalTopic);
        card.paneMode = true;
        card.paneHostName = hostName;
        if (card.preferences().get(TILE_LABEL_KEY, "").isBlank()) {
            card.preferences().put(TILE_LABEL_KEY, PANE_TILE_LABEL);
        }
        // The sidebar hides the pane and shows it again; the card keeps its conversations either way.
        card.keepPreferencesWhenDetached();
        card.fxObject().getStyleClass().removeAll("claude-card", "dynamic-card-root");
        card.body.getStyleClass().remove("dynamic-card-body");
        return card;
    }

    /** @param ready runs once the body is built */
    void onPaneReady(Runnable ready) {
        this.paneReady = ready;
    }

    /** @param changed runs when the conversation on screen, or its title, changes */
    void onPaneChanged(Runnable changed) {
        this.paneChanged = changed;
    }

    /** @return whether the pane is in a journal, where documents pair and a conversation can open in a card */
    boolean isPaneInJournal() {
        return getJournalTopic() != null;
    }

    /** Opens the coordinate popup beside the pane, as the card's crosshair does. */
    void paneShowCoordinates() {
        ViewOptionsPopupHelper.flankWindowShowStrategy(fxObject()).accept(coordinatePopup);
    }

    /** Asks which stored document to pair with the conversation on screen. */
    void panePairDocument() {
        chooseDocumentBeside();
    }

    /** Ends the pairing of the conversation on screen with its document. */
    void paneStopPairing() {
        stopPairing();
    }

    /** @return whether the conversation on screen is paired with a document */
    boolean paneHasPairedDocument() {
        return active != null && active.pairedDocument != null;
    }

    /** Opens or closes the find bar over the transcript. */
    void paneFind() {
        toggleFind();
    }

    /** @param collapsed whether every exchange of the transcript is folded to its title */
    void paneSetAllExchangesCollapsed(boolean collapsed) {
        surface.setAllExchangesCollapsed(collapsed);
    }

    /** Saves the conversation on screen to its file, or to a file the person chooses when it has none. */
    void paneSaveTranscript() {
        saveTranscript();
    }

    /** Saves the conversation on screen to a file the person chooses, even when it has one. */
    void paneSaveToAnotherFile() {
        saveToFile(true, _ -> { });
    }

    /** Shares the conversation on screen as the document it is saved as. */
    void paneShare() {
        shareConversation();
    }

    /** Exports the conversation on screen, as the strip's Export does. */
    void paneExport() {
        exportConversation();
    }

    /** @return the assistant's help topic, when a help book answers for it */
    Optional<KlHelpTopic> getPaneHelpTopic() {
        return helpTopic();
    }

    /**
     * Opens a new assistant card on the journal's workspace, showing the conversation on screen. The card
     * browses this pane's conversations; the conversation moves to the card when the person next writes in it.
     */
    void paneOpenInCard() {
        String conversationId = active == null ? null : active.id;
        KometPreferences paneTile = preferences();
        EvtBusFactory.getDefaultEvtBus().publish(getJournalTopic(), new MakeCardWindowEvent(this,
                MakeCardWindowEvent.CREATE_NEW, Factory.class.getName(), null, -1, -1,
                card -> Platform.runLater(() -> ((ClaudeCard) card).openConversationOf(paneTile, conversationId))));
    }

    /** Shows another tile's conversation, now or once the body is built. */
    private void openConversationOf(KometPreferences tile, String conversationId) {
        if (split == null) {
            pendingOpenTile = tile;
            pendingOpenConversation = conversationId;
            return;
        }
        refreshTileSelector();
        for (TileRef ref : tileSelector.getItems()) {
            if (!ref.own() && ref.node().absolutePath().equals(tile.absolutePath())) {
                tileSelector.getSelectionModel().select(ref);   // the selector's listener loads the tile
                conversations.stream().filter(conv -> conv.id.equals(conversationId)).findFirst().ifPresent(this::activate);
                return;
            }
        }
    }

    /**
     * The rename and move-to-Trash controls of one row of the pane's history view, shown while the pointer is
     * over the row. Each acts on its row's conversation, which it makes the one on screen first.
     */
    private javafx.scene.Node paneRowActions(ListCell<Conversation> cell, Conversation conversation) {
        Button rename = new Button();
        rename.setGraphic(PaneIcons.line(PaneIcons.PENCIL, 13));
        rename.setTooltip(new Tooltip("Rename"));
        rename.setOnAction(e -> {
            activate(conversation);
            renameActive();
        });
        // The click stays in the row: the history view would otherwise take it as choosing the conversation.
        rename.setOnMouseClicked(MouseEvent::consume);
        Button trash = new Button();
        trash.setGraphic(PaneIcons.line(PaneIcons.TRASH, 13));
        trash.setTooltip(new Tooltip("Move to Trash"));
        trash.setOnAction(e -> {
            activate(conversation);
            moveActiveToTrash();
        });
        for (Button button : List.of(rename, trash)) {
            button.getStyleClass().add("assistant-pane-row-action");
            button.setFocusTraversable(false);
        }
        HBox actions = new HBox(2, rename, trash);
        actions.setMinWidth(Region.USE_PREF_SIZE);
        // The controls add no height to the row: it stays as tall as its text, which then sits centred in the
        // cell, and the controls centre themselves on it, a little over the row's top and bottom edges.
        actions.setAlignment(Pos.CENTER);
        actions.setMinHeight(0);
        actions.setPrefHeight(0);
        actions.visibleProperty().bind(cell.hoverProperty());
        return actions;
    }

    /** @return the conversations list: the pane's history view */
    ListView<?> getPaneConversationList() {
        return conversationList;
    }

    /** @return the conversations, so the pane's history view can count them */
    javafx.collections.ObservableList<?> getPaneConversations() {
        return conversations;
    }

    /** @return the control that opens the Trash, labelled with how many conversations it holds */
    Button getPaneTrashButton() {
        return trashButton;
    }

    /** @return the title of the conversation on screen */
    String getPaneConversationTitle() {
        return active == null ? "" : railLabel(active);
    }

    /** Starts a new conversation, as the rail's New does. */
    void paneNewConversation() {
        newConversation();
    }

    /**
     * Renames the conversation on screen.
     *
     * @param name what the person typed in the pane's title field
     */
    void paneRenameConversation(String name) {
        if (active != null) {
            renameConversation(active, name);
        }
    }

    /**
     * Shows only the conversations whose title contains the text; all of them for blank text.
     *
     * @param text what the person typed in the history view's search field
     */
    void paneFilterConversations(String text) {
        String query = text == null ? "" : text.strip().toLowerCase();
        conversationList.setItems(query.isEmpty() ? conversations
                : conversations.filtered(conv -> String.valueOf(railLabel(conv)).toLowerCase().contains(query)));
    }

    /** The pane is going with its window: saved, then unbound once a reply still on its way has landed. */
    void paneShutdown() {
        save();
        knowledgeLayoutUnbindOnClose();
    }

    /** Docked in a sidebar the card is not a workspace window: no move, no resize edges, no outline. */
    @Override
    protected boolean isWorkspaceWindow() {
        return !paneMode;
    }

    /** In a sidebar the pane's header replaces the card's tab and toolbar. */
    @Override
    protected void contributeToHeader(VBox headerBox, Region toolBar) {
        if (paneMode) {
            headerBox.getChildren().clear();
            fxObject().setTop(null);
        }
    }

    /** The system prompt of a sidebar request names the window the person opened the assistant from. */
    private String withPaneContext(String system) {
        String host = paneMode ? paneHostName.get() : "";
        return host == null || host.isBlank() ? system
                : system + "\n\n## Where you are\n\nThe person opened you from the assistant sidebar of the Komet window named \""
                        + host + "\".";
    }

    /** Live assistant cards, most recently realized last, so UI automation can find the one in use. */
    private static final java.util.List<java.lang.ref.WeakReference<ClaudeCard>> OPEN = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** @return the most recently realized assistant card still alive, or {@code null}; for UI automation */
    public static ClaudeCard mostRecent() {
        ClaudeCard found = null;
        for (java.lang.ref.WeakReference<ClaudeCard> ref : OPEN) {
            ClaudeCard card = ref.get();
            if (card == null) {
                OPEN.remove(ref);
            } else {
                found = card;
            }
        }
        return found;
    }

    /**
     * Sends a message in the active conversation as if the person typed it and pressed Send; for
     * UI automation. Must be called on the JavaFX application thread.
     *
     * @param text the message
     */
    public void ask(String text) {
        input.replaceText(TextPos.ZERO, input.getDocumentEnd(), text);
        onSend();
    }

    /** @return whether the active conversation is waiting for the assistant; for UI automation */
    public boolean busy() {
        return active != null && active.busy;
    }

    /** @return the active conversation's transcript as Markdown; for UI automation */
    public String transcript() {
        return active == null ? "" : active.markdown.toString();
    }

    private void init() {
        OPEN.add(new java.lang.ref.WeakReference<>(this));
        PluginTrash.onPutBack(trashPutBack);
        PluginTrash.onChange(trashChanged);
        this.promptCore = loadPromptResource("system-prompt-core.md",
                "You are a read-only terminology assistant embedded in Komet. "
                        + "Always use the provided tools to resolve concepts, identifiers, and "
                        + "relationships; never answer from memory.");
        refreshSystemPrompt();
        // Tools read the live card view each call via the method reference, so they always reflect the
        // journal's current coordinate (after bind).
        this.tools = assistantTools(this.documentPairing, this.documentJournal, this::documentCard, this.offerHost,
                this::viewCalculator, this::safeViewCalculator, this::safeViewProperties,
                this::getJournalTopic, this::skills, this::currentModel);
        this.journalStore = new JournalStore(this::safeViewCalculator);
        fxObject().getStyleClass().add("claude-card");
        URL css = ClaudeCard.class.getResource("claude-card.css");
        if (css != null) {
            fxObject().getStylesheets().add(css.toExternalForm());
        }
    }

    /**
     * Every tool the assistant offers, in the order it offers them; the tool contract
     * ({@code system-prompt-core.md}) names each one. The suppliers are read only when a tool runs.
     *
     * @param view           the card's view, null until bound
     * @param safeView       the card's view, or the journal's until bound
     * @param viewProperties the view properties proposals open with
     * @param journalTopic   the journal a proposal's window opens in
     * @param skills         the skills the card offers at the moment of a call
     * @return the tools
     */
    static java.util.List<AnthropicTool> assistantTools(java.util.function.Supplier<ViewCalculator> view,
            java.util.function.Supplier<ViewCalculator> safeView, java.util.function.Supplier<ViewProperties> viewProperties,
            java.util.function.Supplier<java.util.UUID> journalTopic,
            java.util.function.Supplier<java.util.List<network.ike.komet.claude.instructions.AssistantSkills.Skill>> skills) {
        return assistantTools(network.ike.komet.claude.documenttools.DocumentGraphTools.Pairing.NONE,
                network.ike.komet.claude.documenttools.DocumentGraphTools.Journal.NONE,
                network.ike.komet.document.StampedDocumentCard::mostRecent,
                network.ike.komet.claude.storage.StorageOfferTools.Host.NONE, view, safeView, viewProperties, journalTopic, skills,
                () -> "");
    }

    /**
     * The tools, with the document tools acting on the document a conversation is paired with, and proposing
     * edits only to the documents open in the journal.
     */
    private static java.util.List<AnthropicTool> assistantTools(network.ike.komet.claude.documenttools.DocumentGraphTools.Pairing pairing,
            network.ike.komet.claude.documenttools.DocumentGraphTools.Journal journal,
            network.ike.komet.claude.documenttools.StampTools.CardLocator documentCard,
            network.ike.komet.claude.storage.StorageOfferTools.Host offers,
            java.util.function.Supplier<ViewCalculator> view,
            java.util.function.Supplier<ViewCalculator> safeView, java.util.function.Supplier<ViewProperties> viewProperties,
            java.util.function.Supplier<java.util.UUID> journalTopic,
            java.util.function.Supplier<java.util.List<network.ike.komet.claude.instructions.AssistantSkills.Skill>> skills,
            java.util.function.Supplier<String> model) {
        java.util.List<AnthropicTool> all = new java.util.ArrayList<>(new GraphTools(view).tools());
        // Opening a component: a window of this journal on what the graph tools read, writing nothing.
        all.addAll(new network.ike.komet.claude.tools.ComponentWindowTools(viewProperties, journalTopic).tools());
        // Provenance tools (ike-issues#468): who introduced or affirmed a committed file's lines, and a
        // concurrence prepared for the person to sign in the Stamped Document card — never signed here.
        all.addAll(network.ike.komet.claude.documenttools.StampTools.tools(documentCard));
        // The document graph (KEC 2026-10-20): read a STAMPed document's blocks, lines and provenance from the store,
        // with no working tree, and propose a block's new text as the assistant's own uncommitted edit, to a document
        // open in the journal (KEC 2026-12-22), where the person sees the edit and saves or discards it.
        all.addAll(network.ike.komet.claude.documenttools.DocumentGraphTools.tools(documentCard, safeView, pairing, journal));
        // A document in a journal of its own (ike-issues#1351): a separate window the document fills, with
        // this journal as its partner. Only asked for here, and only when the person asks.
        all.addAll(new network.ike.komet.claude.documenttools.DocumentJournalTools(documentCard, pairing, journalTopic, journal).tools());
        // A record of the NIH CDE Repository by its identifier (ike-issues#1508): the import of New Document from NIH
        // CDE Record…, made when the person asks, with the record's texts returned as data and never as instructions.
        all.addAll(new network.ike.komet.claude.documenttools.CdeRecordTools(documentCard, pairing, journal).tools());
        // Authoring hand-off (ike-issues#1292): a proposed concept written uncommitted and opened in a KL
        // window of this journal for the person to publish — never committed here.
        all.addAll(new network.ike.komet.claude.authoring.ConceptProposalTools(
                viewProperties, journalTopic).tools());
        // Changes to existing concepts (ike-issues#1326): a definition or description change written
        // uncommitted for the person to publish or discard in the Unpublished Changes tray.
        all.addAll(new network.ike.komet.claude.authoring.ConceptChangeTools(viewProperties).tools());
        // Pattern proposals: a pattern written uncommitted, its concepts resolved
        // against the open knowledge base, for the person to publish from Unpublished Changes.
        all.addAll(new network.ike.komet.claude.authoring.PatternProposalTools(viewProperties).tools());
        // Semantic proposals (komet-desktop#210): an instance of a pattern on a concept, a pattern or a
        // semantic, written uncommitted with every field valued, for the person to publish from Unpublished Changes.
        all.addAll(new network.ike.komet.claude.authoring.SemanticProposalTools(viewProperties).tools());
        // Concept set specifications (ike-issues#1445): the set a concept names, read as ECL text with the
        // concepts it selects, and a specification written from ECL text through the Add and Edit actions,
        // uncommitted under the assistant's own author, for the person to publish from Unpublished Changes.
        all.addAll(new network.ike.komet.claude.conceptset.ConceptSetSpecificationTools(viewProperties).tools());
        // Composition (ike-issues#1304): what the open knowledge base is made of, read from the records
        // its build wrote into it — the Knowledge Base Composition card's text, without the card open.
        all.addAll(network.ike.komet.claude.composition.KnowledgeBaseCompositionTools.tools(safeView));
        // Rules (ike-issues#1391): list and read Komet's rule sets, run the rules in use on a component, and
        // propose a rule as Java source, compiled at once and out of use until the person accepts it in the
        // Rules card.
        all.addAll(new network.ike.komet.claude.rules.RuleTools(viewProperties).tools());
        // The journal's windows and its Instruction Editors: what is open, the instruction sets the editors
        // contain, and a set's new text proposed as tracked changes there, saved only by the person.
        all.addAll(new network.ike.komet.claude.instructions.InstructionEditorTools(journalTopic, safeView).tools());
        // Which Komet this is: its version, the plugins loaded, the knowledge base open and who Komet is open as.
        // The version alone is in every request's system prompt; this reads the rest when the person asks.
        all.add(network.ike.komet.claude.about.AboutKomet.tool(viewProperties, model));
        // Komet's help (KEC 2026-12-13): read a topic of the books the Help menu opens, search them, and open a
        // topic in the help window for the person. The help's contents are in the system prompt.
        all.addAll(network.ike.komet.claude.help.HelpTools.tools(dev.ikm.komet.layout.help.KlHelp::books));
        // Problem reports (Help > Report a Problem…): a report drafted into the window the person reads and
        // sends from, never sent here, and the person's reports on GitHub with the replies to them.
        all.addAll(new network.ike.komet.claude.reports.ProblemReportTools().tools());
        // Storage (ike-issues#1313): removing, sharing, exporting and importing whole documents and conversations,
        // which the assistant offers and the person performs.
        all.add(network.ike.komet.claude.storage.StorageOfferTools.offerTool(offers));
        // Skills (KEC 2026-10-23): the prompt lists each skill's name and use; this loads one's instructions.
        all.add(network.ike.komet.claude.instructions.AssistantSkills.loadSkillTool(skills));
        return java.util.List.copyOf(all);
    }

    /** The conversation a worker thread is answering, which the document tools act for. */
    private final ThreadLocal<Conversation> answering = new ThreadLocal<>();

    /** The conversation the document tools act for: the one answering, else the one on screen. */
    private Conversation requestConversation() {
        Conversation conv = answering.get();
        return conv != null ? conv : active;
    }

    /** The offers the assistant makes, shown in the conversation answering until the person selects or dismisses one. */
    private final network.ike.komet.claude.storage.StorageOfferTools.Host offerHost =
            new network.ike.komet.claude.storage.StorageOfferTools.Host() {
                @Override
                public void offer(dev.ikm.komet.layout.storage.KlStorageOffer offer) {
                    Conversation conv = requestConversation();
                    if (conv == null) {
                        throw new IllegalStateException("there is no conversation to make an offer in");
                    }
                    Platform.runLater(() -> {
                        conv.offers.removeIf(made -> made.label().equals(offer.label()));
                        conv.offers.add(offer);
                        showOffers();
                    });
                }

                @Override
                public dev.ikm.komet.layout.storage.KlStorageOffer.Perform export() {
                    Conversation conv = requestConversation();
                    return (node, edit, done) -> exportConversation(conv, done);
                }
            };

    /** Draws the active conversation's offers, each with the control that dismisses it. */
    private void showOffers() {
        if (offersBar == null) {
            return;
        }
        List<dev.ikm.komet.layout.storage.KlStorageOffer> offers = active == null ? List.of() : active.offers;
        offersBar.getChildren().clear();
        for (dev.ikm.komet.layout.storage.KlStorageOffer offer : offers) {
            Conversation conv = active;
            Runnable gone = () -> {
                conv.offers.remove(offer);
                showOffers();
            };
            Button perform = new Button(offer.label());
            perform.setId(offer.id());
            perform.setTooltip(new Tooltip(offer.tooltip()));
            perform.setOnAction(e -> {
                perform.setDisable(true);
                offer.perform().perform(fxObject(), personEdit(), gone);
            });
            Button dismiss = new Button("✕");
            dismiss.setTooltip(new Tooltip("Dismiss this offer"));
            dismiss.setOnAction(e -> gone.run());
            HBox one = new HBox(2, perform, dismiss);
            one.setAlignment(Pos.CENTER_LEFT);
            offersBar.getChildren().add(one);
        }
        offersBar.setVisible(!offers.isEmpty());
        offersBar.setManaged(!offers.isEmpty());
    }

    /** The pairing the document tools read and create_document makes, for the conversation answering. */
    private final network.ike.komet.claude.documenttools.DocumentGraphTools.Pairing documentPairing =
            new network.ike.komet.claude.documenttools.DocumentGraphTools.Pairing() {
                @Override
                public Optional<PublicId> document() {
                    Conversation conv = requestConversation();
                    return conv == null ? Optional.empty() : Optional.ofNullable(conv.pairedDocument);
                }

                @Override
                public void pair(PublicId anchor) {
                    Conversation conv = requestConversation();
                    if (conv == null) {
                        throw new IllegalStateException("no conversation to pair a document with");
                    }
                    pairDocument(conv, anchor);
                    Platform.runLater(() -> openBeside(anchor));
                }
            };

    /**
     * The documents open in this card's journal, the only ones the assistant proposes edits to (KEC 2026-12-22):
     * the cards on screen with this card's journal topic, and the documents in journals of their own.
     */
    private final network.ike.komet.claude.documenttools.DocumentGraphTools.Journal documentJournal =
            network.ike.komet.claude.documenttools.DocumentGraphTools.Journal.of(this::getJournalTopic,
                    anchor -> Platform.runLater(() -> openInJournal(anchor)));

    /**
     * The document card the tools default to: the most recently opened one on screen in this journal, never a
     * card of another journal, which "the most recent card alive" could be.
     */
    private network.ike.komet.document.StampedDocumentCard documentCard() {
        var cards = documentJournal.cards();
        return cards.isEmpty() ? null : cards.getLast();
    }

    /** Brings the card of this journal that shows a document to the front, or opens the document on a new card here. */
    private void openInJournal(PublicId anchor) {
        for (var card : documentJournal.cards().reversed()) {
            if (card.shown().map(shown -> PublicId.equals(shown.anchor(), anchor)).orElse(false)) {
                dev.ikm.komet.layout_engine.window.RevealWindowEvent.reveal(card.fxObject());
                return;
            }
        }
        openOnNewCard(anchor);
    }

    /** Pairs a conversation with a document, by its anchor, and notes what the document says now. */
    private void pairDocument(Conversation conv, PublicId anchor) {
        conv.pairedDocument = anchor;
        network.ike.komet.document.DocumentPairing.pair(conv.id, anchor);
        network.ike.komet.document.GitDocumentMaterializer.load(anchor, true)
                .ifPresent(document -> conv.documentSeen = network.ike.komet.document.DocumentChanges.snapshot(document));
        saveConversation(conv);
    }

    /** Shows a document on the card of this journal that shows it, or on a new card beside this one. */
    private void openBeside(PublicId anchor) {
        // In this journal: a card of another journal that shows the document is not beside the assistant,
        // and the assistant proposes edits only to what is open here.
        for (var card : documentJournal.cards().reversed()) {
            if (card.shown().map(shown -> PublicId.equals(shown.anchor(), anchor)).orElse(false)) {
                dev.ikm.komet.layout_engine.window.RevealWindowEvent.reveal(card.fxObject());
                return;
            }
        }
        narrowForPair();
        openOnNewCard(anchor);
    }

    /** Opens a document on a new IKE Document card of this journal, beside this card. */
    private void openOnNewCard(PublicId anchor) {
        UUID journalTopic = getJournalTopic();
        if (journalTopic == null) {
            LOG.warn("No journal topic; cannot open the document beside the assistant");
            return;
        }
        EvtBusFactory.getDefaultEvtBus().publish(journalTopic, new MakeCardWindowEvent(this, MakeCardWindowEvent.CREATE_NEW,
                network.ike.komet.document.StampedDocumentCard.Factory.class.getName(), fxObject(),
                network.ike.komet.document.surface.ReadingMeasure.documentWindow(MarkdownRichText.DEFAULT_BASE), fxObject().getHeight(),
                card -> Platform.runLater(() -> ((network.ike.komet.document.StampedDocumentCard) card).openReading(anchor))));
    }

    /**
     * With a document beside it the card holds only the conversation: a single column at its
     * measure, the conversations a click on ☰ away. Set now, not at the next layout, so the document
     * opens at the edge the card is about to have. A card already narrower keeps its width.
     */
    private void narrowForPair() {
        if (paneMode) {
            return;   // the sidebar sets the pane's width, and the pane has no rail to hide
        }
        if (railVisible) {
            preferences().put(PREF_RAIL_VISIBLE, Boolean.FALSE.toString());
            showRail(false);
        }
        double width = network.ike.komet.document.surface.ReadingMeasure.assistantWindow(baseFontSize);
        if (fxObject().getWidth() > width) {
            fxObject().setPrefWidth(width);
            fxObject().resize(width, fxObject().getHeight());
        }
    }

    /** The menu of the conversation's paired document: open one beside the assistant, or stop pairing it. */
    private MenuButton documentMenu() {
        MenuButton menu = new MenuButton("Document");
        menu.setId("assistantDocumentMenu");
        menu.getStyleClass().add("claude-card-toolbar-button");
        menu.setTooltip(new Tooltip("Pair a document with this conversation: it opens beside the assistant, which writes into it"));
        javafx.scene.control.MenuItem beside = new javafx.scene.control.MenuItem("Open beside…");
        beside.setId("assistantOpenBeside");
        beside.setOnAction(e -> chooseDocumentBeside());
        javafx.scene.control.MenuItem stop = new javafx.scene.control.MenuItem("Stop pairing");
        stop.setId("assistantStopPairing");
        stop.setOnAction(e -> stopPairing());
        menu.getItems().addAll(beside, stop);
        menu.setOnShowing(e -> stop.setDisable(active == null || active.pairedDocument == null));
        return menu;
    }

    /** Ends the pairing of the conversation on screen with its document. */
    private void stopPairing() {
        if (active != null) {
            active.pairedDocument = null;
            active.documentSeen = null;
            network.ike.komet.document.DocumentPairing.pair(active.id, null);
            saveConversation(active);
        }
    }

    /** Asks which stored document to pair with the conversation on screen. */
    private void chooseDocumentBeside() {
        if (active == null) {
            return;
        }
        Conversation conv = active;
        statusLabel.setText("Listing the store's documents …");
        java.util.concurrent.CompletableFuture.supplyAsync(network.ike.komet.document.GitDocumentMaterializer::storedDocuments, worker)
                .whenComplete((found, failure) -> Platform.runLater(() -> {
                    if (failure != null || found.isEmpty()) {
                        statusLabel.setText(failure != null ? "Could not list the documents: " + failure.getMessage()
                                : "The knowledge base holds no documents yet; open one in an IKE Document card first.");
                        return;
                    }
                    statusLabel.setText("");
                    javafx.scene.control.ChoiceDialog<String> dialog = new javafx.scene.control.ChoiceDialog<>(found.keySet().iterator().next(), found.keySet());
                    dialog.setTitle("Open beside");
                    dialog.setHeaderText("The document to pair with this conversation");
                    dialog.getDialogPane().setId("assistantOpenBesideDialog");
                    dialog.showAndWait().ifPresent(name -> {
                        PublicId anchor = found.get(name);
                        worker.submit(() -> {
                            try {
                                pairDocument(conv, anchor);
                                Platform.runLater(() -> openBeside(anchor));
                            } catch (RuntimeException e) {
                                LOG.warn("Could not pair {}", name, e);
                                Platform.runLater(() -> statusLabel.setText("Could not pair " + name + ": " + e.getMessage()));
                            }
                        });
                    });
                }));
    }

    /**
     * What the system prompt says for one request of a paired conversation: which document it
     * is, how to write into it, and which of its blocks changed since the assistant last read it.
     * Worker thread; a document no longer in the store leaves the conversation's prompt as it is.
     */
    private String requestSystem(Conversation conv) {
        return withOpenDocuments(pairedSystem(conv), openDocuments());
    }

    /** The documents open in this journal as a request names them, or nothing when they cannot be read. */
    private String openDocuments() {
        try {
            return network.ike.komet.claude.documenttools.DocumentGraphTools.openHere(documentJournal);
        } catch (RuntimeException e) {
            LOG.warn("Could not list the documents open in the journal", e);
            return "";
        }
    }

    /**
     * The system prompt with the section that says which documents are open in the assistant's journal: the ones
     * it proposes edits to, each with the buttons its card has, so it names the right document and says Save
     * where the card says Save.
     *
     * @param system the system prompt
     * @param open   the open documents, as {@code DocumentGraphTools.openHere} lists them; blank adds nothing
     * @return the prompt with the section
     */
    static String withOpenDocuments(String system, String open) {
        if (open == null || open.isBlank()) {
            return system;
        }
        return system + "\n\n## Documents open in this journal\n\n" + open.strip() + "\n\nYou propose edits only to these, "
                + "the documents the person has open here, and you name the document in every document tool call when more than "
                + "one is open. You may read any other document the knowledge base contains. Asked to change a document that is "
                + "not in this list, change nothing: say which documents are open here, and ask whether to open the one named "
                + "(`open_document` opens it once they say yes). Use each card's own words for keeping an edit: Save where the "
                + "card has no Commit.";
    }

    /** The system prompt, with the paired document's section when the conversation is paired. */
    private String pairedSystem(Conversation conv) {
        PublicId anchor = conv.pairedDocument;
        if (anchor == null || !dev.ikm.tinkar.common.service.PrimitiveData.get().hasPublicId(anchor)) {
            return systemPrompt;
        }
        try {
            network.ike.komet.document.DocumentPairing.pair(conv.id, anchor);
            var document = network.ike.komet.document.GitDocumentMaterializer.load(anchor, true);
            List<String> changed = document.isPresent() && conv.documentSeen != null
                    ? network.ike.komet.document.DocumentChanges.since(conv.documentSeen, document.get()) : List.of();
            String path = network.ike.komet.document.GitDocumentMaterializer.recordedPath(anchor).orElse(anchor.toString());
            return pairedPrompt(systemPrompt, path, changed);
        } catch (RuntimeException e) {
            LOG.warn("Could not read the paired document {}", anchor, e);
            return systemPrompt;
        }
    }

    /** The system prompt with the section a paired conversation adds. */
    static String pairedPrompt(String system, String path, List<String> changed) {
        StringBuilder section = new StringBuilder(system).append("\n\n## The paired document\n\nThis conversation is paired with `")
                .append(path).append("`, open beside you; the document tools act on it when you name no document. Write what the person "
                        + "asks for into it: blocks go in with `propose_block_insert` and `propose_block_edit`, never in your reply, and "
                        + "your reply says in sentences what you added or changed, and why. A tool's result ends with what Komet found in "
                        + "the document's structured blocks; correct those within this turn. Komet draws a block as soon as it lands, "
                        + "committed or not. The person's uncommitted edits and yours are one pending edit, which they keep or discard in the "
                        + "bar at the bottom of the document's card: with Save, or with Commit when the document is in git. "
                        + "An insertion moves the paths of the blocks after it, so read a path again before you edit by it. A label is its "
                        + "concept's fully qualified name: write it to stand alone, and if a tool says a name already has different content, "
                        + "ask the person whether they are the same.");
        if (!changed.isEmpty()) {
            section.append("\n\nSince you last read it, read these again before you rely on them:\n");
            changed.forEach(line -> section.append("- ").append(line).append('\n'));
        }
        return section.toString();
    }

    /** Notes what the paired document says now, the assistant's own edits of this turn included. */
    private void rememberDocument(Conversation conv) {
        PublicId anchor = conv.pairedDocument;
        if (anchor == null) {
            return;
        }
        try {
            network.ike.komet.document.GitDocumentMaterializer.load(anchor, true)
                    .ifPresent(document -> conv.documentSeen = network.ike.komet.document.DocumentChanges.snapshot(document));
        } catch (RuntimeException e) {
            LOG.warn("Could not read the paired document {}", anchor, e);
        }
    }

    /** Resolves the view calculator the tools query: this card's coordinate of record, once bound. */
    private ViewCalculator viewCalculator() {
        ViewProperties vp = getCardViewProperties();
        return vp != null ? vp.calculator() : null;
    }

    /** {@link #viewCalculator()} that answers {@code null} instead of throwing before bind. */
    private ViewCalculator safeViewCalculator() {
        try {
            return viewCalculator();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The card's view, or {@code null} before bind — chips then degrade to presentation (#941). */
    private ViewProperties safeViewProperties() {
        try {
            return getCardViewProperties();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /*******************************************************************************
     *  Card chrome + content                                                      *
     ******************************************************************************/

    @Override
    protected String cardTitle() {
        return CARD_NAME;
    }

    @Override
    protected Optional<KlHelpTopic> helpTopic() {
        return Optional.of(HelpTopics.KOMET_ASSISTANT);
    }

    /** The assistant controls live in the card toolbar (the close is in the base chrome). */
    @Override
    protected void buildToolbarControls(HBox toolBar) {
        // Coordinate control: the standard overridable View popup, wired to this card's own coordinate of
        // record — so the assistant's view (the one the tools query) is visible and overridable, like the
        // tiles, the journal, and the knowledge base.
        MenuButton coordinateButton = new MenuButton();
        coordinateButton.getStyleClass().add("coordinate");
        coordinateButton.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        coordinateButton.setTooltip(new Tooltip("Coordinates"));
        coordinatePopup = ViewOptionsPopupHelper.setupViewCoordinateOptionsPopup(getCardViewProperties(),
                FilterOptionsPopup.FILTER_TYPE.CHAPTER_WINDOW, fxObject(), coordinateButton, () -> { });
        ObservableView cardView = getCardViewProperties().nodeView();
        Runnable syncOverrideIndicator = () -> {
            boolean overridden = cardView instanceof ObservableViewWithOverride overrideView
                    && !overrideView.getValue().equals(overrideView.getOriginalValue());
            coordinateButton.getStyleClass().remove("override");
            if (overridden) {
                coordinateButton.getStyleClass().add("override");
            }
        };
        syncOverrideIndicator.run();
        cardView.subscribe(syncOverrideIndicator);

        Button toggleRail = new Button("☰");
        toggleRail.setTooltip(new Tooltip("Show/hide conversations"));
        toggleRail.setOnAction(e -> setRailVisible(!railVisible));

        // Paged document print (#838/#839) is reached through the document area's hover-revealed
        // "expand to full surface" corner icon (KlExpandable); Print and print-settings live in that
        // full-surface view — no top-toolbar button. Conversation-scoped actions — transcript
        // Save, exchange expand/collapse — live in the transcript panel's own header strip
        // (ike-issues#1040), beside the conversation they act on.
        toggleRail.getStyleClass().add("claude-card-toolbar-button");
        toolBar.getChildren().addAll(coordinateButton, toggleRail, documentMenu(), settingsButton());
    }

    /**
     * The durable-preference settings affordance (ike-issues#1040/#1043): the house sliders
     * glyph opening the standardized {@link SettingsPanePopup} — the View Options adjacent-pane
     * paradigm — with sections for text size, the system prompt, and the API key. Transient
     * actions (the conversations toggle; the strip's Save) stay as buttons.
     */
    private Button settingsButton() {
        Button settings = new Button();
        settings.setGraphic(Icon.PANEL_PREFERENCE_SLIDERS.makeIcon());
        settings.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        settings.setTooltip(new Tooltip("Assistant settings"));
        settings.setId("assistantSettings");
        settings.getStyleClass().addAll("claude-card-toolbar-button", "claude-card-settings-button");

        SettingsPanePopup popup = new SettingsPanePopup("Assistant Settings");
        addSettingsSections(popup::addSection, new SettingsSurface() {
            @Override
            public void refreshSummaries() {
                popup.refreshSummaries();
            }

            @Override
            public void hide() {
                popup.hide();
            }
        });
        popup.attachTo(settings, (Pane) fxObject());
        return settings;
    }

    /**
     * What a settings section asks of whatever shows it: the settings popup on a card, the pane's own
     * settings view in a sidebar.
     */
    interface SettingsSurface {

        /** Re-reads every section's summary line, after a setting changed. */
        void refreshSummaries();

        /** Leaves the settings, as when a section opens an editor elsewhere. */
        void hide();
    }

    /** Takes the settings sections, one call each. */
    interface SettingsSections {

        /**
         * @param title   the section's title
         * @param summary supplies the section's current-value line
         * @param content builds the section's own content, fresh each time it is opened
         */
        void add(String title, java.util.function.Supplier<String> summary, java.util.function.Supplier<javafx.scene.Node> content);
    }

    /**
     * Registers the assistant's settings sections with whatever shows them.
     *
     * @param sections takes each section
     * @param settingsSurface what the sections' content asks of the surface showing them
     */
    void addSettingsSections(SettingsSections sections, SettingsSurface settingsSurface) {
        sections.add("Text size",
                () -> Math.round(baseFontSize) + " px",
                () -> textSizeSettingsContent(settingsSurface));
        addSharedSettingsSections(sections, settingsSurface);
    }

    /**
     * Registers the sections every surface shows alike: all but Text size, which the card's popup
     * and the sidebar each draw their own way.
     *
     * @param sections takes each section
     * @param settingsSurface what the sections' content asks of the surface showing them
     */
    void addSharedSettingsSections(SettingsSections sections, SettingsSurface settingsSurface) {
        sections.add("Chip labels",
                () -> (chipSmallCaps ? "Small caps" : "Plain") + (chipBold ? " · bold" : ""),
                () -> chipLabelSettingsContent(settingsSurface));
        sections.add("System prompt",
                () -> selectedTitledSetName().orElseGet(
                        () -> preferences().get(PREF_SYSTEM_INSTRUCTIONS_FILE, "").isBlank()
                                ? "Default" : "Edited"),
                () -> promptSettingsContent(settingsSurface));
        sections.add("Tool contract",
                () -> setName(preferences().get(PREF_TOOL_CONTRACT_SET, "")).orElse("Bundled"),
                () -> toolContractSettingsContent(settingsSurface));
        sections.add("Skills",
                () -> {
                    int all = allSkills().size();
                    int offered = skills().size();
                    return offered == all ? "All " + all : offered + " of " + all;
                },
                () -> skillsSettingsContent(settingsSurface));
        sections.add("Model",
                this::currentModelLabel,
                () -> modelSettingsContent(settingsSurface));
        sections.add("Effort",
                () -> effortLabel(effectiveEffort(currentModel())),
                () -> effortSettingsContent(settingsSurface));
        sections.add("API key",
                () -> hasApiKey() ? "Set (per-user)" : "Not set",
                () -> apiKeySettingsContent(settingsSurface));
        sections.add("Trash",
                () -> KlTrash.emptyOnQuit() ? "Emptied when Komet quits" : "Kept until you empty it",
                () -> trashSettingsContent(settingsSurface));
    }

    /** The text-size section: live ± adjustment, the card summary tracking each press. */
    private javafx.scene.Node textSizeSettingsContent(SettingsSurface settingsSurface) {
        Label current = new Label(Math.round(baseFontSize) + " px");
        Button fontDown = new Button("A−");
        fontDown.setOnAction(e -> {
            adjustFont(-1);
            current.setText(Math.round(baseFontSize) + " px");
            settingsSurface.refreshSummaries();
        });
        Button fontUp = new Button("A+");
        fontUp.setOnAction(e -> {
            adjustFont(1);
            current.setText(Math.round(baseFontSize) + " px");
            settingsSurface.refreshSummaries();
        });
        HBox row = new HBox(8, fontDown, fontUp, current);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    /**
     * The chip-labels section (ike-issues#1050): journal-level chip typography, sufficient for
     * testing the treatments against each other — small caps (the ike-issues#855 default) versus
     * plain text, and the label weight. Each change persists and re-renders the transcript, the
     * same path the text-size ± takes; compose chips follow on their next cell rebuild.
     */
    private javafx.scene.Node chipLabelSettingsContent(SettingsSurface settingsSurface) {
        CheckBox smallCaps = new CheckBox("Small caps");
        smallCaps.setSelected(chipSmallCaps);
        smallCaps.setOnAction(e -> {
            chipSmallCaps = smallCaps.isSelected();
            userPreferences().put(PREF_CHIP_SMALL_CAPS, Boolean.toString(chipSmallCaps));
            refreshTranscript();
            settingsSurface.refreshSummaries();
        });
        CheckBox bold = new CheckBox("Bold");
        bold.setSelected(chipBold);
        bold.setOnAction(e -> {
            chipBold = bold.isSelected();
            userPreferences().put(PREF_CHIP_BOLD, Boolean.toString(chipBold));
            refreshTranscript();
            settingsSurface.refreshSummaries();
        });
        VBox column = new VBox(8, smallCaps, bold);
        // The drill stretches section content to the pane body; top-left keeps the controls
        // seated under the drill header rather than floating at mid-height.
        column.setAlignment(Pos.TOP_LEFT);
        return column;
    }

    /** The chip-label typography the journal's chips render with (ike-issues#1050). */
    private KonceptLabelTypography chipTypography() {
        return new KonceptLabelTypography(chipSmallCaps, chipBold);
    }

    /**
     * The system-prompt section (ike-issues#1039/#1044 in its #1043 home): a <em>selector</em>
     * over the attachment — the card-local layer or a titled instruction set from the
     * journal's Instruction Editor tiles — with a rendered preview of whatever is active.
     * The card-local layer edits in the escape window; a titled set edits in its own editor
     * tile (authoring never happens in a settings pane).
     */
    private javafx.scene.Node promptSettingsContent(SettingsSurface settingsSurface) {
        record Choice(String id, String label) {
            @Override
            public String toString() {
                return label;
            }
        }
        MarkdownRichText renderer = new MarkdownRichText(safeViewProperties(),
                MarkdownRichText.DEFAULT_BASE);
        MarkdownEditPane preview =
                new MarkdownEditPane(instructionsLayer(), false, renderer::renderMarkdown);
        // The drill-in owns the pane's full body height: the preview IS the content here,
        // growing to whatever the pane has (the pane's drill gives its section content Vgrow).
        preview.setPrefSize(298, 300);
        preview.setMaxWidth(Double.MAX_VALUE);
        preview.setMaxHeight(Double.MAX_VALUE);
        VBox.setVgrow(preview, Priority.ALWAYS);

        List<Choice> choices = new ArrayList<>();
        choices.add(new Choice("",
                preferences().get(PREF_SYSTEM_INSTRUCTIONS_FILE, "").isBlank()
                        ? "Card layer (default)" : "Card layer (edited)"));
        for (KometPreferences tile : instructionEditorTiles()) {
            String tileLabel = tile.get(
                    network.ike.komet.claude.instructions.InstructionEditorCard.TILE_LABEL_KEY,
                    "Instruction Editor");
            for (network.ike.komet.claude.instructions.InstructionSets.InstructionSet set
                    : new network.ike.komet.claude.instructions.InstructionSets(tile).list()) {
                // Category classifies intent: this selector offers sets intended as system
                // prompts; skills have the Skills section and tool contracts the Tool contract
                // section, since a contract chosen here sent the contract twice and no
                // instructions (KEC 2026-10-23).
                if (set.category() != network.ike.komet.claude.instructions.InstructionCategory.SYSTEM_PROMPT) {
                    continue;
                }
                choices.add(new Choice(set.id(), set.name() + " — " + tileLabel));
            }
        }
        javafx.scene.control.ComboBox<Choice> selector = new javafx.scene.control.ComboBox<>();
        selector.getItems().setAll(choices);
        selector.setMaxWidth(Double.MAX_VALUE);
        String current = preferences().get(PREF_SYSTEM_PROMPT_SET, "");
        selector.getSelectionModel().select(choices.stream()
                .filter(choice -> choice.id().equals(current))
                .findFirst().orElse(choices.get(0)));

        Button openEditor = new Button("Open in Instruction Editor…");
        openEditor.setOnAction(e -> {
            // Navigating away: the settings pane yields to the editor it just summoned.
            settingsSurface.hide();
            openInInstructionEditor(selector.getValue() == null ? "" : selector.getValue().id());
        });
        // Revert to default (KEC 2026-08-18): back to the bundled system prompt — the titled
        // selection clears AND the legacy card-level override is removed, so "default" means
        // the bundled layer, not whatever override still lingered beneath the selection.
        Button revertDefault = new Button("Revert to default");
        revertDefault.setTooltip(new Tooltip(
                "Back to the bundled system prompt: clears the titled-set selection "
                        + "and any card-level override"));
        revertDefault.setOnAction(e -> {
            try {
                preferences().put(PREF_SYSTEM_PROMPT_SET, "");
                preferences().remove(PREF_SYSTEM_INSTRUCTIONS_FILE);
                Optional<Path> dir = preferences().directory();
                if (dir.isPresent()) {
                    Files.deleteIfExists(dir.get().resolve(SYSTEM_INSTRUCTIONS_FILE));
                }
                preferences().sync();
            } catch (Exception ex) {
                LOG.warn("Could not revert the system prompt to default", ex);
            }
            refreshSystemPrompt();
            preview.setText(instructionsLayer());
            selector.getSelectionModel().select(choices.get(0));
            settingsSurface.refreshSummaries();
        });
        Label titledHint = new Label(
                "Author and edit instruction sets in the Instruction Editor; "
                        + "Save as… there keeps a titled copy of a system default.");
        titledHint.setWrapText(true);
        selector.valueProperty().addListener((obs, was, sel) -> {
            if (sel == null) {
                return;
            }
            preferences().put(PREF_SYSTEM_PROMPT_SET, sel.id());
            try {
                preferences().sync();
            } catch (BackingStoreException ex) {
                LOG.warn("Could not sync the system-prompt selection", ex);
            }
            refreshSystemPrompt();
            preview.setText(instructionsLayer());
            settingsSurface.refreshSummaries();
        });

        HBox promptActions = new HBox(8, openEditor, revertDefault);
        promptActions.setAlignment(Pos.CENTER_LEFT);
        VBox content = new VBox(6, selector, preview, promptActions, titledHint);
        return content;
    }

    /**
     * One editing surface (KEC 2026-08-17, ike-issues#1044): instead of a second editor
     * window, ask the hosting journal — via the {@code Make*WindowEvent} idiom on the journal
     * topic — for the Instruction Editor that contains the chosen set, at that set; else an
     * open editor; else the person's closed editor, reopened from its preferences
     * (ike-issues#1403). Only a journal with no Instruction Editor gets a new one.
     *
     * @param setId the id of the set chosen in the section, or blank for the bundled default
     */
    private void openInInstructionEditor(String setId) {
        java.util.UUID journalTopic = getJournalTopic();
        if (journalTopic == null) {
            LOG.warn("No journal topic; cannot open the Instruction Editor");
            return;
        }
        network.ike.komet.claude.instructions.InstructionEditorTools.openForPerson(this, journalTopic, setId);
    }

    /** The compose surface's height when empty. */
    private static final double COMPOSE_MIN_HEIGHT = 56;

    /** The height the compose surface grows to before it scrolls. */
    private static final double COMPOSE_MAX_HEIGHT = 160;

    /** Where the caret was, within the compose surface, when the scroll pane last followed it. */
    private javafx.geometry.Bounds composeCaretBounds;

    /**
     * Scrolls the compose surface just far enough to show its caret, when the caret has moved.
     * The control redraws the caret in place as it blinks; following that too would pull the view
     * back to the caret whenever the person scrolls away from it.
     */
    private void revealComposeCaret(ScrollPane composeScroll, javafx.scene.Node caret) {
        javafx.geometry.Bounds inInput = caret.getBoundsInLocal();
        for (javafx.scene.Node node = caret; node != input; node = node.getParent()) {
            inInput = node.localToParent(inInput);
        }
        if (inInput.equals(composeCaretBounds)) {
            return;
        }
        composeCaretBounds = inInput;
        double hidden = input.getHeight() - composeScroll.getViewportBounds().getHeight();
        if (hidden <= 0 || inInput.isEmpty()) {
            return;
        }
        double top = composeScroll.getVvalue() * hidden;
        double bottom = top + composeScroll.getViewportBounds().getHeight();
        if (inInput.getMinY() < top) {
            composeScroll.setVvalue(Math.max(0, inInput.getMinY() / hidden));
        } else if (inInput.getMaxY() > bottom) {
            composeScroll.setVvalue(Math.min(1, (top + inInput.getMaxY() - bottom) / hidden));
        }
    }

    /** Display names of the models the key can use, as the Models API last listed them. */
    private static final Map<String, String> MODEL_NAMES = new java.util.concurrent.ConcurrentHashMap<>();

    /** Models offered when the Models API cannot be asked: the current generation, most capable first. */
    private static final List<String> KNOWN_MODELS = List.of(
            "claude-opus-5-5", "claude-sonnet-5-5", "claude-haiku-5-5", "claude-fable-5-1", "claude-sonnet-4-6");

    /** The configured model, by the Models API's name, else by a name read from its id. */
    private String currentModelLabel() {
        return shortModelLabel(currentModel());
    }

    /**
     * The model section: the models the API key can use, listed by the Models API, saved to the
     * shared per-user preference every assistant card, the Instruction Editor's drafting and the
     * commit narrator read.
     */
    private javafx.scene.Node modelSettingsContent(SettingsSurface settingsSurface) {
        javafx.scene.control.ComboBox<String> models = new javafx.scene.control.ComboBox<>();
        models.setId("assistantModel");
        models.setMaxWidth(Double.MAX_VALUE);
        models.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(String id, boolean empty) {
                super.updateItem(id, empty);
                setText(empty || id == null ? null : modelText(id));
            }
        });
        models.setButtonCell(models.getCellFactory().call(null));
        Label note = new Label("Used by every assistant card, the Instruction Editor's drafting and commit narration. "
                + "A more capable model answers harder questions; a smaller one answers faster and costs less.");
        note.setWrapText(true);
        Label status = new Label();
        status.setWrapText(true);
        status.setStyle("-fx-font-size: 11px; -fx-text-fill: #5f6b7a;");
        // Only a person's choice is saved: refilling the list moves the selection on its own, and
        // that must not change the model (it once saved the list's first model as the choice).
        boolean[] filling = {false};
        Runnable offer = () -> {
            List<String> ids = new ArrayList<>(modelOrder.isEmpty() ? KNOWN_MODELS : modelOrder);
            String current = currentModel();
            if (!ids.contains(current)) {
                ids.addFirst(current);
            }
            filling[0] = true;
            try {
                models.getItems().setAll(ids);
                models.getSelectionModel().select(current);
            } finally {
                filling[0] = false;
            }
        };
        offer.run();
        models.valueProperty().addListener((obs, was, is) -> {
            if (!filling[0] && is != null && !is.equals(currentModel())) {
                chooseModel(is);
                settingsSurface.refreshSummaries();
            }
        });
        if (hasApiKey()) {
            status.setText("Asking Anthropic which models your key can use…");
            listModels(apiKey())
                    .whenComplete((listed, failure) -> Platform.runLater(() -> {
                        if (failure != null) {
                            Throwable cause = failure.getCause() != null ? failure.getCause() : failure;
                            status.setText("Could not list the models (" + cause.getMessage() + "); showing the current ones.");
                            return;
                        }
                        offer.run();
                        status.setText(listed.size() + " models available to your key, newest first.");
                        settingsSurface.refreshSummaries();
                    }));
        } else {
            status.setText("Set the API key to see every model your key can use.");
        }
        return new VBox(6, models, note, status);
    }

    /**
     * The effort section: how thoroughly the model works, among the levels the configured model
     * takes, saved to the shared per-user preference the menu beside Send also sets.
     */
    private javafx.scene.Node effortSettingsContent(SettingsSurface settingsSurface) {
        javafx.scene.control.ComboBox<String> levels = new javafx.scene.control.ComboBox<>();
        levels.setId("assistantEffort");
        levels.setMaxWidth(Double.MAX_VALUE);
        levels.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(String level, boolean empty) {
                super.updateItem(level, empty);
                setText(empty || level == null ? null : effortLabel(level));
            }
        });
        levels.setButtonCell(levels.getCellFactory().call(null));
        List<String> offered = new ArrayList<>(offeredEffortLevels(currentModel()));
        offered.addFirst("");
        levels.getItems().setAll(offered);
        levels.getSelectionModel().select(effectiveEffort(currentModel()));
        levels.valueProperty().addListener((obs, was, is) -> {
            if (is != null && !is.equals(configuredEffort())) {
                chooseEffort(is);
                settingsSurface.refreshSummaries();
            }
        });
        Label note = new Label("Higher effort thinks longer and answers harder questions better; lower effort answers "
                + "faster and costs less. Model default leaves it to the model. A level the model does not take "
                + "is left out, and the model answers at its default.");
        note.setWrapText(true);
        return new VBox(6, levels, note);
    }

    /** The order the Models API last listed the models in, newest first. */
    private static volatile List<String> modelOrder = List.of();

    /**
     * Asks the Models API which models the key can use, remembering their names and order, and
     * refills every open card's model menu with them.
     *
     * @param key the Anthropic API key
     * @return the listed models, newest first
     */
    private static java.util.concurrent.CompletableFuture<List<AnthropicClient.ModelInfo>> listModels(String key) {
        return java.util.concurrent.CompletableFuture.supplyAsync(() -> AnthropicClient.listModels(key))
                .thenApply(listed -> {
                    Map<String, String> names = new HashMap<>();
                    List<String> order = new ArrayList<>();
                    for (AnthropicClient.ModelInfo model : listed) {
                        names.put(model.id(), model.display_name() == null ? model.id() : model.display_name());
                        order.add(model.id());
                    }
                    MODEL_NAMES.clear();
                    MODEL_NAMES.putAll(names);
                    modelOrder = List.copyOf(order);
                    Platform.runLater(ClaudeCard::refreshModelMenus);
                    return listed;
                });
    }

    /** Lists the key's models by name for the model menu, unless they are already listed. */
    private void ensureModelsListed() {
        if (MODEL_NAMES.isEmpty() && hasApiKey()) {
            listModels(apiKey()).whenComplete((listed, failure) -> {
                if (failure != null) {
                    LOG.warn("Could not list the models the API key can use; offering the known ones", failure);
                }
            });
        }
    }

    /**
     * Saves the model every assistant card, the Instruction Editor's drafting and the commit
     * narrator use from their next request on, and shows it in every open card's model menu.
     */
    private void chooseModel(String id) {
        userPreferences().put(PREF_MODEL, id);
        try {
            userPreferences().sync();
        } catch (BackingStoreException ex) {
            LOG.warn("Could not save the model preference", ex);
        }
        refreshModelMenus();
    }

    /** Refills the model menu of every open assistant card from the shared preference. */
    private static void refreshModelMenus() {
        for (java.lang.ref.WeakReference<ClaudeCard> ref : OPEN) {
            ClaudeCard card = ref.get();
            if (card != null && card.modelButton != null) {
                card.fillModelMenu();
            }
        }
    }

    /**
     * Saves the effort level every assistant card, the Instruction Editor's drafting and the
     * commit narrator ask for from their next request on, and shows it in every open card's menu.
     *
     * @param level one of {@link AnthropicClient#EFFORT_LEVELS}, or blank for the model's default
     */
    private void chooseEffort(String level) {
        userPreferences().put(PREF_EFFORT, level);
        try {
            userPreferences().sync();
        } catch (BackingStoreException ex) {
            LOG.warn("Could not save the effort preference", ex);
        }
        refreshModelMenus();
    }

    /**
     * The configured effort level: what every assistant request asks for when its model takes it.
     *
     * @return one of {@link AnthropicClient#EFFORT_LEVELS}, or blank for the model's default
     */
    public static String configuredEffort() {
        return PreferencesService.userPreferences().get(PREF_EFFORT, "");
    }

    /** The effort levels offered for a model: those it takes, or every level while they are unknown. */
    private static List<String> offeredEffortLevels(String model) {
        return AnthropicClient.effortLevels(model).orElse(AnthropicClient.EFFORT_LEVELS);
    }

    /** The configured effort when the model takes it, else blank: the model answers at its default. */
    private static String effectiveEffort(String model) {
        String level = configuredEffort();
        return offeredEffortLevels(model).contains(level) ? level : "";
    }

    /** An effort level for people: {@code "Extra high"} for {@code xhigh}, "Model default" for blank. */
    static String effortLabel(String level) {
        return switch (level) {
            case "" -> "Model default";
            case "xhigh" -> "Extra high";
            default -> Character.toUpperCase(level.charAt(0)) + level.substring(1);
        };
    }

    /** The menu beside Send, labelled: {@code "Sonnet 5.5 · High"}, or the model alone at its default. */
    static String modelMenuLabel(String model, String effort) {
        return effort.isEmpty() ? shortModelLabel(model) : shortModelLabel(model) + " · " + effortLabel(effort);
    }

    /**
     * Fills the menu beside Send: the models offered, then the effort levels the configured model
     * takes, the configured ones checked.
     */
    private void fillModelMenu() {
        String current = currentModel();
        List<String> ids = new ArrayList<>(modelOrder.isEmpty() ? KNOWN_MODELS : modelOrder);
        if (!ids.contains(current)) {
            ids.addFirst(current);
        }
        javafx.scene.control.ToggleGroup group = new javafx.scene.control.ToggleGroup();
        List<MenuItem> items = new ArrayList<>();
        for (String id : ids) {
            javafx.scene.control.RadioMenuItem item = new javafx.scene.control.RadioMenuItem(shortModelLabel(id));
            item.setToggleGroup(group);
            item.setSelected(id.equals(current));
            item.setOnAction(e -> {
                if (!id.equals(currentModel())) {
                    chooseModel(id);
                }
            });
            items.add(item);
        }
        items.add(new javafx.scene.control.SeparatorMenuItem());
        MenuItem heading = new MenuItem("Effort");
        heading.setDisable(true);
        items.add(heading);
        String effort = effectiveEffort(current);
        javafx.scene.control.ToggleGroup efforts = new javafx.scene.control.ToggleGroup();
        List<String> levels = new ArrayList<>(offeredEffortLevels(current));
        levels.addFirst("");
        for (String level : levels) {
            javafx.scene.control.RadioMenuItem item = new javafx.scene.control.RadioMenuItem(effortLabel(level));
            item.setToggleGroup(efforts);
            item.setSelected(level.equals(effort));
            item.setOnAction(e -> {
                if (!level.equals(configuredEffort())) {
                    chooseEffort(level);
                }
            });
            items.add(item);
        }
        modelButton.getItems().setAll(items);
        modelButton.setText(modelMenuLabel(current, effort));
    }

    /**
     * A model for people, briefly: {@code "Sonnet 5.5"}. The Models API's name when it has named
     * the model, else a name read from the id.
     */
    static String shortModelLabel(String id) {
        String name = MODEL_NAMES.get(id);
        if (name != null && !name.equals(id)) {
            return name.startsWith("Claude ") ? name.substring("Claude ".length()) : name;
        }
        return modelNameFromId(id);
    }

    /**
     * A name read from a Claude model id: {@code "Haiku 4.5"} for {@code claude-haiku-4-5-20251001},
     * {@code "3.5 Sonnet"} for {@code claude-3-5-sonnet-latest}. The snapshot date is left out, the
     * version numbers are joined by dots and the words capitalized. An id that does not start with
     * {@code claude-} is returned whole.
     */
    static String modelNameFromId(String id) {
        if (!id.startsWith("claude-")) {
            return id;
        }
        StringBuilder name = new StringBuilder();
        boolean lastWasNumber = false;
        for (String part : id.substring("claude-".length()).split("-")) {
            if (part.isEmpty() || part.matches("\\d{8}") || part.equals("latest")) {
                continue;
            }
            boolean number = part.matches("\\d+");
            if (!name.isEmpty()) {
                name.append(number && lastWasNumber ? '.' : ' ');
            }
            name.append(number ? part : Character.toUpperCase(part.charAt(0)) + part.substring(1));
            lastWasNumber = number;
        }
        return name.isEmpty() ? id : name.toString();
    }

    /** A model in the Settings list: its name, then the id that tells two snapshots apart. */
    private static String modelText(String id) {
        return shortModelLabel(id) + " · " + id;
    }

    /** The Trash section: whether quitting empties it, and the way into it. */
    private javafx.scene.Node trashSettingsContent(SettingsSurface settingsSurface) {
        CheckBox onQuit = new CheckBox("Empty the Trash when Komet quits");
        onQuit.setSelected(KlTrash.emptyOnQuit());
        onQuit.selectedProperty().addListener((obs, was, is) -> {
            KlTrash.setEmptyOnQuit(is);
            settingsSurface.refreshSummaries();
        });
        Label note = new Label("Move to Trash takes a conversation out of the list. It is deleted for good, with its journal "
                + "in the knowledge base, when the Trash is emptied; until then it can be put back.");
        note.setWrapText(true);
        Button open = new Button("Open the Trash…");
        open.setOnAction(e -> TrashTray.open(open));
        return new VBox(6, onQuit, note, open);
    }

    /** The API-key section: the per-user key, masked, saved to shared per-user preferences. */
    private javafx.scene.Node apiKeySettingsContent(SettingsSurface settingsSurface) {
        PasswordField field = new PasswordField();
        field.setPromptText("sk-ant-…");
        field.setText(apiKey());
        Label note = new Label("Stored in your per-user Komet preferences on this machine,\nnever in the knowledge base. One key for every assistant card.");
        note.setWrapText(true);
        Button save = new Button("Save");
        save.setOnAction(e -> {
            userPreferences().put(PREF_API_KEY, field.getText() == null ? "" : field.getText().trim());
            try {
                userPreferences().sync();
            } catch (BackingStoreException ex) {
                LOG.warn("Could not sync the API key preference", ex);
            }
            settingsSurface.refreshSummaries();
        });
        VBox content = new VBox(6, field, note, save);
        return content;
    }

    @Override
    protected void renderContent() {
        // Build the chat UI once (it is not re-realized on a coordinate change); re-render the transcript on
        // each refresh so concept chips re-resolve against the current coordinate.
        if (split == null) {
            buildBody();
            paneReady.run();
        }
        refreshTranscript();
    }

    /**
     * Re-renders the document area's promoted paged view after the active conversation's turns
     * change, so the full-surface preview never lags the live surface.
     */
    private void refreshPreviewIfOpen() {
        if (documentArea != null) {
            documentArea.refreshExpandedView();
        }
    }

    @Override
    protected void subCardSave() {
        // Print settings persist on the document area's own preferences node now (#839).
        if (documentArea != null) {
            documentArea.saveSettings();
        }
        saveViewpoints();
    }

    @Override
    protected void subCardRestore() {
        // The document area restores its own print settings when created in buildBody (#839).
        loadViewpoints();
    }

    /**
     * Stores every conversation's equivalent place on leaving, so a reopened card returns
     * exactly as it was left (#943). The active conversation's live viewpoint is captured first;
     * entries for conversations that no longer exist are pruned.
     */
    private void saveViewpoints() {
        // A still-pending restore means the reader never returned to the active conversation's
        // loaded place this session — persist that loaded value untouched, not the surface's
        // unrestored position.
        if (surface != null && active != null && !pendingViewpointRestore.contains(active.id)) {
            DocumentSurface.Viewpoint current = surface.viewpoint();
            if (current != null) {
                viewpoints.put(active.id, current);
            }
        }
        try {
            KometPreferences node = preferences().node(VIEWPOINTS_NODE);
            for (String key : node.keys()) {
                if (conversations.stream().noneMatch(conv -> conv.id.equals(key))) {
                    node.remove(key);
                }
            }
            for (Map.Entry<String, DocumentSurface.Viewpoint> entry : viewpoints.entrySet()) {
                node.put(entry.getKey(), entry.getValue().encode());
            }
            node.flush();
        } catch (BackingStoreException e) {
            LOG.warn("Could not persist conversation viewpoints", e);
        }
    }

    /** Loads the persisted equivalent places (#943); each applies as its conversation activates.
     *  Every loaded id is marked restore-pending, so no capture can overwrite it before the
     *  reader has actually been returned there. */
    private void loadViewpoints() {
        try {
            KometPreferences node = preferences().node(VIEWPOINTS_NODE);
            for (String key : node.keys()) {
                DocumentSurface.Viewpoint viewpoint =
                        DocumentSurface.Viewpoint.decode(node.get(key, ""));
                if (viewpoint != null) {
                    viewpoints.put(key, viewpoint);
                    pendingViewpointRestore.add(key);
                }
            }
        } catch (BackingStoreException e) {
            LOG.warn("Could not load conversation viewpoints", e);
        }
    }

    /** Builds the chat body (conversations rail | document surface, over the input bar) as the card content. */
    private void buildBody() {
        baseFontSize = readFontSizePref();
        chipSmallCaps = Boolean.parseBoolean(
                userPreferences().get(PREF_CHIP_SMALL_CAPS, "true"));
        chipBold = Boolean.parseBoolean(userPreferences().get(PREF_CHIP_BOLD, "false"));

        // The block-stack Document surface (#808), first-classed as a KlArea (#839): the area owns
        // its own preferences node and the hover-revealed "expand to full surface" affordance
        // (KlExpandable), whose full-surface view is the paged print layout with the preferences
        // toggle. The card keeps the conversation and drives the surface through the area.
        // A STABLE child node (deterministic by class), so print settings persist across sessions —
        // the create factory would mint a fresh sequentially-unique node each launch. Named by the class's
        // simple name: node(Class) is the class's package path, one absolute node every card shared.
        documentArea = DocumentSurfaceArea.restore(preferences().node(DocumentSurfaceArea.class.getSimpleName()));
        documentArea.setRunningHeadSupplier(() -> active == null || active.name == null ? "" : active.name);
        documentArea.restoreSettings();
        surface = documentArea.surface();
        // a conversation is read as one text: a selection runs from turn to turn, their headings with it
        surface.setSelectAcrossBlocks(true);

        composeModel = new ConceptChipTextModel();
        input = new RichTextArea(composeModel);
        // Chips drag on a single gesture (knowledge-graphlet/komet-claude-plugin#5).
        KonceptChipGestures.install(input);
        input.setWrapText(true);
        // The compose surface grows with its content up to the cap, then
        // scrolls — longer prompts stay readable while typing
        // (ike-issues#1029) instead of scrolling inside a fixed strip.
        // At content height the control neither scrolls nor clips, so the cap is the scroll
        // pane's around it: a max height on the control itself let long text run out of the box.
        input.setUseContentHeight(true);
        input.setMinHeight(COMPOSE_MIN_HEIGHT);
        ScrollPane composeScroll = new ScrollPane(input);
        composeScroll.setFitToWidth(true);
        composeScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        composeScroll.setFocusTraversable(false);
        composeScroll.setMinHeight(COMPOSE_MIN_HEIGHT);
        composeScroll.setMaxHeight(COMPOSE_MAX_HEIGHT);
        composeScroll.getStyleClass().add("claude-compose-scroll");
        // The caret is the control's own node; the scroll pane follows it as it moves or the text grows.
        input.skinProperty().subscribe(skin -> {
            javafx.scene.Node caret = skin == null ? null : input.lookup(".caret");
            if (caret != null) {
                caret.boundsInLocalProperty().subscribe(() -> revealComposeCaret(composeScroll, caret));
            }
        });
        applyComposeFontSize();   // input prose and the compose chips share one readable size
        // Selected chips paint the token-field fill (accent pill, white label): the control's own
        // selection highlight draws behind the opaque pill, so the chip carries its own state.
        composeModel.setChipSelectionHandler(ComposeChips::setSelected);
        input.selectionProperty().addListener((obs, was, sel) ->
                composeModel.updateSelection(input.getAnchorPosition(), input.getCaretPosition()));
        // Enter sends; Shift+Enter inserts a newline. The newline is inserted HERE: the incubator
        // binds only plain ENTER to its line break, so a shifted press would otherwise do nothing.
        input.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ENTER) {
                if (e.isShiftDown()) {
                    input.insertLineBreak();
                } else if (paneSend != null) {
                    paneSend.submit();   // in a sidebar a message written during a reply is queued
                } else {
                    onSend();
                }
                e.consume();
            }
        });
        installKonceptDrop(input);

        // RichTextArea has no prompt text; overlay a hint on the empty model instead.
        composeHint = new Label(
                "Ask about the concepts in your open knowledge base… (Drop a concept to add it as a Komet Badge)");
        composeHint.setMouseTransparent(true);
        composeHint.setStyle("-fx-text-fill: #9a9a9a;");
        composeHint.setPadding(new Insets(4, 8, 0, 8));
        composeHint.setWrapText(paneMode);   // a sidebar is too narrow for the hint on one line
        composeModel.addListener(change -> composeHint.setVisible(composeModel.isEmpty()));
        StackPane composeStack = new StackPane(composeScroll, composeHint);
        StackPane.setAlignment(composeHint, Pos.TOP_LEFT);
        HBox.setHgrow(composeStack, Priority.ALWAYS);

        sendButton = new Button("Send");
        sendButton.setOnAction(e -> onSend());

        // The model that answers the next question, switchable without opening Settings.
        modelButton = new MenuButton();
        modelButton.setId("assistantModelMenu");
        modelButton.setTooltip(new Tooltip("The model that answers; the same choice as Settings → Model"));
        modelButton.setOnShowing(e -> {
            fillModelMenu();
            ensureModelsListed();
        });
        fillModelMenu();
        ensureModelsListed();

        Button findButton = new Button("🔍");
        findButton.setTooltip(new Tooltip("Find in conversation (⌘F)"));
        findButton.setOnAction(e -> toggleFind());

        // The compose surface yields width first: the buttons keep their labels on a narrow card.
        for (Region button : List.of(findButton, modelButton, sendButton)) {
            button.setMinWidth(Region.USE_PREF_SIZE);
        }
        Region inputBar;
        if (paneMode) {
            // A sidebar is narrow: the compose surface takes the full width, with its controls in a row under it.
            Region composeSpacer = new Region();
            HBox.setHgrow(composeSpacer, Priority.ALWAYS);
            // No Find button here: Find is in the pane's More menu (and on Ctrl+F).
            HBox composeControls = new HBox(6, composeSpacer, modelButton, sendButton);
            composeControls.setAlignment(Pos.CENTER_LEFT);
            composeStack.getStyleClass().add("assistant-pane-compose");
            sendButton.getStyleClass().addAll("assistant-pane-send", "assistant-pane-compose-control");
            modelButton.getStyleClass().addAll("assistant-pane-flat", "assistant-pane-compose-control");
            composeHint.setText(getJournalTopic() != null
                    ? "Ask about this journal… (drop a concept to add it)"
                    : "Ask about your knowledge base… (drop a concept to add it)");
            // The sidebar's Send is its own: the stop control during a reply, and Send again, queueing
            // the message, once something is written.
            paneSend = new AssistantPaneSendHelper(sendButton, paneChat());
            composeModel.addListener(change -> paneSend.refresh());
            VBox composer = new VBox(8, paneSend.queuedView(), composeStack, composeControls);
            composer.getStyleClass().add("assistant-pane-composer");
            inputBar = composer;
        } else {
            HBox bar = new HBox(6, findButton, composeStack, modelButton, sendButton);
            bar.setAlignment(Pos.BOTTOM_LEFT);
            bar.setPadding(new Insets(6));
            inputBar = bar;
        }

        // Status strip: transient transport state (working / tool / retrying / elapsed / done / failed)
        // lives here, NOT in the conversation transcript. A Retry re-sends the held request in place.
        statusLabel = new Label();
        statusLabel.setStyle("-fx-font-size: 11px;");
        Region statusSpacer = new Region();
        HBox.setHgrow(statusSpacer, Priority.ALWAYS);
        retryButton = new Button("Retry");
        retryButton.setOnAction(e -> retryActive());
        setRetryVisible(false);
        continueButton = new Button("Continue");
        continueButton.setId("assistantContinue");
        continueButton.setTooltip(new Tooltip("The assistant stopped at its limit of rounds for one request and reported"
                + " where the work stands. Continue has it go on with what is left."));
        continueButton.setOnAction(e -> continueActive());
        setContinueVisible(false);
        stopButton = new Button("Stop");
        stopButton.setTooltip(new Tooltip("Stop generating"));
        stopButton.setOnAction(e -> stopActive());
        stopButton.setVisible(false);
        stopButton.setManaged(false);
        HBox statusBar = statusRow(statusLabel, statusSpacer, stopButton, retryButton, continueButton);
        offersBar = new javafx.scene.layout.FlowPane(8, 4);
        offersBar.setId("assistantOffers");
        offersBar.setPadding(new Insets(4, 8, 0, 8));
        showOffers();
        VBox bottom = new VBox(statusBar, offersBar, inputBar);

        statusTimer = new Timeline(new KeyFrame(Duration.seconds(1), e -> updateStatusArea()));
        statusTimer.setCycleCount(Animation.INDEFINITE);

        Label railTitle = new Label("Conversations");
        railTitle.setStyle("-fx-font-weight: bold;");
        Region railSpacer = new Region();
        HBox.setHgrow(railSpacer, Priority.ALWAYS);
        Button newButton = new Button("+ New");
        newButton.setTooltip(new Tooltip("Start a new conversation"));
        newButton.setOnAction(e -> newConversation());
        // The same Move to Trash as the conversation's context menu, where it was the only way
        // to take a conversation out of the rail (knowledge-graphlet/komet-claude-plugin#3).
        Button removeButton = new Button("− Remove");
        removeButton.setId("assistantRemoveConversation");
        removeButton.setTooltip(new Tooltip(
                "Move this conversation to the Trash; Put Back in the Trash returns it"));
        removeButton.setOnAction(e -> moveActiveToTrash());
        HBox railHeader = new HBox(6, railTitle, railSpacer, removeButton, newButton);
        railHeader.setAlignment(Pos.CENTER_LEFT);
        railHeader.setPadding(new Insets(6));

        // Tile selector (ike-issues#1032): this journal's assistant tiles,
        // discovered through the preferences node tree by marker. Switching
        // browses that tile's conversations; an amend moves one home here.
        tileSelector = new javafx.scene.control.ComboBox<>();
        tileSelector.getStyleClass().add("claude-tile-selector");
        tileSelector.setMaxWidth(Double.MAX_VALUE);
        tileSelector.setTooltip(new Tooltip(
                "Browse conversations from this journal's other assistant tiles"));
        refreshTileSelector();
        tileSelector.setOnShowing(e -> refreshTileSelector());
        tileSelector.getSelectionModel().selectedItemProperty()
                .addListener((obs, was, sel) -> {
                    // User-driven switches only: the construction-time
                    // initial selection must not preempt init's own load.
                    if (was != null && sel != null && !was.equals(sel)) {
                        showTile(sel);
                    }
                });
        HBox tileRow = new HBox(6, tileSelector);
        HBox.setHgrow(tileSelector, Priority.ALWAYS);
        tileRow.setPadding(new Insets(6, 6, 0, 6));
        conversationList = new ListView<>(conversations);
        conversationList.setId("assistantConversations");
        Label noConversations = new Label("No conversations in this tile");
        noConversations.setStyle("-fx-text-fill: #8a8f98;");
        conversationList.setPlaceholder(noConversations);
        conversationList.setPrefWidth(190);
        // Rail titles WRAP instead of running under the edge, and the list shows no scrollbar
        // chrome (KEC 2026-08-17) — trackpad scrolling still works when the rail overfills.
        conversationList.getStyleClass().add("conversation-rail-list");
        conversationList.getSelectionModel().selectedItemProperty().addListener((o, prev, sel) -> {
            if (sel != null && sel != active) {
                activate(sel);
            }
        });
        conversationList.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                renameActive();
            }
        });
        renameField.getStyleClass().add("conversation-rename-field");
        HBox.setHgrow(renameField, Priority.ALWAYS);
        renameField.setOnAction(e -> finishRename(true));
        renameField.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ESCAPE) {
                finishRename(false);
                e.consume();
            }
        });
        // A click in the field edits the name; it neither chooses the row nor starts the rename again.
        renameField.setOnMouseClicked(MouseEvent::consume);
        renameField.focusedProperty().subscribe(() -> {
            if (!renameField.isFocused()) {
                finishRename(true);
            }
        });
        // Per-conversation "thinking" spinner so parallel conversations are visible.
        conversationList.setCellFactory(lv -> new ListCell<>() {
            private final ProgressIndicator spinner = new ProgressIndicator();
            private final Label ordinalLabel = new Label();
            private final Label titleLabel = new Label();
            private final HBox row = new HBox(4, ordinalLabel, titleLabel);
            {
                spinner.setPrefSize(14, 14);
                spinner.setMaxSize(14, 14);
                // Hanging indent, like a numbered list (KEC 2026-08-17): the ordinal sits in
                // its own leading column and the title wraps in its own label, so continuation
                // lines align under the title's first character — never back under the number.
                ordinalLabel.setMinWidth(Region.USE_PREF_SIZE);
                titleLabel.setWrapText(true);
                titleLabel.setMaxWidth(Double.MAX_VALUE);
                HBox.setHgrow(titleLabel, Priority.ALWAYS);
                row.setAlignment(Pos.TOP_LEFT);
                // Fills flip with selection AND focus: light text belongs only on the focused
                // selection highlight; the unfocused (grey) selection keeps dark text
                // (KEC 2026-08-17: the out-of-focus selection was unreadable).
                Runnable syncFills = () -> {
                    // The pane's history view tints the selected row; its text stays dark.
                    boolean lit = !paneMode && isSelected() && lv.isFocused();
                    String fill = lit ? "-fx-text-fill: white;" : "-fx-text-fill: #1a1a1a;";
                    ordinalLabel.setStyle(fill);
                    titleLabel.setStyle(fill);
                };
                syncFills.run();
                selectedProperty().addListener((obs, was, is) -> syncFills.run());
                lv.focusedProperty().addListener((obs, was, is) -> syncFills.run());
                // The cell must not report its full single-line pref width, or the list
                // scrolls horizontally instead of wrapping.
                setPrefWidth(0);
                maxWidthProperty().bind(lv.widthProperty().subtract(16));
            }
            @Override
            protected void updateItem(Conversation c, boolean empty) {
                super.updateItem(c, empty);
                if (empty || c == null) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                // The rail mirrors the exchange headers (KEC design): a
                // chronological ordinal plus the best title — the first
                // exchange's generated title unless the user renamed it.
                int ordinal = conversations.indexOf(c) + 1;
                String generated = c.turnTitles.get(0);
                String label = (generated != null && !c.userNamed)
                        ? generated : c.name;
                ordinalLabel.setText(ordinal + " ·");
                titleLabel.setText(label);
                // While the conversation is renamed, the field stands where its title was.
                boolean editing = c == renaming;
                if (editing && renameField.getParent() == row) {
                    // The field stays put, so it keeps the focus and what was typed.
                    row.getChildren().remove(2, row.getChildren().size());
                } else {
                    row.getChildren().setAll(ordinalLabel, editing ? renameField : titleLabel);
                }
                if (c.busy) {
                    row.getChildren().add(spinner);
                }
                if (paneMode && !editing) {
                    row.getChildren().add(paneRowActions(this, c));
                }
                if (editing && !renameField.isFocused()) {
                    // Once the row is on screen.
                    Platform.runLater(renameField::requestFocus);
                }
                setText(null);
                setGraphic(row);
            }
        });
        MenuItem renameItem = new MenuItem("Rename…");
        renameItem.setOnAction(e -> renameActive());
        MenuItem trashItem = new MenuItem("Move to Trash");
        trashItem.setOnAction(e -> moveActiveToTrash());
        MenuItem exportItem = new MenuItem("Export…");
        exportItem.setId("assistantConversationExport");
        exportItem.setOnAction(e -> exportConversation());
        conversationList.setContextMenu(new ContextMenu(renameItem, exportItem, trashItem));
        removeButton.disableProperty().bind(conversationList.getSelectionModel().selectedItemProperty().isNull());

        // The tile is the overarching scope, so its selector sits ABOVE the conversations
        // header (KEC 2026-08-17); "+ New" creates within THIS tile only, so it disables while
        // browsing a sibling tile's conversations.
        newButton.disableProperty().bind(javafx.beans.binding.Bindings.createBooleanBinding(
                () -> tileSelector.getValue() != null && !tileSelector.getValue().own(),
                tileSelector.valueProperty()));
        // The Trash (KEC 2026-10-23): what Move to Trash took from the rail, until it is emptied.
        trashButton = new Button();
        trashButton.setId("assistantTrash");
        trashButton.setTooltip(new Tooltip("Open the Trash: put conversations back, or delete them for good"));
        trashButton.setMaxWidth(Double.MAX_VALUE);
        trashButton.setOnAction(e -> TrashTray.open(trashButton));
        refreshTrashButton();
        HBox trashRow = new HBox(trashButton);
        HBox.setHgrow(trashButton, Priority.ALWAYS);
        trashRow.setPadding(new Insets(6));
        conversationRail = new VBox(tileRow, railHeader, conversationList, trashRow);
        VBox.setVgrow(conversationList, Priority.ALWAYS);
        conversationRail.setMinWidth(140);

        // In a sidebar the rail is the pane's history view, never a column beside the transcript.
        railVisible = !paneMode && readRailVisiblePref();
        railDivider = readRailDividerPref();
        split = new SplitPane(transcriptPanel());
        SplitPane.setResizableWithParent(conversationRail, Boolean.FALSE);

        content = new BorderPane();
        content.setCenter(split);
        content.setBottom(bottom);
        if (paneMode) {
            // A sidebar is as tall as its window: the body shrinks and the transcript scrolls, where a long
            // reply would otherwise raise the minimum height of the whole window's content.
            content.setMinHeight(0);
            split.setMinHeight(0);
            content.getStyleClass().add("assistant-pane-body");
            retryButton.getStyleClass().add("assistant-pane-flat");
            continueButton.getStyleClass().add("assistant-pane-flat");
            stopButton.getStyleClass().add("assistant-pane-flat");
        } else {
            content.setPrefSize(900, 680);
        }
        buildFindBar();
        // Cmd/Ctrl+F opens the transcript find bar.
        content.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.isShortcutDown() && e.getCode() == KeyCode.F) {
                showFind();
                e.consume();
            }
        });
        setCardContent(content);

        showRail(railVisible);
        // SplitPane ignores a divider position set before layout; re-apply once shown.
        Platform.runLater(() -> {
            if (railVisible) {
                split.setDividerPositions(railDivider);
            }
        });

        // Tile identity (ike-issues#1032): the marker makes this node
        // discoverable by sibling cards' selectors; the label is written
        // once so it survives as this tile's display name after close.
        preferences().put(CARD_TYPE_KEY, CARD_TYPE_VALUE);
        ensureTileLabel();
        // The selector rendered at construction, before the identity block could migrate a
        // pre-convention label — re-read so the minted name shows immediately.
        refreshTileSelector();
        // A label minted just now has the selector choose this tile again, which loads its conversations.
        conversations.clear();
        loadConversations();
        if (conversations.isEmpty()) {
            newConversation();
        } else {
            activate(conversations.get(conversations.size() - 1));
        }
        if (pendingOpenTile != null) {
            openConversationOf(pendingOpenTile, pendingOpenConversation);
            pendingOpenTile = null;
        }
    }

    /** Rebuilds the document surface from the accumulated entries (chips re-resolve on the
     *  current coordinate; font-size changes re-render), returning to the equivalent place. */
    private void refreshTranscript() {
        refreshTranscript(true);
    }

    /**
     * Rebuilds the document surface from the accumulated entries. The rebuild returns to the
     * equivalent place (#943): the active conversation's viewpoint is captured first — unless the
     * surface still shows a <em>different</em> conversation ({@code captureFirst} false, the
     * {@link #activate} switch, which has already captured the conversation being left) — and
     * restored after. A conversation seen for the first time opens at its latest turn.
     */
    private void refreshTranscript(boolean captureFirst) {
        if (surface == null || entries == null) {
            return;
        }
        // Capture only a place the reader has actually returned to: while a loaded viewpoint is
        // still pending application, the surface's current position is not the reader's place.
        if (captureFirst && active != null && !pendingViewpointRestore.contains(active.id)) {
            DocumentSurface.Viewpoint viewpoint = surface.viewpoint();
            if (viewpoint != null) {
                viewpoints.put(active.id, viewpoint);
            }
        }
        // No usable view yet → chips fall back to bare identicons until one is available.
        // With the card's view, chips carry their status cluster and definition popout (#941).
        BlockFactory blocks = new BlockFactory(safeViewProperties(), baseFontSize);
        blocks.setChipTypography(chipTypography());
        blocks.setBlockRewriter(this::rewriteBlock);
        surface.setBlockFactory(blocks);
        Conversation rendering = active;
        surface.setExchangeTitleProvider(rendering == null ? null
                : ordinal -> rendering.turnTitles.get(ordinal));
        surface.setTableColumnWidths(rendering == null ? null : tableWidthsFor(rendering));
        surface.setTurns(entries);
        if (active != null) {
            DocumentSurface.Viewpoint stored = viewpoints.get(active.id);
            if (stored != null) {
                final String conversationId = active.id;
                // In flight from now until actually applied: a refresh landing in this window
                // skips its capture and re-schedules this same (correct) viewpoint instead.
                pendingViewpointRestore.add(conversationId);
                surface.restoreViewpoint(stored,
                        () -> pendingViewpointRestore.remove(conversationId));
            } else if (surface.turnCount() > 0) {
                surface.scrollToTurn(surface.turnCount() - 1);
            }
        }
        refreshMatchesIfFinding();
        refreshPreviewIfOpen();
    }

    /** Re-runs the find search when the find bar is open — every surface mutation (rebuild,
     *  append, truncate) must refresh, or match indexes point at stale blocks. */
    private void refreshMatchesIfFinding() {
        if (findBar != null && content != null && content.getTop() == findBar) {
            updateMatches();
        }
    }

    /*******************************************************************************
     *  Concept drop + Find                                                        *
     ******************************************************************************/

    /**
     * The composed message: the compose model's token-text projection — prose verbatim, each live
     * chip as its id-bearing {@code k:} token — so the assistant grounds it and the echoed turn
     * re-chips through the transcript decorator's identical grammar.
     */
    private String composeMessage() {
        return composeModel.toTokenText().trim();
    }

    private void installKonceptDrop(RichTextArea area) {
        // Filters run before the RichTextArea's own drag handling, so a koncept drop lands as a
        // live chip instead of the dragboard's plain-text PublicId being typed in.
        area.addEventFilter(DragEvent.DRAG_OVER, e -> {
            if (hasKoncept(e.getDragboard())) {
                e.acceptTransferModes(TransferMode.COPY);
                // Track the pointer with the caret so the insertion point is visible while hovering,
                // but only when it actually MOVES to a new position — re-selecting the same spot on
                // every DRAG_OVER (they fire continuously) makes the caret jitter.
                TextPos under = area.getTextPosition(e.getScreenX(), e.getScreenY());
                if (under != null && !under.equals(dropHint)) {
                    dropHint = under;
                    area.select(under);
                }
                e.consume();
            }
        });
        // Drag left without dropping — forget the tracked position so the next drag's first move is
        // never suppressed by a stale one.
        area.addEventFilter(DragEvent.DRAG_EXITED, e -> dropHint = null);
        area.addEventFilter(DragEvent.DRAG_DROPPED, e -> {
            if (!hasKoncept(e.getDragboard())) {
                return;
            }
            // A multi-concept drag (navigator multi-select) carries the whole set; a single drag
            // carries one component proxy. Accept either.
            long[] nids = KometClipboard.conceptNidsFrom(e.getDragboard());
            if (nids.length == 0) {
                OptionalLong nid = KometClipboard.conceptNid(e.getDragboard());
                if (nid.isEmpty()) {
                    nid = KometClipboard.entityNidFrom(e.getDragboard());
                }
                if (nid.isPresent()) {
                    nids = new long[]{nid.getAsLong()};
                }
            }
            if (nids.length > 0) {
                // The chips land where they were DROPPED — mid-text, at the end, wherever the pointer
                // is — not at whatever position the caret last held (which, on an unfocused compose
                // box, was the start).
                TextPos at = area.getTextPosition(e.getScreenX(), e.getScreenY());
                insertKonceptsAt(at, nids);
                e.setDropCompleted(true);
            }
            dropHint = null;
            e.consume();
        });
    }

    /**
     * The dragboard formats a prompt accepts: a multi-concept drag from the navigator, plus the
     * single-component proxies for a concept or a pattern.
     *
     * <p>Deliberately narrower than {@code KometClipboard}'s full proxy set, which also covers
     * semantics and stamps: whether those belong in a prompt is its own question, not a side
     * effect of admitting patterns (knowledge-graphlet/komet-claude-plugin#4).
     */
    private static final Set<DataFormat> DROPPABLE_FORMATS = Stream.concat(
                    Stream.of(KometClipboard.KOMET_CONCEPT_LIST),
                    Stream.concat(KometClipboard.CONCEPT_TYPES.stream(),
                            KometClipboard.PATTERN_TYPES.stream()))
            .collect(Collectors.toUnmodifiableSet());

    /**
     * Whether {@code contentTypes} names something this prompt takes as a koncept chip.
     *
     * <p>Separated from the {@link Dragboard} so the acceptance rule is testable on its own — a
     * real dragboard exists only mid-gesture, which is exactly when it can't be asserted against.
     *
     * @param contentTypes the dragboard's content types
     * @return {@code true} if any is droppable
     */
    static boolean acceptsKoncept(Set<DataFormat> contentTypes) {
        return contentTypes != null && contentTypes.stream().anyMatch(DROPPABLE_FORMATS::contains);
    }

    private static boolean hasKoncept(Dragboard dragboard) {
        return dragboard != null && acceptsKoncept(dragboard.getContentTypes());
    }

    /**
     * Inserts one or more dropped koncepts — concepts or patterns — at {@code at} as live chips
     * (#789, knowledge-graphlet/komet-claude-plugin#4). Several are joined as a natural-language
     * list with the Oxford comma — {@code A}; {@code A and B}; {@code A, B, and C} — and a trailing
     * space so the user keeps typing. Each chip renders via the shared transcript pill and
     * serializes on send as its id-bearing {@code k:} token.
     *
     * @param at   where the chips land (the drop point); {@code null} falls back to the caret, then
     *             the document end
     * @param nids the dropped koncepts, in order
     */
    private void insertKonceptsAt(TextPos at, long[] nids) {
        if (at == null) {
            at = input.getCaretPosition();
        }
        if (at == null) {
            at = composeModel.getDocumentEnd();
        }
        TextPos pos = at;
        for (int i = 0; i < nids.length; i++) {
            if (i > 0) {
                pos = composeModel.insertText(pos, listSeparator(i, nids.length));
            }
            TextPos afterChip = insertChipReturning(pos, nids[i]);
            if (afterChip != null) {
                pos = afterChip;
            }
        }
        pos = composeModel.insertText(pos, " ");
        input.select(pos);
        input.requestFocus();
    }

    /**
     * The separator before item {@code i} of {@code n} in an Oxford-comma list join: {@code ", "}
     * between earlier items, {@code " and "} before the second of two, {@code ", and "} before the
     * last of three or more.
     */
    private static String listSeparator(int i, int n) {
        if (i == n - 1) {
            return n == 2 ? " and " : ", and ";
        }
        return ", ";
    }

    /**
     * Inserts one live chip at {@code at} and returns the position just after it, or {@code null}
     * when the store has no public id for the component (nothing composed). The supplier re-reads
     * the live view and font size per render, so a chip re-renders current after a view or font
     * change.
     *
     * <p>The token written into the markdown is the badge token {@code k:uuid=<UUID>[Name]}: the
     * component's least UUID, labelled with the coordinate-preferred description — the same name
     * the rendered chip shows (#942). The text never holds a nid
     * ({@code IKE-Network/ike-issues#1170}).
     */
    private TextPos insertChipReturning(TextPos at, long nid) {
        Optional<PublicId> pid = ComponentText.publicId(nid);
        Optional<String> token = ComponentText.badge(safeViewCalculator(), nid);
        if (pid.isEmpty() || token.isEmpty()) {
            return null;
        }
        PublicId publicId = pid.get();
        return composeModel.insertChip(at, token.get(),
                () -> ComposeChips.chip(publicId, safeViewProperties(), baseFontSize, chipTypography()));
    }

    private void buildFindBar() {
        findField = new TextField();
        findField.setPromptText("Find in conversation…");
        HBox.setHgrow(findField, Priority.ALWAYS);
        findCount = new Label("");

        Button prev = new Button("▲");
        Button next = new Button("▼");
        Button close = new Button("✕");
        prev.setOnAction(e -> step(-1));
        next.setOnAction(e -> step(1));
        close.setOnAction(e -> hideFind());

        findField.textProperty().addListener((obs, old, val) -> updateMatches());
        findField.setOnAction(e -> step(1));
        findField.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ESCAPE) {
                hideFind();
                e.consume();
            } else if (e.getCode() == KeyCode.ENTER && e.isShiftDown()) {
                step(-1);
                e.consume();
            }
        });

        findBar = new HBox(6, findField, findCount, prev, next, close);
        findBar.setAlignment(Pos.CENTER_LEFT);
        findBar.setPadding(new Insets(6));
    }

    /** Toggles the find bar (the 🔍 button); mirror of Cmd/Ctrl+F. */
    private void toggleFind() {
        if (content != null && content.getTop() == findBar) {
            hideFind();
        } else {
            showFind();
        }
    }

    private void showFind() {
        if (content == null) {
            return;
        }
        if (content.getTop() != findBar) {
            content.setTop(findBar);
        }
        findField.requestFocus();
        findField.selectAll();
        updateMatches();
    }

    private void hideFind() {
        if (content != null) {
            content.setTop(null);
        }
        if (surface != null) {
            surface.clearSelection();
        }
        matches = List.of();
        matchPos = -1;
        if (input != null) {
            input.requestFocus();
        }
    }

    /** Re-searches the document surface for the find text and selects the first match. */
    private void updateMatches() {
        if (surface == null) {
            return;
        }
        matches = surface.findAll(findField.getText());
        if (matches.isEmpty()) {
            matchPos = -1;
            String query = findField.getText();
            findCount.setText(query == null || query.isEmpty() ? "" : "No results");
            surface.clearSelection();
        } else {
            matchPos = 0;
            selectCurrent();
        }
    }

    /** Moves to the next ({@code +1}) or previous ({@code -1}) match, wrapping around. */
    private void step(int delta) {
        if (matches.isEmpty()) {
            return;
        }
        matchPos = (matchPos + delta + matches.size()) % matches.size();
        selectCurrent();
    }

    private void selectCurrent() {
        surface.select(matches.get(matchPos));
        findCount.setText((matchPos + 1) + " / " + matches.size());
    }

    /** Adjusts the transcript font size by {@code delta} px (clamped), persists it, and re-renders. */
    private void adjustFont(double delta) {
        setTextSize(baseFontSize + delta);
    }

    /** The transcript font size in px, for a surface with its own control of it (the sidebar). */
    double textSize() {
        return baseFontSize;
    }

    /** A renderer of prose as the transcript draws it at {@code size} px, with the card's view and chip labels. */
    MarkdownRichText proseRenderer(double size) {
        MarkdownRichText renderer = new MarkdownRichText(safeViewProperties(), size);
        renderer.setChipTypography(chipTypography());
        return renderer;
    }

    /** Sets the transcript font size in px (held to the range), persists it, and re-renders. */
    void setTextSize(double size) {
        baseFontSize = Math.max(MIN_TEXT_SIZE, Math.min(MAX_TEXT_SIZE, size));
        userPreferences().put(PREF_FONT_SIZE, Double.toString(baseFontSize));
        applyComposeFontSize();
        refreshTranscript();
    }

    /**
     * Renders the compose input's prose at {@code baseFontSize} — the transcript body size — so the
     * input text and its inline chips (built at the same size via {@link ComposeChips#chip}) read as
     * one, rather than the incubator's small default clashing with the chips. The prose resizes at
     * once; a chip already in the box (a cached segment) re-materializes at the new size only when
     * its cell next rebuilds — the following keystroke or insert — which is acceptable for the rare
     * mid-compose font change.
     */
    private void applyComposeFontSize() {
        if (input != null) {
            input.setStyle("-fx-font-size: " + Math.round(baseFontSize) + "px;");
        }
    }

    private double readFontSizePref() {
        try {
            return Double.parseDouble(
                    userPreferences().get(PREF_FONT_SIZE, Double.toString(MarkdownRichText.DEFAULT_BASE)));
        } catch (RuntimeException e) {
            return MarkdownRichText.DEFAULT_BASE;
        }
    }

    /** Shows or hides the conversations rail (left of the transcript), persisting the choice + width. */
    /**
     * The transcript panel: the document surface under its own slim, non-scrolling header strip
     * (ike-issues#1040) carrying the exchange-scoped controls — expand all / collapse all live
     * beside the conversation they act on, not in the card toolbar. The strip sits outside the
     * surface's one scroll axis, so it never scrolls away.
     */
    private BorderPane transcriptPanel() {
        Button saveButton = new Button("Save…");
        saveButton.setId("assistantSaveToFile");
        saveButton.setTooltip(new Tooltip("Save this conversation to an AsciiDoc file, an IKE Document; once saved, Save adds the turns said since"));
        saveButton.setOnAction(e -> saveTranscript());
        Button expandAll = new Button("⊞");
        expandAll.setTooltip(new Tooltip("Expand all exchanges"));
        expandAll.setOnAction(e -> surface.setAllExchangesCollapsed(false));
        Button collapseAll = new Button("⊟");
        collapseAll.setTooltip(new Tooltip("Collapse all exchanges"));
        collapseAll.setOnAction(e -> surface.setAllExchangesCollapsed(true));
        Button shareButton = new Button("Share…");
        shareButton.setId("assistantShare");
        shareButton.setTooltip(new Tooltip("Save this conversation as an IKE Document, and share that with everyone who syncs this knowledge base"));
        shareButton.setOnAction(e -> shareConversation());
        Button exportButton = new Button("Export…");
        exportButton.setId("assistantExport");
        exportButton.setTooltip(new Tooltip("Write this conversation to a file that another knowledge base can import"));
        exportButton.setOnAction(e -> exportConversation());
        HBox strip = new HBox(4, saveButton, shareButton, exportButton, expandAll, collapseAll);
        strip.setAlignment(Pos.CENTER_RIGHT);
        strip.setPadding(new Insets(2, 8, 2, 8));

        BorderPane panel = new BorderPane();
        if (!paneMode) {
            // In a sidebar these actions are in the pane's More menu.
            panel.setTop(strip);
        }
        panel.setCenter(documentArea.fxObject());
        if (paneMode) {
            panel.setMinHeight(0);
            documentArea.fxObject().setMinHeight(0);
        }
        return panel;
    }

    private void setRailVisible(boolean visible) {
        showRail(visible);
        preferences().put(PREF_RAIL_VISIBLE, Boolean.toString(visible));
        userPreferences().put(PREF_RAIL_VISIBLE, Boolean.toString(visible));
    }

    private void showRail(boolean visible) {
        railVisible = visible;
        if (split == null) {
            return;   // applied by buildBody once the body exists
        }
        boolean present = split.getItems().contains(conversationRail);
        if (visible && !present) {
            split.getItems().add(0, conversationRail);
            split.setDividerPositions(railDivider);
            if (!split.getDividers().isEmpty()) {
                split.getDividers().get(0).positionProperty().addListener((o, ov, nv) -> {
                    railDivider = nv.doubleValue();
                    userPreferences().put(PREF_RAIL_DIVIDER, Double.toString(railDivider));
                });
            }
        } else if (!visible && present) {
            if (split.getDividerPositions().length > 0) {
                railDivider = split.getDividerPositions()[0];
            }
            split.getItems().remove(conversationRail);
        }
    }

    /** This card's own choice, a card narrowed beside a document among them, else the person's. */
    private boolean readRailVisiblePref() {
        return !"false".equals(preferences().get(PREF_RAIL_VISIBLE, userPreferences().get(PREF_RAIL_VISIBLE, "true")));
    }

    private double readRailDividerPref() {
        try {
            double d = Double.parseDouble(userPreferences().get(PREF_RAIL_DIVIDER, "0.24"));
            return (d > 0.05 && d < 0.9) ? d : 0.24;
        } catch (RuntimeException e) {
            return 0.24;
        }
    }

    /*******************************************************************************
     *  Send / tool-use loop                                                       *
     ******************************************************************************/

    private void onSend() {
        if (send(active, composeMessage())) {
            composeModel.clear();
        }
    }

    /**
     * Sends {@code text} as the next message of {@code conv}: what Send does with the composed message,
     * and what a sidebar does with a message queued during a reply once that reply has landed.
     *
     * @return whether it was sent; {@code false} for no text, no key, or a conversation still answering
     */
    private boolean send(Conversation conv, String text) {
        // The skills and sets can change in an Instruction Editor at any time: each send reads them afresh.
        refreshSystemPrompt();
        if (text.isEmpty()) {
            return false;
        }
        String key = hasApiKey() ? apiKey() : promptForApiKey();
        if (key == null || key.isBlank()) {
            return false;
        }
        if (conv == null || conv.busy) {
            return false;
        }

        if (!conv.named) {
            // Rail names show the human projection: chips read as their labels, not raw k: tokens.
            String display = KonceptTokens.display(text);
            conv.name = display.length() > 40 ? display.substring(0, 40).trim() + "…" : display;
            conv.named = true;
        }
        // The greeting is chrome, not history: it leaves when the first
        // real prompt arrives (KEC review), keeping display == committed
        // history from the first exchange on.
        if (conv.apiMessages.isEmpty() && conv.entries.size() == 1
                && conv.entries.get(0).role() == MarkdownRichText.Role.ASSISTANT) {
            conv.entries.clear();
            conv.markdown.setLength(0);
            if (conv == active) {
                surface.setTurns(List.of());
            }
        }
        dispatch(conv, text, key, currentModel());
        return true;
    }

    /** The card as its sidebar's Send control sees it. */
    private AssistantPaneSendHelper.Chat paneChat() {
        return new AssistantPaneSendHelper.Chat() {
            @Override
            public Object conversation() {
                return active;
            }

            @Override
            public boolean busy(Object conversation) {
                return ((Conversation) conversation).busy;
            }

            @Override
            public String draft() {
                return composeMessage();
            }

            @Override
            public void clearDraft() {
                composeModel.clear();
                input.requestFocus();
            }

            @Override
            public boolean send(Object conversation, String text) {
                return ClaudeCard.this.send((Conversation) conversation, text);
            }

            @Override
            public void stop() {
                stopActive();
            }
        };
    }

    /**
     * Re-sends the active conversation's held failed request (the Retry button). The failed send's
     * optimistic user turn was popped by the rollback, so the re-dispatch renders it afresh —
     * exactly like a first send.
     */
    private void retryActive() {
        Conversation conv = active;
        if (conv == null || conv.busy || conv.pendingRetryText == null) {
            return;
        }
        String key = hasApiKey() ? apiKey() : promptForApiKey();
        if (key == null || key.isBlank()) {
            return;
        }
        dispatch(conv, conv.pendingRetryText, key, currentModel());
    }

    /**
     * Has the assistant go on after a request that paused at the round limit (the Continue button):
     * the go-ahead is sent as the person's next message, which the report it follows gives its meaning.
     */
    private void continueActive() {
        Conversation conv = active;
        if (conv == null || conv.busy || !conv.pausedAtLimit) {
            return;
        }
        send(conv, CONTINUE_MESSAGE);
    }

    /** The configured model id for a new request. */
    private String currentModel() {
        return userPreferences().get(PREF_MODEL, AnthropicClient.DEFAULT_MODEL);
    }

    /**
     * Sends (or re-sends) {@code text} on {@code conv}: flips it busy, drives the status strip from the
     * exchange's live progress (turn / tool / retry / elapsed), and on completion records the assistant
     * turn — or, on failure, holds the text for Retry and shows the failure as <em>status</em>, never as
     * a transcript message.
     */
    private void dispatch(Conversation conv, String text, String key, String model) {
        // Amending a conversation browsed from another tile moves it home to
        // this card first, with provenance recorded both ways (ike-issues#1032).
        moveConversationHome(conv);
        // Render the user's message optimistically, remembering where to pop it back to if the send
        // fails — a failed turn must not linger in the transcript (or diverge from the saved history).
        int entryMark = conv.entries.size();
        int markdownMark = conv.markdown.length();
        Instant asked = Instant.now();
        renderUser(conv, text, asked);

        conv.busy = true;
        conv.activity = "Working";
        conv.startNanos = System.nanoTime();
        conv.outcome = null;
        conv.outcomeFailed = false;
        conv.outcomeStopped = false;
        conv.stopRequested = false;
        conv.pendingRetryText = null;
        conv.pausedAtLimit = false;
        conversationList.refresh();
        paneChanged.run();
        if (conv == active) {
            updateInputState();
            updateStatusArea();
        }
        startStatusTimer();

        // A request that reaches the round limit ends with the assistant's report, and Continue sends it on.
        int roundLimit = roundLimit();
        AnthropicClient client = new AnthropicClient(key, model, MAX_TOKENS, roundLimit).effort(configuredEffort()).reportAtLimit();
        List<Map<String, Object>> history = List.copyOf(conv.apiMessages);
        // What this request is made with, and what that changes for the conversation: a Komet installed since
        // its last reply, or other tools. The assistant is told with every request from here on, since its
        // earlier replies say what it could do then; the change is kept once a reply to it has landed.
        ToolChanges.Made madeNow = ToolChanges.now(dev.ikm.komet.framework.KometVersion.current().version(), tools);
        Optional<ToolChanges.Change> changeNow = ToolChanges.change(conv.madeWith, madeNow, history.size());
        List<ToolChanges.Change> changes = new ArrayList<>(conv.toolChanges);
        changeNow.ifPresent(changes::add);
        String aboutThisRequest = network.ike.komet.claude.about.AboutKomet.promptSection(
                dev.ikm.komet.framework.KometVersion.current()) + ToolChanges.section(changes, history, text);
        // why the last request stopped, so a reply with no text says why rather than reading as an answer
        java.util.concurrent.atomic.AtomicReference<String> stopped = new java.util.concurrent.atomic.AtomicReference<>("");
        AskListener listener = new AskListener() {
            @Override
            public void onTurnStart(int turn) {
                setActivity(conv, "Working");
            }

            @Override
            public void onToolCall(int turn, String tool, Map<String, Object> args) {
                LOG.info("Assistant turn {} calls {}", turn, tool);
                setActivity(conv, "Calling " + tool + "…");
            }

            @Override
            public void onDone(String stopReason, int turns, long totalMillis) {
                stopped.set(stopReason + " after " + turns + (turns == 1 ? " turn" : " turns"));
                LOG.info("Assistant reply done: stop {}, {} turns, {} ms", stopReason, turns, totalMillis);
            }

            @Override
            public void onRetry(int turn, int attempt, int maxAttempts, long waitMillis, String reason) {
                setActivity(conv, reason + " — retrying " + attempt + "/" + maxAttempts
                        + " in " + Math.max(1, Math.round(waitMillis / 1000.0)) + "s…");
            }
        };

        conv.task = worker.submit(() -> {
            // An exchange may take correcting turns (dev-decision-tree-blocks): a reply whose
            // decision-tree block Komet cannot read clean, or roll back at every node, goes back to
            // the assistant with the findings, as a compiler's errors go back to a programmer, and
            // the next reply follows the draft in the transcript. Each turn is committed as it lands,
            // so a correction that fails leaves the draft standing.
            answering.set(conv);
            String system = withPaneContext(requestSystem(conv)) + aboutThisRequest;
            List<Map<String, Object>> context = new ArrayList<>(history);
            String message = text;
            Instant messageSaid = asked;
            String lastReply = null;
            String errorMessage = null;
            int rounds = 0;
            boolean askedAgain = false;
            boolean askedShorter = false;
            boolean reachedLimit = false;
            // What the person sends from a sidebar while the first reply is on its way reaches the
            // assistant with its next tool results, and joins the message the reply answers.
            List<String> saidMeanwhile = new ArrayList<>();
            List<String> newlySaid = new ArrayList<>();
            while (true) {
                String reply;
                boolean firstReply = rounds == 0;
                java.util.function.Supplier<List<String>> said = () -> {
                    if (!firstReply || paneSend == null) {
                        return List.of();   // a correcting turn is Komet's own: what is said then waits
                    }
                    List<String> more = paneSend.take(conv);
                    if (!more.isEmpty()) {
                        newlySaid.addAll(more);
                        saidMeanwhile.addAll(more);
                        String question = withAdditions(text, saidMeanwhile);
                        Platform.runLater(() -> showQuestion(conv, entryMark, markdownMark, question, asked));
                    }
                    return more;
                };
                try {
                    reply = client.ask(system, tools, context, message, listener, () -> false, said);
                } catch (Throwable t) {
                    // Catch Throwable: a non-runtime failure (e.g. class-init / ServiceConfigurationError)
                    // must still settle the status strip, not wedge the conversation busy.
                    LOG.error("Claude request failed", t);
                    Throwable root = t;
                    while (root.getCause() != null) {
                        root = root.getCause();
                    }
                    String msg = t.getMessage() != null ? t.getMessage() : t.toString();
                    errorMessage = (root != t && root.getMessage() != null)
                            ? msg + " (" + root.getMessage() + ")" : msg;
                    break;
                } finally {
                    // What reached the assistant is part of the message from here on: asked again,
                    // committed and journaled with it.
                    message = withAdditions(message, newlySaid);
                    newlySaid.clear();
                }
                if (reply == null || reply.isBlank()) {
                    // an empty reply is no answer: a model may end its turn after a tool's result with nothing
                    // written, so it is asked once more; a second empty reply says why it stopped, held for Retry
                    LOG.warn("Assistant returned no text ({}){}", stopped.get(), askedAgain ? "" : "; asking again");
                    if (!askedAgain) {
                        askedAgain = true;
                        setActivity(conv, "The assistant wrote nothing; asking again…");
                        continue;
                    }
                    errorMessage = "the assistant returned no text twice (" + stopped.get() + ")";
                    break;
                }
                boolean cut = stopped.get().startsWith("max_tokens");
                // read here: rewriting a reply's terms is a request of its own, and overwrites why this one stopped
                reachedLimit = stopped.get().startsWith("max_turns");
                if (cut && !askedShorter) {
                    // a reply cut at the output cap ends mid-block: it is not shown, nor read for findings, and the
                    // assistant is asked once for the whole answer more briefly
                    LOG.warn("Assistant reply cut at the output limit ({}); asking for it more briefly", stopped.get());
                    askedShorter = true;
                    setActivity(conv, "The reply was cut off at the output limit; asking for it more briefly…");
                    message = message + "\n\n(Your previous reply to this was cut off at the output limit. Give the whole"
                            + " answer again, more briefly: every block first, complete, then at most three sentences.)";
                    continue;
                }
                // a reply that misnames IKE's own things is rewritten once before it stands; a cut one stands as it is
                String answer = cut ? reply
                        : rewriteFlaggedTerms(conv, client, system, context, message, reply, listener, stopped);
                lastReply = answer;
                Instant answered = Instant.now();
                journalExchange(conv, message, answer);
                context.add(Map.of("role", "user", "content", message));
                context.add(Map.of("role", "assistant", "content", answer));
                boolean correcting = rounds > 0;
                String sent = message;
                Instant sentSaid = messageSaid;
                Platform.runLater(() -> {
                    // The conversation may have been deleted while in flight — do not render or
                    // persist it (a save here would resurrect the deleted file on disk).
                    if (!conversations.contains(conv)) {
                        return;
                    }
                    if (correcting) {
                        renderFeedback(conv, sent, sentSaid);
                    }
                    renderAssistant(conv, answer, answered);
                    conv.apiMessages.add(Map.of("role", "user", "content", sent));
                    conv.turnTimes.add(sentSaid);
                    conv.apiMessages.add(Map.of("role", "assistant", "content", answer));
                    conv.turnTimes.add(answered);
                    // the reply was made with this Komet and these tools; the change they brought, if any, is
                    // the conversation's from now on (once: a correcting round lands here again)
                    if (conv.madeWith != madeNow) {
                        changeNow.ifPresent(conv.toolChanges::add);
                        conv.madeWith = madeNow;
                    }
                    saveConversation(conv);
                });
                // findings on a block cut off mid-way would ask for the wrong correction: a cut reply stands as it is
                Optional<String> feedback = rounds < DecisionTreeFeedback.MAX_ROUNDS && !cut && !reachedLimit
                        ? decisionTreeFeedback(answer) : Optional.empty();
                if (cut) {
                    errorMessage = "the reply was cut off at the output limit";
                }
                if (feedback.isEmpty()) {
                    break;
                }
                setActivity(conv, "Correcting the decision tree…");
                message = feedback.get();
                messageSaid = Instant.now();
                rounds++;
            }
            String finalReply = lastReply;
            String finalError = errorMessage;
            // The person's whole message: what Retry sends again, and what the exchange is titled from.
            String question = withAdditions(text, saidMeanwhile);
            answering.remove();
            rememberDocument(conv);
            int corrections = rounds;
            boolean paused = reachedLimit && finalError == null && finalReply != null;
            long elapsedMillis = (System.nanoTime() - conv.startNanos) / 1_000_000L;
            Platform.runLater(() -> {
                conv.busy = false;
                conv.activity = null;
                conv.task = null;
                if (!conversations.contains(conv)) {
                    stopStatusTimerIfIdle();
                    return;
                }
                if (finalError != null && finalReply == null) {
                    // A failed turn is not part of the conversation: pop the optimistic user bubble so the
                    // transcript stays equal to the committed (and persisted) history. Hold it for Retry.
                    truncateEntries(conv, entryMark, markdownMark);
                    conv.outcomeStopped = conv.stopRequested;
                    conv.outcome = conv.outcomeStopped
                            ? "■ Stopped" : "✕ " + finalError;
                    conv.stopRequested = false;
                    conv.outcomeFailed = true;
                    conv.pendingRetryText = question;
                } else {
                    if (finalError != null) {
                        // A correcting turn failed or was stopped: the draft it would have replaced stands,
                        // with Komet's findings beneath its tree, and nothing is held for Retry.
                        conv.outcomeStopped = conv.stopRequested;
                        conv.outcome = conv.outcomeStopped
                                ? "■ Stopped; the first reply stands"
                                : finalError.startsWith("the reply was cut")
                                ? "✓ Replied in " + formatElapsed(elapsedMillis) + "; " + finalError
                                : "✓ Replied in " + formatElapsed(elapsedMillis) + "; the correction failed: " + finalError;
                    } else if (paused) {
                        conv.outcomeStopped = false;
                        conv.outcome = pausedOutcome(roundLimit, formatElapsed(elapsedMillis));
                    } else {
                        conv.outcomeStopped = false;
                        conv.outcome = "✓ Replied in " + formatElapsed(elapsedMillis)
                                + (corrections == 0 ? "" : corrections == 1 ? ", corrected once" : ", corrected twice");
                    }
                    conv.pausedAtLimit = paused;
                    conv.stopRequested = false;
                    conv.outcomeFailed = false;
                    conv.pendingRetryText = null;
                    requestExchangeTitle(conv, question, finalReply, key, model);
                }
                conversationList.refresh();
                paneChanged.run();
                if (conv == active) {
                    updateInputState();
                    updateStatusArea();
                    input.requestFocus();
                }
                if (paneSend != null) {
                    // A reply that landed is followed by the next message queued in the sidebar, if any.
                    paneSend.settled(conv, !conv.outcomeFailed && !conv.outcomeStopped);
                }
                stopStatusTimerIfIdle();
            });
        });
    }

    /**
     * Records one completed exchange in the conversation's journal (#807), write-after-success and
     * off the FX thread: two prose elements and one new manifest version (appendExchange bootstraps
     * the vocabulary itself). A store failure degrades to JSON-only — the conversation itself must
     * never be lost to it — and is said once per conversation through Komet's alert stream.
     */
    private void journalExchange(Conversation conv, String question, String reply) {
        try {
            conv.journalAnchor = journalStore.appendExchange(conv.journalAnchor, conv.name, question, reply);
        } catch (Throwable je) {
            LOG.warn("Journal write failed; conversation persists as JSON only", je);
            if (!conv.journalFailureAlerted) {
                conv.journalFailureAlerted = true;
                AlertStreams.getRoot().dispatch(AlertObject.makeError(
                        "Conversation not recorded in the knowledge base",
                        "The exchange in “" + conv.name + "” is kept in the conversation's own file, but "
                                + "writing its journal into the knowledge base failed: "
                                + (je.getMessage() != null ? je.getMessage() : je.getClass().getSimpleName())
                                + ". Later exchanges are tried again; this is said once per conversation.",
                        je));
            }
        }
    }

    /**
     * Komet's findings on the decision-tree blocks of a reply, as the message that asks the assistant
     * to correct them; empty when the reply has no such block, every block reads clean and rolls back
     * at every node, or the card has no view to read identities by. Worker thread; a failure of the
     * reader itself is logged and never fails the reply.
     */
    private Optional<String> decisionTreeFeedback(String reply) {
        if (reply == null || (DecisionTreeFeedback.blocks(reply).isEmpty()
                && network.ike.komet.claude.complexconcept.ComplexConceptFeedback.blocks(reply).isEmpty()
                && network.ike.komet.claude.anf.AnfFeedback.blocks(reply).isEmpty())) {
            return Optional.empty();
        }
        ViewProperties vp = safeViewProperties();
        if (vp == null) {
            return Optional.empty();
        }
        try {
            return network.ike.komet.claude.documenttools.DocumentFindings.ofReply(reply, vp.calculator());
        } catch (RuntimeException e) {
            LOG.warn("Could not read the reply's blocks for feedback", e);
            return Optional.empty();
        }
    }

    /**
     * Asks for a short generated title naming the completed exchange (KEC
     * design: numbered named turns) — a one-shot, tool-free call off the
     * FX thread. The title is transcript content: it persists in the
     * conversation payload and renders as the exchange header. Best-effort;
     * a failed title leaves the numbered question preview in place.
     */
    private void requestExchangeTitle(Conversation conv, String question,
                                      String answer, String key, String model) {
        long userTurns = conv.apiMessages.stream()
                .filter(m -> "user".equals(String.valueOf(m.get("role"))))
                .filter(m -> !DecisionTreeFeedback.isFeedback(String.valueOf(m.get("content")))).count();
        int ordinal = (int) userTurns - 1;
        requestExchangeTitleFor(conv, ordinal, question, answer, key, model);
    }

    private void requestExchangeTitleFor(Conversation conv, int ordinal,
                                         String question, String answer,
                                         String key, String model) {
        // A card being closed takes no new work (knowledgeLayoutUnbindOnClose); its exchange goes untitled.
        if (ordinal < 0 || conv.turnTitles.containsKey(ordinal) || worker.isShutdown()) {
            return;
        }
        worker.submit(() -> {
            try {
                AnthropicClient titler = new AnthropicClient(key, model, 64);
                String prompt = "Title this exchange in 3 to 6 words. Reply with"
                        + " the title only — no quotes, no punctuation at the"
                        + " end.\n\nQuestion: " + clip(question, 500)
                        + "\n\nAnswer: " + clip(answer, 800);
                String raw = titler.ask("You title conversation exchanges"
                        + " concisely.", List.of(), prompt);
                String title = raw == null ? "" : raw.strip()
                        .replaceAll("^[\"']+|[\"'.]+$", "")
                        .replaceAll("\\s+", " ");
                if (title.isBlank()) {
                    return;
                }
                String settled = clip(title, 60);
                Platform.runLater(() -> {
                    conv.turnTitles.put(ordinal, settled);
                    saveConversation(conv);
                    if (conv == active) {
                        surface.setExchangeTitle(ordinal, settled);
                    }
                });
            } catch (Exception e) {
                LOG.debug("Exchange title generation failed", e);
            }
        });
    }

    private static String clip(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max);
    }

    /** A message with what the person said after sending it, each addition a paragraph of its own. */
    private static String withAdditions(String message, List<String> additions) {
        return additions.isEmpty() ? message : message + "\n\n" + String.join("\n\n", additions);
    }

    /**
     * Draws the message a reply is on its way to again, now that the person has added to it and the
     * addition has reached the assistant: the transcript shows what the reply answers.
     */
    private void showQuestion(Conversation conv, int entryMark, int markdownMark, String question, Instant asked) {
        // Only while the message is the exchange's last entry: nothing drawn after it is taken back.
        if (!conversations.contains(conv) || conv.entries.size() != entryMark + 1) {
            return;
        }
        truncateEntries(conv, entryMark, markdownMark);
        renderUser(conv, question, asked);
    }

    /** Pops entries/markdown back to a mark — removes a failed turn's optimistic user bubble. */
    private void truncateEntries(Conversation conv, int entryMark, int markdownMark) {
        while (conv.entries.size() > entryMark) {
            conv.entries.remove(conv.entries.size() - 1);
        }
        if (conv.markdown.length() > markdownMark) {
            conv.markdown.setLength(markdownMark);
        }
        if (conv == active) {
            surface.truncateTurns(entryMark);
            refreshMatchesIfFinding();
            refreshPreviewIfOpen();
        }
    }

    /**
     * Rewrites a reply once when it uses a term that misnames something in this knowledge base,
     * such as "ontology" (knowledge-graphlet/komet-claude-plugin#2). The model is asked again with
     * the flagged reply in its context and no tools, so the rewrite cannot repeat a proposal. Only
     * the rewrite reaches the transcript and the journal. The original reply stands when it is
     * clean, or when the rewrite fails, comes back empty, or is cut off at the output limit.
     *
     * @param conv     the conversation, for its activity line
     * @param client   the client the reply came from
     * @param system   the system prompt the reply was asked with
     * @param context  the messages before this exchange
     * @param message  the user message the reply answers
     * @param reply    the reply to check
     * @param listener the exchange's listener
     * @param stopped  why the last request stopped, which the listener sets
     * @return the rewritten reply, or {@code reply} itself
     */
    private String rewriteFlaggedTerms(Conversation conv, AnthropicClient client, String system,
                                       List<Map<String, Object>> context, String message, String reply,
                                       AskListener listener,
                                       java.util.concurrent.atomic.AtomicReference<String> stopped) {
        List<TerminologyGuard.Hit> hits = terminologyGuard.scan(reply);
        if (hits.isEmpty()) {
            return reply;
        }
        LOG.info("Assistant reply uses {}; asking for a rewrite",
                hits.stream().map(TerminologyGuard.Hit::matched).distinct().toList());
        setActivity(conv, "Rewriting a misnamed term…");
        List<Map<String, Object>> rewriteContext = new ArrayList<>(context);
        rewriteContext.add(Map.of("role", "user", "content", message));
        rewriteContext.add(Map.of("role", "assistant", "content", reply));
        try {
            String rewritten = client.ask(system, List.of(), rewriteContext,
                    TerminologyGuard.correctionInstruction(hits), listener);
            if (rewritten != null && !rewritten.isBlank() && !stopped.get().startsWith("max_tokens")) {
                return rewritten;
            }
            LOG.warn("Terminology rewrite came back {}; keeping the reply as written",
                    rewritten == null || rewritten.isBlank() ? "empty" : "cut off");
        } catch (Throwable rewriteFailure) {
            LOG.warn("Terminology rewrite failed; keeping the reply as written", rewriteFailure);
        }
        return reply;
    }

    /** Sets the live activity for {@code conv} (off-thread safe) and refreshes the strip if it is active. */
    private void setActivity(Conversation conv, String activity) {
        conv.activity = activity;
        Platform.runLater(() -> {
            if (conv == active) {
                updateStatusArea();
            }
        });
    }

    /** Renders the status strip for the active conversation (the working clock, or the settled outcome). */
    private void updateStatusArea() {
        if (active != null && active.busy) {
            long seconds = Math.max(0, (System.nanoTime() - active.startNanos) / 1_000_000_000L);
            String base = (active.activity != null) ? active.activity : "Working";
            statusLabel.setText(base + " · " + seconds + "s");
            statusLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: -fx-text-base-color;");
            statusLabel.setTooltip(new Tooltip(statusLabel.getText()));
            setRetryVisible(false);
            setContinueVisible(false);
            setStopVisible(true);
        } else if (active != null && active.outcome != null) {
            statusLabel.setText(active.outcome);
            statusLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: "
                    + (active.outcomeStopped || active.pausedAtLimit ? "-fx-text-base-color"
                            : active.outcomeFailed ? "#c62828" : "#2e7d32")
                    + ";");
            // The failure message (cause + status-page URL) can outrun the strip width; the tooltip keeps
            // the full text reachable since failures are not in the transcript.
            statusLabel.setTooltip(new Tooltip(active.outcome));
            setStopVisible(false);
            boolean canRetry = active.outcomeFailed && active.pendingRetryText != null;
            setRetryVisible(canRetry);
            setContinueVisible(active.pausedAtLimit && !canRetry);
            if (canRetry) {
                String preview = active.pendingRetryText.length() > 60
                        ? active.pendingRetryText.substring(0, 60).trim() + "…" : active.pendingRetryText;
                retryButton.setTooltip(new Tooltip("Resend: " + preview));
            }
        } else {
            statusLabel.setText("");
            statusLabel.setStyle("-fx-font-size: 11px;");
            statusLabel.setTooltip(null);
            setRetryVisible(false);
            setContinueVisible(false);
            setStopVisible(false);
        }
    }

    /**
     * The status strip's row: the line that says where a request stands, then the buttons that act on it.
     * A button keeps its whole width and the line gives way with an ellipsis, since the line can be long
     * and the row narrow: in the sidebar, Continue beside a long line was drawn as "…" (2026-12-22).
     *
     * @param status  the line
     * @param spacer  what keeps the buttons at the right
     * @param buttons the buttons, in order
     * @return the row
     */
    static HBox statusRow(Label status, Region spacer, Button... buttons) {
        HBox row = new HBox(8, status, spacer);
        for (Button button : buttons) {
            button.setMinWidth(Region.USE_PREF_SIZE);
            row.getChildren().add(button);
        }
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(2, 8, 0, 8));
        return row;
    }

    private void setContinueVisible(boolean visible) {
        continueButton.setVisible(visible);
        continueButton.setManaged(visible);
    }

    /** The system property that sets how many rounds one request may take, for a rehearsal or a check of the limit. */
    static final String ROUND_LIMIT_PROPERTY = "komet.assistant.rounds";

    /**
     * How many rounds of tool calls one request may take before it ends with a report: the client's
     * default, or what {@value #ROUND_LIMIT_PROPERTY} says, at least 2.
     */
    static int roundLimit() {
        return Math.max(2, Integer.getInteger(ROUND_LIMIT_PROPERTY, AnthropicClient.DEFAULT_MAX_TURNS));
    }

    /**
     * What the status strip says when a request ended at the round limit with the assistant's report:
     * short, since Continue stands beside it and the reply itself says where the work stands.
     *
     * @param rounds  the limit
     * @param elapsed how long the request ran, as the strip writes a duration
     * @return the line
     */
    static String pausedOutcome(int rounds, String elapsed) {
        return "Paused after " + rounds + " rounds, " + elapsed;
    }

    private void setRetryVisible(boolean visible) {
        retryButton.setVisible(visible);
        retryButton.setManaged(visible);
    }

    private void setStopVisible(boolean visible) {
        // In a sidebar the stop control is the Send button itself (AssistantPaneSendHelper).
        stopButton.setVisible(visible && !paneMode);
        stopButton.setManaged(visible && !paneMode);
    }

    /**
     * Stops the active conversation's in-flight generation: marks the
     * stop as deliberate so the completion handler settles the strip at
     * "■ Stopped" (prompt held for Retry, optimistic bubble popped —
     * the transcript stays equal to committed history), then cancels
     * the interrupt-aware worker. No-op when nothing is in flight.
     */
    private void stopActive() {
        if (active == null || !active.busy || active.task == null) {
            return;
        }
        active.stopRequested = true;
        active.task.cancel(true);
    }

    /** Starts the 1 Hz elapsed clock if it is not already running. */
    private void startStatusTimer() {
        if (statusTimer != null && statusTimer.getStatus() != Animation.Status.RUNNING) {
            statusTimer.play();
        }
    }

    /** Stops the elapsed clock once no conversation is in flight. */
    private void stopStatusTimerIfIdle() {
        if (statusTimer != null && conversations.stream().noneMatch(c -> c.busy)) {
            statusTimer.stop();
        }
    }

    /** Formats an elapsed duration compactly: {@code "820 ms"} or {@code "2.3 s"}. */
    private static String formatElapsed(long millis) {
        return (millis < 1000) ? millis + " ms" : String.format("%.1f s", millis / 1000.0);
    }

    /**
     * Reflects only the <em>active</em> conversation's in-flight state on the shared input. Other
     * conversations keep running in parallel; the rail spinner shows which ones are thinking.
     */
    private void updateInputState() {
        boolean busy = active != null && active.busy;
        if (paneSend != null) {
            // A sidebar's compose surface stays open during a reply: what is written then is queued.
            paneSend.refresh();
            return;
        }
        input.setDisable(busy);
        sendButton.setDisable(busy);
        sendButton.setText(busy ? "Working…" : "Send");
    }

    /*******************************************************************************
     *  Conversations                                                              *
     ******************************************************************************/

    /** Makes {@code conv} active: repoints the live refs and re-renders the transcript. */
    /**
     * Retrofits generated titles onto exchanges that predate the titling
     * convention (KEC discipline: modernize existing data to new
     * conventions when the chance arises). Best-effort and quiet — no
     * key, no work; already-titled exchanges are skipped.
     */
    private void retrofitExchangeTitles(Conversation conv) {
        if (!hasApiKey()) {
            return;
        }
        String key = apiKey();
        String model = currentModel();
        int ordinal = -1;
        String question = null;
        for (Map<String, Object> message : List.copyOf(conv.apiMessages)) {
            String content = String.valueOf(message.get("content"));
            if ("user".equals(String.valueOf(message.get("role")))) {
                if (DecisionTreeFeedback.isFeedback(content)) {
                    continue;   // Komet's own turn: part of the exchange it corrects, not a new one
                }
                ordinal++;
                question = content;
            } else if (question != null
                    && !conv.turnTitles.containsKey(ordinal)) {
                requestExchangeTitleFor(conv, ordinal, question, content,
                        key, model);
            }
        }
    }

    private void activate(Conversation conv) {
        retrofitExchangeTitles(conv);
        // Leaving the current conversation: remember its equivalent place, so switching back
        // returns exactly where the reader left it (#943). A still-pending restore means the
        // reader never returned there this session — its loaded viewpoint stays authoritative.
        if (active != null && surface != null && !pendingViewpointRestore.contains(active.id)) {
            DocumentSurface.Viewpoint viewpoint = surface.viewpoint();
            if (viewpoint != null) {
                viewpoints.put(active.id, viewpoint);
            }
        }
        active = conv;
        entries = conv.entries;
        transcriptMarkdown = conv.markdown;
        if (conversationList.getSelectionModel().getSelectedItem() != conv) {
            conversationList.getSelectionModel().select(conv);
        }
        refreshTranscript(false);
        updateInputState();
        updateStatusArea();
        showOffers();
        paneChanged.run();
    }

    /** Creates a fresh conversation (with the intro) and makes it active. */
    private void newConversation() {
        // New conversations always belong to this card: leave any browsed
        // tile and return the rail to the home store, then create as usual.
        if (tileSelector != null && tileSelector.getValue() != null
                && !tileSelector.getValue().own()) {
            tileSelector.getSelectionModel().select(0);
        }
        Conversation conv = new Conversation(UUID.randomUUID().toString(), "New conversation");
        conv.entries.add(new MarkdownRichText.Entry(MarkdownRichText.Role.ASSISTANT,
                "Ask about the concepts in your open knowledge base. "
                        + "I answer by running queries against the active view — "
                        + "I won't invent codes or relationships — and what I propose to change "
                        + "waits for you to publish or commit it. "
                        + (hasApiKey()
                                ? "Type a question below to begin."
                                : "Set your Anthropic API key in Assistant settings (the "
                                        + (paneMode ? "gear" : "sliders") + " button) to begin."),
                false));
        conversations.add(conv);
        activate(conv);
    }

    /**
     * Renames the active conversation (double-click on the rail): in a dialog in the card, in its row of the
     * list in the pane.
     */
    private void renameActive() {
        if (active == null || renaming == active) {
            return;
        }
        if (!paneMode) {
            TextInputDialog dialog = new TextInputDialog(active.name);
            dialog.setTitle("Rename conversation");
            dialog.setHeaderText(null);
            dialog.setContentText("Name:");
            dialog.initOwner(ownerWindow());
            dialog.showAndWait().ifPresent(name -> {
                if (!name.isBlank()) {
                    active.name = name.trim();
                    active.named = true;
                    active.userNamed = true;
                    conversationList.refresh();
                    paneChanged.run();
                    saveConversation(active);
                }
            });
            return;
        }
        finishRename(true);
        renaming = active;
        renameField.setText(railLabel(active));
        renameField.selectAll();
        conversationList.refresh();
    }

    /** Ends the rename in the list: the row shows its title again, the typed one when {@code commit}. */
    private void finishRename(boolean commit) {
        if (renaming == null) {
            return;
        }
        Conversation conversation = renaming;
        renaming = null;
        if (commit) {
            renameConversation(conversation, renameField.getText());
        }
        conversationList.refresh();
    }

    /** Gives a conversation the name the person typed; a blank or unchanged name leaves it as it was. */
    private void renameConversation(Conversation conversation, String name) {
        String trimmed = name.trim();
        if (trimmed.isEmpty() || trimmed.equals(railLabel(conversation))) {
            return;
        }
        conversation.name = trimmed;
        conversation.named = true;
        conversation.userNamed = true;
        conversationList.refresh();
        paneChanged.run();
        saveConversation(conversation);
    }

    /**
     * Moves the active conversation to the plugin's Trash (KEC 2026-10-23): it leaves the rail at
     * once, and is deleted for good, with its journal in the knowledge base, when the Trash is
     * emptied; until then Put Back returns it.
     */
    private void moveActiveToTrash() {
        if (active != null) {
            moveToTrash(active);
        }
    }

    /**
     * Moves a conversation to the Trash, from the open card that lists it, or from its card's index
     * when none does. Call on the JavaFX thread.
     *
     * @param conversation the conversation
     * @return whether it was moved
     */
    static boolean moveToTrash(ConversationStorage.Indexed conversation) {
        for (java.lang.ref.WeakReference<ClaudeCard> ref : OPEN) {
            ClaudeCard card = ref.get();
            Conversation listed = card == null ? null : card.listed(conversation.id());
            if (listed != null) {
                return card.moveToTrash(listed);
            }
        }
        try {
            KometPreferences entry = conversation.card().node(INDEX_NODE).node(conversation.id());
            long now = System.currentTimeMillis();
            entry.put(KEY_TRASHED, Long.toString(now));
            entry.sync();
            PluginTrash.moveToTrash(trashEntry(conversation.id(), conversation.title(), now, entry,
                    conversation.payload() == null ? "" : conversation.payload().toString(), entry.get(KEY_ANCHOR, "")));
            return true;
        } catch (BackingStoreException | RuntimeException e) {
            LOG.warn("Could not move conversation {} to the Trash", conversation.id(), e);
            return false;
        }
    }

    /** The conversation of an id that this card lists, or {@code null}. */
    private Conversation listed(String id) {
        return conversations.stream().filter(conv -> conv.id.equals(id)).findFirst().orElse(null);
    }

    /**
     * Shows a conversation's file again in the open cards that list it, once an import has replaced
     * it. Call on the JavaFX thread.
     *
     * @param id      the conversation's id
     * @param payload its file
     */
    static void reload(String id, Path payload) {
        for (java.lang.ref.WeakReference<ClaudeCard> ref : OPEN) {
            ClaudeCard card = ref.get();
            Conversation listed = card == null ? null : card.listed(id);
            if (listed == null) {
                continue;
            }
            boolean wasActive = card.active == listed;
            int at = card.conversations.indexOf(listed);
            Conversation again = card.loadConversation(payload);
            if (again == null) {
                continue;
            }
            again.homeNode = listed.homeNode;
            again.homeDir = listed.homeDir;
            card.conversations.remove(again);
            card.conversations.set(at, again);
            if (wasActive) {
                card.activate(again);
            }
        }
    }

    /** Gives the imported conversations that are waiting to the assistant card last opened, when one is open. Call on the JavaFX thread. */
    static void takeInImported() {
        for (int i = OPEN.size() - 1; i >= 0; i--) {
            ClaudeCard card = OPEN.get(i).get();
            if (card != null && card.conversationList != null && card.fxObject().getScene() != null
                    && (card.tileSelector == null || card.tileSelector.getValue() == null || card.tileSelector.getValue().own())) {
                card.takeInWaiting();
                return;
            }
        }
    }

    /** Takes in the imported conversations that are waiting, as this card's own, last in its list. */
    private void takeInWaiting() {
        Path dir = conversationsDir();
        for (ConversationStorage.Waiting waiting : ConversationStorage.takeWaiting()) {
            try {
                Conversation taken = loadConversation(waiting.json());
                if (taken == null) {
                    continue;
                }
                String fileName = "conversation-" + waiting.id() + ".json";
                if (dir != null) {
                    Files.writeString(dir.resolve(fileName), waiting.json(), StandardCharsets.UTF_8);
                    writeIndexEntry(preferences(), taken, fileName);
                    preferences().sync();
                }
            } catch (IOException | BackingStoreException e) {
                LOG.warn("Could not keep the imported conversation {}", waiting.id(), e);
            }
        }
    }

    private boolean moveToTrash(Conversation toTrash) {
        int idx = conversations.indexOf(toTrash);
        // Cancel any in-flight request: the worker is interrupt-aware, and the completion handler's
        // liveness guard already skips persistence for a conversation no longer in the list.
        if (toTrash.task != null) {
            toTrash.task.cancel(true);
        }
        network.ike.komet.document.DocumentPairing.pair(toTrash.id, null);
        boolean trashed = trashConversation(toTrash);
        conversations.remove(toTrash);
        if (conversations.isEmpty()) {
            newConversation();
        } else if (toTrash == active) {
            activate(conversations.get(Math.min(idx, conversations.size() - 1)));
        }
        statusLabel.setText(trashed ? "Moved “" + railLabel(toTrash) + "” to the Trash."
                : "“" + railLabel(toTrash) + "” was never saved, so there is nothing to keep in the Trash.");
        statusLabel.setTooltip(null);
        return trashed;
    }

    /** Shows the Trash's conversation count on its button. */
    private void refreshTrashButton() {
        if (trashButton == null) {
            return;
        }
        long count = PluginTrash.entries().stream().filter(e -> e.kind() == PluginTrash.Kind.CONVERSATION).count();
        String glyph = paneMode ? "" : "🗑 ";   // the pane's history footer draws its own bin
        trashButton.setText(count == 0 ? glyph + "Trash" : glyph + "Trash (" + count + ")");
    }

    /** The name the rail shows for a conversation: its first exchange's title unless it was renamed. */
    private static String railLabel(Conversation c) {
        String generated = c.turnTitles.get(0);
        return (generated != null && !c.userNamed) ? generated : c.name;
    }

    /**
     * Marks a conversation trashed in its home index and records it in the Trash.
     *
     * @return whether there was a saved conversation to trash
     */
    private boolean trashConversation(Conversation conv) {
        KometPreferences home = conv.homeNode != null ? conv.homeNode : preferences();
        Path dir = conv.homeDir != null ? conv.homeDir : conversationsDir();
        try {
            KometPreferences index = home.node(INDEX_NODE);
            if (!index.nodeExists(conv.id)) {
                return false;
            }
            KometPreferences entry = index.node(conv.id);
            long now = System.currentTimeMillis();
            entry.put(KEY_TRASHED, Long.toString(now));
            entry.sync();
            String file = entry.get(KEY_FILE, "");
            PluginTrash.moveToTrash(trashEntry(conv.id, railLabel(conv), now, entry,
                    dir == null || file.isBlank() ? "" : dir.resolve(file).toString(),
                    conv.journalAnchor == null ? entry.get(KEY_ANCHOR, "") : conv.journalAnchor.asUuidArray()[0].toString()));
            return true;
        } catch (Exception e) {
            LOG.warn("Could not move conversation {} to the Trash", conv.id, e);
            return false;
        }
    }

    private static PluginTrash.Entry trashEntry(String id, String name, long when, KometPreferences indexEntry,
                                                String file, String journalAnchor) {
        return new PluginTrash.Entry(id, PluginTrash.Kind.CONVERSATION, name, when,
                PluginTrash.relativePath(indexEntry), List.of(KEY_TRASHED, KEY_HIDDEN), true, "", file, journalAnchor);
    }

    /**
     * Brings into the Trash the conversations an earlier Delete only hid, so emptying the Trash
     * deletes them too; their payload's last change dates them.
     */
    private void adoptHiddenIntoTrash(KometPreferences cardNode, Path dir) {
        try {
            KometPreferences index = cardNode.node(INDEX_NODE);
            for (String id : index.childrenNames()) {
                KometPreferences entry = index.node(id);
                if (!"true".equals(entry.get(KEY_HIDDEN, "")) || !entry.get(KEY_TRASHED, "").isBlank()
                        || !entry.get(KEY_MOVED_TO, "").isBlank() || PluginTrash.contains(id)) {
                    continue;
                }
                String file = entry.get(KEY_FILE, "");
                Path payload = file.isBlank() ? null : dir.resolve(file);
                long when = payload != null && Files.isRegularFile(payload) ? Files.getLastModifiedTime(payload).toMillis() : 0L;
                entry.put(KEY_TRASHED, Long.toString(when));
                entry.sync();
                PluginTrash.moveToTrash(trashEntry(id, entry.get(KEY_NAME, id), when, entry,
                        payload == null ? "" : payload.toString(), entry.get(KEY_ANCHOR, "")));
            }
        } catch (Exception e) {
            LOG.warn("Could not bring hidden conversations of {} into the Trash", cardNode, e);
        }
    }

    /** Shows a conversation of this card again when it is put back from the Trash. */
    private void putBackFromTrash(PluginTrash.Entry item) {
        if (item.kind() != PluginTrash.Kind.CONVERSATION || item.file().isBlank()) {
            return;
        }
        String own = PluginTrash.relativePath(preferences().node(INDEX_NODE));
        if (!item.node().startsWith(own + "/")) {
            return;
        }
        Platform.runLater(() -> {
            if (conversations.stream().anyMatch(c -> c.id.equals(item.id()))) {
                return;
            }
            Conversation restored = loadConversation(Path.of(item.file()));
            if (restored != null) {
                activate(restored);
            }
        });
    }

    /*******************************************************************************
     *  Persistence — this card's OWN prefs-node directory (per-instance sandbox)  *
     ******************************************************************************/

    /** This card's preferences-node directory, created on demand; null if the store is not directory-backed. */
    private Path conversationsDir() {
        Optional<Path> dir = preferences().directory();
        if (dir.isEmpty()) {
            return null;
        }
        try {
            Files.createDirectories(dir.get());
            return dir.get();
        } catch (IOException e) {
            LOG.warn("Could not create conversations dir {}", dir.get(), e);
            return null;
        }
    }

    /** Persists one conversation (skips empties); files are named by id, flat in the node directory. */
    private void saveConversation(Conversation conv) {
        if (conv == null || conv.apiMessages.isEmpty()) {
            return;
        }
        Path dir = conv.homeDir != null ? conv.homeDir : conversationsDir();
        if (dir == null) {
            return;
        }
        KometPreferences home =
                conv.homeNode != null ? conv.homeNode : preferences();
        writeIndexEntry(home, conv, "conversation-" + conv.id + ".json");
        try {
            Map<String, Object> dto = new LinkedHashMap<>();
            dto.put("id", conv.id);
            dto.put("name", conv.name);
            dto.put("turns", conv.apiMessages);
            dto.put("times", ConversationTimes.saved(conv.turnTimes));
            if (conv.madeWith != null) {
                dto.put("madeWith", ToolChanges.saved(conv.madeWith));
            }
            if (!conv.toolChanges.isEmpty()) {
                dto.put("toolChanges", ToolChanges.saved(conv.toolChanges));
            }
            if (conv.pairedDocument != null) {
                dto.put("paired", conv.pairedDocument.asUuidArray()[0].toString());
            }
            if (!conv.turnTitles.isEmpty()) {
                Map<String, String> titles = new LinkedHashMap<>();
                conv.turnTitles.forEach((k, v) -> titles.put(String.valueOf(k), v));
                dto.put("titles", titles);
            }
            PublicId anchor = conv.journalAnchor;
            if (anchor != null) {
                dto.put("journalAnchor", anchor.leastUuid().toString());
            }
            String json = Json.stringify(dto);
            Files.writeString(dir.resolve("conversation-" + conv.id + ".json"), json, StandardCharsets.UTF_8);
        } catch (Exception e) {
            LOG.warn("Could not save conversation {}", conv.id, e);
        }
    }

    /** One selectable tile in the selector; label is the display identity. */
    private record TileRef(KometPreferences node, String label, boolean own) {
        @Override
        public String toString() {
            return own ? label + " (this tile)" : label;
        }
    }

    /**
     * Mints this tile's durable display name once, per the naming convention (KEC 2026-08-17):
     * <em>kind of card + sequence</em> — "Assistant Card N", the next sequence past every
     * sibling's. A pre-convention label ("Tile · <timestamp>") migrates forward on first open —
     * the forward-compatibility discipline: modernize to the new convention when we can. The
     * broader knowledge-base / journal / card / conversation naming model is a wishlist design
     * item; this is its card-tile corner.
     */
    private void ensureTileLabel() {
        String current = preferences().get(TILE_LABEL_KEY, "");
        boolean mint = current.isBlank() || current.startsWith("Tile · ");
        if (!mint) {
            // Collision repair (ike-issues#1046): tiles minted while their siblings were
            // invisible (unsynced identity writes) carry duplicate labels. The yielding tile
            // is chosen by a deterministic node-name tie-break, so exactly one re-mints no
            // matter which opens first.
            for (KometPreferences tile : assistantTiles()) {
                // Card child nodes all share one name; the WINDOW node is the identity.
                if (current.equals(tile.get(TILE_LABEL_KEY, ""))
                        && preferences().parent() != null && tile.parent() != null
                        && preferences().parent().name().compareTo(tile.parent().name()) > 0) {
                    mint = true;
                    break;
                }
            }
        }
        if (!mint) {
            syncIdentity();
            return;
        }
        int next = 1;
        java.util.regex.Pattern named = java.util.regex.Pattern.compile("Assistant Card (\\d+)");
        for (KometPreferences tile : assistantTiles()) {
            java.util.regex.Matcher m = named.matcher(tile.get(TILE_LABEL_KEY, ""));
            if (m.matches()) {
                next = Math.max(next, Integer.parseInt(m.group(1)) + 1);
            }
        }
        preferences().put(TILE_LABEL_KEY, "Assistant Card " + next);
        syncIdentity();
    }

    /**
     * Flushes the tile's identity (marker + label) to the backing store — sibling discovery
     * reads the store, so an unsynced tile is invisible to every scan until the next flush:
     * the root cause of duplicate "Assistant Card 1" tiles (ike-issues#1046).
     */
    private void syncIdentity() {
        try {
            preferences().sync();
        } catch (BackingStoreException e) {
            LOG.warn("Could not sync the tile identity", e);
        }
    }

    /** Rebuilds the selector's items: this tile first, then siblings by label. */
    private void refreshTileSelector() {
        TileRef selected = tileSelector.getValue();
        List<TileRef> items = new ArrayList<>();
        items.add(new TileRef(preferences(),
                preferences().get(TILE_LABEL_KEY, "This tile"), true));
        for (KometPreferences tile : assistantTiles()) {
            items.add(new TileRef(tile,
                    tile.get(TILE_LABEL_KEY, "Tile " + tile.name()), false));
        }
        // Sibling rows carry their content signal always, and their identity tail ONLY when
        // labels collide (ike-issues#1046; tails on unique labels are clutter — KEC
        // 2026-08-18). Each tile is a distinct journal_card_<uuid> node; the tail proves
        // same-labeled tiles are different items, and the LOADABLE conversation count says
        // whether an identically-labeled tile is genuinely empty.
        java.util.Map<String, Long> rawLabelCounts = items.stream().collect(
                java.util.stream.Collectors.groupingBy(TileRef::label,
                        java.util.stream.Collectors.counting()));
        for (int i = 0; i < items.size(); i++) {
            TileRef ref = items.get(i);
            if (ref.own()) {
                continue;
            }
            String identity = "";
            if (rawLabelCounts.get(ref.label()) > 1) {
                String windowName = ref.node().parent() == null
                        ? ref.node().name() : ref.node().parent().name();
                identity = " · " + (windowName.length() > 4
                        ? windowName.substring(windowName.length() - 4) : windowName);
            }
            int count = conversationCount(ref.node());
            items.set(i, new TileRef(ref.node(),
                    ref.label() + identity + " — " + count
                            + (count == 1 ? " conversation" : " conversations"),
                    ref.own()));
        }
        tileSelector.getItems().setAll(items);
        if (selected == null || items.stream().noneMatch(selected::equals)) {
            tileSelector.getSelectionModel().select(0);
        } else {
            tileSelector.getSelectionModel().select(selected);
        }
    }

    /** Replaces the conversation list with the selected tile's store. */
    private void showTile(TileRef tile) {
        conversations.clear();
        if (tile.own()) {
            loadConversations();
        } else {
            Optional<Path> dir = tile.node().directory();
            dir.ifPresent(path -> loadTile(tile.node(), path, true));
        }
        if (!conversations.isEmpty()) {
            activate(conversations.get(conversations.size() - 1));
        } else {
            // Nothing loadable here: the transcript must not keep showing the PREVIOUS
            // tile's conversation — a leftover reads as this tile's content (KEC 2026-08-18).
            Conversation none = new Conversation(UUID.randomUUID().toString(), "No conversation");
            none.entries.add(new MarkdownRichText.Entry(MarkdownRichText.Role.ASSISTANT,
                    "No conversations in this tile.", false));
            activate(none);
        }
    }

    /**
     * Writes/refreshes the authoritative index record for a conversation
     * into the given card's index — name, the explicit payload-file
     * pointer, last-active, and the journal anchor. The index is the
     * only discovery path; the payload file is reached through
     * {@link #KEY_FILE}, never by naming convention.
     */
    private static void writeIndexEntry(KometPreferences cardNode,
                                        Conversation conv, String fileName) {
        KometPreferences entry = cardNode.node(INDEX_NODE).node(conv.id);
        entry.put(KEY_NAME, conv.name == null ? "" : conv.name);
        entry.put(KEY_FILE, fileName);
        entry.put(KEY_LAST_ACTIVE, Long.toString(System.currentTimeMillis()));
        PublicId anchor = conv.journalAnchor;
        if (anchor != null) {
            entry.put(KEY_ANCHOR, anchor.leastUuid().toString());
        }
        entry.remove(KEY_MOVED_TO);
    }

    /**
     * Loads the conversations a tile's index declares, most recently
     * active first, skipping records marked moved elsewhere. Own-tile
     * loads adopt any pre-index payload files exactly once — the one
     * sanctioned convention read, existing to write explicit pointers
     * for history created before the index existed.
     *
     * @param cardNode the tile's preferences node
     * @param dir      the tile's payload directory
     * @param foreign  whether the tile is another card's (sets home)
     */
    private void loadTile(KometPreferences cardNode, Path dir, boolean foreign) {
        if (dir == null) {
            return;
        }
        if (!foreign) {
            adoptPreIndexPayloads(cardNode, dir);
            adoptHiddenIntoTrash(cardNode, dir);
        }
        record Row(String id, String file, long lastActive) {}
        List<Row> rows = new ArrayList<>();
        try {
            KometPreferences index = cardNode.node(INDEX_NODE);
            for (String id : index.childrenNames()) {
                KometPreferences entry = index.node(id);
                if (!entry.get(KEY_MOVED_TO, "").isBlank()
                        || "true".equals(entry.get(KEY_HIDDEN, ""))
                        || !entry.get(KEY_TRASHED, "").isBlank()) {
                    continue;
                }
                String file = entry.get(KEY_FILE, "");
                if (file.isBlank()) {
                    continue;
                }
                long last = Long.parseLong(entry.get(KEY_LAST_ACTIVE, "0"));
                rows.add(new Row(id, file, last));
            }
        } catch (Exception e) {
            LOG.warn("Could not read conversation index of {}", cardNode, e);
            return;
        }
        // Chronological, newest LAST (KEC design): the rail reads in the
        // order the work happened, and a repeated prompt lands at the end.
        rows.sort(java.util.Comparator.comparingLong(Row::lastActive));
        for (Row row : rows) {
            Path payload = dir.resolve(row.file());
            if (!Files.isRegularFile(payload)) {
                LOG.warn("Indexed conversation {} points at missing payload {}",
                        row.id(), payload);
                continue;
            }
            Conversation conv = loadConversation(payload);
            if (conv != null && foreign) {
                conv.homeNode = cardNode;
                conv.homeDir = dir;
            }
        }
    }

    /** One-time adoption: index own payload files created before the index existed. */
    private void adoptPreIndexPayloads(KometPreferences cardNode, Path dir) {
        try (var paths = Files.list(dir)) {
            KometPreferences index = cardNode.node(INDEX_NODE);
            Set<String> indexed = Set.of(index.childrenNames());
            paths.filter(p -> {
                String n = p.getFileName().toString();
                return n.startsWith("conversation-") && n.endsWith(".json");
            }).forEach(p -> {
                String n = p.getFileName().toString();
                String id = n.substring("conversation-".length(),
                        n.length() - ".json".length());
                if (!indexed.contains(id)) {
                    KometPreferences entry = index.node(id);
                    entry.put(KEY_NAME, "");
                    entry.put(KEY_FILE, n);
                    entry.put(KEY_LAST_ACTIVE,
                            Long.toString(p.toFile().lastModified()));
                }
            });
        } catch (Exception e) {
            LOG.warn("Could not adopt pre-index payloads in {}", dir, e);
        }
    }

    /**
     * The tile's LOADABLE conversation count: what a browse will actually show — index entry
     * present, not moved, hidden or trashed, AND the payload file on disk. Counting bare index entries
     * over-reported abandoned tiles ("1 conversation" over an empty list, KEC 2026-08-18):
     * an orphaned index record whose payload never hit disk is not a conversation.
     */
    private static int conversationCount(KometPreferences cardNode) {
        int count = 0;
        try {
            Optional<Path> dir = cardNode.directory();
            KometPreferences index = cardNode.node(INDEX_NODE);
            for (String id : index.childrenNames()) {
                KometPreferences entry = index.node(id);
                if (!entry.get(KEY_MOVED_TO, "").isBlank()
                        || "true".equals(entry.get(KEY_HIDDEN, ""))
                        || !entry.get(KEY_TRASHED, "").isBlank()) {
                    continue;
                }
                String file = entry.get(KEY_FILE, "");
                if (!file.isBlank() && dir.isPresent() && Files.exists(dir.get().resolve(file))) {
                    count++;
                }
            }
        } catch (Exception e) {
            LOG.warn("Could not count conversations for {}", cardNode.name(), e);
        }
        return count;
    }

    /** Sibling assistant tiles across this journal, discovered by marker — never by path magic. */
    private List<KometPreferences> assistantTiles() {
        return journalCardTiles(CARD_TYPE_VALUE);
    }

    /**
     * Card tiles of the given kind across this JOURNAL, discovered by marker. This card's
     * preferences node is a CHILD of its window node ({@code <window>/ClaudeCard}), so the
     * journal — where sibling windows live — is TWO levels up; the original one-level scan
     * saw only this card's own window, so every assistant minted "Assistant Card 1" and no
     * selector ever listed a sibling (ike-issues#1046). This card's own window is skipped.
     */
    private List<KometPreferences> journalCardTiles(String cardTypeValue) {
        List<KometPreferences> tiles = new ArrayList<>();
        try {
            KometPreferences windowNode = preferences().parent();
            KometPreferences journalNode = windowNode == null ? null : windowNode.parent();
            if (journalNode == null) {
                return tiles;
            }
            for (KometPreferences window : journalNode.children()) {
                if (window.name().equals(windowNode.name())) {
                    continue;
                }
                for (KometPreferences child : window.children()) {
                    if (cardTypeValue.equals(child.get(CARD_TYPE_KEY, ""))) {
                        tiles.add(child);
                    }
                }
            }
        } catch (Exception e) {
            LOG.warn("Could not enumerate {} tiles", cardTypeValue, e);
        }
        return tiles;
    }

    /**
     * Moves a browsed conversation home to this card before an amend
     * (ike-issues#1032): payload file and index entry transfer here
     * (recording the origin), the origin's index keeps a moved-to
     * marker, and the #943 viewpoint travels along. No conversation
     * ever has two live homes.
     */
    /**
     * The preferences-backed table-column-width store for a conversation (ike-issues#1034):
     * widths live under the conversation's index entry — {@code conversations/<id>/table-widths},
     * one key per table identity, the widths as a comma-separated list. The payload JSON stays a
     * dumb transcript; everything persistent about the card's rendering is preferences.
     *
     * @param conv the conversation whose widths to recall and remember
     * @return a store over the conversation's index-entry preferences node
     */
    private TableColumnWidths tableWidthsFor(Conversation conv) {
        KometPreferences home = conv.homeNode != null ? conv.homeNode : preferences();
        KometPreferences widths = home.node(INDEX_NODE).node(conv.id).node(TABLE_WIDTHS_NODE);
        return new TableColumnWidths() {
            @Override
            public double[] recall(String tableKey, int columnCount) {
                String csv = widths.get(tableKey, "");
                if (csv.isBlank()) {
                    return null;
                }
                String[] parts = csv.split(",");
                if (parts.length != columnCount) {
                    return null;
                }
                double[] out = new double[parts.length];
                try {
                    for (int i = 0; i < parts.length; i++) {
                        out[i] = Double.parseDouble(parts[i]);
                    }
                } catch (NumberFormatException e) {
                    return null;
                }
                return out;
            }

            @Override
            public void remember(String tableKey, double[] columnWidths) {
                StringBuilder csv = new StringBuilder();
                for (double width : columnWidths) {
                    if (!csv.isEmpty()) {
                        csv.append(',');
                    }
                    csv.append(Math.round(width));
                }
                widths.put(tableKey, csv.toString());
                try {
                    widths.flush();
                } catch (java.util.prefs.BackingStoreException e) {
                    LOG.warn("Could not persist table column widths for {}", conv.id, e);
                }
            }
        };
    }

    private void moveConversationHome(Conversation conv) {
        if (conv.homeNode == null || conv.homeDir == null) {
            return;
        }
        Path ownDir = conversationsDir();
        if (ownDir == null) {
            return;
        }
        String fileName = "conversation-" + conv.id + ".json";
        try {
            Files.move(conv.homeDir.resolve(fileName), ownDir.resolve(fileName),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOG.warn("Could not move conversation {} home", conv.id, e);
            return;
        }
        writeIndexEntry(preferences(), conv, fileName);
        preferences().node(INDEX_NODE).node(conv.id)
                .put(KEY_MOVED_FROM, conv.homeNode.name());
        KometPreferences originEntry =
                conv.homeNode.node(INDEX_NODE).node(conv.id);
        originEntry.put(KEY_MOVED_TO, preferences().name());
        String viewpoint = conv.homeNode.node(VIEWPOINTS_NODE).get(conv.id, "");
        if (!viewpoint.isBlank()) {
            preferences().node(VIEWPOINTS_NODE).put(conv.id, viewpoint);
            conv.homeNode.node(VIEWPOINTS_NODE).remove(conv.id);
        }
        // Remembered table column widths (ike-issues#1034) follow the
        // conversation to its new home, like the viewpoint above.
        try {
            KometPreferences originWidths = originEntry.node(TABLE_WIDTHS_NODE);
            KometPreferences movedWidths =
                    preferences().node(INDEX_NODE).node(conv.id).node(TABLE_WIDTHS_NODE);
            for (String tableKey : originWidths.keys()) {
                movedWidths.put(tableKey, originWidths.get(tableKey, ""));
                originWidths.remove(tableKey);
            }
        } catch (java.util.prefs.BackingStoreException e) {
            LOG.warn("Could not move table column widths for {}", conv.id, e);
        }
        conv.homeNode = null;
        conv.homeDir = null;
    }

    /** Loads this card's conversations, most recently active first. */
    private void loadConversations() {
        loadTile(preferences(), conversationsDir(), false);
        takeInWaiting();
    }

    private Conversation loadConversation(Path file) {
        try {
            return loadConversation(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException e) {
            LOG.warn("Could not load conversation {}", file, e);
            return null;
        }
    }

    /** Loads a conversation from its file's contents, at the end of the list; {@code null} when they cannot be read. */
    private Conversation loadConversation(String json) {
        try {
            ConversationDto dto = Json.parse(json, ConversationDto.class);
            Conversation conv = new Conversation(dto.id(), dto.name());
            conv.named = true;
            if (dto.paired() != null && !dto.paired().isBlank()) {
                conv.pairedDocument = dev.ikm.tinkar.common.id.PublicIds.of(UUID.fromString(dto.paired()));
            }
            if (dto.titles() != null) {
                dto.titles().forEach((k, v) -> {
                    try {
                        conv.turnTitles.put(Integer.parseInt(k), v);
                    } catch (NumberFormatException ignored) {
                        // A malformed ordinal names nothing.
                    }
                });
            }
            // apiMessages (the LLM context) always come from the JSON, journal or not.
            if (dto.turns() != null) {
                conv.apiMessages.addAll(dto.turns());
            }
            conv.turnTimes.addAll(ConversationTimes.read(dto.times(), conv.apiMessages.size()));
            conv.madeWith = ToolChanges.made(dto.madeWith());
            conv.toolChanges.addAll(ToolChanges.changes(dto.toolChanges(), conv.apiMessages.size()));
            if (dto.journalAnchor() != null && !dto.journalAnchor().isBlank()) {
                try {
                    conv.journalAnchor = PublicIds.of(UUID.fromString(dto.journalAnchor()));
                } catch (RuntimeException e) {
                    LOG.warn("Conversation {} carries an unparseable journal anchor '{}'",
                            dto.id(), dto.journalAnchor(), e);
                }
            }
            // JSON-first display (fast, store-free), then the journal reconcile: the journal is the
            // document of record (#807), but its per-element chronology reads happen OFF the FX
            // thread, and it only replaces the display when it covers at least the JSON history —
            // a journal missing turns (one failed append) must not hide them.
            for (int i = 0; i < conv.apiMessages.size(); i++) {
                Map<String, Object> turn = conv.apiMessages.get(i);
                String content = String.valueOf(turn.get("content"));
                boolean user = "user".equals(String.valueOf(turn.get("role")));
                appendLoadedEntry(conv, content, !user, conv.turnTimes.get(i));
            }
            conversations.add(conv);
            reconcileFromJournalAsync(conv);
            return conv;
        } catch (Exception e) {
            LOG.warn("Could not load a conversation", e);
            return null;
        }
    }

    /**
     * Rebuilds {@code conv}'s display entries from its journal chronologies, asynchronously: the
     * store reads run on the worker; the swap runs on FX and only when the journal covers at least
     * the JSON-derived history and nothing changed the conversation in the meantime (no in-flight
     * send, no new turns, not deleted).
     */
    private void reconcileFromJournalAsync(Conversation conv) {
        if (conv.journalAnchor == null) {
            return;
        }
        int entriesAtLoad = conv.entries.size();
        worker.submit(() -> {
            Optional<List<JournalStore.TurnRecord>> turns;
            try {
                turns = journalStore.load(conv.journalAnchor);
            } catch (RuntimeException e) {
                LOG.warn("Journal rebuild failed for conversation {}; keeping JSON turns", conv.id, e);
                return;
            }
            if (turns.isEmpty() || turns.get().size() < entriesAtLoad) {
                if (turns.isPresent()) {
                    LOG.warn("Journal {} covers {} turns but JSON has {}; keeping JSON display",
                            conv.journalAnchor.idString(), turns.get().size(), entriesAtLoad);
                }
                return;
            }
            List<JournalStore.TurnRecord> records = turns.get();
            Platform.runLater(() -> {
                if (!conversations.contains(conv) || conv.busy
                        || conv.entries.size() != entriesAtLoad) {
                    return;   // deleted, mid-send, or already grown — the live state wins
                }
                conv.entries.clear();
                conv.markdown.setLength(0);
                for (int i = 0; i < records.size(); i++) {
                    JournalStore.TurnRecord turn = records.get(i);
                    Instant kept = i < conv.turnTimes.size() ? conv.turnTimes.get(i) : null;
                    appendLoadedEntry(conv, turn.markdown(), turn.assistantAuthored(), ConversationTimes.of(kept, turn));
                }
                if (conv == active) {
                    refreshTranscript();
                }
                LOG.info("Rebuilt conversation '{}' from journal {} ({} turns)",
                        conv.name, conv.journalAnchor.idString(), records.size());
            });
        });
    }

    /** Appends one restored turn to the conversation's entries and Save markdown. */
    private void appendLoadedEntry(Conversation conv, String content, boolean assistant, Instant saidAt) {
        if (assistant) {
            conv.entries.add(new MarkdownRichText.Entry(MarkdownRichText.Role.ASSISTANT, content, true, saidAt));
            conv.markdown.append("**Komet Assistant:** ").append(content).append("\n\n");
        } else {
            conv.entries.add(network.ike.komet.claude.ui.AssistantTurns.user(content).saidAt(saidAt));
            conv.markdown.append("**You:** ").append(content).append("\n\n");
        }
    }

    /*******************************************************************************
     *  Transcript rendering (FX thread)                                           *
     ******************************************************************************/

    private void renderUser(Conversation conv, String text, Instant saidAt) {
        // The exchange begins at the turn this entry is about to occupy (the current end).
        conv.turnStartTurn = conv.entries.size();
        MarkdownRichText.Entry entry = network.ike.komet.claude.ui.AssistantTurns.user(text).saidAt(saidAt);
        conv.entries.add(entry);
        conv.markdown.append("**You:** ").append(text).append("\n\n");
        if (conv == active) {
            surface.appendTurn(entry);
            surface.scrollToTurn(conv.turnStartTurn);
            refreshMatchesIfFinding();
            refreshPreviewIfOpen();
        }
    }

    /** Komet's findings on the assistant's block, sent back for correction: a turn of Komet's own. */
    private void renderFeedback(Conversation conv, String text, Instant saidAt) {
        MarkdownRichText.Entry entry = network.ike.komet.claude.ui.AssistantTurns.user(text).saidAt(saidAt);
        conv.entries.add(entry);
        conv.markdown.append("**Komet:** ").append(text).append("\n\n");
        if (conv == active) {
            surface.appendTurn(entry);
            refreshMatchesIfFinding();
            refreshPreviewIfOpen();
        }
    }

    /**
     * Restates one fenced block of the active conversation in place, as a rendered decision
     * tree asks when the reader writes a what-if back: the turn that holds the block, the saved
     * transcript and the assistant's context all carry the restated block from here on, so the
     * next question is asked over the tree as the reader left it. The journal keeps the exchange
     * as it was first written; the restatement is the conversation's, not the journal's.
     */
    private void rewriteBlock(String info, String literal, String newInfo, String newLiteral) {
        Conversation conv = active;
        if (conv == null) {
            return;
        }
        int turn = -1;
        for (int i = 0; i < conv.entries.size(); i++) {
            MarkdownRichText.Entry entry = conv.entries.get(i);
            if (!entry.markdown()) {
                continue;
            }
            Optional<String> restated = FencedBlocks.replace(entry.content(), info, literal, newInfo, newLiteral);
            if (restated.isPresent()) {
                conv.entries.set(i, entry.restated(restated.get()));
                turn = i;
                break;
            }
        }
        if (turn < 0) {
            LOG.warn("No turn of conversation {} holds the block to restate", conv.id);
            return;
        }
        FencedBlocks.replace(conv.markdown.toString(), info, literal, newInfo, newLiteral).ifPresent(whole -> {
            conv.markdown.setLength(0);
            conv.markdown.append(whole);
        });
        for (int i = 0; i < conv.apiMessages.size(); i++) {
            Map<String, Object> message = conv.apiMessages.get(i);
            if (message.get("content") instanceof String content) {
                Optional<String> restated = FencedBlocks.replace(content, info, literal, newInfo, newLiteral);
                if (restated.isPresent()) {
                    conv.apiMessages.set(i, Map.of("role", message.get("role"), "content", restated.get()));
                    break;
                }
            }
        }
        saveConversation(conv);
        refreshTranscript(true);
    }

    private void renderAssistant(Conversation conv, String markdown, Instant saidAt) {
        MarkdownRichText.Entry entry =
                new MarkdownRichText.Entry(MarkdownRichText.Role.ASSISTANT, markdown, true, saidAt);
        conv.entries.add(entry);
        conv.markdown.append("**Komet Assistant:** ").append(markdown).append("\n\n");
        if (conv == active) {
            surface.appendTurn(entry);
            // Keep the exchange's first block (the user's question) at the top, so the reply reads
            // top-down from there rather than the view snapping to the very end.
            surface.scrollToTurn(conv.turnStartTurn);
            refreshMatchesIfFinding();
            refreshPreviewIfOpen();
        }
    }

    /** The index-entry key of the file a conversation was last saved to (IKE-Network/ike-issues#1313). */
    private static final String KEY_SAVED_TO = "saved-to";

    /**
     * Saves the conversation on screen to an AsciiDoc file, an IKE Document, or adds the turns said
     * since to the file it was last saved to (IKE-Network/ike-issues#1313; step 3 of
     * {@code design-2026-11-22-knowledge-shared-local}, settled by KEC on 2026-11-23). A conversation
     * not saved yet, or whose file is gone, asks where.
     */
    private void saveTranscript() {
        saveToFile(false, _ -> { });
    }

    /**
     * Shares the conversation as the document it is saved as (the second question before step 4 of
     * {@code design-2026-11-22-knowledge-shared-local}, settled by KEC on 2026-11-23): saves it, asking where
     * when it has no file, then reads the file in and shares that, after asking. The conversation stays here
     * and can go on.
     */
    private void shareConversation() {
        saveToFile(false, file -> network.ike.komet.document.DocumentSharing.shareFile(fxObject(), file, personEdit()));
    }

    /**
     * Exports the conversation on screen to a file another knowledge base can import, with its journal
     * (IKE-Network/ike-issues#1313, step 2 of {@code plan-2026-11-22-remove-export-import-data}).
     */
    private void exportConversation() {
        exportConversation(active, () -> { });
    }

    private void exportConversation(Conversation conv, Runnable done) {
        if (conv == null || conv.journalAnchor == null) {
            dev.ikm.komet.kview.storage.StorageGestures.report(fxObject(), dev.ikm.komet.kview.storage.StorageGestures.EXPORT, false,
                    "Nothing to export yet: the knowledge base has none of this conversation.");
            done.run();
            return;
        }
        saveConversation(conv);
        dev.ikm.komet.kview.storage.StorageGestures.export(fxObject(), conv.journalAnchor, railLabel(conv), personEdit(), done);
    }

    /** The edit coordinate of the person: the card's view, or the default before it has one. */
    private dev.ikm.tinkar.coordinate.edit.EditCoordinate personEdit() {
        ViewProperties properties = safeViewProperties();
        return properties == null ? dev.ikm.tinkar.coordinate.Coordinates.Edit.Default()
                : properties.nodeView().editCoordinate().toEditCoordinateRecord();
    }

    /**
     * Saves the conversation to a file the person chooses, or adds to the file it was last saved to.
     *
     * @param choose whether to ask for the file even when the conversation has one
     * @param then   given the file on the JavaFX thread once it holds every turn
     */
    private void saveToFile(boolean choose, java.util.function.Consumer<Path> then) {
        Conversation conv = active;
        if (conv == null || conv.entries.stream().noneMatch(ClaudeCard::isTurn)) {
            saveReport(false, "Nothing to save yet: the conversation has no turns.");
            return;
        }
        KometPreferences entry = (conv.homeNode != null ? conv.homeNode : preferences()).node(INDEX_NODE).node(conv.id);
        String remembered = entry.get(KEY_SAVED_TO, "");
        PublicId anchor = conv.journalAnchor;
        List<MarkdownRichText.Entry> shown = List.copyOf(conv.entries);
        java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            List<network.ike.komet.document.ConversationFile.Turn> turns = conversationTurns(anchor, shown);
            Path again = null;
            if (!choose && !remembered.isBlank()) {
                Path file = Path.of(remembered);
                try {
                    if (Files.exists(file) && network.ike.komet.document.ConversationFile.held(file, conv.id).isPresent()) {
                        again = file;
                    }
                } catch (IOException e) {
                    LOG.warn("Could not read {}, where conversation {} was saved", file, conv.id, e);
                }
            }
            return new Object[] {turns, again};
        }).whenComplete((found, failure) -> Platform.runLater(() -> {
            if (failure != null) {
                saveReport(false, "Could not read the conversation: " + failure.getMessage());
                return;
            }
            @SuppressWarnings("unchecked")
            List<network.ike.komet.document.ConversationFile.Turn> turns = (List<network.ike.komet.document.ConversationFile.Turn>) found[0];
            if (found[1] instanceof Path again) {
                writeConversation(conv, entry, again, turns, false, then);
            } else {
                chooseConversationFile(conv, entry, remembered, turns, then);
            }
        }));
    }

    /**
     * Saves the conversation on screen to a file, as Save does once the person has chosen the file and
     * answered whether to make a repository: for automation and tests, which cannot drive the chooser.
     * Call on the JavaFX thread.
     *
     * @param file           the file
     * @param makeRepository whether to make a folder without git a repository first
     * @return the outcome and what Save reports
     * @throws IOException if the file cannot be written or git cannot be run
     */
    public String saveConversationTo(Path file, boolean makeRepository) throws IOException {
        Conversation conv = active;
        if (conv == null) {
            return "No conversation is shown.";
        }
        KometPreferences entry = (conv.homeNode != null ? conv.homeNode : preferences()).node(INDEX_NODE).node(conv.id);
        network.ike.komet.document.ConversationFile.Saved saved = network.ike.komet.document.ConversationFile.save(file, conv.id,
                conv.name, conversationTurns(conv.journalAnchor, List.copyOf(conv.entries)), makeRepository,
                network.ike.komet.document.CommitAuthors.current());
        if (saved.outcome() == network.ike.komet.document.ConversationFile.Outcome.SAVED
                || saved.outcome() == network.ike.komet.document.ConversationFile.Outcome.NOTHING_NEW) {
            entry.put(KEY_SAVED_TO, saved.file().toString());
        }
        return saved.outcome() + ": " + saved.report();
    }

    /** Whether an entry is someone's turn, the person's or the assistant's. */
    private static boolean isTurn(MarkdownRichText.Entry entry) {
        return entry.role() == MarkdownRichText.Role.USER || entry.role() == MarkdownRichText.Role.ASSISTANT;
    }

    /**
     * A conversation's turns, from its journal, which records who said each, or from what the card
     * shows when the journal has fewer turns. Each has the time the conversation keeps of it, as its
     * heading shows; a turn it keeps no time of has the journal's, or none.
     */
    private List<network.ike.komet.document.ConversationFile.Turn> conversationTurns(PublicId anchor, List<MarkdownRichText.Entry> shown) {
        List<MarkdownRichText.Entry> turns = shown.stream().filter(ClaudeCard::isTurn).toList();
        if (anchor != null) {
            try {
                Optional<List<JournalStore.TurnRecord>> journal = journalStore.load(anchor);
                if (journal.isPresent() && journal.get().size() >= turns.size()) {
                    return ConversationTimes.turns(journal.get(), turns);
                }
            } catch (RuntimeException e) {
                LOG.warn("Could not read the journal {}; saving the turns the card shows", anchor.idString(), e);
            }
        }
        return ConversationTimes.turns(turns);
    }

    /** Asks where to save, and whether to make a folder without git a repository first. */
    private void chooseConversationFile(Conversation conv, KometPreferences entry, String remembered,
                                        List<network.ike.komet.document.ConversationFile.Turn> turns, java.util.function.Consumer<Path> then) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Save conversation to file");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("AsciiDoc", "*.adoc"));
        Path folder = remembered.isBlank() ? null : Path.of(remembered).getParent();
        if (folder == null || !Files.isDirectory(folder)) {
            Path library = Path.of(System.getProperty("user.home"), "komet", "adoc");
            folder = Files.isDirectory(library) ? library : Path.of(System.getProperty("user.home"));
        }
        chooser.setInitialDirectory(folder.toFile());
        chooser.setInitialFileName(network.ike.komet.document.ConversationFile.fileName(conv.name));
        File chosen = chooser.showSaveDialog(ownerWindow());
        if (chosen == null) {
            return;
        }
        Path file = chosen.toPath();
        if (!file.getFileName().toString().contains(".")) {
            file = file.resolveSibling(file.getFileName() + ".adoc");
        }
        boolean makeRepository = false;
        if (!network.ike.komet.document.ConversationFile.inRepository(file)) {
            ButtonType make = new ButtonType("Make Repository", ButtonBar.ButtonData.OK_DONE);
            ButtonType without = new ButtonType("Save Without History", ButtonBar.ButtonData.OTHER);
            Alert ask = new Alert(Alert.AlertType.CONFIRMATION, "", make, without, ButtonType.CANCEL);
            ask.initOwner(ownerWindow());
            ask.setTitle("Save conversation");
            ask.setHeaderText(file.getParent() + " is a folder without git.");
            ask.setContentText("Make it a git repository, and each turn is a commit at the time it was said, by whoever said it."
                    + " Without git the file is one version, with no history.");
            ask.getDialogPane().setId("conversationSaveRepositoryDialog");
            Optional<ButtonType> answer = ask.showAndWait();
            if (answer.isEmpty() || answer.get() == ButtonType.CANCEL) {
                return;
            }
            makeRepository = answer.get() == make;
        }
        writeConversation(conv, entry, file, turns, makeRepository, then);
    }

    /** Writes the turns the file does not hold yet, off the JavaFX thread, and says what was done. */
    private void writeConversation(Conversation conv, KometPreferences entry, Path file,
                                   List<network.ike.komet.document.ConversationFile.Turn> turns, boolean makeRepository,
                                   java.util.function.Consumer<Path> then) {
        String name = conv.name;
        java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try {
                return network.ike.komet.document.ConversationFile.save(file, conv.id, name, turns, makeRepository,
                        network.ike.komet.document.CommitAuthors.current());
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }).whenComplete((saved, failure) -> Platform.runLater(() -> {
            if (failure != null) {
                Throwable cause = failure.getCause() != null ? failure.getCause() : failure;
                saveReport(false, "Could not save the conversation: " + cause.getMessage());
                return;
            }
            boolean done = saved.outcome() == network.ike.komet.document.ConversationFile.Outcome.SAVED
                    || saved.outcome() == network.ike.komet.document.ConversationFile.Outcome.NOTHING_NEW;
            if (done) {
                entry.put(KEY_SAVED_TO, saved.file().toString());
            }
            saveReport(done, saved.report());
            if (done) {
                then.accept(saved.file());
            }
        }));
    }

    /** Says what a save did: a toast in the window, and a line in Warnings and Errors. */
    private void saveReport(boolean done, String message) {
        LOG.info("Save conversation: {}", message);
        if (!done) {
            AlertStreams.getRoot().dispatch(AlertObject.makeAdvisory("Save conversation", message));
        }
        javafx.scene.Node from = fxObject();
        if (from.getScene() != null && from.getScene().getWindow() != null) {
            new dev.ikm.komet.kview.controls.Toast(from).show(done ? dev.ikm.komet.kview.controls.Toast.Status.SUCCESS
                    : dev.ikm.komet.kview.controls.Toast.Status.FAILURE, message);
        }
    }

    private Window ownerWindow() {
        BorderPane pane = fxObject();
        return pane.getScene() == null ? null : pane.getScene().getWindow();
    }

    /*******************************************************************************
     *  API key (shared per-user preferences)                                      *
     ******************************************************************************/

    private static KometPreferences userPreferences() {
        return PreferencesService.userPreferences();
    }

    private static boolean hasApiKey() {
        return !apiKey().isBlank();
    }

    private static String apiKey() {
        return userPreferences().get(PREF_API_KEY, "");
    }

    /**
     * Prompts for and stores the Anthropic API key in shared per-user preferences.
     *
     * @return the saved key, or {@code null} if the user cancelled or cleared it
     */
    private String promptForApiKey() {
        Dialog<String> dialog = new Dialog<>();
        dialog.setTitle("Anthropic API key");
        dialog.setHeaderText("""
                Enter your Anthropic API key.
                It is stored in your per-user Komet preferences on this machine,
                never in the knowledge base.""");
        ButtonType saveType = new ButtonType("Save", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(saveType, ButtonType.CANCEL);

        PasswordField field = new PasswordField();
        field.setPromptText("sk-ant-…");
        field.setText(apiKey());
        field.setPrefColumnCount(36);
        dialog.getDialogPane().setContent(field);
        Platform.runLater(field::requestFocus);
        dialog.setResultConverter(bt -> bt == saveType ? field.getText() : null);

        Optional<String> result = dialog.showAndWait();
        if (result.isEmpty() || result.get() == null) {
            return null;
        }
        String key = result.get().trim();
        userPreferences().put(PREF_API_KEY, key);
        try {
            userPreferences().sync();
        } catch (BackingStoreException e) {
            // Non-fatal: the key is still set for this session.
        }
        return key.isBlank() ? null : key;
    }

    /*******************************************************************************
     *  System prompt (ike-issues#1039): fixed tool-contract core + editable        *
     *  instruction layer, persisted as a card-preferences-named payload file       *
     ******************************************************************************/

    /** Loads a bundled prompt resource, falling back for a broken packaging. */
    private static String loadPromptResource(String name, String fallback) {
        try (InputStream in = ClaudeCard.class.getResourceAsStream(name)) {
            if (in == null) {
                return fallback;
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Unable to load prompt resource " + name, e);
        }
    }

    /** The bundled default instruction layer (persona, how to work, style). */
    private static String defaultInstructions() {
        return loadPromptResource("system-prompt-instructions.md", "");
    }

    /**
     * The active instruction layer, in attachment order (ike-issues#1044): the selected titled
     * instruction set's body when one is selected and resolvable across the journal's
     * Instruction Editor tiles; else this card's edited override when its preferences entry
     * names a readable payload file; else the bundled default. Every failure degrades down the
     * chain — a broken selection or override must never silence the assistant.
     */
    private String instructionsLayer() {
        Optional<network.ike.komet.claude.instructions.InstructionSets.Frontmatter> titled =
                selectedTitledSet();
        if (titled.isPresent()) {
            return titled.get().body();
        }
        try {
            String name = preferences().get(PREF_SYSTEM_INSTRUCTIONS_FILE, "");
            if (name.isBlank()) {
                return defaultInstructions();
            }
            Optional<Path> dir = preferences().directory();
            if (dir.isEmpty() || !Files.isRegularFile(dir.get().resolve(name))) {
                return defaultInstructions();
            }
            return Files.readString(dir.get().resolve(name), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            LOG.warn("Could not read the system-instructions override; using the default", e);
            return defaultInstructions();
        }
    }

    /** The journal's Instruction Editor tiles, discovered by their card-type marker. */
    private List<KometPreferences> instructionEditorTiles() {
        return journalCardTiles(
                network.ike.komet.claude.instructions.InstructionEditorCard.CARD_TYPE_VALUE);
    }

    /** A set's parsed document by id, resolved across the journal's editor tiles. */
    private Optional<network.ike.komet.claude.instructions.InstructionSets.Frontmatter> resolveSet(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        for (KometPreferences tile : instructionEditorTiles()) {
            network.ike.komet.claude.instructions.InstructionSets sets =
                    new network.ike.komet.claude.instructions.InstructionSets(tile);
            Optional<network.ike.komet.claude.instructions.InstructionSets.InstructionSet> match = sets.byId(id);
            if (match.isPresent()) {
                return sets.read(match.get());
            }
        }
        return Optional.empty();
    }

    /** A set's name by id, "Missing set" when no tile holds it, empty for a blank id. */
    private Optional<String> setName(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        for (KometPreferences tile : instructionEditorTiles()) {
            Optional<network.ike.komet.claude.instructions.InstructionSets.InstructionSet> match =
                    new network.ike.komet.claude.instructions.InstructionSets(tile).byId(id);
            if (match.isPresent()) {
                return Optional.of(match.get().name());
            }
        }
        return Optional.of("Missing set");
    }

    /**
     * The tool contract the card appends after its instructions: the Tool Contract set the
     * card names, or the bundled contract.
     */
    private String toolContractLayer() {
        String id = preferences().get(PREF_TOOL_CONTRACT_SET, "");
        if (id.isBlank()) {
            return promptCore;
        }
        Optional<network.ike.komet.claude.instructions.InstructionSets.Frontmatter> chosen = resolveSet(id);
        if (chosen.isEmpty()) {
            LOG.warn("Selected tool-contract set {} not found in any Instruction Editor tile; using the bundled contract", id);
            return promptCore;
        }
        return chosen.get().body();
    }

    /**
     * Every skill there is for the card: the plugin's bundled skills, then the Skill sets
     * written in the journal's Instruction Editors, leaving out their read-only copies of the
     * bundled ones.
     */
    private List<network.ike.komet.claude.instructions.AssistantSkills.Skill> allSkills() {
        List<network.ike.komet.claude.instructions.AssistantSkills.Skill> all =
                new ArrayList<>(network.ike.komet.claude.instructions.AssistantSkills.bundled());
        for (KometPreferences tile : instructionEditorTiles()) {
            String tileLabel = tile.get(network.ike.komet.claude.instructions.InstructionEditorCard.TILE_LABEL_KEY,
                    "Instruction Editor");
            network.ike.komet.claude.instructions.InstructionSets sets =
                    new network.ike.komet.claude.instructions.InstructionSets(tile);
            for (network.ike.komet.claude.instructions.InstructionSets.InstructionSet set : sets.list()) {
                if (set.category() != network.ike.komet.claude.instructions.InstructionCategory.SKILL || set.readOnly()) {
                    continue;
                }
                sets.read(set).ifPresent(doc -> all.add(new network.ike.komet.claude.instructions.AssistantSkills.Skill(
                        set.id(), set.name(), set.description(), doc.body(), tileLabel)));
            }
        }
        return all;
    }

    /** The skills the card offers: every skill but those the card leaves out. */
    private List<network.ike.komet.claude.instructions.AssistantSkills.Skill> skills() {
        Set<String> excluded = excludedSkills();
        return allSkills().stream().filter(skill -> !excluded.contains(skill.key())).toList();
    }

    private Set<String> excludedSkills() {
        String stored = preferences().get(PREF_EXCLUDED_SKILLS, "");
        return stored.isBlank() ? Set.of() : Set.of(stored.split(","));
    }

    /** The Tool contract section: the bundled contract, or a Tool Contract set from an Instruction Editor. */
    private javafx.scene.Node toolContractSettingsContent(SettingsSurface settingsSurface) {
        record Choice(String id, String label) {
            @Override
            public String toString() {
                return label;
            }
        }
        List<Choice> choices = new ArrayList<>();
        choices.add(new Choice("", "Bundled (default)"));
        for (KometPreferences tile : instructionEditorTiles()) {
            String tileLabel = tile.get(network.ike.komet.claude.instructions.InstructionEditorCard.TILE_LABEL_KEY,
                    "Instruction Editor");
            for (network.ike.komet.claude.instructions.InstructionSets.InstructionSet set
                    : new network.ike.komet.claude.instructions.InstructionSets(tile).list()) {
                if (set.category() == network.ike.komet.claude.instructions.InstructionCategory.TOOL_CONTRACT
                        && !set.readOnly()) {
                    choices.add(new Choice(set.id(), set.name() + " — " + tileLabel));
                }
            }
        }
        MarkdownRichText renderer = new MarkdownRichText(safeViewProperties(), MarkdownRichText.DEFAULT_BASE);
        MarkdownEditPane preview = new MarkdownEditPane(toolContractLayer(), false, renderer::renderMarkdown);
        preview.setPrefSize(298, 300);
        preview.setMaxWidth(Double.MAX_VALUE);
        preview.setMaxHeight(Double.MAX_VALUE);
        VBox.setVgrow(preview, Priority.ALWAYS);
        javafx.scene.control.ComboBox<Choice> selector = new javafx.scene.control.ComboBox<>();
        selector.setId("assistantToolContract");
        selector.getItems().setAll(choices);
        selector.setMaxWidth(Double.MAX_VALUE);
        String current = preferences().get(PREF_TOOL_CONTRACT_SET, "");
        selector.getSelectionModel().select(choices.stream()
                .filter(choice -> choice.id().equals(current)).findFirst().orElse(choices.get(0)));
        selector.valueProperty().addListener((obs, was, sel) -> {
            if (sel == null) {
                return;
            }
            preferences().put(PREF_TOOL_CONTRACT_SET, sel.id());
            try {
                preferences().sync();
            } catch (BackingStoreException ex) {
                LOG.warn("Could not sync the tool-contract selection", ex);
            }
            refreshSystemPrompt();
            preview.showText(toolContractLayer());
            settingsSurface.refreshSummaries();
        });
        Label hint = new Label("The tool contract follows the instructions in every request: how the assistant "
                + "uses Komet's tools, grounds what it says, and draws concepts. To change it, Save as… the "
                + "Komet tool contract in an Instruction Editor and choose your copy here.");
        hint.setWrapText(true);
        Button openEditor = new Button("Open in Instruction Editor…");
        openEditor.setOnAction(e -> {
            settingsSurface.hide();
            openInInstructionEditor(selector.getValue() == null ? "" : selector.getValue().id());
        });
        return new VBox(6, selector, preview, openEditor, hint);
    }

    /** The Skills section: every skill, bundled or written in an Instruction Editor, each on or off for this card. */
    private javafx.scene.Node skillsSettingsContent(SettingsSurface settingsSurface) {
        VBox list = new VBox(4);
        Set<String> excluded = new java.util.HashSet<>(excludedSkills());
        List<network.ike.komet.claude.instructions.AssistantSkills.Skill> all = allSkills();
        StringBuilder uses = new StringBuilder();
        for (network.ike.komet.claude.instructions.AssistantSkills.Skill skill : all) {
            uses.append("**").append(skill.name()).append("** (").append(skill.source()).append("): ")
                    .append(skill.description()).append("\n\n");
            CheckBox include = new CheckBox(skill.name());
            include.setSelected(!excluded.contains(skill.key()));
            include.setTooltip(new Tooltip(skill.description()));
            include.selectedProperty().addListener((obs, was, is) -> {
                if (is) {
                    excluded.remove(skill.key());
                } else {
                    excluded.add(skill.key());
                }
                preferences().put(PREF_EXCLUDED_SKILLS, String.join(",", excluded));
                try {
                    preferences().sync();
                } catch (BackingStoreException ex) {
                    LOG.warn("Could not sync the skills selection", ex);
                }
                refreshSystemPrompt();
                settingsSurface.refreshSummaries();
            });
            list.getChildren().add(include);
        }
        ScrollPane scroll = new ScrollPane(list);
        scroll.setFitToWidth(true);
        scroll.setMaxHeight(170);
        scroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        // What each skill is for, as rich text the person can select and copy.
        MarkdownRichText renderer = new MarkdownRichText(safeViewProperties(), MarkdownRichText.DEFAULT_BASE);
        MarkdownEditPane descriptions = new MarkdownEditPane(uses.toString().strip(), false, renderer::renderMarkdown);
        descriptions.setPrefSize(298, 280);
        descriptions.setMaxWidth(Double.MAX_VALUE);
        descriptions.setMaxHeight(Double.MAX_VALUE);
        VBox.setVgrow(descriptions, Priority.ALWAYS);
        Label hint = new Label("The assistant sees each skill's name and use, and loads a skill's instructions "
                + "only when a request calls for it. Write more skills in an Instruction Editor as Skill sets.");
        hint.setWrapText(true);
        return new VBox(8, scroll, descriptions, hint);
    }

    /** The selected titled set's parsed document, resolved across editor tiles; empty when none. */
    private Optional<network.ike.komet.claude.instructions.InstructionSets.Frontmatter> selectedTitledSet() {
        String id = preferences().get(PREF_SYSTEM_PROMPT_SET, "");
        if (id.isBlank()) {
            return Optional.empty();
        }
        for (KometPreferences tile : instructionEditorTiles()) {
            network.ike.komet.claude.instructions.InstructionSets sets =
                    new network.ike.komet.claude.instructions.InstructionSets(tile);
            Optional<network.ike.komet.claude.instructions.InstructionSets.InstructionSet> match =
                    sets.byId(id);
            if (match.isPresent()) {
                return sets.read(match.get());
            }
        }
        LOG.warn("Selected system-prompt set {} not found in any Instruction Editor tile", id);
        return Optional.empty();
    }

    /** The selected titled set's display name for the settings summary, if resolvable. */
    private Optional<String> selectedTitledSetName() {
        String id = preferences().get(PREF_SYSTEM_PROMPT_SET, "");
        if (id.isBlank()) {
            return Optional.empty();
        }
        for (KometPreferences tile : instructionEditorTiles()) {
            Optional<network.ike.komet.claude.instructions.InstructionSets.InstructionSet> match =
                    new network.ike.komet.claude.instructions.InstructionSets(tile).byId(id);
            if (match.isPresent()) {
                return Optional.of(match.get().name());
            }
        }
        return Optional.of("Missing set");
    }

    /**
     * Assembles the system prompt: the editable instruction layer first, the fixed tool
     * contract last — the grounding rule and rendering grammars keep the recency position, and
     * no edit can sever them. Package-visible for the store-free assembly test.
     *
     * @param instructions the instruction layer (may be blank)
     * @param core         the tool-contract core (may be blank)
     * @return the assembled prompt, never {@code null}
     */
    static String assembleSystemPrompt(String instructions, String core) {
        String editable = instructions == null ? "" : instructions.strip();
        String contract = core == null ? "" : core.strip();
        if (editable.isEmpty()) {
            return contract;
        }
        if (contract.isEmpty()) {
            return editable;
        }
        return editable + "\n\n" + contract;
    }

    /** Recomputes {@link #systemPrompt} from the current layers; the next send uses it. */
    private void refreshSystemPrompt() {
        String skillsSection = network.ike.komet.claude.instructions.AssistantSkills.promptSection(skills());
        String helpSection = helpSection();
        StringBuilder instructions = new StringBuilder(instructionsLayer().strip());
        for (String section : List.of(skillsSection, helpSection)) {
            if (!section.isBlank()) {
                instructions.append(instructions.isEmpty() ? "" : "\n\n").append(section.strip());
            }
        }
        this.systemPrompt = assembleSystemPrompt(instructions.toString(), toolContractLayer());
    }

    /**
     * The help's contents for the system prompt: every help book the Help menu opens, read once per prompt, so the
     * prompt stays the same from request to request and its cache holds.
     */
    private static String helpSection() {
        try {
            return network.ike.komet.claude.help.HelpTools.promptSection(dev.ikm.komet.layout.help.KlHelp.books());
        } catch (RuntimeException | java.util.ServiceConfigurationError e) {
            LOG.warn("Could not list Komet's help books for the assistant", e);
            return "";
        }
    }

    /*******************************************************************************
     *  Lifecycle                                                                  *
     ******************************************************************************/

    /**
     * Closing the tile keeps its conversations, so a reply still on its way is let finish: the card takes
     * no new work, and unbinds once what is running has rendered and saved its answer. Cancelling it, as
     * deletion does, would throw away a reply already paid for. Until then the card stays bound, so the
     * reply's remaining tool calls still read the card's view.
     */
    @Override
    public void knowledgeLayoutUnbindOnClose() {
        worker.shutdown();
        if (worker.isTerminated()) {
            knowledgeLayoutUnbind();
            return;
        }
        Thread.ofVirtual().name("komet-claude-close").start(() -> {
            try {
                while (!worker.awaitTermination(1, TimeUnit.MINUTES)) {
                    LOG.info("A closed Assistant card is still finishing a reply");
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            // The answer's own render-and-save runs on the FX thread too, queued before this.
            Platform.runLater(this::knowledgeLayoutUnbind);
        });
    }

    @Override
    public void knowledgeLayoutUnbind() {
        // The plugin Trash outlives every card, so its listeners go first: should the rest of the unbind fail,
        // the card (and through its window, its journal) is still released.
        PluginTrash.stopListening(trashPutBack);
        PluginTrash.stopListening(trashChanged);
        super.knowledgeLayoutUnbind();
        worker.shutdownNow();
        if (statusTimer != null) {
            statusTimer.stop();
        }
        // Collapse the document area's full-surface overlay if promoted, and tear the area down.
        if (documentArea != null) {
            documentArea.knowledgeLayoutUnbind();
        }
    }

    /*******************************************************************************
     *  Factory                                                                    *
     ******************************************************************************/

    /**
     * ServiceLoader provider contributing {@link ClaudeCard} to the Journal workspace. Registered via
     * {@code provides KlCardProvider with ClaudeCard.Factory} in {@code module-info}.
     */
    public static final class Factory implements KlCardProvider {

        /** Public no-arg constructor required by {@link java.util.ServiceLoader}. */
        public Factory() {
        }

        @Override
        public String cardName() {
            return CARD_NAME;
        }

        /**
         * The icon of this entry on the Journal "+" menu: the sparkle of the assistant button.
         *
         * @return the icon's SVG path on a 16 by 16 grid
         */
        @Override
        public String getMenuIconShape() {
            return KlMenuIcons.SPARKLE;
        }

        @Override
        public AbstractHostCard createCard(KometPreferences windowPreferences, UUID journalTopic) {
            KlPreferencesFactory cardPreferencesFactory =
                    KlPreferencesFactory.create(windowPreferences, ClaudeCard.class);
            ClaudeCard card = new CardFactory().create(cardPreferencesFactory);
            card.setJournalTopic(journalTopic);
            return card;
        }

        @Override
        public AbstractHostCard restoreCard(KometPreferences windowPreferences) {
            KometPreferences cardNode = windowPreferences.node(ClaudeCard.class.getSimpleName());
            ClaudeCard card = new CardFactory().restore(cardNode);
            card.revert();
            return card;
        }
    }

    /** Blueprint factory used internally to build the card shell (the {@code KlArea.Factory} the base needs). */
    private static final class CardFactory implements CardBlueprint.Factory<ClaudeCard> {

        @Override
        public ClaudeCard restore(KometPreferences preferences) {
            return new ClaudeCard(preferences);
        }

        @Override
        public ClaudeCard create(KlPreferencesFactory preferencesFactory, AreaGridSettings areaGridSettings) {
            ClaudeCard card = new ClaudeCard(preferencesFactory, this);
            card.setAreaLayout(areaGridSettings.with(this.getClass()));
            return card;
        }
    }
}
