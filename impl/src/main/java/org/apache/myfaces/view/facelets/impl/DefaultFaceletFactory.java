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

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.URL;
import java.nio.file.InvalidPathException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import jakarta.el.ELException;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.faces.FacesException;
import jakarta.faces.FactoryFinder;
import jakarta.faces.annotation.View;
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

    /**
     * The directories a library serves Facelets from, as they appear in the URL of a Facelet. The first is one
     * root for everything below it; the other two hold one subdirectory per contract or flow, and each of those
     * is a root of its own, so a flow or contract cannot reach into another.
     */
    private static final String RESOURCES_DIR = "/META-INF/resources/";
    private static final String CONTRACTS_DIR = "/META-INF/contracts/";
    private static final String FLOWS_DIR = "/META-INF/flows/";

    protected static final Logger log = Logger.getLogger(DefaultFaceletFactory.class.getName());

    private Optional<URL> _baseUrl;
    private Optional<URL> _realPathRootUrl;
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
    
    /**
     * Returns the directory of the web application on the disk as a file: URL, or null if the application is not
     * on the disk (getRealPath("/") is null). The URL of the root can have another scheme than the URLs of the
     * Facelets in it, for example a root that is not a "file:" URL (such as "jndi:", "vfs:" or "wsjar:") while the
     * Facelets are "file:" URLs, so the path of {@link #getBaseUrl()} is no prefix of theirs. This is a second root
     * for the Facelets of the application, never a replacement for the first.
     */
    private URL getRealPathRootUrl()
    {
        if (_realPathRootUrl == null)
        {
            URL url = null;
            String realPath = FacesContext.getCurrentInstance().getExternalContext().getRealPath("/");
            if (realPath != null)
            {
                try
                {
                    url = new File(realPath).getAbsoluteFile().toPath().normalize().toUri().toURL();
                }
                catch (IOException | InvalidPathException e)
                {
                    log.log(Level.FINE, "No real path root for " + realPath, e);
                }
            }
            _realPathRootUrl = Optional.ofNullable(url);
        }
        return _realPathRootUrl.orElse(null);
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
     * <li>Containment ({@code escapesApplication}): a relative path with "../" must stay in the container (the
     * archive, or the file system tree) of the Facelet that declared it, and inside the web application or, for a
     * library jar, inside its resource root: "META-INF/resources", or the contract or flow directory below
     * "META-INF/contracts" or "META-INF/flows" the Facelet is in. Absolute paths need no such check: the
     * container scopes them to the web application.</li>
     * <li>Suffix ({@code mappingAllowed}): only Facelet suffixes (plus
     * {@link MyfacesConfig#FACELETS_ADDITIONAL_ALLOWED_FILES}) can be included, or a Facelet could read arbitrary
     * files (properties, keystores, class files) as markup.</li>
     * <li>Known configuration file ({@code isProtectedResource}): an application may register ".xml" as a
     * Facelet suffix, which would make web.xml, log4j2.xml and other XML configuration includable. The suffix
     * check cannot tell those apart from real Facelets, so the well-known file names are refused as an extra
     * precaution, unless listed by their exact name in the additional allowed files. This is a block list: a
     * configuration file with another name is not covered by it.</li>
     * </ol>
     * Containment relies on two facts, and the second is checked, not assumed:
     * <ul>
     * <li>The authored path has no ':' and no "!/" ({@code validateAuthoredPath}), and a leading '/' takes the
     * absolute route. Resolving it against the source can therefore only change the path of the source URL: it
     * cannot name another scheme, host or archive.</li>
     * <li>Such a path can still consume the archive delimiter of the source with enough "../", on a handler that
     * resolves them as text. The container (the part of the path before the first "!/") of the result must
     * therefore equal that of the source, and the result is compared only after that. See
     * {@code escapesApplication}.</li>
     * </ul>
     * The application base is only used for a Facelet in the application's own container. A Facelet in a library
     * jar is not bounded by it, since its archive paths can look like the application's ("/WEB-INF/...").
     * <p>
     * The checks run in every project stage, UnitTest included.
     * @param context FacesContext
     * @param source base URL for relative resolution
     * @param path path to resolve
     * @return resolved URL
     * @throws IOException if path is invalid or not found
     */
    public URL resolveURL(FacesContext context, URL source, String path) throws IOException
    {
        if (log.isLoggable(Level.FINE))
        {
            // The path is authored and not validated yet: control characters are replaced so it cannot forge a line
            log.fine("Resolving include path '" + (path == null ? null : path.replaceAll("\\p{Cntrl}", "?"))
                    + "' from source " + source);
        }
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

        String checkedPath = viaSourceUrl ? resolved.getPath() : path;
        validateResolved(context, source, path, checkedPath, resolved, absolute);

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
     * Returns true if a relative path resolved to a place outside the application. The rules, in order:
     * <ol>
     * <li>The result must be in the same container as what it was resolved from (the source Facelet, or the
     * application base when there is no source), see {@link #getContainer(URL)}.</li>
     * <li>A Facelet of the application (same container as the base) may reach anything below the base, or below
     * the real path of the application.</li>
     * <li>Any other Facelet, such as one in a library jar, may only reach its own resource root, see
     * {@link #getResourceRoot(URL)}. The base is no use to it: an archive's own paths can look like the
     * application's ("/WEB-INF/..."), and only the container tells them apart.</li>
     * <li>Without an application base (the ResourceHandler has no URL for "/") a Facelet in an archive is
     * confined by its container. A Facelet that is not in an archive has no container to confine it, since a
     * file system is one container, so it may only reach what is below its own directory.</li>
     * </ol>
     */
    private boolean escapesApplication(URL source, URL resolved)
    {
        URL base = getBaseUrl();
        URL origin = source != null ? source : base;
        if (origin == null)
        {
            return false;
        }
        if (!getContainer(origin).equals(getContainer(resolved)))
        {
            return true;
        }
        if (base != null && isBelowRootOfSource(base, source, resolved))
        {
            return false;
        }
        URL realPathRoot = getRealPathRootUrl();
        if (realPathRoot != null && isBelowRootOfSource(realPathRoot, source, resolved))
        {
            return false;
        }
        if (source == null)
        {
            return true;
        }
        if (isWithinResourceRoot(source, resolved))
        {
            return false;
        }
        if (base != null)
        {
            return true;
        }
        // Without a base only a Facelet that is not in an archive is left unconfined: its directory is all there is
        return getContainer(source).isEmpty() && !isBelowDirectoryOf(source, resolved);
    }

    /** Returns true if the resolved URL is below the directory of the source: its path minus the last segment. */
    private static boolean isBelowDirectoryOf(URL source, URL resolved)
    {
        String sourcePath = getPathInContainer(source);
        String directory = sourcePath.substring(0, sourcePath.lastIndexOf('/') + 1);
        return getPathInContainer(resolved).startsWith(directory);
    }

    /**
     * Returns true if the Facelet is in the container of the root (no source: it is the root itself) and the
     * resolved URL is below the root.
     */
    private static boolean isBelowRootOfSource(URL root, URL source, URL resolved)
    {
        boolean sourceInRoot = source == null || getContainer(root).equals(getContainer(source));
        return sourceInRoot && isBelow(root, resolved);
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

    /**
     * Returns what holds the resource: the part of the URL path before the first archive delimiter "!/", or the
     * empty string for a URL that is not in an archive (file:, vfs:, jndi:, ...). No protocol names are involved,
     * and the protocol itself is not compared: a handler may spell the same archive "jar:" or "wsjar:", or hand
     * out a different scheme for a directory than for a file in it. Only "!/" counts, so a '!' inside a directory
     * name is part of that name.
     */
    private static String getContainer(URL url)
    {
        String path = url.getPath();
        int delimiter = path.indexOf("!/");
        return delimiter < 0 ? "" : path.substring(0, delimiter);
    }

    /** Returns the path inside the container: the part of the URL path from the archive delimiter on. */
    private static String getPathInContainer(URL url)
    {
        String path = url.getPath();
        int delimiter = path.indexOf("!/");
        return delimiter < 0 ? path : path.substring(delimiter + 1);
    }

    /** Verifies that the resolved URL is below the directory of the base. The caller compares the containers. */
    private static boolean isBelow(URL base, URL resolved)
    {
        String basePath = getPathInContainer(base);
        if (!basePath.endsWith("/"))
        {
            basePath = basePath + "/";
        }
        return getPathInContainer(resolved).startsWith(basePath);
    }
    
    /**
     * Verifies that the resolved URL stays within the resource root of the source URL, see
     * {@link #getResourceRoot(URL)}. Added under MYFACES-4780
     */
    private boolean isWithinResourceRoot(URL source, URL resolved)
    {
        String root = getResourceRoot(source);
        return root != null && resolved.toExternalForm().startsWith(root);
    }

    /**
     * Returns the resource root a library Facelet lives in, as a URL prefix ending in '/', or null if it lives in
     * none. The root depends on the URL of the Facelet alone: nothing that varies per request (locale, active
     * contracts) may decide how far a relative path can reach.
     * <ul>
     * <li>"META-INF/resources": the directory itself</li>
     * <li>"META-INF/contracts" and "META-INF/flows": the contract or flow subdirectory the Facelet is in</li>
     * </ul>
     * Where a URL holds more than one of these markers the last one decides, which is the narrowest root. The
     * three are the directories this implementation serves library Facelets from. A fourth has to be added here,
     * or a Facelet in it can only reach what the application base allows.
     */
    private static String getResourceRoot(URL source)
    {
        String url = source.toExternalForm();
        String root = null;
        int innermost = -1;

        for (String marker : new String[] {RESOURCES_DIR, CONTRACTS_DIR, FLOWS_DIR})
        {
            int start = url.lastIndexOf(marker);
            if (start <= innermost)
            {
                continue;
            }
            int end = start + marker.length();
            if (!RESOURCES_DIR.equals(marker))
            {
                // the root is the named subdirectory, so there must be a Facelet below it
                end = url.indexOf('/', end);
                if (end < 0)
                {
                    continue;
                }
                end++;
            }
            innermost = start;
            root = url.substring(0, end);
        }
        return root;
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
    protected String _removeFirst(String string, String toRemove)
    {
        // Literal first occurrence removal (same idea as Pattern.LITERAL + replaceFirst, without regex setup).
        if (toRemove == null || toRemove.isEmpty())
        {
            return string;
        }
        int idx = string.indexOf(toRemove);
        if (idx < 0)
        {
            return string;
        }
        return string.substring(0, idx) + string.substring(idx + toRemove.length());
    }

}
