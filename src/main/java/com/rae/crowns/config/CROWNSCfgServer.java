package com.rae.crowns.config;

import com.rae.crowns.CROWNS;
import net.createmod.catnip.config.ConfigBase;
import org.lwjgl.system.NonnullDefault;

@NonnullDefault
public class CROWNSCfgServer extends ConfigBase {

    public final CROWNSKinetics kinetics   = nested(0, CROWNSKinetics::new, Comments.kinetics);
    public final CROWNSNuclear nuclear = nested(0, CROWNSNuclear::new, Comments.nuclear);
    public final CROWNSThermal thermal = nested(0, CROWNSThermal::new, Comments.thermal);
    public final CROWNSBackend backend = nested(0, CROWNSBackend::new, Comments.backend);

    @Override
    public String getName() {
        return CROWNS.MODID + ".server";
    }

    private static class Comments {
        static String nuclear  = "Parameter and constants for nuclear reactors";
        static String kinetics = "Parameters and abilities of CROWNS's kinetic mechanisms";
        static String thermal  = "How heat is transferred. Changes can create instability and world corruption, HERE BE DRAGONS ";
        static String backend  = "On what backend the computation part rely on";
    }
}