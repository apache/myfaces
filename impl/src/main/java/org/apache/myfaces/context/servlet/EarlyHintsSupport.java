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
package org.apache.myfaces.context.servlet;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

import jakarta.faces.application.ResourceHandler;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.myfaces.application.FacesServletMapping;
import org.apache.myfaces.application.FacesServletMappingUtils;
import org.apache.myfaces.config.webparameters.MyfacesConfig;
import org.apache.myfaces.util.lang.StringUtils;

/**
 * Support for HTTP 103 Early Hints (RFC 8297), the successor of the HTTP/2 Server Push which was abandoned by the
 * browsers and whose Servlet API (<code>PushBuilder</code>) is deprecated.
 * <p>
 * While rendering, {@link #addPreload(FacesContext, HttpServletRequest, HttpServletResponse, String)} announces each
 * stylesheet, script and font resource as a <code>Link: &lt;url&gt;;rel=preload;as=...</code> header on the response.
 * Right after the head resources have been rendered, {@link #sendEarlyHints(FacesContext)} sends the headers collected
 * so far as a single 103 interim response, so the client can start fetching the render-blocking resources while the
 * body is still being rendered. The <code>Link</code> headers stay on the final response regardless.
 * <p>
 * The 103 requires <code>HttpServletResponse#sendEarlyHints()</code> of Servlet 6.2, which is looked up at runtime,
 * so MyFaces still runs on older containers, where only the <code>Link</code> headers are sent.
 *
 * @see <a href="https://github.com/jakartaee/faces/issues/2173">jakartaee/faces#2173</a>
 */
public final class EarlyHintsSupport
{
    private static final Logger LOG = Logger.getLogger(EarlyHintsSupport.class.getName());

    static final String PRELOADS_KEY = "oam.EARLY_HINTS_PRELOADS";

    private static final String SCRIPT_PRELOAD_PARAMETERS = ";as=script";
    private static final String FONT_PRELOAD_PARAMETERS = ";as=font;crossorigin";

    /**
     * The <code>Link</code> parameters per file extension. A preload without a matching <code>as</code> destination
     * is never used by the browser, and a font is always fetched in CORS mode, so its preload must be too.
     * Other resources, like images, are not worth a preload.
     */
    private static final Map<String, String> PRELOAD_PARAMETERS = Map.of(
            "css", ";as=style",
            "js", SCRIPT_PRELOAD_PARAMETERS,
            "mjs", SCRIPT_PRELOAD_PARAMETERS,
            "woff2", FONT_PRELOAD_PARAMETERS,
            "woff", FONT_PRELOAD_PARAMETERS,
            "ttf", FONT_PRELOAD_PARAMETERS,
            "otf", FONT_PRELOAD_PARAMETERS);

    private static final String HTTP_PROTOCOL_PREFIX = "HTTP/";

    private static final MethodHandle SEND_EARLY_HINTS = lookupSendEarlyHints();

    /**
     * The state of the current request, kept in the {@link FacesContext} attributes.
     */
    static final class Preloads
    {
        private final boolean eligible;
        private final boolean cspEnabled;
        private final Set<String> resourceUrls = new HashSet<>();
        private boolean preloadAdded;
        private boolean sent;

        Preloads(boolean eligible, boolean cspEnabled)
        {
            this.eligible = eligible;
            this.cspEnabled = cspEnabled;
        }

        boolean isPreloadAdded()
        {
            return preloadAdded;
        }
    }

    private EarlyHintsSupport()
    {
    }

    /**
     * Adds a <code>Link</code> preload header for the given resource URL, provided it is a Faces resource URL with a
     * preload destination, the response is not yet committed and early hints are applicable to the current request.
     */
    public static void addPreload(FacesContext facesContext, HttpServletRequest request,
            HttpServletResponse response, String resourceUrl)
    {
        if (facesContext == null || resourceUrl == null || response.isCommitted())
        {
            return;
        }

        Preloads preloads = getPreloads(facesContext, request);
        if (!preloads.eligible || !preloads.resourceUrls.add(resourceUrl))
        {
            return;
        }

        if (!facesContext.getApplication().getResourceHandler().isResourceURL(resourceUrl))
        {
            return;
        }

        String preloadParameters = getPreloadParameters(facesContext, resourceUrl);

        // A preload header can't carry the CSP nonce, so with a nonce based script-src (and 'strict-dynamic', like
        // the default policy) the browser would block the script preload.
        if (preloads.cspEnabled && SCRIPT_PRELOAD_PARAMETERS.equals(preloadParameters))
        {
            return;
        }

        if (preloadParameters != null)
        {
            response.addHeader("Link", '<' + resourceUrl + ">;rel=preload" + preloadParameters);
            preloads.preloadAdded = true;
        }
    }

    /**
     * Sends a single HTTP 103 (Early Hints) interim response with the <code>Link</code> preload headers collected so
     * far. It is only sent once per request, when at least one preload was added, the response is not yet committed,
     * the container supports it and the protocol is HTTP/2 or later, because an HTTP/1.x client or intermediary may
     * take it for the final response, as warned in section 3 of RFC 8297.
     */
    public static void sendEarlyHints(FacesContext facesContext)
    {
        if (SEND_EARLY_HINTS == null)
        {
            return;
        }

        Preloads preloads = (Preloads) facesContext.getAttributes().get(PRELOADS_KEY);
        if (preloads == null || !preloads.preloadAdded || preloads.sent)
        {
            return;
        }

        ExternalContext externalContext = facesContext.getExternalContext();
        if (externalContext.getResponse() instanceof HttpServletResponse response
                && externalContext.getRequest() instanceof HttpServletRequest request
                && !response.isCommitted()
                && isHttp2OrLater(request.getProtocol()))
        {
            preloads.sent = true;
            try
            {
                SEND_EARLY_HINTS.invokeExact(response);
            }
            catch (Throwable e)
            {
                LOG.log(Level.FINE, "Could not send the 103 Early Hints", e);
            }
        }
    }

    private static Preloads getPreloads(FacesContext facesContext, HttpServletRequest request)
    {
        Map<Object, Object> attributes = facesContext.getAttributes();
        Preloads preloads = (Preloads) attributes.get(PRELOADS_KEY);
        if (preloads == null)
        {
            preloads = new Preloads(isEligible(facesContext, request),
                    MyfacesConfig.getCurrentInstance(facesContext).isCspEnabled());
            attributes.put(PRELOADS_KEY, preloads);
        }
        return preloads;
    }

    private static boolean isEligible(FacesContext facesContext, HttpServletRequest request)
    {
        if (!MyfacesConfig.getCurrentInstance(facesContext).isEarlyHintsEnabled())
        {
            return false;
        }

        // A conditional request means the client most likely has the resources cached already.
        if (StringUtils.isNotBlank(request.getHeader("If-Modified-Since")))
        {
            return false;
        }

        // Browsers only act on preload headers of a navigation, not of an Ajax response.
        return !facesContext.getPartialViewContext().isAjaxRequest();
    }

    /**
     * @return the <code>Link</code> parameters which give a preload of the given resource URL its destination,
     *      or <code>null</code> when the resource is not worth a preload.
     */
    static String getPreloadParameters(FacesContext facesContext, String resourceUrl)
    {
        int identifier = resourceUrl.indexOf(ResourceHandler.RESOURCE_IDENTIFIER);
        if (identifier == -1)
        {
            return null;
        }

        String resourceName = resourceUrl.substring(identifier + ResourceHandler.RESOURCE_IDENTIFIER.length());
        for (char delimiter : new char[] { '?', '#', ';' })
        {
            int index = resourceName.indexOf(delimiter);
            if (index != -1)
            {
                resourceName = resourceName.substring(0, index);
            }
        }

        String mappingExtension = getResourceMappingExtension(facesContext);
        if (mappingExtension != null && resourceName.endsWith(mappingExtension))
        {
            resourceName = resourceName.substring(0, resourceName.length() - mappingExtension.length());
        }

        int dot = resourceName.lastIndexOf('.');
        if (dot == -1 || dot < resourceName.lastIndexOf('/'))
        {
            return null;
        }

        return PRELOAD_PARAMETERS.get(resourceName.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    /**
     * @return the extension which the FacesServlet mapping appends to a resource URL, or <code>null</code> when it
     *      appends none. The mapping is selected the same way as by
     *      {@link org.apache.myfaces.resource.ResourceImpl#getRequestPath()}.
     */
    private static String getResourceMappingExtension(FacesContext facesContext)
    {
        FacesServletMapping mapping = FacesServletMappingUtils.getCurrentRequestFacesServletMapping(facesContext);
        if (mapping != null && mapping.isExactMapping())
        {
            mapping = FacesServletMappingUtils.getGenericPrefixOrSuffixMapping(facesContext);
        }
        return mapping != null && mapping.isExtensionMapping() ? mapping.getExtension() : null;
    }

    /**
     * @return whether the protocol, formatted as <code>HTTP/major.minor</code> as per
     *      {@link jakarta.servlet.ServletRequest#getProtocol()}, is HTTP/2 or later.
     */
    static boolean isHttp2OrLater(String protocol)
    {
        if (protocol == null || !protocol.startsWith(HTTP_PROTOCOL_PREFIX))
        {
            return false;
        }

        int end = protocol.indexOf('.', HTTP_PROTOCOL_PREFIX.length());
        String major = protocol.substring(HTTP_PROTOCOL_PREFIX.length(), end == -1 ? protocol.length() : end);
        try
        {
            return Integer.parseInt(major) >= 2;
        }
        catch (NumberFormatException e)
        {
            return false;
        }
    }

    private static MethodHandle lookupSendEarlyHints()
    {
        try
        {
            return MethodHandles.publicLookup().findVirtual(HttpServletResponse.class, "sendEarlyHints",
                    MethodType.methodType(void.class));
        }
        catch (NoSuchMethodException | IllegalAccessException e)
        {
            LOG.log(Level.FINE, "HttpServletResponse#sendEarlyHints() is not available (requires Servlet 6.2), "
                    + "resources are only announced as Link preload headers on the final response");
            return null;
        }
    }
}
