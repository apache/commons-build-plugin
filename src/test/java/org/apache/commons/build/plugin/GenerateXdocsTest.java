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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathFactory;

import org.apache.tools.ant.BuildException;
import org.apache.tools.ant.Project;
import org.apache.tools.ant.ProjectHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

/**
 * Tests the document generation targets with a temporary component as the Ant base directory.
 */
class GenerateXdocsTest {

    @TempDir
    Path directory;

    private final Project project = new Project();

    private static void assertSiteLinks(final String readme, final String site) {
        assertTrue(readme.contains("homepage](" + site + ")"));
        assertTrue(readme.contains("[Javadoc](" + site + "/apidocs)"));
        assertTrue(readme.contains("[download page](" + site + "/download_sample.cgi)"));
    }

    private void assertInvalidInput(final String goal, final String property, final String value) throws IOException {
        project.setProperty("commons.jira.id", "SAMPLE");
        project.setProperty("commons.jira.pid", "456");
        final String[] files = { "README.md", "CONTRIBUTING.md", "NOTICE.txt", "src/site/xdoc/download_sample.xml", "src/site/xdoc/issue-tracking.xml",
                "src/site/xdoc/mail-lists.xml" };
        Files.createDirectories(directory.resolve("src/site/xdoc"));
        for (final String file : files) {
            Files.write(directory.resolve(file), "original".getBytes(StandardCharsets.UTF_8));
        }
        project.setProperty(property, value);
        final BuildException error = assertThrows(BuildException.class, () -> project.executeTarget(goal));
        assertTrue(error.getMessage().contains(property), error::getMessage);
        for (final String file : files) {
            assertEquals("original", read(file), file);
        }
        assertFalse(Files.exists(directory.resolve("target")));
    }

    private String generateReadme() throws IOException {
        project.setProperty("commons.jira.id", "SAMPLE");
        project.executeTarget("readme-md");
        final String readme = read("README.md");
        assertFalse(readme.contains("@BEGIN_"));
        assertFalse(readme.contains("@END_"));
        return readme;
    }

    private String read(final String file) throws IOException {
        return new String(Files.readAllBytes(directory.resolve(file)), StandardCharsets.UTF_8);
    }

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
        project.setProperty("project.groupId", "org.apache.commons");
        project.setProperty("project.packaging", "jar");
        project.setProperty("project.description", "Sample project");
        project.setProperty("project.inceptionYear", "2000");
        project.setProperty("commons.componentid", "sample");
        project.setProperty("commons.jira.componentid", "123");
        project.setProperty("commons.main.branch", "master");
        project.setProperty("commons.release.published", "TrUe");
        project.setProperty("commons.release.version", "1.0");
        project.setProperty("commons.release.name", "sample-1.0");
    }

    @ParameterizedTest
    @CsvSource({
        "all, SAMPLE, SAMPLE",
        "all-sandbox, GRAPH, SANDBOX",
        "all-sandbox, ???, SANDBOX",
        "all-sandbox, , SANDBOX"
    })
    void testAllJiraProject(final String goal, final String configured, final String expected) throws IOException {
        // Maven properties must not override the selected key in any of the generated documents.
        project.setUserProperty("jira.key", "OTHER");
        project.setUserProperty("markdown.jira.id", "OTHER");
        project.setUserProperty("markdown.omit", "OTHER");
        project.setUserProperty("xdoc.commons.jira.id", "OTHER");
        if (configured != null) {
            project.setUserProperty("commons.jira.id", configured);
        }
        project.setProperty("commons.jira.pid", "all".equals(goal) ? "456" : "????");
        project.setProperty("commons.release.published", "false");
        project.executeTarget(goal);
        final String url = "https://issues.apache.org/jira/browse/" + expected;
        final String readme = read("README.md");
        assertTrue(readme.contains("(" + url + ")"));
        final String contributing = read("CONTRIBUTING.md");
        assertTrue(contributing.contains("[jira]:" + url));
        assertTrue(contributing.contains(expected + "-123-InputStream"));
        assertTrue(contributing.contains("[" + expected + "-123]"));
        final String page = read("src/site/xdoc/issue-tracking.xml");
        assertTrue(page.contains(url));
        if ("all-sandbox".equals(goal)) {
            assertTrue(readme.contains("mvn commons-build:all-sandbox"));
            assertTrue(contributing.contains("mvn commons-build:all-sandbox"));
            assertTrue(readme.contains("mvn commons-build:readme-md -Dcommons.jira.id=SANDBOX"));
            assertTrue(contributing.contains("mvn commons-build:contributing-md -Dcommons.jira.id=SANDBOX"));
            assertFalse(contributing.contains("<commons.jira.id>"));
            assertTrue(contributing.contains("commons.jira.componentid"));
            assertTrue(page.contains("pid=12310491&amp;component=123&amp;"));
        } else {
            assertTrue(readme.contains("mvn commons-build:readme-md"));
            assertTrue(contributing.contains("mvn commons-build:contributing-md"));
            assertFalse(readme.contains("commons-build:all-sandbox"));
            assertFalse(contributing.contains("commons-build:all-sandbox"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "", " ", "\t", "\u00a0\u2003" })
    void testBlankDownloadProperties(final String blank) throws IOException {
        project.setProperty("commons.dist.subdir", blank);
        for (int i = 1; i <= 4; i++) {
            final String release = i == 1 ? "commons.release" : "commons.release." + i;
            project.setProperty(release + ".version", i + ".0");
            project.setProperty(release + ".name", "sample-" + i + ".0");
            project.setProperty(release + ".subdir", blank);
            project.setProperty(release + ".hash", blank);
        }
        project.setProperty("commons.binary.suffix", "");
        project.setProperty("commons.release.2.binary.suffix", "");
        project.executeTarget("download-page");
        final String page = read("src/site/xdoc/download_sample.xml");
        for (int i = 1; i <= 4; i++) {
            final String suffix = i <= 2 ? "" : "-bin";
            assertTrue(page.contains("/commons/sample/binaries/sample-" + i + ".0" + suffix + ".zip.sha512\""));
            assertTrue(page.contains("/commons/sample/source/sample-" + i + ".0-src.tar.gz.sha512\""));
        }
        assertTrue(page.contains("https://archive.apache.org/dist/commons/sample/"));
    }

    @ParameterizedTest
    @CsvSource({
        "all, commons.componentid",
        "all, commons.jira.id",
        "all, commons.jira.pid",
        "all, project.description",
        "all, project.inceptionYear",
        "all, project.name",
        "all-sandbox, commons.componentid",
        "all-sandbox, project.description",
        "all-sandbox, project.inceptionYear",
        "all-sandbox, project.groupId",
        "all-sandbox, project.packaging",
        "contributing-md, commons.componentid",
        "contributing-md, commons.jira.id",
        "download-page, commons.componentid",
        "download-page, project.artifactId",
        "jira-page, commons.jira.id",
        "jira-page, commons.jira.pid",
        "mail-page, commons.componentid",
        "notice-txt, project.inceptionYear",
        "readme-md, commons.componentid",
        "readme-md, commons.jira.id",
        "readme-md, project.description",
        "sandbox-jira-page, project.name",
        "all, commons.release.version",
        "all-sandbox, commons.release.name",
        "all, commons.release.2.version",
        "all-sandbox, commons.release.3.name",
        "all, commons.release.4.name",
        "all-sandbox, commons.main.branch"
    })
    void testBlankValuesLeaveDocumentsUntouched(final String goal, final String property) throws IOException {
        if (property.startsWith("commons.release.") && property.endsWith(".name")) {
            project.setProperty(property.replace(".name", ".version"), "1.0");
        }
        assertInvalidInput(goal, property, "  ");
    }

    @ParameterizedTest
    @ValueSource(strings = { "all", "all-sandbox", "readme-md" })
    void testConfiguredReadmeArtifactId(final String goal) throws IOException {
        project.setProperty("project.packaging", "pom");
        project.setProperty("project.artifactId", "commons-sample-parent");
        project.setProperty("commons.readme.artifactId", "commons-sample-api");
        project.setProperty("commons.jira.id", "SAMPLE");
        project.setProperty("commons.jira.pid", "456");
        project.executeTarget(goal);
        final String readme = read("README.md");
        assertTrue(readme.contains("<artifactId>commons-sample-api</artifactId>"));
        assertTrue(readme.contains("search.maven.org/artifact/org.apache.commons/commons-sample-api"));
        assertTrue(readme.contains("javadoc.io/doc/org.apache.commons/commons-sample-api/1.0"));
        assertFalse(readme.contains("commons-sample-parent"));
        assertFalse(readme.contains("@BEGIN_"));
        assertFalse(readme.contains("@END_"));
    }

    @Test
    void testExplicitCommonsParentSite() throws IOException {
        final String site = "https://commons.apache.org/proper/commons-parent/custom";
        project.setProperty("project.originalModel.url", site + "/");
        project.setProperty("project.url", site + "/");
        assertSiteLinks(generateReadme(), site);
    }

    @ParameterizedTest
    @CsvSource({ "all, alpha&beta", "all-sandbox, alpha/beta", "mail-page, a<b", "readme-md, Upper", "contributing-md, bad id",
        "download-page, -sample", "download-page, sample-", "mail-page, sample--two", "download-page, ..", "mail-page, a_b" })
    void testInvalidComponentId(final String goal, final String id) throws IOException {
        assertInvalidInput(goal, "commons.componentid", id);
    }

    @ParameterizedTest
    @ValueSource(strings = { "20", "2025-2026", "202A", "2026\n" })
    void testInvalidInceptionYear(final String year) {
        project.setProperty("project.inceptionYear", year);
        final BuildException error = assertThrows(BuildException.class, () -> project.executeTarget("notice-txt"));
        assertTrue(error.getMessage().contains("project.inceptionYear"), error::getMessage);
        assertFalse(Files.exists(directory.resolve("NOTICE.txt")));
    }

    @ParameterizedTest
    @CsvSource({ "all, ???", "all, COMMONS CODEC", "all, Codec", "all, CODEC1", "all, CODE_C", "all, CODE-C", "all, ÉCOLE",
        "jira-page, ../CODEC", "readme-md, CODEC?x", "contributing-md, 'CODEC '" })
    void testInvalidJiraKey(final String goal, final String key) throws IOException {
        assertInvalidInput(goal, "commons.jira.id", key);
    }

    @ParameterizedTest
    @ValueSource(strings = { "all", "jira-page", "readme-md", "contributing-md" })
    void testInvalidJiraKeyWithMarkdownProperty(final String goal) throws IOException {
        project.setUserProperty("markdown.jira.id", "SANDBOX");
        assertInvalidInput(goal, "commons.jira.id", "BAD KEY");
    }

    @Test
    void testInvalidJiraKeyWithTrailingNewline() throws IOException {
        assertInvalidInput("all", "commons.jira.id", "SAMPLE\n");
    }

    @ParameterizedTest
    @ValueSource(strings = { "????", "123A", "-123", "123\n", "123&component=", "123&component=abc", "123&amp;component=abc", "123&component=4&component=5",
        "123&other=456", "123&amp;amp;component=456", "123&component=456\n", "123 &component=456" })
    void testInvalidJiraProjectId(final String pid) throws IOException {
        assertInvalidInput("all", "commons.jira.pid", pid);
    }

    @Test
    void testInvalidJiraProjectIdStandalone() throws IOException {
        assertInvalidInput("jira-page", "commons.jira.pid", "????");
    }

    @ParameterizedTest
    @ValueSource(strings = { "ture", "yes", "0", "", " ", "true\n", "false\n" })
    void testInvalidPublicationFlag(final String value) {
        project.setProperty("commons.release.published", value);
        final BuildException error = assertThrows(BuildException.class, () -> project.executeTarget("readme-md"));
        assertTrue(error.getMessage().contains("commons.release.published"));
        assertFalse(Files.exists(directory.resolve("README.md")));
    }

    @ParameterizedTest
    @ValueSource(strings = { "", " ", "wrong id", "org.example:artifact", "bad<id>", "module/path" })
    void testInvalidReadmeArtifactId(final String id) throws IOException {
        assertInvalidInput("all", "commons.readme.artifactId", id);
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

    @ParameterizedTest
    @ValueSource(strings = { "build-plugin", "sample", "sample2", "sample-v2-core" })
    void testMailingListComponentId(final String id) throws Exception {
        project.setProperty("commons.componentid", id);
        project.executeTarget("mail-page");
        final Path page = directory.resolve("src/site/xdoc/mail-lists.xml");
        final Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(page.toFile());
        assertTrue(document.getDocumentElement().getTextContent().contains("[" + id + "]"));
        assertTrue(read("src/site/xdoc/mail-lists.xml").contains("mailto:user@commons.apache.org?subject=[" + id + "]"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "all", "jira-page" })
    void testMissingJiraProjectIdBeforeFirstRelease(final String goal) {
        project.setProperty("commons.jira.id", "SAMPLE");
        project.setProperty("commons.release.published", "false");
        final BuildException error = assertThrows(BuildException.class, () -> project.executeTarget(goal));
        assertTrue(error.getMessage().contains("commons.jira.pid"), error::getMessage);
        assertFalse(Files.exists(directory.resolve("src")));
        assertFalse(Files.exists(directory.resolve("CONTRIBUTING.md")));
    }

    @ParameterizedTest
    @ValueSource(strings = { "jar", "pom" })
    void testLibraryReadme(final String packaging) throws IOException {
        project.setProperty("project.packaging", packaging);
        project.setProperty("project.artifactId", "commons-sample-project");
        final String readme = generateReadme();
        assertTrue(readme.contains("javadoc.io/doc/org.apache.commons/commons-sample/1.0"));
        assertTrue(readme.contains("/commons-sample/apidocs"));
        assertTrue(readme.contains("<dependency>"));
        assertTrue(readme.contains("<artifactId>commons-sample</artifactId>"));
        assertFalse(readme.contains("<plugin>"));
    }

    @Test
    void testLibraryReadmePreservesInfix() throws IOException {
        project.setProperty("project.artifactId", "commons-project-tools");
        assertTrue(generateReadme().contains("<artifactId>commons-project-tools</artifactId>"));
    }

    @Test
    void testLibraryReadmeUsesExplicitArtifactInsteadOfSuffix() throws IOException {
        project.setProperty("project.packaging", "pom");
        project.setProperty("project.artifactId", "commons-sample-project");
        project.setProperty("commons.readme.artifactId", "commons-sample-core");
        assertTrue(generateReadme().contains("<artifactId>commons-sample-core</artifactId>"));
    }

    @Test
    void testMixedDownloadChecksums() throws Exception {
        project.setProperty("commons.dist.subdir", "custom");
        project.setProperty("commons.release.hash", "sha512");
        project.setProperty("commons.release.2.version", "0.9");
        project.setProperty("commons.release.2.name", "sample-0.9");
        project.setProperty("commons.release.2.subdir", "previous");
        project.setProperty("commons.release.2.hash", "sha256");
        project.executeTarget("download-page");
        final Path page = directory.resolve("src/site/xdoc/download_sample.xml");
        final Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(page.toFile());
        final XPath xpath = XPathFactory.newInstance().newXPath();
        final String instructions = xpath.evaluate("//p[contains(., 'verify the integrity') and contains(., 'checksum')]", document);
        assertTrue(instructions.contains("checksum linked"), instructions);
        assertFalse(instructions.contains("sha512"));
        assertFalse(instructions.contains("SHA512"));
        assertEquals("4", xpath.evaluate("count(//a[contains(@href, '/custom/') and contains(@href, 'sample-1.0') and text()='sha512'])", document));
        assertEquals("4", xpath.evaluate("count(//a[contains(@href, '/custom/previous/sample-0.9') and text()='sha256'])", document));
    }

    @ParameterizedTest
    @ValueSource(strings = { "commons-sample-parent", "commons-sample", "commons-project-tools" })
    void testPomReadmeWithoutLibrary(final String artifactId) throws IOException {
        project.setProperty("project.packaging", "pom");
        project.setProperty("project.artifactId", artifactId);
        final String readme = generateReadme();
        assertTrue(readme.contains("download_sample.cgi"));
        assertTrue(readme.contains("homepage]("));
        assertFalse(readme.contains("Maven Central"));
        assertFalse(readme.contains("search.maven.org"));
        assertFalse(readme.contains("/apidocs"));
        assertFalse(readme.contains("javadoc.io"));
        assertFalse(readme.contains("<dependency>"));
        assertFalse(readme.contains("<plugin>"));
        assertFalse(readme.contains("Alternatively,"));
    }

    @Test
    void testPublishedDownloadCreatesDirectory() throws IOException {
        project.setProperty("commons.binary.suffix", "");
        project.setProperty("commons.release.desc", "");
        project.executeTarget("download-page");
        final String page = new String(Files.readAllBytes(directory.resolve("src/site/xdoc/download_sample.xml")), StandardCharsets.UTF_8);
        assertTrue(page.contains("sample-1.0.zip"));
    }

    @Test
    void testPublishedPluginReadme() throws Exception {
        project.setProperty("project.packaging", "maven-plugin");
        project.setProperty("project.artifactId", "commons-project-plugin");
        project.setProperty("commons.readme.artifactId", "unused");
        final String readme = generateReadme();
        assertTrue(readme.contains("search.maven.org/artifact/org.apache.commons/commons-project-plugin"));
        assertTrue(readme.contains("download_sample.cgi"));
        assertFalse(readme.contains("javadoc.io"));
        assertFalse(readme.contains("/apidocs"));
        assertFalse(readme.contains("<dependency>"));
        final String xml = readme.split("```xml", 2)[1].split("```", 2)[0];
        final ByteArrayInputStream input = new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));
        final Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(input);
        final XPath xpath = XPathFactory.newInstance().newXPath();
        assertEquals("org.apache.commons", xpath.evaluate("/build/plugins/plugin/groupId", document));
        assertEquals("commons-project-plugin", xpath.evaluate("/build/plugins/plugin/artifactId", document));
        assertEquals("1.0", xpath.evaluate("/build/plugins/plugin/version", document));
    }

    @ParameterizedTest
    @CsvSource({
        "readme-md, SAMPLE, https://example.org/custom, https://example.org/custom",
        "all, SAMPLE, https://example.org/custom/, https://example.org/custom",
        "all-sandbox, GRAPH, http://commons.apache.org/sandbox/graph///, http://commons.apache.org/sandbox/graph",
        "all, SAMPLE, https://commons.apache.org/proper/commons-parent/commons-sample/, https://commons.apache.org/proper/commons-sample",
        "all-sandbox, GRAPH, https://commons.apache.org/proper/commons-parent/commons-sample/, https://commons.apache.org/sandbox/sample",
        "readme-md, SAMPLE, https://commons.apache.org/proper/commons-parent/commons-sample/, https://commons.apache.org/proper/commons-sample",
        "readme-md, SAMPLE, https://commons.apache.org/proper/commons-parent-tools/, https://commons.apache.org/proper/commons-parent-tools",
        "readme-md, SANDBOX, http://commons.apache.org/sandbox/graph/, http://commons.apache.org/sandbox/graph",
        "readme-md, SAMPLE, , https://commons.apache.org/proper/commons-sample",
        "readme-md, SAMPLE, '', https://commons.apache.org/proper/commons-sample",
        "all-sandbox, GRAPH, , https://commons.apache.org/sandbox/sample",
        "readme-md, SANDBOX, '  ', https://commons.apache.org/sandbox/sample"
    })
    void testReadmeSiteLinks(final String goal, final String jira, final String url, final String site) throws IOException {
        project.setProperty("commons.jira.id", jira);
        project.setProperty("commons.jira.pid", "456");
        if (url != null) {
            project.setProperty("project.url", url);
        }
        project.executeTarget(goal);
        final String readme = read("README.md");
        assertSiteLinks(readme, site);
        assertTrue(readme.contains("https://github.com/apache/commons-sample/"));
    }

    @ParameterizedTest
    @CsvSource({ "readme-md, README.md", "contributing-md, CONTRIBUTING.md" })
    void testSandboxStandaloneInstructions(final String goal, final String file) throws IOException {
        project.setUserProperty("commons.jira.id", "SANDBOX");
        project.executeTarget(goal);
        final String markdown = read(file);
        assertTrue(markdown.contains("mvn commons-build:" + goal + " -Dcommons.jira.id=SANDBOX"));
        assertTrue(markdown.contains("https://issues.apache.org/jira/browse/SANDBOX"));
        assertFalse(markdown.contains("@BEGIN_"));
        assertFalse(markdown.contains("@END_"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "all", "all-sandbox" })
    void testTemplateTokensInProjectValues(final String goal) throws IOException {
        final String name = "Tools for @COPYRIGHTYEARS@ and @ID@";
        final String description = "Copies @VERSION@ and @NAME@ into resources.";
        project.setProperty("project.name", name);
        project.setProperty("project.description", description);
        project.setProperty("commons.main.branch", "fix/@ID@");
        project.setProperty("commons.jira.id", "SAMPLE");
        project.setProperty("commons.jira.pid", "456");
        project.executeTarget(goal);
        for (final String file : new String[] { "README.md", "CONTRIBUTING.md", "NOTICE.txt" }) {
            assertTrue(read(file).contains(name), file);
        }
        assertTrue(read("README.md").contains(description));
        assertTrue(read("CONTRIBUTING.md").contains("`fix/@ID@`"));
        assertTrue(read("NOTICE.txt").contains("Copyright 2000-"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "all", "all-sandbox" })
    void testUnicodeDocuments(final String goal) throws Exception {
        final String name = "Café Ω 日本語";
        final String description = "Résumé Ελληνικά";
        project.setProperty("project.name", name);
        project.setProperty("project.description", description);
        project.setProperty("project.url", "https://example.org/café/");
        project.setProperty("commons.release.desc", description + " & more");
        project.setProperty("commons.jira.id", "SAMPLE");
        project.setProperty("commons.jira.pid", "456");
        project.setProperty("commons.main.branch", "développement");
        project.executeTarget(goal);
        for (final String file : new String[] { "README.md", "CONTRIBUTING.md", "NOTICE.txt" }) {
            assertTrue(read(file).contains(name), file);
        }
        assertTrue(read("README.md").contains(description));
        assertTrue(read("README.md").contains("https://example.org/café/apidocs"));
        assertTrue(read("CONTRIBUTING.md").contains("`développement`"));
        for (final String file : new String[] { "download_sample.xml", "issue-tracking.xml", "mail-lists.xml" }) {
            final Path page = directory.resolve("src/site/xdoc").resolve(file);
            final Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(page.toFile());
            assertTrue(document.getElementsByTagName("title").item(0).getTextContent().contains(name), file);
        }
        assertTrue(read("src/site/xdoc/download_sample.xml").contains(description + " &amp; more"));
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

    @ParameterizedTest
    @ValueSource(strings = { "jar", "pom", "maven-plugin" })
    void testUnpublishedReadme(final String packaging) throws IOException {
        project.setProperty("project.packaging", packaging);
        project.setProperty("commons.readme.artifactId", "ignored value");
        project.setProperty("project.url", "https://example.org/plugin/");
        project.setProperty("commons.release.published", "false");
        final String readme = generateReadme();
        assertTrue(readme.contains("homepage](https://example.org/plugin)"));
        assertTrue(readme.contains("has not yet published"));
        assertFalse(readme.contains("Maven Central"));
        assertFalse(readme.contains("download_sample.cgi"));
        assertFalse(readme.contains("javadoc.io"));
        assertEquals("jar".equals(packaging), readme.contains("/apidocs"));
        assertFalse(readme.contains("<dependency>"));
        assertFalse(readme.contains("<plugin>"));
    }
}
