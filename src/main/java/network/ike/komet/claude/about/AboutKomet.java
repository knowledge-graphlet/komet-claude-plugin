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
package network.ike.komet.claude.about;

import dev.ikm.komet.framework.KometVersion;
import dev.ikm.komet.framework.view.ViewProperties;
import dev.ikm.tinkar.common.service.ServiceKeys;
import dev.ikm.tinkar.common.service.ServiceProperties;
import network.ike.komet.claude.anthropic.AnthropicTool;
import network.ike.komet.document.ComponentText;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.module.ResolvedModule;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.Manifest;

/**
 * What the assistant is told about the Komet it runs in, which nothing told it before
 * 2026-12-04: asked "What version are you running?", it could only say that it did not know.
 *
 * <p>Two things, for two uses. {@link #promptSection(KometVersion)} is a short section of
 * every request's system prompt: the version and when it was built, so the assistant can say
 * which Komet this is without a tool. {@link #tool(Supplier, Supplier)} is {@code about_komet},
 * which reads the rest when the person asks for it: Java and JavaFX, the knowledge base that is
 * open, who Komet is open as, the model answering, and each jar loaded as a plugin.
 *
 * <p>A jar says which commit it was built from in its manifest's {@code Build-Commit}, and
 * when in {@code Build-Time}. No IKE build writes those yet, so the report names each jar by
 * its file, its Maven version and a fingerprint of its bytes, and shows the commit and time for
 * any jar that does carry them.
 */
public final class AboutKomet {

    private static final Logger LOG = LoggerFactory.getLogger(AboutKomet.class);

    /** The manifest attribute naming the commit a jar was built from. */
    static final String BUILD_COMMIT = "Build-Commit";
    /** The manifest attribute saying when a jar was built. */
    static final String BUILD_TIME = "Build-Time";

    private static final DateTimeFormatter DATED = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    /** Fingerprints by file, size and time: a jar is read once, not at every call. */
    private static final Map<String, String> FINGERPRINTS = new ConcurrentHashMap<>();

    private AboutKomet() {
    }

    /**
     * One jar loaded as a plugin, or as a library a plugin brings.
     *
     * @param title       the manifest's {@code Implementation-Title}; blank when it has none
     * @param version     the manifest's {@code Implementation-Version}; blank when it has none
     * @param file        the jar's file name
     * @param commit      the commit it was built from; blank when the jar does not say
     * @param builtAt     when it was built; blank when the jar does not say
     * @param dated       the file's own date, in UTC; blank when it could not be read
     * @param fingerprint the first twelve hex digits of the SHA-256 of the file; blank when it could not be read
     */
    record Jar(String title, String version, String file, String commit, String builtAt, String dated, String fingerprint) {
    }

    /**
     * What a report says; a part that is not known is blank.
     *
     * @param komet         the Komet that is running
     * @param java          the Java runtime's version
     * @param javafx        the JavaFX runtime's version
     * @param system        the operating system and the processor it runs on
     * @param knowledgeBase the name of the folder of the knowledge base that is open
     * @param openAs        who Komet is open as: the author its changes are made as
     * @param model         the model answering in the assistant that asked
     * @param jars          the jars loaded as plugins
     * @param folders       how many modules of the plugin layer are folders of classes and not jars
     */
    record Facts(KometVersion komet, String java, String javafx, String system, String knowledgeBase, String openAs,
                 String model, List<Jar> jars, int folders) {
    }

    /**
     * The section of the system prompt that says which Komet this is.
     *
     * @param running the Komet that is running
     * @return the section, beginning with a blank line, to append to a system prompt
     */
    public static String promptSection(KometVersion running) {
        StringBuilder section = new StringBuilder("\n\n## This Komet\n\n");
        if (running != null && running.known()) {
            section.append("You are running in Komet ").append(running.version());
            if (!running.builtAt().isBlank()) {
                section.append(", built ").append(running.builtAt());
            }
            section.append(". Say so when the person asks which version this is, or which version you are.");
        } else {
            section.append("You are running in a Komet that recorded no version: it was started from a development tree, "
                    + "not installed. Say so when the person asks which version this is.");
        }
        section.append(" `about_komet` reads the rest: each plugin that is loaded, Java and JavaFX, the knowledge base that "
                + "is open, who Komet is open as, and the model answering. Never give a version, a date or a plugin's "
                + "build from memory.");
        return section.toString();
    }

    /**
     * The {@code about_komet} tool.
     *
     * @param viewProperties the view of the assistant that asks, for who Komet is open as; may supply {@code null}
     * @param model          the model answering in the assistant that asks; may supply {@code null}
     * @return the tool
     */
    public static AnthropicTool tool(Supplier<ViewProperties> viewProperties, Supplier<String> model) {
        return new AnthropicTool() {
            @Override
            public String name() {
                return "about_komet";
            }

            @Override
            public String description() {
                return "Say which Komet this is: its version and when it was built, Java and JavaFX, the knowledge base "
                        + "that is open, who Komet is open as, the model answering, and each jar loaded as a plugin with "
                        + "its file, its version and what tells one build of it from another. Use it when the person asks "
                        + "what version of Komet, of a plugin or of you they are running, or for the details of a fault "
                        + "they are reporting. The system prompt already gives Komet's version and build time: call this "
                        + "for the rest, and never give any of it from memory. Takes no input. It only reads; nothing is "
                        + "written.";
            }

            @Override
            public Map<String, Object> inputSchema() {
                Map<String, Object> schema = new LinkedHashMap<>();
                schema.put("type", "object");
                schema.put("properties", new LinkedHashMap<String, Object>());
                schema.put("required", List.of());
                return schema;
            }

            @Override
            public String execute(Map<String, Object> input) {
                try {
                    return report(facts(viewProperties, model, AboutKomet.class.getModule().getLayer()));
                } catch (RuntimeException e) {
                    LOG.warn("Could not read which Komet this is", e);
                    return "Error: " + (e.getMessage() == null ? e.toString() : e.getMessage());
                }
            }
        };
    }

    /** What is known of the Komet that is running, read now. */
    static Facts facts(Supplier<ViewProperties> viewProperties, Supplier<String> model, ModuleLayer layer) {
        List<Jar> jars = jars(layer);
        return new Facts(KometVersion.current(),
                System.getProperty("java.runtime.version", System.getProperty("java.version", "")),
                System.getProperty("javafx.runtime.version", ""),
                (System.getProperty("os.name", "") + " " + System.getProperty("os.version", "")).strip()
                        + (System.getProperty("os.arch") == null ? "" : " on " + System.getProperty("os.arch")),
                knowledgeBase(), openAs(viewProperties), model == null || model.get() == null ? "" : model.get(),
                jars, folders(layer));
    }

    /**
     * The report as the assistant reads it.
     *
     * @param facts what is known
     * @return the report
     */
    static String report(Facts facts) {
        StringBuilder out = new StringBuilder();
        KometVersion komet = facts.komet();
        if (komet != null && komet.known()) {
            out.append("Komet ").append(komet.version());
            out.append(komet.builtAt().isBlank() ? "; when it was built is not recorded." : ", built " + komet.builtAt() + ".");
        } else {
            out.append("This Komet recorded no version: it was started from a development tree, not installed.");
        }
        out.append('\n');
        List<String> runtime = new ArrayList<>();
        if (!facts.java().isBlank()) {
            runtime.add("Java " + facts.java());
        }
        if (!facts.javafx().isBlank()) {
            runtime.add("JavaFX " + facts.javafx());
        }
        if (!facts.system().isBlank()) {
            runtime.add(facts.system());
        }
        if (!runtime.isEmpty()) {
            out.append(String.join("; ", runtime)).append(".\n");
        }
        out.append("Knowledge base: ").append(facts.knowledgeBase().isBlank() ? "in memory only, with no folder" : facts.knowledgeBase()).append(".\n");
        out.append("Komet is open as: ").append(facts.openAs().isBlank() ? "not known from here" : facts.openAs()).append(".\n");
        if (!facts.model().isBlank()) {
            out.append("The model answering in this assistant: ").append(facts.model()).append(".\n");
        }
        List<Jar> jars = facts.jars();
        if (jars.isEmpty()) {
            out.append("\nNo jars are loaded as plugins here");
            out.append(facts.folders() > 0 ? ": " + facts.folders() + " modules are loaded from folders of classes, as in a development run."
                    : ": this Komet was not started with a plugins folder.");
            return out.append('\n').toString();
        }
        out.append("\nJars loaded as plugins, with the libraries they bring (").append(jars.size()).append("):\n");
        boolean anyCommit = false;
        for (Jar jar : jars) {
            out.append("- ");
            String named = (jar.title() + " " + jar.version()).strip();
            out.append(named.isBlank() ? jar.file() : named + ": " + jar.file());
            if (!jar.commit().isBlank()) {
                anyCommit = true;
                out.append(", commit ").append(jar.commit());
            }
            if (!jar.builtAt().isBlank()) {
                out.append(", built ").append(jar.builtAt());
            }
            if (!jar.dated().isBlank()) {
                out.append(", file dated ").append(jar.dated());
            }
            if (!jar.fingerprint().isBlank()) {
                out.append(", fingerprint ").append(jar.fingerprint());
            }
            out.append('\n');
        }
        if (facts.folders() > 0) {
            out.append(facts.folders()).append(" more modules are loaded from folders of classes, as in a development run.\n");
        }
        out.append("\nHow to read this: a plugin's version is its Maven version, and one that ends in SNAPSHOT does not "
                + "say which commit it was built from. ");
        out.append(anyCommit ? "A jar that names a commit was built from that commit. For the others, the "
                : "None of these jars names the commit it was built from, so the ");
        out.append("fingerprint (the first twelve hex digits of the SHA-256 of the jar) is what tells one build of a "
                + "plugin from another: two Komets that show the same fingerprint for a jar run the same plugin. A file's "
                + "date is when that file was written on this computer or packed into the installer, which is not always "
                + "when it was built. Komet's own version, at the top, names the whole application as it was built and "
                + "installed.\n");
        return out.toString();
    }

    /**
     * The jars of a module layer, by file name.
     *
     * @param layer the layer the plugins are loaded in; {@code null} or the boot layer has no plugins
     * @return the jars; empty when the layer is the boot layer or has none
     */
    static List<Jar> jars(ModuleLayer layer) {
        List<Jar> jars = new ArrayList<>();
        for (Path file : files(layer)) {
            if (Files.isRegularFile(file) && file.getFileName().toString().endsWith(".jar")) {
                jars.add(jar(file));
            }
        }
        jars.sort(Comparator.comparing(Jar::file));
        return List.copyOf(jars);
    }

    /** How many modules of a layer are folders of classes and not jars. */
    static int folders(ModuleLayer layer) {
        int folders = 0;
        for (Path file : files(layer)) {
            if (Files.isDirectory(file)) {
                folders++;
            }
        }
        return folders;
    }

    /** Where each module of a layer was loaded from, for those loaded from this computer's files. */
    private static List<Path> files(ModuleLayer layer) {
        List<Path> files = new ArrayList<>();
        if (layer == null || layer == ModuleLayer.boot()) {
            return files;
        }
        for (ResolvedModule module : layer.configuration().modules()) {
            Optional<URI> location = module.reference().location();
            if (location.isPresent() && "file".equals(location.get().getScheme())) {
                try {
                    files.add(Path.of(location.get()));
                } catch (RuntimeException e) {
                    LOG.debug("A module's location is not a path: {}", location.get(), e);
                }
            }
        }
        return files;
    }

    /**
     * What one jar says of itself.
     *
     * @param file the jar
     * @return its title, version, commit and build time from the manifest, its file's date and its fingerprint
     */
    static Jar jar(Path file) {
        String title = "";
        String version = "";
        String commit = "";
        String builtAt = "";
        try (JarFile jar = new JarFile(file.toFile())) {
            Manifest manifest = jar.getManifest();
            if (manifest != null) {
                Attributes main = manifest.getMainAttributes();
                title = text(main.getValue(Attributes.Name.IMPLEMENTATION_TITLE));
                version = text(main.getValue(Attributes.Name.IMPLEMENTATION_VERSION));
                commit = text(main.getValue(BUILD_COMMIT));
                builtAt = text(main.getValue(BUILD_TIME));
            }
        } catch (IOException | RuntimeException e) {
            LOG.debug("Could not read the manifest of {}", file, e);
        }
        String dated = "";
        try {
            Instant modified = Files.getLastModifiedTime(file).toInstant();
            dated = DATED.format(modified);
        } catch (IOException e) {
            LOG.debug("Could not read the date of {}", file, e);
        }
        return new Jar(title, version, file.getFileName().toString(), commit, builtAt, dated, fingerprint(file));
    }

    /** The first twelve hex digits of the SHA-256 of a file; blank when the file could not be read. */
    static String fingerprint(Path file) {
        try {
            String key = file.toAbsolutePath() + "|" + Files.size(file) + "|" + Files.getLastModifiedTime(file).toMillis();
            String known = FINGERPRINTS.get(key);
            if (known != null) {
                return known;
            }
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = Files.newInputStream(file)) {
                byte[] buffer = new byte[1 << 16];
                for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) {
                    digest.update(buffer, 0, read);
                }
            }
            String fingerprint = HexFormat.of().formatHex(digest.digest()).substring(0, 12);
            FINGERPRINTS.put(key, fingerprint);
            return fingerprint;
        } catch (IOException | NoSuchAlgorithmException e) {
            LOG.debug("Could not fingerprint {}", file, e);
            return "";
        }
    }

    /** The name of the folder of the knowledge base that is open; blank when it has none. */
    private static String knowledgeBase() {
        try {
            Optional<File> root = ServiceProperties.get(ServiceKeys.DATA_STORE_ROOT);
            return root.map(File::getName).orElse("");
        } catch (RuntimeException e) {
            LOG.debug("Could not read the knowledge base's folder", e);
            return "";
        }
    }

    /** The name of the author Komet's changes are made as, in the asking assistant's view; blank when not known. */
    private static String openAs(Supplier<ViewProperties> viewProperties) {
        try {
            ViewProperties view = viewProperties == null ? null : viewProperties.get();
            if (view == null) {
                return "";
            }
            long author = view.nodeView().editCoordinate().getAuthorForChanges().nid();
            return ComponentText.name(view.calculator(), author);
        } catch (RuntimeException e) {
            LOG.debug("Could not read who Komet is open as", e);
            return "";
        }
    }

    private static String text(String value) {
        return value == null ? "" : value.strip();
    }
}
