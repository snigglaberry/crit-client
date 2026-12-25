package dev.crit.client.modules;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.crit.client.ui.ButtonTheme;
import dev.crit.client.ui.ColorPickerScreen;
import dev.crit.client.ui.Ui;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.commands.arguments.ParticleArgument;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.phys.Vec3;

/** Shared particle editor and bounded emitter. Each module owns its settings and live particles. */
public abstract class ParticleEffectsModule extends Module {
    public enum Mode { FIREWORKS, PARTICLE }

    public static final int MAX_COLORS = 16;
    public static final int MAX_AMOUNT = 128;
    private static final int BURST_INTERVAL = 4;
    private static final int MAX_EFFECTS = 8;
    private static final int MAX_PARTICLES_PER_TICK = 256;
    private static final int MAX_LIVE_PARTICLES = 2048;
    private static final List<Integer> DEFAULT_COLORS = List.of(0xFF5555, 0xFFCC55, 0xFFFFFF);

    private Mode mode = Mode.FIREWORKS;
    private List<Integer> colors = DEFAULT_COLORS;
    private String particleId = "minecraft:totem_of_undying";
    private String particleOptions = "";
    private final int maxDuration;
    private final boolean singleBurst;
    private int amount;
    private int durationTicks;
    private ClientLevel level;
    private final ArrayDeque<Burst> bursts = new ArrayDeque<>();
    private final ArrayDeque<LiveParticle> particles = new ArrayDeque<>();
    private long ticks;
    private ParticleOptions resolvedParticle;
    private boolean particleResolved;
    private String particleError = "";

    protected ParticleEffectsModule(String id, String name, String desc, int amount, int durationTicks,
                                    int maxDuration, boolean singleBurst) {
        super(id, name, desc, false);
        this.amount = amount;
        this.durationTicks = durationTicks;
        this.maxDuration = maxDuration;
        this.singleBurst = singleBurst;
    }

    public Mode mode() { return mode; }
    public void mode(Mode value) { mode = Objects.requireNonNull(value); Modules.save(); }

    public List<Integer> colors() { return colors; }
    public void colors(List<Integer> values) {
        if (values == null || values.isEmpty() || values.size() > MAX_COLORS)
            throw new IllegalArgumentException("Choose between 1 and " + MAX_COLORS + " colors.");
        colors = values.stream().map(value -> Objects.requireNonNull(value) & 0xFFFFFF).toList();
        Modules.save();
    }

    public String particleId() { return particleId; }
    public String particleOptions() { return particleOptions; }
    public String particleError() { return particleError; }

    /** Options use the SNBT compound accepted by Minecraft's /particle command. */
    public void particle(String id, String options) {
        ParticleOptions parsed = parseParticle(id, options);
        particleId = BuiltInRegistries.PARTICLE_TYPE.getKey(parsed.getType()).toString();
        particleOptions = options == null ? "" : options.trim();
        resolvedParticle = parsed;
        particleResolved = true;
        particleError = "";
        Modules.save();
    }

    public int amount() { return amount; }
    public void amount(int value) { amount = Math.clamp(value, 1, MAX_AMOUNT); Modules.save(); }

    public int durationTicks() { return durationTicks; }
    public void durationTicks(int value) {
        durationTicks = Math.clamp(value, 1, maxDuration);
        Modules.save();
    }

    public static List<String> particleIds() {
        return BuiltInRegistries.PARTICLE_TYPE.keySet().stream().map(Identifier::toString).sorted().toList();
    }

    public void openSettings(Screen parent) {
        Minecraft.getInstance().setScreenAndShow(new SettingsScreen(parent, this));
    }

    @Override
    public void onEnable() {
        reset();
        updateLevel(Minecraft.getInstance());
    }

    @Override
    public void onDisable() { reset(); }

    private void reset() {
        for (LiveParticle live : particles) live.particle.remove();
        particles.clear();
        bursts.clear();
        ticks = 0;
        level = null;
        levelChanged(null);
        resolvedParticle = null;
        particleResolved = false;
        particleError = "";
    }

    protected final void updateLevel(Minecraft mc) {
        if (level == mc.level) return;
        reset();
        level = mc.level;
        if (level != null) levelChanged(level);
    }

    protected void levelChanged(ClientLevel level) {}
    protected void collectEffects(ClientLevel level) {}

    protected final void start(Vec3 position) {
        if (bursts.size() == MAX_EFFECTS) bursts.removeFirst();
        bursts.addLast(new Burst(position, durationTicks));
    }

    @Override
    public void tick(Minecraft mc) {
        if (!enabled()) {
            if (level != null || !particles.isEmpty()) reset();
            return;
        }
        updateLevel(mc);
        if (level == null || mc.player == null) {
            reset();
            return;
        }
        collectEffects(level);
        if (mc.isPaused()) return;
        ticks++;
        particles.removeIf(live -> {
            // Some particle types implement their own tick and ignore setLifetime().
            if (ticks >= live.expires) live.particle.remove();
            return !live.particle.isAlive();
        });
        if (bursts.isEmpty()) return;
        int budget = MAX_PARTICLES_PER_TICK;
        int due = (int) bursts.stream().filter(burst -> burst.age % BURST_INTERVAL == 0).count();
        for (Burst burst : bursts) {
            if (burst.age % BURST_INTERVAL == 0) {
                int count = Math.min(amount, budget / due--);
                emit(mc, burst.position, count, singleBurst ? burst.duration : 40);
                budget -= count;
            }
            burst.age++;
        }
        bursts.removeIf(burst -> singleBurst || burst.age >= burst.duration);
    }

    private void emit(Minecraft mc, Vec3 position, int count, int lifetime) {
        ParticleOptions options = ParticleTypes.FIREWORK;
        if (mode == Mode.PARTICLE) {
            if (!particleResolved) {
                particleResolved = true;
                try {
                    resolvedParticle = parseParticle(particleId, particleOptions);
                    particleError = "";
                } catch (IllegalArgumentException e) {
                    particleError = e.getMessage();
                }
            }
            options = resolvedParticle;
            if (options == null) return;
        }
        var random = mc.particleEngine.getRandom();
        for (int i = 0; i < count; i++) {
            Particle particle = mc.particleEngine.createParticle(options,
                    position.x + (random.nextDouble() - 0.5) * 0.5,
                    position.y + (random.nextDouble() - 0.5) * 0.5,
                    position.z + (random.nextDouble() - 0.5) * 0.5,
                    random.nextGaussian() * 0.16, random.nextDouble() * 0.25,
                    random.nextGaussian() * 0.16);
            if (particle == null) continue;
            particle.setLifetime(Math.clamp(particle.getLifetime(), 1, lifetime));
            if (mode == Mode.FIREWORKS && particle instanceof SingleQuadParticle quad) {
                int rgb = colors.get(random.nextInt(colors.size()));
                quad.setColor(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f);
            }
            if (particles.size() == MAX_LIVE_PARTICLES) particles.removeFirst().particle.remove();
            particles.addLast(new LiveParticle(particle, ticks + lifetime));
        }
    }

    private static ParticleOptions parseParticle(String id, String options) {
        String name = id == null ? "" : id.trim();
        String data = options == null ? "" : options.trim();
        if (name.length() > 256 || data.length() > 8192)
            throw new IllegalArgumentException("Particle settings are too long.");
        Identifier key = Identifier.tryParse(name);
        if (key == null || !BuiltInRegistries.PARTICLE_TYPE.containsKey(key))
            throw new IllegalArgumentException("Unknown particle: " + name);
        Map<ResourceKey<? extends Registry<?>>, HolderLookup.RegistryLookup<?>> registries = new HashMap<>();
        BuiltInRegistries.REGISTRY.forEach(registry -> registries.put(registry.key(), registry));
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.level != null)
            mc.level.registryAccess().listRegistries().forEach(registry -> registries.put(registry.key(), registry));
        HolderLookup.Provider lookup = HolderLookup.Provider.create(registries.values().stream());
        StringReader reader = new StringReader(key + data);
        try {
            ParticleOptions parsed = ParticleArgument.readParticle(reader, lookup);
            reader.skipWhitespace();
            if (reader.canRead()) throw new IllegalArgumentException("Unexpected text after particle options.");
            return parsed;
        } catch (CommandSyntaxException | IllegalStateException e) {
            throw new IllegalArgumentException(e.getMessage(), e);
        }
    }

    @Override
    void read(JsonObject o) {
        super.read(o);
        reset();
        if (o == null) return;
        try {
            if (o.has("mode")) mode = Mode.valueOf(o.get("mode").getAsString());
            if (o.has("colors")) {
                List<Integer> loaded = new ArrayList<>();
                for (var value : o.getAsJsonArray("colors")) {
                    if (loaded.size() == MAX_COLORS) break;
                    loaded.add(value.getAsInt() & 0xFFFFFF);
                }
                if (!loaded.isEmpty()) colors = List.copyOf(loaded);
            }
            if (o.has("particleId")) particleId = o.get("particleId").getAsString();
            if (o.has("particleOptions")) particleOptions = o.get("particleOptions").getAsString();
            if (o.has("amount")) amount = Math.clamp(o.get("amount").getAsInt(), 1, MAX_AMOUNT);
            if (o.has("durationTicks")) durationTicks = Math.clamp(o.get("durationTicks").getAsInt(), 1, maxDuration);
        } catch (IllegalArgumentException | IllegalStateException ignored) {
            // Keep valid settings if a saved field is malformed.
        }
    }

    @Override
    JsonObject write() {
        JsonObject o = super.write();
        o.addProperty("mode", mode.name());
        JsonArray values = new JsonArray();
        for (int color : colors) values.add(color);
        o.add("colors", values);
        o.addProperty("particleId", particleId);
        o.addProperty("particleOptions", particleOptions);
        o.addProperty("amount", amount);
        o.addProperty("durationTicks", durationTicks);
        return o;
    }

    private record LiveParticle(Particle particle, long expires) {}

    private static final class Burst {
        final Vec3 position;
        final int duration;
        int age;

        Burst(Vec3 position, int duration) { this.position = position; this.duration = duration; }
    }

    public static final class SettingsScreen extends Screen {
        private final Screen parent;
        private final ParticleEffectsModule module;
        private Mode selectedMode;
        private String colorText;
        private String idText;
        private String optionsText;
        private String amountText;
        private String durationText;
        private String error = "";
        private int page;
        private int selectedColor;
        private int left;
        private int contentWidth;
        private int panelTop;
        private int panelHeight;
        private int bodyY;
        private int footerY;
        private final List<EditBox> fields = new ArrayList<>();
        private final List<Button> colorButtons = new ArrayList<>();

        public SettingsScreen(Screen parent, ParticleEffectsModule module) {
            super(Component.literal(module.name));
            this.parent = parent;
            this.module = module;
            selectedMode = module.mode();
            colorText = module.colors().stream().map(color -> String.format("#%06X", color))
                    .collect(java.util.stream.Collectors.joining(", "));
            idText = module.particleId();
            optionsText = module.particleOptions();
            amountText = Integer.toString(module.amount());
            durationText = Integer.toString(module.durationTicks());
        }

        @Override
        protected void init() {
            fields.clear();
            colorButtons.clear();
            contentWidth = Math.min(380, width - 40);
            left = (width - contentWidth) / 2;
            panelHeight = Math.min(236, height - 12);
            panelTop = (height - panelHeight) / 2;
            bodyY = panelTop + 54;
            footerY = panelTop + panelHeight - 28;
            int tabWidth = (contentWidth - 8) / 3;
            String[] tabs = { "General", "Fireworks", "Particle" };
            for (int i = 0; i < tabs.length; i++) {
                final int tab = i;
                Button button = button(tabs[i], left + i * (tabWidth + 4), panelTop + 24, tabWidth, () -> {
                    page = tab;
                    error = "";
                    rebuildWidgets();
                });
                button.active = page != i;
            }
            if (page == 0) {
                button(modeLabel(), left, bodyY, contentWidth, () -> {
                    selectedMode = selectedMode == Mode.FIREWORKS ? Mode.PARTICLE : Mode.FIREWORKS;
                    rebuildWidgets();
                });
                int half = (contentWidth - 8) / 2;
                field("Particles per burst", amountText, left, bodyY + 42, half, 6, value -> amountText = value);
                field("Duration in ticks", durationText, left + half + 8, bodyY + 42, half, 6, value -> durationText = value);
            } else if (page == 1) {
                field("RGB colors", colorText, left, bodyY + 12, contentWidth, 160, value -> {
                    colorText = value;
                    updateColorButtons();
                });
                int cell = (contentWidth - 12) / 4;
                colorButtons.add(button("Color", left, bodyY + 40, cell, () -> {
                    selectedColor = (selectedColor + 1) % parseColors().size();
                    rebuildWidgets();
                }));
                colorButtons.add(button("Pick", left + cell + 4, bodyY + 40, cell, this::pickColor));
                colorButtons.add(button("Add", left + (cell + 4) * 2, bodyY + 40, cell, () -> changeColors(true)));
                colorButtons.add(button("Remove", left + (cell + 4) * 3, bodyY + 40, cell, () -> changeColors(false)));
                updateColorButtons();
            } else {
                field("Particle ID", idText, left, bodyY + 12, contentWidth - 64, 256, value -> idText = value);
                button("Next", left + contentWidth - 60, bodyY + 12, 60, () -> {
                    List<String> ids = particleIds();
                    String query = idText.trim();
                    int index = ids.indexOf(query.contains(":") ? query : "minecraft:" + query);
                    if (index >= 0) idText = ids.get((index + 1) % ids.size());
                    else idText = ids.stream().filter(value -> value.contains(query)).findFirst().orElse(ids.getFirst());
                    rebuildWidgets();
                });
                field("Options (SNBT)", optionsText, left, bodyY + 46, contentWidth, 8192, value -> optionsText = value);
            }
            int half = (contentWidth - 4) / 2;
            button("Cancel", left, footerY, half, this::onClose);
            button("Save", left + half + 4, footerY, half, this::save);
        }

        private String modeLabel() { return "Mode: " + (selectedMode == Mode.FIREWORKS ? "Fireworks" : "Particle"); }

        private Button button(String label, int x, int y, int w, Runnable action) {
            Button button = Button.builder(Component.literal(label), widget -> action.run()).bounds(x, y, w, 20).build();
            ButtonTheme.style(button);
            return addRenderableWidget(button);
        }

        private EditBox field(String label, String value, int x, int y, int w, int maxLength,
                              java.util.function.Consumer<String> change) {
            EditBox box = new EditBox(Ui.font(font), x + 5, y + 5, w - 10, 10, Component.literal(label));
            box.setBordered(false);
            box.setTextColor(Ui.TEXT);
            box.setMaxLength(maxLength);
            box.setValue(value);
            box.setResponder(change);
            fields.add(box);
            return addRenderableWidget(box);
        }

        private List<Integer> parseColors() {
            List<Integer> values = new ArrayList<>();
            for (String value : colorText.split(",", -1)) {
                String hex = value.trim();
                if (!hex.matches("#?[0-9a-fA-F]{6}"))
                    throw new IllegalArgumentException("Use six hex digits per color, separated by commas.");
                values.add(Integer.parseInt(hex.startsWith("#") ? hex.substring(1) : hex, 16));
            }
            if (values.size() > MAX_COLORS)
                throw new IllegalArgumentException("Choose at most " + MAX_COLORS + " colors.");
            return values;
        }

        private void setColorText(List<Integer> values) {
            colorText = values.stream().map(color -> String.format("#%06X", color & 0xFFFFFF))
                    .collect(java.util.stream.Collectors.joining(", "));
        }

        private void updateColorButtons() {
            if (colorButtons.size() != 4) return;
            int count;
            try { count = parseColors().size(); }
            catch (IllegalArgumentException ignored) { count = 0; }
            selectedColor = Math.clamp(selectedColor, 0, Math.max(0, count - 1));
            colorButtons.get(0).setMessage(Component.literal(count == 0 ? "Color" : "Color " + (selectedColor + 1) + "/" + count));
            colorButtons.get(0).active = count > 1;
            colorButtons.get(1).active = count > 0;
            colorButtons.get(2).active = count > 0 && count < MAX_COLORS;
            colorButtons.get(3).active = count > 1;
        }

        private void changeColors(boolean add) {
            List<Integer> values = parseColors();
            if (add) {
                values.add(0xFFFFFF);
                selectedColor = values.size() - 1;
            } else {
                values.remove(selectedColor);
                selectedColor = Math.min(selectedColor, values.size() - 1);
            }
            setColorText(values);
            rebuildWidgets();
        }

        private void pickColor() {
            List<Integer> values = parseColors();
            int index = selectedColor;
            minecraft.setScreenAndShow(new PickerScreen(this, "Firework color " + (index + 1), values.get(index), rgb -> {
                values.set(index, rgb & 0xFFFFFF);
                setColorText(values);
            }));
        }

        private void save() {
            int errorPage = 0;
            try {
                int count = Integer.parseInt(amountText.trim());
                int ticks = Integer.parseInt(durationText.trim());
                if (count < 1 || count > MAX_AMOUNT)
                    throw new IllegalArgumentException("Particles per burst must be 1 to " + MAX_AMOUNT + ".");
                if (ticks < 1 || ticks > module.maxDuration)
                    throw new IllegalArgumentException("Duration must be 1 to " + module.maxDuration + " ticks.");
                errorPage = 1;
                List<Integer> parsedColors = parseColors();
                errorPage = 2;
                boolean particleChanged = !idText.equals(module.particleId()) || !optionsText.equals(module.particleOptions());
                if (selectedMode == Mode.PARTICLE || particleChanged) parseParticle(idText, optionsText);
                module.colors(parsedColors);
                if (selectedMode == Mode.PARTICLE || particleChanged) module.particle(idText, optionsText);
                module.amount(count);
                module.durationTicks(ticks);
                module.mode(selectedMode);
                onClose();
            } catch (NumberFormatException e) {
                error = "Amount and duration must be whole numbers.";
                page = 0;
                rebuildWidgets();
            } catch (IllegalArgumentException e) {
                error = e.getMessage();
                page = errorPage;
                rebuildWidgets();
            }
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
            Font textFont = Ui.font(font);
            g.fill(0, 0, width, height, Ui.BACKDROP);
            Ui.panel(g, left - 12, panelTop, contentWidth + 24, panelHeight, Ui.HEADER, Ui.PANEL, Ui.EDGE_LIGHT);
            g.centeredText(textFont, Ui.heading(title.getString()), width / 2, panelTop + 8, Ui.TEXT);
            for (EditBox box : fields) {
                box.setTextColor(Ui.TEXT);
                Ui.box(g, box.getX() - 5, box.getY() - 5, box.getWidth() + 10, 20,
                        Ui.FIELD, box.isFocused() ? Ui.ACCENT : Ui.EDGE_LIGHT);
            }
            if (page == 0) {
                int half = (contentWidth - 8) / 2;
                label(g, "Amount (1-" + MAX_AMOUNT + ")", left, bodyY + 30, half);
                label(g, "Ticks (1-" + module.maxDuration + ")", left + half + 8, bodyY + 30, half);
            } else if (page == 1) {
                label(g, "RGB colors (#RRGGBB, separated by commas)", left, bodyY, contentWidth);
            } else {
                label(g, "Particle ID", left, bodyY, contentWidth);
                label(g, "Options (SNBT)", left, bodyY + 34, contentWidth);
            }
            int statusY = bodyY + 70;
            int statusLines = Math.max(0, (footerY - 4 - statusY) / 10);
            String message = !error.isEmpty() ? "Error: " + error : switch (page) {
                case 0 -> module.singleBurst ? "One burst per hit. Each tick adds 0.05 seconds of particle life."
                        : "20 ticks = 1 second. Bursts repeat every 4 ticks.";
                case 1 -> "Select a color number, then Pick to edit it.";
                default -> "Type a registry ID or use Next. Simple particles need no options.";
            };
            var lines = textFont.split(Component.literal(message), contentWidth);
            for (int i = 0; i < Math.min(lines.size(), statusLines); i++) {
                g.text(textFont, lines.get(i), left, statusY + i * 10, Ui.TEXT, false);
            }
            super.extractRenderState(g, mx, my, partialTick);
        }

        private void label(GuiGraphicsExtractor g, String text, int x, int y, int maxWidth) {
            Font textFont = Ui.font(font);
            g.text(textFont, Ui.trim(textFont, text, maxWidth), x, y, Ui.TEXT, false);
        }

        @Override
        public void onClose() { minecraft.setScreenAndShow(parent); }

    }

    private static final class PickerScreen extends ColorPickerScreen {
        private float scale;

        PickerScreen(Screen parent, String heading, int color, java.util.function.IntConsumer change) {
            super(parent, heading, color, change);
        }

        @Override
        protected void init() {
            scale = Math.min(1f, Math.min(width / 332f, height / 262f));
            int actualWidth = width, actualHeight = height;
            width = (int) (width / scale);
            height = (int) (height / scale);
            super.init();
            width = actualWidth;
            height = actualHeight;
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
            int actualWidth = width, actualHeight = height;
            width = (int) (width / scale);
            height = (int) (height / scale);
            g.pose().pushMatrix().scale(scale);
            super.extractRenderState(g, (int) (mx / scale), (int) (my / scale), partialTick);
            g.pose().popMatrix();
            width = actualWidth;
            height = actualHeight;
        }

        private MouseButtonEvent unscale(MouseButtonEvent event) {
            return new MouseButtonEvent(event.x() / scale, event.y() / scale, event.buttonInfo());
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            return super.mouseClicked(unscale(event), doubleClick);
        }

        @Override
        public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
            return super.mouseDragged(unscale(event), dx / scale, dy / scale);
        }

        @Override
        public boolean mouseReleased(MouseButtonEvent event) { return super.mouseReleased(unscale(event)); }
    }
}
