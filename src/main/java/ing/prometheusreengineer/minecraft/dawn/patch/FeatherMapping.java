package ing.prometheusreengineer.minecraft.dawn.patch;

import ing.prometheusreengineer.jsonproxy.Json;
import ing.prometheusreengineer.minecraft.log.Log;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Where Dawn keeps the local player's equipped cosmetics, in names that are only
 * valid for one build of the client.
 * <br>
 * Dawn reshuffles its obfuscation every minor release -- 26.1 even used a
 * different package -- so nothing here may depend on a name. What survives is the
 * constant pool: generic signatures, descriptors and string literals, which is
 * enough to find the handler by shape. The result is cached against the jar's
 * SHA-1 and re-verified rather than trusted, because a stale mapping that
 * resolves to a real-but-wrong field is worse than a cold scan.
 */
final class FeatherMapping {
    private static final Log log = Log.get("dawn", "mapping");

    private final String handlerClass, equippedField, cosmeticClass, localUuidMethod, resolveSlugsMethod, injectorClass;
    private final List<String> injectorAccessors;

    FeatherMapping(String handlerClass, String equippedField, String cosmeticClass, String localUuidMethod,
                   String resolveSlugsMethod, String injectorClass, List<String> injectorAccessors) {
        this.handlerClass = handlerClass;
        this.equippedField = equippedField;
        this.cosmeticClass = cosmeticClass;
        this.localUuidMethod = localUuidMethod;
        this.resolveSlugsMethod = resolveSlugsMethod;
        this.injectorClass = injectorClass;
        this.injectorAccessors = Collections.unmodifiableList(new ArrayList<>(injectorAccessors));
    }

    /** Signature attribute of the UUID -> cosmetics map, up to the element type. */
    private static final String EQUIPPED_MAP = "Ljava/util/Map<Ljava/util/UUID;Ljava/util/List<";
    /** Guice is shaded into Dawn's namespace, so let the prefix fall out of the descriptor. */
    private static final Pattern INJECTOR = Pattern.compile("\\(\\)L([\\w/$]*com/google/inject/Injector);");

    private static final class Scan {
        final List<String> mapHolders, injectorHolders;
        final String injectorClass;

        Scan(List<String> mapHolders, List<String> injectorHolders, String injectorClass) {
            this.mapHolders = mapHolders;
            this.injectorHolders = injectorHolders;
            this.injectorClass = injectorClass;
        }
    }

    /** One pass over the jar. No class is loaded, so no initialiser runs out of turn. */
    @Contract("_ -> new")
    private static @NotNull Scan scan(Path jar) throws IOException {
        List<String> mapHolders = new ArrayList<>(), injectorHolders = new ArrayList<>();
        String injectorClass = null;
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            for (Enumeration<? extends ZipEntry> entries = zip.entries(); entries.hasMoreElements(); ) {
                ZipEntry entry = entries.nextElement();
                if (!entry.getName().endsWith(".class")) continue;
                String body;
                try (InputStream in = zip.getInputStream(entry)) {
                    body = new String(readAll(in), StandardCharsets.ISO_8859_1);  // byte-preserving
                }
                String name = entry.getName().substring(0, entry.getName().length() - 6).replace('/', '.');
                if (body.contains(EQUIPPED_MAP)) mapHolders.add(name);
                Matcher injector = INJECTOR.matcher(body);
                if (injector.find()) {
                    injectorHolders.add(name);
                    if (injectorClass == null) injectorClass = injector.group(1).replace('/', '.');
                }
            }
        }
        if (injectorClass == null) throw new IllegalStateException("no Guice Injector accessor in " + jar.getFileName());
        return new Scan(mapHolders, injectorHolders, injectorClass);
    }

    /**
     * Find the handler by shape.
     * <br>
     * Four classes jar-wide carry a {@code Map<UUID, List<T>>} field; only the
     * cosmetics handler also keys the same {@code T} by slug, and that pair
     * identifies it. The rest hangs off {@code T}: the local-UUID supplier is the
     * one static no-arg {@code UUID} method, the slug resolver the one
     * {@code (Collection, String) -> List<T>}. Anything but a single match fails
     * rather than guesses.
     */
    @Contract("_, _ -> new")
    static @NotNull FeatherMapping resolve(Path jar, ClassLoader loader) throws IOException {
        Scan scan = scan(jar);
        List<Class<?>> handlers = scan.mapHolders.stream()
                .<Class<?>>map(name -> load(loader, name))
                .filter(type -> type != null && equippedFieldOf(type) != null)
                .collect(Collectors.toList());
        if (handlers.size() != 1)
            throw new IllegalStateException("expected one cosmetics handler, matched " + handlers);

        Class<?> handler = handlers.get(0);
        Field equipped = equippedFieldOf(handler);
        Class<?> cosmetic = listValue(equipped.getGenericType(), UUID.class);
        Method uuid = only(handler, "static no-arg UUID supplier", m ->
                Modifier.isStatic(m.getModifiers()) && m.getParameterCount() == 0 && m.getReturnType() == UUID.class);
        Method slugs = only(handler, "(Collection<String>, String) -> List<cosmetic>", m ->
                !Modifier.isStatic(m.getModifiers())
                        && Arrays.equals(m.getParameterTypes(), new Class<?>[]{Collection.class, String.class})
                        && elementOf(m.getGenericReturnType()) == cosmetic);

        Class<?> injector = load(loader, scan.injectorClass);
        if (injector == null) throw new IllegalStateException("could not load " + scan.injectorClass);
        List<String> accessors = scan.injectorHolders.stream()
                .map(name -> load(loader, name)).filter(Objects::nonNull)
                .flatMap(type -> Arrays.stream(methodsOf(type)))
                .filter(m -> Modifier.isStatic(m.getModifiers())
                        && m.getParameterCount() == 0 && m.getReturnType() == injector)
                .map(m -> m.getDeclaringClass().getName() + "#" + m.getName())
                .collect(Collectors.toList());
        if (accessors.isEmpty()) throw new IllegalStateException("no static Injector accessor to call");

        return new FeatherMapping(handler.getName(), equipped.getName(), cosmetic.getName(),
                uuid.getName(), slugs.getName(), injector.getName(), accessors);
    }

    /** The {@code Map<UUID, List<T>>} field, but only on a class that also keys T by slug. */
    private static @Nullable Field equippedFieldOf(Class<?> type) {
        Field match = null;
        try {
            for (Field field : type.getDeclaredFields()) {
                Class<?> cosmetic = listValue(field.getGenericType(), UUID.class);
                if (cosmetic == null || !keysBySlug(type, cosmetic)) continue;
                if (match != null) return null;                 // ambiguous: do not guess
                match = field;
            }
        } catch (Throwable ignored) {                           // not introspectable, so not the one
            return null;
        }
        return match;
    }

    private static boolean keysBySlug(@NotNull Class<?> type, Class<?> cosmetic) {
        return Arrays.stream(type.getDeclaredFields())
                .map(field -> typeArgs(field.getGenericType(), Map.class, 2))
                .anyMatch(args -> args != null && args[0] == String.class && args[1] == cosmetic);
    }

    /** {@code Map<key, List<V>>} -> V, else null. */
    private static @Nullable Class<?> listValue(Type type, Class<?> key) {
        Type[] args = typeArgs(type, Map.class, 2);
        return args == null || args[0] != key ? null : elementOf(args[1]);
    }

    /** {@code List<V>} -> V, else null. */
    private static @Nullable Class<?> elementOf(Type type) {
        Type[] args = typeArgs(type, List.class, 1);
        return args != null && args[0] instanceof Class ? (Class<?>) args[0] : null;
    }

    private static Type[] typeArgs(Type type, Class<?> raw, int arity) {
        if (!(type instanceof ParameterizedType) || ((ParameterizedType) type).getRawType() != raw) return null;
        Type[] args = ((ParameterizedType) type).getActualTypeArguments();
        return args.length == arity ? args : null;
    }

    private static Method only(Class<?> type, String what, Predicate<Method> test) {
        List<Method> found = Arrays.stream(methodsOf(type)).filter(test).collect(Collectors.toList());
        if (found.size() != 1)
            throw new IllegalStateException("expected one " + what + " on " + type.getName() + ", matched " + found);
        return found.get(0);
    }

    @Contract(pure = true)
    private static Method @NotNull [] methodsOf(Class<?> type) {
        try {
            return type.getDeclaredMethods();
        } catch (Throwable ignored) {
            return new Method[0];
        }
    }

    private static @Nullable Class<?> load(ClassLoader loader, String name) {
        try {
            return Class.forName(name, false, loader);          // never initialise: not our side effect to trigger
        } catch (Throwable ignored) {
            return null;
        }
    }

    // ---- live lookup --------------------------------------------------------

    /**
     * The handler singleton, or null if Dawn has yet to build one.
     * <br>
     * Dawn creates a bootstrap injector as well as the real one, and the handler
     * is a just-in-time binding: asking the wrong one would have Guice quietly
     * construct a second handler that nothing renders from. Only an injector that
     * already holds the binding is used.
     */
    @Nullable Object findHandler(ClassLoader loader) throws Exception {
        Class<?> handlerType = Class.forName(handlerClass, false, loader);
        Class<?> injectorType = Class.forName(injectorClass, false, loader);
        Class<?> keyType = Class.forName(injectorClass.replace(".Injector", ".Key"), false, loader);
        Object key = keyType.getMethod("get", Class.class).invoke(null, handlerType);
        Method existingBinding = injectorType.getMethod("getExistingBinding", keyType);

        for (String accessor : injectorAccessors) {
            int hash = accessor.indexOf('#');
            Object injector;
            try {
                injector = accessible(Class.forName(accessor.substring(0, hash), false, loader)
                        .getDeclaredMethod(accessor.substring(hash + 1))).invoke(null);
            } catch (Throwable ignored) {
                continue;
            }
            if (injector != null && existingBinding.invoke(injector, key) != null)
                return injectorType.getMethod("getInstance", Class.class).invoke(injector, handlerType);
        }
        return null;
    }

    @NotNull Field field(ClassLoader loader) throws Exception {
        Field field = Class.forName(handlerClass, false, loader).getDeclaredField(equippedField);
        field.setAccessible(true);
        return field;
    }

    @NotNull Method uuidMethod(ClassLoader loader) throws Exception {
        return accessible(Class.forName(handlerClass, false, loader).getDeclaredMethod(localUuidMethod));
    }

    @NotNull Method slugMethod(ClassLoader loader) throws Exception {
        return accessible(Class.forName(handlerClass, false, loader)
                .getDeclaredMethod(resolveSlugsMethod, Collection.class, String.class));
    }

    @Contract("_ -> param1")
    private static @NotNull Method accessible(@NotNull Method method) {
        method.setAccessible(true);
        return method;
    }

    // ---- cache --------------------------------------------------------------

    /** The mapping cached for this jar if it still fits the client, else a fresh scan. */
    static @NotNull FeatherMapping loadOrResolve(Path jar, Path cache, ClassLoader loader) throws IOException {
        String sha1 = sha1(jar);
        FeatherMapping stored = read(cache, sha1);
        if (stored != null && stored.fits(loader)) return stored;
        if (stored != null) log.info("feather mapping: the cached one no longer fits the client, rescanning");

        FeatherMapping resolved = resolve(jar, loader);
        try {
            Files.createDirectories(cache.toAbsolutePath().getParent());
            Files.write(cache, Json.pretty(Json.map(
                    "jarSha1", sha1, "handlerClass", resolved.handlerClass, "equippedField", resolved.equippedField,
                    "cosmeticClass", resolved.cosmeticClass, "localUuidMethod", resolved.localUuidMethod,
                    "resolveSlugsMethod", resolved.resolveSlugsMethod, "injectorClass", resolved.injectorClass,
                    "injectorAccessors", resolved.injectorAccessors)).getBytes(StandardCharsets.UTF_8));
        } catch (Throwable t) {
            log.warn("feather mapping: could not cache: %s", t.toString());
        }
        return resolved;
    }

    /** Does every cached name still exist, with the shape it was chosen for? */
    private boolean fits(ClassLoader loader) {
        try {
            Class<?> cosmetic = listValue(field(loader).getGenericType(), UUID.class);
            return cosmetic != null && cosmetic.getName().equals(cosmeticClass)
                    && uuidMethod(loader).getReturnType() == UUID.class
                    && elementOf(slugMethod(loader).getGenericReturnType()) == cosmetic
                    && load(loader, injectorClass) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static @Nullable FeatherMapping read(Path cache, String sha1) {
        try {
            if (!Files.isRegularFile(cache)) return null;
            Object parsed = Json.tryParse(Files.readAllBytes(cache));
            if (!(parsed instanceof Map)) return null;
            Map<?, ?> doc = (Map<?, ?>) parsed;
            if (!sha1.equals(doc.get("jarSha1"))) return null;
            return new FeatherMapping((String) doc.get("handlerClass"), (String) doc.get("equippedField"),
                    (String) doc.get("cosmeticClass"), (String) doc.get("localUuidMethod"),
                    (String) doc.get("resolveSlugsMethod"), (String) doc.get("injectorClass"),
                    Json.array(doc.get("injectorAccessors")).stream().map(String::valueOf).collect(Collectors.toList()));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        return out.toByteArray();
    }

    private static @NotNull String sha1(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] buffer = new byte[1 << 16];
            for (int n; (n = in.read(buffer)) > 0; ) digest.update(buffer, 0, n);
            StringBuilder hex = new StringBuilder(40);
            for (byte b : digest.digest()) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 is required of every JRE", e);
        }
    }

    @Override
    public @NotNull String toString() {
        return handlerClass + "{" + equippedField + ": Map<UUID, List<" + cosmeticClass + ">>"
                + ", uuid=" + localUuidMethod + ", resolve=" + resolveSlugsMethod + "}";
    }
}
