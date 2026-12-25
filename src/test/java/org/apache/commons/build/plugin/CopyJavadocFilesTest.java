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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.tools.ant.Project;
import org.apache.tools.ant.ProjectHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests repeated Javadoc resource copies without cleaning the output directories.
 */
class CopyJavadocFilesTest {

    private static final String[] OUTPUTS = { "target/reports/apidocs/META-INF", "target/apidocs/META-INF" };

    @TempDir
    Path directory;

    private void copy() {
        final Project project = new Project();
        project.init();
        project.setUserProperty("basedir", directory.toString());
        ProjectHelper.configureProject(project, directory.resolve("build.xml").toFile());
        project.executeTarget("copy-javadoc-files");
    }

    private void copyAndCheck(final String name, final String expected) throws IOException {
        copy();
        for (final String output : OUTPUTS) {
            final Path destination = directory.resolve(output);
            for (final String file : new String[] { name, name + ".txt" }) {
                final Path copy = destination.resolve(file);
                if (file.equals(expected)) {
                    assertArrayEquals(Files.readAllBytes(directory.resolve(file)), Files.readAllBytes(copy), copy.toString());
                } else {
                    assertFalse(Files.exists(copy), copy.toString());
                }
            }
            assertTrue(Files.isRegularFile(destination.resolve("LICENSE-extra.txt")));
            assertTrue(Files.isRegularFile(destination.resolve("nested/NOTICE")));
            assertTrue(Files.isDirectory(destination.resolve("empty")));
        }
    }

    @BeforeEach
    void setUp() throws IOException {
        try (InputStream input = getClass().getResourceAsStream("/copy-javadoc-files.build.xml")) {
            Files.copy(input, directory.resolve("build.xml"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "LICENSE", "NOTICE" })
    void testIncrementalCopy(final String name) throws IOException {
        for (final String output : OUTPUTS) {
            final Path destination = directory.resolve(output);
            Files.createDirectories(destination.resolve("empty"));
            Files.createDirectories(destination.resolve("nested"));
            Files.createFile(destination.resolve("nested/NOTICE"));
            Files.createFile(destination.resolve("LICENSE-extra.txt"));
        }
        final Path fallback = Files.write(directory.resolve(name), "Fallback".getBytes(StandardCharsets.UTF_8));
        copyAndCheck(name, name);
        final Path preferred = Files.write(directory.resolve(name + ".txt"), "Preferred".getBytes(StandardCharsets.UTF_8));
        copyAndCheck(name, name + ".txt");
        Files.write(preferred, "Updated".getBytes(StandardCharsets.UTF_8));
        copyAndCheck(name, name + ".txt");
        Files.delete(preferred);
        copyAndCheck(name, name);
        Files.delete(fallback);
        copyAndCheck(name, null);
    }

    @ParameterizedTest
    @ValueSource(strings = { "LICENSE", "LICENSE.txt", "NOTICE", "NOTICE.txt" })
    void testPreserveFilesFromOtherBuildSteps(final String name) throws IOException {
        final byte[] external = "External".getBytes(StandardCharsets.UTF_8);
        final byte[] original = "Original".getBytes(StandardCharsets.UTF_8);
        final String other = name.startsWith("LICENSE") ? "NOTICE.txt" : "LICENSE.txt";
        Files.write(directory.resolve(other), original);
        for (final String output : OUTPUTS) {
            final Path destination = Files.createDirectories(directory.resolve(output));
            Files.write(destination.resolve(name), external);
        }
        copy();
        for (final String output : OUTPUTS) {
            assertArrayEquals(external, Files.readAllBytes(directory.resolve(output).resolve(name)));
        }

        // After a source is removed, only one of the two outputs still contains the plugin's copy.
        final Path source = Files.write(directory.resolve(name), original);
        copy();
        Files.delete(source);
        final Path replaced = directory.resolve(OUTPUTS[0]).resolve(name);
        Files.write(replaced, external);
        copy();
        assertArrayEquals(external, Files.readAllBytes(replaced));
        assertFalse(Files.exists(directory.resolve(OUTPUTS[1]).resolve(name)));
    }
}
