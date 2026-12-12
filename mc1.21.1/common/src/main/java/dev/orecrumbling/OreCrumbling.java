package dev.orecrumbling;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

/** The mod's id, logger and the loader-specific Platform, shared by everything else. */
public final class OreCrumbling {
    public static final String MOD_ID = "orecrumbling";
    public static final Logger LOG = LogUtils.getLogger();

    /** Set by the loader-specific entrypoint before anything else runs. */
    private static Platform platform;

    private OreCrumbling() {}

    public static void init(Platform impl) {
        platform = impl;
    }

    public static Platform platform() {
        return platform;
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
