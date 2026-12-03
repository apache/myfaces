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
package org.apache.myfaces.renderkit.html.util;

import jakarta.faces.application.ProjectStage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jakarta.faces.component.UIComponent;
import jakarta.faces.component.UIInput;
import jakarta.faces.component.UISelectItem;
import jakarta.faces.component.UISelectItemGroups;
import jakarta.faces.component.UISelectItems;
import jakarta.faces.component.UISelectMany;
import jakarta.faces.component.UISelectOne;
import jakarta.faces.context.FacesContext;
import jakarta.faces.context.ResponseWriter;
import jakarta.faces.convert.Converter;
import jakarta.faces.model.SelectItem;
import jakarta.faces.model.SelectItemGroup;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.apache.myfaces.core.api.shared.AttributeUtils;
import org.apache.myfaces.core.api.shared.SelectItemsIterator;
import org.apache.myfaces.core.api.shared.SelectItemsUtil;
import org.apache.myfaces.core.api.shared.lang.CollectionUtils;
import static org.apache.myfaces.renderkit.html.util.HtmlRendererUtils.isHideNoSelectionOption;

/**
 * Utility methods to manipulate SelectItem/SelectItems
 */
public class SelectItemsUtils
{
    private static final Logger LOGGER = Logger.getLogger(SelectItemsUtils.class.getName());
    private static final char TABULATOR = '\t';

    public static List<SelectItemInfo> getSelectItemInfoList(UISelectMany uiSelectMany, FacesContext facesContext)
    {
        List<SelectItemInfo> list = new ArrayList<>();

        for (SelectItemsIterator iter = new SelectItemsIterator(uiSelectMany, facesContext); iter.hasNext();)
        {
            list.add(new SelectItemInfo(iter.next(), iter.getCurrentComponent(), iter.getCurrentValue()));
        }
        return list;
    }

    public static List<SelectItemInfo> getSelectItemInfoList(UISelectOne uiSelectOne, FacesContext facesContext)
    {
        List<SelectItemInfo> list = new ArrayList<>();
        for (SelectItemsIterator iter = new SelectItemsIterator(uiSelectOne, facesContext); iter.hasNext();)
        {
            list.add(new SelectItemInfo(iter.next(), iter.getCurrentComponent(), iter.getCurrentValue()));
        }
        return list;
    }
    
    public static void renderSelectOptions(FacesContext context,
            UIComponent component, Converter converter, Set lookupSet,
            List<SelectItemInfo> selectItemList) throws IOException
    {
        AtomicBoolean anyItemSelected = null;
        if (component instanceof UISelectOne && context.isProjectStage(ProjectStage.Development))
        {
            anyItemSelected = new AtomicBoolean(false);
        }

        internalRenderSelectOptions(context, component, converter, lookupSet, selectItemList, anyItemSelected);

        if (anyItemSelected != null && anyItemSelected.get() == false)
        {
            LOGGER.log(Level.WARNING, "UISelectOne[clientId={0}, value={1}] rendered without selection. "
                    + "The first item will be displayed as selected, which could lead to unexpected behaviors.",
                    new Object[] { component.getClientId(context), ((UIInput) component).getValue() });
        }
    }
    
    protected static void internalRenderSelectOptions(FacesContext context,
            UIComponent component, Converter converter, Set lookupSet,
            List<SelectItemInfo> selectItemList, AtomicBoolean anyItemSelected) throws IOException
    {
        ResponseWriter writer = context.getResponseWriter();
        // check for the hideNoSelectionOption attribute
        boolean hideNoSelectionOption = isHideNoSelectionOption(component);
        boolean componentDisabled = HtmlRendererUtils.isDisabled(component);

        for (int i = 0; i < selectItemList.size(); i++)
        {
            SelectItemInfo selectItemInfo = selectItemList.get(i);
            SelectItem selectItem = selectItemInfo.getItem();
            if (selectItem instanceof SelectItemGroup)
            {
                // the var stays bound until the start tag is closed, which is when the writer
                // evaluates the pass through attributes
                executeInVarScope(context, selectItemInfo, () ->
                {
                    writer.startElement(HTML.OPTGROUP_ELEM, selectItemInfo.getComponent());
                    writer.writeAttribute(HTML.LABEL_ATTR, selectItem.getLabel(), null);

                    internalRenderSelectOptions(context, component, converter, lookupSet,
                            getGroupItemInfoList(context, selectItemInfo), anyItemSelected);
                    writer.endElement(HTML.OPTGROUP_ELEM);
                });
            }
            else
            {
                String itemStrValue = org.apache.myfaces.core.api.shared.SharedRendererUtils
                        .getConvertedStringValue(context, component, converter, selectItem);
                boolean selected = lookupSet.contains(itemStrValue); 
                //TODO/FIX: we always compare the String values, better fill lookupSet with Strings 
                //only when useSubmittedValue==true, else use the real item value Objects

                // IF the hideNoSelectionOption attribute of the component is true
                // AND this selectItem is the "no selection option"
                // AND there are currently selected items 
                // AND this item (the "no selection option") is not selected
                // (if there is currently no value on UISelectOne, lookupSet contains "")
                if (hideNoSelectionOption && selectItem.isNoSelectionOption()
                        && !lookupSet.isEmpty()
                        && !(lookupSet.size() == 1 && lookupSet.contains(""))
                        && !selected)
                {
                    // do not render this selectItem
                    continue;
                }

                writer.write(TABULATOR);

                executeInVarScope(context, selectItemInfo, () ->
                {
                    writer.startElement(HTML.OPTION_ELEM, selectItemInfo.getComponent());
                    if (itemStrValue != null)
                    {
                        writer.writeAttribute(HTML.VALUE_ATTR, itemStrValue, null);
                    }
                    else
                    {
                        writer.writeAttribute(HTML.VALUE_ATTR, "", null);
                    }

                    if (selected)
                    {
                        if (anyItemSelected != null)
                        {
                            anyItemSelected.set(true);
                        }
                        writer.writeAttribute(HTML.SELECTED_ATTR, HTML.SELECTED_ATTR, null);
                    }

                    boolean disabled = selectItem.isDisabled();
                    if (disabled)
                    {
                        writer.writeAttribute(HTML.DISABLED_ATTR, HTML.DISABLED_ATTR, null);
                    }

                    String labelClass = null;
                    if (componentDisabled || disabled)
                    {
                        labelClass = (String) component.getAttributes().get(ComponentAttrs.DISABLED_CLASS_ATTR);
                    }
                    else
                    {
                        labelClass = (String) component.getAttributes().get(ComponentAttrs.ENABLED_CLASS_ATTR);
                    }
                    if (labelClass != null)
                    {
                        writer.writeAttribute("class", labelClass, "labelClass");
                    }

                    boolean escape = AttributeUtils.getBooleanAttribute(component, ComponentAttrs.ESCAPE_ATTR, false);
                    // default is to escape
                    // In Faces 1.2, when a SelectItem is created, by default selectItem.isEscape() returns true
                    //(this propertyis not available on Faces 1.1).
                    // so, if we found a escape property on the component set to true, escape every item,
                    // but if not check if isEscape() = true first.
                    if (escape || selectItem.isEscape())
                    {
                        String label = selectItem.getLabel();
                        writer.writeText(label == null ? "" : label, null);
                    }
                    else
                    {
                        writer.write(selectItem.getLabel());
                    }

                    writer.endElement(HTML.OPTION_ELEM);
                });
            }
        }
    }


    /**
     * Callback which renders markup.
     */
    @FunctionalInterface
    public interface RenderCallback
    {
        void render() throws IOException;
    }

    /**
     * Runs the callback while the value of the given item is exposed under the var of the
     * UISelectItems or UISelectItemGroups which produced it, so the pass through attributes of that component
     * can refer to the current element (Faces spec issue 2284).
     * The callback must close the start tag of the element it starts with that component, because the
     * ResponseWriter evaluates its pass through attributes at that moment.
     */
    public static void executeInVarScope(FacesContext context, SelectItemInfo selectItemInfo,
            RenderCallback callback) throws IOException
    {
        String var = getVar(selectItemInfo == null ? null : selectItemInfo.getComponent());
        if (var == null || var.isBlank())
        {
            callback.render();
            return;
        }

        Map<String, Object> requestMap = context.getExternalContext().getRequestMap();
        boolean hadOldValue = requestMap.containsKey(var);
        Object oldValue = requestMap.put(var, selectItemInfo.getValue());
        try
        {
            callback.render();
        }
        finally
        {
            if (hadOldValue)
            {
                requestMap.put(var, oldValue);
            }
            else
            {
                requestMap.remove(var);
            }
        }
    }

    private static String getVar(UIComponent component)
    {
        if (component instanceof UISelectItems uiSelectItems
                && (component instanceof UISelectItemGroups || component.getParent() instanceof UISelectItemGroups))
        {
            // same var as used by UISelectItemGroups#getValue() to create the groups and their items
            return SelectItemsUtil.getVar(uiSelectItems);
        }
        if (component instanceof UISelectItems)
        {
            return (String) component.getAttributes().get(ComponentAttrs.VAR_ATTR);
        }
        return null;
    }

    /**
     * Returns the items of the given group (Faces spec issue 2284):
     * <ul>
     * <li>for a group produced by UISelectItemGroups, each item with the nested UISelectItem or UISelectItems that
     * produced it and the element exposed under its var. Must be called while the member of the group
     * is exposed under the var of the UISelectItemGroups.</li>
     * <li>for any other group, each item without a component, because the component which produced the group
     * applies to the group only.</li>
     * </ul>
     */
    public static List<SelectItemInfo> getGroupItemInfoList(FacesContext context, SelectItemInfo groupInfo)
    {
        SelectItem[] selectItems = ((SelectItemGroup) groupInfo.getItem()).getSelectItems();
        if (selectItems == null)
        {
            return new ArrayList<>(0);
        }

        List<SelectItemInfo> producers = null;
        if (groupInfo.getComponent() instanceof UISelectItemGroups selectItemGroups)
        {
            producers = getGroupItemProducers(selectItemGroups);
        }

        List<SelectItemInfo> list = new ArrayList<>(selectItems.length);
        for (int i = 0; i < selectItems.length; i++)
        {
            // the producers mirror SelectItemsUtil#collectSelectItems, so they match the items one by one,
            // unless the value of a nested UISelectItems changed in the meantime
            if (producers != null && producers.size() == selectItems.length)
            {
                SelectItemInfo producer = producers.get(i);
                list.add(new SelectItemInfo(selectItems[i], producer.getComponent(), producer.getValue()));
            }
            else
            {
                list.add(new SelectItemInfo(selectItems[i], null));
            }
        }
        return list;
    }

    /**
     * Walks the children of the UISelectItemGroups like SelectItemsUtil#collectSelectItems does.
     */
    private static List<SelectItemInfo> getGroupItemProducers(UISelectItemGroups selectItemGroups)
    {
        List<SelectItemInfo> producers = new ArrayList<>();
        int childCount = selectItemGroups.getChildCount();
        for (int i = 0; i < childCount; i++)
        {
            UIComponent child = selectItemGroups.getChildren().get(i);
            if (child instanceof UISelectItems uiSelectItems)
            {
                CollectionUtils.forEach(uiSelectItems.getValue(),
                        value -> producers.add(new SelectItemInfo(null, uiSelectItems, value)));
            }
            else if (child instanceof UISelectItem)
            {
                producers.add(new SelectItemInfo(null, child));
            }
        }
        return producers;
    }

}
