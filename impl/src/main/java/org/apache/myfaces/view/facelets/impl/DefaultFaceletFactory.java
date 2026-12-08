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
package org.apache.myfaces.view.facelets.impl;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.URL;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import jakarta.el.ELException;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.faces.FacesException;
import jakarta.faces.FactoryFinder;
import jakarta.faces.annotation.View;
import jakarta.faces.application.ProjectStage;
import jakarta.faces.application.ViewHandler;
import jakarta.faces.application.ViewResource;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import org.apache.myfaces.context.InvalidFileException;
import jakarta.faces.view.facelets.Facelet;
import jakarta.faces.view.facelets.FaceletCache;
import jakarta.faces.view.facelets.FaceletCacheFactory;
import jakarta.faces.view.facelets.FaceletContext;
import jakarta.faces.view.facelets.FaceletException;
import org.apache.myfaces.cdi.util.CDIUtils;
import org.apache.myfaces.config.webparameters.MyfacesConfig;
import org.apache.myfaces.resource.ResourceLoaderUtils;
import org.apache.myfaces.core.api.shared.lang.Assert;
import org.apache.myfaces.util.ExternalSpecifications;
import org.apache.myfaces.view.facelets.AbstractFaceletCache;
import org.apache.myfaces.view.facelets.FaceletFactory;
import org.apache.myfaces.view.facelets.compiler.Compiler;

/**
 * Default FaceletFactory implementation.
 * 
 * @author Jacob Hookom
 * @version $Id$
 */
public final class DefaultFaceletFactory extends FaceletFactory
{
    private static final long INFINITE_DELAY = -1;
    private static final long NO_CACHE_DELAY = 0;
    
    protected static final Logger log = Logger.getLogger(DefaultFaceletFactory.class.getName());

    private Optional<URL> _baseUrl;
    private Compiler _compiler;
    private Map<String, DefaultFacelet> _compositeComponentMetadataFacelets;
    private long _refreshPeriod;
    private Map<String, URL> _relativeLocations;
    private Map<String, Boolean> _managedFacelet;
    private volatile Set<String> _allowedSuffixes;
    private volatile Set<String> _additionalAllowedFiles;
    
    private FaceletCache<Facelet> _faceletCache;
    private AbstractFaceletCache<Facelet> _abstractFaceletCache;
    private boolean viewUniqueIdsCacheEnabled;
    
    public DefaultFaceletFactory(Compiler compiler) throws IOException
    {
        this(compiler, -1);
    }

    public DefaultFaceletFactory(Compiler compiler, long refreshPeriod)
    {
        Assert.notNull(compiler, "compiler");

        _compiler = compiler;

        _compositeComponentMetadataFacelets = new HashMap<>();
        _relativeLocations = new HashMap<>();
        _managedFacelet = new HashMap<>();

        _refreshPeriod = refreshPeriod < 0 ? INFINITE_DELAY : refreshPeriod * 1000;
        
        // facelet cache. Lookup here, because after all this is a "part" of the facelet factory implementation.
        FaceletCacheFactory cacheFactory
                = (FaceletCacheFactory) FactoryFinder.getFactory(FactoryFinder.FACELET_CACHE_FACTORY);
        _faceletCache = (FaceletCache<Facelet>) cacheFactory.getFaceletCache();
        
        FaceletCache.MemberFactory<Facelet> faceletFactory = (URL url) -> _createFacelet(url);
        FaceletCache.MemberFactory<Facelet> viewMetadataFaceletFactory = (URL url) -> _createViewMetadataFacelet(url);
        
        if (_faceletCache instanceof AbstractFaceletCache)
        {
            _abstractFaceletCache = (AbstractFaceletCache<Facelet>) _faceletCache;
            
            FaceletCache.MemberFactory<Facelet> compositeComponentMetadataFaceletFactory = 
                (URL url) -> _createCompositeComponentMetadataFacelet(url);

            try
            {
                _abstractFaceletCache.setCacheFactories(faceletFactory, 
                        viewMetadataFaceletFactory, compositeComponentMetadataFaceletFactory);
            } 
            catch (Exception e)
            {
                throw new FacesException(
                    "Cannot call setMemberFactories method, Initialization of FaceletCache failed.", e);
            }   
        }
        else
        {
            // Note that FaceletCache.setMemberFactories method is protected, and this is the place where call
            // this method has sense, because DefaultFaceletFactory is the responsible to create Facelet instances.
            // The only way to do it is using reflection, and it has sense, because in this way it is possible to
            // setup a java SecurityManager that prevents call this method (because it is protected, and to do that
            // the code first check for "suppressAccessChecks" permission).
            try
            {
                _faceletCache.setCacheFactories(faceletFactory, viewMetadataFaceletFactory);
            } 
            catch (Exception e)
            {
                throw new FacesException(
                    "Cannot call setMemberFactories method, Initialization of FaceletCache failed.", e);
            }            
        }

        if (log.isLoggable(Level.FINE))
        {
            log.fine("Rrefresh period " + _refreshPeriod);
        }

        this.viewUniqueIdsCacheEnabled = MyfacesConfig.getCurrentInstance().isViewUniqueIdsCacheEnabled();
    }

    /**
     * Compiler this factory uses
     * 
     * @return final Compiler instance
     */
    public Compiler getCompiler()
    {
        return _compiler;
    }
    
    private URL getBaseUrl()
    {
        if (_baseUrl == null)
        {
            FacesContext context = FacesContext.getCurrentInstance();
            ViewResource resource = context.getApplication().getResourceHandler().createViewResource(context, "/");
            _baseUrl = Optional.ofNullable(resource == null ? null : resource.getURL());
        }
        return _baseUrl.isPresent() ? _baseUrl.get() : null;
    }

    /*
     * (non-Javadoc)
     * 
     * @see org.apache.myfaces.view.facelets.FaceletFactory#getFacelet(java.lang.String)
     */
    @Override
    public Facelet getFacelet(FacesContext facesContext, String uri) 
        throws IOException, FaceletException, FacesException, ELException
    {
        Boolean isManagedFacelet = _managedFacelet.get(uri);
        if (isManagedFacelet == null || isManagedFacelet)
        {
            Facelet facelet = null;
            if (ExternalSpecifications.isCDIAvailable(facesContext.getExternalContext()))
            {
                BeanManager bm = CDIUtils.getBeanManager(facesContext);
                facelet = CDIUtils.get(bm, Facelet.class, true, View.Literal.of(uri));
            }
            _managedFacelet.put(uri, facelet != null);
            if (facelet != null)
            {
                return facelet;
            }
        }

        URL url = _relativeLocations.get(uri);
        if (url == null)
        {
            url = resolveURL(facesContext, getBaseUrl(), uri);
            if (url != null)
            {
                ViewResource viewResource = (ViewResource) facesContext.getAttributes().get(
                    FaceletFactory.LAST_RESOURCE_RESOLVED);
                if (viewResource != null)
                {
                    // If a view resource has been used to resolve a resource, the cache is in
                    // the ResourceHandler implementation. No need to cache in _relativeLocations.
                }
                else
                {
                    Map<String, URL> newLoc = new HashMap<>(_relativeLocations);
                    newLoc.put(uri, url);
                    _relativeLocations = newLoc;
                }
            }
            else
            {
                throw new IOException('\'' + uri + "' not found.");
            }
        }
        return this.getFacelet(url);
    }

    /**
     * Create a Facelet from the passed URL. This method checks if the cached Facelet needs to be refreshed before
     * returning. If so, uses the passed URL to build a new instance;
     * 
     * @param url
     *            source url
     * @return Facelet instance
     * @throws IOException
     * @throws FaceletException
     * @throws FacesException
     * @throws ELException
     */
    @Override
    public Facelet getFacelet(URL url) throws IOException, FaceletException, FacesException, ELException
    {
        return _faceletCache.getFacelet(url);
    }
    
    
    @Override
    public Facelet getFacelet(FaceletContext ctx, URL url) 
            throws IOException, FaceletException, FacesException, ELException
    {
        if (_abstractFaceletCache != null)
        {
            return _abstractFaceletCache.getFacelet(ctx, url);
        }
        else
        {
            return _faceletCache.getFacelet(url);
        }
    }

    public long getRefreshPeriod()
    {
        return _refreshPeriod;
    }

    /**
     * Resolves a path to a URL. Absolute paths (starting with '/') are resolved via ExternalContext, relative
     * paths against the source URL.
     * <p>
     * The checks run in this order, and each one closes a different hole:
     * <ol>
     * <li>{@code validateAuthoredPath}: the authored path is a path, never a URL. The checks below compare URL
     * text, so the text must be what the file/jar handlers will open. Without it "%2e%2e/",
     * "jar:http://host/x.jar!/..." or "foo.properties?.xhtml" pass the text checks and open something else
     * (traversal, SSRF, suffix bypass). A path starting with "//" is not rejected: it is an absolute path that
     * the ResourceHandler looks up inside the web application, never a network-path reference.</li>
     * <li>Containment ({@code escapesApplication}): a relative path with "../" must not climb out of the web
     * application (or, for a library jar, out of its "META-INF/resources" root). Absolute paths need no such
     * check: the container scopes them to the web application.</li>
     * <li>Suffix ({@code mappingAllowed}): only Facelet suffixes (plus
     * {@link MyfacesConfig#FACELETS_ADDITIONAL_ALLOWED_FILES}) can be included, or a Facelet could read arbitrary
     * files (properties, keystores, class files) as markup.</li>
     * <li>Known configuration file ({@code isProtectedResource}): an application may register ".xml" as a
     * Facelet suffix, which would make web.xml, log4j2.xml and other XML configuration includable. The suffix
     * check cannot tell those apart from real Facelets, so the well-known file names are refused as an extra
     * precaution, unless listed by their exact name in the additional allowed files. This is a block list: a
     * configuration file with another name is not covered by it.</li>
     * </ol>
     * The resolved URL stays in the container and archive of the source by construction, not by a comparison:
     * the authored path cannot contain ':' or "!/", and a leading '/' takes the absolute route, so only the path
     * of the source URL can change.
     * <p>
     * The UnitTest project stage uses synthetic paths: only the first check runs there, the others are skipped.
     * @param context FacesContext
     * @param source base URL for relative resolution
     * @param path path to resolve
     * @return resolved URL
     * @throws IOException if path is invalid or not found
     */
    public URL resolveURL(FacesContext context, URL source, String path) throws IOException
    {
        validateAuthoredPath(path);

        boolean absolute = path.startsWith("/");
        boolean viaSourceUrl = !absolute && source != null;

        URL resolved;
        if (viaSourceUrl)
        {
            resolved = new URL(source, path);
        }
        else
        {
            if (absolute)
            {
                // getFacelet() reads this to decide whether the result is cached in _relativeLocations
                context.getAttributes().put(LAST_RESOURCE_RESOLVED, null);
            }
            // Absolute paths are scoped to the web application by the container. A relative path without a
            // source Facelet falls back to the ExternalContext too.
            resolved = resolveURL(context, path);
            if (resolved == null)
            {
                throw new FileNotFoundException("Cannot resolve path '" + path + "'");
            }
        }

        if (!context.isProjectStage(ProjectStage.UnitTest))
        {
            String checkedPath = viaSourceUrl ? resolved.getPath() : path;
            validateResolved(context, source, path, checkedPath, resolved, absolute);
        }
        return resolved;
    }

    /** Containment, suffix and known-configuration checks, in this order. Throws on the first one that fails. */
    private void validateResolved(FacesContext context, URL source, String path, String checkedPath,
            URL resolved, boolean absolute) throws InvalidFileException
    {
        if (!absolute && escapesApplication(source, resolved))
        {
            throw new InvalidFileException(InvalidFileException.Reason.PATH_TRAVERSAL,
                    "Path escapes application base: " + path);
        }
        if (!mappingAllowed(context, checkedPath))
        {
            throw new InvalidFileException(InvalidFileException.Reason.INVALID_EXTENSION,
                    "Invalid path provided: " + path);
        }
        if (isProtectedResource(context, checkedPath, resolved))
        {
            throw new InvalidFileException(InvalidFileException.Reason.PROTECTED_RESOURCE,
                    "Protected resource: " + path);
        }
    }

    // Path-validation helpers

    /**
     * Returns true if a relative path resolved to a place outside the application: neither below the application
     * base nor, for a Facelet in a library jar, below the "META-INF/resources" root of the source.
     */
    private boolean escapesApplication(URL source, URL resolved)
    {
        if (isWithinBase(resolved))
        {
            return false;
        }
        return source == null || !isWithinResourceRoot(source, resolved);
    }

    /**
     * Returns true if the path is a well-known configuration file (web.xml, ...) that is not listed by its exact
     * name in the additional allowed files. Both the authored and the resolved path are checked, since the
     * resolved URL may differ from the authored path.
     */
    private boolean isProtectedResource(FacesContext context, String normalizedPath, URL resolved)
    {
        boolean blockedName = isBlockedFile(normalizedPath) || isBlockedFile(resolved.getPath());
        return blockedName && !isAdditionalAllowedName(context, normalizedPath);
    }

    /**
     * Rejects an authored path (e.g. the value of ui:include src) that is not a plain path.
     * <p>
     * The containment checks below compare URL <em>text</em>, but the file/jar handlers later decode that
     * text (percent escapes, "jar:" nesting, ...). Anything that makes the two views differ is rejected here,
     * so the text that was checked is the text that is opened:
     * <ul>
     * <li>a scheme (any ':'), e.g. "file:", "jar:http://...": the path is never a URL</li>
     * <li>an archive delimiter "!/"</li>
     * <li>'%' (encoded dots/slashes such as "%2e%2e") and backslashes</li>
     * <li>'?', '#' and ';': URL based resolution drops a query or fragment while the absolute and no-source
     * routes keep it as part of the name, so the suffix of "foo.xhtml?x=.xml" would depend on the route. A ';'
     * starts a path parameter ("web.xml;.xhtml", "WEB-INF;x/web.xml") that servlet containers strip before they
     * map the path to a file, but "file:" URLs keep as part of the name</li>
     * <li>control characters</li>
     * <li>a segment made only of dots/blanks other than "." and ".." (aliases of ".." on some file systems)</li>
     * </ul>
     * The characters are checked first, then the segments, so a path with both a scheme and a dots-only segment
     * is reported as a scheme. Messages never echo the path, since it has not been validated yet.
     */
    private static void validateAuthoredPath(String path) throws InvalidFileException
    {
        Assert.notNull(path, "path");
        for (int i = 0; i < path.length(); i++)
        {
            char c = path.charAt(i);
            if (c == ':' || (c == '!' && path.startsWith("!/", i)))
            {
                throw new InvalidFileException(InvalidFileException.Reason.DISALLOWED_SCHEME,
                        "Remote or disallowed scheme or archive delimiter in path at index " + i);
            }
            if (isIllegalPathChar(c))
            {
                throw new InvalidFileException(InvalidFileException.Reason.PATH_TRAVERSAL,
                        "Illegal character in path at index " + i);
            }
        }
        for (String segment : path.split("/", -1))
        {
            if (isDotOrBlankAlias(segment))
            {
                throw new InvalidFileException(InvalidFileException.Reason.PATH_TRAVERSAL,
                        "Invalid path segment");
            }
        }
    }

    /** '%', '?', '#', ';', backslash and control characters. */
    private static boolean isIllegalPathChar(char c)
    {
        return c == '%' || c == '?' || c == '#' || c == ';' || c == '\\' || c < 0x20 || c == 0x7F;
    }

    /** Only dots and blanks, but not "." or "..": an alias of ".." on some file systems. */
    private static boolean isDotOrBlankAlias(String segment)
    {
        return !segment.isEmpty() && !segment.equals(".") && !segment.equals("..")
                && segment.chars().allMatch(ch -> ch == '.' || ch == ' ');
    }

    /**
     * Names (lower case) of well-known XML configuration and deployment files. They are refused even when ".xml"
     * is registered as a Facelet suffix, which would otherwise let a Facelet read them. Only the file name is
     * compared, wherever the file is located.
     */
    private static final Set<String> BLOCKED_FILES = Set.of(
            "web.xml", "web-fragment.xml", "faces-config.xml", "beans.xml", "persistence.xml", "orm.xml",
            "validation.xml", "context.xml", "application.xml", "ejb-jar.xml", "weblogic.xml", "jboss-web.xml",
            "jboss-deployment-structure.xml", "glassfish-web.xml", "sun-web.xml", "jetty-web.xml", "jetty-env.xml",
            "ibm-web-ext.xml", "ibm-web-bnd.xml", "log4j.xml", "log4j2.xml", "logback.xml", "hibernate.cfg.xml",
            "applicationcontext.xml");

    /**
     * Returns true if the last segment of the path is the name of a well-known configuration file. The
     * comparison ignores case, since the file systems of Windows and macOS do.
     */
    private static boolean isBlockedFile(String path)
    {
        if (path == null)
        {
            return false;
        }
        String fileName = path.substring(path.lastIndexOf('/') + 1);
        return BLOCKED_FILES.contains(fileName.toLowerCase(Locale.ROOT));
    }

    /** Verifies that resolved URL is contained within the application base. */
    private boolean isWithinBase(URL resolved)
    {
        URL base = getBaseUrl();
        if (base == null)
        {
            return true;
        }
        
        // Compare path components (scheme-agnostic): extract path after "!" for jar URLs
        String basePath = extractResourcePath(base.toExternalForm());
        String resolvedPath = extractResourcePath(resolved.toExternalForm());
        
        if (!basePath.endsWith("/"))
        {
            basePath = basePath + "/";
        }
        return resolvedPath.startsWith(basePath);
    }
    
    /**
     * Verifies that resolved URL stays within the same "META-INF/resources" root as the source URL.
     * Adde under MYFACES-4780
     */
    private boolean isWithinResourceRoot(URL source, URL resolved)
    {
        String marker = "/META-INF/resources/";
        String sourceStr = source.toExternalForm();
        int idx = sourceStr.indexOf(marker);
        if (idx < 0)
        {
            return false;
        }
        String root = sourceStr.substring(0, idx + marker.length());
        return resolved.toExternalForm().startsWith(root);
    }

    /** Extract the in-archive path from jar/wsjar/file URLs (path after "!" for jar URLs). */
    private String extractResourcePath(String urlStr)
    {
        int jarSep = urlStr.indexOf('!');
        if (jarSep >= 0)
        {
            // jar: or wsjar: URL — extract path after "!"
            return urlStr.substring(jarSep + 1);
        }
        // Regular file: URL — extract path component
        int fileIdx = urlStr.indexOf("file:");
        if (fileIdx >= 0)
        {
            return urlStr.substring(fileIdx + 5);
        }
        return urlStr;
    }

    /**
     * Returns true if normalizedPath ends with a configured Facelet extension, or matches one of the entries
     * of {@link MyfacesConfig#FACELETS_ADDITIONAL_ALLOWED_FILES}.
     */
    private boolean mappingAllowed(FacesContext context, String normalizedPath)
    {
        if (normalizedPath == null || normalizedPath.isEmpty())
        {
            return false;
        }
        int dotIndex = normalizedPath.lastIndexOf('.');
        if (dotIndex >= 0 && getAllowedSuffixes(context).contains(normalizedPath.substring(dotIndex)))
        {
            return true;
        }
        return isAdditionalAllowedFile(context, normalizedPath);
    }

    /**
     * Returns true if the last segment of the path matches an entry of the additional allowed files:
     * "*.ext" matches by extension, any other entry is an exact file name. Matching is case sensitive.
     */
    private boolean isAdditionalAllowedFile(FacesContext context, String normalizedPath)
    {
        if (isAdditionalAllowedName(context, normalizedPath))
        {
            return true;
        }
        Set<String> additional = getAdditionalAllowedFiles(context);
        String fileName = normalizedPath.substring(normalizedPath.lastIndexOf('/') + 1);
        int dotIndex = fileName.lastIndexOf('.');
        return dotIndex >= 0 && additional.contains("*" + fileName.substring(dotIndex));
    }

    /**
     * Returns true if the last segment of the path is listed by its exact name in the additional allowed files.
     * An extension pattern ("*.xml") does not count: it would lift the block of web.xml and every other
     * well-known configuration file with it. Matching is case sensitive.
     */
    private boolean isAdditionalAllowedName(FacesContext context, String normalizedPath)
    {
        String fileName = normalizedPath.substring(normalizedPath.lastIndexOf('/') + 1);
        return !fileName.isEmpty() && getAdditionalAllowedFiles(context).contains(fileName);
    }

    /** Returns cached set of "*.ext" patterns and exact file names from the additional allowed files param. */
    private Set<String> getAdditionalAllowedFiles(FacesContext context)
    {
        if (_additionalAllowedFiles == null)
        {
            Set<String> allowed = new HashSet<>();
            for (String entry : MyfacesConfig.getCurrentInstance(context).getFaceletsAdditionalAllowedFiles())
            {
                entry = entry.trim();
                boolean extensionPattern = entry.length() > 2 && entry.startsWith("*.")
                        && entry.indexOf('*', 1) < 0;
                boolean fileName = !entry.isEmpty() && entry.indexOf('*') < 0;
                if ((extensionPattern || fileName) && entry.indexOf('/') < 0 && entry.indexOf('\\') < 0)
                {
                    allowed.add(entry);
                }
                else if (!entry.isEmpty())
                {
                    log.warning("Ignoring invalid entry '" + entry + "' in "
                            + MyfacesConfig.FACELETS_ADDITIONAL_ALLOWED_FILES
                            + ": expected a file name like 'abc.txt' or an extension pattern like '*.jpg'");
                }
            }
            if (!allowed.isEmpty())
            {
                log.warning(MyfacesConfig.FACELETS_ADDITIONAL_ALLOWED_FILES + " is set to " + allowed
                        + ": files matching these entries can be included from a Facelet. A well-known"
                        + " configuration file (web.xml, ...) is included only if it is listed by its exact name,"
                        + " an extension pattern does not lift its block. Make sure this is intended.");
            }
            _additionalAllowedFiles = allowed;
        }
        return _additionalAllowedFiles;
    }

    /**
     * Suffixes always accepted in addition to the configured Facelet suffixes and view mappings.
     */
    private static final Set<String> DEFAULT_ALLOWED_SUFFIXES = Set.of(".html", ".jsf", ".faces", ".xhtml");

    /** Returns cached set of allowed Facelet suffixes built from init parameters. */
    private Set<String> getAllowedSuffixes(FacesContext context)
    {
        if (_allowedSuffixes == null)
        {
            ExternalContext ec = context.getExternalContext();

            String suffixParam = ec.getInitParameter(ViewHandler.FACELETS_SUFFIX_PARAM_NAME);
            if (suffixParam == null)
            {
                suffixParam = ViewHandler.DEFAULT_FACELETS_SUFFIX;
            }
            Set<String> allowed = new HashSet<>(Arrays.asList(suffixParam.trim().split("\\s+")));

            String mappingsParam = ec.getInitParameter(ViewHandler.FACELETS_VIEW_MAPPINGS_PARAM_NAME);
            if (mappingsParam == null)
            {
                mappingsParam = ec.getInitParameter("facelets.VIEW_MAPPINGS");
            }
            if (mappingsParam != null)
            {
                for (String token : mappingsParam.split(";"))
                {
                    token = token.trim();
                    if (token.startsWith("*."))
                    {
                        allowed.add(token.substring(1));
                    }
                }
            }

            allowed.addAll(DEFAULT_ALLOWED_SUFFIXES);

            if (log.isLoggable(Level.FINE))
            {
                log.fine("Allowed Facelet suffixes: " + allowed);
            }

            _allowedSuffixes = allowed;
        }
        return _allowedSuffixes;
    }

    /**
     * Template method for determining if the Facelet needs to be refreshed.
     * 
     * @param facelet
     *            Facelet that could have expired
     * @return true if it needs to be refreshed
     */
    protected boolean needsToBeRefreshed(DefaultFacelet facelet)
    {
        // if set to 0, constantly reload-- nocache
        if (_refreshPeriod == NO_CACHE_DELAY)
        {
            return true;
        }

        // if set to -1, never reload
        if (_refreshPeriod == INFINITE_DELAY)
        {
            return false;
        }

        long target = facelet.getCreateTime() + _refreshPeriod;
        if (System.currentTimeMillis() > target)
        {
            // Should check for file modification
            try
            {
                long lastModified = ResourceLoaderUtils.getResourceLastModified(facelet.getSource());

                return lastModified == 0 || lastModified > target;
            }
            catch (IOException e)
            {
                throw new FaceletException("Error Checking Last Modified for " + facelet.getAlias(), e);
            }
        }

        return false;
    }

    /**
     * Uses the internal Compiler reference to build a Facelet given the passed URL.
     * 
     * @param url
     *            source
     * @return a Facelet instance
     * @throws IOException
     * @throws FaceletException
     * @throws FacesException
     * @throws ELException
     */
    private DefaultFacelet _createFacelet(URL url) throws IOException, FaceletException, FacesException, ELException
    {
        if (log.isLoggable(Level.FINE))
        {
            log.fine("Creating Facelet for: " + url);
        }

        URL baseUrl = getBaseUrl();
        String alias = '/' + _removeFirst(url.getFile(), baseUrl == null ? "" : baseUrl.getFile());
        try
        {
            Compiler.CompilerResult result = _compiler.compile(url, alias);
            DefaultFacelet f = new DefaultFacelet(this, _compiler.createExpressionFactory(), url, alias, alias,
                    result.getFaceletHandler(), viewUniqueIdsCacheEnabled, result.getDoctype());
            return f;
        }
        catch (FileNotFoundException fnfe)
        {
            throw new FileNotFoundException("Facelet " + alias + " not found at: " + url.toExternalForm());
        }
    }
    
    /**
     * @since 2.0
     * @param url
     * @return
     * @throws IOException
     * @throws FaceletException
     * @throws FacesException
     * @throws ELException
     */
    private DefaultFacelet _createViewMetadataFacelet(URL url)
            throws IOException, FaceletException, FacesException, ELException
    {
        if (log.isLoggable(Level.FINE))
        {
            log.fine("Creating Facelet used to create View Metadata for: " + url);
        }

        // The alias is used later for informative purposes, so we append 
        // some prefix to identify later where the errors comes from.
        URL baseUrl = getBaseUrl();
        String faceletId = '/' + _removeFirst(url.getFile(), baseUrl == null ? "" : baseUrl.getFile());
        String alias = "/viewMetadata" + faceletId;
        try
        {
            Compiler.CompilerResult result = _compiler.compileViewMetadata(url, alias);
            DefaultFacelet f = new DefaultFacelet(this, _compiler.createExpressionFactory(), url, alias, 
                    faceletId, result.getFaceletHandler(), viewUniqueIdsCacheEnabled, result.getDoctype());
            return f;
        }
        catch (FileNotFoundException fnfe)
        {
            throw new FileNotFoundException("Facelet " + alias + " not found at: " + url.toExternalForm());
        }
    }
    
    /**
     * @since 2.0.1
     * @param url
     * @return
     * @throws IOException
     * @throws FaceletException
     * @throws FacesException
     * @throws ELException
     */
    private DefaultFacelet _createCompositeComponentMetadataFacelet(URL url)
            throws IOException, FaceletException, FacesException, ELException
    {
        if (log.isLoggable(Level.FINE))
        {
            log.fine("Creating Facelet used to create Composite Component Metadata for: " + url);
        }

        // The alias is used later for informative purposes, so we append 
        // some prefix to identify later where the errors comes from.
        URL baseUrl = getBaseUrl();
        String alias = "/compositeComponentMetadata/" + _removeFirst(url.getFile(),
                baseUrl == null ? "" : baseUrl.getFile());
        try
        {
            Compiler.CompilerResult result = _compiler.compileCompositeComponentMetadata(url, alias);
            DefaultFacelet f = new DefaultFacelet(this, _compiler.createExpressionFactory(), url, alias,
                    alias, result.getFaceletHandler(), true, viewUniqueIdsCacheEnabled, result.getDoctype());
            return f;
        }
        catch (FileNotFoundException fnfe)
        {
            throw new FileNotFoundException("Facelet " + alias + " not found at: " + url.toExternalForm());
        }
    }

    /**
     * Works in the same way as getFacelet(String uri), but redirect
     * to getViewMetadataFacelet(URL url)
     * @since 2.0
     */
    @Override
    public Facelet getViewMetadataFacelet(FacesContext facesContext, String uri) 
        throws IOException
    {
        Boolean isManagedFacelet = _managedFacelet.get(uri);
        if (isManagedFacelet == null || isManagedFacelet)
        {
            Facelet facelet = null;
            if (ExternalSpecifications.isCDIAvailable(facesContext.getExternalContext()))
            {
                BeanManager bm = CDIUtils.getBeanManager(facesContext);
                facelet = CDIUtils.get(bm, Facelet.class, true, View.Literal.of(uri));
            }
            _managedFacelet.put(uri, facelet != null);
            if (facelet != null)
            {
                return facelet;
            }
        }
        
        URL url = _relativeLocations.get(uri);
        if (url == null)
        {
            url = resolveURL(facesContext, getBaseUrl(), uri);
            ViewResource viewResource = (ViewResource) facesContext.getAttributes().get(
                FaceletFactory.LAST_RESOURCE_RESOLVED);
            if (url != null)
            {
                if (viewResource != null)
                {
                    // If a view resource has been used to resolve a resource, the cache is in
                    // the ResourceHandler implementation. No need to cache in _relativeLocations.
                }
                else
                {
                    Map<String, URL> newLoc = new HashMap<>(_relativeLocations);
                    newLoc.put(uri, url);
                    _relativeLocations = newLoc;
                }
            }
            else
            {
                throw new IOException('\'' + uri + "' not found.");
            }
        }
        return this.getViewMetadataFacelet(url);
    }

    /**
     * @since 2.0
     */
    @Override
    public Facelet getViewMetadataFacelet(URL url) throws IOException,
            FaceletException, FacesException, ELException
    {
        if (_abstractFaceletCache != null)
        {
            return _abstractFaceletCache.getViewMetadataFacelet(url);
        }
        else
        {
            return _faceletCache.getViewMetadataFacelet(url);
        }
    }
    
    /**
     * Works in the same way as getFacelet(String uri), but redirect
     * to getViewMetadataFacelet(URL url)
     * @since 2.0.1
     */
    @Override
    public Facelet getCompositeComponentMetadataFacelet(FacesContext facesContext, String uri)
        throws IOException
    {
        URL url = _relativeLocations.get(uri);
        if (url == null)
        {
            url = resolveURL(facesContext, getBaseUrl(), uri);
            ViewResource viewResource = (ViewResource) facesContext.getAttributes().get(
                FaceletFactory.LAST_RESOURCE_RESOLVED);            
            if (url != null)
            {
                if (viewResource != null)
                {
                    // If a view resource has been used to resolve a resource, the cache is in
                    // the ResourceHandler implementation. No need to cache in _relativeLocations.
                }
                else
                {
                    Map<String, URL> newLoc = new HashMap<>(_relativeLocations);
                    newLoc.put(uri, url);
                    _relativeLocations = newLoc;
                }
            }
            else
            {
                throw new IOException('\'' + uri + "' not found.");
            }
        }
        return this.getCompositeComponentMetadataFacelet(url);
    }

    /**
     * @since 2.0.1
     */
    @Override
    public Facelet getCompositeComponentMetadataFacelet(URL url) throws IOException,
            FaceletException, FacesException, ELException
    {
        if (_abstractFaceletCache != null)
        {
            return _abstractFaceletCache.getCompositeComponentMetadataFacelet(url);
        }
        else
        {
            Assert.notNull(url, "url");

            String key = url.toString();

            DefaultFacelet f = _compositeComponentMetadataFacelets.get(key);

            if (f == null || this.needsToBeRefreshed(f))
            {
                f = this._createCompositeComponentMetadataFacelet(url);
                if (_refreshPeriod != NO_CACHE_DELAY)
                {
                    Map<String, DefaultFacelet> newLoc
                            = new HashMap<>(_compositeComponentMetadataFacelets);
                    newLoc.put(key, f);
                    _compositeComponentMetadataFacelets = newLoc;
                }
            }
            return f;
        }
    }
    
    private URL resolveURL(FacesContext context, String path)
    {
        ViewResource resource = context.getApplication().getResourceHandler().createViewResource(context, path);
        if (resource != null)
        {
            context.getAttributes().put(FaceletFactory.LAST_RESOURCE_RESOLVED, resource);
            return resource.getURL();
        }
        return null;
    }

    @Override
    public Facelet compileComponentFacelet(String taglibURI, String tagName, Map<String,Object> attributes)
    {
        Compiler.CompilerResult result = _compiler.compileComponent(taglibURI, tagName, attributes);
        String alias = "/component/oamf:"+tagName;
        return new DefaultFacelet(this, _compiler.createExpressionFactory(), getBaseUrl(), alias, alias,
                result.getFaceletHandler(), viewUniqueIdsCacheEnabled, result.getDoctype());
    }
    
    /**
     * Removes the first appearance of toRemove in string.
     *
     * Works just like string.replaceFirst(toRemove, ""), except that toRemove
     * is not treated as a regex (which could cause problems with filenames).
     *
     * @param string
     * @param toRemove
     * @return
     */
    private String _removeFirst(String string, String toRemove)
    {
        // do exactly what String.replaceFirst(toRemove, "") internally does,
        // except treating the search as literal text and not as regex

        return Pattern.compile(toRemove, Pattern.LITERAL).matcher(string).replaceFirst("");
    }

}
