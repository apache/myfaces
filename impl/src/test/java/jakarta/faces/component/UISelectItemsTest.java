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

import org.apache.myfaces.core.api.shared.SelectItemsIterator;

import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.el.ValueExpression;
import jakarta.faces.model.SelectItem;
import jakarta.faces.model.SelectItemGroup;

import org.apache.myfaces.test.base.junit.AbstractFacesTestCase;
import org.apache.myfaces.test.el.MockValueExpression;
import org.junit.jupiter.api.Test;

/**
 * Tests for UISelectItems.
 */
class UISelectItemsTest extends AbstractFacesTestCase
{

    @Test
    void stringListAsValue() 
    {
        List<String> value = new ArrayList<String>();
        value.add("#1");
        value.add("#2");
        value.add("#3");
        
        UISelectItems selectItems = new UISelectItems();
        selectItems.setValue(value);
        selectItems.getAttributes().put("var", "item");
        ValueExpression itemValue = new MockValueExpression("#{item}", Object.class);
        selectItems.setValueExpression("itemValue" , itemValue);
        
        UISelectOne selectOne = new UISelectOne();
        selectOne.getChildren().add(selectItems);
        
        SelectItemsIterator iter = new SelectItemsIterator(selectOne, facesContext);
        List<String> options = new ArrayList<String>();
        while(iter.hasNext())
        {
            options.add((String) iter.next().getValue());
        }
        
        assertEquals(value, options);
    }

    @Test
    void primitiveArrayAsValue()
    {
        int[] value = new int[3];
        value[0] = 1;
        value[1] = 2;
        value[2] = 3;
        
        UISelectItems selectItems = new UISelectItems();
        selectItems.setValue(value);
        selectItems.getAttributes().put("var", "item");
        ValueExpression itemValue = new MockValueExpression("#{item}", Object.class);
        selectItems.setValueExpression("itemValue" , itemValue);
        
        UISelectOne selectOne = new UISelectOne();
        selectOne.getChildren().add(selectItems);
        
        SelectItemsIterator iter = new SelectItemsIterator(selectOne, facesContext);
        int[] options = new int[3];
        for (int i = 0; i < 3; i++)
        {
            options[i] = (Integer) iter.next().getValue();
            
            // test equality
            assertEquals(value[i], options[i]);
        }
    }

    /**
     * Faces spec issue 772: without var/itemValue/itemLabel the value is the entry's value
     * and the label is the key, or an empty String for a null key.
     */
    @Test
    void mapAsValueDefaults()
    {
        Map<String, String> value = new LinkedHashMap<>();
        value.put("Apple", "a");
        value.put(null, "n");
        value.put("Banana", null);

        UISelectItems selectItems = new UISelectItems();
        selectItems.setValue(value);

        UISelectOne selectOne = new UISelectOne();
        selectOne.getChildren().add(selectItems);

        List<SelectItem> items = collect(new SelectItemsIterator(selectOne, facesContext));

        assertEquals(3, items.size());
        assertEquals("a", items.get(0).getValue());
        assertEquals("Apple", items.get(0).getLabel());
        assertEquals("n", items.get(1).getValue());
        assertEquals("", items.get(1).getLabel());
        assertNull(items.get(2).getValue());
        assertEquals("Banana", items.get(2).getLabel());
    }

    /**
     * Faces spec issue 772: var refers to the Map.Entry while itemValue/itemLabel are evaluated.
     */
    @Test
    void mapAsValueWithVar()
    {
        Map<String, String> value = new LinkedHashMap<>();
        value.put("Apple", "a");
        value.put("Banana", "b");

        UISelectItems selectItems = new UISelectItems();
        selectItems.setValue(value);
        selectItems.getAttributes().put("var", "entry");
        selectItems.setValueExpression("itemValue", new MockValueExpression("#{entry.key}", Object.class));
        selectItems.setValueExpression("itemLabel", new MockValueExpression("#{entry.value}", Object.class));

        UISelectOne selectOne = new UISelectOne();
        selectOne.getChildren().add(selectItems);

        SelectItemsIterator iter = new SelectItemsIterator(selectOne, facesContext);
        List<SelectItem> items = new ArrayList<>();
        List<Object> currentValues = new ArrayList<>();
        while (iter.hasNext())
        {
            items.add(iter.next());
            currentValues.add(iter.getCurrentValue());
        }

        assertEquals(2, items.size());
        assertEquals("Apple", items.get(0).getValue());
        assertEquals("a", items.get(0).getLabel());
        assertEquals("Banana", items.get(1).getValue());
        assertEquals("b", items.get(1).getLabel());

        // the entry is also the current value, which renderers expose under var for pass-through attributes
        assertEquals(Map.entry("Apple", "a"), currentValues.get(0));
        assertEquals(Map.entry("Banana", "b"), currentValues.get(1));

        // var is removed again after the iteration
        assertFalse(facesContext.getExternalContext().getRequestMap().containsKey("entry"));
    }

    /**
     * Faces spec issue 772: a Map value of f:selectItemGroups yields one group per entry, labeled with
     * the key and valued with the entry, and the nested f:selectItems sees the entry under var.
     */
    @Test
    void mapAsValueOfSelectItemGroups()
    {
        Map<String, List<String>> value = new LinkedHashMap<>();
        value.put("Fruits", List.of("Apple", "Banana"));
        value.put(null, List.of("Carrot"));

        UISelectItemGroups groups = new UISelectItemGroups();
        groups.setValue(value);
        groups.getAttributes().put("var", "group");
        groups.setValueExpression("itemValue", new MockValueExpression("#{group.key}", Object.class));

        UISelectItems nested = new UISelectItems();
        nested.setValueExpression("value", new MockValueExpression("#{group.value}", Object.class));
        groups.getChildren().add(nested);

        UISelectOne selectOne = new UISelectOne();
        selectOne.getChildren().add(groups);

        List<SelectItem> items = collect(new SelectItemsIterator(selectOne, facesContext));

        assertEquals(2, items.size());

        SelectItemGroup fruits = (SelectItemGroup) items.get(0);
        assertEquals("Fruits", fruits.getLabel());
        assertEquals(Map.entry("Fruits", List.of("Apple", "Banana")), fruits.getValue());
        assertEquals(2, fruits.getSelectItems().length);
        assertEquals("Apple", fruits.getSelectItems()[0].getValue());
        assertEquals("Banana", fruits.getSelectItems()[1].getValue());

        SelectItemGroup unnamed = (SelectItemGroup) items.get(1);
        assertEquals("", unnamed.getLabel());
        assertEquals(1, unnamed.getSelectItems().length);
        assertEquals("Carrot", unnamed.getSelectItems()[0].getValue());
    }

    private static List<SelectItem> collect(SelectItemsIterator iter)
    {
        List<SelectItem> items = new ArrayList<>();
        while (iter.hasNext())
        {
            items.add(iter.next());
        }
        return items;
    }
}
