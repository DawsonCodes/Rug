package com.dawsoncodes.rug.command;

import com.dawsoncodes.rug.Rug;
import com.dawsoncodes.rug.fakeplayer.FakeTags;
import com.dawsoncodes.rug.skin.SkinLayers;
import com.dawsoncodes.rug.skin.SkinResult;
import com.dawsoncodes.rug.util.Names;
import com.dawsoncodes.rug.util.Text;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** The /rug command hub: parsing, validation, and routing to managers. */
public final class RugCommand implements CommandExecutor {

    private static final char C = Text.COLOR;
    private static final String PREFIX = Text.PREFIX;

    // All player sub-actions Rug will parse and run. Aliases stay valid so old
    // muscle memory keeps working, but only the clean list is tab-suggested.
    static final List<String> PLAYER_ACTIONS = Arrays.asList(
            "spawn", "remove", "kill", "tp", "teleport", "tphere", "move", "move_here",
            "resync", "look", "stop", "status", "skin", "hand", "equip", "refresh", "inventory", "inv"
    );

    private final Rug plugin;

    public RugCommand(Rug plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        try {
            if (!command.getName().equalsIgnoreCase("rug")) {
                sender.sendMessage(PREFIX + C + "cEverything starts from /rug. Try /rug help.");
                return true;
            }
            return handleRug(sender, args);
        } catch (Throwable throwable) {
            sender.sendMessage(PREFIX + C + "cCommand failed, but Rug caught it.");
            sender.sendMessage(PREFIX + C + "c" + throwable.getClass().getSimpleName() + ": " + Text.safeText(Text.rootMessage(throwable)));
            plugin.getLogger().warning("Command failed: " + throwable.getClass().getSimpleName() + ": " + Text.rootMessage(throwable));
            return true;
        }
    }

    public void showMainHelp(CommandSender sender) {
        HelpText.main(sender);
    }

    private boolean handleRug(CommandSender sender, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player) {
                plugin.gui().openMain((Player) sender);
            } else {
                HelpText.main(sender);
            }
            return true;
        }
        if (Text.is(args[0], "help")) {
            HelpText.main(sender);
            return true;
        }

        if (Text.is(args[0], "about") || Text.is(args[0], "version")) {
            sender.sendMessage(PREFIX + Text.DISPLAY_NAME + C + "7 " + C + "e" + Rug.VERSION + C + "7 by " + C + "eDawsonCodes" + C + "7.");
            sender.sendMessage(PREFIX + "Backend: " + C + "e" + plugin.rules().text("playerBackend", "auto")
                    + C + "7. NMS alpha uses a true ServerPlayer with a fake no-write connection.");
            sender.sendMessage(PREFIX + "Fallback: " + C + "eBukkit visual" + C + "7 if Paper/NMS blocks the alpha backend.");
            sender.sendMessage(PREFIX + "Skin layers: " + C + "e" + plugin.rules().text("skinLayers", "all")
                    + C + "7. Use all/none or cape,jacket,sleeves,pants,hat.");
            return true;
        }

        if (Text.is(args[0], "reload")) {
            plugin.reloadConfig();
            sender.sendMessage(PREFIX + "Reloaded config.yml.");
            return true;
        }

        if (Text.is(args[0], "menu") || Text.is(args[0], "gui")) {
            if (sender instanceof Player) {
                plugin.gui().openMain((Player) sender);
            } else {
                sender.sendMessage(PREFIX + "The GUI is in-game only. Try /rug rules from console.");
            }
            return true;
        }

        if (Text.is(args[0], "rules")) {
            HelpText.rules(sender, plugin.rules());
            return true;
        }

        if (Text.is(args[0], "rule")) {
            return handleRule(sender, args);
        }

        if (Text.is(args[0], "debug")) {
            sender.sendMessage(PREFIX + "Tracked: " + C + "e" + plugin.registry().names());
            sender.sendMessage(PREFIX + "Loose Rug visuals: " + C + "e" + FakeTags.findByTag(FakeTags.VISUAL_TAG, null).size()
                    + C + "7, hitboxes: " + C + "e" + FakeTags.findByTag(FakeTags.HITBOX_TAG, null).size());
            sender.sendMessage(PREFIX + "Fake online players now: " + C + "e" + plugin.fakes().countFakeOnlinePlayers());
            return true;
        }

        if (Text.is(args[0], "skincheck")) {
            String who = args.length >= 2 ? Names.sanitize(args[1])
                    : (sender instanceof Player ? ((Player) sender).getName() : Names.DEFAULT_NAME);
            plugin.registry().learnName(who);
            SkinResult result = plugin.skins().resolveProfile(who);
            sender.sendMessage(PREFIX + "Skincheck " + C + "e" + who + C + "7: " + result.statusLine());
            sender.sendMessage(PREFIX + "Skin layer mask now: " + C + "e"
                    + SkinLayers.mask(plugin.rules().text("skinLayers", "all"))
                    + C + "7 (" + plugin.rules().text("skinLayers", "all") + ")");
            return true;
        }

        if (Text.is(args[0], "players")) {
            return handlePlayer(sender, new String[]{"list"});
        }

        if (isPlayerNamespace(args[0])) {
            return handlePlayer(sender, tail(args));
        }

        ParsedPlayerCommand shortcut = parsePlayerCommand(args);
        if (shortcut != null) {
            return runPlayerCommand(sender, shortcut);
        }

        if (Text.is(args[0], "list")) {
            return handlePlayer(sender, new String[]{"list"});
        }
        if (Text.is(args[0], "removeall") || Text.is(args[0], "killall")) {
            return handlePlayer(sender, new String[]{"removeall"});
        }
        if (Text.is(args[0], "purge")) {
            return handlePlayer(sender, new String[]{"purge"});
        }

        sender.sendMessage(PREFIX + C + "cUnknown Rug command. Try /rug help.");
        return true;
    }

    static boolean isPlayerNamespace(String arg) {
        return Text.is(arg, "player") || Text.is(arg, "fakeplayer") || Text.is(arg, "fakeplayers")
                || Text.is(arg, "fp") || Text.is(arg, "bot") || Text.is(arg, "bots");
    }

    private boolean handleRule(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(PREFIX + C + "cUsage: /rug rule <name> [value]");
            sender.sendMessage(PREFIX + "Rules: " + C + "e" + String.join(", ", com.dawsoncodes.rug.rules.RuleManager.RULES));
            return true;
        }
        String rule = plugin.rules().canonical(args[1]);
        if (rule == null) {
            sender.sendMessage(PREFIX + C + "cUnknown rule. Try /rug rules.");
            return true;
        }
        if (args.length == 2) {
            sender.sendMessage(PREFIX + rule + " = " + C + "e" + String.valueOf(plugin.rules().raw(rule)));
            return true;
        }
        String value = Text.join(args, 2);
        plugin.rules().set(rule, value);
        sender.sendMessage(PREFIX + "Set " + C + "e" + rule + C + "7 to " + C + "e" + value + C + "7.");
        return true;
    }

    private boolean handlePlayer(CommandSender sender, String[] args) {
        if (args.length == 0 || Text.is(args[0], "help")) {
            HelpText.player(sender);
            return true;
        }
        if (Text.is(args[0], "list")) {
            sender.sendMessage(PREFIX + "Tracked fake players: " + C + "e"
                    + (plugin.registry().isEmpty() ? "none" : String.join(", ", plugin.registry().names())));
            return true;
        }
        if (Text.is(args[0], "removeall") || Text.is(args[0], "killall")) {
            return plugin.fakes().removeAll(sender);
        }
        if (Text.is(args[0], "purge")) {
            return plugin.fakes().purgeFakePlayers(sender);
        }
        if ((Text.is(args[0], "hand") || Text.is(args[0], "equip") || Text.is(args[0], "refresh")) && args.length == 1) {
            if (plugin.registry().size() == 1) {
                return plugin.fakes().refreshFakeHand(sender, plugin.registry().names().get(0));
            }
            sender.sendMessage(PREFIX + C + "cUsage: /rug player <name> hand");
            sender.sendMessage(PREFIX + C + "7You have " + C + "e" + plugin.registry().size() + C + "7 tracked fake players, so I need a name.");
            return true;
        }

        // Strict syntax: the first token is always the fake player's name, the
        // second must be a known action. Anything else shows help and never
        // accidentally spawns a fake player.
        if (args.length < 2) {
            sender.sendMessage(PREFIX + C + "cMissing action for " + C + "e" + Names.sanitize(args[0]) + C + "c.");
            sender.sendMessage(PREFIX + C + "7Use /rug player " + Names.sanitize(args[0]) + " spawn|kill|remove|tp|hand|status|inventory|skin");
            return true;
        }
        ParsedPlayerCommand parsed = parsePlayerCommand(args);
        if (parsed == null) {
            sender.sendMessage(PREFIX + C + "cUnknown action " + C + "e" + args[1] + C + "c for " + C + "e"
                    + Names.sanitize(args[0]) + C + "c. Nothing was spawned.");
            HelpText.player(sender);
            return true;
        }
        return runPlayerCommand(sender, parsed);
    }

    private boolean runPlayerCommand(CommandSender sender, ParsedPlayerCommand parsed) {
        switch (parsed.action) {
            case "spawn":
                return plugin.fakes().spawn(sender, parsed.rawName, parsed.skinName);
            case "remove":
                plugin.fakes().removeFake(sender, parsed.name, true, false, true);
                return true;
            case "kill":
                plugin.fakes().killFake(sender, parsed.name);
                return true;
            case "tp":
                return plugin.fakes().teleportFakeToSender(sender, parsed.name, true);
            case "resync":
                return plugin.fakes().resyncHitbox(sender, parsed.name);
            case "look":
                sender.sendMessage(PREFIX + "Look/rotation needs the packet/NMS backend. No-deps visual is static for now.");
                return true;
            case "stop":
                sender.sendMessage(PREFIX + "No running action pack yet for " + C + "e" + parsed.name + C + "7. v0.3 will add action states.");
                return true;
            case "status":
                plugin.fakes().showStatus(sender, parsed.name);
                return true;
            case "hand":
                return plugin.fakes().refreshFakeHand(sender, parsed.name);
            case "inventory":
                return plugin.editor().open(sender, parsed.name, true);
            case "skin":
                // Re-spawn in place with the requested skin so the change applies
                // cleanly (a live same-name fake is removed first, not teleported).
                plugin.fakes().removeFake(sender, parsed.name, false, false, false);
                plugin.lifecycle().clearGuards(parsed.name);
                return plugin.fakes().spawn(sender, parsed.rawName, parsed.skinName);
            default:
                sender.sendMessage(PREFIX + C + "cUnknown action. Try /rug player help.");
                return true;
        }
    }

    /**
     * Strict parse of {@code <name> <action> [skin]}. The first token is always
     * the fake player's name; the second must be a known action. Returns null
     * (caller shows help, spawns nothing) for anything else.
     */
    private ParsedPlayerCommand parsePlayerCommand(String[] args) {
        if (args.length < 2) {
            return null;
        }
        String second = args[1].toLowerCase(Locale.ROOT);
        if (!PLAYER_ACTIONS.contains(second)) {
            return null;
        }
        String rawName = args[0];
        String name = Names.sanitize(rawName);
        String skin = args.length >= 3 ? Names.sanitize(args[2]) : name;
        return new ParsedPlayerCommand(rawName, name, normalizeAction(second), skin);
    }

    private String normalizeAction(String action) {
        String lower = action.toLowerCase(Locale.ROOT);
        if (lower.equals("teleport") || lower.equals("tphere") || lower.equals("move") || lower.equals("move_here")) {
            return "tp";
        }
        if (lower.equals("equip") || lower.equals("refresh")) {
            return "hand";
        }
        if (lower.equals("inv")) {
            return "inventory";
        }
        return lower;
    }

    static String[] tail(String[] args) {
        if (args.length <= 1) {
            return new String[0];
        }
        String[] out = new String[args.length - 1];
        System.arraycopy(args, 1, out, 0, out.length);
        return out;
    }

    static final class ParsedPlayerCommand {
        final String rawName;
        final String name;
        final String action;
        final String skinName;

        ParsedPlayerCommand(String rawName, String name, String action, String skinName) {
            this.rawName = rawName == null ? name : rawName;
            this.name = Objects.requireNonNull(name, "name");
            this.action = Objects.requireNonNull(action, "action");
            this.skinName = Names.sanitize(skinName == null ? name : skinName);
        }
    }
}
