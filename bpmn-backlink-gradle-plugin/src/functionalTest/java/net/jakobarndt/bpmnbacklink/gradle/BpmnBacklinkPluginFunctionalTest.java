/*
 * Copyright the bpmn-backlink authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package net.jakobarndt.bpmnbacklink.gradle;

import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.BuildTask;
import org.gradle.testkit.runner.GradleRunner;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs the plugin through real Gradle builds via TestKit, mirroring the Maven
 * invoker IT {@code update-then-check}. The sample project is hermetic: instead
 * of depending on camunda-engine and the annotation artifact, it carries stub
 * sources for {@code JavaDelegate}, {@code DelegateExecution} and
 * {@code CalledFrom} — the delegate scanner works purely on source code, and
 * the stubs keep {@code compileJava} working without any repository access.
 */
class BpmnBacklinkPluginFunctionalTest {

    private static final String BUILD_SCRIPT = String.join("\n",
            "plugins {",
            "    id 'java'",
            "    id 'net.jakobarndt.bpmnbacklink'",
            "}",
            "");

    private static final String DEMO_DELEGATE = String.join("\n",
            "package com.example;",
            "",
            "import org.camunda.bpm.engine.delegate.DelegateExecution;",
            "import org.camunda.bpm.engine.delegate.JavaDelegate;",
            "",
            "public class DemoDelegate implements JavaDelegate {",
            "",
            "    @Override",
            "    public void execute(DelegateExecution execution) {",
            "        execution.setVariable(\"demo\", true);",
            "    }",
            "}",
            "");

    private static final String JAVA_DELEGATE_STUB = String.join("\n",
            "package org.camunda.bpm.engine.delegate;",
            "",
            "public interface JavaDelegate {",
            "    void execute(DelegateExecution execution) throws Exception;",
            "}",
            "");

    private static final String DELEGATE_EXECUTION_STUB = String.join("\n",
            "package org.camunda.bpm.engine.delegate;",
            "",
            "public interface DelegateExecution {",
            "    void setVariable(String variableName, Object value);",
            "}",
            "");

    private static final String CALLED_FROM_STUB = String.join("\n",
            "package net.jakobarndt.bpmnbacklink.annotation;",
            "",
            "public @interface CalledFrom {",
            "    String[] value();",
            "}",
            "");

    private static final String DEMO_BPMN = String.join("\n",
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?>",
            "<bpmn:definitions xmlns:bpmn=\"http://www.omg.org/spec/BPMN/20100524/MODEL\"",
            "                  xmlns:camunda=\"http://camunda.org/schema/1.0/bpmn\"",
            "                  id=\"defs_demo\" targetNamespace=\"http://example.com/bpmn\">",
            "  <bpmn:process id=\"demoProcess\" isExecutable=\"true\">",
            "    <bpmn:startEvent id=\"start\"/>",
            "    <bpmn:serviceTask id=\"runDemo\" name=\"Run demo\"",
            "                      camunda:class=\"com.example.DemoDelegate\"/>",
            "    <bpmn:endEvent id=\"end\"/>",
            "    <bpmn:sequenceFlow id=\"f1\" sourceRef=\"start\" targetRef=\"runDemo\"/>",
            "    <bpmn:sequenceFlow id=\"f2\" sourceRef=\"runDemo\" targetRef=\"end\"/>",
            "  </bpmn:process>",
            "</bpmn:definitions>",
            "");

    private static final String SHIP_DELEGATE = String.join("\n",
            "package com.example",
            "",
            "import org.camunda.bpm.engine.delegate.DelegateExecution",
            "import org.camunda.bpm.engine.delegate.JavaDelegate",
            "",
            "class ShipDelegate : JavaDelegate {",
            "",
            "    override fun execute(execution: DelegateExecution) {",
            "        execution.setVariable(\"shipped\", true)",
            "    }",
            "}",
            "");

    private static final String SHIP_BPMN = String.join("\n",
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?>",
            "<bpmn:definitions xmlns:bpmn=\"http://www.omg.org/spec/BPMN/20100524/MODEL\"",
            "                  xmlns:camunda=\"http://camunda.org/schema/1.0/bpmn\"",
            "                  id=\"defs_ship\" targetNamespace=\"http://example.com/bpmn\">",
            "  <bpmn:process id=\"shipProcess\" isExecutable=\"true\">",
            "    <bpmn:startEvent id=\"start\"/>",
            "    <bpmn:serviceTask id=\"ship\" name=\"Ship\"",
            "                      camunda:delegateExpression=\"${shipDelegate}\"/>",
            "    <bpmn:endEvent id=\"end\"/>",
            "    <bpmn:sequenceFlow id=\"f1\" sourceRef=\"start\" targetRef=\"ship\"/>",
            "    <bpmn:sequenceFlow id=\"f2\" sourceRef=\"ship\" targetRef=\"end\"/>",
            "  </bpmn:process>",
            "</bpmn:definitions>",
            "");

    /** Kotlin Gradle plugin used by the Kotlin JVM sample. */
    private static final String KOTLIN_VERSION = "2.2.20";

    /** The lowest Gradle version the README promises support for. */
    private static final String OLDEST_SUPPORTED_GRADLE = "8.0";

    private static final String EXTRA_DELEGATE = String.join("\n",
            "package com.example;",
            "",
            "import org.camunda.bpm.engine.delegate.DelegateExecution;",
            "import org.camunda.bpm.engine.delegate.JavaDelegate;",
            "",
            "public class ExtraDelegate implements JavaDelegate {",
            "",
            "    @Override",
            "    public void execute(DelegateExecution execution) {",
            "        execution.setVariable(\"extra\", true);",
            "    }",
            "}",
            "");

    private static final String EXTRA_BPMN = String.join("\n",
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?>",
            "<bpmn:definitions xmlns:bpmn=\"http://www.omg.org/spec/BPMN/20100524/MODEL\"",
            "                  xmlns:camunda=\"http://camunda.org/schema/1.0/bpmn\"",
            "                  id=\"defs_extra\" targetNamespace=\"http://example.com/bpmn\">",
            "  <bpmn:process id=\"extraProcess\" isExecutable=\"true\">",
            "    <bpmn:serviceTask id=\"runExtra\" name=\"Run extra\"",
            "                      camunda:class=\"com.example.ExtraDelegate\"/>",
            "  </bpmn:process>",
            "</bpmn:definitions>",
            "");

    private static final String EXPECTED_ANNOTATION = "@CalledFrom(\"bpmn/processes/demo.bpmn\")";
    private static final String EXPECTED_EXTRA_ANNOTATION = "@CalledFrom(\"bpmn/processes/extra.bpmn\")";
    private static final String EXPECTED_IMPORT = "import net.jakobarndt.bpmnbacklink.annotation.CalledFrom;";
    private static final String EXPECTED_KOTLIN_ANNOTATION = "@CalledFrom(\"bpmn/processes/ship.bpmn\")";
    private static final String EXPECTED_KOTLIN_IMPORT = "import net.jakobarndt.bpmnbacklink.annotation.CalledFrom\n";

    @Test
    void buildRunsUpdateThenCheckAndWritesAnnotation(@TempDir Path projectDir) throws IOException {
        Path delegateFile = writeSampleProject(projectDir, BUILD_SCRIPT);

        BuildResult result = runner(projectDir, "build").build();

        assertEquals(TaskOutcome.SUCCESS, outcomeOf(result, ":bpmnBacklinkUpdate"),
                "update must run as part of build (before compileJava)");
        assertEquals(TaskOutcome.SUCCESS, outcomeOf(result, ":bpmnBacklinkCheck"),
                "check must run as part of build and pass after update");

        String source = Files.readString(delegateFile, StandardCharsets.UTF_8);
        assertTrue(source.contains(EXPECTED_ANNOTATION),
                "build must write the expected @CalledFrom annotation; got:\n" + source);
        assertTrue(source.contains(EXPECTED_IMPORT),
                "build must write the CalledFrom import; got:\n" + source);
    }

    @Test
    void buildAnnotatesTheKotlinSourceRootAsWell(@TempDir Path projectDir) throws IOException {
        // The sample applies only the 'java' plugin: the Kotlin file is never
        // compiled here, which is exactly the point - the scanner reads sources,
        // and the source root is a layout convention, not a plugin dependency.
        Path delegateFile = writeSampleProject(projectDir, BUILD_SCRIPT);
        Path kotlinDelegateFile = writeKotlinDelegate(projectDir);

        BuildResult result = runner(projectDir, "build").build();

        assertEquals(TaskOutcome.SUCCESS, outcomeOf(result, ":bpmnBacklinkCheck"),
                "check must pass after update annotated both roots");
        assertTrue(Files.readString(delegateFile, StandardCharsets.UTF_8).contains(EXPECTED_ANNOTATION),
                "the Java root must still be annotated");
        String kotlinSource = Files.readString(kotlinDelegateFile, StandardCharsets.UTF_8);
        assertTrue(kotlinSource.contains(EXPECTED_KOTLIN_ANNOTATION),
                "src/main/kotlin must be scanned by convention; got:\n" + kotlinSource);
        assertTrue(kotlinSource.contains(EXPECTED_KOTLIN_IMPORT),
                "the Kotlin import carries no semicolon; got:\n" + kotlinSource);
    }

    /**
     * In a Kotlin JVM module {@code compileKotlin} runs before {@code compileJava},
     * so wiring the update only before {@code compileJava} would compile the
     * Kotlin delegates from stale sources. Running {@code compileKotlin} alone
     * makes the ordering observable: without the dependency, update is not part
     * of the build at all.
     */
    @Test
    void compileKotlinRunsUpdateFirst(@TempDir Path projectDir) throws IOException {
        String buildScript = String.join("\n",
                "plugins {",
                "    id 'org.jetbrains.kotlin.jvm' version '" + KOTLIN_VERSION + "'",
                "    id 'net.jakobarndt.bpmnbacklink'",
                "}",
                "repositories {",
                "    mavenCentral()",
                "}",
                "");
        writeSampleProject(projectDir, buildScript);
        Path kotlinDelegateFile = writeKotlinDelegate(projectDir);

        BuildResult result = runner(projectDir, "compileKotlin").build();

        assertEquals(TaskOutcome.SUCCESS, outcomeOf(result, ":bpmnBacklinkUpdate"),
                "compileKotlin must pull in bpmnBacklinkUpdate");
        assertEquals(TaskOutcome.SUCCESS, outcomeOf(result, ":compileKotlin"),
                "the annotated Kotlin delegate must compile");
        List<String> order = result.getTasks().stream().map(BuildTask::getPath).toList();
        assertTrue(order.indexOf(":bpmnBacklinkUpdate") < order.indexOf(":compileKotlin"),
                "update must run before compileKotlin; got " + order);
        assertTrue(Files.readString(kotlinDelegateFile, StandardCharsets.UTF_8)
                        .contains(EXPECTED_KOTLIN_ANNOTATION),
                "the Kotlin delegate must be annotated before it is compiled");
    }

    /**
     * The README promises Gradle {@value #OLDEST_SUPPORTED_GRADLE}, so the plugin
     * must not reach for API that a later Gradle added: it is compiled against a
     * much newer one, and a missing method only shows up when a consumer applies
     * the plugin.
     */
    @Test
    void pluginWorksOnTheOldestSupportedGradleVersion(@TempDir Path projectDir) throws IOException {
        Path delegateFile = writeSampleProject(projectDir, BUILD_SCRIPT);
        Path kotlinDelegateFile = writeKotlinDelegate(projectDir);

        BuildResult result = runner(projectDir, "bpmnBacklinkUpdate")
                .withGradleVersion(OLDEST_SUPPORTED_GRADLE)
                .build();

        assertEquals(TaskOutcome.SUCCESS, outcomeOf(result, ":bpmnBacklinkUpdate"),
                "update must succeed on Gradle " + OLDEST_SUPPORTED_GRADLE);
        assertTrue(Files.readString(delegateFile, StandardCharsets.UTF_8).contains(EXPECTED_ANNOTATION),
                "the Java root must be annotated on Gradle " + OLDEST_SUPPORTED_GRADLE);
        assertTrue(Files.readString(kotlinDelegateFile, StandardCharsets.UTF_8)
                        .contains(EXPECTED_KOTLIN_ANNOTATION),
                "the conventional Kotlin root must be scanned on Gradle " + OLDEST_SUPPORTED_GRADLE);
    }

    @Test
    void addingARootKeepsTheConventionalOnes(@TempDir Path projectDir) throws IOException {
        String buildScript = String.join("\n",
                BUILD_SCRIPT,
                "bpmnBacklink {",
                "    sourceDirectories.from('src/extra/java')",
                "}",
                "");
        Path delegateFile = writeSampleProject(projectDir, buildScript);
        Path extraDelegateFile = writeExtraDelegate(projectDir);

        runner(projectDir, "bpmnBacklinkUpdate").build();

        assertTrue(Files.readString(delegateFile, StandardCharsets.UTF_8).contains(EXPECTED_ANNOTATION),
                "adding a root must not drop the conventional ones");
        assertTrue(Files.readString(extraDelegateFile, StandardCharsets.UTF_8).contains(EXPECTED_EXTRA_ANNOTATION),
                "the added root must be scanned too");
    }

    @Test
    void checkAloneFailsWithFixHint(@TempDir Path projectDir) throws IOException {
        writeSampleProject(projectDir, BUILD_SCRIPT);

        BuildResult result = runner(projectDir, "bpmnBacklinkCheck").buildAndFail();

        assertEquals(TaskOutcome.FAILED, outcomeOf(result, ":bpmnBacklinkCheck"),
                "check must fail on a project whose delegate lacks its annotation");
        assertTrue(result.getOutput().contains("run './gradlew bpmnBacklinkUpdate' to fix."),
                "the failure must point at the fixing task; got:\n" + result.getOutput());
    }

    @Test
    void updateRunsAgainWhenConfigurationCacheIsReused(@TempDir Path projectDir) throws IOException {
        writeSampleProject(projectDir, BUILD_SCRIPT);

        runner(projectDir, "bpmnBacklinkUpdate", "--configuration-cache").build();
        BuildResult second = runner(projectDir, "bpmnBacklinkUpdate", "--configuration-cache").build();

        assertTrue(second.getOutput().contains("Reusing configuration cache."),
                "the second build must reuse the configuration cache; got:\n" + second.getOutput());
        assertEquals(TaskOutcome.SUCCESS, outcomeOf(second, ":bpmnBacklinkUpdate"),
                "update must run again (never up to date) even with a reused configuration cache");
    }

    @Test
    void autoWiringCanBeDisabled(@TempDir Path projectDir) throws IOException {
        String buildScript = String.join("\n",
                BUILD_SCRIPT,
                "bpmnBacklink {",
                "    updateBeforeCompile = false",
                "    checkOnCheck = false",
                "}",
                "");
        Path delegateFile = writeSampleProject(projectDir, buildScript);

        BuildResult result = runner(projectDir, "build").build();

        assertNull(result.task(":bpmnBacklinkUpdate"),
                "updateBeforeCompile=false must keep update out of the build");
        assertNull(result.task(":bpmnBacklinkCheck"),
                "checkOnCheck=false must keep check out of the build");
        assertFalse(Files.readString(delegateFile, StandardCharsets.UTF_8).contains(EXPECTED_ANNOTATION),
                "without the wiring, build must not touch the delegate");
    }

    private static GradleRunner runner(Path projectDir, String... arguments) {
        return GradleRunner.create()
                .withProjectDir(projectDir.toFile())
                .withPluginClasspath()
                .withArguments(arguments);
    }

    private static TaskOutcome outcomeOf(BuildResult result, String taskPath) {
        BuildTask task = result.task(taskPath);
        assertNotNull(task, "expected task " + taskPath + " to be part of the build");
        return task.getOutcome();
    }

    private static Path writeExtraDelegate(Path projectDir) throws IOException {
        Path extraDir = projectDir.resolve("src/extra/java/com/example");
        Files.createDirectories(extraDir);
        Path delegateFile = extraDir.resolve("ExtraDelegate.java");
        Files.writeString(delegateFile, EXTRA_DELEGATE, StandardCharsets.UTF_8);

        Files.writeString(projectDir.resolve("src/main/resources/bpmn/processes/extra.bpmn"),
                EXTRA_BPMN, StandardCharsets.UTF_8);

        return delegateFile;
    }

    private static Path writeKotlinDelegate(Path projectDir) throws IOException {
        Path kotlinDir = projectDir.resolve("src/main/kotlin/com/example");
        Files.createDirectories(kotlinDir);
        Path delegateFile = kotlinDir.resolve("ShipDelegate.kt");
        Files.writeString(delegateFile, SHIP_DELEGATE, StandardCharsets.UTF_8);

        Files.writeString(projectDir.resolve("src/main/resources/bpmn/processes/ship.bpmn"),
                SHIP_BPMN, StandardCharsets.UTF_8);

        return delegateFile;
    }

    private static Path writeSampleProject(Path projectDir, String buildScript) throws IOException {
        Files.writeString(projectDir.resolve("settings.gradle"),
                "rootProject.name = 'sample'\n", StandardCharsets.UTF_8);
        Files.writeString(projectDir.resolve("build.gradle"), buildScript, StandardCharsets.UTF_8);

        Path exampleDir = projectDir.resolve("src/main/java/com/example");
        Files.createDirectories(exampleDir);
        Path delegateFile = exampleDir.resolve("DemoDelegate.java");
        Files.writeString(delegateFile, DEMO_DELEGATE, StandardCharsets.UTF_8);

        Path camundaStubDir = projectDir.resolve("src/main/java/org/camunda/bpm/engine/delegate");
        Files.createDirectories(camundaStubDir);
        Files.writeString(camundaStubDir.resolve("JavaDelegate.java"),
                JAVA_DELEGATE_STUB, StandardCharsets.UTF_8);
        Files.writeString(camundaStubDir.resolve("DelegateExecution.java"),
                DELEGATE_EXECUTION_STUB, StandardCharsets.UTF_8);

        Path annotationStubDir = projectDir.resolve("src/main/java/net/jakobarndt/bpmnbacklink/annotation");
        Files.createDirectories(annotationStubDir);
        Files.writeString(annotationStubDir.resolve("CalledFrom.java"),
                CALLED_FROM_STUB, StandardCharsets.UTF_8);

        Path bpmnDir = projectDir.resolve("src/main/resources/bpmn/processes");
        Files.createDirectories(bpmnDir);
        Files.writeString(bpmnDir.resolve("demo.bpmn"), DEMO_BPMN, StandardCharsets.UTF_8);

        return delegateFile;
    }
}
