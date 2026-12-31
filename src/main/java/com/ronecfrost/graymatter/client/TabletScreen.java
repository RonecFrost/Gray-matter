package com.ronecfrost.graymatter.client;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** A tablet application is pocketed by Escape/R, not navigated back. */
abstract class TabletScreen extends Screen {
    protected TabletScreen(Component title){super(title);}
    @Override public void removed(){TabletSession.remember(this);super.removed();}
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(ControllerClient.MENU.matches(key,scan)&&!(getFocused() instanceof EditBox)){
            onClose();return true;
        }
        return super.keyPressed(key,scan,modifiers);
    }
}
