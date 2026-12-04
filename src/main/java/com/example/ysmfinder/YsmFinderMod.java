package com.example.ysmfinder;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

@Mod(YsmFinderMod.MODID)
public class YsmFinderMod {
    public static final String MODID = "ysmfinder";

    public YsmFinderMod(IEventBus modEventBus) {
        // Pure client-side mod; listeners are registered via @EventBusSubscriber on Dist.CLIENT
    }
}
