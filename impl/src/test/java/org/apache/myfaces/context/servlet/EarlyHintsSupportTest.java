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
package org.apache.myfaces.context.servlet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.apache.myfaces.application.FacesServletMapping;
import org.apache.myfaces.config.webparameters.MyfacesConfig;
import org.apache.myfaces.test.base.junit.AbstractFacesTestCase;
import org.apache.myfaces.test.mock.MockHttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Test cases for {@link EarlyHintsSupport}.
 */
class EarlyHintsSupportTest extends AbstractFacesTestCase
{
    private static final String CURRENT_FACES_SERVLET_MAPPING = "org.apache.myfaces.CURRENT_FACES_SERVLET_MAPPING";

    private RecordingResponse recordingResponse;
    private ServletExternalContextImpl servletExternalContext;

    private static class RecordingResponse extends MockHttpServletResponse
    {
        private final List<String> linkHeaders = new ArrayList<>();

        @Override
        public void addHeader(String name, String value)
        {
            super.addHeader(name, value);
            if ("Link".equals(name))
            {
                linkHeaders.add(value);
            }
        }
    }

    @BeforeEach
    @Override
    public void setUp() throws Exception
    {
        super.setUp();

        recordingResponse = new RecordingResponse();
        servletExternalContext = new ServletExternalContextImpl(servletContext, request, recordingResponse);
        facesContext.getAttributes().put(CURRENT_FACES_SERVLET_MAPPING,
                FacesServletMapping.createPrefixMapping("/faces"));
    }

    @Test
    void preloadsStylesheetsScriptsAndFonts()
    {
        servletExternalContext.encodeResourceURL("/ctx/faces/jakarta.faces.resource/style.css?ln=lib");
        servletExternalContext.encodeResourceURL("/ctx/faces/jakarta.faces.resource/faces.js?ln=jakarta.faces");
        servletExternalContext.encodeResourceURL("/ctx/faces/jakarta.faces.resource/fonts/icons.woff2");

        assertEquals(List.of(
                "</ctx/faces/jakarta.faces.resource/style.css?ln=lib>;rel=preload;as=style",
                "</ctx/faces/jakarta.faces.resource/faces.js?ln=jakarta.faces>;rel=preload;as=script",
                "</ctx/faces/jakarta.faces.resource/fonts/icons.woff2>;rel=preload;as=font;crossorigin"),
                recordingResponse.linkHeaders);
        assertTrue(getPreloads().isPreloadAdded());
    }

    @Test
    void doesNotPreloadOtherResources()
    {
        servletExternalContext.encodeResourceURL("/ctx/faces/jakarta.faces.resource/logo.png?ln=lib");
        servletExternalContext.encodeResourceURL("/ctx/faces/jakarta.faces.resource/noextension");
        servletExternalContext.encodeResourceURL("/ctx/static/style.css");

        assertTrue(recordingResponse.linkHeaders.isEmpty());
        assertFalse(getPreloads().isPreloadAdded());
    }

    @Test
    void preloadsEachResourceOnlyOnce()
    {
        servletExternalContext.encodeResourceURL("/ctx/faces/jakarta.faces.resource/style.css");
        servletExternalContext.encodeResourceURL("/ctx/faces/jakarta.faces.resource/style.css");

        assertEquals(1, recordingResponse.linkHeaders.size());
    }

    @Test
    void stripsExtensionMappingFromResourceName()
    {
        facesContext.getAttributes().put(CURRENT_FACES_SERVLET_MAPPING,
                FacesServletMapping.createExtensionMapping(".xhtml"));

        servletExternalContext.encodeResourceURL("/ctx/jakarta.faces.resource/style.css.xhtml?ln=lib");
        servletExternalContext.encodeResourceURL("/ctx/jakarta.faces.resource/page.xhtml");

        assertEquals(List.of("</ctx/jakarta.faces.resource/style.css.xhtml?ln=lib>;rel=preload;as=style"),
                recordingResponse.linkHeaders);
    }

    @Test
    void ignoresPathParameters()
    {
        servletExternalContext.encodeResourceURL("/ctx/faces/jakarta.faces.resource/faces.js;jsessionid=abc?ln=x");

        assertEquals(List.of("</ctx/faces/jakarta.faces.resource/faces.js;jsessionid=abc?ln=x>;rel=preload;as=script"),
                recordingResponse.linkHeaders);
    }

    @Test
    void doesNotPreloadOnConditionalRequest()
    {
        request.addHeader("If-Modified-Since", "Wed, 02 Dec 2026 10:00:00 GMT");

        servletExternalContext.encodeResourceURL("/ctx/faces/jakarta.faces.resource/style.css");

        assertTrue(recordingResponse.linkHeaders.isEmpty());
    }

    @Test
    void doesNotPreloadWhenDisabled()
    {
        servletContext.addInitParameter(MyfacesConfig.EARLY_HINTS_ENABLED, "false");
        externalContext.getApplicationMap().remove(MyfacesConfig.class.getName());

        servletExternalContext.encodeResourceURL("/ctx/faces/jakarta.faces.resource/style.css");

        assertTrue(recordingResponse.linkHeaders.isEmpty());
    }

    @Test
    void doesNotPreloadScriptsWithCspNonce()
    {
        servletContext.addInitParameter("jakarta.faces.ENABLE_CSP_NONCE", "true");
        externalContext.getApplicationMap().remove(MyfacesConfig.class.getName());

        servletExternalContext.encodeResourceURL("/ctx/faces/jakarta.faces.resource/faces.js?ln=jakarta.faces");
        servletExternalContext.encodeResourceURL("/ctx/faces/jakarta.faces.resource/style.css");

        assertEquals(List.of("</ctx/faces/jakarta.faces.resource/style.css>;rel=preload;as=style"),
                recordingResponse.linkHeaders);
    }

    @Test
    void ignoresMissingFacesContext()
    {
        EarlyHintsSupport.addPreload(null, request, recordingResponse,
                "/ctx/faces/jakarta.faces.resource/style.css");

        assertTrue(recordingResponse.linkHeaders.isEmpty());
    }

    @Test
    void doesNotPreloadOnAjaxRequest()
    {
        request.addHeader("Faces-Request", "partial/ajax");

        servletExternalContext.encodeResourceURL("/ctx/faces/jakarta.faces.resource/style.css");

        assertTrue(recordingResponse.linkHeaders.isEmpty());
    }

    @Test
    void doesNotPreloadWhenCommitted()
    {
        recordingResponse.sendError(500);

        servletExternalContext.encodeResourceURL("/ctx/faces/jakarta.faces.resource/style.css");

        assertTrue(recordingResponse.linkHeaders.isEmpty());
        assertNull(facesContext.getAttributes().get(EarlyHintsSupport.PRELOADS_KEY));
    }

    @Test
    void http2OrLater()
    {
        assertTrue(EarlyHintsSupport.isHttp2OrLater("HTTP/2.0"));
        assertTrue(EarlyHintsSupport.isHttp2OrLater("HTTP/2"));
        assertTrue(EarlyHintsSupport.isHttp2OrLater("HTTP/3.0"));
        assertTrue(EarlyHintsSupport.isHttp2OrLater("HTTP/10.0"));
        assertFalse(EarlyHintsSupport.isHttp2OrLater("HTTP/1.1"));
        assertFalse(EarlyHintsSupport.isHttp2OrLater("HTTP/1.0"));
        assertFalse(EarlyHintsSupport.isHttp2OrLater("HTTP/"));
        assertFalse(EarlyHintsSupport.isHttp2OrLater("SPDY/3"));
        assertFalse(EarlyHintsSupport.isHttp2OrLater(null));
    }

    private EarlyHintsSupport.Preloads getPreloads()
    {
        return (EarlyHintsSupport.Preloads) facesContext.getAttributes().get(EarlyHintsSupport.PRELOADS_KEY);
    }
}
