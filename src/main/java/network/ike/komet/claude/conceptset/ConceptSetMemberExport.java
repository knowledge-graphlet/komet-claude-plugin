/*
 * Copyright © 2026 Knowledge Graphlet, LLC and IKE Network contributors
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

import dev.ikm.tinkar.common.util.time.DateTimeUtil;
import dev.ikm.tinkar.coordinate.stamp.calculator.Latest;
import dev.ikm.tinkar.coordinate.view.calculator.ViewCalculator;
import dev.ikm.tinkar.entity.EntityVersion;
import dev.ikm.tinkar.entity.SemanticEntityVersion;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetMembers;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetMembers.Member;
import network.ike.komet.claude.conceptset.evaluation.ConceptSetSpecificationResult;
import network.ike.komet.document.ComponentText;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import java.util.function.LongFunction;
import java.util.stream.Gatherers;

/**
 * Writes the members of a concept set as a file of tab-separated text
 * (IKE-Network/ike-issues#1445; KEC ruled the form on 2026-12-11).
 *
 * <p>A member is one line: its public identifier, the name the view shows for it, and
 * {@code Active} or {@code Inactive}. The members are in the order of their names, under a heading
 * line that names the three columns. Above the heading, lines that begin with {@code #} say where
 * the members came from: the set, its specification and which version of it, the specification's
 * ECL text when it has one, the view the members were worked out under, when they were counted,
 * and how many there are. A
 * specification has no members of its own, only members under a view, so a file without those
 * lines would not say what it is a list of.
 *
 * <p>A member is identified by every UUID of its public identifier, joined by commas, and never by
 * a nid. The file is UTF-8. It is written beside where it is to be and moved into place when
 * every line is in it, so an export given up or failed part way leaves no file. Nothing here is of
 * the screen.
 */
public final class ConceptSetMemberExport {

    /** The heading line: the three columns of a member's line. */
    public static final String COLUMNS = "Public identifier\tName\tStatus";
    /** The status of a member whose latest version under the view is active. */
    public static final String ACTIVE = "Active";
    /** The status of a member whose latest version under the view is not active. */
    public static final String INACTIVE = "Inactive";
    /** What a file is named by when a person has not named it: the extension of tab-separated text. */
    public static final String EXTENSION = ".tsv";

    /** How many members are read at once. */
    private static final int READERS = Math.max(2, Runtime.getRuntime().availableProcessors());

    private ConceptSetMemberExport() {
    }

    /**
     * Where the members of a file came from, as its first lines say it.
     *
     * @param set           the name of the set; null for a specification that is of no named set
     * @param specification which specification the members were worked out from, and which version
     *                      of it
     * @param eclText       the specification's ECL text; null when it has none
     */
    public record Source(String set, String specification, String eclText) {
    }

    /**
     * What an export did.
     *
     * @param completed whether the file was written
     * @param message   what was written and where, or why nothing was
     */
    public record Exported(boolean completed, String message) {
    }

    /**
     * Where the members shown for a concept's specification came from.
     *
     * @param specified the nid of the concept that names the set; 0 for a specification that is of
     *                  no named set
     * @param eclText   the ECL text of the specification shown; null when it has none
     * @param view      the view names and the stored specification are read under
     * @return the source, as a file says it
     */
    public static Source source(long specified, String eclText, ViewCalculator view) {
        if (specified == 0) {
            return new Source(null, "of no named set, and not stored in the knowledge base", eclText);
        }
        String name = ComponentText.name(view, specified);
        Optional<SemanticEntityVersion> stored = ConceptSetSpecificationWrites.specificationOf(specified, view);
        if (stored.isEmpty()) {
            return new Source(name, "not stored in the knowledge base under this view", eclText);
        }
        SemanticEntityVersion version = stored.get();
        String identifier = ComponentText.publicIdKey(version.publicId());
        return new Source(name, version.uncommitted()
                ? identifier + ", a version not yet published"
                : identifier + ", the version of " + utc(Instant.ofEpochMilli(version.stamp().time())), eclText);
    }

    /**
     * Writes the members to a file, by name.
     *
     * @param file      the file to write; one that is there already is replaced
     * @param source    where the members came from
     * @param members   the members, and the view they were worked out under
     * @param names     the name of a concept as the list of members shows it; asked from several
     *                  threads at once
     * @param view      the view a member's status is read under
     * @param cancelled whether the person gave up; an export given up leaves no file
     * @return what was written, or why nothing was
     */
    public static Exported export(Path file, Source source, ConceptSetSpecificationResult members,
                                  LongFunction<String> names, ViewCalculator view, BooleanSupplier cancelled) {
        Path target = file.toAbsolutePath();
        Path part = null;
        try {
            List<Member> named = ConceptSetMembers.byName(members.conceptNids().toArray(), names, cancelled);
            // Made as any file a person saves is, so it can be read by whoever the folder lets read it.
            part = target.resolveSibling("." + target.getFileName() + "."
                    + Long.toHexString(ThreadLocalRandom.current().nextLong()) + ".part");
            try (BufferedWriter out = Files.newBufferedWriter(part, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                for (String line : heading(source, members, Instant.now())) {
                    out.write(line);
                    out.write('\n');
                }
                // The lines are worked out several at a time and written in the order of the names.
                for (String line : (Iterable<String>) named.stream()
                        .gather(Gatherers.mapConcurrent(READERS, member -> cancelled.getAsBoolean() ? "" : line(member, view)))
                        ::iterator) {
                    out.write(line);
                    out.write('\n');
                }
            }
            if (cancelled.getAsBoolean()) {
                throw new CancellationException();
            }
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
            part = null;
            return new Exported(true, "Wrote " + members.memberCount().toLowerCase() + " to " + target.getFileName()
                    + ", in " + target.getParent() + ".");
        } catch (CancellationException given) {
            return new Exported(false, "The export was given up. No file was written.");
        } catch (IOException | RuntimeException notWritten) {
            return new Exported(false, "The members could not be written to " + target.getFileName() + ": "
                    + why(notWritten, target) + ".");
        } finally {
            if (part != null) {
                try {
                    Files.deleteIfExists(part);
                } catch (IOException left) {
                    // the part written so far stays beside where the file was to be; nothing reads it
                }
            }
        }
    }

    /** Why a file could not be written, in words a person can act on. */
    private static String why(Exception notWritten, Path target) {
        if (notWritten instanceof NoSuchFileException) {
            return "there is no folder " + target.getParent();
        }
        if (notWritten instanceof AccessDeniedException) {
            return "Komet may not write in the folder " + target.getParent();
        }
        String said = notWritten.getMessage();
        return said == null || said.isBlank() ? notWritten.getClass().getSimpleName() : said.strip().replaceAll("\\.$", "");
    }

    /**
     * A name for the file of a set's members, from the set's name: the characters a file name
     * cannot have are left out.
     *
     * @param set the name of the set, or null for a specification that is of no named set
     * @return the file name, with the extension of tab-separated text
     */
    public static String fileName(String set) {
        String plain = set == null ? "" : set.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ").replaceAll("\\s+", " ").strip();
        return (plain.isEmpty() ? "Concept set" : plain) + " members" + EXTENSION;
    }

    /**
     * The lines above the members: where they came from, each beginning with {@code #}, and then
     * the heading line.
     *
     * @param source  where the members came from
     * @param members the members, and the view they were worked out under
     * @param written when the file is written
     * @return the lines
     */
    static List<String> heading(Source source, ConceptSetSpecificationResult members, Instant written) {
        List<String> lines = new ArrayList<>();
        lines.add("# Members of a concept set, written by Komet on " + utc(written));
        lines.add("# Set: " + (source.set() == null ? "not named" : oneLine(source.set())));
        lines.add("# Specification: " + oneLine(source.specification()));
        if (source.eclText() != null && !source.eclText().isBlank()) {
            lines.add("# ECL text: " + oneLine(source.eclText()));
        }
        lines.add("# View: " + oneLine(members.viewStamp()));
        lines.add("# Counted at: " + utc(Instant.ofEpochMilli(members.countedAt())));
        lines.add("# Members: " + String.format("%,d", members.size()));
        lines.add(COLUMNS);
        return lines;
    }

    /**
     * A member's line: its public identifier, its name and its status, with a tab between them.
     *
     * @param member the member, with the name the list shows for it
     * @param view   the view its status is read under
     * @return the line
     */
    static String line(Member member, ViewCalculator view) {
        Latest<EntityVersion> latest = view.latest(member.nid());
        boolean inactive = latest.isPresent() && !latest.get().active();
        return ComponentText.publicIdKey(member.nid()).orElse(ComponentText.UNIDENTIFIED)
                + "\t" + oneLine(member.name()) + "\t" + (inactive ? INACTIVE : ACTIVE);
    }

    /** Text as one field of one line: a tab or a line end in it would start another field or line. */
    private static String oneLine(String text) {
        return text == null ? "" : text.replaceAll("[\\t\\r\\n]+", " ").strip();
    }

    private static String utc(Instant time) {
        return DateTimeUtil.format(time.toEpochMilli(), DateTimeUtil.FORMATTER, ZoneOffset.UTC) + " UTC";
    }
}
