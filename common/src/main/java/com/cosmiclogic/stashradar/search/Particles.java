package com.cosmiclogic.stashradar.search;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;

import org.joml.Vector3f;


/** The particle a look asks for, on this Minecraft version (1.2.0). */
public final class Particles {

    private Particles() {
    }

    /** The type really used: a type this version doesn't have becomes "dust". */
    public static String available(String type) {
        if (type == null) {
            return "dust";
        }
        switch (type) {
            case "end_rod":
            case "flame":
            case "soul_fire_flame":
            case "happy_villager":
            case "crit":
                return type;
            case "glow":
            case "electric_spark":

                return type;



            default:
                return "dust";
        }
    }

    /** Particle options for a type. Only dust takes the color and size. */
    public static ParticleOptions of(String type, int rgb, float size) {
        switch (available(type)) {
            case "end_rod":
                return ParticleTypes.END_ROD;
            case "flame":
                return ParticleTypes.FLAME;
            case "soul_fire_flame":
                return ParticleTypes.SOUL_FIRE_FLAME;
            case "happy_villager":
                return ParticleTypes.HAPPY_VILLAGER;
            case "crit":
                return ParticleTypes.CRIT;

            case "glow":
                return ParticleTypes.GLOW;
            case "electric_spark":
                return ParticleTypes.ELECTRIC_SPARK;

            default:
                return dust(rgb, size);
        }
    }

    public static DustParticleOptions dust(int rgb, float size) {
        float r = ((rgb >> 16) & 0xFF) / 255f, g = ((rgb >> 8) & 0xFF) / 255f, b = (rgb & 0xFF) / 255f;



        return new DustParticleOptions(new Vector3f(r, g, b), size);





    }
}
