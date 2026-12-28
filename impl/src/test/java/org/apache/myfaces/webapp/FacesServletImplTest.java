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
package org.apache.myfaces.webapp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import jakarta.faces.FactoryFinder;
import jakarta.faces.application.ApplicationFactory;
import jakarta.faces.application.ResourceHandler;
import jakarta.faces.context.FacesContext;
import jakarta.faces.lifecycle.Lifecycle;
import jakarta.faces.webapp.FacesServlet;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.myfaces.test.base.junit.AbstractFacesTestCase;
import org.apache.myfaces.test.mock.MockFacesContext;
import org.apache.myfaces.test.mock.MockFacesContextFactory;
import org.apache.myfaces.test.mock.MockHttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FacesServletImplTest extends AbstractFacesTestCase
{
    private FacesServletImpl servlet;
    private Lifecycle servletLifecycle;

    @Override
    protected void setFactories() throws Exception
    {
        super.setFactories();
        FactoryFinder.setFactory(FactoryFinder.FACES_CONTEXT_FACTORY,
                ApplicationAwareFacesContextFactory.class.getName());
    }

    @Override
    @BeforeEach
    public void setUp() throws Exception
    {
        super.setUp();

        servletLifecycle = mock(Lifecycle.class);
        lifecycleFactory.addLifecycle("test", servletLifecycle);
        config.addInitParameter(FacesServlet.LIFECYCLE_ID_ATTR, "test");
        application.setResourceHandler(mock(ResourceHandler.class));

        servlet = new FacesServletImpl();
        servlet.init(config);
    }

    @Test
    void protectedDirectoryIsNotFound() throws Exception
    {
        assertNotFound("/faces", "/WEB-INF");
        assertNotFound("/faces", "/WEB-INF/view.xhtml");
        assertNotFound("/faces", "/META-INF/view.xhtml");
        assertNotFound("/faces", "/web-inf/view.xhtml");
        assertNotFound("/faces", "/faces/WEB-INF/view.xhtml");
        assertNotFound("/faces", "/faces/faces/META-INF/view.xhtml");
        assertNotFound("/faces", "//WEB-INF/view.xhtml");
    }

    @Test
    void repeatedPrefixMappingIsNotFound() throws Exception
    {
        assertNotFound("/faces", "/faces/view.xhtml");
        assertNotFound("/faces", "/faces/faces/view.xhtml");
        assertNotFound("/faces", "/faces/");
        assertNotFound("/faces", "//faces/view.xhtml");
    }

    @Test
    void emptyPrefixMappingIsServed() throws Exception
    {
        assertServed("", "/faces/view.xhtml");
    }

    @Test
    void viewIsServed() throws Exception
    {
        assertServed("/faces", "/view.xhtml");
        assertServed("/faces", "/facesadmin/view.xhtml");
        assertServed("/faces", "/admin/faces/view.xhtml");
    }

    @Test
    void suffixMappingIsServed() throws Exception
    {
        assertServed("/faces/view.xhtml", null);
    }

    private void service(String servletPath, String pathInfo) throws Exception
    {
        clearInvocations(servletLifecycle);
        response = new MockHttpServletResponse();
        request.setPathElements("/testwebapp", servletPath, pathInfo, null);

        servlet.service(request, response);
    }

    private void assertNotFound(String servletPath, String pathInfo) throws Exception
    {
        service(servletPath, pathInfo);

        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
        verify(servletLifecycle, never()).execute(any());
    }

    private void assertServed(String servletPath, String pathInfo) throws Exception
    {
        service(servletPath, pathInfo);

        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        verify(servletLifecycle).execute(any());
        verify(servletLifecycle).render(any());
    }

    public static class ApplicationAwareFacesContextFactory extends MockFacesContextFactory
    {
        @Override
        public FacesContext getFacesContext(Object context, Object request, Object response, Lifecycle lifecycle)
        {
            MockFacesContext facesContext =
                    (MockFacesContext) super.getFacesContext(context, request, response, lifecycle);
            facesContext.setApplication(((ApplicationFactory)
                    FactoryFinder.getFactory(FactoryFinder.APPLICATION_FACTORY)).getApplication());
            return facesContext;
        }
    }
}
