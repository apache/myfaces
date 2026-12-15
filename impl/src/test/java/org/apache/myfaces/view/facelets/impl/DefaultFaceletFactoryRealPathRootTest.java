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
import java.io.IOException;
import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.util.Optional;

import javax.faces.application.ProjectStage;
import org.apache.myfaces.context.InvalidFileException;
import org.apache.myfaces.view.facelets.FaceletTestCase;
import org.junit.Assert;
import org.junit.Assume;
import org.junit.Test;

/**
 * The URL of the root of the web application and the URLs of the Facelets in it can have different schemes, for
 * example a root that is not a "file:" URL (such as "jndi:", "vfs:" or "wsjar:") while the Facelets are "file:" URLs.
 * The path of the root is then never a prefix of the path of a Facelet. The real path of the root,
 * {@code ExternalContext#getRealPath("/")}, is a second root for the relative paths of the Facelets of the
 * application. It only looks at the URL of the Facelet, never at the scheme of the root. Without a real path the root
 * URL alone decides, as before.
 * <p>
 * The tests use a "jndi:" root as one example of a root with another scheme than the Facelets. They run on mock
 * objects, not on a container.
 * <p>
 * The mock servlet context answers {@code getRealPath} from its document root, which is how the tests switch the
 * real path on and off.
 */
public class DefaultFaceletFactoryRealPathRootTest extends FaceletTestCase
{
    private static final URLStreamHandler HANDLER = new URLStreamHandler()
    {
        @Override
        protected URLConnection openConnection(URL u)
        {
            throw new UnsupportedOperationException(u.toString());
        }
    };

    private DefaultFaceletFactory factory()
    {
        return (DefaultFaceletFactory) vdl.getFaceletFactory();
    }

    /** A root URL with another scheme than the Facelets of the application: a jndi: URL, whatever the files are. */
    private void useNonFileBase() throws Exception
    {
        Field field = DefaultFaceletFactory.class.getDeclaredField("_baseUrl");
        field.setAccessible(true);
        field.set(factory(), Optional.of(new URL(null, "jndi:/server/app/", HANDLER)));
    }

    /** A Facelet of the application as a file: URL below the real path of the root. */
    private URL facelet(String realRoot, String pathInApp) throws Exception
    {
        return new File(realRoot, pathInApp).toURI().toURL();
    }

    private void assertAllowed(URL source, String path) throws Exception
    {
        Assert.assertNotNull(path, factory().resolveURL(facesContext, source, path));
    }

    /**
     * The containment check has to be what refuses the path. The check of the authored path runs first and has the
     * same reason for some characters, so the reason alone could not tell the two apart.
     */
    private void assertRefused(URL source, String path)
    {
        try
        {
            factory().resolveURL(facesContext, source, path);
            Assert.fail("expected the path to be refused: " + path);
        }
        catch (InvalidFileException e)
        {
            Assert.assertEquals(path, InvalidFileException.Reason.PATH_TRAVERSAL, e.getReason());
            Assert.assertTrue("refused by another check than the containment: " + e.getMessage(),
                    e.getMessage().startsWith("Path escapes application base"));
        }
        catch (IOException e)
        {
            Assert.fail("unexpected " + e + " for " + path);
        }
    }

    /** Whether the path passes the check of the authored path: no ':', '%', '?', '#', ';', '\', control or "!/". */
    private static boolean canBeAuthored(String path)
    {
        for (int i = 0; i < path.length(); i++)
        {
            char c = path.charAt(i);
            if (c == ':' || c == '%' || c == '?' || c == '#' || c == ';' || c == '\\' || c < 0x20 || c == 0x7F)
            {
                return false;
            }
        }
        return !path.contains("!/");
    }

    @Test
    public void testRelativePathsBelowTheRealPathRootAreAllowedWithANonFileBase() throws Exception
    {
        setProjectStage(ProjectStage.Development);
        useNonFileBase();
        String realRoot = facesContext.getExternalContext().getRealPath("/");
        Assert.assertNotNull("the mock must report a real path for this test", realRoot);
        URL source = facelet(realRoot, "views/sub/a.xhtml");

        assertAllowed(source, "b.xhtml");
        assertAllowed(source, "../shared.xhtml");
        assertAllowed(source, "../../x.xhtml");
        assertAllowed(source, "../../WEB-INF/templates/t.xhtml");
    }

    @Test
    public void testTheRealPathRootStaysTheLimit() throws Exception
    {
        setProjectStage(ProjectStage.Development);
        useNonFileBase();
        String realRoot = facesContext.getExternalContext().getRealPath("/");
        Assert.assertNotNull(realRoot);
        URL source = facelet(realRoot, "views/sub/a.xhtml");
        String rootName = new File(realRoot).getName();

        // one level above the root, and a sibling directory whose name only starts like the root
        assertRefused(source, "../../../x.xhtml");
        assertRefused(source, "../../../" + rootName + "-other/x.xhtml");
        assertRefused(source, "../../../../../../../../../../../../../../../../outside.xhtml");
    }

    /**
     * Containers build the URLs of the Facelets with File.toURI(), which keeps non-ASCII characters as they are,
     * where Path.toUri() percent-encodes them. The root must be spelled like the Facelets.
     */
    @Test
    public void testTheRealPathRootWithNonAsciiCharactersMatchesTheFaceletUrls() throws Exception
    {
        setProjectStage(ProjectStage.Development);
        useNonFileBase();
        File root;
        try
        {
            root = Files.createTempDirectory("\u00e4pp").toFile();
        }
        catch (InvalidPathException | IOException e)
        {
            Assume.assumeTrue("the file system cannot hold a non-ASCII directory name: " + e, false);
            return;
        }
        root.deleteOnExit();
        servletContext.setDocumentRoot(root);
        String realRoot = facesContext.getExternalContext().getRealPath("/");
        Assert.assertNotNull(realRoot);
        URL source = facelet(realRoot, "views/sub/a.xhtml");

        assertAllowed(source, "b.xhtml");
        assertAllowed(source, "../../x.xhtml");
        assertRefused(source, "../../../x.xhtml");
    }

    @Test
    public void testWithoutARealPathTheRootUrlAloneDecides() throws Exception
    {
        setProjectStage(ProjectStage.Development);
        useNonFileBase();
        servletContext.setDocumentRoot((File) null);
        Assert.assertNull("the mock must not report a real path for this test",
                facesContext.getExternalContext().getRealPath("/"));
        URL source = new URL("file:/srv/app/views/a.xhtml");

        // without a real path the root decides: it is no prefix of a file: URL, so even a sibling is refused
        assertRefused(source, "b.xhtml");
        assertRefused(source, "../shared.xhtml");
    }

    @Test
    public void testTheRealPathRootIsNotARootOfALibraryJar() throws Exception
    {
        setProjectStage(ProjectStage.Development);
        useNonFileBase();
        String realRoot = facesContext.getExternalContext().getRealPath("/");
        Assert.assertNotNull(realRoot);
        URL source = new URL(null, "jar:file:/srv/lib.jar!/META-INF/resources/comp/a.xhtml", HANDLER);

        // inside the jar the path of this entry is the real path of the root, but it is another container.
        // The path of the canonical root as a URL path: /opt/app/ or /C:/dev/app/ (the factory compares this one)
        String rootPath = new File(realRoot).getCanonicalFile().toURI().getPath();
        if (!rootPath.endsWith("/"))
        {
            rootPath += "/";
        }
        Assume.assumeTrue("the real path cannot be written as an include path (a drive letter, for example): " + rootPath, canBeAuthored(rootPath));
        String lookalike = "../../.." + rootPath + "evil.xhtml";
        assertRefused(source, lookalike);
        assertAllowed(source, "b.xhtml");
        assertAllowed(source, "../shared.xhtml");
    }
}
