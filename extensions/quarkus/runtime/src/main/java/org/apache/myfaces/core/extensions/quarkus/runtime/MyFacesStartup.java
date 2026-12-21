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

import jakarta.faces.model.DataModel;
import org.apache.myfaces.flow.FlowReference;
import org.apache.myfaces.util.lang.ClassUtils;

import java.lang.annotation.Annotation;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Startup actions run by the services which are registered by the MyFaces deployment processor,
 * and the state they publish to the runtime.
 */
public final class MyFacesStartup
{
    public static final Map<Class<? extends Annotation>, Set<Class<?>>> ANNOTATED_CLASSES =
            Collections.synchronizedMap(new LinkedHashMap<>());
    public static final Map<Class<? extends DataModel>, Class<?>> FACES_DATA_MODELS =
            Collections.synchronizedMap(new LinkedHashMap<>());
    public static final Map<Class, FlowReference> FLOW_REFERENCES = new ConcurrentHashMap<>();

    public static final Set<String> TOP_LEVEL_VIEWS = ConcurrentHashMap.newKeySet();

    private MyFacesStartup()
    {
    }

    /**
     * Registers the classes found at build time for each bean defining annotation.
     *
     * @param classNamesByAnnotation annotation class name mapped to the names of the classes carrying it
     */
    @SuppressWarnings("unchecked") //cast to (Class<? extends Annotation>)
    public static void registerAnnotatedClasses(Map<String, Set<String>> classNamesByAnnotation)
    {
        classNamesByAnnotation.forEach((annotationName, classNames) ->
        {
            Class<? extends Annotation> annotation =
                    (Class<? extends Annotation>) ClassUtils.simpleClassForName(annotationName);
            Set<Class<?>> classes = ANNOTATED_CLASSES.computeIfAbsent(annotation, $ -> new HashSet<>());
            for (String className : classNames)
            {
                classes.add(ClassUtils.simpleClassForName(className));
            }
        });
    }

    /**
     * Registers the {@link jakarta.faces.model.FacesDataModel}s found at build time.
     *
     * @param forClassNamesByDataModel data model class name mapped to the name of the class it wraps
     */
    @SuppressWarnings("unchecked") //cast to (Class<? extends DataModel>)
    public static void registerFacesDataModels(Map<String, String> forClassNamesByDataModel)
    {
        forClassNamesByDataModel.forEach((className, forClassName) ->
        {
            Class<? extends DataModel> clazz = ClassUtils.simpleClassForName(className);
            Class<?> forClass = ClassUtils.simpleClassForName(forClassName);

            FACES_DATA_MODELS.put(clazz, forClass);
        });
    }

    /**
     * Registers the flow of each {@link jakarta.faces.flow.FlowScoped} class found at build time.
     *
     * @param flowScopedClasses the flow scoped classes
     */
    public static void registerFlowReferences(List<FlowScopedClass> flowScopedClasses)
    {
        for (FlowScopedClass flowScoped : flowScopedClasses)
        {
            FLOW_REFERENCES.put(ClassUtils.simpleClassForName(flowScoped.className()),
                    new FlowReference(flowScoped.definingDocumentId(), flowScoped.flowId()));
        }
    }

    /**
     * Registers the Facelet views found at build time.
     *
     * @param views the view ids
     */
    public static void registerTopLevelViews(Set<String> views)
    {
        TOP_LEVEL_VIEWS.addAll(views);
    }
}
