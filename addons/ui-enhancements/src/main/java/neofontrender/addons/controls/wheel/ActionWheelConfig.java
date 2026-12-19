package neofontrender.addons.controls.wheel;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import neofontrender.addons.ui.NfrUiEnhancements;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** JSON persistence for user-defined radial action wheel profiles. */
public final class ActionWheelConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type PROFILE_LIST_TYPE = new TypeToken<List<ActionWheelProfile>>() {}.getType();
    private static Path configPath = Paths.get("config", "neofontrender", "controls_wheels.json");
    private static List<ActionWheelProfile> profiles = new ArrayList<>();

    private ActionWheelConfig() {}

    public static synchronized void load() {
        loadFrom(configPath);
    }

    public static synchronized void loadFrom(Path path) {
        configPath = path;
        if (Files.isRegularFile(path)) {
            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                List<ActionWheelProfile> loaded = GSON.fromJson(reader, PROFILE_LIST_TYPE);
                if (loaded != null && !loaded.isEmpty()) {
                    for (ActionWheelProfile profile : loaded) {
                        if (profile != null) profile.ensureSlotCount();
                    }
                    profiles = new ArrayList<>(loaded);
                    return;
                }
            } catch (Exception error) {
                NfrUiEnhancements.LOGGER.warn("Failed to load action wheel config from {}, using defaults", path, error);
            }
        }
        profiles = new ArrayList<>();
        profiles.add(ActionWheelProfile.createDefault());
        save();
    }

    public static synchronized String snapshot() {
        return GSON.toJson(profiles(), PROFILE_LIST_TYPE);
    }

    public static synchronized void restore(String snapshot) {
        profiles = GSON.fromJson(snapshot, PROFILE_LIST_TYPE);
        save();
    }

    private static String savedProfiles;

    public static synchronized String lastSaved() {
        if (savedProfiles == null) savedProfiles = snapshot();
        return savedProfiles;
    }

    public static synchronized void save() {
        savedProfiles = snapshot();
        try {
            Path parent = configPath.getParent();
            if (parent != null) Files.createDirectories(parent);
            try (Writer writer = Files.newBufferedWriter(configPath, StandardCharsets.UTF_8)) {
                writer.write(savedProfiles);
            }
        } catch (IOException error) {
            NfrUiEnhancements.LOGGER.warn("Failed to save action wheel config to {}", configPath, error);
        }
    }

    public static synchronized List<ActionWheelProfile> profiles() {
        if (profiles.isEmpty()) {
            profiles.add(ActionWheelProfile.createDefault());
        }
        return Collections.unmodifiableList(profiles);
    }

    public static synchronized ActionWheelProfile addProfile(String name) {
        ActionWheelProfile created = new ActionWheelProfile();
        created.id = "wheel_" + (profiles.size() + 1) + "_" + (System.currentTimeMillis() % 10000);
        created.name = name == null || name.trim().isEmpty() ? ("Wheel " + (profiles.size() + 1)) : name.trim();
        created.triggerKeyCode = 0;
        created.triggerModifier = "NONE";
        created.ensureSlotCount();
        profiles.add(created);
        save();
        return created;
    }

    public static synchronized boolean removeProfile(ActionWheelProfile target) {
        if (profiles.size() <= 1) return false;
        boolean removed = profiles.remove(target);
        if (removed) save();
        return removed;
    }

    public static synchronized ActionWheelProfile findById(String id) {
        if (id == null || id.isEmpty()) return null;
        for (ActionWheelProfile profile : profiles) {
            if (id.equals(profile.id)) return profile;
        }
        return null;
    }

    /**
     * Resolves a sector index [0, slotCount) from a 2D offset relative to the wheel center.
     * Sector 0 is centered at the top (12 o'clock) and proceeds clockwise.
     *
     * @return sector index, or -1 if within the deadzone radius
     */
    public static int resolveSector(float dx, float dy, float deadzone, int slotCount) {
        if (slotCount <= 0) return -1;
        double distance = Math.hypot(dx, dy);
        if (distance < deadzone) return -1;
        // Screen coordinates: +X right, +Y down. Angle 0 at 12 o'clock (0, -1), clockwise.
        double angle = Math.atan2(dx, -dy);
        if (angle < 0.0) angle += Math.PI * 2.0;
        double sectorSpan = (Math.PI * 2.0) / slotCount;
        int index = (int) Math.floor((angle + sectorSpan * 0.5) / sectorSpan) % slotCount;
        return index < 0 ? index + slotCount : index;
    }
}
