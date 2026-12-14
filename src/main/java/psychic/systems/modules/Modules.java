/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.systems.modules;

import com.mojang.datafixers.util.Pair;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import psychic.Psychic;
import psychic.events.game.GameJoinedEvent;
import psychic.events.game.GameLeftEvent;
import psychic.events.game.OpenScreenEvent;
import psychic.events.meteor.ActiveModulesChangedEvent;
import psychic.events.meteor.KeyInputEvent;
import psychic.events.meteor.ModuleBindChangedEvent;
import psychic.events.meteor.MouseClickEvent;
import psychic.pathing.BaritoneUtils;
import psychic.settings.Setting;
import psychic.settings.SettingGroup;
import psychic.systems.System;
import psychic.systems.Systems;
import psychic.systems.config.Config;
import psychic.systems.modules.combat.*;
import psychic.systems.modules.misc.*;
import psychic.systems.modules.misc.swarm.Swarm;
import psychic.systems.modules.movement.*;
import psychic.systems.modules.movement.elytrafly.ElytraFly;
import psychic.systems.modules.movement.speed.Speed;
import psychic.systems.modules.player.*;
import psychic.systems.modules.render.*;
import psychic.systems.modules.render.blockesp.BlockESP;
import psychic.systems.modules.render.marker.Marker;
import psychic.systems.modules.world.*;
import psychic.systems.modules.world.Timer;
import psychic.utils.Utils;
import psychic.utils.misc.Keybind;
import psychic.utils.misc.ValueComparableMap;
import psychic.utils.misc.input.Input;
import psychic.utils.misc.input.KeyAction;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;

import java.io.File;
import java.util.*;

import static psychic.Psychic.mc;

public class Modules extends System<Modules> {
    private static Modules INSTANCE;
    private static final List<Category> CATEGORIES = new ArrayList<>();

    private final Map<Class<? extends Module>, Module> moduleInstances = new Reference2ReferenceOpenHashMap<>();
    private final Map<String, Module> modulesByName = new Object2ObjectOpenHashMap<>();
    private final Map<Category, List<Module>> groups = new Reference2ReferenceOpenHashMap<>();

    private final Set<Module> active = new ReferenceOpenHashSet<>();
    private @Nullable Module moduleToBind;
    private boolean awaitingKeyRelease = false;

    public Modules() {
        super("modules");
        INSTANCE = this;
    }

    public static Modules get() {
        return INSTANCE != null ? INSTANCE : Systems.get(Modules.class);
    }

    @Override
    public void init() {
        initCombat();
        initPlayer();
        initMovement();
        initRender();
        initWorld();
        initMisc();
    }

    @Override
    public void load(File folder) {
        for (Module module : getAll()) {
            for (SettingGroup group : module.settings) {
                for (Setting<?> setting : group) setting.reset();
            }
        }

        super.load(folder);
    }

    public void sortModules() {
        for (List<Module> modules : groups.values()) {
            modules.sort(Comparator.comparing(o -> o.title));
        }
    }

    public static void registerCategory(Category category) {
        if (!Categories.REGISTERING)
            throw new RuntimeException("Modules.registerCategory - Cannot register category outside of onRegisterCategories callback.");

        CATEGORIES.add(category);
    }

    public static Iterable<Category> loopCategories() {
        return CATEGORIES;
    }

    @SuppressWarnings("unchecked")
    @Nullable
    public <T extends Module> T get(Class<T> klass) {
        return (T) moduleInstances.get(klass);
    }

    @SuppressWarnings("unused")
    public <T extends Module> Optional<T> getOptional(Class<T> klass) {
        return Optional.ofNullable(get(klass));
    }

    @Nullable
    public Module get(String name) {
        if (name == null) return null;
        return modulesByName.get(name.toLowerCase(Locale.ROOT));
    }

    public boolean isActive(Class<? extends Module> klass) {
        Module module = get(klass);
        return module != null && module.isActive();
    }

    public List<Module> getGroup(Category category) {
        return groups.computeIfAbsent(category, _ -> new ArrayList<>());
    }

    public Collection<Module> getAll() {
        return moduleInstances.values();
    }


    public int getCount() {
        return moduleInstances.size();
    }

    public Collection<Module> getActive() {
        return active;
    }

    public List<Pair<Module, String>> searchTitles(String text) {
        Object2IntMap<Pair<Module, String>> modules = new Object2IntOpenHashMap<>();

        for (Module module : this.moduleInstances.values()) {
            String title = module.title;
            int score = Utils.searchLevenshteinDefault(title, text, false);

            if (Config.get().moduleAliases.get()) {
                for (String alias : module.aliases) {
                    int aliasScore = Utils.searchLevenshteinDefault(alias, text, false);
                    if (aliasScore < score) {
                        title = module.title + " (" + alias + ")";
                        score = aliasScore;
                    }
                }
            }

            modules.put(Pair.of(module, title), score);
        }

        List<Pair<Module, String>> l = new ArrayList<>(modules.keySet());
        l.sort(Comparator.comparingInt(modules::getInt));

        return l;
    }

    public Set<Module> searchSettingTitles(String text) {
        Map<Module, Integer> modules = new ValueComparableMap<>(Comparator.naturalOrder());

        for (Module module : this.moduleInstances.values()) {
            int lowest = Integer.MAX_VALUE;
            for (SettingGroup sg : module.settings) {
                for (Setting<?> setting : sg) {
                    int score = Utils.searchLevenshteinDefault(setting.title, text, false);
                    if (score < lowest) lowest = score;
                }
            }
            modules.put(module, modules.getOrDefault(module, 0) + lowest);
        }

        return modules.keySet();
    }

    void addActive(Module module) {
        synchronized (active) {
            if (active.add(module)) {
                Psychic.EVENT_BUS.post(ActiveModulesChangedEvent.get());
            }
        }
    }

    void removeActive(Module module) {
        synchronized (active) {
            if (active.remove(module)) {
                Psychic.EVENT_BUS.post(ActiveModulesChangedEvent.get());
            }
        }
    }

    // Binding

    public void setModuleToBind(@Nullable Module moduleToBind) {
        this.moduleToBind = moduleToBind;
    }

    /***
     * @see psychic.commands.commands.BindCommand
     * For ensuring we don't instantly bind the module to the enter key.
     */
    public void awaitKeyRelease() {
        this.awaitingKeyRelease = true;
    }

    public boolean isBinding() {
        return moduleToBind != null;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onKeyBinding(KeyInputEvent event) {
        if (event.action == KeyAction.Release && onBinding(true, event.key(), event.modifiers())) event.cancel();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onButtonBinding(MouseClickEvent event) {
        if (event.action == KeyAction.Release && onBinding(false, event.button(), 0)) event.cancel();
    }

    private boolean onBinding(boolean isKey, int value, int modifiers) {
        if (!isBinding()) return false;

        if (awaitingKeyRelease) {
            if (!isKey || (value != InputConstants.KEY_RETURN && value != InputConstants.KEY_NUMPADENTER)) return false;

            awaitingKeyRelease = false;
            return false;
        }

        if (moduleToBind.keybind.canBindTo(isKey, value, modifiers)) {
            moduleToBind.keybind.set(isKey, value, modifiers);
            moduleToBind.info("Bound to (highlight)%s(default).", moduleToBind.keybind);
        } else if (value == InputConstants.KEY_ESCAPE) {
            moduleToBind.keybind.set(Keybind.none());
            moduleToBind.info("Removed bind.");
        } else return false;

        Psychic.EVENT_BUS.post(ModuleBindChangedEvent.get(moduleToBind));
        moduleToBind = null;

        return true;
    }

    @EventHandler(priority = EventPriority.HIGH)
    private void onKey(KeyInputEvent event) {
        if (event.action == KeyAction.Repeat) return;
        onAction(true, event.key(), event.modifiers(), event.action == KeyAction.Press);
    }

    @EventHandler(priority = EventPriority.HIGH)
    private void onMouseClick(MouseClickEvent event) {
        if (event.action == KeyAction.Repeat) return;
        onAction(false, event.button(), 0, event.action == KeyAction.Press);
    }

    private void onAction(boolean isKey, int value, int modifiers, boolean isPress) {
        if (mc.gui.screen() != null || Input.isKeyPressed(InputConstants.KEY_F3)) return;

        // A bind with modifiers takes precedence over one without, so pressing Ctrl + G does not
        // also toggle a module bound to plain G.
        boolean modifierBindMatched = false;

        for (Module module : moduleInstances.values()) {
            if (module.keybind.hasMods() && module.keybind.matches(isKey, value, modifiers)) {
                modifierBindMatched = true;
                break;
            }
        }

        for (Module module : moduleInstances.values()) {
            if (modifierBindMatched && !module.keybind.hasMods()) continue;

            if (module.keybind.matches(isKey, value, modifiers) && (isPress || (module.toggleOnBindRelease && module.isActive()))) {
                module.toggle();
                module.sendToggledMsg();
            }
        }
    }

    // End of binding

    @EventHandler(priority = EventPriority.HIGHEST + 1)
    private void onOpenScreen(OpenScreenEvent event) {
        if (!Utils.canUpdate()) return;

        List<Module> snapshot;
        synchronized (active) {
            if (active.isEmpty()) return;
            snapshot = new ArrayList<>(active);
        }

        for (Module module : snapshot) {
            if (module.toggleOnBindRelease && module.isActive()) {
                module.toggle();
                module.sendToggledMsg();
            }
        }
    }

    @EventHandler
    private void onGameJoined(GameJoinedEvent event) {
        List<Module> snapshot;
        synchronized (active) {
            if (active.isEmpty()) return;
            snapshot = new ArrayList<>(active);
        }

        for (Module module : snapshot) {
            if (module.isActive() && !module.runInMainMenu) {
                if (module.autoSubscribe) Psychic.EVENT_BUS.subscribe(module);
                module.onActivate();
            }
        }
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        List<Module> snapshot;
        synchronized (active) {
            if (active.isEmpty()) return;
            snapshot = new ArrayList<>(active);
        }

        for (Module module : snapshot) {
            if (module.isActive() && !module.runInMainMenu) {
                if (module.autoSubscribe) Psychic.EVENT_BUS.unsubscribe(module);
                module.onDeactivate();
            }
        }
    }

    public void disableAll() {
        List<Module> snapshot;
        synchronized (active) {
            if (active.isEmpty()) return;
            snapshot = new ArrayList<>(active);
        }

        for (Module module : snapshot) {
            module.disable();
        }
    }

    @Override
    public CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();

        ListTag modulesTag = new ListTag();
        for (Module module : getAll()) {
            CompoundTag moduleTag = module.toTag();
            if (moduleTag != null) modulesTag.add(moduleTag);
        }
        tag.put("modules", modulesTag);

        return tag;
    }

    @Override
    public Modules fromTag(CompoundTag tag) {
        disableAll();

        ListTag modulesTag = tag.getListOrEmpty("modules");
        for (Tag moduleTagI : modulesTag) {
            CompoundTag moduleTag = (CompoundTag) moduleTagI;
            Module module = get(moduleTag.getStringOr("name", ""));
            if (module != null) module.fromTag(moduleTag);
        }

        return this;
    }

    // INIT MODULES

    public void add(Module module) {
        // Check if the module's category is registered
        if (!CATEGORIES.contains(module.category)) {
            throw new RuntimeException("Modules.addModule - Module's category was not registered.");
        }

        // Remove the previous module with the same name
        String key = module.name.toLowerCase(Locale.ROOT);
        Module existing = modulesByName.put(key, module);
        if (existing != null) {
            moduleInstances.remove(existing.getClass());
            existing.settings.unregisterColorSettings();
            getGroup(existing.category).remove(existing);
        }

        // Add the module
        moduleInstances.put(module.getClass(), module);
        getGroup(module.category).add(module);

        // Register color settings for the module
        module.settings.registerColorSettings(module);
    }

    private void initCombat() {
        add(new AimAssist());
        add(new AnchorAura());
        add(new AntiAnvil());
        add(new AntiBed());
        add(new AntiBot());
        add(new ArrowDodge());
        add(new AttributeSwap());
        add(new AutoAnvil());
        add(new AutoAnchor());
        add(new AutoArmor());
        add(new AutoBuff());
        add(new AutoCity());
        add(new AutoEXP());
        add(new AutoLog());
        add(new AutoMine());
        add(new AutoTotem());
        add(new AutoTrap());
        add(new AutoWeapon());
        add(new AutoWeb());
        add(new BedAura());
        add(new BowAimbot());
        add(new BowPop());
        add(new BowSpam());
        add(new Burrow());
        add(new Criticals());
        add(new CrystalAura());
        add(new Hitboxes());
        add(new HoleFiller());
        add(new KillAura());
        add(new MoreKnockback());
        add(new Offhand());
        add(new PushCrystal());
        add(new Quiver());
        add(new SelfAnvil());
        add(new SelfTrap());
        add(new SelfWeb());
        add(new ShieldBypass());
        add(new Surround());
        add(new TargetStrafe());
        add(new Teams());
        add(new TriggerBot());
    }

    private void initPlayer() {
        add(new AirPlace());
        add(new AntiAFK());
        add(new AntiHunger());
        add(new AutoEat());
        add(new AutoExtinguish());
        add(new AutoClicker());
        add(new AutoFish());
        add(new AutoGap());
        add(new AutoMend());
        add(new AutoReplenish());
        add(new AutoRespawn());
        add(new AutoTool());
        add(new BreakDelay());
        add(new ChestSwap());
        add(new DurabilityAlert());
        add(new EXPThrower());
        add(new FakePlayer());
        add(new FastUse());
        add(new GhostHand());
        add(new InstantRebreak());
        add(new LiquidInteract());
        add(new MiddleClickExtra());
        add(new Multitask());
        add(new NameProtect());
        add(new NoInteract());
        add(new NoJumpDelay());
        add(new NoMiningTrace());
        add(new NoRotate());
        add(new NoStatusEffects());
        add(new PearlBlockThrow());
        add(new Portals());
        add(new PotionSaver());
        add(new Reach());
        add(new Rotation());
        add(new SpeedMine());
        add(new ToolSaver());
    }

    private void initMovement() {
        add(new AirJump());
        add(new Anchor());
        add(new AntiVoid());
        add(new AntiWeb());
        add(new AutoJump());
        add(new AutoWalk());
        add(new AutoWasp());
        add(new Blink());
        add(new BoatFly());
        add(new ClickTP());
        add(new ElytraBoost());
        add(new ElytraFly());
        add(new EntityControl());
        add(new EntitySpeed());
        add(new FastClimb());
        add(new Flight());
        add(new FlightAntikick());
        add(new Freeze());
        add(new GUIMove());
        add(new HighJump());
        add(new HoleSnap());
        add(new Jesus());
        add(new LongJump());
        add(new NoFall());
        add(new NoSlow());
        add(new Parkour());
        add(new ReverseStep());
        add(new SafeWalk());
        add(new Scaffold());
        add(new Slippy());
        add(new Sneak());
        add(new Speed());
        add(new Spider());
        add(new Sprint());
        add(new Step());
        add(new TickShift());
        add(new TridentBoost());
        add(new Velocity());
    }

    private void initRender() {
        add(new BetterTab());
        add(new BetterTooltips());
        add(new BlockESP());
        add(new BlockSelection());
        add(new Blur());
        add(new BossStack());
        add(new Breadcrumbs());
        add(new BreakESP());
        add(new BreakIndicators());
        add(new CameraTweaks());
        add(new CaveDisturbanceDetector());
        add(new Chams());
        add(new CityESP());
        add(new DamageTint());
        add(new EntityOwner());
        add(new ESP());
        add(new EyeFinder());
        add(new Freecam());
        add(new FreeLook());
        add(new Fullbright());
        add(new HandView());
        add(new HitParticles());
        add(new HoleESP());
        add(new ItemPhysics());
        add(new ItemHighlight());
        add(new JumpCircle());
        add(new KillEffect());
        add(new LightOverlay());
        add(new LogoutSpots());
        add(new Marker());
        add(new MobGearESP());
        add(new Nametags());
        add(new NoRender());
        add(new PlaceRender());
        add(new PopChams());
        add(new SkeletonESP());
        add(new SoundESP());
        add(new StorageESP());
        add(new TimeChanger());
        add(new Tracers());
        add(new Trail());
        add(new Trajectories());
        add(new TunnelESP());
        add(new VoidESP());
        add(new WallHack());
        add(new WeatherChanger());
        add(new Xray());
        add(new Zoom());
    }

    private void initWorld() {
        add(new ActivatedSpawnerDetector());
        add(new Ambience());
        add(new AutoBreed());
        add(new AutoBrewer());
        add(new AutoFarm());
        add(new AutoMount());
        add(new AutoNametag());
        add(new AutoShearer());
        add(new AutoSign());
        add(new AutoSmelter());
        add(new BaseFinder());
        add(new BuildHeight());
        add(new Collisions());
        add(new EChestFarmer());
        add(new EndermanLook());
        add(new Flamethrower());
        add(new GhostBlockFixer());
        add(new HighwayBuilder());
        add(new LiquidFiller());
        add(new NewerNewChunks());
        add(new NoGhostBlocks());
        add(new Nuker());
        add(new PacketMine());
        add(new SafeMine());
        add(new StashFinder());
        add(new SpawnProofer());
        add(new Timer());
        add(new VeinMiner());

        if (BaritoneUtils.IS_AVAILABLE) {
            add(new Excavator());
            add(new InfinityMiner());
        }
    }

    private void initMisc() {
        add(new AntiPacketKick());
        add(new AutoEZ());
        add(new AutoLeave());
        add(new AutoReconnect());
        add(new AutoTpAccept());
        add(new BetterBeacons());
        add(new BetterChat());
        add(new BookBot());
        add(new ChestStealer());
        add(new CoordinateProtector());
        add(new DiscordPresence());
        add(new GamemodeNotifier());
        add(new InventoryTweaks());
        add(new MessageAura());
        add(new Notebot());
        add(new Notifier());
        add(new PacketCanceller());
        add(new PacketLogger());
        add(new PlayerAlarms());
        add(new ServerSpoof());
        add(new SoundBlocker());
        add(new Spam());
        add(new Swarm());
    }
}
