/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic;

import psychic.commands.Commands;
import psychic.events.game.OpenScreenEvent;
import psychic.events.meteor.KeyInputEvent;
import psychic.events.meteor.MouseClickEvent;
import psychic.events.world.TickEvent;
import psychic.gui.GuiThemes;
import psychic.gui.WidgetScreen;
import psychic.gui.renderer.GuiRenderer;
import psychic.gui.tabs.Tabs;
import psychic.pathing.PathManagers;
import psychic.renderer.Fonts;
import psychic.renderer.FullScreenRenderer;
import psychic.renderer.Renderer2D;
import psychic.systems.Systems;
import psychic.systems.config.Config;
import psychic.systems.hud.screens.AddHudElementScreen;
import psychic.systems.hud.screens.HudEditorScreen;
import psychic.systems.hud.screens.HudElementScreen;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Modules;
import psychic.systems.modules.misc.DiscordPresence;
import psychic.utils.Utils;
import psychic.utils.entity.CombatTracker;
import psychic.utils.misc.CPSUtils;
import psychic.utils.misc.FakeClientPlayer;
import psychic.utils.misc.MeteorStarscript;
import psychic.utils.misc.Names;
import psychic.utils.misc.Version;
import psychic.utils.misc.input.KeyAction;
import psychic.utils.misc.input.KeyBinds;
import psychic.utils.network.MeteorExecutor;
import psychic.utils.player.ChatUtils;
import psychic.utils.player.EChestMemory;
import psychic.utils.player.Rotations;
import psychic.utils.render.NotificationManager;
import psychic.utils.render.PlayerHeadUtils;
import psychic.utils.render.RenderUtils;
import psychic.utils.render.color.Color;
import psychic.utils.render.color.RainbowColors;
import psychic.utils.render.postprocess.ChamsShader;
import psychic.utils.render.postprocess.PostProcessShaders;
import psychic.utils.world.BlockIterator;
import psychic.utils.world.BlockUtils;
import psychic.utils.world.BreakManager;
import meteordevelopment.orbit.EventBus;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import meteordevelopment.orbit.IEventBus;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.MixinEnvironment;

import java.io.File;
import java.lang.invoke.MethodHandles;

public class Psychic implements ClientModInitializer {
    public static final String MOD_ID = "psychic";
    public static final ModMetadata MOD_META;
    public static final String NAME;
    public static final Version VERSION;
    public static final String BUILD_NUMBER;

    public static Psychic INSTANCE;
    public static final Color COLOR = new Color(255, 255, 255);

    public static Minecraft mc;
    public static final IEventBus EVENT_BUS = new EventBus();
    public static final File FOLDER = FabricLoader.getInstance().getGameDir().resolve(MOD_ID).toFile();
    public static final Logger LOG;

    static {
        MOD_META = FabricLoader.getInstance().getModContainer(MOD_ID).orElseThrow().getMetadata();

        NAME = MOD_META.getName();
        LOG = LoggerFactory.getLogger(NAME);

        String versionString = MOD_META.getVersion().getFriendlyString();
        if (versionString.contains("-")) versionString = versionString.split("-")[0];
        // When building and running through IntelliJ and not Gradle it doesn't replace the version so just use a dummy
        if (versionString.equals("${version}")) versionString = "0.0.0";

        VERSION = new Version(versionString);
        BUILD_NUMBER = MOD_META.getCustomValue(Psychic.MOD_ID + ":build_number").getAsString();
        if (MOD_META.containsCustomValue(Psychic.MOD_ID + ":color")) {
            COLOR.parse(MOD_META.getCustomValue(Psychic.MOD_ID + ":color").getAsString());
        }
    }

    @Override
    public void onInitializeClient() {
        if (INSTANCE == null) {
            INSTANCE = this;
            return;
        }

        // Global minecraft client accessor
        mc = Minecraft.getInstance();

        if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
            LOG.info("Force loading mixins");
            MixinEnvironment.getCurrentEnvironment().audit();
        }

        LOG.info("Initializing {}", NAME);

        // Pre-load
        if (!FOLDER.exists()) {
            FOLDER.getParentFile().mkdirs();
            FOLDER.mkdir();
            Systems.addPreLoadTask(() -> Modules.get().get(DiscordPresence.class).enable());
        }

        // Register event handlers
        EVENT_BUS.registerLambdaFactory("psychic", (lookupInMethod, klass) -> (MethodHandles.Lookup) lookupInMethod.invoke(null, klass, MethodHandles.lookup()));

        // Pre init
        preInit();

        // Register module categories
        Categories.init();

        // Load systems
        Systems.init();

        // Subscribe after systems are loaded
        EVENT_BUS.subscribe(this);

        // Sort modules
        Modules.get().sortModules();

        // Load configs
        Systems.load();

        // Post init
        postInit();

        // Save on shutdown
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            Systems.save();
            GuiThemes.save();
        }));
    }

    private void preInit() {
        PathManagers.init();
        MeteorExecutor.init();
        Utils.init();
        Names.init();
        CombatTracker.init();
        NotificationManager.init();
        CPSUtils.init();
        FakeClientPlayer.init();
        EChestMemory.init();
        Rotations.init();
        BlockIterator.init();
        BlockUtils.init();
        BreakManager.init();
        MeteorStarscript.init();
        FullScreenRenderer.init();
        Renderer2D.init();
        Fonts.refresh();
        PostProcessShaders.init();
        GuiThemes.init();
        Tabs.init();
    }

    private void postInit() {
        Commands.init();
        PlayerHeadUtils.init();
        ChamsShader.load();
        RainbowColors.init();
        RenderUtils.init();
        ChatUtils.init();
        GuiThemes.postInit();
        GuiRenderer.init();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.gui.screen() == null && mc.gui.overlay() == null && KeyBinds.OPEN_COMMANDS.consumeClick()) {
            mc.gui.setScreen(new ChatScreen(Config.get().prefix.get(), true));
        }
    }

    @EventHandler
    private void onKey(KeyInputEvent event) {
        if (event.action == KeyAction.Press && KeyBinds.OPEN_GUI.matches(event.input)) {
            toggleGui();
        }
    }

    @EventHandler
    private void onMouseClick(MouseClickEvent event) {
        if (event.action == KeyAction.Press && KeyBinds.OPEN_GUI.matchesMouse(event.click)) {
            toggleGui();
        }
    }

    private void toggleGui() {
        if (Utils.canCloseGui()) mc.gui.screen().onClose();
        else if (Utils.canOpenGui()) Tabs.get().getFirst().openScreen(GuiThemes.get());
    }

    // Hide HUD

    private boolean wasWidgetScreen, wasHudHiddenRoot;

    @EventHandler(priority = EventPriority.LOWEST)
    private void onOpenScreen(OpenScreenEvent event) {
        if (event.screen instanceof WidgetScreen) {
            if (!wasWidgetScreen) wasHudHiddenRoot = mc.gameRenderer.gameRenderState().guiRenderState.isHudHidden;
            if (GuiThemes.get().hideHUD() || wasHudHiddenRoot) {
                // Always show the MC HUD in the HUD editor screen since people like
                // to align some items with the hotbar or chat
                mc.gameRenderer.gameRenderState().guiRenderState.isHudHidden = !(event.screen instanceof HudEditorScreen)
                    && !(event.screen instanceof AddHudElementScreen)
                    && !(event.screen instanceof HudElementScreen);
            }
        } else {
            if (wasWidgetScreen) mc.gameRenderer.gameRenderState().guiRenderState.isHudHidden = wasHudHiddenRoot;
            wasHudHiddenRoot = mc.gameRenderer.gameRenderState().guiRenderState.isHudHidden;
        }

        wasWidgetScreen = event.screen instanceof WidgetScreen;
    }

    public static Identifier identifier(String path) {
        return Identifier.fromNamespaceAndPath(Psychic.MOD_ID, path);
    }
}
