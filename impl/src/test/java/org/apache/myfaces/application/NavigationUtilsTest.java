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

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.myfaces.core.api.shared.NavigationUtils;
import org.apache.myfaces.test.base.junit.AbstractFacesTestCase;
import org.junit.jupiter.api.Test;

class NavigationUtilsTest extends AbstractFacesTestCase
{
    @Test
    void containsExpression()
    {
        assertTrue(NavigationUtils.containsExpression("#{bean.value}"));
        assertTrue(NavigationUtils.containsExpression("${bean.value}"));
        assertTrue(NavigationUtils.containsExpression("a#{bean.value}b"));
        assertFalse(NavigationUtils.containsExpression("plain"));
        assertFalse(NavigationUtils.containsExpression("#"));
        assertFalse(NavigationUtils.containsExpression("{}"));
        assertFalse(NavigationUtils.containsExpression(""));
        assertFalse(NavigationUtils.containsExpression(null));
    }

    @Test
    void evaluatedNavigationParameters()
    {
        externalContext.getRequestMap().put("a", "valueA");
        externalContext.getRequestMap().put("b", "valueB");

        Map<String, List<String>> parameters = new HashMap<>();
        parameters.put("deferred", Arrays.asList("#{a}"));
        parameters.put("immediate", Arrays.asList("${b}"));
        parameters.put("literal", Arrays.asList("text"));
        parameters.put("withNull", Arrays.asList(null, "#{a}"));

        Map<String, List<String>> evaluated =
                NavigationUtils.getEvaluatedNavigationParameters(facesContext, parameters);

        assertEquals(Arrays.asList("valueA"), evaluated.get("deferred"));
        assertEquals(Arrays.asList("valueB"), evaluated.get("immediate"));
        assertSame(parameters.get("literal"), evaluated.get("literal"));
        assertEquals(Arrays.asList("valueA"), evaluated.get("withNull"));
        // the given parameters must not be changed
        assertEquals(Arrays.asList("#{a}"), parameters.get("deferred"));
    }

    @Test
    void evaluatedNavigationParametersEmpty()
    {
        assertNull(NavigationUtils.getEvaluatedNavigationParameters(facesContext, null));
        Map<String, List<String>> empty = Collections.emptyMap();
        assertSame(empty, NavigationUtils.getEvaluatedNavigationParameters(facesContext, empty));
    }
}
