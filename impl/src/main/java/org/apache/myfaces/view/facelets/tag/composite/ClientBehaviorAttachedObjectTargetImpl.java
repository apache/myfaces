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
package org.apache.myfaces.view.facelets.tag.composite;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import jakarta.el.ValueExpression;
import jakarta.faces.component.UIComponent;
import jakarta.faces.component.behavior.ClientBehaviorHolder;
import jakarta.faces.context.FacesContext;
import org.apache.myfaces.util.lang.ArrayUtils;
import org.apache.myfaces.util.lang.StringUtils;
import org.apache.myfaces.view.facelets.LocationAwareFacesException;
import org.apache.myfaces.view.facelets.tag.faces.ComponentSupport;

/**
 * @author Leonardo Uribe (latest modification by $Author$)
 * @version $Revision$ $Date$
 */
public class ClientBehaviorAttachedObjectTargetImpl implements ClientBehaviorAttachedObjectTarget, Serializable
{
    private static final long serialVersionUID = -4645087262404844925L;

    protected ValueExpression _name;
    protected ValueExpression _targets;
    protected ValueExpression _event;
    protected boolean _default;

    public ClientBehaviorAttachedObjectTargetImpl()
    {
    }

    @Override
    public String getName()
    {
        if (_name != null)
        {
            return _name.getValue(FacesContext.getCurrentInstance().getELContext());
        }        
        return null;
    }

    @Override
    public List<UIComponent> getTargets(UIComponent topLevelComponent)
    {
        FacesContext facesContext = FacesContext.getCurrentInstance();
        String[] targetsArray = getTargets(facesContext);
        
        if (targetsArray.length > 0)
        {
            List<UIComponent> targetsList = new ArrayList<>(targetsArray.length);
            for (String target : targetsArray)
            {
                UIComponent innerComponent = findInnerComponent(facesContext, topLevelComponent, target);
                
                if (innerComponent != null)
                {
                    if (innerComponent instanceof ClientBehaviorHolder
                            || UIComponent.isCompositeComponent(innerComponent))
                    {
                        targetsList.add(new ClientBehaviorRedirectEventComponentWrapper(
                                topLevelComponent,
                                innerComponent,
                                getName(),
                                getEvent(),
                                _targets));
                    }
                    else
                    {
                        throw new LocationAwareFacesException("Component with clientId "
                                + innerComponent.getClientId(facesContext)
                                + "should be instance of ClientBehaviorHolder", innerComponent);
                    }
                }
            }
            return targetsList;
        }
        else
        {
            // composite:actionSource/valueHolder/editableValueHolder
            // "name" description says if targets is not set, name is 
            // the component id of the target component where
            // it should be mapped to
            String name = getName();
            if (name != null)
            {
                UIComponent innerComponent = findInnerComponent(facesContext, topLevelComponent, name);
                if (innerComponent != null)
                {
                    if (innerComponent instanceof ClientBehaviorHolder ||
                        UIComponent.isCompositeComponent(innerComponent))
                    {
                        List<UIComponent> targetsList = new ArrayList<>(1);
                        targetsList.add(new ClientBehaviorRedirectEventComponentWrapper(
                                topLevelComponent,
                                innerComponent, 
                                getName(), 
                                getEvent(),
                                _targets));
                        return targetsList;
                    }
                    else
                    {
                        throw new LocationAwareFacesException("Component with clientId "
                                + innerComponent.getClientId(facesContext)
                                + "should be instance of ClientBehaviorHolder", innerComponent);
                    }
                }
            }
            return Collections.emptyList();
        }
    }
    
    /**
     * findComponent returns the composite component itself when it has the target id and no component inside has it.
     * The client behavior would then be retargeted to it endlessly, so in that case only search inside.
     */
    private static UIComponent findInnerComponent(FacesContext facesContext, UIComponent topLevelComponent,
            String target)
    {
        if (target.equals(topLevelComponent.getId()))
        {
            return ComponentSupport.findComponentChildOrFacetFrom(facesContext,
                    topLevelComponent.getFacet(UIComponent.COMPOSITE_FACET_NAME), target);
        }

        return topLevelComponent.findComponent(target);
    }

    public String[] getTargets(FacesContext context)
    {
        if (_targets != null)
        {
            return StringUtils.splitShortString(_targets.getValue(context.getELContext()), ' ');
        }
        return ArrayUtils.EMPTY_STRING_ARRAY;
    }
    
    public void setName(ValueExpression name)
    {
        _name = name;
    }
    
    public void setTargets(ValueExpression ve)
    {
        _targets = ve;
    }
    
    @Override
    public String getEvent()
    {
        if (_event != null)
        {
            return _event.getValue(FacesContext.getCurrentInstance().getELContext());
        }        
        return null;
    }
    
    public void setEvent(ValueExpression event)
    {
        this._event = event;
    }

    @Override
    public boolean isDefaultEvent()
    {
        return _default;
    }

    public void setDefault(boolean default1)
    {
        _default = default1;
    }
}
