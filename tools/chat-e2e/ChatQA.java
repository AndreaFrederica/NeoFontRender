package qa;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.world.*;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.util.text.*;
import net.minecraft.entity.player.EntityPlayerMP;
import javax.imageio.ImageIO;
import java.io.File;
import mnm.mods.tabbychat.TabbyChat;
import neofontrender.addons.chat.ChatRuntimeController;
import neofontrender.api.text.route.TextRenderRouteApi;
import neofontrender.core.config.NeofontrenderConfig;

@Mod(modid="chat_qa",name="Chat QA",version="1",clientSideOnly=true,dependencies="required-after:neofontrender_ui_enhancements")
public class ChatQA {
    static final String[] KEYS = {"title","chunkRad","envRad","recievedRad","playerRad","playerRes"};
    static final String[] LABEL = {"盖革计数器","当前区块辐射:","环境总辐射量:","总接收辐射：","玩家辐射:","辐射抗性:"};
    static final String[] VALUE = {"", " §e0.002 RAD/s", " §e0.002 RAD/s", " §e0.002 RAD/s", " §a0.000 RAD", " §f0.000000% (0.00)"};
    int ticks, received;
    volatile int phase;
    @Mod.EventHandler public void init(FMLInitializationEvent e) { MinecraftForge.EVENT_BUS.register(this); }
    @SubscribeEvent public void server(TickEvent.PlayerTickEvent e) {
        if (phase!=2 || !e.side.isServer() || e.phase!=TickEvent.Phase.END || !(e.player instanceof EntityPlayerMP)) return;
        phase=3;
        for(int i=0;i<6;i++) {
            ITextComponent label=new TextComponentTranslation("geiger."+KEYS[i]);
            ITextComponent line=i==0 ? new TextComponentString("===== ☢ ").func_150257_a(label).func_150257_a(new TextComponentString(" ☢ ====="))
                    : label.func_150257_a(new TextComponentString(VALUE[i]));
            e.player.func_145747_a(line.func_150255_a(new Style().func_150238_a(i==0?TextFormatting.GOLD:TextFormatting.YELLOW)));
        }
    }
    @SubscribeEvent public void packet(ClientChatReceivedEvent e) {
        if (phase==3 && e.getType()==ChatType.SYSTEM && received<6 && e.getMessage().func_150260_c().contains(LABEL[received])) received++;
    }
    @SubscribeEvent public void tick(TickEvent.ClientTickEvent e) {
        if(e.phase!=TickEvent.Phase.END || phase==4) return;
        Minecraft mc=Minecraft.func_71410_x();
        try {
            if(phase==5) {
                if(++ticks>25) { phase=4; mc.func_71400_g(); }
                return;
            }
            if(phase==0) {
                if(!(mc.field_71462_r instanceof GuiMainMenu) || ++ticks<35) return;
                phase=1; ticks=0;
                mc.func_71371_a("chat-qa","Chat QA",new WorldSettings(2718L,GameType.CREATIVE,false,false,WorldType.field_77137_b));
                return;
            }
            if(mc.field_71441_e==null || mc.field_71439_g==null) return;
            if(phase==1 && ++ticks>=45) { ticks=0; phase=2; return; }
            if(phase!=3 || ++ticks<40) return;
            phase=4;
            ImageIO.write(ScreenShotHelper.func_186719_a(mc.field_71443_c,mc.field_71440_d,mc.func_147110_a()),"png",new File("chat.png"));
            var rows=TabbyChat.getInstance().getChat().getActiveChannel().getMessages();
            System.out.println("CHAT-QA received="+received+" rows="+rows.size()+" embedded="+ChatRuntimeController.embeddedActive()+" engine="+NeofontrenderConfig.renderingEngine()+" shift="+NeofontrenderConfig.fontBaselineShift());
            if(received!=6 || !ChatRuntimeController.embeddedActive()) throw new AssertionError("packet/backend");
            for(int i=0;i<6;i++) {
                var row=rows.get(5-i).getMessage();
                String text=row.func_150260_c();
                if(!text.contains(LABEL[i]+VALUE[i])) throw new AssertionError(text);
                var layout=TextRenderRouteApi.layout(mc.field_71466_p,row.func_150254_d(),-1,true);
                var ink=layout.measureLayout().bounds();
                System.out.println("CHAT-QA "+i+" route="+layout.routeId()+" ink="+ink.top+".."+ink.bottom+" nominal="+layout.height());
            }
            System.out.println("CHAT-QA PASS");
            mc.field_71441_e.func_72882_A();
            mc.func_71403_a(null);
            mc.func_147108_a(new GuiMainMenu());
            ticks=0; phase=5;
        } catch(Throwable x) { phase=4; x.printStackTrace(); mc.func_71400_g(); }
    }
}
