package com.apocalypse.mod;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ApocalypseMod implements ModInitializer {
    public static final String MOD_ID = "apocalypse";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        ApocalypseItems.register();
        ApocalypseCommands.register();
        PassiveHandler.register();
        ApocalypseDestructionQueue.register();
        PyroclasmVolleyManager.register();
        TempestStormManager.register();
        TerraformPillarManager.register();
        FrostbaneFreezeManager.register();
        GuardianManager.register();
        LOGGER.info("APOCALYPSE core initialized: six legendary gems registered.");
    }
}
