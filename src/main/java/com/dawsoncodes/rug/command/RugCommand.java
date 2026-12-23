package com.dawsoncodes.rug.command;

import com.dawsoncodes.rug.Rug;
import com.dawsoncodes.rug.rules.RuleManager;
import com.dawsoncodes.rug.util.Names;
import com.dawsoncodes.rug.util.Text;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;

/** The /rug command hub: parsing, validation, and routing to managers. */
public final class RugCommand implements CommandExecutor {

    private static final char C = Text.COLOR;
    private static final String PREFIX = Text.PREFIX;

    private final Rug plugin;

    public RugCommand(Rug plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        try {
            run(sender, args);
        } catch (RuntimeException failure) {
            sender.sendMessage(PREFIX + C + "cThat failed: " + Text.rootMessage(failure) + " (details are in the console)");
            plugin.getLogger().log(Level.WARNING, "Command failed: /rug " + String.join(" ", args), failure);
        }
        return true;
    }

    private void run(CommandSender sender, String[] args) {
        String root = args.length == 0 ? "gui" : args[0].toLowerCase(Locale.ROOT);
        switch (root) {
            case "gui", "menu" -> openGui(sender);
            case "help" -> HelpText.main(sender);
            case "about", "version" -> about(sender);
            case "reload" -> {
                if (!allowed(sender, Rug.PERMISSION_ADMIN)) return;
                plugin.reloadConfig();
                plugin.onRuleChanged("skinLayers");
                sender.sendMessage(PREFIX + "Reloaded config.yml.");
            }
            case "rules" -> HelpText.rules(sender, plugin.rules());
            case "rule" -> rule(sender, args);
            case "skincheck" -> skincheck(sender, args.length > 1 ? args[1] : sender.getName());
            case "players", "list", "purge", "removeall", "killall" -> player(sender, args);
            default -> {
                if (isPlayerNamespace(root)) {
                    player(sender, tail(args));
                } else if (args.length > 1 && action(args[1]) != null) {
                    // Shortcut form: /rug <name> <action> [skin].
                    player(sender, args);
                } else {
                    sender.sendMessage(PREFIX + C + "cUnknown Rug command. Try /rug help.");
                }
            }
        }
    }

    private void openGui(CommandSender sender) {
        if (sender instanceof Player player) {
            plugin.gui().openMain(player);
        } else {
            HelpText.main(sender);
        }
    }

    private void about(CommandSender sender) {
        sender.sendMessage(PREFIX + Text.DISPLAY_NAME + C + "7 " + C + "e" + plugin.version() + C + "7 by " + C + "eDawsonCodes" + C + "7.");
        sender.sendMessage(PREFIX + "Backend: " + C + "e" + plugin.rules().text("playerBackend") + C + "7, real players "
                + (plugin.nms() != null ? C + "asupported" : C + "cnot supported on this server version") + C + "7.");
    }

    public void skincheck(CommandSender sender, String rawName) {
        String name = Names.sanitize(rawName);
        plugin.registry().learnName(name);
        plugin.skins().lookup(name, skin ->
                sender.sendMessage(PREFIX + "Skin for " + C + "e" + skin.name + C + "7: " + skin.statusLine()));
    }

    // ------------------------------------------------------------------ rules

    private void rule(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(PREFIX + C + "cUsage: /rug rule <name> [value]. See /rug rules.");
            return;
        }
        RuleManager.Rule rule = RuleManager.find(args[1]);
        if (rule == null) {
            sender.sendMessage(PREFIX + C + "cUnknown rule. Try /rug rules.");
            return;
        }
        if (args.length == 2) {
            sender.sendMessage(PREFIX + C + "e" + rule.name() + C + "7 = " + C + "e" + plugin.rules().text(rule.name())
                    + C + "8 - " + C + "7" + rule.description());
            return;
        }
        if (!allowed(sender, Rug.PERMISSION_ADMIN)) return;
        String input = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
        try {
            plugin.rules().set(rule.name(), input);
        } catch (IllegalArgumentException invalid) {
            sender.sendMessage(PREFIX + C + "cCan't set " + rule.name() + " to '" + input + "': " + invalid.getMessage() + ".");
            return;
        }
        plugin.onRuleChanged(rule.name());
        sender.sendMessage(PREFIX + "Set " + C + "e" + rule.name() + C + "7 to " + C + "e" + plugin.rules().text(rule.name()) + C + "7.");
    }

    // ----------------------------------------------------------- fake players

    static boolean isPlayerNamespace(String arg) {
        return List.of("player", "fakeplayer", "fakeplayers", "fp", "bot", "bots").contains(arg.toLowerCase(Locale.ROOT));
    }

    /**
     * Strict syntax: the first word is the bot's name, the second a known
     * action. Anything else shows help and never spawns something by accident.
     */
    private void player(CommandSender sender, String[] args) {
        if (args.length == 0 || Text.is(args[0], "help")) {
            HelpText.player(sender);
            return;
        }
        String action = args.length > 1 ? action(args[1]) : null;
        if (action == null) {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "list", "players" -> {
                    list(sender);
                    return;
                }
                case "removeall", "killall" -> {
                    if (allowed(sender, Rug.PERMISSION_PLAYER)) plugin.fakes().removeAll(sender);
                    return;
                }
                case "purge" -> {
                    if (allowed(sender, Rug.PERMISSION_PLAYER)) plugin.fakes().purge(sender);
                    return;
                }
                default -> {
                    String name = Names.sanitize(args[0]);
                    sender.sendMessage(PREFIX + C + "c" + (args.length > 1 ? "Unknown action '" + args[1] + "'" : "Missing action") + " for " + C + "e" + name + C + "c.");
                    sender.sendMessage(PREFIX + "Use /rug player " + name + " " + String.join("|", RugTabCompleter.PLAYER_ACTIONS));
                    return;
                }
            }
        }
        if (!allowed(sender, Rug.PERMISSION_PLAYER)) return;
        String name = args[0];
        String skin = args.length > 2 ? args[2] : null;
        switch (action) {
            case "spawn" -> plugin.fakes().spawn(sender, name, skin);
            case "kill" -> plugin.fakes().kill(sender, name);
            case "remove" -> plugin.fakes().removeByName(sender, name);
            case "tp" -> plugin.fakes().teleportToSender(sender, name, true);
            case "hand" -> plugin.fakes().refreshHand(sender, name);
            case "status" -> plugin.fakes().showStatus(sender, name);
            case "inventory" -> plugin.editor().open(sender, name);
            case "skin" -> plugin.fakes().changeSkin(sender, name, Names.sanitize(skin == null ? name : skin));
            default -> throw new IllegalStateException(action);
        }
    }

    private void list(CommandSender sender) {
        List<String> names = plugin.registry().names();
        sender.sendMessage(PREFIX + "Fake players (" + names.size() + "): " + C + "e" + (names.isEmpty() ? "none" : String.join(", ", names)));
    }

    /** Resolves an action or one of its older aliases; null if there is no such action. */
    private static String action(String word) {
        return switch (word.toLowerCase(Locale.ROOT)) {
            case "spawn" -> "spawn";
            case "kill" -> "kill";
            case "remove" -> "remove";
            case "tp", "teleport", "tphere", "move", "move_here" -> "tp";
            case "hand", "equip", "refresh" -> "hand";
            case "status" -> "status";
            case "inventory", "inv" -> "inventory";
            case "skin" -> "skin";
            default -> null;
        };
    }

    private static boolean allowed(CommandSender sender, String permission) {
        if (sender.hasPermission(permission)) return true;
        sender.sendMessage(PREFIX + C + "cYou need the " + permission + " permission for that.");
        return false;
    }

    static String[] tail(String[] args) {
        return Arrays.copyOfRange(args, 1, args.length);
    }
}
