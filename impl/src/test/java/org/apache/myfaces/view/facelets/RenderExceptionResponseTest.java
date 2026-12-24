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
package org.apache.myfaces.view.facelets;

import java.io.IOException;

import jakarta.faces.component.UIOutput;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.component.html.HtmlOutputText;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;

import org.apache.myfaces.context.servlet.ServletExternalContextImpl;
import org.apache.myfaces.test.mock.MockFacesContext;
import org.apache.myfaces.test.mock.MockHttpServletResponse;
import org.apache.myfaces.test.mock.MockPrintWriter;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * MYFACES-4791: a partially rendered page must not hide the error page of the container.
 */
public class RenderExceptionResponseTest extends FaceletTestCase
{
    @Test
    public void testPartialOutputIsDiscarded() throws Exception
    {
        BufferedResponse bufferedResponse = new BufferedResponse(false);
        bufferedResponse.addHeader("X-Test", "value");

        renderFailingView(bufferedResponse);

        Assertions.assertEquals("", bufferedResponse.getContent());
        Assertions.assertEquals("value", bufferedResponse.getHeader("X-Test"));
    }

    @Test
    public void testCommittedResponseIsNotReset() throws Exception
    {
        BufferedResponse bufferedResponse = new BufferedResponse(true);

        renderFailingView(bufferedResponse);

        Assertions.assertTrue(bufferedResponse.getContent().contains("partial output"));
    }

    private void renderFailingView(BufferedResponse bufferedResponse) throws Exception
    {
        ExternalContext testExternalContext =
                new ServletExternalContextImpl(servletContext, request, bufferedResponse);
        ((MockFacesContext) facesContext).setExternalContext(testExternalContext);

        UIViewRoot root = facesContext.getViewRoot();
        root.setViewId("/test.xhtml");
        HtmlOutputText text = new HtmlOutputText();
        text.setValue("partial output");
        root.getChildren().add(text);
        root.getChildren().add(new FailingComponent());

        IllegalStateException e = Assertions.assertThrows(IllegalStateException.class,
                () -> vdl.renderView(facesContext, root));
        Assertions.assertEquals("render failed", e.getMessage());

        // the FacesServlet releases the context before the container handles the exception
        ((MockFacesContext) facesContext).setExternalContext(externalContext);
        testExternalContext.release();
    }

    private static class FailingComponent extends UIOutput
    {
        @Override
        public void encodeAll(FacesContext context) throws IOException
        {
            throw new IllegalStateException("render failed");
        }
    }

    private static class BufferedResponse extends MockHttpServletResponse
    {
        private final boolean committed;

        BufferedResponse(boolean committed)
        {
            this.committed = committed;
        }

        @Override
        public boolean isCommitted()
        {
            return committed;
        }

        @Override
        public void resetBuffer()
        {
            if (committed)
            {
                throw new IllegalStateException("Response is already committed");
            }
            try
            {
                ((MockPrintWriter) getWriter()).reset();
            }
            catch (IOException e)
            {
                throw new IllegalStateException(e);
            }
        }

        String getContent() throws IOException
        {
            getWriter().flush();
            return String.valueOf(((MockPrintWriter) getWriter()).content());
        }
    }
}
