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
package org.apache.myfaces.core.extensions.quarkus.deployment;

import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import javax.xml.parsers.DocumentBuilderFactory;

import io.quarkus.bootstrap.classloading.ClassPathElement;
import io.quarkus.bootstrap.classloading.QuarkusClassLoader;
import io.quarkus.paths.PathVisitor;
import jakarta.el.ELResolver;
import jakarta.el.Expression;
import jakarta.el.ValueExpression;
import jakarta.enterprise.inject.Produces;
import jakarta.faces.FactoryFinder;
import jakarta.faces.annotation.View;
import jakarta.faces.application.Application;
import jakarta.faces.application.ProjectStage;
import jakarta.faces.application.ViewHandler;
import jakarta.faces.component.FacesComponent;
import jakarta.faces.component.StateHolder;
import jakarta.faces.component.UIComponent;
import jakarta.faces.component.behavior.Behavior;
import jakarta.faces.component.behavior.FacesBehavior;
import jakarta.faces.context.FacesContext;
import jakarta.faces.convert.Converter;
import jakarta.faces.convert.FacesConverter;
import jakarta.faces.event.ExceptionQueuedEventContext;
import jakarta.faces.event.SystemEvent;
import jakarta.faces.flow.FlowScoped;
import jakarta.faces.flow.builder.FlowDefinition;
import jakarta.faces.lifecycle.ClientWindowScoped;
import jakarta.faces.model.FacesDataModel;
import jakarta.faces.render.ClientBehaviorRenderer;
import jakarta.faces.render.FacesBehaviorRenderer;
import jakarta.faces.render.FacesRenderer;
import jakarta.faces.render.Renderer;
import jakarta.faces.validator.FacesValidator;
import jakarta.faces.validator.Validator;
import jakarta.faces.view.ViewScoped;
import jakarta.faces.view.facelets.ComponentHandler;
import jakarta.faces.view.facelets.ConverterHandler;
import jakarta.faces.view.facelets.FaceletHandler;
import jakarta.faces.view.facelets.MetaRuleset;
import jakarta.faces.view.facelets.TagHandler;
import jakarta.faces.view.facelets.ValidatorHandler;
import jakarta.faces.webapp.FacesServlet;
import jakarta.inject.Named;
import jakarta.servlet.MultipartConfigElement;

import org.apache.el.ExpressionFactoryImpl;
import org.apache.myfaces.application.ApplicationImplEventManager;
import org.apache.myfaces.application.viewstate.StateUtils;
import org.apache.myfaces.cdi.FacesApplicationArtifactHolder;
import org.apache.myfaces.cdi.FacesArtifactProducer;
import org.apache.myfaces.cdi.FacesScoped;
import org.apache.myfaces.cdi.PhaseEventBroadcasterPhaseListener;
import org.apache.myfaces.cdi.clientwindow.ClientWindowScopeContextualStorageHolder;
import org.apache.myfaces.cdi.config.FacesConfigBeanHolder;
import org.apache.myfaces.cdi.model.FacesDataModelManager;
import org.apache.myfaces.cdi.util.BeanEntry;
import org.apache.myfaces.cdi.view.ViewScopeContextualStorageHolder;
import org.apache.myfaces.cdi.view.ViewScopeEventListenerBridge;
import org.apache.myfaces.cdi.view.ViewTransientScoped;
import org.apache.myfaces.config.FacesConfigurator;
import org.apache.myfaces.config.annotation.CdiAnnotationProviderExtension;
import org.apache.myfaces.config.element.NamedEvent;
import org.apache.myfaces.config.webparameters.MyfacesConfig;
import org.apache.myfaces.core.api.shared.lang.PropertyDescriptorUtils;
import org.apache.myfaces.core.extensions.quarkus.runtime.FlowScopedClass;
import org.apache.myfaces.core.extensions.quarkus.runtime.MyFacesStartup;
import org.apache.myfaces.core.extensions.quarkus.runtime.QuarkusFacesInitializer;
import org.apache.myfaces.core.extensions.quarkus.runtime.exception.QuarkusExceptionHandlerFactory;
import org.apache.myfaces.core.extensions.quarkus.runtime.scopes.QuarkusClientWindowScopedContext;
import org.apache.myfaces.core.extensions.quarkus.runtime.scopes.QuarkusFacesScopeContext;
import org.apache.myfaces.core.extensions.quarkus.runtime.scopes.QuarkusFlowScopedContext;
import org.apache.myfaces.core.extensions.quarkus.runtime.scopes.QuarkusViewScopeContext;
import org.apache.myfaces.core.extensions.quarkus.runtime.scopes.QuarkusViewTransientScopeContext;
import org.apache.myfaces.core.extensions.quarkus.runtime.spi.QuarkusFactoryFinderProvider;
import org.apache.myfaces.core.extensions.quarkus.runtime.spi.QuarkusInjectionProvider;
import org.apache.myfaces.el.DefaultELResolverBuilder;
import org.apache.myfaces.el.resolver.LambdaBeanELResolver;
import org.apache.myfaces.flow.cdi.FlowScopeContextualStorageHolder;
import org.apache.myfaces.push.cdi.WebsocketChannelTokenBuilder;
import org.apache.myfaces.push.cdi.WebsocketScopeManager;
import org.apache.myfaces.push.cdi.WebsocketSessionManager;
import org.apache.myfaces.renderkit.ErrorPageWriter;
import org.apache.myfaces.spi.FactoryFinderProviderFactory;
import org.apache.myfaces.spi.impl.DefaultWebConfigProviderFactory;
import org.apache.myfaces.util.ExternalContextUtils;
import org.apache.myfaces.util.WebXmlParser;
import org.apache.myfaces.util.lang.ClassUtils;
import org.apache.myfaces.util.lang.ThreadsafeXorShiftRandom;
import org.apache.myfaces.view.ViewScopeProxyMap;
import org.apache.myfaces.view.facelets.compiler.SAXCompiler;
import org.apache.myfaces.view.facelets.compiler.TagLibraryConfig;
import org.apache.myfaces.view.facelets.component.RepeatStatus;
import org.apache.myfaces.view.facelets.tag.LambdaMetadataTargetImpl;
import org.apache.myfaces.view.facelets.tag.MethodRule;
import org.apache.myfaces.view.facelets.tag.faces.ComponentSupport;
import org.apache.myfaces.view.facelets.tag.faces.FaceletState;
import org.apache.myfaces.view.facelets.tag.jstl.fn.JstlFunction;
import org.apache.myfaces.webapp.FacesInitializerImpl;
import org.apache.myfaces.webapp.MyFacesContainerInitializer;
import org.apache.myfaces.webapp.StartupServletContextListener;
import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.config.ConfigProvider;
import org.jboss.jandex.AnnotationInstance;
import org.jboss.jandex.AnnotationTarget;
import org.jboss.jandex.AnnotationValue;
import org.jboss.jandex.ClassInfo;
import org.jboss.jandex.DotName;
import org.jboss.jandex.FieldInfo;
import org.jboss.jandex.MethodInfo;
import org.jboss.jandex.Type;
import org.jboss.metadata.web.spec.ServletMetaData;
import org.jboss.metadata.web.spec.WebMetaData;

import io.quarkus.arc.deployment.AdditionalBeanBuildItem;
import io.quarkus.arc.deployment.BeanDefiningAnnotationBuildItem;
import io.quarkus.arc.deployment.BeanRegistrationPhaseBuildItem;
import io.quarkus.arc.deployment.ContextRegistrationPhaseBuildItem;
import io.quarkus.arc.runtime.BeanContainer;
import io.quarkus.core.Phase;
import io.quarkus.core.deployment.service.ServiceRegistrar;
import io.quarkus.deployment.IsDevelopment;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.AdditionalApplicationArchiveMarkerBuildItem;
import io.quarkus.deployment.builditem.CombinedIndexBuildItem;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.HotDeploymentWatchedFileBuildItem;
import io.quarkus.deployment.builditem.nativeimage.NativeImageResourceBuildItem;
import io.quarkus.deployment.builditem.nativeimage.NativeImageResourceBundleBuildItem;
import io.quarkus.deployment.builditem.nativeimage.ReflectiveClassBuildItem;
import io.quarkus.deployment.builditem.nativeimage.RuntimeInitializedClassBuildItem;
import io.quarkus.runtime.LaunchMode;
import io.quarkus.runtime.configuration.ConfigUtils;
import io.quarkus.undertow.deployment.ListenerBuildItem;
import io.quarkus.undertow.deployment.ServletBuildItem;
import io.quarkus.undertow.deployment.ServletInitParamBuildItem;
import io.quarkus.undertow.deployment.WebMetadataBuildItem;

class MyFacesProcessor
{

    private static final Class<?>[] BEAN_CLASSES =
    {
            CdiAnnotationProviderExtension.class,
            ClientWindowScopeContextualStorageHolder.class,
            FacesApplicationArtifactHolder.class,
            FacesArtifactProducer.class,
            FacesConfigBeanHolder.class,
            FacesDataModelManager.class,
            FlowScopeContextualStorageHolder.class,
            PhaseEventBroadcasterPhaseListener.PhaseEventBroadcaster.class,
            ViewScopeContextualStorageHolder.class,
            ViewScopeEventListenerBridge.class,
            WebsocketChannelTokenBuilder.class,
            WebsocketScopeManager.ApplicationScope.class,
            WebsocketScopeManager.SessionScope.class,
            WebsocketScopeManager.ViewScope.class,
            WebsocketScopeManager.class,
            WebsocketSessionManager.class,
    };

    private static final String[] BEAN_DEFINING_ANNOTATION_CLASSES =
    {
            Named.class.getName(),
            FacesComponent.class.getName(),
            FacesBehavior.class.getName(),
            FacesConverter.class.getName(),
            FacesValidator.class.getName(),
            FacesRenderer.class.getName(),
            NamedEvent.class.getName(),
            FacesBehaviorRenderer.class.getName(),
            FaceletHandler.class.getName(),
            FlowDefinition.class.getName(),
            View.class.getName()
    };

    private static final String[] FACTORIES =
    {
        FactoryFinder.APPLICATION_FACTORY,
        FactoryFinder.EXCEPTION_HANDLER_FACTORY,
        FactoryFinder.EXTERNAL_CONTEXT_FACTORY,
        FactoryFinder.FACES_CONTEXT_FACTORY,
        FactoryFinder.LIFECYCLE_FACTORY,
        FactoryFinder.PARTIAL_VIEW_CONTEXT_FACTORY,
        FactoryFinder.RENDER_KIT_FACTORY,
        FactoryFinder.TAG_HANDLER_DELEGATE_FACTORY,
        FactoryFinder.VIEW_DECLARATION_LANGUAGE_FACTORY,
        FactoryFinder.VISIT_CONTEXT_FACTORY,
        FactoryFinder.FACELET_CACHE_FACTORY,
        FactoryFinder.FLASH_FACTORY,
        FactoryFinder.FLOW_HANDLER_FACTORY,
        FactoryFinder.CLIENT_WINDOW_FACTORY,
        FactoryFinder.SEARCH_EXPRESSION_CONTEXT_FACTORY,
        FactoryFinder.FACES_SERVLET_FACTORY,
        QuarkusExceptionHandlerFactory.class.getName()
    };

    @BuildStep
    void buildFeature(BuildProducer<FeatureBuildItem> feature)
    {
        feature.produce(new FeatureBuildItem("myfaces"));
    }

    @BuildStep
    void buildServlet(WebMetadataBuildItem  webMetaDataBuildItem,
                      BuildProducer<ServletBuildItem> servlet,
                      BuildProducer<ListenerBuildItem> listener)
    {
        WebMetaData webMetaData = webMetaDataBuildItem.getWebMetaData();

        boolean extensionlessViews = false;

        if (webMetaData.getContextParams() != null)
        {
            extensionlessViews = webMetaData.getContextParams().stream().anyMatch(p ->
                    FacesServlet.AUTOMATIC_EXTENSIONLESS_MAPPING_PARAM_NAME.equals(p.getParamName())
                            && "true".equals(p.getParamValue()));
        }

        // handle jakarta.faces.AUTOMATIC_EXTENSIONLESS_MAPPING
        Set<String> extensionlessViewMappings = extensionlessViews
                ? findTopLevelViews().stream()
                    .map(view -> view.replace(ViewHandler.DEFAULT_FACELETS_SUFFIX, ""))
                    .collect(Collectors.toSet())
                : Collections.emptySet();

        ServletMetaData facesServlet;

        // try to find already registered FacesServlet
        if (webMetaData.getServlets() == null)
        {
            facesServlet = null;
        }
        else
        {
            facesServlet = webMetaData.getServlets().stream()
                    .filter(servletMeta -> FacesServlet.class.getName().equals(servletMeta.getServletClass()))
                    .findFirst()
                    .orElse(null);
        }

        ServletBuildItem.Builder builder;
        if (facesServlet == null)
        {
            // add a default "Faces Servlet"
            builder = ServletBuildItem.builder("Faces Servlet", FacesServlet.class.getName())
                    .setMultipartConfig(new MultipartConfigElement(""))
                    .addMapping("*.xhtml");

            if (!extensionlessViewMappings.isEmpty())
            {
                extensionlessViewMappings.forEach(builder::addMapping);
            }

            servlet.produce(builder.build());
        }
        else if (!extensionlessViewMappings.isEmpty())
        {
            // in case when there are extensionless views enabled, we have added mappings for it
            // this is currently only possible by re-register the FacesServlet
            // https://github.com/quarkusio/quarkus/issues/49705
            builder = createServletBuilderFromMetaData(webMetaData, facesServlet);

            extensionlessViewMappings.forEach(builder::addMapping);

            servlet.produce(builder.build());
        }

        // sometimes Quarkus doesn't scan web-fragments?! lets add it manually
        listener.produce(new ListenerBuildItem(StartupServletContextListener.class.getName()));
    }

    @BuildStep
    void buildCdiBeans(BuildProducer<AdditionalBeanBuildItem> additionalBean,
            BuildProducer<BeanDefiningAnnotationBuildItem> beanDefiningAnnotation)
    {
        for (Class<?> clazz : BEAN_CLASSES)
        {
            additionalBean.produce(AdditionalBeanBuildItem.unremovableOf(clazz));
        }

        for (String clazz : BEAN_DEFINING_ANNOTATION_CLASSES)
        {
            beanDefiningAnnotation.produce(new BeanDefiningAnnotationBuildItem(DotName.createSimple(clazz)));
        }

    }

    @BuildStep
    ContextRegistrationPhaseBuildItem.ContextConfiguratorBuildItem registerViewScopedContext(
            ContextRegistrationPhaseBuildItem phase)
    {
            return new ContextRegistrationPhaseBuildItem.ContextConfiguratorBuildItem(
                    phase.getContext()
                            .configure(ViewScoped.class)
                            .normal()
                            .contextClass(QuarkusViewScopeContext.class));
    }

    @BuildStep
    ContextRegistrationPhaseBuildItem.ContextConfiguratorBuildItem registerFacesScopedContext(
            ContextRegistrationPhaseBuildItem phase)
    {
            return new ContextRegistrationPhaseBuildItem.ContextConfiguratorBuildItem(
                    phase.getContext()
                            .configure(FacesScoped.class)
                            .normal()
                            .contextClass(QuarkusFacesScopeContext.class));
    }
 
    @BuildStep
    ContextRegistrationPhaseBuildItem.ContextConfiguratorBuildItem registerViewTransientScopedContext(
            ContextRegistrationPhaseBuildItem phase)
    {
            return new ContextRegistrationPhaseBuildItem.ContextConfiguratorBuildItem(
                    phase.getContext()
                            .configure(ViewTransientScoped.class)
                            .normal()
                            .contextClass(QuarkusViewTransientScopeContext.class));
    }

    @BuildStep
    ContextRegistrationPhaseBuildItem.ContextConfiguratorBuildItem registerFlowScopedContext(
            ContextRegistrationPhaseBuildItem phase)
    {
            return new ContextRegistrationPhaseBuildItem.ContextConfiguratorBuildItem(
                    phase.getContext()
                            .configure(FlowScoped.class)
                            .normal()
                            .contextClass(QuarkusFlowScopedContext.class));
    }

    @BuildStep
    ContextRegistrationPhaseBuildItem.ContextConfiguratorBuildItem registerClientWindowScopedContext(
            ContextRegistrationPhaseBuildItem phase)
    {
        return new ContextRegistrationPhaseBuildItem.ContextConfiguratorBuildItem(
                phase.getContext()
                        .configure(ClientWindowScoped.class)
                        .normal()
                        .contextClass(QuarkusClientWindowScopedContext.class));
    }

    @BuildStep
    void buildInitParams(BuildProducer<ServletInitParamBuildItem> initParam)
    {
        initParam.produce(new ServletInitParamBuildItem(
                MyfacesConfig.INJECTION_PROVIDER, QuarkusInjectionProvider.class.getName()));
        initParam.produce(new ServletInitParamBuildItem(
                MyfacesConfig.FACES_INITIALIZER, QuarkusFacesInitializer.class.getName()));
    }

    @BuildStep
    void buildRecommendedInitParams(BuildProducer<ServletInitParamBuildItem> initParam)
    {
        // user config
        Config config = ConfigProvider.getConfig();
        String projectStage = resolveProjectStage(config);
        initParam.produce(new ServletInitParamBuildItem(ProjectStage.PROJECT_STAGE_PARAM_NAME, projectStage));
    }

    /*
     * The services below publish state which is read while MyFaces starts. MyFaces starts when Undertow deploys, which
     * requires the bean container. Services have no implicit order, so they must explicitly run before it.
     */

    @BuildStep
    void buildAnnotationProviderIntegration(ServiceRegistrar reg, CombinedIndexBuildItem combinedIndex)
    {
        Map<String, Set<String>> collected = new HashMap<>();
        for (String clazz : BEAN_DEFINING_ANNOTATION_CLASSES)
        {
            combinedIndex.getIndex()
                    .getAnnotations(DotName.createSimple(clazz))
                    .forEach(annotation ->
                    {
                        if (annotation.target().kind() == AnnotationTarget.Kind.CLASS)
                        {
                            collected.computeIfAbsent(annotation.name().toString(), $ -> new HashSet<>())
                                    .add(annotation.target().asClass().name().toString());
                        }
                    });
        }
        if (collected.isEmpty())
        {
            return;
        }

        collected.replaceAll((annotation, classNames) -> Set.copyOf(classNames));
        Map<String, Set<String>> annotatedClasses = Map.copyOf(collected);
        reg.forService("org.apache.myfaces.annotated-classes")
                .atPhase(Phase.STATIC_INIT)
                .before(BeanContainer.class)
                .onStart(ctx -> MyFacesStartup.registerAnnotatedClasses(annotatedClasses));
    }

    private String resolveProjectStage(Config config)
    {
        Optional<String> projectStage = config.getOptionalValue(ProjectStage.PROJECT_STAGE_PARAM_NAME,
                String.class);
        if (projectStage.isEmpty())
        {
            projectStage = Optional.of(ProjectStage.Production.name());
            if (ConfigUtils.getProfiles().contains(LaunchMode.DEVELOPMENT.getDefaultProfile()))
            {
                projectStage = Optional.of(ProjectStage.Development.name());
            }
            else if (ConfigUtils.getProfiles().contains(LaunchMode.TEST.getDefaultProfile()))
            {
                projectStage = Optional.of(ProjectStage.SystemTest.name());
            }
        }
        return projectStage.orElse(ProjectStage.Production.name());
    }

    @BuildStep
    void buildMangedPropertyProducers(BeanRegistrationPhaseBuildItem beanRegistrationPhase,
            BuildProducer<BeanRegistrationPhaseBuildItem.BeanConfiguratorBuildItem> beanConfigurators)
    {
        ManagedPropertyBuildStep.build(beanRegistrationPhase, beanConfigurators);
    }

    @BuildStep
    void buildFacesDataModels(ServiceRegistrar reg, CombinedIndexBuildItem combinedIndex)
    {
        Map<String, String> collected = new HashMap<>();
        for (AnnotationInstance ai : combinedIndex.getIndex()
                .getAnnotations(DotName.createSimple(FacesDataModel.class.getName())))
        {
            AnnotationValue forClass = ai.value("forClass");
            if (forClass != null)
            {
                collected.put(ai.target().asClass().name().toString(), forClass.asClass().name().toString());
            }
        }
        if (collected.isEmpty())
        {
            return;
        }

        Map<String, String> dataModels = Map.copyOf(collected);
        reg.forService("org.apache.myfaces.faces-data-models")
                .atPhase(Phase.STATIC_INIT)
                .before(BeanContainer.class)
                .onStart(ctx -> MyFacesStartup.registerFacesDataModels(dataModels));
    }

    @BuildStep
    void buildFlowScopedMapping(ServiceRegistrar reg, CombinedIndexBuildItem combinedIndex)
    {
        List<FlowScopedClass> collected = new ArrayList<>();
        for (AnnotationInstance ai : combinedIndex.getIndex()
                .getAnnotations(DotName.createSimple(FlowScoped.class.getName())))
        {
            AnnotationValue flowId = ai.value("value");
            if (flowId != null && flowId.asString() != null)
            {
                AnnotationValue definingDocumentId = ai.value("definingDocumentId");
                collected.add(new FlowScopedClass(ai.target().asClass().name().toString(),
                        definingDocumentId == null ? "" : definingDocumentId.asString(),
                        flowId.asString()));
            }
        }
        if (collected.isEmpty())
        {
            return;
        }

        List<FlowScopedClass> flowScopedClasses = List.copyOf(collected);
        reg.forService("org.apache.myfaces.flow-references")
                .atPhase(Phase.STATIC_INIT)
                .before(BeanContainer.class)
                .onStart(ctx -> MyFacesStartup.registerFlowReferences(flowScopedClasses));
    }

    @BuildStep
    void collectTopLevelViews(ServiceRegistrar reg)
    {
        Set<String> views = Set.copyOf(findTopLevelViews());
        if (views.isEmpty())
        {
            return;
        }

        reg.forService("org.apache.myfaces.top-level-views")
                .atPhase(Phase.STATIC_INIT)
                .before(BeanContainer.class)
                .onStart(ctx -> MyFacesStartup.registerTopLevelViews(views));
    }

    Set<String> findTopLevelViews()
    {
        // NOTE: despite the name, this returns ALL Facelet views (including views in sub-folders),
        // as AUTOMATIC_EXTENSIONLESS_MAPPING requires an exact mapping for every view.
        Set<String> topLevelViews = new HashSet<>();
        visitRuntimeMetaInfResources(visit ->
        {
            if (Files.isDirectory(visit.getPath()))
            {
                // we must not stopWalking() here: PathVisit#stopWalking() aborts the whole tree walk,
                // not just the current sub-tree, which would randomly drop views depending on the
                // (non-deterministic) visit order. We instead filter per-file below.
                return;
            }

            // only .xhtml
            if (!visit.getRelativePath().endsWith(".xhtml"))
            {
                return;
            }

            String viewId = "/" + visit.getRelativePath()
                    .replace("META-INF/resources/", "");

            // skip infrastructure folders and JSF resources (e.g. composite components),
            // which must never be registered as navigable views
            if (viewId.startsWith("/META-INF/")
                    || viewId.startsWith("/WEB-INF/")
                    || viewId.startsWith("/resources/"))
            {
                return;
            }

            topLevelViews.add(viewId);
        });
        return topLevelViews;
    }

    @BuildStep
    void produceApplicationArchiveMarker(
            BuildProducer<AdditionalApplicationArchiveMarkerBuildItem> additionalArchiveMarkers)
    {
        additionalArchiveMarkers.produce(new AdditionalApplicationArchiveMarkerBuildItem("jakarta/faces/component"));
        additionalArchiveMarkers.produce(new AdditionalApplicationArchiveMarkerBuildItem("org/apache/myfaces/view"));
    }

    @BuildStep
    void registerForLimitedReflection(BuildProducer<ReflectiveClassBuildItem> reflectiveClass,
            CombinedIndexBuildItem combinedIndex)
    {
        List<String> classNames = new ArrayList<>();

        classNames.addAll(collectSubclasses(combinedIndex, Renderer.class.getName()));
        classNames.addAll(collectSubclasses(combinedIndex, ClientBehaviorRenderer.class.getName()));
        classNames.addAll(collectSubclasses(combinedIndex, SystemEvent.class.getName()));
        classNames.addAll(collectSubclasses(combinedIndex, FacesContext.class.getName()));
        classNames.addAll(collectSubclasses(combinedIndex, Application.class.getName()));
        classNames.addAll(collectImplementors(combinedIndex, StateHolder.class.getName()));

        // Web.xml parsing
        classNames.addAll(collectSubclasses(combinedIndex, DocumentBuilderFactory.class.getName()));
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncLocalPart");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncNot");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncBoolean");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncCeiling");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncConcat");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncContains");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncCount");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncCurrent");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncDoclocation");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncExtElementAvailable");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncExtFunction");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncExtFunctionAvailable");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncFalse");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncFloor");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncGenerateId");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncHere");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncId");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncLang");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncLast");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncLocalPart");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncNamespace");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncNormalizeSpace");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncNot");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncNumber");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncPosition");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncQname");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncRound");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncStartsWith");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncString");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncStringLength");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncSubstring");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncSubstringAfter");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncSubstringBefore");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncSum");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncSystemProperty");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncTranslate");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncTrue");
        classNames.add("com.sun.org.apache.xpath.internal.functions.FuncUnparsedEntityURI");
        classNames.add("com.sun.org.apache.xerces.internal.jaxp.SAXParserFactoryImpl");

        for (String factory : FACTORIES)
        {
            classNames.addAll(collectSubclasses(combinedIndex, factory));
        }

        List<Class<?>> classes = new ArrayList<>(Arrays.asList(ApplicationImplEventManager.class,
                DefaultWebConfigProviderFactory.class,
                ErrorPageWriter.class,
                MyFacesContainerInitializer.class,
                ExceptionQueuedEventContext.class,
                FacesConfigurator.class,
                FacesInitializerImpl.class,
                TagLibraryConfig.class,
                SAXCompiler.class,
                StateUtils.class,
                ExpressionFactoryImpl.class));

        reflectiveClass.produce(
                ReflectiveClassBuildItem.builder(classNames.toArray(new String[0])).build());
        reflectiveClass.produce(
                ReflectiveClassBuildItem.builder(classes.toArray(new Class[0])).build());
    }

    @BuildStep
    void registerForMethodReflection(BuildProducer<ReflectiveClassBuildItem> reflectiveClass,
                               CombinedIndexBuildItem combinedIndex)
    {
        List<String> classNames = new ArrayList<>();
        List<Class<?>> classes = new ArrayList<>();

        // Java Core
        classNames.add("java.util.Collections$EmptySet");
        // JDK internal collections returned by List.of(), Set.of(), Map.of(), Stream.toList(), Arrays.asList(), ...
        // They are not in the Jandex index, so collectImplementors() below does not find them, and
        // EL method calls such as #{bean.items.size()} fail in native with MethodNotFoundException
        classNames.addAll(Arrays.asList(
                "java.util.ImmutableCollections$List12",
                "java.util.ImmutableCollections$ListN",
                "java.util.ImmutableCollections$SubList",
                "java.util.ImmutableCollections$Set12",
                "java.util.ImmutableCollections$SetN",
                "java.util.ImmutableCollections$Map1",
                "java.util.ImmutableCollections$MapN",
                "java.util.KeyValueHolder",
                "java.util.Arrays$ArrayList",
                "java.util.Collections$EmptyList",
                "java.util.Collections$EmptyMap",
                "java.util.Collections$SingletonList",
                "java.util.Collections$SingletonSet",
                "java.util.Collections$SingletonMap",
                "java.util.Collections$UnmodifiableCollection",
                "java.util.Collections$UnmodifiableList",
                "java.util.Collections$UnmodifiableRandomAccessList",
                "java.util.Collections$UnmodifiableSet",
                "java.util.Collections$UnmodifiableSortedSet",
                "java.util.Collections$UnmodifiableMap",
                "java.util.Collections$UnmodifiableSortedMap",
                // those classes are not public, so EL looks the method up on their public supertypes
                "java.util.ImmutableCollections$AbstractImmutableCollection",
                "java.util.ImmutableCollections$AbstractImmutableList",
                "java.util.ImmutableCollections$AbstractImmutableSet",
                "java.util.ImmutableCollections$AbstractImmutableMap",
                java.util.List.class.getName(),
                java.util.Set.class.getName(),
                java.util.SortedSet.class.getName(),
                java.util.Map.class.getName(),
                java.util.SortedMap.class.getName(),
                java.util.AbstractCollection.class.getName(),
                java.util.AbstractList.class.getName(),
                java.util.AbstractSet.class.getName(),
                java.util.AbstractMap.class.getName()));
        classNames.addAll(collectImplementors(combinedIndex, java.util.Collection.class.getName()));
        classNames.addAll(collectImplementors(combinedIndex, java.time.temporal.TemporalAccessor.class.getName()));
        classNames.addAll(collectImplementors(combinedIndex, java.util.Map.Entry.class.getName()));
        classNames.addAll(collectSubclasses(combinedIndex, java.lang.Number.class.getName()));
        classNames.add(java.lang.Iterable.class.getName());
        classNames.add(java.lang.String.class.getName());
        classNames.add(java.lang.StringBuffer.class.getName());
        classNames.add(java.lang.Throwable.class.getName());
        classNames.add(java.util.Calendar.class.getName());
        classNames.add(java.util.Date.class.getName());

        // Jakarta Faces
        classNames.add("jakarta.faces._FactoryFinderProviderFactory");
        classNames.add("jakarta.faces.component._AttachedStateWrapper");
        classNames.add("jakarta.faces.component._AttachedDeltaWrapper");
        classNames.add("jakarta.faces.component._DeltaStateHelper");
        classNames.add("jakarta.faces.component._DeltaStateHelper$InternalMap");
        classNames.add("jakarta.faces.context._MyFacesExternalContextHelper");
        classNames.add("jakarta.validation.Validation");
        classNames.add("jakarta.validation.groups.Default");
        classNames.add(jakarta.faces.view.Location.class.getName());
        // web.xml org.omnifaces.COMBINED_RESOURCE_HANDLER_DISABLED reads #{facesContext.application.projectStage};
        // the application is wrapped, and the getter is declared on ApplicationWrapper
        classNames.add(jakarta.faces.application.ApplicationWrapper.class.getName());
        classNames.addAll(collectImplementors(combinedIndex, Behavior.class.getName()));
        classNames.addAll(collectImplementors(combinedIndex, Converter.class.getName()));
        classNames.addAll(collectImplementors(combinedIndex, Validator.class.getName()));
        classNames.addAll(collectSubclasses(combinedIndex, ComponentHandler.class.getName()));
        classNames.addAll(collectSubclasses(combinedIndex, ConverterHandler.class.getName()));
        classNames.addAll(collectSubclasses(combinedIndex, ELResolver.class.getName()));
        classNames.addAll(collectSubclasses(combinedIndex, Expression.class.getName()));
        classNames.addAll(collectSubclasses(combinedIndex, MetaRuleset.class.getName()));
        classNames.addAll(collectSubclasses(combinedIndex, MethodRule.class.getName()));
        classNames.addAll(collectSubclasses(combinedIndex, TagHandler.class.getName()));
        classNames.addAll(collectSubclasses(combinedIndex, UIComponent.class.getName()));
        classNames.addAll(collectSubclasses(combinedIndex, ValidatorHandler.class.getName()));
        classNames.addAll(collectSubclasses(combinedIndex, ValueExpression.class.getName()));

        // Register CDI produced servlet objects for EL #{session} and #{request}
        classes.addAll(Arrays.asList(
                jakarta.servlet.http.Cookie.class,
                io.undertow.servlet.spec.HttpServletRequestImpl.class,
                io.undertow.servlet.spec.HttpServletResponseImpl.class,
                io.undertow.servlet.spec.HttpSessionImpl.class));
        // #{request.userPrincipal.name}: Principal implementations from Quarkus Security (QuarkusPrincipal, OIDC, ...)
        classNames.addAll(collectImplementors(combinedIndex, java.security.Principal.class.getName()));

        // MyFaces
        classes.addAll(Arrays.asList(
                BeanEntry.class,
                ClassUtils.class,
                ComponentSupport.class,
                DefaultELResolverBuilder.class,
                ExternalContextUtils.class,
                FaceletState.class,
                FacesInitializerImpl.class,
                FactoryFinderProviderFactory.class,
                JstlFunction.class,
                QuarkusFactoryFinderProvider.class,
                RepeatStatus.class,
                ViewScopeProxyMap.class));

        reflectiveClass.produce(
                ReflectiveClassBuildItem.builder(classNames.toArray(new String[0]))
                        .methods().fields().serialization().build());
        reflectiveClass.produce(
                ReflectiveClassBuildItem.builder(classes.toArray(new Class[0]))
                        .methods().fields().serialization().build());
    }

    @BuildStep()
    void registerErrorPageClassesForReflection(BuildProducer<ReflectiveClassBuildItem> reflectiveClass,
            CombinedIndexBuildItem combinedIndex)
    {
        final Set<String> classNames = new HashSet<>();
        classNames.add(jakarta.faces.application.ViewExpiredException.class.getName());

        Map<String, String> errorPages = WebXmlParser.getErrorPages(null);
        for (String key : errorPages.keySet())
        {
            if (key != null)
            {
                classNames.add(key);
            }
        }

        reflectiveClass.produce(ReflectiveClassBuildItem.builder(classNames.toArray(new String[0]))
                        .methods(true).fields(true).build());
    }

    @BuildStep
    void substrateResourceBuildItems(BuildProducer<NativeImageResourceBuildItem> nativeImageResourceProducer,
                                     BuildProducer<NativeImageResourceBundleBuildItem> resourceBundleBuildItem)
    {
        nativeImageResourceProducer.produce(new NativeImageResourceBuildItem(
                "META-INF/rsc/myfaces-dev-error.xml",
                "META-INF/rsc/myfaces-dev-debug.xml",
                "META-INF/rsc/myfaces-dev-error-include.xhtml",
                "META-INF/services/jakarta.servlet.ServletContainerInitializer",
                "META-INF/web-fragment.xml",
                "META-INF/web.xml",
                "META-INF/standard-faces-config.xml",
                "META-INF/resources/org/apache/myfaces/windowId/windowhandler.html",
                "org/apache/myfaces/resource/default.dtd",
                "org/apache/myfaces/resource/datatypes.dtd",
                "org/apache/myfaces/resource/facelet-taglib_1_0.dtd",
                "org/apache/myfaces/resource/javaee_5.xsd",
                "org/apache/myfaces/resource/jakartaee_9.xsd",
                "org/apache/myfaces/resource/jakartaee_10.xsd",
                "org/apache/myfaces/resource/jakartaee_11.xsd",
                "org/apache/myfaces/resource/web-facelettaglibrary_2_0.xsd",
                "org/apache/myfaces/resource/web-facelettaglibrary_4_1.xsd",
                "org/apache/myfaces/resource/XMLSchema.dtd",
                "org/apache/myfaces/resource/facesconfig_1_0.dtd",
                "org/apache/myfaces/resource/web-facesconfig_1_0.dtd",
                "org/apache/myfaces/resource/web-facesconfig_1_1.dtd",
                "org/apache/myfaces/resource/web-facesconfig_1_2.xsd",
                "org/apache/myfaces/resource/web-facesconfig_2_0.xsd",
                "org/apache/myfaces/resource/web-facesconfig_2_1.xsd",
                "org/apache/myfaces/resource/web-facesconfig_2_2.xsd",
                "org/apache/myfaces/resource/web-facesconfig_2_3.xsd",
                "org/apache/myfaces/resource/web-facesconfig_3_0.xsd",
                "org/apache/myfaces/resource/web-facesconfig_4_0.xsd",
                "org/apache/myfaces/resource/web-facesconfig_4_1.dtd",
                "org/apache/myfaces/resource/web-facesconfig_5_0.xsd",
                "org/apache/myfaces/resource/xml.xsd"));

        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.faces.Messages"));
        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.faces.Messages_ar"));
        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.faces.Messages_ca"));
        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.faces.Messages_cs"));
        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.faces.Messages_de"));
        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.faces.Messages_en"));
        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.faces.Messages_es"));
        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.faces.Messages_fr"));
        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.faces.Messages_it"));
        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.faces.Messages_ja"));
        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.faces.Messages_mt"));
        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.faces.Messages_nl"));
        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.faces.Messages_pl"));
        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.faces.Messages_pt"));
        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.faces.Messages_ru"));
        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.faces.Messages_sk"));
        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.faces.Messages_uk"));
        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.faces.Messages_zh_CN"));
        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.faces.Messages_zh_HK"));
        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.faces.Messages_zh_TW"));
        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.el.PrivateMessages"));
        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.el.LocalStrings"));
        resourceBundleBuildItem.produce(new NativeImageResourceBundleBuildItem("jakarta.servlet.LocalStrings"));
    }

    public List<String> collectSubclasses(CombinedIndexBuildItem combinedIndex, String className)
    {
        List<String> classes = combinedIndex.getIndex()
                .getAllKnownSubclasses(DotName.createSimple(className))
                .stream()
                .map(ClassInfo::toString)
                .collect(Collectors.toList());
        classes.add(className);
        return classes;
    }

    public List<String> collectImplementors(CombinedIndexBuildItem combinedIndex, String className)
    {
        List<String> classes = combinedIndex.getIndex()
                .getAllKnownImplementations(DotName.createSimple(className))
                .stream()
                .map(ClassInfo::toString)
                .collect(Collectors.toList());
        classes.add(className);
        return classes;
    }


    @BuildStep
    void registerWebappClassesForReflection(BuildProducer<ReflectiveClassBuildItem> reflectiveClass,
            CombinedIndexBuildItem combinedIndex)
    {
        List<ClassInfo> types = new ArrayList<>();
        List<String> typeNames = new ArrayList<>();

        DotName produces = DotName.createSimple(Produces.class.getName());

        // loop all @Named beans and @Produces
        for (AnnotationInstance ai :
                combinedIndex.getIndex().getAnnotations(DotName.createSimple(Named.class.getName())))
        {
            if (ai.target().kind() == AnnotationTarget.Kind.CLASS)
            {
                types.add(ai.target().asClass());
            }
            else if (ai.target().kind() == AnnotationTarget.Kind.FIELD)
            {
                if (ai.target().asField().annotation(produces) != null)
                {
                    try
                    {
                        types.add(ai.target().asField().asClass());
                    }
                    catch (Exception e)
                    {
                        try
                        {
                            // extract the class name via the toString()... there is no other way?
                            String className = ai.target().asField().toString();
                            className = className.substring(0, className.indexOf("<"));

                            ClassInfo ci = combinedIndex.getIndex().getClassByName(DotName.createSimple(className));
                            if (ci == null)
                            {
                                //try to add the name
                                typeNames.add(className);
                            }
                            else
                            {
                                types.add(ci);
                            }
                        }
                        catch (Exception e1)
                        {
                            // no class, also no generic type -> ignore
                        }
                    }
                }
            }
            else if (ai.target().kind() == AnnotationTarget.Kind.METHOD)
            {
                if (ai.target().asMethod().annotation(produces) != null)
                {
                    if (ai.target().asMethod().returnType().kind() == Type.Kind.CLASS)
                    {
                        ClassInfo ci = combinedIndex.getIndex().getClassByName(
                                ai.target().asMethod().returnType().asClassType().name());
                        if (ci == null)
                        {
                            //try to add the name
                            typeNames.add(ai.target().asMethod().returnType().asClassType().name().toString());
                        }
                        else
                        {
                            types.add(ci);
                        }
                    }
                    else if (ai.target().asMethod().returnType().kind() == Type.Kind.PARAMETERIZED_TYPE)
                    {
                        // extract the class name via the toString()...
                        // ai.target().asMethod().returnType().asParameterizedType().owner() returns null?!
                        String className = ai.target().asMethod().returnType().asParameterizedType().toString();
                        className = className.substring(0, className.indexOf("<"));

                        ClassInfo ci = combinedIndex.getIndex().getClassByName(DotName.createSimple(className));
                        if (ci == null)
                        {
                            //try to add the name
                            typeNames.add(className);
                        }
                        else
                        {
                            types.add(ci);
                        }
                    }
                }
            }
        }

        // sort our duplicate
        types = types.stream().distinct().collect(Collectors.toList());
        types.removeIf(Objects::isNull);

        // collect all public types from getters and fields
        List<ClassInfo> temp = new ArrayList<>();
        types.forEach(ci -> collectPublicTypes(ci, temp, combinedIndex));
        types.addAll(temp);

        // sort our duplicate
        types = types.stream().distinct().collect(Collectors.toList());
        types.removeIf(Objects::isNull);

        for (ClassInfo type : types)
        {
            String typeName = type.name().toString();
            // register type
            reflectiveClass.produce(ReflectiveClassBuildItem.builder(typeName).methods(true).build());
            // and try to register the ClientProxy
            reflectiveClass.produce(ReflectiveClassBuildItem.builder(typeName + "_ClientProxy").methods(true).build());
        }


        // sort our duplicate
        typeNames = typeNames.stream().distinct().collect(Collectors.toList());
        typeNames.removeIf(ci -> ci == null || ci.trim().isEmpty());

        for (String typeName : typeNames)
        {
            // register type
            reflectiveClass.produce(ReflectiveClassBuildItem.builder(typeName).methods(true).build());
            // and try to register the ClientProxy
            reflectiveClass.produce(ReflectiveClassBuildItem.builder(typeName + "_ClientProxy").methods(true).build());
        }
    }

    void collectPublicTypes(ClassInfo type, List<ClassInfo> publicTypes, CombinedIndexBuildItem combinedIndex)
    {
        if (type == null)
        {
            return;
        }

        for (MethodInfo mi : type.methods())
        {
            if (Modifier.isPublic(mi.flags()) && mi.name().startsWith("get"))
            {
                ClassInfo returnType =
                        combinedIndex.getIndex().getClassByName(mi.returnType().name());
                if (returnType == null || publicTypes.contains(returnType))
                {
                    continue;
                }
                publicTypes.add(returnType);
                collectPublicTypes(returnType, publicTypes, combinedIndex);
            }
        }
        for (FieldInfo fi : type.fields())
        {
            if (Modifier.isPublic(fi.flags()) && !Modifier.isStatic(fi.flags()))
            {
                ClassInfo fieldType =
                        combinedIndex.getIndex().getClassByName(fi.type().name());
                if (fieldType == null || publicTypes.contains(fieldType))
                {
                    continue;
                }
                publicTypes.add(fieldType);
                collectPublicTypes(fieldType, publicTypes, combinedIndex);
            }
        }
    }

    @BuildStep
    void registerRuntimeInitialization(BuildProducer<RuntimeInitializedClassBuildItem> runtimeInitClassBuildItem)
    {
        runtimeInitClassBuildItem.produce(
                new RuntimeInitializedClassBuildItem(LambdaBeanELResolver.class.getCanonicalName()));
        runtimeInitClassBuildItem.produce(
                new RuntimeInitializedClassBuildItem(LambdaMetadataTargetImpl.class.getCanonicalName()));
        runtimeInitClassBuildItem.produce(
                new RuntimeInitializedClassBuildItem(PropertyDescriptorUtils.class.getCanonicalName()));
        runtimeInitClassBuildItem.produce(
                new RuntimeInitializedClassBuildItem(ViewScopeContextualStorageHolder.class.getCanonicalName()));
        runtimeInitClassBuildItem.produce(
                new RuntimeInitializedClassBuildItem(ThreadsafeXorShiftRandom.class.getCanonicalName()));
    }

    @BuildStep(onlyIf = IsDevelopment.class)
    List<HotDeploymentWatchedFileBuildItem> hotDeploymentWatchedFiles()
    {
        final List<HotDeploymentWatchedFileBuildItem> watchedFiles = new ArrayList<>(2);
        watchedFiles.add(new HotDeploymentWatchedFileBuildItem("META-INF/web.xml"));
        watchedFiles.add(new HotDeploymentWatchedFileBuildItem("META-INF/faces-config.xml"));
        return watchedFiles;
    }

    /**
     * Visits all {@code META-INF/resources} directories and their content found on the runtime classpath
     *
     * @param visitor visitor implementation
     */
    private static void visitRuntimeMetaInfResources(PathVisitor visitor)
    {
        List<ClassPathElement> elements = QuarkusClassLoader.getElements("META-INF/resources",
                false);
        if (!elements.isEmpty())
        {
            for (var element : elements)
            {
                if (element.isRuntime())
                {
                    element.apply(tree ->
                    {
                        tree.walkIfContains("META-INF/resources", visitor);
                        return null;
                    });
                }
            }
        }
    }

    private ServletBuildItem.Builder createServletBuilderFromMetaData(WebMetaData webMetaData,
                                                                      ServletMetaData servletMeta)
    {
        ServletBuildItem.Builder builder = ServletBuildItem.builder(servletMeta.getName(),
                servletMeta.getServletClass());

        if (webMetaData.getServletMappings() != null)
        {
            webMetaData.getServletMappings().forEach(mapping ->
            {
                if (servletMeta.getName().equals(mapping.getServletName()))
                {
                    mapping.getUrlPatterns().forEach(builder::addMapping);
                }
            });
        }
        if (servletMeta.getInitParam() != null)
        {
            servletMeta.getInitParam()
                    .forEach(param -> builder.addInitParam(param.getParamName(),  param.getParamValue()));
        }
        if (servletMeta.getLoadOnStartup() != null)
        {
            builder.setLoadOnStartup(Integer.parseInt(servletMeta.getLoadOnStartup()));
        }
        if (servletMeta.isAsyncSupported())
        {
            builder.setAsyncSupported(servletMeta.isAsyncSupported());
        }
        if (servletMeta.getMultipartConfig() != null)
        {
            MultipartConfigElement multipartConfigElement;
            if (servletMeta.getMultipartConfig().getFileSizeThresholdSet()
                    || servletMeta.getMultipartConfig().getMaxFileSizeSet()
                    || servletMeta.getMultipartConfig().getMaxRequestSizeSet())
            {
                multipartConfigElement = new MultipartConfigElement(servletMeta.getMultipartConfig().getLocation());
            }
            else
            {
                multipartConfigElement = new MultipartConfigElement(servletMeta.getMultipartConfig().getLocation(),
                        servletMeta.getMultipartConfig().getMaxFileSize(),
                        servletMeta.getMultipartConfig().getMaxRequestSize(),
                        servletMeta.getMultipartConfig().getFileSizeThreshold());
            }

            builder.setMultipartConfig(multipartConfigElement);
        }

        return builder;
    }
}