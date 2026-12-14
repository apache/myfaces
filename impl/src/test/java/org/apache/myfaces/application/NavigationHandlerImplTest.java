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
package org.apache.myfaces.application;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.faces.FactoryFinder;
import jakarta.faces.application.NavigationCase;

import org.apache.myfaces.config.RuntimeConfig;
import org.apache.myfaces.config.element.NavigationRule;
import org.apache.myfaces.config.impl.FacesConfigUnmarshallerImpl;
import org.apache.myfaces.flow.FlowHandlerImpl;
import org.apache.myfaces.test.base.junit.AbstractFacesTestCase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xml.sax.SAXException;

class NavigationHandlerImplTest extends AbstractFacesTestCase
{
    private FacesConfigUnmarshallerImpl _facesConfigUnmarshaller;

    @Override
    @BeforeEach
    public void setUp() throws Exception
    {
        super.setUp();
        _facesConfigUnmarshaller = new FacesConfigUnmarshallerImpl(
                externalContext);
    }
    
    @Override
    protected void setFactories() throws Exception
    {
        super.setFactories();
        FactoryFinder.setFactory(FactoryFinder.PARTIAL_VIEW_CONTEXT_FACTORY,
            "org.apache.myfaces.context.PartialViewContextFactoryImpl");
    }


    @Override
    @AfterEach
    public void tearDown() throws Exception
    {
        _facesConfigUnmarshaller = null;
        super.tearDown();
    }

    private void loadTextFacesConfig(String file) throws SAXException,
            IOException
    {
        RuntimeConfig runtimeConfig = RuntimeConfig
                .getCurrentInstance(externalContext);

        org.apache.myfaces.config.impl.element.FacesConfigImpl config = _facesConfigUnmarshaller
                .getFacesConfig(getClass().getResourceAsStream(file), file);

        for (NavigationRule rule : config.getNavigationRules())
        {
            runtimeConfig.addNavigationRule(rule);
        }
    }

    @Test
    void getSimpleExactMatchRule() throws Exception
    {
        loadTextFacesConfig("simple-rules-config.xml");

        facesContext.getViewRoot().setViewId("/a.jsp");
        NavigationHandlerImpl nh = new NavigationHandlerImpl();

        NavigationCase nc = nh.getNavigationCase(facesContext, null, "go");

        assertEquals("/b.jsp", nc.getToViewId(facesContext));
    }

    @Test
    void handleSimpleExactMatchRule() throws Exception
    {
        loadTextFacesConfig("simple-rules-config.xml");

        facesContext.getViewRoot().setViewId("/a.jsp");
        NavigationHandlerImpl nh = new NavigationHandlerImpl();

        nh.handleNavigation(facesContext, null, "go");

        assertEquals("/b.jsp", facesContext.getViewRoot().getViewId());
    }

    @Test
    void getSimpleGlobalExactMatchRule() throws Exception
    {
        loadTextFacesConfig("simple-global-rules-config.xml");

        facesContext.getViewRoot().setViewId("/a.jsp");
        NavigationHandlerImpl nh = new NavigationHandlerImpl();

        NavigationCase nc = nh.getNavigationCase(facesContext, null, "go");

        assertEquals("/b.jsp", nc.getToViewId(facesContext));
    }

    @Test
    void handleSimpleGlobalExactMatchRule() throws Exception
    {
        loadTextFacesConfig("simple-global-rules-config.xml");

        facesContext.getViewRoot().setViewId("/a.jsp");
        NavigationHandlerImpl nh = new NavigationHandlerImpl();

        nh.handleNavigation(facesContext, null, "go");

        assertEquals("/b.jsp", facesContext.getViewRoot().getViewId());
    }

    @Test
    void getSimpleMixExactMatchRule() throws Exception
    {
        loadTextFacesConfig("simple-mix-rules-config.xml");

        facesContext.getViewRoot().setViewId("/a.jsp");
        NavigationHandlerImpl nh = new NavigationHandlerImpl();

        NavigationCase nc = nh.getNavigationCase(facesContext, null, "go");

        assertEquals("/c.jsp", nc.getToViewId(facesContext));
        
        facesContext.getViewRoot().setViewId("/z.jsp");

        nc = nh.getNavigationCase(facesContext, null, "go");

        assertEquals("/b.jsp", nc.getToViewId(facesContext));
    }

    @Test
    void handleSimpleMixExactMatchRule() throws Exception
    {
        loadTextFacesConfig("simple-mix-rules-config.xml");

        facesContext.getViewRoot().setViewId("/a.jsp");
        NavigationHandlerImpl nh = new NavigationHandlerImpl();

        nh.handleNavigation(facesContext, null, "go");

        assertEquals("/c.jsp", facesContext.getViewRoot().getViewId());
        
        facesContext.getViewRoot().setViewId("/z.jsp");
        
        nh.handleNavigation(facesContext, null, "go");
        
        assertEquals("/b.jsp", facesContext.getViewRoot().getViewId());
    }

    @Test
    void getSimplePartialExactMatchRule() throws Exception
    {
        loadTextFacesConfig("simple-partial-rules-config.xml");

        facesContext.getViewRoot().setViewId("/a.jsp");
        NavigationHandlerImpl nh = new NavigationHandlerImpl();

        NavigationCase nc = nh.getNavigationCase(facesContext, null, "go");

        assertEquals("/cars/b.jsp", nc.getToViewId(facesContext));
        
        facesContext.getViewRoot().setViewId("/cars/z.jsp");

        nc = nh.getNavigationCase(facesContext, null, "go");

        assertEquals("/cars/c.jsp", nc.getToViewId(facesContext));
    }

    @Test
    void handleSimplePartialExactMatchRule() throws Exception
    {
        loadTextFacesConfig("simple-partial-rules-config.xml");

        facesContext.getViewRoot().setViewId("/a.jsp");
        NavigationHandlerImpl nh = new NavigationHandlerImpl();

        nh.handleNavigation(facesContext, null, "go");

        assertEquals("/cars/b.jsp", facesContext.getViewRoot().getViewId());
        
        facesContext.getViewRoot().setViewId("/cars/z.jsp");
        
        nh.handleNavigation(facesContext, null, "go");
        
        assertEquals("/cars/c.jsp", facesContext.getViewRoot().getViewId());
    }

    @Test
    void getSimpleELExactMatchRule() throws Exception
    {
        loadTextFacesConfig("simple-el-rules-config.xml");

        facesContext.getViewRoot().setViewId("/a.jsp");
        
        NavigationHandlerImpl nh = new NavigationHandlerImpl();

        NavigationCase nc = nh.getNavigationCase(facesContext, "#{rules.go}", "go");

        assertEquals("/b.jsp", nc.getToViewId(facesContext));
    }

    @Test
    void getSimpleELExactMatchRuleFailNullOutcome() throws Exception
    {
        loadTextFacesConfig("simple-el-rules-config.xml");

        facesContext.getViewRoot().setViewId("/a.jsp");
        
        NavigationHandlerImpl nh = new NavigationHandlerImpl();

        NavigationCase nc = nh.getNavigationCase(facesContext, "#{rules.go}", null);

        assertNull(nc);
    }
    
    public static class TestBean
    {
        public boolean isTrue()
        {
            return true;
        }
        
        public boolean isFalse()
        {
            return false;
        }
    }

    @Test
    void getSimpleIfExactMatchRule() throws Exception
    {
        loadTextFacesConfig("simple-if-rules-config.xml");

        externalContext.getRequestMap().put("test", new TestBean());
        
        facesContext.getViewRoot().setViewId("/a.jsp");
        
        NavigationHandlerImpl nh = new NavigationHandlerImpl();

        NavigationCase nc = nh.getNavigationCase(facesContext, null, "go");

        assertEquals("/b.jsp", nc.getToViewId(facesContext));
    }

    @Test
    void getSimpleIfPreferMathRule() throws Exception
    {
        loadTextFacesConfig("simple-if-rules-config-2.xml");

        externalContext.getRequestMap().put("test", new TestBean());
        
        facesContext.getViewRoot().setViewId("/a.jsp");
        
        NavigationHandlerImpl nh = new NavigationHandlerImpl();

        NavigationCase nc = nh.getNavigationCase(facesContext, null, "go");

        assertEquals("/b.jsp", nc.getToViewId(facesContext));
    }

    @Test
    void getSimpleIfPreferMathRule2() throws Exception
    {
        loadTextFacesConfig("simple-if-rules-config-3.xml");

        externalContext.getRequestMap().put("test", new TestBean());
        
        facesContext.getViewRoot().setViewId("/a.jsp");
        
        NavigationHandlerImpl nh = new NavigationHandlerImpl();

        NavigationCase nc = nh.getNavigationCase(facesContext, "go", null);

        assertEquals("/b.jsp", nc.getToViewId(facesContext));
        
        nc = nh.getNavigationCase(facesContext, "go", "xx");

        assertEquals("/b.jsp", nc.getToViewId(facesContext));
    }

    @Test
    void getSimpleNotIfExactMatchRule() throws Exception
    {
        loadTextFacesConfig("simple-if-rules-config.xml");

        externalContext.getRequestMap().put("test", new TestBean());
        
        facesContext.getViewRoot().setViewId("/b.jsp");
        
        NavigationHandlerImpl nh = new NavigationHandlerImpl();

        NavigationCase nc = nh.getNavigationCase(facesContext, null, "go");

        assertEquals("/d.jsp", nc.getToViewId(facesContext));
    }

    @Test
    void getSimplePreemptiveIfExactMatchRule() throws Exception
    {
        loadTextFacesConfig("simple-if-rules-config.xml");

        externalContext.getRequestMap().put("test", new TestBean());
        
        facesContext.getViewRoot().setViewId("/x.jsp");
        
        NavigationHandlerImpl nh = new NavigationHandlerImpl();

        NavigationCase nc = nh.getNavigationCase(facesContext, null, "go");

        assertEquals("/go.jsp", nc.getToViewId(facesContext));
    }

    @Test
    void getSimpleGlobalPreemptiveMatchRule() throws Exception
    {
        loadTextFacesConfig("simple-global-preemptive-rules-config.xml");

        externalContext.getRequestMap().put("test", new TestBean());
        
        facesContext.getViewRoot().setViewId("/x.jsp");
        
        NavigationHandlerImpl nh = new NavigationHandlerImpl();

        NavigationCase nc = nh.getNavigationCase(facesContext, null, "go");

        assertEquals("/a.jsp", nc.getToViewId(facesContext));
    }

    @Test
    void getSimpleELNoCondMatchRule() throws Exception
    {
        loadTextFacesConfig("simple-el-nocond-rules-config.xml");

        facesContext.getViewRoot().setViewId("/a.jsp");
        
        NavigationHandlerImpl nh = new NavigationHandlerImpl();

        NavigationCase nc = nh.getNavigationCase(facesContext, "#{rules.go}", "go");

        assertEquals("/b.jsp", nc.getToViewId(facesContext));
    }

    @Test
    void getSimpleELNoCondNullOutcomeMatchRule() throws Exception
    {
        loadTextFacesConfig("simple-el-nocond-rules-config.xml");

        facesContext.getViewRoot().setViewId("/a.jsp");
        
        NavigationHandlerImpl nh = new NavigationHandlerImpl();

        NavigationCase nc = nh.getNavigationCase(facesContext, "#{rules.go}", null);

        assertNull(nc);
    }

    @Test
    void actionOutcomePrecedenceMachRule() throws Exception
    {
        loadTextFacesConfig("simple-action-outcome-precedence-config.xml");

        for (int i = 0; i < 2; i++)
        {
            final int j = i;
            facesContext.getViewRoot().setViewId("/a.jsp");
            
            NavigationHandlerImpl nh = new NavigationHandlerImpl(){
    
                @Override
                public Map<String, Set<NavigationCase>> getNavigationCases()
                {
                    // We have two conditions, this code is for rotate the ordering so we
                    // test all possible outputs
                    Map<String, Set<NavigationCase>> map = super.getNavigationCases();
                    Map<String, Set<NavigationCase>> map2 = new HashMap<String, Set<NavigationCase>>();
                    
                    for (Map.Entry<String, Set<NavigationCase>> entry : map.entrySet())
                    {
                        LinkedHashSet<NavigationCase> set = new LinkedHashSet<NavigationCase>();
                        List<NavigationCase> list = new ArrayList<NavigationCase>();
                        list.addAll(entry.getValue());
                        Collections.rotate(list, j);
                        set.addAll(list);
                        map2.put(entry.getKey(), set);
                    }
                    return map2; 
                }
            };
    
            NavigationCase nc = nh.getNavigationCase(facesContext, "#{rules.go}", "go");
    
            assertEquals("/b.jsp", nc.getToViewId(facesContext));
        }
    }

    @Test
    void actionOutcomePrecedenceAlternateOutcomeMachRule() throws Exception
    {
        loadTextFacesConfig("simple-action-outcome-precedence-config.xml");

        for (int i = 0; i < 2; i++)
        {
            final int j = i;
            facesContext.getViewRoot().setViewId("/a.jsp");
            
            NavigationHandlerImpl nh = new NavigationHandlerImpl(){
    
                @Override
                public Map<String, Set<NavigationCase>> getNavigationCases()
                {
                    // We have two conditions, this code is for rotate the ordering so we
                    // test all possible outputs
                    Map<String, Set<NavigationCase>> map = super.getNavigationCases();
                    Map<String, Set<NavigationCase>> map2 = new HashMap<String, Set<NavigationCase>>();
                    
                    for (Map.Entry<String, Set<NavigationCase>> entry : map.entrySet())
                    {
                        LinkedHashSet<NavigationCase> set = new LinkedHashSet<NavigationCase>();
                        List<NavigationCase> list = new ArrayList<NavigationCase>();
                        list.addAll(entry.getValue());
                        Collections.rotate(list, j);
                        set.addAll(list);
                        map2.put(entry.getKey(), set);
                    }
                    return map2; 
                }
            };
    
            NavigationCase nc = nh.getNavigationCase(facesContext, "#{rules.go}", "nogo");
    
            assertEquals("/c.jsp", nc.getToViewId(facesContext));
        }
    }

    @Test
    void actionOutcomePrecedenceNoOutcomeMachRule() throws Exception
    {
        loadTextFacesConfig("simple-action-outcome-precedence-config.xml");

        for (int i = 0; i < 2; i++)
        {
            final int j = i;
            facesContext.getViewRoot().setViewId("/a.jsp");
            
            NavigationHandlerImpl nh = new NavigationHandlerImpl(){
    
                @Override
                public Map<String, Set<NavigationCase>> getNavigationCases()
                {
                    // We have two conditions, this code is for rotate the ordering so we
                    // test all possible outputs
                    Map<String, Set<NavigationCase>> map = super.getNavigationCases();
                    Map<String, Set<NavigationCase>> map2 = new HashMap<String, Set<NavigationCase>>();
                    
                    for (Map.Entry<String, Set<NavigationCase>> entry : map.entrySet())
                    {
                        LinkedHashSet<NavigationCase> set = new LinkedHashSet<NavigationCase>();
                        List<NavigationCase> list = new ArrayList<NavigationCase>();
                        list.addAll(entry.getValue());
                        Collections.rotate(list, j);
                        set.addAll(list);
                        map2.put(entry.getKey(), set);
                    }
                    return map2; 
                }
            };
    
            NavigationCase nc = nh.getNavigationCase(facesContext, "#{rules.go}", null);
    
            //If the <if> element is absent, only match a non-null outcome
            assertNull(nc);
        }
    }

    @Test
    void actionOutcomePrecedence2MachRule() throws Exception
    {
        loadTextFacesConfig("simple-action-outcome-precedence-2-config.xml");

        for (int i = 0; i < 2; i++)
        {
            final int j = i;
            facesContext.getViewRoot().setViewId("/a.jsp");
            
            NavigationHandlerImpl nh = new NavigationHandlerImpl(){
    
                @Override
                public Map<String, Set<NavigationCase>> getNavigationCases()
                {
                    // We have two conditions, this code is for rotate the ordering so we
                    // test all possible outputs
                    Map<String, Set<NavigationCase>> map = super.getNavigationCases();
                    Map<String, Set<NavigationCase>> map2 = new HashMap<String, Set<NavigationCase>>();
                    
                    for (Map.Entry<String, Set<NavigationCase>> entry : map.entrySet())
                    {
                        LinkedHashSet<NavigationCase> set = new LinkedHashSet<NavigationCase>();
                        List<NavigationCase> list = new ArrayList<NavigationCase>();
                        list.addAll(entry.getValue());
                        Collections.rotate(list, j);
                        set.addAll(list);
                        map2.put(entry.getKey(), set);
                    }
                    return map2; 
                }
            };
    
            NavigationCase nc = nh.getNavigationCase(facesContext, "#{rules.go}", "go");
    
            assertEquals("/b.jsp", nc.getToViewId(facesContext));
        }
    }

    /**
     * Tests if the URL parameters of an outcome are correctly
     * added to the NavigationCase.
     */
    @Test
    void facesRedirectAddsUrlParameters()
    {
        NavigationHandlerImpl nh = new NavigationHandlerImpl();
        
        // get the NavigationCase
        // note that the URL parameters can be separated via & or &amp;
        NavigationCase navigationCase = nh.getNavigationCase(facesContext, null, 
                "test.xhtml?faces-redirect=true&a=b&amp;includeViewParams=true&amp;c=d&e=f");
        
        // created the expected parameter map
        Map<String, List<String>> expected = new HashMap<String, List<String>>();
        expected.put("a", Arrays.asList("b"));
        expected.put("c", Arrays.asList("d"));
        expected.put("e", Arrays.asList("f"));
        // note that faces-redirect and includeViewParams
        // should not be added as a parameter
        
        assertEquals(expected, navigationCase.getParameters());
        assertTrue(navigationCase.isIncludeViewParams());
        assertTrue(navigationCase.isRedirect());
    }

    /**
     * Tests if the URL parameters of an outcome are correctly
     * added to the NavigationCase.
     * Identically to testFacesRedirectAddsUrlParameters(), except that
     * it uses faces-include-view-params=true instead of includeViewParams=true.
     */
    @Test
    void facesRedirectAddsUrlParametersFacesIncludeViewParams()
    {
        NavigationHandlerImpl nh = new NavigationHandlerImpl();
        
        // get the NavigationCase
        // note that the URL parameters can be separated via & or &amp;
        NavigationCase navigationCase = nh.getNavigationCase(facesContext, null, 
                "test.xhtml?faces-redirect=true&a=b&amp;faces-include-view-params=true&amp;c=d&e=f");
        
        // created the expected parameter map
        Map<String, List<String>> expected = new HashMap<String, List<String>>();
        expected.put("a", Arrays.asList("b"));
        expected.put("c", Arrays.asList("d"));
        expected.put("e", Arrays.asList("f"));
        // note that faces-redirect and faces-include-view-params
        // should not be added as a parameter
        
        assertEquals(expected, navigationCase.getParameters());
        assertTrue(navigationCase.isIncludeViewParams());
        assertTrue(navigationCase.isRedirect());
    }

    /**
     * Test for MYFACES-3101
     */
    @Test
    void handleViewExpiredExpcetion() throws Exception {
        NavigationHandlerImpl underTest = new NavigationHandlerImpl();
        // simulate no available ViewRoot (in case of VEE)
        facesContext.setViewRoot(null);
        
        facesContext.getExternalContext().getRequestMap().put("jakarta.servlet.include.servlet_path", "/faces/home.xhtml");
        // test is based on:
        // http://www.nfjsone.com/blog/ed_burns/2009/09/dealing_gracefully_with_viewexpiredexception_in_jsf2
        underTest.handleNavigation(facesContext, null, "viewExpired");

        assertNotNull(facesContext.getViewRoot());
        assertEquals("/viewExpired.xhtml", facesContext.getViewRoot().getViewId());
    }

    @Test
    void handleViewExpiredExpcetion2() throws Exception {
        NavigationHandlerImpl underTest = new NavigationHandlerImpl();
        // simulate no available ViewRoot (in case of VEE)
        facesContext.setViewRoot(null);
        
        facesContext.getExternalContext().getRequestMap().put("jakarta.servlet.include.servlet_path", "/home.jsf");
        // test is based on:
        // http://www.nfjsone.com/blog/ed_burns/2009/09/dealing_gracefully_with_viewexpiredexception_in_jsf2
        underTest.handleNavigation(facesContext, null, "viewExpired.xhtml");

        assertNotNull(facesContext.getViewRoot());
        assertEquals("/viewExpired.xhtml", facesContext.getViewRoot().getViewId());
        
    }

    @Test
    void handleViewExpiredExpcetion3() throws Exception {
        NavigationHandlerImpl underTest = new NavigationHandlerImpl();
        // simulate no available ViewRoot (in case of VEE)
        facesContext.setViewRoot(null);
        
        facesContext.getExternalContext().getRequestMap().put("jakarta.servlet.include.servlet_path", "/home.jsf");
        // test is based on:
        // http://www.nfjsone.com/blog/ed_burns/2009/09/dealing_gracefully_with_viewexpiredexception_in_jsf2
        underTest.handleNavigation(facesContext, null, "viewExpired");

        assertNotNull(facesContext.getViewRoot());
        
        // In this case, we have /viewExpired.jsf, but note the default ViewHandlerImpl converts the viewId
        // from /viewExpired.jsf to /viewExpired.xhtml, when deriveViewId() is called.
        assertEquals("/viewExpired.jsf", facesContext.getViewRoot().getViewId());
        
    }

    @Test
    void handleViewExpiredExpcetion4() throws Exception {
        NavigationHandlerImpl underTest = new NavigationHandlerImpl();
        // simulate no available ViewRoot (in case of VEE)
        facesContext.setViewRoot(null);
        // test is based on:
        // http://www.nfjsone.com/blog/ed_burns/2009/09/dealing_gracefully_with_viewexpiredexception_in_jsf2
        underTest.handleNavigation(facesContext, null, "viewExpired.xhtml");

        assertNotNull(facesContext.getViewRoot());
        assertEquals("/viewExpired.xhtml", facesContext.getViewRoot().getViewId());
        
    }

    /**
     * Test for MYFACES-3101 - partial request (without redirect)
     */
    @Test
    void handleViewExpiredExpcetionForPartial() throws Exception {
        NavigationHandlerImpl underTest = new NavigationHandlerImpl();
        // simulate no available ViewRoot (in case of VEE)
        facesContext.setViewRoot(null);
        facesContext.getPartialViewContext().setPartialRequest(true);
        
        underTest.handleNavigation(facesContext, null, "/viewExpired.xhtml");
        
        assertNotNull(facesContext.getViewRoot());
        assertEquals("/viewExpired.xhtml", facesContext.getViewRoot().getViewId());
    }

    @Test
    void ifDoNotMatchWhenOutcomeNull() throws Exception
    {
        loadTextFacesConfig("simple-if-rules-config-4.xml");

        externalContext.getRequestMap().put("test", new TestBean());
        
        facesContext.getViewRoot().setViewId("/a.jsp");
        
        NavigationHandlerImpl nh = new NavigationHandlerImpl();

        NavigationCase nc = nh.getNavigationCase(facesContext, null, null);

        assertNull(nc);
        
        nc = nh.getNavigationCase(facesContext, null, "go");

        assertEquals("/b.jsp", nc.getToViewId(facesContext));
    }

    /**
     * MYFACES-4786: a void action method yields a null outcome. A navigation case with
     * from-action + if (and no from-outcome) matches it, and when that case is a redirect
     * the target flow calculation must not fail with "id is null".
     */
    @Test
    void handleNullOutcomeWithFromActionIfAndRedirect() throws Exception
    {
        loadTextFacesConfig("null-outcome-redirect-rules-config.xml");

        // use the real FlowHandler, the mock one does not validate its arguments
        application.setFlowHandler(new FlowHandlerImpl());

        externalContext.getRequestMap().put("test", new TestBean());

        facesContext.getViewRoot().setViewId("/a.jsp");

        NavigationHandlerImpl nh = new NavigationHandlerImpl();

        NavigationCase nc = nh.getNavigationCase(facesContext, "#{test.go}", null);
        assertNotNull(nc);
        assertEquals("/b.jsp", nc.getToViewId(facesContext));
        assertTrue(nc.isRedirect());

        assertDoesNotThrow(() -> nh.handleNavigation(facesContext, "#{test.go}", null));
        assertTrue(facesContext.getResponseComplete());
    }


    /**
     * The query string of an outcome is plain text and must not be evaluated as an expression.
     * Values holding "#{" or "${" are replaced by an empty string, like other implementations do.
     */
    @Test
    void outcomeQueryParameterValuesAreNotExpressions()
    {
        NavigationHandlerImpl nh = new NavigationHandlerImpl();

        NavigationCase navigationCase = nh.getNavigationCase(facesContext, null,
                "test.xhtml?faces-redirect=true&a=b&c=#{7*7}&e=${7*7}&g=x#{1}y#top");

        Map<String, List<String>> expected = new HashMap<String, List<String>>();
        expected.put("a", Arrays.asList("b"));
        expected.put("c", Arrays.asList(""));
        expected.put("e", Arrays.asList(""));
        expected.put("g", Arrays.asList(""));

        assertEquals(expected, navigationCase.getParameters());
        assertTrue(navigationCase.isRedirect());
        assertEquals("top", navigationCase.getFragment());
    }

    @Test
    void fragment()
    {
        NavigationHandlerImpl nh = new NavigationHandlerImpl();

        // get the NavigationCase
        // note that the URL parameters can be separated via & or &amp;
        NavigationCase navigationCase = nh.getNavigationCase(facesContext, null,
                "test.xhtml?faces-redirect=true&a=b&amp;includeViewParams=true&amp;c=d&e=f#myFragment");

        // created the expected parameter map
        Map<String, List<String>> expected = new HashMap<String, List<String>>();
        expected.put("a", Arrays.asList("b"));
        expected.put("c", Arrays.asList("d"));
        expected.put("e", Arrays.asList("f"));
        // note that faces-redirect and includeViewParams
        // should not be added as a parameter

        assertEquals(expected, navigationCase.getParameters());
        assertTrue(navigationCase.isIncludeViewParams());
        assertTrue(navigationCase.isRedirect());
        assertEquals("myFragment", navigationCase.getFragment());
    }

    @Test
    void fragmentNavigation() throws Exception {
        NavigationHandlerImpl underTest = new NavigationHandlerImpl();
        // simulate no available ViewRoot (in case of VEE)
        facesContext.setViewRoot(null);
        facesContext.getPartialViewContext().setPartialRequest(true);

        underTest.handleNavigation(facesContext, null, "/viewExpired.xhtml#test");

        assertNotNull(facesContext.getViewRoot());
        assertEquals("/viewExpired.xhtml", facesContext.getViewRoot().getViewId());
    }
}
