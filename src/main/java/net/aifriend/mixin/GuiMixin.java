package net.aifriend.mixin;

import net.aifriend.server.ServerEvents;
import net.minecraft.client.gui.Gui;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ловит титры и экшн-бар: плагины регионов часто пишут «Вы вошли в ...» именно туда. */
@Mixin(Gui.class)
public abstract class GuiMixin {
    @Inject(method = "setTitle", at = @At("HEAD"), require = 0)
    private void aifriend$title(Component title, CallbackInfo ci) {
        if (title != null) ServerEvents.onMessage(title.getString(), false);
    }

    @Inject(method = "setSubtitle", at = @At("HEAD"), require = 0)
    private void aifriend$subtitle(Component subtitle, CallbackInfo ci) {
        if (subtitle != null) ServerEvents.onMessage(subtitle.getString(), false);
    }

    @Inject(method = "setOverlayMessage", at = @At("HEAD"), require = 0)
    private void aifriend$overlay(Component message, boolean animate, CallbackInfo ci) {
        if (message != null) ServerEvents.onMessage(message.getString(), false);
    }
}
