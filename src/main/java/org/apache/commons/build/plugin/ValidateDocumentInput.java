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

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

import org.apache.maven.execution.MavenSession;
import org.apache.maven.model.InputLocation;
import org.apache.maven.model.Model;
import org.apache.maven.plugin.MojoExecution;
import org.apache.maven.plugin.PluginParameterExpressionEvaluator;
import org.apache.maven.project.MavenProject;
import org.apache.tools.ant.BuildException;
import org.apache.tools.ant.Task;
import org.codehaus.plexus.component.configurator.expression.ExpressionEvaluationException;
import org.codehaus.plexus.util.xml.Xpp3Dom;

/**
 * Checks a document input before the Ant targets use it.
 *
 * <p>
 * Maven can replace an unresolved expression with a default or the text "null" when configuring the goal. The effective model still contains the expression
 * and records which POM supplied each value. The Maven Ant adapter makes the project, session and goal execution available as Ant references.
 * </p>
 *
 * @since 1.17.0
 */
public final class ValidateDocumentInput extends Task {

    /**
     * Checks each expression as Maven evaluates it, including nested expressions in project fields and property values.
     * Maven calls {@link #evaluate(String)} recursively and can concatenate a null result with the surrounding text.
     */
    private final class DocumentExpressionEvaluator extends PluginParameterExpressionEvaluator {

        private final Set<String> resolving = new HashSet<>();

        /**
         * Constructs the evaluator for a document input.
         *
         * @param session the Maven session.
         * @param execution the current goal execution.
         */
        private DocumentExpressionEvaluator(final MavenSession session, final MojoExecution execution) {
            super(session, execution);
        }

        @Override
        public Object evaluate(final String expression) {
            final int start = expression.indexOf("${");
            if (start >= 0 && !EXPRESSION.matcher(expression).region(start, expression.length()).lookingAt()) {
                throw new BuildException("Malformed Maven expression in " + name + ".");
            }
            if (!resolving.add(expression)) {
                throw new BuildException("Circular reference in " + name + ".");
            }
            try {
                final Object result = super.evaluate(expression);
                if (result == null || result instanceof String && ((String) result).contains("${")) {
                    throw new BuildException("Unresolved expression " + expression + " in " + name + ".");
                }
                return result;
            } catch (final ExpressionEvaluationException ex) {
                throw new BuildException("Cannot evaluate " + expression + " in " + name + ".", ex);
            } finally {
                resolving.remove(expression);
            }
        }
    }

    private static final Pattern EXPRESSION = Pattern.compile("\\$\\{[^{}]+\\}");

    /**
     * Gets an override in the same order as Maven's parameter evaluator.
     *
     * @param session the Maven session.
     * @param key the property name.
     * @return the override, or null if absent.
     */
    private static String getOverride(final MavenSession session, final String key) {
        return session.getSystemProperties().getProperty(key, session.getUserProperties().getProperty(key));
    }

    /**
     * Tests the source of a model field or plugin configuration element. Maven exposes the latter's location as an Object.
     *
     * @param location the input location, if available.
     * @return whether Commons Parent supplied the value.
     */
    private static boolean isFromCommonsParent(final Object location) {
        if (location instanceof InputLocation) {
            final InputLocation input = (InputLocation) location;
            if (input.getSource() != null) {
                final String source = input.getSource().getModelId();
                return source != null && source.startsWith("org.apache.commons:commons-parent:");
            }
        }
        return false;
    }

    private String name;

    /**
     * Constructs the task for Ant.
     */
    public ValidateDocumentInput() {
        // Ant supplies the project and input name before execution.
    }

    /**
     * Checks whether a component-specific value came from Commons Parent itself. A component's own parent POM can supply these values to its modules.
     *
     * @param model the effective model.
     * @param location the source of the value.
     */
    private void checkOrigin(final Model model, final InputLocation location) {
        final boolean commonsParent = "org.apache.commons".equals(model.getGroupId()) && "commons-parent".equals(model.getArtifactId());
        if (!commonsParent && isFromCommonsParent(location)) {
            throw new BuildException("Set " + name + " for this component. The inherited value belongs to Commons Parent.");
        }
    }

    /**
     * Checks a project field or property by name. Maven handles dollar signs differently in a referenced value and in direct plugin configuration.
     *
     * @param value the value before goal parameter injection.
     * @param session the Maven session.
     * @param execution the current goal execution.
     */
    private void checkReference(final String value, final MavenSession session, final MojoExecution execution) {
        if (value != null && value.contains("${")) {
            new DocumentExpressionEvaluator(session, execution).evaluate("${" + name + "}");
        }
    }

    @Override
    public void execute() {
        final MavenProject project = getProject().getReference("project");
        if (project == null) {
            // Standalone Ant builds have no Maven model or parameter injection.
            return;
        }
        final MojoExecution execution = getProject().getReference("mojoExecution");
        final MavenSession session = getProject().getReference("session");
        final Model model = project.getModel();
        if (name.startsWith("project.")) {
            checkReference(getProjectValue(model), session, execution);
            // A Maven property named project.originalModel.url can resolve even when the component omits <url>.
            // Only a declaration in the original POM distinguishes a component URL from the inherited Commons Parent site.
            if ("project.url".equals(name)) {
                final Model original = project.getOriginalModel();
                if (original != null && original.getUrl() != null) {
                    getProject().addReference("project.originalModel.url", original.getUrl());
                }
            }
        } else {
            validateProperty(model, session, execution);
        }
    }

    /**
     * Gets the project field before Maven injects it into the Ant task.
     *
     * @param model the effective model.
     * @return the project value.
     */
    private String getProjectValue(final Model model) {
        switch (name) {
        case "project.description":
            checkOrigin(model, model.getLocation("description"));
            return model.getDescription();
        case "project.inceptionYear":
            checkOrigin(model, model.getLocation("inceptionYear"));
            return model.getInceptionYear();
        case "project.name":
            return model.getName();
        case "project.url":
            return model.getUrl();
        case "project.artifactId":
            return model.getArtifactId();
        case "project.groupId":
            return model.getGroupId();
        case "project.packaging":
            return model.getPackaging();
        default:
            throw new BuildException("Unknown project field " + name + ".");
        }
    }

    /**
     * Sets the name of the Maven property or project field to check.
     *
     * @param name the input name.
     */
    public void setName(final String name) {
        this.name = name;
    }

    /**
     * Checks the effective value, allowing plugin configuration and command-line overrides.
     *
     * @param model the effective model.
     * @param session the Maven session.
     * @param execution the current goal execution.
     */
    private void validateProperty(final Model model, final MavenSession session, final MojoExecution execution) {
        final Xpp3Dom parameter = execution.getConfiguration().getChild(name);
        // Maven can omit an empty configuration element from Ant. Only an explicit element has a POM location.
        if ("commons.jira.pid".equals(name) && parameter != null && parameter.getInputLocation() != null && getProject().getProperty(name) == null) {
            throw new BuildException("The configured commons.jira.pid has no value. Omit the element or supply a numeric JIRA project ID.");
        }
        final String configured = parameter == null ? null : parameter.getValue();
        final String expression = "${" + name + "}";
        if (configured != null && !configured.equals(expression) && !isFromCommonsParent(parameter.getInputLocation())) {
            if (configured.contains("${")) {
                new DocumentExpressionEvaluator(session, execution).evaluate(configured);
            }
            return;
        }
        final String override = getOverride(session, name);
        final InputLocation properties = model.getLocation("properties");
        final InputLocation location = properties == null ? null : properties.getLocation(name);
        if (name.startsWith("commons.release.") && name.endsWith(".name") && isFromCommonsParent(location)) {
            // Maven interpolates Commons Parent's default archive name before applying goal-specific version overrides.
            // Use the validated version for this release in this Ant invocation only. Keep explicit archive names.
            final String resolved;
            if (override == null) {
                final String versionKey = name.substring(0, name.length() - ".name".length()) + ".version";
                resolved = model.getArtifactId() + "-" + getProject().getProperty(versionKey);
            } else {
                resolved = new DocumentExpressionEvaluator(session, execution).evaluate(expression).toString();
            }
            if (!resolved.equals(getProject().getProperty(name))) {
                getProject().setUserProperty(name, resolved);
            }
            return;
        }
        if (override == null && ("commons.componentid".equals(name) || "commons.jira.id".equals(name) || "commons.release.version".equals(name))) {
            checkOrigin(model, location);
        }
        checkReference(override != null ? override : model.getProperties().getProperty(name), session, execution);
    }
}
