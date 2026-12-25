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

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Year;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.tools.ant.BuildException;
import org.apache.tools.ant.Task;

/**
 * Prepares the UTF-8 notice before any documents are written.
 *
 * <p>
 * The generator updates the standard Apache header and preserves the text that follows it. The prepared notice is an Ant reference so Maven properties
 * cannot replace its contents.
 * </p>
 *
 * @since 1.17.0
 */
public final class PrepareNotice extends Task {

    /**
     * Matches the standard header, including the URL and punctuation used by older Commons notices.
     */
    private static final Pattern HEADER = Pattern.compile("[^\\r\\n]+\\R"
            + "Copyright [0-9]{4}(?:-[0-9]{4})? The Apache Software Foundation\\.?\\h*\\R\\h*\\R"
            + "This product includes software developed at\\h*\\R"
            + "The Apache Software Foundation \\(https?://www\\.apache\\.org/\\)\\.\\h*(?:\\R|\\z)");

    /**
     * Standard notice template from the plugin resources.
     */
    private String template;

    /**
     * Gets the attribution following the standard header without changing line endings or interpreting template tokens.
     *
     * @param file the notice to inspect.
     * @param overwrite whether the caller explicitly permits replacing an unrecognized notice.
     * @return the attribution, or an empty string if there is none.
     */
    private static String attribution(final Path file, final boolean overwrite) {
        if (Files.notExists(file)) {
            return "";
        }
        final String text;
        try {
            // Reject invalid UTF-8 instead of silently replacing characters in an attribution.
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(Files.readAllBytes(file))).toString();
        } catch (final IOException ex) {
            throw new BuildException("Cannot read " + file + " as UTF-8.", ex);
        }
        final Matcher header = HEADER.matcher(text);
        if (header.lookingAt()) {
            final String suffix = text.substring(header.end());
            // Ignore blank lines alone, but keep all spacing around actual attribution.
            return suffix.matches("(?U)\\s*") ? "" : suffix;
        }
        if (overwrite) {
            return "";
        }
        throw new BuildException("Unrecognized header in " + file.getFileName() + ". Check the attribution before setting commons.notice.overwrite=true.");
    }

    /**
     * Constructs the task for Ant.
     */
    public PrepareNotice() {
        // Ant supplies the template and project before execution.
    }

    @Override
    public void execute() {
        final String year = getProject().getProperty("project.inceptionYear");
        final int current = Year.now().getValue();
        if (year == null || !year.matches("[0-9]{4}") || "0000".equals(year) || Integer.parseInt(year) > current) {
            throw new BuildException("Set project.inceptionYear to a four-digit year from 0001 through " + current + ".");
        }
        final String option = getProject().getProperty("commons.notice.overwrite");
        final boolean overwrite = Boolean.parseBoolean(option);
        if (option != null && !overwrite && !"false".equalsIgnoreCase(option)) {
            throw new BuildException("Set commons.notice.overwrite to true or false.");
        }
        final Path directory = getProject().getBaseDir().toPath();
        final String preferred = attribution(directory.resolve("NOTICE.txt"), overwrite);
        final String legacy = attribution(directory.resolve("NOTICE"), overwrite);
        if (!overwrite && !preferred.isEmpty() && !legacy.isEmpty() && !preferred.replace("\r\n", "\n").equals(legacy.replace("\r\n", "\n"))) {
            throw new BuildException("Attributions differ in NOTICE.txt and NOTICE. Reconcile them or set commons.notice.overwrite=true to prefer NOTICE.txt.");
        }
        final String years = Integer.parseInt(year) == current ? year : year + "-" + current;
        // Keep the title on one line so a later invocation can recognize the generated header.
        final String name = getProject().getProperty("project.name").replaceAll("\\h*\\R[\\h\\v]*", " ");
        final String header = template.replace("@COPYRIGHTYEARS@", years).replace("@NAME@", name);
        getProject().addReference("notice.text", header + (preferred.isEmpty() ? legacy : preferred));
    }

    /**
     * Sets the template for the standard header.
     *
     * @param template the notice template.
     */
    public void setTemplate(final String template) {
        this.template = template;
    }
}
