package com.ronecfrost.graymatter.client;

import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

public final class SwarmConfigScreen {
    public static void register(ModContainer container){
        container.registerExtensionPoint(IConfigScreenFactory.class,ConfigurationScreen::new);
    }
}
