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
package net.jakobarndt.bpmnbacklink.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end run over the delegate shapes of a Kotlin Spring Boot Camunda
 * project, each referenced from one BPMN process the way the engine resolves
 * it at runtime.
 */
class KotlinCamundaIdiomsTest {

    private static final String ANNOTATION = "@CalledFrom(\"bpmn/processes/order.bpmn\")";

    private static final String BPMN = """
        <?xml version="1.0" encoding="UTF-8"?>
        <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
                          xmlns:camunda="http://camunda.org/schema/1.0/bpmn"
                          id="defs" targetNamespace="http://example.com">
          <bpmn:process id="order" isExecutable="true">
            <bpmn:serviceTask id="charge" camunda:delegateExpression="${chargeCardDelegate}"/>
            <bpmn:serviceTask id="mail" camunda:delegateExpression="${mailer}"/>
            <bpmn:serviceTask id="reserve" camunda:delegateExpression="${reserveStockDelegate}"/>
            <bpmn:serviceTask id="ship" camunda:class="com.example.delegates.ShipDelegate"/>
            <bpmn:serviceTask id="invoice" camunda:class="com.example.delegates.Holder$InvoiceDelegate"/>
          </bpmn:process>
        </bpmn:definitions>
        """;

    private static Path write(Path root, String relativePath, String source) throws IOException {
        Path file = root.resolve(relativePath);
        Files.createDirectories(file.getParent());
        Files.writeString(file, source, StandardCharsets.UTF_8);
        return file;
    }

    @Test
    void annotatesEveryKotlinDelegateShapeAndIsStableOnTheSecondRun(@TempDir Path root) throws IOException {
        Path kotlin = root.resolve("src/main/kotlin");
        Path resources = root.resolve("src/main/resources");
        write(resources, "bpmn/processes/order.bpmn", BPMN);
        Path charge = write(kotlin, "com/example/delegates/ChargeCardDelegate.kt", """
            package com.example.delegates

            import org.camunda.bpm.engine.delegate.DelegateExecution
            import org.camunda.bpm.engine.delegate.JavaDelegate
            import org.springframework.stereotype.Component

            @Component
            class ChargeCardDelegate(private val payments: PaymentClient) : JavaDelegate {
                override fun execute(execution: DelegateExecution) = payments.charge(execution)
            }
            """);
        Path mail = write(kotlin, "com/example/delegates/SendMailDelegate.kt", """
            package com.example.delegates

            import org.camunda.bpm.engine.delegate.JavaDelegate
            import org.springframework.stereotype.Service

            @Service("mailer")
            internal class SendMailDelegate : JavaDelegate by JavaDelegate({ it.setVariable("mailed", true) })
            """);
        Path base = write(kotlin, "com/example/delegates/LoggingDelegate.kt", """
            package com.example.delegates

            import org.camunda.bpm.engine.delegate.DelegateExecution
            import org.camunda.bpm.engine.delegate.JavaDelegate

            abstract class LoggingDelegate : JavaDelegate {
                final override fun execute(execution: DelegateExecution) = run(execution)
                protected abstract fun run(execution: DelegateExecution)
            }
            """);
        Path reserve = write(kotlin, "com/example/delegates/ReserveStockDelegate.kt", """
            package com.example.delegates

            import org.camunda.bpm.engine.delegate.DelegateExecution
            import org.springframework.stereotype.Component

            @Component
            class ReserveStockDelegate : LoggingDelegate() {
                override fun run(execution: DelegateExecution) {}
            }
            """);
        Path ship = write(kotlin, "com/example/delegates/ShipDelegate.kt", """
            package com.example.delegates

            class ShipDelegate : org.camunda.bpm.engine.delegate.JavaDelegate {
                override fun execute(execution: DelegateExecution) {}
            }
            """);
        Path holder = write(kotlin, "com/example/delegates/Holder.kt", """
            package com.example.delegates

            import org.camunda.bpm.engine.delegate.JavaDelegate

            class Holder {
                class InvoiceDelegate : JavaDelegate {
                    override fun execute(execution: DelegateExecution) {}
                }
            }
            """);
        BacklinkConfig config = BacklinkConfig.builder()
            .sourceDirectories(List.of(root.resolve("src/main/java"), kotlin))
            .bpmnDirectory(resources.resolve("bpmn/processes"))
            .bpmnReferenceRoot(resources)
            .mode(Mode.UPDATE)
            .build();

        BacklinkResult first = new BacklinkProcessor(config).run();

        assertEquals(5, first.updated(), "all five delegates must be annotated");
        for (Path delegate : List.of(charge, mail, reserve, ship, holder)) {
            String source = Files.readString(delegate, StandardCharsets.UTF_8);
            assertTrue(source.contains(ANNOTATION), delegate.getFileName() + " lacks the annotation:\n" + source);
            assertTrue(source.contains("import net.jakobarndt.bpmnbacklink.annotation.CalledFrom\n"),
                delegate.getFileName() + " lacks the semicolon-free import:\n" + source);
        }
        String holderSource = Files.readString(holder, StandardCharsets.UTF_8);
        assertTrue(holderSource.contains("    " + ANNOTATION + "\n    class InvoiceDelegate"),
            "the nested delegate is annotated in place, not its holder:\n" + holderSource);
        assertFalse(holderSource.contains(ANNOTATION + "\nclass Holder"), "the holder must stay untouched");
        assertFalse(Files.readString(base, StandardCharsets.UTF_8).contains("@CalledFrom"),
            "the abstract base class is not a delegate");

        BacklinkResult second = new BacklinkProcessor(config).run();
        assertEquals(0, second.updated(), "a second run must change nothing");
        assertEquals(5, second.unchanged());
    }
}
