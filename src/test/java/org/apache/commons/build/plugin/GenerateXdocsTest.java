/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements. See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"). You may not use this file except in compliance with
 * the License. You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.commons.build.plugin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.xml.parsers.DocumentBuilderFactory;

import org.apache.tools.ant.BuildException;
import org.apache.tools.ant.Project;
import org.apache.tools.ant.ProjectHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledForJreRange;
import org.junit.jupiter.api.condition.JRE;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.w3c.dom.NodeList;

/**
 * Tests the document generation targets with a temporary component as the Ant base directory.
 */
class GenerateXdocsTest {

    @TempDir
    Path directory;

    private final Project project = new Project();

    @BeforeEach
    void setUp() throws IOException {
        final Path script = directory.resolve("build.xml");
        try (InputStream input = getClass().getResourceAsStream("/generate-xdocs.build.xml")) {
            Files.copy(input, script);
        }
        project.init();
        project.setUserProperty("basedir", directory.toString());
        ProjectHelper.configureProject(project, script.toFile());
        project.setProperty("project.name", "Sample & Co");
        project.setProperty("project.artifactId", "commons-sample");
        project.setProperty("commons.componentid", "sample");
        project.setProperty("commons.jira.componentid", "123");
        project.setProperty("commons.main.branch", "master");
        project.setProperty("commons.release.published", "TrUe");
        project.setProperty("commons.release.version", "1.0");
        project.setProperty("commons.release.name", "sample-1.0");
    }

    @ParameterizedTest
    @CsvSource({
        "all, commons.release.version",
        "all-sandbox, commons.release.name",
        "all, commons.release.2.version",
        "all-sandbox, commons.release.3.name",
        "all, commons.release.4.name",
        "all-sandbox, commons.main.branch"
    })
    void testBlankValuesLeaveDocumentsUntouched(final String goal, final String property) throws IOException {
        final Path contributing = directory.resolve("CONTRIBUTING.md");
        Files.write(contributing, "original".getBytes(StandardCharsets.UTF_8));
        if (property.endsWith(".name")) {
            project.setProperty(property.replace(".name", ".version"), "1.0");
        }
        project.setProperty(property, "  ");
        final BuildException error = assertThrows(BuildException.class, () -> project.executeTarget(goal));
        assertTrue(error.getMessage().contains(property), error::getMessage);
        assertEquals("original", new String(Files.readAllBytes(contributing), StandardCharsets.UTF_8));
        assertFalse(Files.exists(directory.resolve("src")));
    }

    @ParameterizedTest
    @ValueSource(strings = { "ture", "yes", "0", "", " ", "true\n", "false\n" })
    void testInvalidPublicationFlag(final String value) {
        project.setProperty("commons.release.published", value);
        final BuildException error = assertThrows(BuildException.class, () -> project.executeTarget("readme-md"));
        assertTrue(error.getMessage().contains("commons.release.published"));
        assertFalse(Files.exists(directory.resolve("README.md")));
    }

    @Test
    void testInvalidSandboxComponentIdLeavesDocumentsUntouched() {
        project.setProperty("commons.jira.componentid", "123\n");
        final BuildException error = assertThrows(BuildException.class, () -> project.executeTarget("all-sandbox"));
        assertTrue(error.getMessage().contains("commons.jira.componentid"), error::getMessage);
        assertFalse(Files.exists(directory.resolve("src")));
        assertFalse(Files.exists(directory.resolve("CONTRIBUTING.md")));
    }

    @ParameterizedTest
    @ValueSource(strings = { "123&component=456", "123&amp;component=456" })
    void testJiraQuerySeparators(final String pid) throws Exception {
        project.setProperty("commons.jira.id", "SAMPLE");
        project.setProperty("commons.jira.pid", pid);
        project.executeTarget("jira-page");
        final Path page = directory.resolve("src/site/xdoc/issue-tracking.xml");
        final NodeList links = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(page.toFile()).getElementsByTagName("a");
        int count = 0;
        for (int i = 0; i < links.getLength(); i++) {
            final String href = links.item(i).getAttributes().getNamedItem("href").getNodeValue();
            if (href.contains("pid=")) {
                assertTrue(href.contains("pid=123&component=456&"), href);
                count++;
            }
        }
        assertTrue(count > 0);
    }

    @Test
    void testLegacyDirectory() throws IOException {
        final Path legacy = Files.createDirectory(directory.resolve("xdocs"));
        project.executeTarget("mail-page");
        assertTrue(Files.isRegularFile(legacy.resolve("mail-lists.xml")));
        assertFalse(Files.exists(directory.resolve("src")));
    }

    @Test
    @EnabledForJreRange(min = JRE.JAVA_25)
    void testPublishedDownloadCreatesDirectory() throws IOException {
        project.setProperty("commons.binary.suffix", "");
        project.setProperty("commons.release.desc", "");
        project.executeTarget("download-page");
        final String page = new String(Files.readAllBytes(directory.resolve("src/site/xdoc/download_sample.xml")), StandardCharsets.UTF_8);
        assertTrue(page.contains("sample-1.0.zip"));
    }

    @Test
    void testUnicodeWhitespaceIsBlank() {
        project.setProperty("commons.main.branch", "\u00a0\u2003");
        final BuildException error = assertThrows(BuildException.class, () -> project.executeTarget("contributing-md"));
        assertTrue(error.getMessage().contains("commons.main.branch"), error::getMessage);
        assertFalse(Files.exists(directory.resolve("CONTRIBUTING.md")));
    }

    @Test
    void testUnpublishedDownloadIgnoresReleaseSettings() throws IOException {
        project.setProperty("commons.release.published", "FaLsE");
        project.setProperty("commons.release.name", "");
        project.setProperty("commons.release.version", "");
        project.executeTarget("download-page");
        final String page = new String(Files.readAllBytes(directory.resolve("src/site/xdoc/download_sample.xml")), StandardCharsets.UTF_8);
        assertTrue(page.contains("has not yet published"));
    }
}
