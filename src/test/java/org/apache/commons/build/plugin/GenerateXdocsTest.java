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
import static org.junit.jupiter.api.Assumptions.abort;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Year;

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

    private static final String[] DOCUMENTS = { "README.md", "CONTRIBUTING.md", "NOTICE.txt", "src/site/xdoc/download_sample.xml",
            "src/site/xdoc/issue-tracking.xml", "src/site/xdoc/mail-lists.xml" };

    private static final String OLD_NOTICE = "Old Project\r\nCopyright 2001-2025 The Apache Software Foundation.\r\n\r\n"
            + "This product includes software developed at\r\nThe Apache Software Foundation (http://www.apache.org/).\r\n";

    private static final String ATTRIBUTION = "\r\nCafé © Ω\r\nKeep @NAME@, @COPYRIGHTYEARS@ and ${project.name} unchanged.";

    @TempDir
    Path directory;

    private Project project;

    private static void assertSiteLinks(final String readme, final String site) {
        assertTrue(readme.contains("homepage](" + site + ")"));
        assertTrue(readme.contains("[Javadoc](" + site + "/apidocs)"));
        assertTrue(readme.contains("[download page](" + site + "/download_sample.cgi)"));
    }

    private void assertInvalidInput(final String goal, final String property, final String value) throws IOException {
        project.setProperty("commons.jira.id", "SAMPLE");
        project.setProperty("commons.jira.pid", "456");
        project.setProperty(property, value);
        assertNoDocumentsChanged(goal, property);
    }

    private void assertNoDocumentsChanged(final String goal, final String expectedMessage) throws IOException {
        Files.createDirectories(directory.resolve("src/site/xdoc"));
        for (final String file : DOCUMENTS) {
            Files.write(directory.resolve(file), "original".getBytes(StandardCharsets.UTF_8));
        }
        final BuildException error = assertThrows(BuildException.class, () -> project.executeTarget(goal));
        assertTrue(error.getMessage().contains(expectedMessage), error::getMessage);
        for (final String file : DOCUMENTS) {
            assertEquals("original", read(file), file);
        }
        assertFalse(Files.exists(directory.resolve("target")));
    }

    private Project createProject() {
        final Project ant = new Project();
        ant.init();
        ant.setUserProperty("basedir", directory.toString());
        ProjectHelper.configureProject(ant, directory.resolve("build.xml").toFile());
        ant.setProperty("project.name", "Sample & Co");
        ant.setProperty("project.artifactId", "commons-sample");
        ant.setProperty("project.groupId", "org.apache.commons");
        ant.setProperty("project.packaging", "jar");
        ant.setProperty("project.description", "Sample project");
        ant.setProperty("project.inceptionYear", "2000");
        ant.setProperty("commons.componentid", "sample");
        ant.setProperty("commons.jira.componentid", "123");
        ant.setProperty("commons.main.branch", "master");
        ant.setProperty("commons.release.published", "TrUe");
        ant.setProperty("commons.release.version", "1.0");
        ant.setProperty("commons.release.name", "sample-1.0");
        return ant;
    }

    private String generateReadme() throws IOException {
        project.setProperty("commons.jira.id", "SAMPLE");
        project.executeTarget("readme-md");
        final String readme = read("README.md");
        assertFalse(readme.contains("@BEGIN_"));
        assertFalse(readme.contains("@END_"));
        return readme;
    }

    /**
     * Parses the sole Maven example in a generated README.
     *
     * @param readme the generated Markdown.
     * @return the XML document.
     * @throws Exception if the example is invalid.
     */
    private static Document parseMavenExample(final String readme) throws Exception {
        final String[] blocks = readme.split("```xml");
        assertEquals(2, blocks.length);
        final String xml = blocks[1].split("```", 2)[0];
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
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
        project = createProject();
    }

    @ParameterizedTest
    @CsvSource({
        "all, SAMPLE, SAMPLE",
        "all-sandbox, GRAPH, SANDBOX",
        "all-sandbox, ???, SANDBOX",
        "all-sandbox, , SANDBOX"
    })
    void testAllJiraProject(final String goal, final String configured, final String expected) throws IOException {
        Files.createDirectories(directory.resolve("src/site/xdoc"));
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
            assertTrue(page.contains("pid=456&amp;"));
            assertTrue(readme.contains("mvn commons-build:readme-md"));
            assertTrue(contributing.contains("mvn commons-build:contributing-md"));
            assertFalse(readme.contains("commons-build:all-sandbox"));
            assertFalse(contributing.contains("commons-build:all-sandbox"));
        }
    }

    /**
     * Checks that combined goals generate all documents and update only existing XDOC directories.
     *
     * @param goal the combined goal.
     * @param legacy whether the project uses xdocs.
     * @param modern whether the project uses src/site/xdoc.
     * @throws IOException if preparing the project or reading its documents fails.
     */
    @ParameterizedTest
    @CsvSource({
        "all, false, false", "all, false, true", "all, true, false", "all, true, true",
        "all-sandbox, false, false", "all-sandbox, false, true", "all-sandbox, true, false", "all-sandbox, true, true"
    })
    void testAllXdocDirectories(final String goal, final boolean legacy, final boolean modern) throws IOException {
        final Path site = Files.createDirectories(directory.resolve("src/site"));
        if (legacy) {
            Files.createDirectory(directory.resolve("xdocs"));
        }
        if (modern) {
            Files.createDirectory(site.resolve("xdoc"));
        }
        project.setProperty("commons.jira.id", "SAMPLE");
        project.executeTarget(goal);
        assertEquals(legacy, Files.exists(directory.resolve("xdocs")));
        assertEquals(modern, Files.exists(site.resolve("xdoc")));
        for (final String file : DOCUMENTS) {
            if (!file.endsWith(".xml")) {
                assertTrue(Files.isRegularFile(directory.resolve(file)), file);
                continue;
            }
            final String name = directory.resolve(file).getFileName().toString();
            final String generated = read("target/commons-generated-xdocs/" + name);
            assertFalse(generated.isEmpty(), name);
            if (legacy) {
                assertEquals(generated, read("xdocs/" + name), name);
            }
            if (modern) {
                assertEquals(generated, read(file), name);
            }
        }
    }

    /**
     * Checks that a Markdown page takes precedence only for its own HTML output in a mixed site.
     *
     * @param goal the combined goal.
     * @param page the page supplied by the project.
     * @param source the Markdown file name.
     * @throws IOException if preparing the project or reading its documents fails.
     */
    @ParameterizedTest
    @CsvSource({
        "all, download_sample, download_sample.md", "all, issue-tracking, issue-tracking.markdown", "all, mail-lists, mail-lists.md.vm",
        "all-sandbox, download_sample, download_sample.markdown.vm", "all-sandbox, issue-tracking, issue-tracking.md", "all-sandbox, mail-lists, Mail-Lists.MD"
    })
    void testAllWithMarkdownPage(final String goal, final String page, final String source) throws IOException {
        final Path markdown = Files.createDirectories(directory.resolve("src/site/markdown"));
        final Path xdoc = Files.createDirectories(directory.resolve("src/site/xdoc"));
        Files.createDirectory(directory.resolve("xdocs"));
        Files.write(markdown.resolve(source), "# Custom page".getBytes(StandardCharsets.UTF_8));
        project.setProperty("commons.jira.id", "SAMPLE");
        project.executeTarget(goal);
        assertEquals("# Custom page", read("src/site/markdown/" + source));
        for (final String name : new String[] { "download_sample", "issue-tracking", "mail-lists" }) {
            final String file = name + ".xml";
            final String generated = read("target/commons-generated-xdocs/" + file);
            assertEquals(generated, read("xdocs/" + file));
            if (name.equals(page)) {
                assertFalse(Files.exists(xdoc.resolve(file)), file);
            } else {
                assertEquals(generated, read("src/site/xdoc/" + file), file);
            }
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

    /**
     * Checks that each README goal uses the selected artifact for both the badge and the Maven example.
     *
     * @param goal the document generation goal.
     * @param type the selected type.
     * @param path the example's Maven coordinates.
     * @throws Exception if generation or XML parsing fails.
     */
    @ParameterizedTest
    @CsvSource({
        "readme-md, parent, /parent",
        "all, parent, /parent",
        "all-sandbox, parent, /parent",
        "readme-md, bom, /dependencyManagement/dependencies/dependency",
        "all, bom, /dependencyManagement/dependencies/dependency",
        "all-sandbox, bom, /dependencyManagement/dependencies/dependency",
        "readme-md, library, /dependency",
        "readme-md, plugin, /build/plugins/plugin"
    })
    void testConfiguredReadmeArtifactType(final String goal, final String type, final String path) throws Exception {
        project.setProperty("commons.jira.id", "SAMPLE");
        project.setProperty("project.packaging", "pom");
        project.setProperty("project.artifactId", "commons-sample-project");
        project.setProperty("commons.readme.artifactType", type);
        project.setProperty("commons.readme.artifactId", "commons-sample-core");
        project.executeTarget(goal);
        final String readme = read("README.md");
        final boolean library = "library".equals(type);
        final String artifact = library ? "commons-sample-core" : "commons-sample-project";
        assertTrue(readme.contains("search.maven.org/artifact/org.apache.commons/" + artifact + ")"));
        assertTrue(readme.contains("maven-central/v/org.apache.commons/" + artifact + "?"));
        assertEquals(library, readme.contains("javadoc.io"));
        assertEquals(library, readme.contains("/apidocs"));
        assertFalse(readme.contains("@BEGIN_"));
        assertFalse(readme.contains("@END_"));
        final Document example = parseMavenExample(readme);
        final XPath xpath = XPathFactory.newInstance().newXPath();
        assertEquals("org.apache.commons", xpath.evaluate(path + "/groupId", example));
        assertEquals(artifact, xpath.evaluate(path + "/artifactId", example));
        assertEquals("1.0", xpath.evaluate(path + "/version", example));
        final boolean bom = "bom".equals(type);
        assertEquals(bom ? "pom" : "", xpath.evaluate(path + "/type", example));
        assertEquals(bom ? "import" : "", xpath.evaluate(path + "/scope", example));
    }

    /**
     * Checks that an explicit aggregator suppresses both forms of library detection.
     *
     * @throws IOException if reading the README fails.
     */
    @Test
    void testExplicitAggregatorReadme() throws IOException {
        project.setProperty("project.packaging", "pom");
        project.setProperty("project.artifactId", "commons-sample-project");
        project.setProperty("commons.readme.artifactType", "aggregator");
        project.setProperty("commons.readme.artifactId", "commons-sample-core");
        final String readme = generateReadme();
        assertTrue(readme.contains("download_sample.cgi"));
        assertFalse(readme.contains("Maven Central"));
        assertFalse(readme.contains("```xml"));
        assertFalse(readme.contains("/apidocs"));
        assertFalse(readme.contains("javadoc.io"));
    }

    @Test
    void testExplicitCommonsParentSite() throws IOException {
        final String site = "https://commons.apache.org/proper/commons-parent/custom";
        project.addReference("project.originalModel.url", site + "/");
        project.setProperty("project.url", site + "/");
        assertSiteLinks(generateReadme(), site);
    }

    @ParameterizedTest
    @ValueSource(strings = { "notice-txt", "all", "all-sandbox" })
    void testFutureInceptionYear(final String goal) throws IOException {
        assertInvalidInput(goal, "project.inceptionYear", Year.now().plusYears(1).toString());
    }

    @ParameterizedTest
    @CsvSource({ "all, true, jar", "all, true, maven-plugin", "all, false, pom", "all-sandbox, true, pom", "all-sandbox, false, jar" })
    void testInternalPropertiesCannotChangeDocuments(final String goal, final String published, final String packaging) throws Exception {
        Files.createDirectories(directory.resolve("src/site/xdoc"));
        final Project baseline = createProject();
        for (final Project ant : new Project[] { baseline, project }) {
            ant.setProperty("commons.jira.id", "SAMPLE");
            ant.setProperty("commons.jira.pid", "456");
            ant.setProperty("commons.release.published", published);
            ant.setProperty("commons.release.2.version", "0.9");
            ant.setProperty("commons.release.2.name", "sample-0.9");
            ant.setProperty("project.packaging", packaging);
            ant.setProperty("project.url", "https://commons.apache.org/proper/commons-parent/commons-sample/");
        }
        baseline.executeTarget(goal);
        final String[] expected = new String[DOCUMENTS.length];
        for (int i = 0; i < DOCUMENTS.length; i++) {
            expected[i] = read(DOCUMENTS[i]);
            Files.delete(directory.resolve(DOCUMENTS[i]));
        }
        project.setUserProperty("release.published", "false");
        project.setUserProperty("readme.plugin", "false");
        project.setUserProperty("project.originalModel.url", "https://example.org");
        project.setUserProperty("level", "2");
        project.setUserProperty("commonsMojoXdocDir", "other-templates");
        project.setUserProperty("commonsMojoTempDir", "other-directory");
        for (final String name : new String[] { "readme.type", "readme.configuredType", "readme.artifactType", "readme.central", "readme.checkLibrary",
                "readme.library", "readme.libraryId", "readme.artifactId", "readme.site", "readme.useProjectUrl", "readme.omit", "readme.omit.packaging",
                "readme-md", "contributing-md", "xdoc.markdown", "m1.xdocs.lib.present", "m2.xdocs.lib.present",
                "xdoc.project.name", "xdoc.value", "xdoc.escaped", "xdoc.commons.componentid", "xdoc.commons.jira.pid",
                "xdoc.commons.jira.componentid", "xdoc.commons.release.version", "xdoc.commons.release.2.name", "xdoc.commons.release.2.desc",
                "xdoc.commons.dist.subdir", "download-page-head-xml", "download-page-body", "download-page-foot-xml", "mailinglists-xml", "issuetracking-xml",
                "jira.omit", "sandbox-issuetracking-xml", "notice.template", "notice.text", "commons.currentYear", "commons.copyrightYears", "file.name" }) {
            project.setUserProperty(name, "A & B");
        }
        project.executeTarget(goal);
        assertFalse(Files.exists(directory.resolve("other-directory")));
        for (int i = 0; i < DOCUMENTS.length; i++) {
            final String file = DOCUMENTS[i];
            assertEquals(expected[i], read(file), file);
            if (file.endsWith(".xml")) {
                DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(directory.resolve(file).toFile());
            }
        }
    }

    @ParameterizedTest
    @CsvSource({ "all, alpha&beta", "all-sandbox, alpha/beta", "mail-page, a<b", "readme-md, Upper", "contributing-md, bad id",
        "download-page, -sample", "download-page, sample-", "mail-page, sample--two", "download-page, ..", "mail-page, a_b" })
    void testInvalidComponentId(final String goal, final String id) throws IOException {
        assertInvalidInput(goal, "commons.componentid", id);
    }

    @ParameterizedTest
    @ValueSource(strings = { "0000", "20", "2025-2026", "202A", "2026\n" })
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
    @ValueSource(strings = { "", "IGNORE", "????", "123A", "-123", "123\n", "123&component=", "123&component=abc", "123&amp;component=abc",
        "123&component=4&component=5", "123&other=456", "123&amp;amp;component=456", "123&component=456\n", "123 &component=456" })
    void testInvalidJiraProjectId(final String pid) throws IOException {
        assertInvalidInput("all", "commons.jira.pid", pid);
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "IGNORE", "????", "123&component=" })
    void testInvalidJiraProjectIdStandalone(final String pid) throws IOException {
        assertInvalidInput("jira-page", "commons.jira.pid", pid);
    }

    @Test
    void testInvalidNoticeOverwrite() throws IOException {
        assertInvalidInput("all", "commons.notice.overwrite", "yes");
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

    /**
     * Checks that an invalid type stops generation before any existing documents change.
     *
     * @param goal the document generation goal.
     * @param type the invalid type.
     * @throws IOException if checking the original documents fails.
     */
    @ParameterizedTest
    @CsvSource({ "readme-md, ''", "all, ' '", "all, parent-pom", "all, 'parent '", "all-sandbox, unknown", "readme-md, parent|bom" })
    void testInvalidReadmeArtifactType(final String goal, final String type) throws IOException {
        assertInvalidInput(goal, "commons.readme.artifactType", type);
    }

    @Test
    void testInvalidSandboxComponentIdLeavesDocumentsUntouched() {
        project.setProperty("commons.jira.componentid", "123\n");
        final BuildException error = assertThrows(BuildException.class, () -> project.executeTarget("all-sandbox"));
        assertTrue(error.getMessage().contains("commons.jira.componentid"), error::getMessage);
        assertFalse(Files.exists(directory.resolve("src")));
        assertFalse(Files.exists(directory.resolve("CONTRIBUTING.md")));
    }

    /** Checks all search and issue creation links, including both supported component separators. */
    @ParameterizedTest
    @ValueSource(strings = { "123", "123&component=456", "123&amp;component=456" })
    void testJiraProjectId(final String pid) throws Exception {
        project.setProperty("commons.jira.id", "SAMPLE");
        project.setProperty("commons.jira.pid", pid);
        project.executeTarget("jira-page");
        final Path page = directory.resolve("src/site/xdoc/issue-tracking.xml");
        final NodeList links = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(page.toFile()).getElementsByTagName("a");
        final String query = "pid=" + pid.replace("&amp;", "&") + "&";
        int searches = 0;
        int submissions = 0;
        for (int i = 0; i < links.getLength(); i++) {
            final String href = links.item(i).getAttributes().getNamedItem("href").getNodeValue();
            if (href.contains("IssueNavigator.jspa")) {
                assertTrue(href.contains(query), href);
                searches++;
            } else if (href.contains("CreateIssueDetails!init.jspa")) {
                assertTrue(href.contains(query), href);
                submissions++;
            }
        }
        assertEquals(4, searches);
        assertEquals(2, submissions);
        final String xml = read("src/site/xdoc/issue-tracking.xml");
        assertFalse(xml.contains("create an issue from the project page"));
        assertFalse(xml.contains("@BEGIN_"));
        assertFalse(xml.contains("@END_"));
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

    /** Checks that the project key is still required when the numeric project ID is absent. */
    @ParameterizedTest
    @ValueSource(strings = { "all", "jira-page" })
    void testMissingJiraKeyAndProjectId(final String goal) throws IOException {
        assertNoDocumentsChanged(goal, "commons.jira.id");
    }

    /** Checks the simplified page and the links to it before and after the first release. */
    @ParameterizedTest
    @CsvSource({ "all, true", "all, false", "jira-page, true", "jira-page, false" })
    void testMissingJiraProjectId(final String goal, final String published) throws Exception {
        Files.createDirectories(directory.resolve("src/site/xdoc"));
        project.setProperty("commons.jira.id", "SAMPLE");
        project.setProperty("commons.release.published", published);
        project.setUserProperty("jira.omit", "SIMPLE");
        project.executeTarget(goal);
        final String file = "src/site/xdoc/issue-tracking.xml";
        final Document page = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(directory.resolve(file).toFile());
        final String url = "https://issues.apache.org/jira/browse/SAMPLE";
        final String xml = read(file);
        assertTrue(page.getDocumentElement().getTextContent().contains("Sample & Co"));
        assertTrue(xml.contains("href=\"" + url + "\""));
        assertTrue(xml.contains("href=\"mail-lists.html\""));
        assertTrue(xml.contains("href=\"https://www.apache.org/dev/contributors.html\""));
        assertTrue(xml.contains("create an issue from the project page"));
        for (final String excluded : new String[] { "pid=", "IssueNavigator", "CreateIssueDetails", "@JIRA_", "@BEGIN_", "@END_", "${commons.jira.pid}" }) {
            assertFalse(xml.contains(excluded), excluded);
        }
        if ("all".equals(goal)) {
            for (final String document : DOCUMENTS) {
                assertTrue(Files.isRegularFile(directory.resolve(document)), document);
            }
            assertTrue(read("src/site/xdoc/mail-lists.xml").contains("href=\"issue-tracking.html\""));
            assertTrue(read("README.md").contains(url));
            assertTrue(read("CONTRIBUTING.md").contains(url));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "NOTICE.txt", "NOTICE" })
    void testNoticeAttribution(final String file) throws IOException {
        final String old = OLD_NOTICE + ATTRIBUTION;
        Files.write(directory.resolve(file), old.getBytes(StandardCharsets.UTF_8));
        project.executeTarget("notice-txt");
        final String updated = read("NOTICE.txt");
        assertTrue(updated.replace("\r\n", "\n").startsWith("Sample & Co\nCopyright 2000-" + Year.now() + " The Apache Software Foundation"));
        assertTrue(updated.endsWith(ATTRIBUTION));
        createProject().executeTarget("notice-txt");
        assertEquals(updated, read("NOTICE.txt"));
        if ("NOTICE".equals(file)) {
            assertEquals(old, read(file));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "NOTICE", "NOTICE.txt" })
    void testNoticeBlankAttribution(final String file) throws IOException {
        createProject().executeTarget("notice-txt");
        final String expected = read("NOTICE.txt");
        final String old = OLD_NOTICE + "\r\n";
        Files.write(directory.resolve(file), old.getBytes(StandardCharsets.UTF_8));
        project.executeTarget("notice-txt");
        assertEquals(expected, read("NOTICE.txt"));
        if ("NOTICE".equals(file)) {
            assertEquals(old, read(file));
        }
    }

    @Test
    void testNoticeConflictingAttributions() throws IOException {
        final String preferred = OLD_NOTICE + ATTRIBUTION;
        final String legacy = OLD_NOTICE + "\nOther credit";
        Files.write(directory.resolve("NOTICE.txt"), preferred.getBytes(StandardCharsets.UTF_8));
        Files.write(directory.resolve("NOTICE"), legacy.getBytes(StandardCharsets.UTF_8));
        final BuildException failure = assertThrows(BuildException.class, () -> project.executeTarget("notice-txt"));
        assertTrue(failure.getMessage().contains("commons.notice.overwrite"), failure::getMessage);
        assertEquals(preferred, read("NOTICE.txt"));
        final Project overwrite = createProject();
        overwrite.setUserProperty("commons.notice.overwrite", "true");
        overwrite.executeTarget("notice-txt");
        assertTrue(read("NOTICE.txt").endsWith(ATTRIBUTION));
        assertEquals(legacy, read("NOTICE"));
    }

    @Test
    void testNoticeCurrentYear() throws IOException {
        final String year = Year.now().toString();
        project.setProperty("project.inceptionYear", year);
        project.executeTarget("notice-txt");
        assertTrue(read("NOTICE.txt").contains("Copyright " + year + " The Apache Software Foundation"));
    }

    @Test
    void testNoticeFirstYear() throws IOException {
        project.setProperty("project.inceptionYear", "0001");
        project.executeTarget("notice-txt");
        assertTrue(read("NOTICE.txt").contains("Copyright 0001-" + Year.now() + " The Apache Software Foundation"));
    }

    @Test
    void testNoticeHardLink() throws IOException {
        final String old = OLD_NOTICE + ATTRIBUTION;
        final Path legacy = Files.write(directory.resolve("NOTICE"), old.getBytes(StandardCharsets.UTF_8));
        try {
            Files.createLink(directory.resolve("NOTICE.txt"), legacy);
        } catch (final UnsupportedOperationException ex) {
            abort("This file system does not support hard links.");
        }
        project.executeTarget("notice-txt");
        assertEquals(old, read("NOTICE"));
        assertTrue(read("NOTICE.txt").startsWith("Sample & Co"));
        assertTrue(read("NOTICE.txt").endsWith(ATTRIBUTION));
    }

    @Test
    void testNoticeInvalidEncoding() throws IOException {
        final Path file = directory.resolve("NOTICE");
        Files.write(file, new byte[] { (byte) 0xFF });
        final BuildException failure = assertThrows(BuildException.class, () -> project.executeTarget("notice-txt"));
        assertTrue(failure.getMessage().contains("UTF-8"), failure::getMessage);
        assertFalse(Files.exists(directory.resolve("NOTICE.txt")));
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "\t\u00a0\u2003\r\n" })
    void testNoticeLegacyAttributionWithStandardTextFile(final String blank) throws IOException {
        Files.write(directory.resolve("NOTICE.txt"), (OLD_NOTICE + blank).getBytes(StandardCharsets.UTF_8));
        Files.write(directory.resolve("NOTICE"), (OLD_NOTICE + ATTRIBUTION).getBytes(StandardCharsets.UTF_8));
        project.executeTarget("notice-txt");
        assertTrue(read("NOTICE.txt").endsWith(ATTRIBUTION));
    }

    @ParameterizedTest
    @ValueSource(strings = { "Sample\n Company", "Sample  \r\n\tCompany", "Sample\rCompany" })
    void testNoticeMultilineName(final String name) throws IOException {
        Files.write(directory.resolve("NOTICE.txt"), (OLD_NOTICE + ATTRIBUTION).getBytes(StandardCharsets.UTF_8));
        project.setProperty("project.name", name);
        project.executeTarget("notice-txt");
        final String notice = read("NOTICE.txt");
        assertTrue(notice.replace("\r\n", "\n").startsWith("Sample Company\nCopyright "));
        assertTrue(notice.endsWith(ATTRIBUTION));
        final Project rerun = createProject();
        rerun.setProperty("project.name", name);
        rerun.executeTarget("notice-txt");
        assertEquals(notice, read("NOTICE.txt"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "NOTICE", "NOTICE.txt" })
    void testNoticeOverwrite(final String file) throws IOException {
        Files.write(directory.resolve(file), "Custom notice".getBytes(StandardCharsets.UTF_8));
        project.setUserProperty("commons.notice.overwrite", "TrUe");
        project.executeTarget("notice-txt");
        assertTrue(read("NOTICE.txt").startsWith("Sample & Co"));
        if ("NOTICE".equals(file)) {
            assertEquals("Custom notice", read(file));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "notice-txt", "all", "all-sandbox" })
    void testNoticeUnrecognizedHeader(final String goal) throws IOException {
        project.setProperty("commons.jira.id", "SAMPLE");
        project.setProperty("commons.jira.pid", "456");
        assertNoDocumentsChanged(goal, "commons.notice.overwrite");
    }

    @ParameterizedTest
    @ValueSource(strings = { "notice-txt", "all", "all-sandbox" })
    void testNoticeUnrecognizedLegacyHeader(final String goal) throws IOException {
        Files.write(directory.resolve("NOTICE"), "Custom notice".getBytes(StandardCharsets.UTF_8));
        project.setProperty("commons.jira.id", "SAMPLE");
        project.setProperty("commons.jira.pid", "456");
        assertThrows(BuildException.class, () -> project.executeTarget(goal));
        assertEquals("Custom notice", read("NOTICE"));
        for (final String file : DOCUMENTS) {
            assertFalse(Files.exists(directory.resolve(file)), file);
        }
        assertFalse(Files.exists(directory.resolve("target")));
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

    /**
     * Checks that the generated XML preserves the version supplied in the POM.
     *
     * @param type the selected type.
     * @throws Exception if generation or XML parsing fails.
     */
    @ParameterizedTest
    @ValueSource(strings = { "library", "plugin", "parent", "bom" })
    void testMavenExampleVersion(final String type) throws Exception {
        project.setProperty("project.packaging", "pom");
        project.setProperty("commons.readme.artifactType", type);
        project.setProperty("commons.release.version", "1.0&rc");
        final Document example = parseMavenExample(generateReadme());
        assertEquals("1.0&rc", example.getElementsByTagName("version").item(0).getTextContent());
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
        final Document document = parseMavenExample(readme);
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

    /**
     * Checks that an existing conflict is left for the site author to resolve.
     *
     * @throws IOException if preparing the project or reading its documents fails.
     */
    @Test
    void testPreserveConflictingSiteSources() throws IOException {
        final Path markdown = Files.createDirectories(directory.resolve("src/site/markdown"));
        final Path xdoc = Files.createDirectories(directory.resolve("src/site/xdoc"));
        Files.write(markdown.resolve("mail-lists.md"), "# Original".getBytes(StandardCharsets.UTF_8));
        Files.write(xdoc.resolve("mail-lists.xml"), "<document/>".getBytes(StandardCharsets.UTF_8));
        project.executeTarget("mail-page");
        assertEquals("# Original", read("src/site/markdown/mail-lists.md"));
        assertEquals("<document/>", read("src/site/xdoc/mail-lists.xml"));
    }

    /**
     * Checks that a standalone goal leaves a Markdown site intact when it already supplies the requested page.
     *
     * @param goal the individual page goal.
     * @param page the page supplied by the project.
     * @throws IOException if preparing the project or reading its documents fails.
     */
    @ParameterizedTest
    @CsvSource({ "download-page, download_sample", "jira-page, issue-tracking", "sandbox-jira-page, issue-tracking", "mail-page, mail-lists" })
    void testStandaloneWithMarkdownPage(final String goal, final String page) throws IOException {
        final Path markdown = Files.createDirectories(directory.resolve("src/site/markdown"));
        Files.write(markdown.resolve(page + ".md"), "# Original".getBytes(StandardCharsets.UTF_8));
        project.setProperty("commons.jira.id", "SAMPLE");
        project.executeTarget(goal);
        assertEquals("# Original", read("src/site/markdown/" + page + ".md"));
        assertFalse(Files.exists(directory.resolve("src/site/xdoc")));
        assertTrue(Files.isRegularFile(directory.resolve("target/commons-generated-xdocs/" + page + ".xml")));
    }

    /**
     * Checks that invoking a single page goal creates the default XDOC directory even after a combined goal.
     *
     * @param goal the page goal.
     * @param file the file to copy.
     * @throws IOException if reading the generated page fails.
     */
    @ParameterizedTest
    @CsvSource({ "download-page, download_sample.xml", "jira-page, issue-tracking.xml", "sandbox-jira-page, issue-tracking.xml", "mail-page, mail-lists.xml" })
    void testStandaloneXdocDirectory(final String goal, final String file) throws IOException {
        project.setProperty("commons.jira.id", "SAMPLE");
        project.setProperty("commons.release.published", "false");
        project.executeTarget("all");
        assertFalse(Files.exists(directory.resolve("src")));
        // A page in a subdirectory produces a different HTML path.
        final Path guide = Files.createDirectories(directory.resolve("src/site/markdown/guide"));
        Files.write(guide.resolve(file.replace(".xml", ".md")), "# Guide".getBytes(StandardCharsets.UTF_8));
        project.executeTarget(goal);
        assertEquals(read("target/commons-generated-xdocs/" + file), read("src/site/xdoc/" + file));
        for (final String name : new String[] { "download_sample.xml", "issue-tracking.xml", "mail-lists.xml" }) {
            assertEquals(file.equals(name), Files.isRegularFile(directory.resolve("src/site/xdoc").resolve(name)), name);
        }
        assertFalse(Files.exists(directory.resolve("xdocs")));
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
        Files.createDirectories(directory.resolve("src/site/xdoc"));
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

    /**
     * Checks that an explicit type cannot advertise a release before publication.
     *
     * @param type the selected type.
     * @throws IOException if reading the README fails.
     */
    @ParameterizedTest
    @ValueSource(strings = { "library", "plugin", "parent", "aggregator", "bom" })
    void testUnpublishedArtifactType(final String type) throws IOException {
        project.setProperty("project.packaging", "pom");
        project.setProperty("project.artifactId", "commons-sample-project");
        project.setProperty("commons.release.published", "false");
        project.setProperty("commons.readme.artifactType", type);
        final String readme = generateReadme();
        assertTrue(readme.contains("has not yet published"));
        assertFalse(readme.contains("Maven Central"));
        assertFalse(readme.contains("javadoc.io"));
        assertFalse(readme.contains("```xml"));
        assertEquals("library".equals(type), readme.contains("/apidocs"));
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
