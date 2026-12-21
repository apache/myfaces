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
package org.apache.myfaces.core.extensions.quarkus.showcase;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.Serializable;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.faces.convert.FacesConverter;
import jakarta.faces.flow.FlowScoped;

import org.apache.myfaces.core.extensions.quarkus.runtime.MyFacesStartup;
import org.apache.myfaces.core.extensions.quarkus.showcase.view.MyCollection;
import org.apache.myfaces.core.extensions.quarkus.showcase.view.MyCollectionModel;
import org.apache.myfaces.core.extensions.quarkus.showcase.view.MyConverter;
import org.apache.myfaces.flow.FlowReference;
import org.junit.jupiter.api.Test;

/**
 * Asserts that the startup services publish everything the deployment processor found at build time.
 */
@QuarkusTest
public class MyFacesStartupTest
{
    @FlowScoped("flow")
    public static class FlowBean implements Serializable
    {
    }

    @FlowScoped(value = "documentFlow", definingDocumentId = "document")
    public static class DocumentFlowBean implements Serializable
    {
    }

    @Test
    void shouldRegisterAnnotatedClasses()
    {
        assertThat(MyFacesStartup.ANNOTATED_CLASSES.get(FacesConverter.class)).contains(MyConverter.class);
    }

    @Test
    void shouldRegisterFacesDataModels()
    {
        assertThat(MyFacesStartup.FACES_DATA_MODELS.get(MyCollectionModel.class)).isEqualTo(MyCollection.class);
    }

    @Test
    void shouldRegisterFlowReferences()
    {
        assertThat(MyFacesStartup.FLOW_REFERENCES.get(FlowBean.class))
                .isEqualTo(new FlowReference("", "flow"));
        assertThat(MyFacesStartup.FLOW_REFERENCES.get(DocumentFlowBean.class))
                .isEqualTo(new FlowReference("document", "documentFlow"));
    }

    @Test
    void shouldRegisterTopLevelViews()
    {
        assertThat(MyFacesStartup.TOP_LEVEL_VIEWS).contains("/index.xhtml", "/test/subFolder/bar.xhtml");
    }
}
