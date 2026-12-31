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

import jakarta.faces.FactoryFinder;
import jakarta.faces.FacesException;
import jakarta.faces.application.ApplicationFactory;
import jakarta.faces.context.FacesContext;
import jakarta.faces.lifecycle.Lifecycle;
import jakarta.faces.webapp.FacesServlet;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.myfaces.test.base.junit4.AbstractJsfTestCase;
import org.apache.myfaces.test.mock.MockFacesContext;
import org.apache.myfaces.test.mock.MockFacesContextFactory;
import org.apache.myfaces.test.mock.MockHttpServletResponse;
import org.apache.myfaces.test.mock.lifecycle.MockLifecycle;
import org.apache.myfaces.test.mock.resource.MockResourceHandler;
import org.junit.Assert;
import org.junit.Test;

public class FacesServletTest extends AbstractJsfTestCase
{
    private FacesServlet servlet;
    private CountingLifecycle servletLifecycle;

    @Override
    protected void setFactories() throws Exception
    {
        super.setFactories();
        FactoryFinder.setFactory(FactoryFinder.FACES_CONTEXT_FACTORY,
                ApplicationAwareFacesContextFactory.class.getName());
    }

    @Override
    public void setUp() throws Exception
    {
        super.setUp();

        servletLifecycle = new CountingLifecycle();
        lifecycleFactory.addLifecycle("test", servletLifecycle);
        config.addInitParameter(FacesServlet.LIFECYCLE_ID_ATTR, "test");
        application.setResourceHandler(new MockResourceHandler());

        servlet = new FacesServlet();
        servlet.init(config);
    }

    @Test
    public void protectedDirectoryIsNotFound() throws Exception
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
    public void viewIsServed() throws Exception
    {
        assertServed("/faces", "/view.xhtml");
        assertServed("/faces", "/facesadmin/view.xhtml");
        assertServed("/faces", "/admin/faces/view.xhtml");
    }

    @Test
    public void suffixMappingIsServed() throws Exception
    {
        assertServed("/faces/view.xhtml", null);
    }

    private void service(String servletPath, String pathInfo) throws Exception
    {
        servletLifecycle.executeCount = 0;
        servletLifecycle.renderCount = 0;
        response = new MockHttpServletResponse();
        request.setPathElements("/testwebapp", servletPath, pathInfo, null);

        servlet.service(request, response);
    }

    private void assertNotFound(String servletPath, String pathInfo) throws Exception
    {
        service(servletPath, pathInfo);

        Assert.assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
        Assert.assertEquals(0, servletLifecycle.executeCount);
    }

    private void assertServed(String servletPath, String pathInfo) throws Exception
    {
        service(servletPath, pathInfo);

        Assert.assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        Assert.assertEquals(1, servletLifecycle.executeCount);
        Assert.assertEquals(1, servletLifecycle.renderCount);
    }

    public static class CountingLifecycle extends MockLifecycle
    {
        private int executeCount;
        private int renderCount;

        @Override
        public void execute(FacesContext context) throws FacesException
        {
            executeCount++;
        }

        @Override
        public void render(FacesContext context) throws FacesException
        {
            renderCount++;
        }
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
