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
package org.apache.myfaces.application.flow;

import jakarta.faces.application.StateManager;
import jakarta.faces.component.UICommand;
import jakarta.faces.flow.Flow;

import org.apache.myfaces.test.core.AbstractMyFacesCDIRequestTestCase;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * MYFACES-4790: flows defined in /WEB-INF/[flowName]/[flowName]-flow.xml, with the views in /[flowName]/.
 */
public class WebInfFlowDefinitionTest extends AbstractMyFacesCDIRequestTestCase
{
    @Override
    protected String getWebappResourcePath()
    {
        return "org/apache/myfaces/application/flow/webinf/";
    }

    @Override
    protected void setUpWebConfigParams() throws Exception
    {
        super.setUpWebConfigParams();
        servletContext.addInitParameter("org.apache.myfaces.annotation.SCAN_PACKAGES",
                "org.apache.myfaces.application.flow");
        servletContext.addInitParameter(StateManager.STATE_SAVING_METHOD_PARAM_NAME,
                StateManager.STATE_SAVING_METHOD_CLIENT);
        servletContext.addInitParameter("jakarta.faces.CLIENT_WINDOW_MODE", "url");
    }

    @Test
    public void definitionWithoutStartNode() throws Exception
    {
        enterFlow("flowA");

        assertCurrentFlow("flowA");
        Assertions.assertEquals("/flowA/flowA.xhtml", facesContext.getViewRoot().getViewId());
    }

    @Test
    public void emptyDefinition() throws Exception
    {
        enterFlow("flowB");

        assertCurrentFlow("flowB");
        Assertions.assertEquals("/flowB/flowB.xhtml", facesContext.getViewRoot().getViewId());
    }

    @Test
    public void missingStartNodeViewStaysOnCurrentView() throws Exception
    {
        // /flowC/flowC.xhtml does not exist, /flowC.xhtml is not part of the flow
        enterFlow("flowC");

        Assertions.assertNull(facesContext.getApplication().getFlowHandler().getCurrentFlow(facesContext));
        Assertions.assertEquals("/index.xhtml", facesContext.getViewRoot().getViewId());
    }

    private void enterFlow(String flowId) throws Exception
    {
        startViewRequest("/index.xhtml");
        processLifecycleExecute();
        renderResponse();

        client.submit((UICommand) facesContext.getViewRoot().findComponent("mainForm:" + flowId));
        processLifecycleExecute();
    }

    private void assertCurrentFlow(String flowId)
    {
        Flow currentFlow = facesContext.getApplication().getFlowHandler().getCurrentFlow(facesContext);
        Assertions.assertNotNull(currentFlow);
        Assertions.assertEquals(flowId, currentFlow.getId());
    }
}
