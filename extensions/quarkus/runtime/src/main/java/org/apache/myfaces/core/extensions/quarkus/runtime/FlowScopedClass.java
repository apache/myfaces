/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.apache.myfaces.core.extensions.quarkus.runtime;

import java.io.Serializable;

/**
 * Build time description of a {@link jakarta.faces.flow.FlowScoped} class, captured by the service registering it.
 *
 * @param className the name of the annotated class
 * @param definingDocumentId the defining document id of the flow, empty if not set
 * @param flowId the id of the flow
 */
public record FlowScopedClass(String className, String definingDocumentId, String flowId) implements Serializable
{
}
