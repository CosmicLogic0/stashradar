package com.cosmiclogic.stashradar.mixin;

//#if MC < 1.19.3
import com.cosmiclogic.stashradar.client.StashRadarClient;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fabric 1.16.5 / 1.18.2 / 1.19.2 only (their Fabric API has no chat event): hides Stash Radar's HUD data from chat. */
@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {

    @Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;)V", at = @At("HEAD"), cancellable = true)
    private void stashradar$hideHudData(Component message, CallbackInfo ci) {
        if (StashRadarClient.onChat(message)) {
            ci.cancel();
        }
    }
}
//#else
/** Not used from 1.19.3 on (Fabric API's ClientReceiveMessageEvents does it). */
public final class ChatComponentMixin {
    private ChatComponentMixin() {
    }
}
//#endif
