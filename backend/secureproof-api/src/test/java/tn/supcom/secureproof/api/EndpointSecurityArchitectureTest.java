package tn.supcom.secureproof.api;

import jakarta.annotation.security.DenyAll;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.*;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.net.URL;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SEC-AUTHZ-01: every JAX-RS endpoint across all modules deployed in this WAR
 * must carry an explicit security annotation (@RolesAllowed, @DenyAll, or @PermitAll)
 * at either class or method level. This prevents accidentally-open endpoints.
 */
class EndpointSecurityArchitectureTest {

    private static final List<Class<? extends Annotation>> HTTP_ANNOTATIONS = List.of(
            GET.class, POST.class, PUT.class, DELETE.class, PATCH.class
    );

    @Test
    void allJaxRsEndpointsMustDeclareExplicitSecurityAnnotations() throws Exception {
        List<Class<?>> classes = new ArrayList<>();
        classes.addAll(findClassesInPackage("tn.supcom.secureproof.api"));
        classes.addAll(findClassesInPackage("tn.supcom.secureproof.iam.resource"));

        List<String> violations = new ArrayList<>();
        for (Class<?> clazz : classes) {
            if (!clazz.isAnnotationPresent(Path.class)) continue;
            boolean classHasSecurity = hasSecurityAnnotation(clazz.getAnnotations());
            for (Method method : clazz.getDeclaredMethods()) {
                boolean isHttpEndpoint = HTTP_ANNOTATIONS.stream().anyMatch(method::isAnnotationPresent);
                if (isHttpEndpoint && !classHasSecurity && !hasSecurityAnnotation(method.getAnnotations())) {
                    violations.add(clazz.getName() + "#" + method.getName()
                            + " — missing @RolesAllowed, @DenyAll, or @PermitAll (SEC-AUTHZ-01)");
                }
            }
        }

        assertTrue(violations.isEmpty(),
                "Security annotation violations detected:\n - " + String.join("\n - ", violations));
    }

    private boolean hasSecurityAnnotation(Annotation[] annotations) {
        for (Annotation ann : annotations) {
            Class<? extends Annotation> t = ann.annotationType();
            if (t == RolesAllowed.class || t == DenyAll.class || t == PermitAll.class) return true;
        }
        return false;
    }

    private List<Class<?>> findClassesInPackage(String packageName) throws Exception {
        ClassLoader cl = Thread.currentThread().getContextClassLoader();
        String path = packageName.replace('.', '/');
        Enumeration<URL> resources = cl.getResources(path);
        List<Class<?>> classes = new ArrayList<>();
        while (resources.hasMoreElements()) {
            URL url = resources.nextElement();
            if ("file".equals(url.getProtocol())) {
                File dir = new File(url.toURI());
                if (dir.exists()) scanDirectory(dir, packageName, classes);
            } else if ("jar".equals(url.getProtocol())) {
                // path inside jar: file:/path/to/artifact.jar!/tn/supcom/...
                String spec = url.getFile();
                String jarPath = spec.substring(5, spec.indexOf('!'));
                try (JarFile jar = new JarFile(jarPath)) {
                    Enumeration<JarEntry> entries = jar.entries();
                    while (entries.hasMoreElements()) {
                        String name = entries.nextElement().getName();
                        if (name.startsWith(path + "/") && name.endsWith(".class")
                                && !name.endsWith("Test.class") && !name.contains("$")) {
                            String className = name.replace('/', '.').substring(0, name.length() - 6);
                            try {
                                classes.add(Class.forName(className, false, cl));
                            } catch (ClassNotFoundException ignored) {}
                        }
                    }
                }
            }
        }
        return classes;
    }

    private void scanDirectory(File dir, String packageName, List<Class<?>> classes) throws ClassNotFoundException {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File file : files) {
            if (file.isDirectory()) {
                scanDirectory(file, packageName + "." + file.getName(), classes);
            } else if (file.getName().endsWith(".class") && !file.getName().endsWith("Test.class")) {
                String className = packageName + '.' + file.getName().substring(0, file.getName().length() - 6);
                classes.add(Class.forName(className));
            }
        }
    }
}
