package com.terraformersmc.modmenu.api;

/** Compile-only copy of Mod Menu's API interface (not shipped; Mod Menu provides the real one). */
public interface ModMenuApi {
    default ConfigScreenFactory<?> getModConfigScreenFactory() {
        return parent -> null;
    }
}
