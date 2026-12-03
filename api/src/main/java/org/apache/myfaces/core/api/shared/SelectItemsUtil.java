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
package org.apache.myfaces.core.api.shared;

import jakarta.faces.component.UIComponent;
import jakarta.faces.component.UISelectItem;
import jakarta.faces.component.UISelectItems;
import jakarta.faces.context.FacesContext;
import jakarta.faces.convert.Converter;
import jakarta.faces.model.SelectItem;
import jakarta.faces.model.SelectItemGroup;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.apache.myfaces.core.api.shared.lang.ClassUtils;
import org.apache.myfaces.core.api.shared.lang.CollectionUtils;

public class SelectItemsUtil
{
    public static final String ATTR_ITEM_VALUE = "itemValue";
    public static final String ATTR_ITEM_LABEL = "itemLabel";
    public static final String ATTR_ITEM_DESCRIPTION = "itemDescription";
    public static final String ATTR_ITEM_DISABLED = "itemDisabled";
    public static final String ATTR_ITEM_LABEL_ESCAPED = "itemLabelEscaped";
    public static final String ATTR_NO_SELECTION_VALUE = "noSelectionValue";
    public static final String ATTR_NO_SELECTION_OPTION = "noSelectionOption";
    public static final String ATTR_VAR = "var";
    
    public static <S extends SelectItem> S createSelectItem(UISelectItem uiSelectItem, Supplier<S> supplier)
    {
        Object value = uiSelectItem.getItemValue();
 
        String label = uiSelectItem.getItemLabel();
        if (label == null && value != null)
        {
            label = value.toString();
        }

        S selectItem = supplier.get();
        selectItem.setValue(value);
        selectItem.setLabel(label);
        selectItem.setDescription(uiSelectItem.getItemDescription());
        selectItem.setDisabled(uiSelectItem.isItemDisabled());
        selectItem.setEscape(uiSelectItem.isItemEscaped());
        selectItem.setNoSelectionOption(uiSelectItem.isNoSelectionOption());
        
        return selectItem;
    }
    
    public static <S extends SelectItem> S createSelectItem(UIComponent component, Object value, Supplier<S> supplier)
    {
        return createSelectItem(component, value, null, supplier);
    }

    /**
     * Creates a SelectItem for an entry of a Map value of UISelectItems (see Faces spec issue 772):
     * without itemValue the value is the entry's value, without itemLabel the label is the entry's key
     * converted to a String, or an empty String for a null key.
     * The caller is responsible for exposing the entry under the "var" key.
     */
    public static <S extends SelectItem> S createSelectItemFromMapEntry(UIComponent component, Map.Entry<?, ?> entry,
            Supplier<S> supplier)
    {
        Object key = entry.getKey();
        return createSelectItem(component, entry.getValue(), key == null ? "" : key.toString(), supplier);
    }

    private static <S extends SelectItem> S createSelectItem(UIComponent component, Object value,
            String defaultLabel, Supplier<S> supplier)
    {
        // check new params of SelectItems (since 2.0): itemValue, itemLabel, itemDescription,...
        // Note that according to the spec UISelectItems does not provide Getter and Setter
        // methods for this values, so we have to use the attribute map
        Map<String, Object> attributes = component.getAttributes();

        // check the itemValue attribute
        Object itemValue = getItemValue(attributes, value);

        // Spec: When iterating over the select items, toString()
        // must be called on the string rendered attribute values
        Object itemLabel = attributes.get(ATTR_ITEM_LABEL);
        if (itemLabel == null)
        {
            if (defaultLabel != null)
            {
                itemLabel = defaultLabel;
            }
            else if (itemValue != null)
            {
                itemLabel = itemValue.toString();
            }
        }
        else
        {
            itemLabel = itemLabel.toString();
        }

        Object itemDescription = attributes.get(ATTR_ITEM_DESCRIPTION);
        if (itemDescription != null)
        {
            itemDescription = itemDescription.toString();
        }

        boolean itemDisabled = AttributeUtils.getBooleanAttribute(component,
                ATTR_ITEM_DISABLED, false);
        boolean itemLabelEscaped = AttributeUtils.getBooleanAttribute(component,
                ATTR_ITEM_LABEL_ESCAPED, true);
        Object noSelectionValue = attributes.get(ATTR_NO_SELECTION_VALUE);

        S selectItem = supplier.get();
        selectItem.setValue(itemValue);
        selectItem.setLabel((String) itemLabel);
        selectItem.setDescription((String) itemDescription);
        selectItem.setDisabled(itemDisabled);
        selectItem.setEscape(itemLabelEscaped);
        selectItem.setNoSelectionOption(Objects.equals(itemValue, noSelectionValue));

        return selectItem;
    }

    public static SelectItem updateSelectItem(UISelectItems uiSelectItems, SelectItem value)
    {
        if (value instanceof SelectItemGroup)
        {
            return value;
        }

        Map<String, Object> attrs = uiSelectItems.getAttributes();

        Object itemLabel = attrs.get(ATTR_ITEM_LABEL);
        if (itemLabel != null)
        {
            value.setLabel(String.valueOf(itemLabel));
        }

        Object itemDisabled = attrs.get(ATTR_ITEM_DISABLED);
        if (itemDisabled != null)
        {
            value.setDisabled(Boolean.parseBoolean(itemDisabled.toString()));
        }

        Object itemEscaped = attrs.get(ATTR_ITEM_LABEL_ESCAPED);
        if (itemEscaped != null)
        {
            value.setEscape(Boolean.parseBoolean(itemEscaped.toString()));
        }

        Object noSelection = attrs.get(ATTR_NO_SELECTION_OPTION);
        if (noSelection != null)
        {
            value.setNoSelectionOption(Boolean.parseBoolean(noSelection.toString()));
        }

        Object itemDescription = attrs.get(ATTR_ITEM_DESCRIPTION);
        if (itemDescription != null)
        {
            value.setDescription(String.valueOf(itemDescription));
        }

        return value;
    }

    public static List<SelectItem> collectSelectItems(FacesContext context, UIComponent component)
    {
        List<SelectItem> items = new ArrayList<>();

        int childCount = component.getChildCount();
        if (childCount == 0)
        {
            return items;
        }
        List<UIComponent> children = component.getChildren();
        for (int i = 0; i < childCount; i++)
        {
            UIComponent child = children.get(i);
            if (child instanceof UISelectItems uiSelectItems)
            {
                createSelectItems(context, uiSelectItems, uiSelectItems.getValue(), SelectItem::new, items::add);
            }
            else if (child instanceof UISelectItem)
            {
                items.add(createSelectItem(child, null, SelectItem::new));
            }
        }
        return items;
    }
    
    public static <S extends SelectItem> void createSelectItems(FacesContext context, UISelectItems component,
            Object values, Supplier<S> supplier, Consumer<S> callback)
    {
        String var = getVar(component);
        boolean mapValue = values instanceof Map;

        // for a Map, CollectionUtils.forEach iterates the Map.Entry instances,
        // so the entry is exposed under var (Faces spec issue 772)
        CollectionUtils.forEach(values, value ->
        {
            VarUtils.executeInScope(context, var, value, () ->
            {
                S selectItem = mapValue
                        ? createSelectItemFromMapEntry(component, (Map.Entry<?, ?>) value, supplier)
                        : createSelectItem(component, value, supplier);
                if (selectItem instanceof SelectItemGroup)
                {
                    // a group has no value of its own: its value is the item that produced it,
                    // even when itemValue is set (see UISelectItemGroups#getValue())
                    selectItem.setValue(value);
                }
                callback.accept(selectItem);

                return null;
            });
        });
    }
    
    /**
     * @return the var under which {@link #createSelectItems} exposes each element of the given UISelectItems,
     * defaulting to "item"
     */
    public static String getVar(UISelectItems component)
    {
        Object var = component.getAttributes().get(ATTR_VAR);
        return var != null ? (String) var : "item";
    }

    private static Object getItemValue(Map<String, Object> attributes, Object defaultValue)
    {
        Object itemValue = attributes.get(ATTR_ITEM_VALUE);
        return itemValue != null || attributes.containsKey(ATTR_ITEM_VALUE) ? itemValue : defaultValue;
    }
    
    /**
     * @param context the faces context
     * @param uiComponent the component instance
     * @param value the value to check
     * @param converter a converter instance
     * @param iterator contains instances of SelectItem
     * @return if the value of a selectitem is equal to the given value
     */
    public static boolean matchValue(FacesContext context,
            UIComponent uiComponent, Object value,
            Iterator<SelectItem> iterator, Converter converter)
    {
        while (iterator.hasNext())
        {
            SelectItem item = iterator.next();
            if (item instanceof SelectItemGroup itemgroup)
            {
                SelectItem[] selectItems = itemgroup.getSelectItems();
                if (selectItems != null
                        && selectItems.length > 0
                        && matchValue(context, uiComponent, value, Arrays.asList(selectItems).iterator(), converter))
                {
                    return true;
                }
            }
            else
            {
                Object itemValue = convertOrCoerceValue(context, uiComponent, value, item, converter);
                if (value == itemValue || value.equals(itemValue))
                {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * @param context the faces context
     * @param uiComponent the component instance
     * @param value the value to check
     * @param converter 
     * @param iterator contains instances of SelectItem
     * @return if the value is a SelectItem of selectItemsIter, on which noSelectionOption is true
     */
    public static boolean isNoSelectionOption(FacesContext context,
            UIComponent uiComponent, Object value,
            Iterator<SelectItem> iterator, Converter converter)
    {
        while (iterator.hasNext())
        {
            SelectItem item = iterator.next();
            if (item instanceof SelectItemGroup itemgroup)
            {
                SelectItem[] selectItems = itemgroup.getSelectItems();
                if (selectItems != null
                        && selectItems.length > 0
                        && isNoSelectionOption(context, uiComponent, value, Arrays.asList(selectItems).iterator(),
                                converter))
                {
                    return true;
                }
            }
            else if (item.isNoSelectionOption())
            {
                Object itemValue = convertOrCoerceValue(context, uiComponent, value, item, converter);
                if (value == itemValue || value.equals(itemValue))
                {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * If converter is available and selectItem.value is String uses getAsObject,
     * otherwise uses EL type coertion and return result.
     */
    private static Object convertOrCoerceValue(FacesContext facesContext,
            UIComponent uiComponent, Object value, SelectItem selectItem, Converter converter)
    {
        Object itemValue = selectItem.getValue();
        if (itemValue == null && value == null)
        {
            return null;
        }

        if (converter != null && !(value instanceof String) && itemValue instanceof String string)
        {
            itemValue = converter.getAsObject(facesContext, uiComponent, string);
        }
        else
        {
            // The javadoc of UISelectOne/UISelectMany says : 
            // "... Before comparing each option, coerce the option value type
            //  to the type of this component's value following the 
            // Expression Language coercion rules ..."
            // If the coercion fails, just return the value without coerce,
            // because it could be still valid the comparison for that value.
            // and swallow the exception, because its information is no relevant
            // on this context.
            try
            {
                if (value instanceof java.lang.Enum)
                {
                    // Values from an enum are a special case. There is one syntax were the
                    // particular enumeration is extended using something like
                    // SOMEVALUE { ... }, usually to override toString() method. In this case,
                    // value.getClass is not the target enum class, so we need to get the 
                    // right one from super class.
                    Class targetClass = value.getClass();
                    if (targetClass != null && !targetClass.isEnum())
                    {
                        targetClass = targetClass.getSuperclass();
                    }
                    itemValue = ClassUtils.convertToTypeNoLogging(facesContext, itemValue, targetClass);
                }
                else
                {
                    itemValue = ClassUtils.convertToTypeNoLogging(facesContext, itemValue, value.getClass());
                }
            }
            catch (IllegalArgumentException e)
            {

            }
            catch (Exception e)
            {

            }
        }
        return itemValue;
    }
}
