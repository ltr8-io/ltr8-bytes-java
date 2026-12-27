package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bytes.BytesFormat.ReadRefusal;
import io.ltr8.bytes.BytesFormat.WriteRefusal;
import java.io.InputStream;
import java.lang.module.ModuleDescriptor;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The public surface is exactly the one the project settled, so that nothing is added to it unnoticed. */
class PublicSurfaceTest {

    @Test
    void theOnlyPublicTypesAreTheSettled() throws Exception {
        String packageName = BytesEncoding.class.getPackageName();
        Path dir = root().resolve(packageName.replace('.', '/'));
        Set<String> exported = new TreeSet<>();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                String name = file.getFileName().toString();
                if (!name.endsWith(".class") || name.equals("package-info.class")) {
                    continue;
                }
                String binary = packageName + "." + name.substring(0, name.length() - ".class".length());
                if (accessible(Class.forName(binary))) {
                    exported.add(binary.substring(packageName.length() + 1));
                }
            }
        }
        assertEquals(Set.of("BytesEncoding", "BytesFormat", "BytesFormat$Builder", "BytesFormat$ReadRefusal",
                "BytesFormat$WriteRefusal", "BytesParserException", "BytesSyntaxException", "BytesSyntaxException$Reason",
                "BytesConstraintException", "BytesConstraintException$Constraint", "BytesValue"),
                exported);
    }

    /** The encoding names the alphabet and counts; it reads and writes nothing, which a format does. */
    @Test
    void theEncodingHasExactlyTheSettledMembers() {
        assertEquals(Set.of("field BASE64", "field BASE64URL", "field BASE32", "field BASE16",
                "count(CharSequence,int,int)", "count(byte[],int,int)", "textLength(int)", "values()",
                "valueOf(String)"),
                publicMembers(BytesEncoding.class));
    }

    @Test
    void theValueIsOneFunctionOfTheOctets() {
        assertEquals(Set.of("of(byte[],int,int)"), publicMembers(BytesValue.class));
        assertTrue(BytesValue.class.isAnnotationPresent(FunctionalInterface.class));
        assertTrue(Arrays.stream(BytesValue.class.getMethods()).noneMatch(Method::isDefault));
    }

    @Test
    void theExceptionsHaveExactlyTheSettledMembers() {
        assertEquals(Set.of("reason()", "index()"), publicMembers(BytesSyntaxException.class));
        assertEquals(Set.of("constraint()", "count()", "bound()"), publicMembers(BytesConstraintException.class));
        assertEquals(Set.of(), publicMembers(BytesParserException.class));
        assertEquals(BytesParserException.class, BytesSyntaxException.class.getSuperclass());
        assertEquals(BytesParserException.class, BytesConstraintException.class.getSuperclass());
    }

    @Test
    void theCodesAreTheSettledOnesInOrder() {
        assertEquals(List.of("LENGTH", "CHARACTER", "PADDING", "TRAILING"),
                Arrays.stream(BytesSyntaxException.Reason.values()).map(Enum::name).toList());
        assertEquals(List.of("MIN_LENGTH", "MAX_LENGTH", "LENGTH"),
                Arrays.stream(BytesConstraintException.Constraint.values()).map(Enum::name).toList());
        assertEquals(List.of("BASE64", "BASE64URL", "BASE32", "BASE16"),
                Arrays.stream(BytesEncoding.values()).map(Enum::name).toList());
    }

    @Test
    void nothingCanBeMadeOutsideThePackage() {
        for (Class<?> type : List.of(BytesFormat.class, BytesFormat.Builder.class, BytesParserException.class,
                BytesSyntaxException.class, BytesConstraintException.class)) {
            for (Constructor<?> constructor : type.getDeclaredConstructors()) {
                assertFalse(Modifier.isPublic(constructor.getModifiers())
                        || Modifier.isProtected(constructor.getModifiers()), constructor::toString);
            }
        }
    }

    @Test
    void thePublicClassesAreFinal() {
        for (Class<?> type : List.of(BytesFormat.class, BytesFormat.Builder.class, BytesSyntaxException.class,
                BytesConstraintException.class)) {
            assertTrue(Modifier.isFinal(type.getModifiers()), type::toString);
        }
    }

    @Test
    void theModuleExportsTheOnePackageAndRequiresTheBaseAndUnicodeUnitsAlone() throws Exception {
        ModuleDescriptor module;
        try (InputStream in = Files.newInputStream(root().resolve("module-info.class"))) {
            module = ModuleDescriptor.read(in);
        }
        assertEquals("io.ltr8.bytes", module.name());
        assertEquals(Set.of("io.ltr8.bytes"),
                module.exports().stream().map(ModuleDescriptor.Exports::source).collect(Collectors.toSet()));
        assertEquals(Set.of("java.base", "io.ltr8.unicode.units"),
                module.requires().stream().map(ModuleDescriptor.Requires::name).collect(Collectors.toSet()));
        // No type of ltr8-unicode-units is in this surface, so a caller is not handed the module.
        assertTrue(module.requires().stream().noneMatch(r -> r.modifiers().contains(ModuleDescriptor.Requires.Modifier
                .TRANSITIVE)));
    }

    private static Path root() throws Exception {
        return Path.of(BytesEncoding.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    }

    private static Set<String> union(Set<String> members, String... more) {
        Set<String> all = new TreeSet<>(members);
        all.addAll(List.of(more));
        return all;
    }

    /** Public, and public all the way out, so that code outside the package can name it. */
    private static boolean accessible(Class<?> type) {
        for (Class<?> c = type; c != null; c = c.getEnclosingClass()) {
            if (!Modifier.isPublic(c.getModifiers())) {
                return false;
            }
        }
        return true;
    }

    /** The public members {@code type} declares, constructors and fields included, as name and parameter types. */
    static Set<String> publicMembers(Class<?> type) {
        Set<String> members = new TreeSet<>();
        for (Method method : type.getDeclaredMethods()) {
            if (Modifier.isPublic(method.getModifiers()) && !method.isSynthetic() && !method.isBridge()) {
                StringJoiner parameters = new StringJoiner(",", method.getName() + "(", ")");
                for (Class<?> parameter : method.getParameterTypes()) {
                    parameters.add(parameter.getSimpleName());
                }
                members.add(parameters.toString());
            }
        }
        for (Constructor<?> constructor : type.getDeclaredConstructors()) {
            if (Modifier.isPublic(constructor.getModifiers())) {
                members.add("new " + constructor);
            }
        }
        for (Field field : type.getDeclaredFields()) {
            if (Modifier.isPublic(field.getModifiers())) {
                members.add("field " + field.getName());
            }
        }
        return members;
    }
}
