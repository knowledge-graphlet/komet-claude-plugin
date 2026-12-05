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
package network.ike.komet.claude.anthropic;

import network.ike.komet.claude.json.Json;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A minimal, hand-rolled client for the Anthropic Messages API
 * ({@code POST /v1/messages}) over {@link java.net.http.HttpClient}, with no
 * external SDK. JSON (de)serialization is via the vendored
 * {@link network.ike.komet.claude.json.Json json4j} library.
 *
 * <p>{@link #ask(String, List, String)} runs the full synchronous tool-use
 * loop: it sends the conversation, and while Claude responds with
 * {@code stop_reason == "tool_use"} it executes the requested
 * {@link AnthropicTool}s in-process, feeds the {@code tool_result}s back, and
 * repeats until Claude returns a final text answer.
 *
 * <p>The system prompt and tool definitions are marked with
 * {@code cache_control: ephemeral} so the stable prefix is prompt-cached.
 * Non-streaming; streaming may be layered on later.
 */
public final class AnthropicClient {

    /** The Anthropic Messages API endpoint. */
    private static final String ENDPOINT = "https://api.anthropic.com/v1/messages";

    /** The Anthropic Models API endpoint, which lists the models a key can use. */
    private static final String MODELS_ENDPOINT = "https://api.anthropic.com/v1/models";

    /** The {@code anthropic-version} header value. */
    private static final String ANTHROPIC_VERSION = "2023-06-01";

    /** Default model id when none is configured: Claude Sonnet 4.6. */
    public static final String DEFAULT_MODEL = "claude-sonnet-4-6";

    /** Default upper bound on tool-use iterations when none is configured. */
    public static final int DEFAULT_MAX_TURNS = 16;

    /** Logs transient-failure retries so a mid-burst recovery still leaves a trace. */
    private static final Logger LOG = LoggerFactory.getLogger(AnthropicClient.class);

    /** Anthropic's status page, surfaced when a retryable overload/rate-limit exhausts all attempts. */
    private static final String STATUS_PAGE = "https://status.anthropic.com";

    /** Retry attempts for transient (429 / 5xx / I/O) failures, including 529 "overloaded". */
    private static final int MAX_ATTEMPTS = 6;

    /** Base backoff; attempt {@code n} waits ~{@code 2^n} times this, with full jitter. */
    private static final long BASE_BACKOFF_MILLIS = 500L;

    /** Ceiling on a single self-chosen (exponential) backoff wait. */
    private static final long MAX_BACKOFF_MILLIS = 30_000L;

    /**
     * Overall wall-clock budget for all backoff waits within one send. Bounds worst-case blocking of
     * the calling worker thread under a sustained overload, and caps how long a {@code retry-after}
     * signal is honoured.
     */
    private static final long MAX_TOTAL_RETRY_MILLIS = 90_000L;

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(30))
            .build();
    private final String apiKey;
    private final String model;
    private final int maxTokens;
    private final int maxTurns;
    /** The effort asked for, or {@code null} for the model's own default; see {@link #effort(String)}. */
    private String effort;

    /** The effort levels, least to most thorough, as {@code output_config.effort} names them. */
    public static final List<String> EFFORT_LEVELS = List.of("low", "medium", "high", "xhigh", "max");

    /** The effort levels each model accepts, from the Models API's capabilities. */
    private static final Map<String, List<String>> MODEL_EFFORT_LEVELS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Whether a request has already listed the models to learn their effort levels, so it lists once. */
    private static volatile boolean effortLevelsListed;

    /**
     * Creates a client with the default tool-use turn cap ({@link #DEFAULT_MAX_TURNS}).
     *
     * @param apiKey    the Anthropic API key (sent as {@code x-api-key})
     * @param model     the model id; {@link #DEFAULT_MODEL} when null/blank
     * @param maxTokens the response token cap; a sane default when not positive
     */
    public AnthropicClient(String apiKey, String model, int maxTokens) {
        this(apiKey, model, maxTokens, DEFAULT_MAX_TURNS);
    }

    /**
     * Creates a client with an explicit tool-use turn cap. A multi-statement caller (for
     * example the ANF lift, which may emit many statements across turns) passes a higher cap;
     * interactive callers keep the default so a single client's cap never inflates another's.
     *
     * @param apiKey    the Anthropic API key (sent as {@code x-api-key})
     * @param model     the model id; {@link #DEFAULT_MODEL} when null/blank
     * @param maxTokens the response token cap; a sane default when not positive
     * @param maxTurns  the upper bound on tool-use iterations; {@link #DEFAULT_MAX_TURNS} when
     *                  not positive
     */
    public AnthropicClient(String apiKey, String model, int maxTokens, int maxTurns) {
        this.apiKey = Objects.requireNonNull(apiKey, "apiKey");
        this.model = (model == null || model.isBlank()) ? DEFAULT_MODEL : model;
        this.maxTokens = maxTokens > 0 ? maxTokens : 8192;
        this.maxTurns = maxTurns > 0 ? maxTurns : DEFAULT_MAX_TURNS;
    }

    /**
     * Asks for an effort level ({@code output_config.effort}) on every request this client sends.
     * A level the model does not accept is left out, so the model answers at its own default
     * rather than refusing the request; so is every level while the model's levels are unknown.
     *
     * @param level one of {@link #EFFORT_LEVELS}; null or blank for the model's default
     * @return this client
     */
    public AnthropicClient effort(String level) {
        this.effort = level == null || level.isBlank() ? null : level;
        return this;
    }

    /**
     * The effort levels a model accepts, as the Models API last reported them.
     *
     * @param model the model id
     * @return the levels, least to most thorough (empty when the model takes no effort), or empty
     *         {@link Optional} while the models have not been listed
     */
    public static Optional<List<String>> effortLevels(String model) {
        return Optional.ofNullable(MODEL_EFFORT_LEVELS.get(model));
    }

    /** The effort level to send, or null: the one asked for, when the model accepts it. */
    private String effortToSend() {
        if (effort == null) {
            return null;
        }
        if (!MODEL_EFFORT_LEVELS.containsKey(model) && !effortLevelsListed) {
            effortLevelsListed = true;
            try {
                listModels(apiKey);
            } catch (AnthropicException ex) {
                LOG.warn("Could not list the models to learn their effort levels; asking at the model's default", ex);
            }
        }
        List<String> levels = MODEL_EFFORT_LEVELS.get(model);
        return levels != null && levels.contains(effort) ? effort : null;
    }

    /** The effort levels a model's {@code capabilities} say it accepts. */
    static List<String> effortLevelsIn(Map<String, Object> capabilities) {
        if (capabilities == null || !(capabilities.get("effort") instanceof Map<?, ?> effort)
                || !Boolean.TRUE.equals(effort.get("supported"))) {
            return List.of();
        }
        List<String> levels = new ArrayList<>();
        for (String level : EFFORT_LEVELS) {
            if (effort.get(level) instanceof Map<?, ?> leaf && Boolean.TRUE.equals(leaf.get("supported"))) {
                levels.add(level);
            }
        }
        return List.copyOf(levels);
    }

    /**
     * The subset of the Messages API response this client consumes.
     *
     * @param id          the message id
     * @param role        the message role (always {@code assistant})
     * @param stop_reason  why generation stopped ({@code end_turn},
     *                     {@code tool_use}, {@code max_tokens}, {@code refusal}, …)
     * @param content     the ordered content blocks (text and/or tool_use)
     * @param usage       token-usage counters (incl. cache read/creation)
     */
    public record Response(String id,
                           String role,
                           String stop_reason,
                           List<Map<String, Object>> content,
                           Map<String, Object> usage) {
    }

    /**
     * Runs a complete tool-use conversation for a single user message and
     * returns Claude's final text answer.
     *
     * @param system      the system prompt (cached); may be null/blank
     * @param tools       the read-only tools Claude may call
     * @param userMessage the user's message text
     * @return the concatenated text of Claude's final answer
     * @throws AnthropicException if the API call fails after retries
     */
    public String ask(String system, List<AnthropicTool> tools, String userMessage) {
        return ask(system, tools, List.of(), userMessage);
    }

    /**
     * Runs a complete tool-use exchange, seeded with {@code priorMessages} (the
     * conversation's prior clean user/assistant text turns), and returns Claude's
     * final text answer. Tool-use turns generated during this call are ephemeral —
     * only the prior clean turns carry across calls, which keeps a persisted
     * conversation history valid and compact.
     *
     * @param system        the system prompt (cached); may be null/blank
     * @param tools         the read-only tools Claude may call
     * @param priorMessages prior clean turns ({@code {role,content}} maps); may be empty
     * @param userMessage   the new user message text
     * @return the concatenated text of Claude's final answer
     * @throws AnthropicException if the API call fails after retries
     */
    public String ask(String system, List<AnthropicTool> tools,
                      List<Map<String, Object>> priorMessages, String userMessage) {
        return ask(system, tools, priorMessages, userMessage, AskListener.NOOP);
    }

    public String ask(String system, List<AnthropicTool> tools,
                      List<Map<String, Object>> priorMessages, String userMessage,
                      AskListener listener) {
        return ask(system, tools, priorMessages, userMessage, listener, () -> false);
    }

    /**
     * Runs a complete tool-use exchange and reports per-turn / per-tool progress,
     * wall-clock timing, and token/cache usage to {@code listener}.
     *
     * <p>Checks the worker thread's interrupt flag at each turn boundary, so a caller
     * that interrupts the thread (for example to cancel or to shut the area down)
     * aborts the loop rather than running every remaining turn in the background.
     *
     * <p>After each turn's tools run, {@code earlyStop} is polled: when it returns
     * {@code true} the loop ends immediately, without another model round-trip. A
     * tool-driven caller (for example a forced-emit tool that fills a sink) uses this
     * to avoid paying for the model's closing remark once the needed output exists.
     *
     * @param system        the system prompt (cached); may be null/blank
     * @param tools         the read-only tools Claude may call
     * @param priorMessages prior clean turns; may be empty
     * @param userMessage   the new user message text
     * @param listener      the progress observer; {@link AskListener#NOOP} when none
     * @param earlyStop     polled after each turn's tools execute; {@code true} ends
     *                      the loop early without a further request
     * @return the concatenated text of Claude's final answer
     * @throws AnthropicException if the API call fails after retries or is interrupted
     */
    public String ask(String system, List<AnthropicTool> tools,
                      List<Map<String, Object>> priorMessages, String userMessage,
                      AskListener listener, BooleanSupplier earlyStop) {
        return ask(system, tools, priorMessages, userMessage, listener, earlyStop, List::of);
    }

    /**
     * Runs a complete tool-use exchange in which the person may say more while it runs.
     *
     * <p>After each turn's tools run, and when another request follows, {@code saidMeanwhile} is
     * polled: what it returns goes to the model with the tools' results, as text after them, so
     * the model reads it before its next step. Nothing is polled once the model has answered
     * without calling a tool: what the person says then is the caller's to send as a new message.
     *
     * @param system        the system prompt (cached); may be null/blank
     * @param tools         the tools Claude may call
     * @param priorMessages prior clean turns; may be empty
     * @param userMessage   the new user message text
     * @param listener      the progress observer; {@link AskListener#NOOP} when none
     * @param earlyStop     polled after each turn's tools execute; {@code true} ends
     *                      the loop early without a further request
     * @param saidMeanwhile polled on the calling thread for what the person has said since the last
     *                      poll, oldest first; what it returns is taken as delivered
     * @return the concatenated text of Claude's final answer
     * @throws AnthropicException if the API call fails after retries or is interrupted
     */
    public String ask(String system, List<AnthropicTool> tools,
                      List<Map<String, Object>> priorMessages, String userMessage,
                      AskListener listener, BooleanSupplier earlyStop,
                      Supplier<List<String>> saidMeanwhile) {
        AskListener obs = (listener == null) ? AskListener.NOOP : listener;
        BooleanSupplier stop = (earlyStop == null) ? () -> false : earlyStop;
        Supplier<List<String>> said = (saidMeanwhile == null) ? List::of : saidMeanwhile;
        Map<String, AnthropicTool> byName = new HashMap<>();
        if (tools != null) {
            for (AnthropicTool t : tools) {
                byName.put(t.name(), t);
            }
        }

        List<Map<String, Object>> messages = new ArrayList<>();
        if (priorMessages != null) {
            messages.addAll(priorMessages);
        }
        messages.add(Map.of("role", "user", "content", userMessage));

        long start = System.nanoTime();
        int turn = 0;
        try {
            for (turn = 0; turn < maxTurns; turn++) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new AnthropicException("Interrupted before turn " + turn);
                }
                obs.onTurnStart(turn);
                long sent = System.nanoTime();
                Response resp = send(system, tools, messages, turn, obs);
                obs.onTurnEnd(turn, millisSince(sent), AskListener.Usage.from(resp.usage()));
                messages.add(Map.of("role", "assistant", "content", resp.content()));

                if (!"tool_use".equals(resp.stop_reason())) {
                    obs.onDone(resp.stop_reason(), turn + 1, millisSince(start));
                    return textOf(resp.content());
                }
                List<Map<String, Object>> results = toolResults(resp.content(), byName, turn, obs);
                messages.add(Map.of("role", "user", "content", results));
                if (stop.getAsBoolean()) {
                    obs.onDone("tool_complete", turn + 1, millisSince(start));
                    return textOf(resp.content());
                }
                if (turn + 1 < maxTurns) {
                    addSaid(results, said.get());
                }
            }
            obs.onDone("max_turns", maxTurns, millisSince(start));
            return "(stopped: tool-use loop exceeded " + maxTurns + " turns)";
        } catch (RuntimeException e) {
            obs.onError(e, turn, millisSince(start));
            throw e;
        }
    }

    /**
     * Adds what the person said while the tools ran to the user turn carrying the tools' results:
     * a text block each, after the results, which the Messages API requires to come first.
     *
     * @param results the turn's {@code tool_result} blocks, added to
     * @param said    what the person said, oldest first; blank entries are left out
     */
    static void addSaid(List<Map<String, Object>> results, List<String> said) {
        if (said == null) {
            return;
        }
        for (String text : said) {
            if (text != null && !text.isBlank()) {
                results.add(Map.of("type", "text", "text", text));
            }
        }
    }

    /** Executes every {@code tool_use} block and builds the {@code tool_result} list. */
    private static List<Map<String, Object>> toolResults(List<Map<String, Object>> content,
                                                         Map<String, AnthropicTool> byName,
                                                         int turn, AskListener obs) {
        List<Map<String, Object>> results = new ArrayList<>();
        for (Map<String, Object> block : content) {
            if (!"tool_use".equals(block.get("type"))) {
                continue;
            }
            String id = String.valueOf(block.get("id"));
            String name = String.valueOf(block.get("name"));
            Object rawInput = block.getOrDefault("input", Map.of());
            @SuppressWarnings("unchecked")
            Map<String, Object> input = rawInput instanceof Map<?, ?> m
                    ? (Map<String, Object>) m
                    : Map.of();

            obs.onToolCall(turn, name, input);
            long toolStart = System.nanoTime();
            String out;
            boolean isError = false;
            AnthropicTool tool = byName.get(name);
            if (tool == null) {
                out = "Unknown tool: " + name;
                isError = true;
            } else {
                try {
                    out = tool.execute(input);
                } catch (RuntimeException e) {
                    out = "Tool error: " + e.getMessage();
                    isError = true;
                }
            }
            obs.onToolResult(turn, name, millisSince(toolStart), isError);

            Map<String, Object> tr = new LinkedHashMap<>();
            tr.put("type", "tool_result");
            tr.put("tool_use_id", id);
            tr.put("content", out);
            if (isError) {
                tr.put("is_error", Boolean.TRUE);
            }
            results.add(tr);
        }
        return results;
    }

    /**
     * A model the API key can use, as the Models API lists it.
     *
     * @param id           the model id, as a request names it
     * @param display_name its name for people
     * @param created_at   its release date, RFC 3339
     * @param capabilities what it supports, as a tree with {@code supported} at each leaf
     */
    public record ModelInfo(String id, String display_name, String created_at, Map<String, Object> capabilities) {
    }

    /** One page of the Models API's list. */
    private record ModelPage(List<ModelInfo> data, boolean has_more, String last_id) {
    }

    /**
     * Lists the models an API key can use, newest first, through the Models API
     * ({@code GET /v1/models}), following its pages.
     *
     * @param apiKey the Anthropic API key
     * @return the models
     * @throws AnthropicException when the API refuses or cannot be reached
     */
    public static List<ModelInfo> listModels(String apiKey) {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
        List<ModelInfo> models = new ArrayList<>();
        String after = null;
        for (int page = 0; page < 20; page++) {
            String query = "?limit=1000" + (after == null ? "" : "&after_id=" + java.net.URLEncoder.encode(after, java.nio.charset.StandardCharsets.UTF_8));
            HttpRequest request = HttpRequest.newBuilder(URI.create(MODELS_ENDPOINT + query))
                    .timeout(Duration.ofSeconds(30))
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", ANTHROPIC_VERSION)
                    .GET()
                    .build();
            HttpResponse<String> response;
            try {
                response = client.send(request, HttpResponse.BodyHandlers.ofString());
            } catch (IOException e) {
                throw new AnthropicException("I/O error listing models: " + e.getMessage(), e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AnthropicException("Interrupted while listing models", e);
            }
            if (response.statusCode() / 100 != 2) {
                throw new AnthropicException("Anthropic API returned " + response.statusCode() + " listing models: " + response.body());
            }
            ModelPage parsed = Json.parse(response.body(), ModelPage.class);
            if (parsed.data() != null) {
                models.addAll(parsed.data());
            }
            if (!parsed.has_more() || parsed.last_id() == null) {
                break;
            }
            after = parsed.last_id();
        }
        for (ModelInfo listed : models) {
            MODEL_EFFORT_LEVELS.put(listed.id(), effortLevelsIn(listed.capabilities()));
        }
        effortLevelsListed = true;
        return models;
    }

    /** Sends one request and returns the parsed response, reporting retries to {@code obs}. */
    private Response send(String system, List<AnthropicTool> tools, List<Map<String, Object>> messages,
                          int turn, AskListener obs) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("max_tokens", maxTokens);
        if (system != null && !system.isBlank()) {
            body.put("system", List.of(cacheableText(system)));
        }
        body.put("messages", messages);
        if (tools != null && !tools.isEmpty()) {
            body.put("tools", toolDefs(tools));
        }
        String level = effortToSend();
        if (level != null) {
            body.put("output_config", Map.of("effort", level));
        }

        HttpRequest request = HttpRequest.newBuilder(URI.create(ENDPOINT))
                .timeout(Duration.ofMinutes(2))
                .header("content-type", "application/json")
                .header("x-api-key", apiKey)
                .header("anthropic-version", ANTHROPIC_VERSION)
                .POST(HttpRequest.BodyPublishers.ofString(Json.stringify(body)))
                .build();

        HttpResponse<String> response = sendWithRetry(request, turn, obs);
        int status = response.statusCode();
        if (status / 100 != 2) {
            throw new AnthropicException("Anthropic API returned " + status + ": " + response.body());
        }
        return Json.parse(response.body(), Response.class);
    }

    /**
     * POSTs with full-jitter exponential backoff on 429 / 5xx / I/O errors (529 "overloaded"
     * included), honouring a {@code retry-after} header when the server sends one. Bounded three ways:
     * at most {@link #MAX_ATTEMPTS} attempts; an overall {@link #MAX_TOTAL_RETRY_MILLIS} wall-clock
     * budget (give up rather than start a wait that would exceed it); and prompt abort on thread
     * interruption (the cancel/shutdown contract) — checked at the loop top and on an interrupted
     * sleep, so no further live POSTs fire once cancelled. Each retry is logged. The surfaced message
     * names the condition (overloaded / rate-limited / server error), since it propagates into the
     * assistant transcript.
     */
    private HttpResponse<String> sendWithRetry(HttpRequest request, int turn, AskListener obs) {
        long deadlineNanos = System.nanoTime() + MAX_TOTAL_RETRY_MILLIS * 1_000_000L;
        AnthropicException last = null;
        int lastStatus = 0;
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            if (Thread.currentThread().isInterrupted()) {
                throw new AnthropicException("Interrupted while contacting Anthropic API");
            }
            long retryAfterMillis = -1L;
            String retryReason = "transient error";
            try {
                HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
                int status = response.statusCode();
                if (status != 429 && status < 500) {
                    return response;
                }
                lastStatus = status;
                last = new AnthropicException(describeRetryable(status, attempt));
                retryReason = describeRetryableKind(status);
                retryAfterMillis = retryAfterMillis(response, Clock.systemUTC());
            } catch (IOException e) {
                String detail = (e.getMessage() != null) ? e.getMessage() : e.toString();
                last = new AnthropicException("I/O error contacting Anthropic API: " + detail, e);
                retryReason = "Connection problem";
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AnthropicException("Interrupted while contacting Anthropic API", e);
            }
            if (attempt == MAX_ATTEMPTS - 1) {
                break;
            }
            long waitMillis = backoffWaitMillis(attempt, retryAfterMillis, ThreadLocalRandom.current());
            long remainingMillis = (deadlineNanos - System.nanoTime()) / 1_000_000L;
            if (waitMillis > remainingMillis) {
                // the next wait would exceed the overall budget — give up now rather than sleep to fail
                break;
            }
            String reason = last.getMessage();
            String retryActivity = retryReason;
            LOG.warn("{}; retrying in {} ms", reason, waitMillis);
            obs.onRetry(turn, attempt + 1, MAX_ATTEMPTS, waitMillis, retryActivity);
            if (!sleep(waitMillis)) {
                throw new AnthropicException("Interrupted during retry backoff");
            }
        }
        if (last != null && (lastStatus == 429 || lastStatus >= 500)) {
            // A sustained overload/rate-limit no client retry can fix — point the user at the status page.
            throw new AnthropicException(last.getMessage() + "; check " + STATUS_PAGE);
        }
        throw (last != null) ? last : new AnthropicException("Anthropic API request failed");
    }

    /** The condition name for a retryable status, without an attempt counter (for the status strip). */
    static String describeRetryableKind(int status) {
        String kind = switch (status) {
            case 529 -> "overloaded (529)";
            case 429 -> "rate-limited (429)";
            default -> "server error (" + status + ")";
        };
        return "Anthropic API " + kind;
    }

    /** The condition plus the attempt counter, for the log and the transcript-facing exception message. */
    static String describeRetryable(int status, int attempt) {
        return describeRetryableKind(status) + " on attempt " + (attempt + 1) + "/" + MAX_ATTEMPTS;
    }

    /**
     * The server's requested wait from a {@code retry-after} header, in millis, or {@code -1} when
     * absent, non-positive, or unparseable (caller falls back to exponential backoff). Accepts the
     * delta-seconds form (bounded to {@link #MAX_TOTAL_RETRY_MILLIS} so a hostile large value cannot
     * overflow) and the HTTP-date form (resolved against {@code clock}; a past date yields {@code -1}).
     *
     * @param response the HTTP response
     * @param clock    the clock for resolving an HTTP-date {@code retry-after}
     * @return the requested wait in millis, or {@code -1}
     */
    static long retryAfterMillis(HttpResponse<?> response, Clock clock) {
        return response.headers().firstValue("retry-after").map(raw -> {
            String value = raw.trim();
            try {
                long seconds = Long.parseLong(value);
                return (seconds <= 0) ? -1L : Math.min(seconds, MAX_TOTAL_RETRY_MILLIS / 1000L) * 1000L;
            } catch (NumberFormatException notSeconds) {
                try {
                    ZonedDateTime when = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME);
                    long millis = Duration.between(ZonedDateTime.now(clock), when).toMillis();
                    return (millis > 0) ? millis : -1L;
                } catch (RuntimeException notDate) {
                    return -1L;
                }
            }
        }).orElse(-1L);
    }

    /** Builds the {@code tools} array; caches the (stable) tool-list prefix. */
    private static List<Map<String, Object>> toolDefs(List<AnthropicTool> tools) {
        List<Map<String, Object>> defs = new ArrayList<>();
        for (int i = 0; i < tools.size(); i++) {
            AnthropicTool t = tools.get(i);
            Map<String, Object> def = new LinkedHashMap<>();
            def.put("name", t.name());
            def.put("description", t.description());
            def.put("input_schema", t.inputSchema());
            if (i == tools.size() - 1) {
                def.put("cache_control", Map.of("type", "ephemeral"));
            }
            defs.add(def);
        }
        return defs;
    }

    /** A cacheable system text block. */
    private static Map<String, Object> cacheableText(String text) {
        Map<String, Object> block = new LinkedHashMap<>();
        block.put("type", "text");
        block.put("text", text);
        block.put("cache_control", Map.of("type", "ephemeral"));
        return block;
    }

    /** Concatenates the {@code text} blocks of a content array. */
    private static String textOf(List<Map<String, Object>> content) {
        StringBuilder sb = new StringBuilder();
        for (Map<String, Object> block : content) {
            if ("text".equals(block.get("type"))) {
                Object text = block.get("text");
                if (text != null) {
                    sb.append(text);
                }
            }
        }
        return sb.toString();
    }

    /** Elapsed milliseconds since a {@link System#nanoTime()} reading. */
    private static long millisSince(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }

    /**
     * The wait before the next attempt, in millis. A positive {@code retryAfterMillis} (a server
     * {@code retry-after} signal) is honoured verbatim — the caller bounds it by the overall budget;
     * otherwise it is full-jitter exponential — a uniform random in {@code [cap/2, cap]} where
     * {@code cap = min(2^attempt * BASE, MAX)} — which spreads retries instead of synchronising them.
     * Pure and deterministic given {@code rng}, so the policy is unit-testable.
     *
     * @param attempt          the zero-based attempt that just failed
     * @param retryAfterMillis the server-requested wait in millis, or non-positive for none
     * @param rng              the randomness source for the jitter
     * @return the wait in millis (never negative)
     */
    static long backoffWaitMillis(int attempt, long retryAfterMillis, RandomGenerator rng) {
        if (retryAfterMillis > 0) {
            return retryAfterMillis;
        }
        long cap = Math.min((long) (Math.pow(2, attempt) * BASE_BACKOFF_MILLIS), MAX_BACKOFF_MILLIS);
        long half = cap / 2;
        return half + rng.nextLong(half + 1);
    }

    /**
     * Sleeps for {@code millis}, returning {@code false} (re-asserting the interrupt) if interrupted —
     * so the caller can abort the retry loop at once instead of firing another live request.
     *
     * @param millis the sleep duration
     * @return {@code true} if the full sleep elapsed, {@code false} if interrupted
     */
    private static boolean sleep(long millis) {
        try {
            Thread.sleep(millis);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
