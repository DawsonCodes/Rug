package com.dawsoncodes.rug;

import com.dawsoncodes.rug.command.RugCommand;
import com.dawsoncodes.rug.command.RugTabCompleter;
import com.dawsoncodes.rug.fakeplayer.FakePlayerInventory;
import com.dawsoncodes.rug.fakeplayer.FakePlayerLifecycle;
import com.dawsoncodes.rug.fakeplayer.FakePlayerListener;
import com.dawsoncodes.rug.fakeplayer.FakePlayerManager;
import com.dawsoncodes.rug.fakeplayer.FakePlayerPhysics;
import com.dawsoncodes.rug.fakeplayer.FakePlayerRegistry;
import com.dawsoncodes.rug.gui.InventoryEditor;
import com.dawsoncodes.rug.gui.RugGuiManager;
import com.dawsoncodes.rug.nms.NmsSpawner;
import com.dawsoncodes.rug.rules.RuleManager;
import com.dawsoncodes.rug.skin.SkinManager;
import com.dawsoncodes.rug.util.Items;
import com.dawsoncodes.rug.util.Scheduler;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Rug plugin lifecycle: loads config, wires the managers together, registers
 * the /rug command, listeners, and the two maintenance tasks. All real logic
 * lives in the command/, fakeplayer/, nms/, gui/, rules/, skin/, and util/
 * packages.
 */
public final class Rug extends JavaPlugin {

    public static final String VERSION = "0.2.14-nms-alpha15";
    public static final String COPYRIGHT = "© 2026 DawsonCodes";

    private FakePlayerRegistry registry;
    private RuleManager rules;
    private SkinManager skins;
    private NmsSpawner spawner;
    private FakePlayerInventory fakeInventory;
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
        Items.init(this);

        registry = new FakePlayerRegistry();
        rules = new RuleManager(this);
        skins = new SkinManager(this, VERSION);
        spawner = new NmsSpawner(skins);
        fakeInventory = new FakePlayerInventory(this);
        lifecycle = new FakePlayerLifecycle(this);
        physics = new FakePlayerPhysics(this);
        fakes = new FakePlayerManager(this);
        editor = new InventoryEditor(this);
        gui = new RugGuiManager(this);
        command = new RugCommand(this);

        PluginCommand cmd = getCommand("rug");
        if (cmd != null) {
            cmd.setExecutor(command);
            cmd.setTabCompleter(new RugTabCompleter(this));
        }

        getServer().getPluginManager().registerEvents(new FakePlayerListener(this), this);
        getServer().getPluginManager().registerEvents(editor, this);
        getServer().getPluginManager().registerEvents(gui, this);

        // Physics every tick; pickup/equipment upkeep every 8 ticks.
        Scheduler.timer(new Runnable() {
            @Override
            public void run() {
                physics.tick();
            }
        }, 20L, 1L);
        Scheduler.timer(new Runnable() {
            @Override
            public void run() {
                fakes.maintenanceTick();
            }
        }, 20L, 8L);

        getLogger().info("Rug " + VERSION + " enabled. " + COPYRIGHT + ". Use /rug help.");
    }

    @Override
    public void onDisable() {
        if (registry != null) {
            getLogger().info("Rug disabled. Tracked fake-player names this session: " + registry.names());
        }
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

    public NmsSpawner spawner() {
        return spawner;
    }

    public FakePlayerInventory fakeInventory() {
        return fakeInventory;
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

    /** Sends the message only when verboseMessages is enabled. */
    public void verbose(CommandSender sender, String message) {
        if (sender != null && rules.verbose()) {
            sender.sendMessage(message);
        }
    }
}
