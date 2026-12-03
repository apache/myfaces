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
package org.apache.myfaces.view.facelets.tag.faces.html;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringWriter;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import jakarta.faces.application.StateManager;
import jakarta.faces.component.UIComponent;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.context.ResponseWriter;
import jakarta.faces.view.facelets.FacetHandler;

import org.apache.myfaces.renderkit.html.HtmlResponseWriterImpl;
import org.apache.myfaces.view.facelets.AbstractFaceletTestCase;
import org.junit.jupiter.api.Test;

/**
 * Faces 5.0, spec issue 2032: the pass through attributes of f:facet belong to the tag, not to the facet component.
 * They are stored under {@link FacetHandler#PASS_THROUGH_ATTRIBUTES_KEY} and rendered on the element which the
 * renderer starts around the facet. The facet component renders only its own pass through attributes.
 */
class Spec2032TestCase extends AbstractFaceletTestCase
{
    private UIViewRoot buildView() throws Exception
    {
        externalContext.getRequestMap().put("items", List.of("one"));
        externalContext.getRequestMap().put("rows", List.of(1, 2));

        UIViewRoot root = facesContext.getViewRoot();
        vdl.buildView(facesContext, root, "testSpec2032.xhtml");
        return root;
    }

    private String encode(UIViewRoot root) throws Exception
    {
        StringWriter sw = new StringWriter();
        ResponseWriter writer = new HtmlResponseWriterImpl(sw, "text/html", "UTF-8");
        facesContext.setResponseWriter(writer);
        root.encodeAll(facesContext);
        sw.flush();
        return sw.toString();
    }

    @Test
    void lookup() throws Exception
    {
        UIViewRoot root = buildView();

        UIComponent header = root.findComponent("mixed").getChildren().get(0).getFacet("header");
        Map<String, Object> attributes = FacetHandler.getPassThroughAttributes(header);
        assertEquals("{title=facet}", new TreeMap<>(attributes).toString());
        assertThrows(UnsupportedOperationException.class, () -> attributes.put("title", "changed"));

        // not merged into those of the facet component itself
        assertEquals("{lang=en}", new TreeMap<>(header.getPassThroughAttributes()).toString());

        // a component which no f:facet created
        assertTrue(FacetHandler.getPassThroughAttributes(root.findComponent("mixed")).isEmpty());

        // f:facet with pass through attributes but no child: an automatically created UIPanel
        UIComponent empty = root.findComponent("table").getChildren().get(0).getFacet("header");
        assertEquals("jakarta.faces.Panel", empty.getFamily());
        assertEquals(null, empty.getRendererType());
        assertEquals("{class=icon-header, style=color: green;}",
                new TreeMap<>(FacetHandler.getPassThroughAttributes(empty)).toString());
    }

    @Test
    void rendering() throws Exception
    {
        String output = encode(buildView());

        // table header facet, column header without child, column footer with styleClass, column header with text
        assertContains(output, "<th scope=\"colgroup\" colspan=\"2\" role=\"banner\">header</th>");
        assertContains(output, "<th scope=\"col\" class=\"icon-header\" style=\"color: green;\"></th>");
        assertContains(output, "<td class=\"my-footer\" style=\"font-size: 8px;\">footer</td>");
        assertContains(output, "<th scope=\"col\" title=\"tooltip\">col2</th>");

        // single child: the facet tag's attributes on the th, the child's own on its span only
        assertContains(output, "<th scope=\"col\" title=\"facet\"><span id=\"mixed:own\" lang=\"en\">own</span></th>");

        // several children: wrapped in a UIPanel which renders no element
        assertContains(output, "<th scope=\"col\" title=\"facet\"><span id=\"multi:first\" lang=\"en\">first</span>"
                + "<span id=\"multi:second\" dir=\"ltr\">second</span></th>");

        // every row of a UIData which preserves its row state
        assertEquals(2, count(output, "title=\"row\""), output);

        // colgroups: no element is started around the facet, so nothing is rendered
        assertFalse(output.contains("title=\"colgroups\""), output);
        assertEquals(2, count(output, "<colgroup>"), output);
        assertContains(output, "<caption title=\"caption\">caption</caption>");
    }

    @Test
    void renderingRowStatePreservedAfterMarkInitialState() throws Exception
    {
        // With partial state saving, UIData resets the transient state of its descendants on each row change
        // once the initial state is marked. The pass through attributes of the f:facet must survive that.
        UIViewRoot root = buildView();
        facesContext.getAttributes().put(StateManager.IS_BUILDING_INITIAL_STATE, Boolean.TRUE);
        try
        {
            root.markInitialState();
        }
        finally
        {
            facesContext.getAttributes().remove(StateManager.IS_BUILDING_INITIAL_STATE);
        }

        String output = encode(root);
        assertContains(output, "<table id=\"rows:0:grid\"><thead><tr><th scope=\"colgroup\" colspan=\"1\" title=\"row\">");
        assertContains(output, "<table id=\"rows:1:grid\"><thead><tr><th scope=\"colgroup\" colspan=\"1\" title=\"row\">");
    }

    private static void assertContains(String output, String expected)
    {
        assertTrue(output.contains(expected), () -> "Missing: " + expected + "\n" + output);
    }

    private static int count(String output, String part)
    {
        return output.split(java.util.regex.Pattern.quote(part), -1).length - 1;
    }
}
