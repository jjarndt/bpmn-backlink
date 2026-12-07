---
title: bpmn-backlink
description: Link Camunda 7 BPMN service tasks to their Java delegates via @CalledFrom annotations
---

# bpmn-backlink

**bpmn-backlink** keeps your Camunda 7 Java delegates and the BPMN processes that use
them in sync. During the build it works out which BPMN files reference each delegate and
records that as a `@CalledFrom` annotation directly in the delegate source — a navigable
backlink from delegate code to the processes that call it, with no runtime cost.

## What it produces

Given a service task `<serviceTask camunda:class="com.example.OrderDelegate"/>`, the
`update` goal rewrites the delegate:

```java
import net.jakobarndt.bpmnbacklink.annotation.CalledFrom;

@CalledFrom("bpmn/processes/order.bpmn")
public class OrderDelegate implements JavaDelegate {
    ...
}
```

A delegate referenced from several processes gets a sorted, multi-valued annotation
(`@CalledFrom({ "a.bpmn", "b.bpmn" })`). The rewrite is idempotent: a second run produces no
diff, and delegates that are no longer referenced have the annotation removed again.

## Quickstart (Maven)

Add the annotation dependency to the module with your delegates, then bind the plugin's
`update` and `check` goals:

```xml
<dependency>
    <groupId>net.jakobarndt.bpmnbacklink</groupId>
    <artifactId>bpmn-backlink-annotation</artifactId>
    <version>0.2.0</version>
</dependency>
```

```xml
<plugin>
    <groupId>net.jakobarndt.bpmnbacklink</groupId>
    <artifactId>bpmn-backlink-maven-plugin</artifactId>
    <version>0.2.0</version>
    <executions>
        <execution>
            <id>backlink-update</id>
            <phase>process-sources</phase>
            <goals><goal>update</goal></goals>
        </execution>
        <execution>
            <id>backlink-check</id>
            <phase>verify</phase>
            <goals><goal>check</goal></goals>
        </execution>
    </executions>
</plugin>
```

## Quickstart (Gradle)

Apply the plugin and add the annotation dependency — `bpmnBacklinkUpdate` then runs
automatically before `compileJava` (and `compileKotlin`, kapt and KSP in Kotlin modules),
and `bpmnBacklinkCheck` is attached to `check`. Kotlin delegates are supported out of
the box; see the [Kotlin section of the README](https://github.com/jjarndt/bpmn-backlink#kotlin):

```kotlin
plugins {
    java
    id("net.jakobarndt.bpmnbacklink") version "0.2.0"
}

dependencies {
    implementation("net.jakobarndt.bpmnbacklink:bpmn-backlink-annotation:0.2.0")
}
```

Full documentation — configuration parameters, scope, and goals — lives in the
[README on GitHub](https://github.com/jjarndt/bpmn-backlink#readme).

## License

Licensed under the Apache License, Version 2.0.
