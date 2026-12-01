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
package org.apache.myfaces.shared.renderkit.html.util;

import org.junit.Assert;
import org.junit.Test;

public class JavascriptUtilsEncodeStringTest
{
    @Test
    public void testEncodeString()
    {
        Assert.assertEquals("plain value 123", JavascriptUtils.encodeString("plain value 123"));
        Assert.assertEquals("\\u003c/x\\u003e\\u003cy\\u003e", JavascriptUtils.encodeString("</x><y>"));
        Assert.assertEquals("\\'\\\"\\\\\\n\\r", JavascriptUtils.encodeString("'\"\\\n\r"));
        Assert.assertEquals("\\u0026\\u2028\\u2029\\u0009\\u007f",
                JavascriptUtils.encodeString("&\u2028\u2029\t\u007f"));
    }
}
