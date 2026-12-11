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
import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import jakarta.faces.application.ProjectStage;
import jakarta.faces.application.ViewHandler;
import org.apache.myfaces.context.InvalidFileException;
import org.apache.myfaces.view.facelets.FaceletTestCase;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Table of include paths (the value of ui:include src) and whether
 * {@link DefaultFaceletFactory#resolveURL(jakarta.faces.context.FacesContext, URL, String)} accepts them.
 * <p>
 * Every row is a string and an expectation: {@code pass(path)} must resolve; every other row must be refused,
 * and its name says why: {@code scheme} (DISALLOWED_SCHEME), {@code traversal} (PATH_TRAVERSAL: ".." leaving the
 * application, or a character that is not allowed in a path), {@code extension} (INVALID_EXTENSION),
 * {@code protectedFile} (PROTECTED_RESOURCE: well-known configuration file names) and {@code notFound}
 * (FileNotFoundException: an absolute path that does not exist). A path refused for another reason than the one
 * listed is a mismatch, because a check that fires for the wrong reason can hide one that no longer fires. Any
 * other exception is a bug and is reported as such. All mismatches are collected and reported together.
 * <p>
 * Setup: {@code .xml}, {@code .yaml} and {@code .json} are registered as Facelet suffixes on purpose, so it is the
 * block list of well-known file names and not the suffix check that has to keep configuration files out.
 * "abc.txt", "*.jpg", "*.PNG", "app-config.xml", "jboss-web.xml", "allowed.svg" and "*.xml" are additional
 * allowed files; ".svg" is not a default suffix, so only "allowed.svg" can be included. The malformed entries
 * "sub/dir.txt", "*", "*.*" and "a*b.txt" must be ignored. "*.xml" must not lift the block of the
 * well-known names (web.xml stays refused), while the exact name "jboss-web.xml" must. Relative rows are resolved
 * from {@code <web root>/views/sub/page.xhtml}, so "../../" is the web root and "../../../" leaves it.
 */
public class DefaultFaceletFactoryPathTest extends FaceletTestCase
{
    private static final String PASS = "pass";
    private static final String NOT_FOUND = "notFound";

    private static final class Row
    {
        private final String path;
        private final String expected;

        private Row(String path, String expected)
        {
            this.path = path;
            this.expected = expected;
        }
    }

    /** The path must resolve. */
    private static Row pass(String path)
    {
        return new Row(path, PASS);
    }

    /** Refused with {@link InvalidFileException.Reason#DISALLOWED_SCHEME}: a scheme, drive or archive delimiter. */
    private static Row scheme(String path)
    {
        return new Row(path, InvalidFileException.Reason.DISALLOWED_SCHEME.name());
    }

    /** Refused with {@link InvalidFileException.Reason#PATH_TRAVERSAL}: leaves the application, not a plain path. */
    private static Row traversal(String path)
    {
        return new Row(path, InvalidFileException.Reason.PATH_TRAVERSAL.name());
    }

    /** Refused with {@link InvalidFileException.Reason#INVALID_EXTENSION}: not a Facelet suffix or additional file. */
    private static Row extension(String path)
    {
        return new Row(path, InvalidFileException.Reason.INVALID_EXTENSION.name());
    }

    /** Refused with {@link InvalidFileException.Reason#PROTECTED_RESOURCE}: a well-known configuration file name. */
    private static Row protectedFile(String path)
    {
        return new Row(path, InvalidFileException.Reason.PROTECTED_RESOURCE.name());
    }

    /** Refused with a FileNotFoundException: an absolute path that the ResourceHandler cannot find. */
    private static Row notFound(String path)
    {
        return new Row(path, NOT_FOUND);
    }

    /** Files that exist for the absolute ("/...") rows, which the ResourceHandler only resolves if they exist. */
    private static final String[] FILES = {
        "WEB-INF/web.xml", "WEB-INF/app-config.xml", "WEB-INF/application.yaml", "WEB-INF/layout.xhtml",
        "WEB-INF/templates/layout.xml", "WEB-INF/classes/application.yaml", "WEB-INF/classes/layout.xhtml",
        "WEB-INF/classes/log4j2.xml", "WEB-INF/jboss-web.xml",
        "WEB-INF/classes/META-INF/resources/comp/a.xml", "WEB-INF/lib/settings.json"
    };

    private static final List<Row> ROWS = Arrays.asList(

        // ---- legitimate includes
        pass("template.xhtml"), pass("./template.xhtml"), pass("../template.xhtml"), pass("../../template.xhtml"),
        pass("sub/template.xhtml"), pass("layout.html"), pass("my page.xhtml"),
        pass("caf\u00e9.xhtml"), pass("a[1].xhtml"), pass(""),
        // other WEB-INF subdirectories stay open, also when they are named like classes or lib
        pass("../../WEB-INF/layout.xhtml"), pass("../../WEB-INF/templates/layout.xml"),
        pass("../../WEB-INF/templates/classes/layout.xml"), pass("../../WEB-INF/classes-copy/layout.xml"),
        // default Facelet suffixes stay open everywhere, a library's public resource root too
        pass("../../WEB-INF/classes/layout.xhtml"), pass("../../WEB-INF/classes/META-INF/resources/comp/a.xml"),
        pass("../../WEB-INF/lib/lib.jar/META-INF/resources/comp/a.xml"),

        // ---- additional allowed files: exact names and extension patterns, case sensitive
        pass("abc.txt"), pass("deeper/abc.txt"), pass("photo.jpg"), pass("logo.PNG"),
        // ".svg" is not a default suffix: only the file listed by its name can be included
        pass("icons/allowed.svg"), extension("icons/logo.svg"), extension("icons/ALLOWED.svg"),
        pass("../../WEB-INF/app-config.xml"), pass("../../WEB-INF/classes/app-config.xml"),
        // a well-known name is lifted by its exact name only, "*.xml" does not lift it (web.xml is refused below)
        pass("../../WEB-INF/jboss-web.xml"), pass("sub/jboss-web.xml"), protectedFile("../../WEB-INF/Jboss-Web.xml"),
        pass("../../WEB-INF/photo.jpg"), pass("../../WEB-INF/classes/photo.jpg"),
        extension("../../WEB-INF/photo.JPG"),
        extension("xabc.txt"), extension("abc.txt.bak"), extension("photo.JPG"), extension("logo.png"),
        extension("dir.txt"), extension("anything.bin"), extension("a-b.txt"),
        // the override never lifts the path validation
        traversal("%2e%2e/abc.txt"), traversal("../../../../../../tmp/abc.txt"),

        // ---- not a Facelet suffix
        extension("foo.properties"), extension("template.properties"), extension("Foo.class"), extension("noextension"),
        extension("x.xhtml."), extension("../../WEB-INF/messages.properties"),
        extension("../../WEB-INF/classes/Foo.class"), extension("../../WEB-INF/WEB.XML"),
        extension("../../META-INF/services/javax.faces.FactoryFinder"),
        extension("../../WEB-INF/classes/application.properties"), extension("../../WEB-INF/lib/lib.jar"),
        extension("."), extension(".."),

        // ---- well-known configuration files in WEB-INF / META-INF
        protectedFile("../../WEB-INF/web.xml"), protectedFile("../../WEB-INF/faces-config.xml"),
        protectedFile("../../WEB-INF/beans.xml"), protectedFile("../../WEB-INF/weblogic.xml"),
        protectedFile("../../META-INF/faces-config.xml"),
        protectedFile("../../META-INF/context.xml"), protectedFile("../../META-INF/persistence.xml"),
        protectedFile("../../META-INF/beans.xml"), protectedFile("WEB-INF/web.xml"),
        protectedFile("META-INF/context.xml"),

        // ---- well-known configuration files below WEB-INF/classes and WEB-INF/lib
        protectedFile("../../WEB-INF/classes/log4j2.xml"), protectedFile("../../WEB-INF/classes/hibernate.cfg.xml"),
        protectedFile("../../WEB-INF/classes/META-INF/persistence.xml"),
        protectedFile("../../WEB-INF/lib/lib.jar/META-INF/persistence.xml"),
        protectedFile("WEB-INF/classes/log4j2.xml"),
        // the name is what counts, wherever the file is
        protectedFile("sub/web.xml"), protectedFile("../../WEB-INF/templates/web.xml"),
        protectedFile("../../WEB-INF/classes/org/acme/persistence.xml"),

        // ---- KNOWN LIMIT: a block list only knows the names on it. A file with another name passes when its suffix
        // is registered. ".yaml" and ".json" are no exposure, since the Facelets XML parser rejects them without
        // echoing the content; an XML file with an unlisted name (database.xml) is.
        pass("../../WEB-INF/application.yaml"), pass("../../WEB-INF/config.json"),
        pass("../../WEB-INF/classes/application.yaml"), pass("../../WEB-INF/lib/settings.json"),
        pass("../../WEB-INF/database.xml"), pass("../../WEB-INF/classes/org/acme/mapping.xml"),

        // ---- the same files spelled differently: case, dots, blanks, empty segments, "..", "."
        protectedFile("../../web-inf/web.xml"), protectedFile("../../Web-Inf/web.xml"),
        protectedFile("../../meta-inf/context.xml"), protectedFile("../../web-inf/CLASSES/log4j2.xml"),
        protectedFile("../../WEB-INF/./web.xml"), protectedFile("../../WEB-INF//web.xml"),
        protectedFile("../../././WEB-INF/web.xml"), protectedFile("sub/../../../WEB-INF/web.xml"),
        protectedFile("../../WEB-INF/sub/../web.xml"), protectedFile("../../WEB-INF/./classes/log4j2.xml"),
        protectedFile("../../WEB-INF./web.xml"), protectedFile("../../WEB-INF /web.xml"),
        protectedFile("../../WEB-INF/web.xml "), extension("../../WEB-INF/web.xml."),
        extension("../../WEB-INF/web.xml..."), extension("../../WEB-INF/web.xml/"),

        // ---- leaving the web application
        traversal("../../../escaped.xhtml"), traversal("../../../../escaped.xhtml"),
        traversal("../../../WEB-INF/web.xml"), traversal("../../../../../../../../tmp/x.xhtml"),
        traversal("../../../../META-INF/resources/escaped.xhtml"),

        // ---- backslashes, dot-only and blank-only segments, control characters
        traversal("..\\WEB-INF\\web.xml"), traversal("..\\..\\WEB-INF\\web.xml"), traversal("a\\b.xhtml"),
        traversal("\\\\attacker\\share\\x.xhtml"), traversal(".../x.xhtml"), traversal(".. /x.xhtml"),
        traversal(" /x.xhtml"), traversal("a/.../x.xhtml"), traversal("WEB-INF/web.xml\0.xhtml"),
        traversal("a\nb.xhtml"), traversal("a\tb.xhtml"), traversal("a\u007fb.xhtml"),

        // ---- percent encodings, single and double
        traversal("%2e%2e/web.xml"), traversal("%2e%2e/%2e%2e/web.xml"), traversal("..%2fWEB-INF/web.xml"),
        traversal("..%5cWEB-INF%5cweb.xml"), traversal("%2e%2e%2fWEB-INF/web.xml"), traversal("%252e%252e/web.xml"),
        traversal("%252e%252e/%252e%252e/WEB-INF/web.xml"), traversal(".%2e/WEB-INF/web.xml"),
        traversal("%2e./WEB-INF/web.xml"), traversal("..%252fWEB-INF/web.xml"), traversal("..%2F..%2Fescaped.xhtml"),
        traversal("WEB-INF/%77eb.xml"), traversal("WEB-INF/%57EB.XML"), traversal("%2557EB-INF/web.xml"),
        traversal("WEB-INF/web.xml%00.xhtml"), traversal("WEB-INF/web.xml%00"), traversal("WEB-INF/web.xml%2500.xhtml"),
        traversal("a%00.xhtml"),

        // ---- schemes, drives, archive delimiters
        scheme("file:/etc/passwd"), scheme("FILE:/etc/passwd"), scheme("http://attacker/a.xhtml"),
        scheme("https://attacker/a.xhtml"), scheme("ftp://attacker/a.xhtml"), scheme("vfs:/content/other.war/x.xhtml"),
        scheme("jndi:/localhost/other/x.xhtml"), scheme("jar:http://attacker/app.jar!/x.xhtml"),
        scheme("jar:https://attacker/app.jar!/x.xhtml"), scheme("jar:file:/tmp/e.jar!/e.xhtml"), scheme("C:\\x.xhtml"),
        scheme("C:/x.xhtml"), scheme("WEB-INF/web.xml::$DATA"), scheme("foo!/bar.xhtml"),
        scheme("a.jar!/views/test.xhtml"), scheme("x.jar!/META-INF/resources/a.xhtml"),
        // characters are checked before segments: a scheme is reported as a scheme, not as a dots-only segment
        scheme(".../a:b.xhtml"), scheme(" /a:b.xhtml"),

        // ---- query, fragment and path parameter: the checked text must be the opened file
        traversal("WEB-INF/web.xml?.xhtml"), traversal("WEB-INF/web.xml?x=1"), traversal("WEB-INF/web.xml#foo"),
        traversal("WEB-INF/web.xml#.xhtml"), traversal("WEB-INF/web.xml?x=.xhtml"), traversal("WEB-INF/web.xml;x"),
        traversal("WEB-INF/web.xml;.xhtml"), traversal("WEB-INF/web.xml;jsessionid=123"),
        traversal("WEB-INF/web.xml;x/y"), traversal("foo.properties?.xhtml"), traversal("foo.properties#.xhtml"),
        traversal("foo.xhtml?x=.xml"), traversal("foo.xhtml;jsessionid=1"), traversal("?.xhtml"), traversal("#.xhtml"),
        traversal(";.xhtml"), traversal("WEB-INF;x/web.xml"), traversal("a;b/c.xhtml"), traversal("..;/x.xhtml"),
        traversal("sub/..;/x.xhtml"),

        // ---- absolute paths ("/...") are looked up by the ResourceHandler, so these files really exist
        pass("/WEB-INF/layout.xhtml"), pass("/WEB-INF/templates/layout.xml"), pass("/WEB-INF/app-config.xml"),
        pass("/WEB-INF/jboss-web.xml"),
        pass("/WEB-INF/classes/layout.xhtml"), pass("/WEB-INF/classes/META-INF/resources/comp/a.xml"),
        protectedFile("/WEB-INF/web.xml"), protectedFile("/WEB-INF/classes/log4j2.xml"),
        protectedFile("/WEB-INF/./web.xml"), protectedFile("/WEB-INF//web.xml"),
        protectedFile("/WEB-INF/./classes/log4j2.xml"), notFound("/WEB-INF/foo/../web.xml"),
        pass("/WEB-INF/application.yaml"), pass("/WEB-INF/classes/application.yaml"),
        protectedFile("////WEB-INF/web.xml"), traversal("/WEB-INF/web.xml?x=1"), traversal("/WEB-INF/web.xml#fragment"),
        traversal("/WEB-INF/web.xml;.xhtml"),
        // a network-path reference is an absolute path inside the web application, never a host
        notFound("//attacker/x.xhtml"), notFound("//attacker/share/x.xhtml"));

    private static final class NoConnectionHandler extends URLStreamHandler
    {
        @Override
        protected URLConnection openConnection(URL u)
        {
            throw new UnsupportedOperationException(u.toString());
        }
    }

    private static final URLStreamHandler HANDLER = new NoConnectionHandler();

    @Override
    protected void setUpServletObjects() throws Exception
    {
        super.setUpServletObjects();
        servletContext.addInitParameter(ViewHandler.FACELETS_SUFFIX_PARAM_NAME, ".xhtml .xml .yaml .json");
        servletContext.addInitParameter("org.apache.myfaces.FACELETS_ADDITIONAL_ALLOWED_FILES",
                " abc.txt , *.jpg, *.PNG, app-config.xml, jboss-web.xml, allowed.svg, *.xml,"
                + " sub/dir.txt, *, *.*, a*b.txt, ,*.");
    }

    private DefaultFaceletFactory factory()
    {
        return (DefaultFaceletFactory) vdl.getFaceletFactory();
    }

    private static URL url(String spec) throws Exception
    {
        return new URL(null, spec, HANDLER);
    }

    /** Resolves every row from the source and records each row whose outcome is not the expected one. */
    private void check(List<String> mismatches, String group, URL source, List<Row> rows)
    {
        for (Row row : rows)
        {
            String outcome;
            try
            {
                factory().resolveURL(facesContext, source, row.path);
                outcome = PASS;
            }
            catch (InvalidFileException e)
            {
                outcome = e.getReason().name();
            }
            catch (FileNotFoundException e)
            {
                outcome = NOT_FOUND;
            }
            catch (IOException e)
            {
                outcome = e.getClass().getSimpleName();
            }
            catch (RuntimeException e)
            {
                mismatches.add(group + " | " + show(row.path) + " | unexpected " + e);
                continue;
            }
            if (!outcome.equals(row.expected))
            {
                mismatches.add(group + " | " + show(row.path) + " | expected " + row.expected + " but got "
                        + outcome);
            }
        }
    }

    @Test
    public void testIncludePaths() throws Exception
    {
        setProjectStage(ProjectStage.Development);
        List<String> mismatches = new ArrayList<>();

        Path webRoot = Paths.get(getContext());
        List<Path> created = new ArrayList<>();
        try
        {
            for (String file : FILES)
            {
                Path p = webRoot.resolve(file);
                Files.createDirectories(p.getParent());
                if (!Files.exists(p))
                {
                    Files.write(p, "<ui:composition xmlns:ui=\"jakarta.faces.facelets\"/>"
                            .getBytes(StandardCharsets.UTF_8));
                    created.add(p);
                }
            }
            check(mismatches, "web root", new URL(getContext().toURL(), "views/sub/page.xhtml"), ROWS);
            // Without a source Facelet the ResourceHandler resolves relative paths too, so these files must exist.
            check(mismatches, "no source", null, Arrays.asList(
                    pass("WEB-INF/layout.xhtml"), pass("WEB-INF/templates/layout.xml"),
                    protectedFile("WEB-INF/web.xml"), protectedFile("WEB-INF/classes/log4j2.xml"),
                    traversal("WEB-INF/web.xml?x=1"), traversal("foo.xhtml;x=1"), traversal("%2e%2e/web.xml"),
                    notFound("../../etc/passwd.xhtml")));
        }
        finally
        {
            for (Path p : created)
            {
                Files.deleteIfExists(p);
                for (Path dir = p.getParent(); dir != null && !dir.equals(webRoot); dir = dir.getParent())
                {
                    try
                    {
                        Files.deleteIfExists(dir);
                    }
                    catch (IOException e)
                    {
                        break; // not empty, other files of this test are still there
                    }
                }
            }
        }

        // The same rules on other URL schemes that a root and its Facelets can have (vfs:, jndi:).
        for (String base : new String[] {"vfs:/content/app.war/", "jndi:/localhost/app/"})
        {
            useBase(base);
            check(mismatches, base, url(base + "views/sub/page.xhtml"), Arrays.asList(
                    pass("b.xhtml"), pass("./b.xhtml"), pass("../template.xhtml"),
                    pass("../../WEB-INF/templates/t.xhtml"), extension("icons/logo.svg"),
                    traversal("../../../outside.xhtml"), extension("b.properties"),
                    protectedFile("../../WEB-INF/web.xml"), protectedFile("../../WEB-INF/classes/log4j2.xml"),
                    traversal("%2e%2e/%2e%2e/outside.xhtml"), scheme("vfs:/content/other.war/x.xhtml")));
        }

        // A library jar inside the application: siblings are fine, the 7th "../" leaves the application.
        useBase("vfs:/content/app.war/");
        check(mismatches, "library jar in the WAR",
                url("vfs:/content/app.war/WEB-INF/lib/lib.jar/META-INF/resources/comp/a.xhtml"), Arrays.asList(
                pass("b.xhtml"), pass("../shared.xhtml"), traversal("../../../../../../../escape.xhtml")));

        // Spring Boot WAR: the views live in WEB-INF/classes/META-INF/resources, next to the configuration.
        check(mismatches, "Spring Boot WAR",
                url("vfs:/content/app.war/WEB-INF/classes/META-INF/resources/views/page.xhtml"), Arrays.asList(
                pass("layout.xml"), pass("../shared/layout.xml"), protectedFile("../../../log4j2.xml"),
                protectedFile("../../application.xml"), protectedFile("../../../../web.xml")));

        // EAR: a shared library is outside the WAR, so it is only reachable through its own resource root.
        useBase("vfs:/content/app.ear/app.war/");
        check(mismatches, "EAR shared library",
                url("vfs:/content/app.ear/lib/shared.jar/META-INF/resources/comp/a.xhtml"), Arrays.asList(
                pass("b.xhtml"), pass("../shared.xhtml"), traversal("../../x.xhtml"), traversal("../../../x.xhtml"),
                traversal("../../../../app.war/x.xhtml")));

        // A packed WAR: the base is the whole archive, so every path inside it is the application's. A path that
        // climbs past "!/" leaves the archive (a handler that resolves "../" as text does not stop there), and
        // that changes the container, which is refused.
        useBase("jar:file:/srv/app.war!/");
        check(mismatches, "packed WAR", url("jar:file:/srv/app.war!/views/sub/page.xhtml"), Arrays.asList(
                pass("b.xhtml"), pass("../template.xhtml"), pass("../../WEB-INF/templates/t.xhtml"),
                protectedFile("../../WEB-INF/web.xml"),
                traversal("../../../x.xhtml"), traversal("../../../../x.xhtml")));

        // A library jar next to the packed WAR: the base covers the WAR archive only, and a path in another archive
        // is not the application's just because its text below "!/" looks like one. Only the jar's own
        // "META-INF/resources" root is open to it.
        check(mismatches, "library jar next to a packed WAR",
                url("jar:file:/srv/lib.jar!/META-INF/resources/comp/a.xhtml"), Arrays.asList(
                pass("b.xhtml"), pass("../shared.xhtml"),
                traversal("../../WEB-INF/private/x.xhtml"), traversal("../../../x.xhtml"),
                traversal("../../../../x.xhtml")));

        // A library jar serves Facelets from META-INF/resources, and from one directory per flow or contract. The
        // flow or contract is the root: a sibling is fine, another flow or contract or the resources are not.
        check(mismatches, "flow in a library jar",
                url("jar:file:/srv/lib.jar!/META-INF/flows/libflow/libflow.xhtml"), Arrays.asList(
                pass("b.xhtml"), pass("./sibling.xhtml"), pass("sub/c.xhtml"), pass("../libflow/b.xhtml"),
                traversal("../otherflow/b.xhtml"), traversal("../../resources/shared.xhtml"),
                traversal("../../../x.xhtml"), traversal("../../../../x.xhtml")));
        check(mismatches, "contract in a library jar",
                url("jar:file:/srv/lib.jar!/META-INF/contracts/libcontract/template.xhtml"), Arrays.asList(
                pass("inner.xhtml"), pass("b.xhtml"), pass("../libcontract/inner.xhtml"),
                traversal("../othercontract/inner.xhtml"), traversal("../../resources/shared.xhtml"),
                traversal("../../WEB-INF/private/x.xhtml"), traversal("../../../x.xhtml")));
        // A flow Facelet without a subdirectory is in no root: it is not a place a library serves Facelets from.
        check(mismatches, "no flow directory", url("jar:file:/srv/lib.jar!/META-INF/flows/libflow.xhtml"),
                Arrays.asList(traversal("b.xhtml")));
        // The last marker decides, so a marker in the name of the jar's directory cannot widen the root.
        check(mismatches, "marker in the jar's directory",
                url("jar:file:/srv/META-INF/resources/lib.jar!/META-INF/flows/f1/p.xhtml"), Arrays.asList(
                pass("b.xhtml"), traversal("../../x.xhtml"), traversal("../f2/b.xhtml")));
        // Contracts and flows of an exploded application are below its base: the base already allows them.
        useBase("file:/opt/app/");
        check(mismatches, "flow of an exploded application",
                url("file:/opt/app/WEB-INF/classes/META-INF/flows/f1/p.xhtml"), Arrays.asList(
                pass("b.xhtml"), pass("../f2/b.xhtml"), pass("../../../../layout.xhtml"),
                pass("../../../../../x.xhtml"), traversal("../../../../../../x.xhtml")));

        // Only "!/" delimits an archive: a '!' inside a directory name is part of the name, and what lies before it
        // still belongs to the container.
        useBase("file:/opt/my!app/x/");
        check(mismatches, "'!' in a directory name", url("file:/opt/my!app/x/views/page.xhtml"), Arrays.asList(
                pass("b.xhtml"), pass("../a.xhtml"), traversal("../../../other!app/x/a.xhtml")));

        // Without a known application base the application cannot be narrowed down, but the resolved path must
        // still be in the container of the Facelet that declared it.
        useNoBase();
        check(mismatches, "unknown base", url("jar:file:/srv/app.war!/views/page.xhtml"), Arrays.asList(
                pass("b.xhtml"), pass("../a.xhtml"), traversal("../../a.xhtml"), traversal("../../../a.xhtml")));

        // A source that is not in an archive has no container to confine it, so without a base only the directory of
        // the Facelet is known: siblings are fine, and so is anything below that directory, but nothing above it.
        check(mismatches, "unknown base, file: source", url("file:/srv/app/views/sub/page.xhtml"), Arrays.asList(
                pass("b.xhtml"), pass("./b.xhtml"), pass("deeper/b.xhtml"),
                traversal("../a.xhtml"), traversal("../../a.xhtml"), traversal("../../../outside.xhtml"),
                traversal("../../../../outside.xhtml"), traversal("../../../../../../../../outside.xhtml")));

        Assertions.assertTrue(mismatches.isEmpty(), mismatches.size() + " of the rows are not handled as expected:\n"
                + String.join("\n", mismatches));
    }

    /** Makes the factory believe the web application is served from the given base URL. */
    private void useBase(String base) throws Exception
    {
        setBase(Optional.of(url(base)));
    }

    /** Makes the factory believe the ResourceHandler has no root for the web application. */
    private void useNoBase() throws Exception
    {
        setBase(Optional.empty());
    }

    private void setBase(Optional<URL> base) throws Exception
    {
        Field field = DefaultFaceletFactory.class.getDeclaredField("_baseUrl");
        field.setAccessible(true);
        field.set(factory(), base);
    }

    /** Makes control characters visible in the report. */
    private static String show(String s)
    {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++)
        {
            char c = s.charAt(i);
            sb.append(c < 0x20 || c == 0x7F || c > 0x7E ? String.format("\\u%04X", (int) c) : String.valueOf(c));
        }
        return sb.toString();
    }
}
