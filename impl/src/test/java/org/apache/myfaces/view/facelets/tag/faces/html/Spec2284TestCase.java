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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringWriter;
import java.util.List;

import jakarta.faces.component.UIViewRoot;
import jakarta.faces.context.ResponseWriter;
import jakarta.faces.model.SelectItem;
import jakarta.faces.model.SelectItemGroup;

import org.apache.myfaces.renderkit.html.HtmlResponseWriterImpl;
import org.apache.myfaces.view.facelets.AbstractFaceletTestCase;
import org.junit.jupiter.api.Test;

/**
 * Faces 5.0, spec issue 2284: the pass through attributes of h:selectOneRadio and h:selectManyCheckbox belong on
 * their table or ul, those of f:selectItem and f:selectItems on the input of each item, those of the component which
 * produced a group on the nested table or ul of the group, and those of h:column on each of its cells.
 */
class Spec2284TestCase extends AbstractFaceletTestCase
{
    public static class Category
    {
        private final String name;
        private final List<String> products;

        public Category(String name, List<String> products)
        {
            this.name = name;
            this.products = products;
        }

        public String getName()
        {
            return name;
        }

        public List<String> getProducts()
        {
            return products;
        }
    }

    @Test
    void rendering() throws Exception
    {
        externalContext.getRequestMap().put("plans", List.of("pro", "team"));
        externalContext.getRequestMap().put("categories", List.of(
                new Category("fruit", List.of("apple", "pear")),
                new Category("veggie", List.of("carrot"))));
        externalContext.getRequestMap().put("groups", List.of(
                new SelectItemGroup("g1", null, false, new SelectItem[] { new SelectItem("a1") }),
                new SelectItemGroup("g2", null, false, new SelectItem[] { new SelectItem("b1") })));

        UIViewRoot root = facesContext.getViewRoot();
        vdl.buildView(facesContext, root, "testSpec2284.xhtml");

        StringWriter sw = new StringWriter();
        ResponseWriter writer = new HtmlResponseWriterImpl(sw, "text/html", "UTF-8");
        facesContext.setResponseWriter(writer);
        root.encodeAll(facesContext);
        sw.flush();
        String output = sw.toString();

        // select component on the table/ul only, items on their input
        assertContains(output, "<table id=\"form:radio\" data-select=\"radio\" onclick=\"selectClick()\">");
        assertContains(output, "<input id=\"form:radio:0\" type=\"radio\" name=\"form:radio\" value=\"basic\""
                + " aria-describedby=\"basic-hint\" />");
        assertContains(output, "value=\"pro\" data-plan=\"plan-pro\" />");
        assertContains(output, "value=\"team\" data-plan=\"plan-team\" />");
        assertEquals(1, count(output, "data-select=\"radio\""), output);
        assertEquals(1, count(output, "selectClick()"), output);

        assertContains(output, "<ul id=\"form:checkbox\" data-select=\"checkbox\">");
        assertContains(output, "<input id=\"form:checkbox:0\" type=\"checkbox\" name=\"form:checkbox\""
                + " value=\"basic\" aria-describedby=\"basic-hint\" />");
        assertEquals(1, count(output, "data-select=\"checkbox\""), output);
        assertEquals(4, count(output, "data-plan=\"plan-"), output);

        // f:selectItemGroups: group attributes on the nested table, with var bound to the member,
        // item attributes on the input, with var of the group and of the nested f:selectItems bound
        assertContains(output, "<table id=\"form:radioGroups\"><tr><td>fruit</td></tr><tr><td>"
                + "<table data-category=\"category-fruit\">");
        assertContains(output, "value=\"apple\" data-product=\"fruit-apple\" />");
        assertContains(output, "value=\"pear\" data-product=\"fruit-pear\" />");
        assertContains(output, "value=\"carrot\" data-product=\"veggie-carrot\" />");
        assertContains(output, "<table data-category=\"category-veggie\">");

        assertContains(output, "name=\"form:checkboxGroups\" value=\"none\" data-product=\"fruit-none\" />");
        assertContains(output, "name=\"form:checkboxGroups\" value=\"none\" data-product=\"veggie-none\" />");

        assertContains(output, "<optgroup label=\"fruit\" data-category=\"category-fruit\">");
        assertContains(output, "<option value=\"apple\" data-product=\"fruit-apple\">");
        assertContains(output, "<optgroup label=\"veggie\" data-category=\"category-veggie\">");
        assertContains(output, "<option value=\"carrot\" data-product=\"veggie-carrot\">");

        // group produced by f:selectItems: attributes on the nested table only, not on the items of the group
        assertContains(output, "<table data-group=\"group-g1\">");
        assertContains(output, "<table data-group=\"group-g2\">");
        assertEquals(2, count(output, "data-group="), output);

        // group mode: the input gets the attributes of both the radio and the item, the item wins
        assertContains(output, "<input id=\"form:grouped1\" type=\"radio\" name=\"form:grouped\""
                + " value=\"form:grouped1:x\" data-radio=\"radio\" data-shared=\"item\" data-item=\"x\" />");
        assertContains(output, "<input id=\"form:grouped2\" type=\"radio\" name=\"form:grouped\""
                + " value=\"form:grouped2:y\" data-item=\"y\" />");

        // h:column: on each of its cells
        assertContains(output, "<th scope=\"col\" data-label=\"label-null\">Plan</th>");
        assertContains(output, "<td data-label=\"label-null\">End</td>");
        assertContains(output, "<td data-label=\"label-pro\">");
        assertContains(output, "<td data-label=\"label-team\">");
        assertFalse(output.contains("<table id=\"table\" data-label"), output);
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
