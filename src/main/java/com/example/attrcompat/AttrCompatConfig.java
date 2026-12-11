package com.example.attrcompat;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.common.ForgeConfigSpec;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class AttrCompatConfig {

    public enum FallbackMode {
        /** Never intervene (vanilla behaviour: crash). */
        OFF,
        /** Fallback for every attribute whose namespace is not "minecraft". */
        MODDED,
        /** Fallback for every attribute, vanilla included. */
        ALL
    }

    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.ConfigValue<List<? extends String>> REGISTER_NAMESPACES;
    private static final ForgeConfigSpec.ConfigValue<List<? extends String>> REGISTER_ATTRIBUTES;
    private static final ForgeConfigSpec.EnumValue<FallbackMode> FALLBACK_MODE;
    private static final ForgeConfigSpec.ConfigValue<List<? extends String>> FALLBACK_EXCLUDED;
    private static final ForgeConfigSpec.BooleanValue LOG_FALLBACKS;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.comment("Layer 1 - real fix: give these attributes to EVERY living entity type that lacks them.").push("registration");
        REGISTER_NAMESPACES = b.comment("All attributes of these mod namespaces are added to every living entity type.")
                .defineListAllowEmpty("namespaces", List.of("scgextra"), o -> o instanceof String);
        REGISTER_ATTRIBUTES = b.comment("Individual attribute ids to add everywhere, e.g. \"othermod:some_attribute\".")
                .defineListAllowEmpty("attributes", List.of(), o -> o instanceof String);
        b.pop();

        b.comment("Layer 2 - safety net: when some code asks an entity for an attribute it doesn't have,",
                "return the attribute's default value instead of crashing the server.").push("fallback");
        FALLBACK_MODE = b.comment("OFF = vanilla behaviour, MODDED = only non-minecraft attributes, ALL = everything.")
                .defineEnum("mode", FallbackMode.MODDED);
        FALLBACK_EXCLUDED = b.comment("Attribute ids that must never use the fallback.")
                .defineListAllowEmpty("excluded", List.of(), o -> o instanceof String);
        LOG_FALLBACKS = b.comment("Log (once per attribute) which mod code triggered a fallback, so you can report it.")
                .define("logFallbacks", true);
        b.pop();

        SPEC = b.build();
    }

    private AttrCompatConfig() {}

    // Forge may fire EntityAttributeModificationEvent BEFORE it has loaded the COMMON config.
    // In that case ForgeConfigSpec values throw IllegalStateException, so we read the .toml file
    // directly instead of silently using defaults (which would ignore the user's edits).

    /** Reads a value straight from config/attrcompat-common.toml, or null if absent/unreadable. */
    private static Object readFromFile(String path) {
        try {
            Path file = FMLPaths.CONFIGDIR.get().resolve(AttrCompat.MOD_ID + "-common.toml");
            if (!Files.exists(file)) return null;
            try (CommentedFileConfig cfg = CommentedFileConfig.builder(file).build()) {
                cfg.load();
                return cfg.get(path);
            }
        } catch (Exception e) {
            AttrCompat.LOGGER.warn("Could not read '{}' from attrcompat-common.toml, using default: {}", path, e.toString());
            return null;
        }
    }

    private static Set<String> readStringSet(String path, Set<String> def) {
        Object v = readFromFile(path);
        if (v instanceof List<?> list) {
            Set<String> out = new HashSet<>();
            for (Object o : list) out.add(String.valueOf(o));
            return out;
        }
        return def;
    }

    private static FallbackMode readMode() {
        Object v = readFromFile("fallback.mode");
        if (v != null) {
            try { return FallbackMode.valueOf(String.valueOf(v).trim().toUpperCase()); }
            catch (IllegalArgumentException ignored) { }
        }
        return FallbackMode.MODDED;
    }

    static Set<String> registerNamespaces() {
        try { return new HashSet<>(REGISTER_NAMESPACES.get()); }
        catch (IllegalStateException e) { return readStringSet("registration.namespaces", Set.of("scgextra")); }
    }

    static Set<String> registerAttributes() {
        try { return new HashSet<>(REGISTER_ATTRIBUTES.get()); }
        catch (IllegalStateException e) { return readStringSet("registration.attributes", Set.of()); }
    }

    public static boolean shouldFallback(ResourceLocation id) {
        FallbackMode mode;
        Set<String> excluded;
        try {
            mode = FALLBACK_MODE.get();
            excluded = new HashSet<>(FALLBACK_EXCLUDED.get());
        } catch (IllegalStateException e) {
            mode = readMode();
            excluded = readStringSet("fallback.excluded", Set.of());
        }
        if (mode == FallbackMode.OFF || excluded.contains(id.toString())) return false;
        return mode == FallbackMode.ALL || !id.getNamespace().equals("minecraft");
    }

    public static boolean logFallbacks() {
        try { return LOG_FALLBACKS.get(); }
        catch (IllegalStateException e) {
            Object v = readFromFile("fallback.logFallbacks");
            return !(v instanceof Boolean b) || b;
        }
    }
}
