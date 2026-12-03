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
package org.apache.myfaces.view.facelets.tag;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.el.ExpressionFactory;
import jakarta.faces.application.ProjectStage;
import jakarta.faces.application.ViewHandler;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.render.RenderKitFactory;
import jakarta.faces.view.facelets.TagException;

import org.apache.myfaces.config.webparameters.MyfacesConfig;
import org.apache.myfaces.view.facelets.AbstractFaceletTestCase;
import org.junit.jupiter.api.Test;

/**
 * Spec 1904: an attribute declared as required, either via {@code <required>true</required>} on a tag file in a
 * {@code *.taglib.xml} or via {@code <cc:attribute required="true">} on a composite component, must be supplied
 * by the page author, otherwise a {@link TagException} is thrown. This applies to every project stage, so the
 * tests run in {@link ProjectStage#Production}.
 */
public abstract class AbstractSpec1904RequiredAttributeTestCase extends AbstractFaceletTestCase
{

    /**
     * @return whether {@link MyfacesConfig#STRICT_JSF_2_FACELETS_COMPATIBILITY} is enabled for this run
     */
    protected abstract boolean strictJsf2FaceletsCompatibility();

    @Override
    protected void setUpServletObjects() throws Exception
    {
        super.setUpServletObjects();
        servletContext.addInitParameter(ProjectStage.PROJECT_STAGE_PARAM_NAME, ProjectStage.Production.name());
        servletContext.addInitParameter(ViewHandler.FACELETS_LIBRARIES_PARAM_NAME, "/spec1904.taglib.xml");
        servletContext.addInitParameter(MyfacesConfig.STRICT_JSF_2_FACELETS_COMPATIBILITY,
                Boolean.toString(strictJsf2FaceletsCompatibility()));
    }

    @Override
    protected ExpressionFactory createExpressionFactory()
    {
        return new org.apache.el.ExpressionFactoryImpl();
    }

    @Test
    public void tagFileRequiredAttributeSupplied() throws Exception
    {
        String out = buildAndRender("spec1904_tagFileSupplied.xhtml");
        assertTrue(out.contains("tagFile:supplied"), () -> out);
    }

    @Test
    public void tagFileRequiredAttributeOmitted() throws Exception
    {
        assertRequiredAttributeMissing("spec1904_tagFileOmitted.xhtml", "tagFile");
    }

    @Test
    public void compositeRequiredAttributeSupplied() throws Exception
    {
        String out = buildAndRender("spec1904_compositeSupplied.xhtml");
        assertTrue(out.contains("composite:supplied:default"), () -> out);
    }

    @Test
    public void compositeRequiredAttributeOmitted() throws Exception
    {
        String message = assertRequiredAttributeMissing("spec1904_compositeOmitted.xhtml", "compositeComponent");
        // a declared default satisfies a required attribute
        assertFalse(message.contains("requiredWithDefault"), message);
    }

    @Test
    public void compositeRequiredAttributeSuppliedByFAttribute() throws Exception
    {
        String out = buildAndRender("spec1904_compositeFAttribute.xhtml");
        assertTrue(out.contains("composite:viaFAttribute:default"), () -> out);
    }

    /**
     * The result of the check is cached per handler outside of Development, make sure every new view
     * is still checked correctly.
     */
    @Test
    public void compositeRequiredAttributeRepeatedBuilds() throws Exception
    {
        for (int i = 0; i < 2; i++)
        {
            String supplied = buildAndRender("spec1904_compositeSupplied.xhtml");
            assertTrue(supplied.contains("composite:supplied:default"), () -> supplied);

            String viaFAttribute = buildAndRender("spec1904_compositeFAttribute.xhtml");
            assertTrue(viaFAttribute.contains("composite:viaFAttribute"), () -> viaFAttribute);

            assertRequiredAttributeMissing("spec1904_compositeOmitted.xhtml", "compositeComponent");
        }
    }

    private String buildAndRender(String viewId) throws Exception
    {
        UIViewRoot root = new UIViewRoot();
        root.setViewId("/" + viewId);
        root.setRenderKitId(RenderKitFactory.HTML_BASIC_RENDER_KIT);
        facesContext.setViewRoot(root);
        vdl.buildView(facesContext, root, viewId);
        return render(root);
    }

    private String assertRequiredAttributeMissing(String viewId, String tagName)
    {
        Throwable thrown = assertThrows(Throwable.class, () -> buildAndRender(viewId));

        TagException tagException = null;
        for (Throwable t = thrown; t != null && tagException == null; t = t.getCause())
        {
            if (t instanceof TagException te)
            {
                tagException = te;
            }
        }

        assertNotNull(tagException, () -> "Expected a TagException but got " + thrown);
        String message = tagException.getMessage();
        assertTrue(message.contains("requiredAttribute"), message);
        assertTrue(message.contains(tagName), message);
        return message;
    }
}
