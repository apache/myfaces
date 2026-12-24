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

import jakarta.faces.webapp.FacesServlet;

import org.apache.myfaces.test.base.junit.AbstractJsfTestCase;
import org.apache.myfaces.test.mock.MockServletRegistration;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * MYFACES-4792: the generic mapping must not depend on the order in which the container returns the mappings.
 */
public class FacesServletMappingUtilsTest extends AbstractJsfTestCase
{
    @Test
    public void extensionMappingIsPreferredIfPrefixMappingIsFirst()
    {
        registerFacesServlet("/foo", "/faces/*", "*.jsf");

        assertExtensionMapping(".jsf");
    }

    @Test
    public void extensionMappingIsPreferredIfExtensionMappingIsFirst()
    {
        registerFacesServlet("*.jsf", "/faces/*", "/foo");

        assertExtensionMapping(".jsf");
    }

    @Test
    public void prefixMappingIsUsedWithoutExtensionMapping()
    {
        registerFacesServlet("/foo", "/faces/*");

        FacesServletMapping mapping = FacesServletMappingUtils.getGenericPrefixOrSuffixMapping(facesContext);
        Assertions.assertTrue(mapping.isPrefixMapping());
        Assertions.assertEquals("/faces", mapping.getPrefix());
    }

    @Test
    public void noGenericMapping()
    {
        registerFacesServlet("/foo");

        Assertions.assertNull(FacesServletMappingUtils.getGenericPrefixOrSuffixMapping(facesContext));
    }

    @Test
    public void actionURLFromExactMappedView()
    {
        registerFacesServlet("/foo", "/faces/*", "*.jsf");
        request.setPathElements("", "/foo", null, null);

        Assertions.assertEquals("/bar.jsf",
                ViewIdSupport.getInstance(facesContext).calculateActionURL(facesContext, "/bar.xhtml"));
    }

    private void assertExtensionMapping(String extension)
    {
        FacesServletMapping mapping = FacesServletMappingUtils.getGenericPrefixOrSuffixMapping(facesContext);
        Assertions.assertTrue(mapping.isExtensionMapping());
        Assertions.assertEquals(extension, mapping.getExtension());
    }

    private void registerFacesServlet(String... mappings)
    {
        servletContext.addServletRegistration("Faces Servlet", FacesServlet.class.getName());
        ((MockServletRegistration) servletContext.getServletRegistration("Faces Servlet")).addMapping(mappings);
    }
}
