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
package org.apache.myfaces.el;

import jakarta.el.ELResolver;
import jakarta.enterprise.inject.spi.BeanManager;

import org.apache.myfaces.config.RuntimeConfig;
import org.apache.myfaces.config.webparameters.MyfacesConfig;
import org.apache.myfaces.test.base.junit.AbstractJsfTestCase;
import org.apache.myfaces.webapp.FacesInitializerImpl;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * MYFACES-4784: the CDI ELResolver is obtained reflectively, as CDI 5.0 removed BeanManager#getELResolver().
 */
public class DefaultELResolverBuilderCDITest extends AbstractJsfTestCase
{
    private DefaultELResolverBuilder newBuilder()
    {
        return new DefaultELResolverBuilder(Mockito.mock(RuntimeConfig.class), Mockito.mock(MyfacesConfig.class));
    }

    @Test
    public void testCDIELResolverFromBeanManager()
    {
        ELResolver cdiResolver = Mockito.mock(ELResolver.class);
        BeanManager beanManager = Mockito.mock(BeanManager.class);
        Mockito.when(beanManager.getELResolver()).thenReturn(cdiResolver);
        externalContext.getApplicationMap().put(FacesInitializerImpl.CDI_BEAN_MANAGER_INSTANCE, beanManager);

        Assertions.assertSame(cdiResolver, newBuilder().getCDIELResolver(facesContext));
    }

    @Test
    public void testRuntimeExceptionIsPropagated()
    {
        IllegalArgumentException failure = new IllegalArgumentException("boom");
        BeanManager beanManager = Mockito.mock(BeanManager.class);
        Mockito.when(beanManager.getELResolver()).thenThrow(failure);
        externalContext.getApplicationMap().put(FacesInitializerImpl.CDI_BEAN_MANAGER_INSTANCE, beanManager);

        IllegalArgumentException thrown = Assertions.assertThrows(IllegalArgumentException.class,
                () -> newBuilder().getCDIELResolver(facesContext));
        Assertions.assertSame(failure, thrown);
    }
}
