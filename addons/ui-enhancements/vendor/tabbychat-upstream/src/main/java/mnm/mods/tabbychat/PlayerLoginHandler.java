package mnm.mods.tabbychat;

import net.minecraft.client.Minecraft;
import java.net.SocketAddress;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;

public class PlayerLoginHandler {
    @SubscribeEvent
    public void onJoin(FMLNetworkEvent.ClientConnectedToServerEvent event) {
        SocketAddress address = event.isLocal() ? null : event.getManager().getRemoteAddress();
        Minecraft.getMinecraft().addScheduledTask(() -> TabbyChat.getInstance().onJoin(address));
    }

    @SubscribeEvent
    public void onJoin(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        Minecraft.getMinecraft().addScheduledTask(() -> TabbyChat.getInstance().onQuit());
    }
}
