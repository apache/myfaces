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

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import javax.naming.Context;
import javax.naming.NamingException;

import jakarta.annotation.Resource;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceUnit;

import org.apache.myfaces.spi.impl.AllAnnotationInjectionProvider;
import org.apache.myfaces.spi.impl.ResourceAnnotationInjectionProvider;

import com.oracle.svm.core.annotate.Alias;
import com.oracle.svm.core.annotate.Substitute;
import com.oracle.svm.core.annotate.TargetClass;

/**
 * There is no EJB in Quarkus, but native-image links {@link AllAnnotationInjectionProvider} at build time and fails
 * on its reference to <code>jakarta.ejb.EJB</code>. These substitutions are the same checks without EJB.
 */
@TargetClass(AllAnnotationInjectionProvider.class)
public final class SubstituteAllAnnotationInjectionProvider
{

    @Substitute
    protected void checkMethodAnnotation(Method method, Object instance)
            throws NamingException, IllegalAccessException, InvocationTargetException
    {
        Context context = ((AliasResourceAnnotationInjectionProvider) (Object) this).context;
        // a substitution can not call super of its target, so the @Resource check is repeated here
        if (method.isAnnotationPresent(Resource.class))
        {
            AliasResourceAnnotationInjectionProvider.lookupMethodResource(context, instance, method,
                    method.getAnnotation(Resource.class).name());
        }
        if (method.isAnnotationPresent(PersistenceContext.class))
        {
            AliasResourceAnnotationInjectionProvider.lookupMethodResource(context, instance, method,
                    method.getAnnotation(PersistenceContext.class).name());
        }
        if (method.isAnnotationPresent(PersistenceUnit.class))
        {
            AliasResourceAnnotationInjectionProvider.lookupMethodResource(context, instance, method,
                    method.getAnnotation(PersistenceUnit.class).name());
        }
    }

    @Substitute
    protected void checkFieldAnnotation(Field field, Object instance)
            throws NamingException, IllegalAccessException
    {
        Context context = ((AliasResourceAnnotationInjectionProvider) (Object) this).context;
        if (field.isAnnotationPresent(Resource.class))
        {
            AliasResourceAnnotationInjectionProvider.lookupFieldResource(context, instance, field,
                    field.getAnnotation(Resource.class).name());
        }
        if (field.isAnnotationPresent(PersistenceContext.class))
        {
            AliasResourceAnnotationInjectionProvider.lookupFieldResource(context, instance, field,
                    field.getAnnotation(PersistenceContext.class).name());
        }
        if (field.isAnnotationPresent(PersistenceUnit.class))
        {
            AliasResourceAnnotationInjectionProvider.lookupFieldResource(context, instance, field,
                    field.getAnnotation(PersistenceUnit.class).name());
        }
    }

}

@TargetClass(ResourceAnnotationInjectionProvider.class)
final class AliasResourceAnnotationInjectionProvider
{

    @Alias
    protected Context context;

    @Alias
    protected static native void lookupFieldResource(Context context, Object instance, Field field, String name)
            throws NamingException, IllegalAccessException;

    @Alias
    protected static native void lookupMethodResource(Context context, Object instance, Method method, String name)
            throws NamingException, IllegalAccessException, InvocationTargetException;

}
