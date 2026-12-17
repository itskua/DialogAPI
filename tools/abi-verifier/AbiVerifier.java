package dev.kowa.buildtools;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.DynamicConstantPoolEntry;
import java.lang.classfile.constantpool.FieldRefEntry;
import java.lang.classfile.constantpool.InterfaceMethodRefEntry;
import java.lang.classfile.constantpool.MemberRefEntry;
import java.lang.classfile.constantpool.MethodHandleEntry;
import java.lang.classfile.constantpool.MethodRefEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Verifies that universal Java 21 plugin JARs contain only class file major version 65 and that every
 * external class, field, and method reference resolves against a Paper 26.3 / JDK 25 target runtime.
 */
public final class AbiVerifier {

    private static final int ACC_INTERFACE = 0x0200;
    private static final int ACC_NATIVE = 0x0100;
    private static final int ACC_VARARGS = 0x0080;
    private static final int MAX_MAJOR_VERSION = 65;
    private static final String OBJECT = "java/lang/Object";

    public static void main(String[] args) throws Exception {
        List<Target> targets = parseArgs(args);
        if (targets.isEmpty()) {
            System.err.println("Usage: AbiVerifier --jar <jar> --classpath <path> [...]");
            System.exit(2);
        }
        boolean failed = false;
        for (Target target : targets) {
            Verifier verifier = new Verifier(target.jar(), target.classpath());
            List<String> errors = verifier.verify();
            if (errors.isEmpty()) {
                System.out.println("ABI OK: " + target.jar()
                    + " (" + verifier.classCount() + " classes, major versions " + verifier.majorVersions() + ")");
            } else {
                failed = true;
                System.err.println("ABI FAIL: " + target.jar() + " (" + errors.size() + " errors)");
                for (String error : errors) {
                    System.err.println("  - " + error);
                }
            }
        }
        if (failed) {
            System.exit(1);
        }
    }

    private static List<Target> parseArgs(String[] args) {
        List<Target> targets = new ArrayList<>();
        String jar = null;
        String classpath = null;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--jar" -> {
                    if (jar != null) {
                        targets.add(new Target(jar, classpath));
                    }
                    jar = requireArg(args, ++i, "--jar");
                    classpath = null;
                }
                case "--classpath" -> classpath = requireArg(args, ++i, "--classpath");
                default -> throw new IllegalArgumentException("Unknown argument: " + args[i]);
            }
        }
        if (jar != null) {
            targets.add(new Target(jar, classpath));
        }
        return targets;
    }

    private static String requireArg(String[] args, int index, String option) {
        if (index >= args.length) {
            throw new IllegalArgumentException("Missing value for " + option);
        }
        return args[index];
    }

    private record Target(String jar, String classpath) {}

    private record FieldKey(String name, String descriptor) {}

    private record MethodKey(String name, String descriptor) {}

    private record ClassInfo(
        String name,
        String superName,
        List<String> interfaces,
        boolean isInterface,
        Map<FieldKey, Integer> fields,
        Map<MethodKey, Integer> methods
    ) {}

    private record ParsedClass(String entryName, ClassModel model, ClassInfo info) {}

    private static final class Verifier {
        private final String jarPath;
        private final String classpath;
        private final ClassFile classFile = ClassFile.of();
        private final Map<String, ClassInfo> ownClasses = new LinkedHashMap<>();
        private final Map<String, ClassInfo> externalClasses = new HashMap<>();
        private final Set<String> missingExternalClasses = new HashSet<>();
        private final Map<String, String> missingRefs = new LinkedHashMap<>();
        private final Set<String> majorVersionErrors = new LinkedHashSet<>();
        private final Set<String> classMajorVersions = new LinkedHashSet<>();
        private URLClassLoader loader;
        private int classCount;

        Verifier(String jarPath, String classpath) {
            this.jarPath = jarPath;
            this.classpath = classpath;
        }

        int classCount() {
            return classCount;
        }

        Set<String> majorVersions() {
            return classMajorVersions;
        }

        List<String> verify() throws IOException {
            List<ParsedClass> parsed = readJar();
            try {
                loader = createClassLoader(classpath);
                for (ParsedClass parsedClass : parsed) {
                    verifyClass(parsedClass);
                }
            } finally {
                if (loader != null) {
                    loader.close();
                }
            }
            List<String> errors = new ArrayList<>();
            errors.addAll(majorVersionErrors);
            for (Map.Entry<String, String> entry : missingRefs.entrySet()) {
                errors.add(entry.getKey() + " referenced from " + entry.getValue());
            }
            return errors;
        }

        private List<ParsedClass> readJar() throws IOException {
            List<ParsedClass> parsed = new ArrayList<>();
            try (JarFile jarFile = new JarFile(jarPath)) {
                var entries = jarFile.entries();
                while (entries.hasMoreElements()) {
                    JarEntry entry = entries.nextElement();
                    if (entry.isDirectory() || !entry.getName().endsWith(".class")) {
                        continue;
                    }
                    byte[] bytes;
                    try (InputStream in = jarFile.getInputStream(entry)) {
                        bytes = in.readAllBytes();
                    }
                    ClassModel model;
                    try {
                        model = classFile.parse(bytes);
                    } catch (RuntimeException ex) {
                        majorVersionErrors.add("Invalid class file " + entry.getName() + ": " + ex.getMessage());
                        continue;
                    }
                    classCount++;
                    int major = model.majorVersion();
                    classMajorVersions.add(String.valueOf(major));
                    if (major > MAX_MAJOR_VERSION) {
                        majorVersionErrors.add(
                            "Class file " + entry.getName() + " has major version " + major
                                + " (must be <= " + MAX_MAJOR_VERSION + ")"
                        );
                    }
                    ClassInfo info = toClassInfo(model);
                    ownClasses.put(info.name(), info);
                    parsed.add(new ParsedClass(entry.getName(), model, info));
                }
            }
            if (parsed.isEmpty()) {
                majorVersionErrors.add("JAR contains no class files: " + jarPath);
            }
            return parsed;
        }

        private URLClassLoader createClassLoader(String classpath) throws IOException {
            List<URL> urls = new ArrayList<>();
            if (classpath != null && !classpath.isBlank()) {
                for (String entry : classpath.split(java.util.regex.Pattern.quote(File.pathSeparator))) {
                    if (!entry.isBlank()) {
                        urls.add(Path.of(entry).toUri().toURL());
                    }
                }
            }
            return new URLClassLoader(urls.toArray(URL[]::new), ClassLoader.getPlatformClassLoader());
        }

        private ClassInfo toClassInfo(ClassModel model) {
            int access = model.flags().flagsMask();
            Map<FieldKey, Integer> fields = new HashMap<>();
            for (FieldModel field : model.fields()) {
                fields.put(
                    new FieldKey(field.fieldName().stringValue(), field.fieldType().stringValue()),
                    field.flags().flagsMask()
                );
            }
            Map<MethodKey, Integer> methods = new HashMap<>();
            for (MethodModel method : model.methods()) {
                methods.put(
                    new MethodKey(method.methodName().stringValue(), method.methodType().stringValue()),
                    method.flags().flagsMask()
                );
            }
            return new ClassInfo(
                model.thisClass().asInternalName(),
                model.superclass().map(ClassEntry::asInternalName).orElse(null),
                model.interfaces().stream().map(ClassEntry::asInternalName).toList(),
                (access & ACC_INTERFACE) != 0,
                fields,
                methods
            );
        }

        private void verifyClass(ParsedClass parsedClass) {
            String context = parsedClass.entryName();
            ClassModel model = parsedClass.model();
            for (FieldModel field : model.fields()) {
                validateDescriptor(field.fieldType().stringValue(), context);
            }
            for (MethodModel method : model.methods()) {
                validateDescriptor(method.methodType().stringValue(), context);
            }
            for (PoolEntry entry : model.constantPool()) {
                if (entry instanceof ClassEntry classEntry) {
                    validateClassEntry(classEntry.asInternalName(), context);
                } else if (entry instanceof FieldRefEntry fieldRef) {
                    validateFieldRef(fieldRef, context);
                } else if (entry instanceof MethodRefEntry || entry instanceof InterfaceMethodRefEntry) {
                    validateMethodRef((MemberRefEntry) entry, context);
                } else if (entry instanceof MethodHandleEntry methodHandle) {
                    MemberRefEntry reference = methodHandle.reference();
                    if (reference instanceof FieldRefEntry fieldRef) {
                        validateFieldRef(fieldRef, context);
                    } else {
                        validateMethodRef(reference, context);
                    }
                } else if (entry instanceof DynamicConstantPoolEntry dynamic) {
                    validateDescriptor(dynamic.type().stringValue(), context);
                }
            }
            // Touch superclass/interfaces so an unresolvable direct parent is caught too.
            if (parsedClass.info().superName() != null && !parsedClass.info().superName().equals(OBJECT)) {
                validateExternalClass(parsedClass.info().superName(), context);
            }
            for (String iface : parsedClass.info().interfaces()) {
                validateExternalClass(iface, context);
            }
        }

        private void validateClassEntry(String name, String context) {
            if (name.startsWith("[")) {
                validateArrayClassDescriptor(name, context);
            } else {
                validateExternalClass(name, context);
            }
        }

        private void validateArrayClassDescriptor(String descriptor, String context) {
            int i = 0;
            while (i < descriptor.length() && descriptor.charAt(i) == '[') {
                i++;
            }
            if (i == 0 || i >= descriptor.length()) {
                reportMissing("class:" + descriptor, context + " (malformed array descriptor)");
                return;
            }
            char kind = descriptor.charAt(i);
            if (kind == 'L') {
                if (!descriptor.endsWith(";")) {
                    reportMissing("class:" + descriptor, context + " (malformed array descriptor)");
                    return;
                }
                String component = descriptor.substring(i + 1, descriptor.length() - 1);
                validateExternalClass(component, context);
            } else if ("BCDFIJSZ".indexOf(kind) < 0 || i != descriptor.length() - 1) {
                reportMissing("class:" + descriptor, context + " (malformed array descriptor)");
            }
        }

        private void validateDescriptor(String descriptor, String context) {
            if (descriptor == null) {
                return;
            }
            int index = 0;
            while ((index = descriptor.indexOf('L', index)) >= 0) {
                int end = descriptor.indexOf(';', index + 1);
                if (end < 0) {
                    reportMissing("descriptor:" + descriptor, context + " (malformed descriptor)");
                    return;
                }
                String className = descriptor.substring(index + 1, end);
                if (className.isEmpty()) {
                    reportMissing("descriptor:" + descriptor, context + " (malformed descriptor)");
                    return;
                }
                validateExternalClass(className, context);
                index = end + 1;
            }
        }

        private void validateExternalClass(String internalName, String context) {
            if (loadClass(internalName) == null) {
                reportMissing("class:" + internalName, context);
            }
        }

        private void validateFieldRef(FieldRefEntry ref, String context) {
            String owner = ref.owner().asInternalName();
            String name = ref.name().stringValue();
            String descriptor = ref.type().stringValue();
            validateDescriptor(descriptor, context + " -> field " + owner + "." + name + ":" + descriptor);
            if (!owner.startsWith("[") && loadClass(owner) == null) {
                reportMissing("class:" + owner, context);
                return;
            }
            if (!resolveField(owner, name, descriptor)) {
                reportMissing("field:" + owner + "." + name + ":" + descriptor, context);
            }
        }

        private void validateMethodRef(MemberRefEntry ref, String context) {
            String owner = ref.owner().asInternalName();
            String name = ref.name().stringValue();
            String descriptor = ref.type().stringValue();
            validateDescriptor(descriptor, context + " -> method " + owner + "." + name + descriptor);
            if (!owner.startsWith("[") && loadClass(owner) == null) {
                reportMissing("class:" + owner, context);
                return;
            }
            if (!resolveMethod(owner, name, descriptor)) {
                reportMissing("method:" + owner + "." + name + descriptor, context);
            }
        }

        private void reportMissing(String key, String context) {
            missingRefs.putIfAbsent(key, context);
        }

        private ClassInfo loadClass(String internalName) {
            if (internalName == null || internalName.isEmpty()) {
                return null;
            }
            ClassInfo own = ownClasses.get(internalName);
            if (own != null) {
                return own;
            }
            if (externalClasses.containsKey(internalName)) {
                return externalClasses.get(internalName);
            }
            if (missingExternalClasses.contains(internalName)) {
                return null;
            }
            byte[] bytes = null;
            try (InputStream in = loader == null
                ? ClassLoader.getPlatformClassLoader().getResourceAsStream(internalName + ".class")
                : loader.getResourceAsStream(internalName + ".class")) {
                if (in != null) {
                    bytes = in.readAllBytes();
                }
            } catch (IOException ignored) {
                bytes = null;
            }
            if (bytes == null) {
                missingExternalClasses.add(internalName);
                externalClasses.put(internalName, null);
                return null;
            }
            try {
                ClassInfo info = toClassInfo(classFile.parse(bytes));
                externalClasses.put(internalName, info);
                return info;
            } catch (RuntimeException ex) {
                missingExternalClasses.add(internalName);
                externalClasses.put(internalName, null);
                return null;
            }
        }

        private boolean resolveField(String owner, String name, String descriptor) {
            if (owner.startsWith("[")) {
                return false;
            }
            ClassInfo info = loadClass(owner);
            if (info == null) {
                return false;
            }
            return findField(info, new FieldKey(name, descriptor), new HashSet<>());
        }

        private boolean findField(ClassInfo info, FieldKey key, Set<String> visited) {
            if (info == null || !visited.add(info.name())) {
                return false;
            }
            if (info.fields().containsKey(key)) {
                return true;
            }
            for (String iface : info.interfaces()) {
                if (findField(loadClass(iface), key, visited)) {
                    return true;
                }
            }
            if (!info.isInterface() && info.superName() != null) {
                return findField(loadClass(info.superName()), key, visited);
            }
            return false;
        }

        private boolean resolveMethod(String owner, String name, String descriptor) {
            if (owner.startsWith("[")) {
                if (name.equals("clone") && descriptor.equals("()Ljava/lang/Object;")) {
                    return true;
                }
                // Arrays inherit all Object methods.
                return findMethod(loadClass(OBJECT), new MethodKey(name, descriptor), new HashSet<>());
            }
            ClassInfo info = loadClass(owner);
            if (info == null) {
                return false;
            }
            MethodKey key = new MethodKey(name, descriptor);
            if (name.equals("<init>") || name.equals("<clinit>")) {
                return info.methods().containsKey(key);
            }
            return findMethod(info, key, new HashSet<>());
        }

        private boolean findMethod(ClassInfo info, MethodKey key, Set<String> visited) {
            if (info == null || !visited.add(info.name())) {
                return false;
            }
            if (info.methods().containsKey(key)) {
                return true;
            }
            for (Map.Entry<MethodKey, Integer> entry : info.methods().entrySet()) {
                if (entry.getKey().name().equals(key.name()) && isPolymorphicSignature(info, entry.getValue())) {
                    return true;
                }
            }
            if (info.superName() != null) {
                if (findMethod(loadClass(info.superName()), key, visited)) {
                    return true;
                }
            }
            for (String iface : info.interfaces()) {
                if (findMethod(loadClass(iface), key, visited)) {
                    return true;
                }
            }
            return false;
        }

        private static boolean isPolymorphicSignature(ClassInfo owner, int flags) {
            if (!owner.name().equals("java/lang/invoke/MethodHandle")
                && !owner.name().equals("java/lang/invoke/VarHandle")) {
                return false;
            }
            return (flags & ACC_NATIVE) != 0 && (flags & ACC_VARARGS) != 0;
        }
    }
}
