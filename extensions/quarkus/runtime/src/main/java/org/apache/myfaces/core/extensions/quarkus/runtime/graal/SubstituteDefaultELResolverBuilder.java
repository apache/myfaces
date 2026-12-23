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
package org.apache.myfaces.core.extensions.quarkus.runtime.graal;

import jakarta.el.ELResolver;
import jakarta.faces.context.FacesContext;

import org.apache.myfaces.core.extensions.quarkus.runtime.spi.QuarkusCdiELResolver;
import org.apache.myfaces.el.DefaultELResolverBuilder;

import com.oracle.svm.core.annotate.Substitute;
import com.oracle.svm.core.annotate.TargetClass;

/**
 * The default is never used on Quarkus, as QuarkusELResolverBuilder overrides it. native-image can not know that and
 * fails on ELAwareBeanManager, which is part of jakarta.cdi-el-api and not available in Quarkus.
 */
@TargetClass(DefaultELResolverBuilder.class)
public final class SubstituteDefaultELResolverBuilder
{

    @Substitute
    protected ELResolver getCDIELResolver(FacesContext facesContext)
    {
        return new QuarkusCdiELResolver();
    }

}
