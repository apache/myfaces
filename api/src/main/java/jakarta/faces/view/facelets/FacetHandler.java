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
package jakarta.faces.view.facelets;

import java.util.Collections;
import java.util.Map;

import jakarta.faces.component.TransientStateHelper;
import jakarta.faces.component.UIComponent;

/**
 * @since 2.0
 */
public interface FacetHandler
{
    /**
     * The key under which the runtime stores the pass through attributes of the <code>&lt;f:facet&gt;</code> tag
     * as a <code>Map</code> in the {@link TransientStateHelper} of the facet component. The keys and values of this
     * <code>Map</code> are the same as in {@link UIComponent#getPassThroughAttributes()}.
     *
     * @since 5.0
     */
    String PASS_THROUGH_ATTRIBUTES_KEY = "jakarta.faces.FACET_PASSTHROUGH_ATTRIBUTES";

    /**
     * Returns the pass through attributes of the <code>&lt;f:facet&gt;</code> tag which created the given facet
     * component. These are not the pass through attributes of the facet component itself. A renderer writes them on
     * the element which it starts around the facet, not on the markup of the facet component.
     *
     * @param facet the facet component
     * @return an unmodifiable <code>Map</code> of the pass through attributes stored under
     *         {@link #PASS_THROUGH_ATTRIBUTES_KEY}, or an empty <code>Map</code> if there are none.
     * @throws NullPointerException if <code>facet</code> is <code>null</code>
     *
     * @since 5.0
     */
    @SuppressWarnings("unchecked")
    static Map<String, Object> getPassThroughAttributes(UIComponent facet)
    {
        TransientStateHelper helper = facet.getTransientStateHelper(false);
        Object attributes = helper != null ? helper.getTransient(PASS_THROUGH_ATTRIBUTES_KEY) : null;
        return attributes != null
                ? Collections.unmodifiableMap((Map<String, Object>) attributes)
                : Collections.emptyMap();
    }

    public String getFacetName(FaceletContext ctx);
}
