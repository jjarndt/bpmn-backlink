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
package net.jakobarndt.bpmnbacklink.core.scan;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Delegates that inherit {@code JavaDelegate} through types of the project
 * itself, the shape a single file cannot classify on its own.
 */
class DelegateInheritanceTest {

    private static void write(Path root, String relativePath, String source) throws IOException {
        Path file = root.resolve(relativePath);
        Files.createDirectories(file.getParent());
        Files.writeString(file, source, StandardCharsets.UTF_8);
    }

    private static List<String> delegates(Path... roots) throws IOException {
        return new DelegateScanner(List.of(roots)).scan().stream().map(DelegateType::simpleName).toList();
    }

    @Test
    void aKotlinClassExtendingAProjectBaseClassIsADelegate(@TempDir Path root) throws IOException {
        write(root, "com/example/LoggingDelegate.kt", """
            package com.example

            import org.camunda.bpm.engine.delegate.JavaDelegate

            abstract class LoggingDelegate : JavaDelegate
            """);
        write(root, "com/example/ReserveStockDelegate.kt", """
            package com.example

            @Component
            class ReserveStockDelegate : LoggingDelegate()
            """);

        assertEquals(List.of("ReserveStockDelegate"), delegates(root),
            "the concrete subclass is a delegate, the abstract base is not");
    }

    @Test
    void aChainAcrossJavaAndKotlinResolvesInAnyFileOrder(@TempDir Path root) throws IOException {
        // Path order reads java/c/JavaStep.java and kotlin/a/AuditedStep.kt before
        // kotlin/b/RetryingStep.kt, the link they inherit through, so the
        // resolution has to iterate rather than rely on declaration order.
        Path kotlin = root.resolve("kotlin");
        Path java = root.resolve("java");
        write(kotlin, "a/AuditedStep.kt", "package a\n\nclass AuditedStep : RetryingStep()\n");
        write(kotlin, "b/RetryingStep.kt", "package b\n\nabstract class RetryingStep : BaseStep()\n");
        write(java, "c/BaseStep.java", """
            package c;

            import org.camunda.bpm.engine.delegate.JavaDelegate;

            public abstract class BaseStep implements JavaDelegate {
            }
            """);
        write(java, "c/JavaStep.java", "package c;\n\npublic class JavaStep extends RetryingStep {\n}\n");

        assertEquals(List.of("JavaStep", "AuditedStep"), delegates(kotlin, java),
            "both languages extend each other's base classes");
    }

    @Test
    void aKotlinInterfaceExtendingJavaDelegateMarksItsImplementations(@TempDir Path root) throws IOException {
        write(root, "com/example/OrderStep.kt", """
            package com.example

            import org.camunda.bpm.engine.delegate.JavaDelegate

            interface OrderStep : JavaDelegate

            fun interface Callback : OrderStep

            class ConfirmOrder : OrderStep {
                override fun execute(execution: DelegateExecution) {}
            }
            """);

        assertEquals(List.of("ConfirmOrder"), delegates(root), "interfaces themselves are never delegates");
    }

    @Test
    void supertypesOutsideTheScannedRootsEndTheChain(@TempDir Path root) throws IOException {
        write(root, "com/example/Plain.kt", """
            package com.example

            class FromLibrary : SomeLibraryBase()
            class Worker : Runnable
            """);

        assertEquals(List.of(), delegates(root), "a supertype the scan cannot see is not assumed a delegate");
    }

    @Test
    void anUnrelatedTypeSharingADelegateNameStaysUntouched(@TempDir Path root) throws IOException {
        write(root, "a/Step.kt", "package a\n\nabstract class Step : JavaDelegate\nclass Ship : Step()\n");
        write(root, "b/Step.kt", "package b\n\nclass Step : Runnable\n");

        assertEquals(List.of("Ship"), delegates(root),
            "b.Step is concrete and named like a delegate base, but does not inherit one");
    }

    @Test
    void aCyclicHierarchyTerminatesWithoutDelegates(@TempDir Path root) throws IOException {
        write(root, "com/example/Cycle.kt", """
            package com.example

            abstract class A : B()
            abstract class B : A()
            class C : A()
            """);

        assertEquals(List.of(), delegates(root), "a cycle that never reaches JavaDelegate yields nothing");
    }
}
