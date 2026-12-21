package com.rae.crowns.config;

import com.rae.crowns.content.fields.util.PhysicThread;
import com.rae.formicapi.foundation.math.operators.backend.BackendType;
import net.createmod.catnip.config.ConfigBase;
import org.lwjgl.system.NonnullDefault;

@NonnullDefault
public class CROWNSBackend extends ConfigBase  {

    public final ConfigBase.ConfigInt               threadNbr   = i(1, 1, "threadNbr", Comments.threadNbr);
    public final ConfigBase.ConfigEnum<BackendType> backendType = e(BackendType.CPU_SERIAL,  "backendType", Comments.backendType);
    public final ConfigBase.ConfigBool              isDouble    = b(false, "isDouble");

    @Override
    public void onLoad() {
        super.onLoad();
        PhysicThread.onConfigReload();
    }

    @Override
    public void onReload() {
        super.onReload();
        PhysicThread.onConfigReload();
    }

    @Override
    public String getName() {
        return "backend";
    }

    private static class Comments {
        static String backendType      = "On what type of device computation will go";
        static String threadNbr      = "When the backend is cpu, the number of thread in the tread poll (1 change to pure serial)\n Unused if the backend is GPU";

    }
}