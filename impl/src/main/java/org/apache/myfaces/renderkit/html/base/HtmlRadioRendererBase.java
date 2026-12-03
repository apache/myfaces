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
package org.apache.myfaces.renderkit.html.base;

import org.apache.myfaces.renderkit.html.util.HtmlRendererUtils;
import org.apache.myfaces.renderkit.html.util.ClientBehaviorRendererUtils;
import org.apache.myfaces.renderkit.html.util.CommonHtmlAttributesUtil;
import org.apache.myfaces.renderkit.html.util.CommonHtmlEventsUtil;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import jakarta.faces.FacesException;

import jakarta.faces.component.UIComponent;
import jakarta.faces.component.UIForm;
import jakarta.faces.component.UIInput;
import jakarta.faces.component.UIOutput;
import jakarta.faces.component.UISelectOne;
import jakarta.faces.component.behavior.ClientBehavior;
import jakarta.faces.component.behavior.ClientBehaviorHolder;
import jakarta.faces.component.html.HtmlSelectOneRadio;
import jakarta.faces.component.visit.VisitCallback;
import jakarta.faces.component.visit.VisitContext;
import jakarta.faces.component.visit.VisitHint;
import jakarta.faces.component.visit.VisitResult;
import jakarta.faces.context.FacesContext;
import jakarta.faces.context.ResponseWriter;
import jakarta.faces.convert.Converter;
import jakarta.faces.convert.ConverterException;
import jakarta.faces.model.SelectItem;
import jakarta.faces.model.SelectItemGroup;
import jakarta.faces.render.Renderer;
import org.apache.myfaces.core.api.shared.AttributeUtils;
import org.apache.myfaces.core.api.shared.ComponentUtils;

import org.apache.myfaces.renderkit.RendererUtils;
import org.apache.myfaces.renderkit.html.util.ResourceUtils;
import org.apache.myfaces.renderkit.html.util.SelectItemInfo;
import org.apache.myfaces.renderkit.html.util.SelectItemsUtils;
import org.apache.myfaces.renderkit.html.util.HTML;
import org.apache.myfaces.renderkit.html.util.ComponentAttrs;

public class HtmlRadioRendererBase<T extends UIComponent> extends HtmlRenderer<T>
{
    private static final Logger log = Logger.getLogger(HtmlRadioRendererBase.class.getName());

    private static final String ATTR_GROUP_FIRST = HtmlRadioRendererBase.class.getName() + "#groupFirst";
    private static final String PAGE_DIRECTION = "pageDirection";
    private static final String LINE_DIRECTION = "lineDirection";
    private static final String LAYOUT_LIST = "list";

    private static final Set<VisitHint> FIND_SELECT_LIST_HINTS = 
            Collections.unmodifiableSet(EnumSet.of(VisitHint.SKIP_UNRENDERED, VisitHint.SKIP_ITERATION));

    @Override
    public void encodeEnd(FacesContext facesContext, T uiComponent) throws IOException
    {
        RendererUtils.checkParamValidity(facesContext, uiComponent, UISelectOne.class);

        UISelectOne selectOne = (UISelectOne)uiComponent;

        String layout = getLayout(selectOne);

        Boolean usingTable = Boolean.FALSE; // default to LINE_DIRECTION
        if (layout != null)
        {
            if (layout.equals(PAGE_DIRECTION))
            {
                usingTable = Boolean.TRUE;
            }
            else if (layout.equals(LINE_DIRECTION))
            {
                usingTable = Boolean.FALSE;
            }
            else if (layout.equals(LAYOUT_LIST))
            {
                usingTable = null;
            }
            else
            {
                log.severe("Wrong layout '" + layout + "' defined for component "
                        + ComponentUtils.getPathToComponent(selectOne));
            }
        }

        ResponseWriter writer = facesContext.getResponseWriter();

        Map<String, List<ClientBehavior>> behaviors = null;
        if (uiComponent instanceof ClientBehaviorHolder holder)
        {
            behaviors = holder.getClientBehaviors();
            if (!behaviors.isEmpty())
            {
                ResourceUtils.renderDefaultJsfJsInlineIfNecessary(facesContext, writer);
            }
        }
        
        String group = selectOne instanceof HtmlSelectOneRadio ? selectOne.getGroup() : null;
        if (group != null && !group.isEmpty())
        {
            Map<String, UISelectOne> groupFirst = (Map<String, UISelectOne>) facesContext.getAttributes()
                    .get(ATTR_GROUP_FIRST);
            if (groupFirst == null)
            {
                groupFirst = new HashMap<>();
                facesContext.getAttributes().put(ATTR_GROUP_FIRST, groupFirst);
            }

            if (!groupFirst.containsKey(group)) 
            {
                groupFirst.put(group, selectOne);
            }

            List<SelectItemInfo> selectItemList = SelectItemsUtils.getSelectItemInfoList(selectOne, facesContext);
            if (selectItemList != null && !selectItemList.isEmpty())
            {
                Converter converter = HtmlRendererUtils.findUIOutputConverterFailSafe(facesContext, selectOne);
                Object currentValue = null;

                // If the current selectOne radio contains a value expression, 
                // then get the current value using the current selectOne radio.
                // Otherwise get the current value using the first selectOne radio which
                // must contain a value expression.
                if (selectOne.getValueExpression("value") != null)
                {
                    currentValue = RendererUtils.getStringFromSubmittedValueOrLocalValueReturnNull(
                                facesContext, selectOne);
                }
                else
                {
                    currentValue = RendererUtils.getStringFromSubmittedValueOrLocalValueReturnNull(
                                facesContext, groupFirst.get(group));
                }
                renderGroupOrItemRadio(facesContext, selectOne,
                                                     selectItemList.get(0), currentValue,
                                                     converter, usingTable, group, 0);
            }
            else
            {
                // Deferred case: find real component with attached selectItems
                UIForm form = ComponentUtils.findClosest(UIForm.class, uiComponent);
                GetSelectItemListCallback callback = new GetSelectItemListCallback(selectOne, group);
                form.visitTree(
                        VisitContext.createVisitContext(facesContext, null, FIND_SELECT_LIST_HINTS),
                        callback);                
                renderGroupOrItemRadio(facesContext, selectOne, callback.getSelectItemInfo(),
                        callback.getCurrentValue(), callback.getConverter(),
                            usingTable, group, callback.getIndex());
            }
        }
        else
        {
            // Render as single component
            writer.startElement(usingTable != null ? HTML.TABLE_ELEM : HTML.UL_ELEM, selectOne);
            if(usingTable != null) 
            {
                HtmlRendererUtils.renderHTMLAttributes(writer, selectOne, HTML.SELECT_TABLE_PASSTHROUGH_ATTRIBUTES);
            }
            else 
            {
                HtmlRendererUtils.renderHTMLAttributes(writer, selectOne, HTML.UL_PASSTHROUGH_ATTRIBUTES);
            }

            if (behaviors != null && !behaviors.isEmpty())
            {
                writer.writeAttribute(HTML.ID_ATTR, selectOne.getClientId(facesContext), null);
            }
            else
            {
                HtmlRendererUtils.writeIdIfNecessary(writer, selectOne, facesContext); 
            }        

            if (usingTable == Boolean.FALSE)
            {
                writer.startElement(HTML.TR_ELEM, null); // selectOne);
            }

            List<SelectItemInfo> selectItemList = SelectItemsUtils.getSelectItemInfoList(selectOne, facesContext);
            Converter converter = HtmlRendererUtils.findUIOutputConverterFailSafe(facesContext, selectOne);
            Object currentValue = RendererUtils.getStringFromSubmittedValueOrLocalValueReturnNull(
                        facesContext, selectOne);

            int itemNum = 0;

            for (int i = 0; i < selectItemList.size(); i++)
            {
                itemNum = renderGroupOrItemRadio(facesContext, selectOne,
                                                 selectItemList.get(i), currentValue,
                                                 converter, usingTable, null, itemNum);
            }

            if (usingTable == Boolean.FALSE)
            {
                writer.endElement(HTML.TR_ELEM);
            }
            writer.endElement(usingTable != null ? HTML.TABLE_ELEM : HTML.UL_ELEM);
        }
    }


    protected String getLayout(UIComponent selectOne)
    {
        if (selectOne instanceof HtmlSelectOneRadio radio)
        {
            return radio.getLayout();
        }

        return (String)selectOne.getAttributes().get(ComponentAttrs.LAYOUT_ATTR);
    }


    protected String getStyleClass(UISelectOne selectOne)
     {
         if (selectOne instanceof HtmlSelectOneRadio radio)
         {
             return radio.getStyleClass();
         }

         return (String)selectOne.getAttributes().get(ComponentAttrs.STYLE_CLASS_ATTR);
     }

    protected int renderGroupOrItemRadio(FacesContext facesContext,
                                         UIComponent uiComponent, SelectItem selectItem,
                                         Object currentValue,
                                         Converter converter, Boolean usingTable,
                                         Integer itemNum) throws IOException
    {
        return renderGroupOrItemRadio(facesContext, uiComponent, selectItem, 
                currentValue,converter, usingTable, null, itemNum);
    }

    /**
     * Renders the given SelectItem(Group)
     * @return the itemNum for the next item
     */
    protected int renderGroupOrItemRadio(FacesContext facesContext,
                                         UIComponent uiComponent, SelectItem selectItem,
                                         Object currentValue,
                                         Converter converter, Boolean usingTable, String group,
                                         Integer itemNum) throws IOException
    {
        return renderGroupOrItemRadio(facesContext, uiComponent, new SelectItemInfo(selectItem, null),
                currentValue, converter, usingTable, group, itemNum);
    }

    /**
     * Renders the given SelectItem(Group). The pass through attributes of the UISelectItem or UISelectItems
     * which produced the item are rendered on its input, those of the component which produced a group
     * on the nested table or ul of the group (Faces spec issue 2284).
     *
     * @return the itemNum for the next item
     */
    protected int renderGroupOrItemRadio(FacesContext facesContext,
                                         UIComponent uiComponent, SelectItemInfo selectItemInfo,
                                         Object currentValue,
                                         Converter converter, Boolean usingTable, String group,
                                         Integer itemNum) throws IOException
    {

        ResponseWriter writer = facesContext.getResponseWriter();

        SelectItem selectItem = selectItemInfo.getItem();

        boolean isSelectItemGroup = (selectItem instanceof SelectItemGroup);

        // TODO : Check here for getSubmittedValue. Look at RendererUtils.getValue
        // this is useless object creation
        // Object itemValue = selectItem.getValue();

        UISelectOne selectOne = (UISelectOne)uiComponent;

        if (isSelectItemGroup) 
        {
            if (usingTable == Boolean.TRUE)
            {
                writer.startElement(HTML.TR_ELEM, null); // selectOne);
            }

            writer.startElement(usingTable != null ? HTML.TD_ELEM : HTML.LI_ELEM, null); // selectOne);
            if (selectItem.isEscape())
            {
                writer.writeText(selectItem.getLabel(),HTML.LABEL_ATTR);
            }
            else
            {
                writer.write(selectItem.getLabel());
            }

            if (usingTable != null)
            {
                writer.endElement(HTML.TD_ELEM);
            }

            if (usingTable == Boolean.TRUE)
            {
                writer.endElement(HTML.TR_ELEM);
                writer.startElement(HTML.TR_ELEM, null); // selectOne);
            }

            if (usingTable != null)
            {
                writer.startElement(HTML.TD_ELEM, null);
            }

            // the nested table or ul is the outer-most element of the group
            int[] nextItemNum = { itemNum };
            SelectItemsUtils.executeInVarScope(facesContext, selectItemInfo, () ->
            {
                writer.startElement(usingTable != null ? HTML.TABLE_ELEM : HTML.UL_ELEM,
                        selectItemInfo.getComponent());

                if (usingTable != null)
                {
                    int border = 0;
                    Object borderObj = uiComponent.getAttributes().get("border");
                    if (null != borderObj)
                    {
                        border = (Integer) borderObj;
                    }
                    if (Integer.MIN_VALUE != border)
                    {
                        writer.writeAttribute(HTML.BORDER_ATTR, border, "border");
                    }
                }

                if (usingTable == Boolean.FALSE)
                {
                    writer.startElement(HTML.TR_ELEM, null); // selectOne);
                }

                List<SelectItemInfo> groupItemInfos = SelectItemsUtils.getGroupItemInfoList(facesContext,
                        selectItemInfo);
                for (int i = 0; i < groupItemInfos.size(); i++)
                {
                    SelectItemInfo groupItemInfo = groupItemInfos.get(i);
                    nextItemNum[0] = renderGroupOrItemRadio(facesContext, selectOne, groupItemInfo, currentValue,
                            converter, usingTable, null, nextItemNum[0]);
                }

                if (usingTable == Boolean.FALSE)
                {
                    writer.endElement(HTML.TR_ELEM);
                }
                writer.endElement(usingTable != null ? HTML.TABLE_ELEM : HTML.UL_ELEM);
            });
            itemNum = nextItemNum[0];

            writer.endElement(usingTable != null ? HTML.TD_ELEM : HTML.LI_ELEM);

            if (usingTable == Boolean.TRUE)
            {
                writer.endElement(HTML.TR_ELEM);
            }

        } 
        else 
        {
            String itemStrValue =  org.apache.myfaces.core.api.shared.SharedRendererUtils.getConvertedStringValue(
                    facesContext, selectOne, converter, selectItem.getValue());
            boolean itemChecked = (itemStrValue == null) ? 
                    itemStrValue == currentValue : 
                    "".equals(itemStrValue) ? 
                            (currentValue == null || itemStrValue.equals(currentValue)) : 
                            itemStrValue.equals(currentValue);
            
            // IF the hideNoSelectionOption attribute of the component is true
            // AND this selectItem is the "no selection option"
            // AND there are currently selected items
            // AND this item (the "no selection option") is not selected
            if (HtmlRendererUtils.isHideNoSelectionOption(uiComponent) && selectItem.isNoSelectionOption() 
                    && currentValue != null && !"".equals(currentValue) && !itemChecked)
            {
                // do not render this selectItem
                return itemNum;
            }
            
            //writer.write("\t\t");
            boolean renderGroupId = group != null && !group.isEmpty();
            if (!renderGroupId)
            {
                if (usingTable == Boolean.TRUE)
                {
                    writer.startElement(HTML.TR_ELEM, null); // selectOne);
                }
                writer.startElement(usingTable != null ? HTML.TD_ELEM : HTML.LI_ELEM, null); // selectOne);
            }
    
            boolean itemDisabled = selectItem.isDisabled();
    
            // in group mode the input is the outer-most element of the radio as well
            UIComponent passThroughComponent = renderGroupId
                    ? mergePassThroughAttributes(selectOne, selectItemInfo.getComponent())
                    : selectItemInfo.getComponent();
            String[] itemId = new String[1];
            Integer currentItemNum = renderGroupId ? null : itemNum;
            SelectItemsUtils.executeInVarScope(facesContext, selectItemInfo, () ->
                    itemId[0] = renderRadio(facesContext, selectOne, passThroughComponent, itemStrValue,
                            itemDisabled, itemChecked, renderGroupId, currentItemNum));
    
            // label element after the input
            boolean componentDisabled = isDisabled(facesContext, selectOne);
            boolean disabled = (componentDisabled || itemDisabled);
    
            HtmlRendererUtils.renderLabel(writer, selectOne,
                    renderGroupId ? selectOne.getClientId(facesContext) : itemId[0],
                    selectItem, disabled);

            if (group != null && group.length() > 0)
            {
                //no op
            }
            else
            {
                writer.endElement(usingTable != null ? HTML.TD_ELEM : HTML.LI_ELEM);
                if (usingTable == Boolean.TRUE)
                {
                    writer.endElement(HTML.TR_ELEM);
                }
            }
            
            // we rendered one radio --> increment itemNum
            itemNum++;
        }
        return itemNum;
    }

    /**
     * Renders the input item
     * @return the 'id' value of the rendered element
     */
    protected String renderRadio(FacesContext facesContext,
                               UIInput uiComponent,
                               String value,
                               boolean disabled,
                               boolean checked,
                               boolean renderId,
                               Integer itemNum)
            throws IOException
    {
        // the input is the outer-most element of the radio in group mode only
        String group = uiComponent instanceof HtmlSelectOneRadio radio ? radio.getGroup() : null;
        return renderRadio(facesContext, uiComponent, group != null && !group.isEmpty() ? uiComponent : null,
                value, disabled, checked, renderId, itemNum);
    }

    /**
     * Renders the input item
     * @param passThroughComponent the component whose pass through attributes are rendered on the input:
     *     the UISelectItem or UISelectItems which produced the item, in group mode merged with the radio itself
     * @return the 'id' value of the rendered element
     */
    protected String renderRadio(FacesContext facesContext,
                               UIInput uiComponent,
                               UIComponent passThroughComponent,
                               String value,
                               boolean disabled,
                               boolean checked,
                               boolean renderId,
                               Integer itemNum)
            throws IOException
    {
        String clientId = uiComponent.getClientId(facesContext);

        String itemId = (itemNum == null) ? null : clientId + 
                facesContext.getNamingContainerSeparatorChar() + itemNum;

        ResponseWriter writer = facesContext.getResponseWriter();

        writer.startElement(HTML.INPUT_ELEM, passThroughComponent);

        if (itemId != null)
        {
            writer.writeAttribute(HTML.ID_ATTR, itemId, null);
        }
        else if (renderId)
        {
            writer.writeAttribute(HTML.ID_ATTR, clientId, null);
        }
        writer.writeAttribute(HTML.TYPE_ATTR, HTML.INPUT_TYPE_RADIO, null);
        
        String group = uiComponent instanceof HtmlSelectOneRadio hsor ? hsor.getGroup() : null;
        if (group != null && !group.isEmpty())
        {
            UIForm form = ComponentUtils.findClosest(UIForm.class, uiComponent);
            writer.writeAttribute(HTML.NAME_ATTR, form.getClientId(facesContext) +
                    facesContext.getNamingContainerSeparatorChar() + group, null);
        }
        else
        {
            writer.writeAttribute(HTML.NAME_ATTR, clientId, null);
        }

        if (disabled)
        {
            writer.writeAttribute(HTML.DISABLED_ATTR, HTML.DISABLED_ATTR, null);
        }

        if (checked)
        {
            writer.writeAttribute(HTML.CHECKED_ATTR, HTML.CHECKED_ATTR, null);
        }

        if (group != null && group.length() > 0)
        {
            if (value != null)
            {
                writer.writeAttribute(HTML.VALUE_ATTR, 
                        clientId + facesContext.getNamingContainerSeparatorChar() + value, null);
            }
            else
            {
                writer.writeAttribute(HTML.VALUE_ATTR, 
                        clientId + facesContext.getNamingContainerSeparatorChar() + "", null);
            }
        }
        else
        {
            if (value != null)
            {
                writer.writeAttribute(HTML.VALUE_ATTR, value, null);
            }
            else
            {
                writer.writeAttribute(HTML.VALUE_ATTR, "", null);
            }
        }
        
        Map<String, List<ClientBehavior>> behaviors = null;
        if (uiComponent instanceof ClientBehaviorHolder holder)
        {
            behaviors = holder.getClientBehaviors();
            Long commonPropertiesMarked = getCommonPropertiesMarked(facesContext, uiComponent);

            if (behaviors.isEmpty() && commonPropertiesMarked != null)
            {
                CommonHtmlAttributesUtil.renderChangeEventProperty(writer, commonPropertiesMarked, uiComponent);
                CommonHtmlAttributesUtil.renderEventProperties(writer, commonPropertiesMarked, uiComponent);
                CommonHtmlAttributesUtil.renderFieldEventPropertiesWithoutOnchange(
                        writer, commonPropertiesMarked, uiComponent);
            }
            else
            {
                HtmlRendererUtils.renderBehaviorizedOnchangeEventHandler(facesContext, writer, uiComponent,
                        itemId != null ? itemId : clientId, behaviors);
                Long commonEventsMarked = getCommonEventsMarked(facesContext, uiComponent);
                if (commonEventsMarked != null)
                {
                    CommonHtmlEventsUtil.renderBehaviorizedEventHandlers(facesContext, writer,
                            commonPropertiesMarked, commonEventsMarked, uiComponent,
                            itemId != null ? itemId : clientId, behaviors);
                    CommonHtmlEventsUtil.renderBehaviorizedFieldEventHandlersWithoutOnchange(
                            facesContext, writer, commonPropertiesMarked, commonEventsMarked, uiComponent,
                            itemId != null ? itemId : clientId, behaviors);
                }
                else
                {
                    HtmlRendererUtils.renderBehaviorizedEventHandlers(facesContext, writer, uiComponent,
                            itemId != null ? itemId : clientId, behaviors);
                    HtmlRendererUtils.renderBehaviorizedFieldEventHandlersWithoutOnchange(
                            facesContext, writer, uiComponent, itemId != null ? itemId : clientId, behaviors);
                }
            }
            CommonHtmlEventsUtil.renderAdditionalBehaviorEventHandlers(facesContext, writer, uiComponent, behaviors,
                    CommonHtmlEventsUtil.RENDERER_HANDLED_FIELD_EVENTS);
            HtmlRendererUtils.renderHTMLAttributes(writer, uiComponent,
                    HTML.INPUT_PASSTHROUGH_ATTRIBUTES_WITHOUT_DISABLED_AND_STYLE_AND_EVENTS);
        }
        else
        {
            HtmlRendererUtils.renderHTMLAttributes(writer, uiComponent, 
                    HTML.INPUT_PASSTHROUGH_ATTRIBUTES_WITHOUT_DISABLED_AND_STYLE);
        }

        if (isDisabled(facesContext, uiComponent))
        {
            writer.writeAttribute(HTML.DISABLED_ATTR, HTML.DISABLED_ATTR, null);
        }

        writer.endElement(HTML.INPUT_ELEM);

        return itemId;
    }


    /**
     * In group mode the single input is the outer-most element of both the radio and the item, so it gets
     * the pass through attributes of both; those of the item win on a name clash (Faces spec issue 2284).
     *
     * @return the component holding the pass through attributes to render on the input
     */
    protected UIComponent mergePassThroughAttributes(UIComponent radio, UIComponent item)
    {
        Map<String, Object> itemAttributes = item == null ? null : item.getPassThroughAttributes(false);
        if (itemAttributes == null || itemAttributes.isEmpty())
        {
            return radio;
        }
        Map<String, Object> radioAttributes = radio.getPassThroughAttributes(false);
        if (radioAttributes == null || radioAttributes.isEmpty())
        {
            return item;
        }

        // a detached component, only used to carry the pass through attributes to the ResponseWriter,
        // which evaluates them when the start tag of the input is closed
        UIComponent merged = new UIOutput();
        Map<String, Object> mergedAttributes = merged.getPassThroughAttributes(true);
        mergedAttributes.putAll(radioAttributes);
        mergedAttributes.putAll(itemAttributes);
        mergedAttributes.remove(Renderer.PASSTHROUGH_RENDERER_LOCALNAME_KEY);
        return merged;
    }

    protected boolean isDisabled(FacesContext facesContext, UIComponent uiComponent)
    {
        if (uiComponent instanceof HtmlSelectOneRadio radio)
        {
            return radio.isDisabled();
        }

        return AttributeUtils.getBooleanAttribute(uiComponent, HTML.DISABLED_ATTR, false);
    }

    @Override
    public void decode(FacesContext facesContext, T uiComponent)
    {
        RendererUtils.checkParamValidity(facesContext, uiComponent, null);
        if (uiComponent instanceof UISelectOne selectOne)
        {
            HtmlRendererUtils.decodeUISelectOne(facesContext, selectOne);
        }
        if (uiComponent instanceof ClientBehaviorHolder && !HtmlRendererUtils.isDisabled(uiComponent))
        {
            ClientBehaviorRendererUtils.decodeClientBehaviors(facesContext, uiComponent);
        }
    }

    @Override
    public Object getConvertedValue(FacesContext facesContext, T uiComponent, Object submittedValue)
        throws ConverterException
    {
        RendererUtils.checkParamValidity(facesContext, uiComponent, UISelectOne.class);
        return RendererUtils.getConvertedUISelectOneValue(facesContext,
                (UISelectOne)uiComponent, submittedValue);
    }
    
    private static class GetSelectItemListCallback implements VisitCallback
    {
        private final UISelectOne selectOneRadio;
        private final String group;
        
        private final List<UISelectOne> selectOneRadios;
        
        private int index;
        private SelectItemInfo selectItemInfo;
        private Converter converter;
        private Object currentValue;

        public GetSelectItemListCallback(UISelectOne selectOneRadio, String group)
        {
            this.selectOneRadio = selectOneRadio;
            this.group = group;
            
            this.selectOneRadios = new ArrayList<>();
        }

        @Override
        public VisitResult visit(VisitContext context, UIComponent target)
        {
            if (target instanceof UISelectOne one)
            {
                UISelectOne targetSelectOneRadio = one;
                String targetGroup = targetSelectOneRadio.getGroup();
                if (group.equals(targetGroup))
                {
                    selectOneRadios.add(targetSelectOneRadio);
                    
                    // check if the current selectOneRadio was already visited
                    index = selectOneRadios.indexOf(selectOneRadio);
                    if (index != -1)
                    {                        
                        UISelectOne first = selectOneRadios.get(0);

                        // if we were found,
                        // lets take the selectItems from the first selectOneRadio of our group
                        List<SelectItemInfo> selectItemList = SelectItemsUtils.getSelectItemInfoList(first,
                                context.getFacesContext());
                        if (selectItemList == null || selectItemList.isEmpty())
                        {
                            throw new FacesException("UISelectOne with id=\"" + first.getId()
                                            + "\" and group=\"" + group + "\" does not have any UISelectItems!");
                        }
                        
                        // evaluate required infos from the first selectOneRadio of our group
                        selectItemInfo = selectItemList.get(index);
                        converter = HtmlRendererUtils.findUIOutputConverterFailSafe(context.getFacesContext(), first);
                        currentValue = RendererUtils.getStringFromSubmittedValueOrLocalValueReturnNull(
                                context.getFacesContext(), first);
                        
                        return VisitResult.COMPLETE;
                    }
                    
                    return VisitResult.REJECT;
                }
                else
                {
                    return VisitResult.REJECT;
                }
            }

            return VisitResult.ACCEPT;
        }

        public int getIndex()
        {
            return index;
        }
        
        public SelectItemInfo getSelectItemInfo()
        {
            return selectItemInfo;
        }
        
        public Converter getConverter()
        {
            return converter;
        }

        public Object getCurrentValue()
        {
            return currentValue;
        }
    }

}
