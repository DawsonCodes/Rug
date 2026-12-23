package com.dawsoncodes.rug;

import com.dawsoncodes.rug.command.RugCommand;
import com.dawsoncodes.rug.command.RugTabCompleter;
import com.dawsoncodes.rug.fakeplayer.FakePlayerLifecycle;
import com.dawsoncodes.rug.fakeplayer.FakePlayerListener;
import com.dawsoncodes.rug.fakeplayer.FakePlayerManager;
import com.dawsoncodes.rug.fakeplayer.FakePlayerPhysics;
import com.dawsoncodes.rug.fakeplayer.FakePlayerRegistry;
import com.dawsoncodes.rug.fakeplayer.FakeTags;
import com.dawsoncodes.rug.gui.InventoryEditor;
import com.dawsoncodes.rug.gui.RugGuiManager;
import com.dawsoncodes.rug.nms.NmsBackend;
import com.dawsoncodes.rug.rules.RuleManager;
import com.dawsoncodes.rug.skin.SkinManager;
import com.dawsoncodes.rug.util.Scheduler;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.logging.Level;

/**
 * Rug plugin lifecycle: loads config, wires the managers together, registers
 * the /rug command, listeners, and the two repeating tasks. All real logic
 * lives in the command/, fakeplayer/, nms/, gui/, rules/, skin/, and util/
 * packages.
 */
public final class Rug extends JavaPlugin {

    public static final String PERMISSION_ADMIN = "rug.admin";
    public static final String PERMISSION_PLAYER = "rug.player";
    private static final String COPYRIGHT = "© 2026 DawsonCodes";

    private FakePlayerRegistry registry;
    private RuleManager rules;
    private SkinManager skins;
    private NmsBackend nms;
    private FakePlayerLifecycle lifecycle;
    private FakePlayerPhysics physics;
    private FakePlayerManager fakes;
    private InventoryEditor editor;
    private RugGuiManager gui;
    private RugCommand command;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Scheduler.init(this);

        registry = new FakePlayerRegistry();
        rules = new RuleManager(this);
        skins = new SkinManager(version());
        lifecycle = new FakePlayerLifecycle(this);
        physics = new FakePlayerPhysics(this);
        fakes = new FakePlayerManager(this);
        editor = new InventoryEditor(this);
        gui = new RugGuiManager(this);
        command = new RugCommand(this);
        try {
            nms = new NmsBackend();
        } catch (ReflectiveOperationException | RuntimeException unsupported) {
            getLogger().log(Level.WARNING, "This server version has different internals than Rug expects; "
                    + "fake players will use the simpler visual backend.", unsupported);
        }

        // Pieces of visual bots that a crash left in already loaded chunks.
        FakeTags.removeVisualParts(null);

        PluginCommand rug = getCommand("rug");
        rug.setExecutor(command);
        rug.setTabCompleter(new RugTabCompleter(this));

        PluginManager plugins = getServer().getPluginManager();
        plugins.registerEvents(new FakePlayerListener(this), this);
        plugins.registerEvents(editor, this);
        plugins.registerEvents(gui, this);

        Scheduler.timer(physics::tick, 1L, 1L);
        Scheduler.timer(fakes::maintenanceTick, 8L, 8L);

        getLogger().info("Rug " + version() + " enabled. " + COPYRIGHT + ". Use /rug help.");
    }

    /** Leaves nothing behind: a bot without its plugin would stand there forever. */
    @Override
    public void onDisable() {
        if (gui != null) gui.closeAll();
        if (fakes != null) fakes.removeAllQuietly();
        if (skins != null) skins.close();
    }

    /** Applies a changed rule to bots that already exist, where that matters. */
    public void onRuleChanged(String name) {
        if (name.equals("skinLayers")) fakes.refreshSkinLayers();
    }

    public String version() {
        return getPluginMeta().getVersion();
    }

    /** Sends the message only when verboseMessages is enabled. */
    public void verbose(CommandSender sender, String message) {
        if (rules.bool("verboseMessages")) sender.sendMessage(message);
    }

    // ------------------------------------------------------------- accessors

    public FakePlayerRegistry registry() {
        return registry;
    }

    public RuleManager rules() {
        return rules;
    }

    public SkinManager skins() {
        return skins;
    }

    /** The real-player backend, or null if this server version is not supported. */
    public NmsBackend nms() {
        return nms;
    }

    public FakePlayerLifecycle lifecycle() {
        return lifecycle;
    }

    public FakePlayerPhysics physics() {
        return physics;
    }

    public FakePlayerManager fakes() {
        return fakes;
    }

    public InventoryEditor editor() {
        return editor;
    }

    public RugGuiManager gui() {
        return gui;
    }

    public RugCommand command() {
        return command;
    }
}
