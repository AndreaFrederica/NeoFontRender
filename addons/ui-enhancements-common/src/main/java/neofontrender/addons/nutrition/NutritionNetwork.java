package neofontrender.addons.nutrition;

import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.util.FoodStats;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.ObfuscationReflectionHelper;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.*;
import net.minecraftforge.fml.relauncher.Side;

import java.lang.reflect.Method;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import net.minecraft.network.INetHandler;

/** Opt-in, read-only telemetry. No client class references on the dedicated server. */
public final class NutritionNetwork {
    public static final String NAME = "revo_nutrition1";
    private static final SimpleNetworkWrapper CHANNEL = NetworkRegistry.INSTANCE.newSimpleChannel(NAME);
    private static final NutritionNetwork INSTANCE = new NutritionNetwork();
    // Only touched on the server thread. A fresh connection must opt in again.
    private final WeakHashMap<NetHandlerPlayServer, Sample> subscribers = new WeakHashMap<>();
    private static volatile BiConsumer<INetHandler, Sample> receiver;
    private static boolean initialized;

    public static synchronized void initialize(BiConsumer<INetHandler, Sample> listener) {
        if (listener != null) receiver = listener;
        if (initialized) return;
        CHANNEL.registerMessage(SubscribeHandler.class, Subscribe.class, 0, Side.SERVER);
        CHANNEL.registerMessage(UpdateHandler.class, Update.class, 1, Side.CLIENT);
        MinecraftForge.EVENT_BUS.register(INSTANCE);
        initialized = true;
    }

    public static void subscribe() { CHANNEL.sendToServer(new Subscribe()); }

    public record Sample(int entity, float saturation, float exhaustion, float thirstExhaustion) {
        public boolean valid() {
            return Float.isFinite(saturation) && saturation >= 0 && Float.isFinite(exhaustion) && exhaustion >= 0
                    && Float.isFinite(thirstExhaustion) && (thirstExhaustion >= 0 || thirstExhaustion == -1);
        }
    }

    public static float exhaustion(EntityPlayer player) {
        try { return ObfuscationReflectionHelper.getPrivateValue(FoodStats.class, player.getFoodStats(), "field_75126_c"); }
        catch (RuntimeException ignored) { return 0; }
    }

    private static final class Water {
        static final Method DATA, EXHAUSTION;
        static {
            Method data = null, exhaustion = null;
            if (Loader.isModLoaded("simpledifficulty")) {
                try {
                    data = Class.forName("com.charles445.simpledifficulty.api.SDCapabilities")
                            .getMethod("getThirstData", EntityPlayer.class);
                    exhaustion = data.getReturnType().getMethod("getThirstExhaustion");
                } catch (ReflectiveOperationException | LinkageError ignored) { }
            }
            DATA = data;
            EXHAUSTION = exhaustion;
        }
        static float read(EntityPlayer player) {
            if (EXHAUSTION != null) try {
                Object cap = DATA.invoke(null, player);
                if (cap != null) return (float) EXHAUSTION.invoke(cap);
            } catch (ReflectiveOperationException | LinkageError ignored) { }
            return -1;
        }
    }

    @SubscribeEvent public void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side != Side.SERVER
                || !(event.player instanceof EntityPlayerMP player) || player.connection == null
                || (!player.connection.netManager.isLocalChannel() && !subscribers.containsKey(player.connection))) return;
        Sample current = new Sample(player.getEntityId(), player.getFoodStats().getSaturationLevel(),
                exhaustion(player), Water.read(player));
        if (current.valid() && !current.equals(subscribers.get(player.connection))) {
            CHANNEL.sendTo(new Update(current), player);
            subscribers.put(player.connection, current);
        }
    }

    public static final class Subscribe implements IMessage {
        @Override public void fromBytes(ByteBuf buf) { }
        @Override public void toBytes(ByteBuf buf) { }
    }
    public static final class SubscribeHandler implements IMessageHandler<Subscribe, IMessage> {
        @Override public IMessage onMessage(Subscribe request, MessageContext context) {
            NetHandlerPlayServer connection = context.getServerHandler();
            connection.player.getServerWorld().addScheduledTask(() -> INSTANCE.subscribers.putIfAbsent(connection, null));
            return null;
        }
    }
    public static final class Update implements IMessage {
        private Sample sample;
        public Update() { }
        public Update(Sample value) { sample = value; }
        public Sample sample() { return sample; }
        @Override public void fromBytes(ByteBuf buf) {
            sample = new Sample(buf.readInt(), buf.readFloat(), buf.readFloat(), buf.readFloat());
        }
        @Override public void toBytes(ByteBuf buf) {
            buf.writeInt(sample.entity()).writeFloat(sample.saturation()).writeFloat(sample.exhaustion())
                    .writeFloat(sample.thirstExhaustion());
        }
    }
    public static final class UpdateHandler implements IMessageHandler<Update, IMessage> {
        @Override public IMessage onMessage(Update message, MessageContext context) {
            var listener = receiver;
            if (listener != null && message.sample.valid()) listener.accept(context.netHandler, message.sample);
            return null;
        }
    }
}
