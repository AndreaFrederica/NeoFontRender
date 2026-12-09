package neofontrender.addons.controller.sdl;

import java.util.function.IntConsumer;

interface SdlBackend extends AutoCloseable {
    int[] devices();
    void pollDeviceChanges(IntConsumer connect, IntConsumer disconnect);
    boolean isGamepad(int id);
    String guid(int id);
    int addMapping(String mapping);
    Device openDevice(int id);
    @Override void close();

    interface Device extends AutoCloseable {
        boolean isGamepad();
        String name();
        String serial();
        String path();
        String mapping();
        boolean isConnected();
        int axisCount();
        int buttonCount();
        int hatCount();
        boolean hasAxis(int index);
        boolean hasButton(int index);
        short axis(int index);
        boolean button(int index);
        byte hat(int index);
        @Override void close();
    }
}
