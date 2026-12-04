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
import network.ike.komet.claude.anthropic.AnthropicTool;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What the assistant is told of the Komet it runs in: asked "What version are you running?" on
 * 2026-12-04 it could only answer that nothing told it.
 */
class AboutKometTest {

    private static final KometVersion INSTALLED = new KometVersion("26.1204.1821", "2026-12-04 18:21 UTC");

    /** Writes a jar with a manifest of these attributes and one entry of this text. */
    private static Path jar(Path file, String text, String... attributes) throws IOException {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        for (int i = 0; i < attributes.length; i += 2) {
            manifest.getMainAttributes().putValue(attributes[i], attributes[i + 1]);
        }
        try (OutputStream out = Files.newOutputStream(file); JarOutputStream jar = new JarOutputStream(out, manifest)) {
            jar.putNextEntry(new JarEntry("content.txt"));
            jar.write(text.getBytes(StandardCharsets.UTF_8));
            jar.closeEntry();
        }
        return file;
    }

    @Test
    void everyRequestSaysWhichKometThisIs() {
        String section = AboutKomet.promptSection(INSTALLED);
        assertTrue(section.startsWith("\n\n## This Komet\n\nYou are running in Komet 26.1204.1821, built 2026-12-04 18:21 UTC."), section);
        assertTrue(section.contains("`about_komet`"), section);
    }

    @Test
    void aKometFromADevelopmentTreeSaysItHasNoVersion() {
        String section = AboutKomet.promptSection(new KometVersion("", ""));
        assertTrue(section.contains("recorded no version"), section);
        assertFalse(section.contains("built "), section);
        assertEquals(section, AboutKomet.promptSection(null));
    }

    @Test
    void aVersionWithNoBuildTimeIsSaidWithoutOne() {
        String section = AboutKomet.promptSection(new KometVersion("3.0.6", ""));
        assertTrue(section.contains("You are running in Komet 3.0.6. Say so"), section);
    }

    @Test
    void aJarSaysItsTitleVersionAndWhatItWasBuiltFrom(@TempDir Path folder) throws IOException {
        Path file = jar(folder.resolve("komet-claude-plugin-7-SNAPSHOT.jar"), "one",
                "Implementation-Title", "Komet Claude Plugin", "Implementation-Version", "7-SNAPSHOT",
                AboutKomet.BUILD_COMMIT, "6c13a74", AboutKomet.BUILD_TIME, "2026-12-03 20:43 UTC");
        AboutKomet.Jar jar = AboutKomet.jar(file);
        assertEquals("Komet Claude Plugin", jar.title());
        assertEquals("7-SNAPSHOT", jar.version());
        assertEquals("komet-claude-plugin-7-SNAPSHOT.jar", jar.file());
        assertEquals("6c13a74", jar.commit());
        assertEquals("2026-12-03 20:43 UTC", jar.builtAt());
        assertTrue(jar.dated().matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2} UTC"), jar.dated());
        assertTrue(jar.fingerprint().matches("[0-9a-f]{12}"), jar.fingerprint());
    }

    @Test
    void aJarThatNamesNoCommitHasNone(@TempDir Path folder) throws IOException {
        AboutKomet.Jar jar = AboutKomet.jar(jar(folder.resolve("plain.jar"), "one", "Implementation-Version", "1-SNAPSHOT"));
        assertEquals("", jar.title());
        assertEquals("1-SNAPSHOT", jar.version());
        assertEquals("", jar.commit());
        assertEquals("", jar.builtAt());
    }

    @Test
    void twoBuildsOfAJarHaveTwoFingerprintsAndOneBuildHasOne(@TempDir Path folder) throws IOException {
        Path first = jar(folder.resolve("a.jar"), "one");
        Path second = jar(folder.resolve("b.jar"), "two");
        assertNotEquals(AboutKomet.fingerprint(first), AboutKomet.fingerprint(second));
        Path copy = Files.copy(first, folder.resolve("copy.jar"));
        assertEquals(AboutKomet.fingerprint(first), AboutKomet.fingerprint(copy), "the same bytes, wherever the file is");
        assertEquals("", AboutKomet.fingerprint(folder.resolve("missing.jar")));
    }

    @Test
    void aKometWithNoPluginLayerHasNoJars() {
        // a test, like a run from a development tree's classes, has no layer of plugins
        assertEquals(List.of(), AboutKomet.jars(null));
        assertEquals(List.of(), AboutKomet.jars(ModuleLayer.boot()));
        assertEquals(0, AboutKomet.folders(ModuleLayer.boot()));
    }

    @Test
    void theReportSaysTheVersionTheRuntimeTheKnowledgeBaseAndEachJar() {
        AboutKomet.Facts facts = new AboutKomet.Facts(INSTALLED, "27.0.1.1+7", "27", "Mac OS X 26.2 on aarch64",
                "solor-gudid-docs-demo", "Gretel", "claude-fable-5-2",
                List.of(new AboutKomet.Jar("Komet Claude Plugin", "7-SNAPSHOT", "komet-claude-plugin-7-SNAPSHOT.jar", "", "",
                                "2026-12-04 18:20 UTC", "3fa9c1d2e4b6"),
                        new AboutKomet.Jar("", "", "jna-5.18.1-r1.jar", "", "", "2026-12-04 18:20 UTC", "0123456789ab")), 0);
        String report = AboutKomet.report(facts);
        assertTrue(report.startsWith("Komet 26.1204.1821, built 2026-12-04 18:21 UTC.\n"), report);
        assertTrue(report.contains("Java 27.0.1.1+7; JavaFX 27; Mac OS X 26.2 on aarch64.\n"), report);
        assertTrue(report.contains("Knowledge base: solor-gudid-docs-demo.\n"), report);
        assertTrue(report.contains("Komet is open as: Gretel.\n"), report);
        assertTrue(report.contains("The model answering in this assistant: claude-fable-5-2.\n"), report);
        assertTrue(report.contains("Jars loaded as plugins, with the libraries they bring (2):\n"), report);
        assertTrue(report.contains("- Komet Claude Plugin 7-SNAPSHOT: komet-claude-plugin-7-SNAPSHOT.jar, file dated 2026-12-04 18:20 UTC, "
                + "fingerprint 3fa9c1d2e4b6\n"), report);
        assertTrue(report.contains("- jna-5.18.1-r1.jar, file dated 2026-12-04 18:20 UTC, fingerprint 0123456789ab\n"), report);
        assertTrue(report.contains("None of these jars names the commit it was built from"), report);
    }

    @Test
    void aJarThatNamesItsCommitIsReportedWithIt() {
        AboutKomet.Facts facts = new AboutKomet.Facts(INSTALLED, "", "", "", "kb", "", "",
                List.of(new AboutKomet.Jar("Komet Claude Plugin", "7-SNAPSHOT", "komet-claude-plugin-7-SNAPSHOT.jar", "6c13a74",
                        "2026-12-03 20:43 UTC", "", "3fa9c1d2e4b6")), 0);
        String report = AboutKomet.report(facts);
        assertTrue(report.contains("komet-claude-plugin-7-SNAPSHOT.jar, commit 6c13a74, built 2026-12-03 20:43 UTC, fingerprint 3fa9c1d2e4b6"), report);
        assertTrue(report.contains("A jar that names a commit was built from that commit."), report);
        assertTrue(report.contains("Komet is open as: not known from here."), report);
        assertFalse(report.contains("The model answering"), report);
    }

    @Test
    void aDevelopmentRunSaysSoInPlaceOfAVersionAndOfJars() {
        AboutKomet.Facts facts = new AboutKomet.Facts(new KometVersion("", ""), "27", "", "", "", "", "", List.of(), 5);
        String report = AboutKomet.report(facts);
        assertTrue(report.startsWith("This Komet recorded no version: it was started from a development tree, not installed.\n"), report);
        assertTrue(report.contains("Knowledge base: in memory only, with no folder."), report);
        assertTrue(report.contains("No jars are loaded as plugins here: 5 modules are loaded from folders of classes"), report);
    }

    @Test
    void theToolTakesNoInputAndReadsWhatIsRunning() {
        KometVersion.publish(INSTALLED);
        try {
            AnthropicTool tool = AboutKomet.tool(() -> null, () -> "claude-fable-5-2");
            assertEquals("about_komet", tool.name());
            assertEquals("object", tool.inputSchema().get("type"));
            assertEquals(List.of(), tool.inputSchema().get("required"));
            String report = tool.execute(Map.of());
            assertTrue(report.startsWith("Komet 26.1204.1821, built 2026-12-04 18:21 UTC.\n"), report);
            assertTrue(report.contains("Java " + System.getProperty("java.runtime.version")), report);
            assertTrue(report.contains("The model answering in this assistant: claude-fable-5-2."), report);
            assertTrue(report.contains("Komet is open as: not known from here."), report);
        } finally {
            KometVersion.publish(null);
        }
    }
}
