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

import java.nio.file.Path;
import java.util.List;

/**
 * A class, interface or object declared in a scanned source file, with what is
 * needed to decide across files whether it is a delegate.
 *
 * <p>Delegates often inherit {@code JavaDelegate} through a base class of the
 * project itself ({@code class ReserveStock : LoggingDelegate()}), so a single
 * file cannot tell; {@link DelegateScanner} resolves the supertype chains over
 * all declared types.
 *
 * @param delegate the delegate this declaration becomes if it is one
 * @param supertypes the simple names of the declared supertypes
 * @param concrete whether the type can be instantiated (not an interface, not abstract)
 */
public record DeclaredType(DelegateType delegate, List<String> supertypes, boolean concrete) {

    /**
     * @return the simple name of the declared type
     */
    public String simpleName() {
        return delegate.simpleName();
    }
}
