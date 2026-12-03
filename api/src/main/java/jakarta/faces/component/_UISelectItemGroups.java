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
package jakarta.faces.component;

import jakarta.faces.context.FacesContext;
import org.apache.myfaces.buildtools.maven2.plugin.builder.annotation.JSFComponent;

@JSFComponent(clazz = "jakarta.faces.component.UISelectItemGroups",
              template = true,
              name = "f:selectItemGroups",
              bodyContent = "empty")
abstract class _UISelectItemGroups extends UISelectItems
{

    static public final String COMPONENT_FAMILY = "jakarta.faces.SelectItems";
    static public final String COMPONENT_TYPE = "jakarta.faces.SelectItemGroups";

    /**
     * Returns a {@link jakarta.faces.model.SelectItemGroup} for each member of the value of this component.
     * The value of each group is the member that produced it, regardless of the itemValue attribute,
     * and its select items are created from the UISelectItem and UISelectItems children
     * while the member is exposed under the var of this component.
     */
    @Override
    public Object getValue() {
        FacesContext context = getFacesContext();
        java.util.List<jakarta.faces.model.SelectItemGroup> groups = new java.util.ArrayList<>();

        org.apache.myfaces.core.api.shared.SelectItemsUtil.createSelectItems(context,
                this,
                super.getValue(),
                jakarta.faces.model.SelectItemGroup::new,
                selectItemGroup ->
        {
            selectItemGroup.setSelectItems(
                    org.apache.myfaces.core.api.shared.SelectItemsUtil.collectSelectItems(context, this));
            groups.add(selectItemGroup);
        });
        
        return groups;
    }
}
