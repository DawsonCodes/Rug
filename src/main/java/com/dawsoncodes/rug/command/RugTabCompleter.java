package com.dawsoncodes.rug.command;

import com.dawsoncodes.rug.Rug;
import com.dawsoncodes.rug.rules.RuleManager;
import com.dawsoncodes.rug.util.Names;
import com.dawsoncodes.rug.util.Text;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Clean, de-duplicated /rug tab completion. No deprecated/hidden aliases. */
public final class RugTabCompleter implements TabCompleter {

    private static final List<String> RUG_SUGGEST = Arrays.asList(
            "player", "players", "rules", "rule", "gui", "skincheck", "purge", "help", "about"
    );
    private static final List<String> PLAYER_ACTION_SUGGEST = Arrays.asList(
            "spawn", "kill", "remove", "tp", "hand", "status", "inventory", "skin"
    );

    private final Rug plugin;

    public RugTabCompleter(Rug plugin) {
        this.plugin = plugin;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!command.getName().equalsIgnoreCase("rug")) {
            return Collections.emptyList();
        }
        return completeRug(args);
    }

    private List<String> completeRug(String[] args) {
        if (args.length == 1) {
            return Text.filter(RUG_SUGGEST, args[0]);
        }
        if (Text.is(args[0], "rule")) {
            if (args.length == 2) return Text.filter(RuleManager.RULES, args[1]);
            if (args.length == 3) return Text.filter(ruleValueSuggestions(args[1]), args[2]);
            return Collections.emptyList();
        }
        if (Text.is(args[0], "skincheck")) {
            return args.length == 2
                    ? Text.filter(Text.unique(plugin.registry().suggestableNames()), args[1])
                    : Collections.<String>emptyList();
        }
        if (RugCommand.isPlayerNamespace(args[0])) {
            return completePlayer(RugCommand.tail(args));
        }
        // Shortcut form: /rug <name> <action> [skin].
        if (args.length == 2) {
            return Text.filter(PLAYER_ACTION_SUGGEST, args[1]);
        }
        if (args.length == 3 && (Text.is(args[1], "spawn") || Text.is(args[1], "skin"))) {
            return Text.filter(Text.unique(plugin.registry().suggestableNames()), args[2]);
        }
        return Collections.emptyList();
    }

    private List<String> ruleValueSuggestions(String rule) {
        String r = rule == null ? "" : rule.toLowerCase(Locale.ROOT);
        if (r.equals("playerbackend")) return Arrays.asList("auto", "nms", "visual");
        if (r.equals("skinlayers")) return Arrays.asList("all", "none", "cape,jacket,sleeves,pants,hat");
        if (r.equals("punchknockback")) return Arrays.asList("0", "0.55", "1.25");
        if (r.equals("deathalertsound") || r.equals("summonalertsound")) {
            return Arrays.asList("none", "wither", "guardian", "dragon", "hurt");
        }
        return Arrays.asList("true", "false");
    }

    private List<String> completePlayer(String[] args) {
        // Name position (or root action): tracked fakes + generic defaults + roots.
        if (args.length <= 1) {
            String typed = args.length == 0 ? "" : (args[0] == null ? "" : args[0]);
            List<String> out = new ArrayList<String>();
            out.add("purge");
            out.add("removeall");
            out.addAll(plugin.registry().names());
            out.addAll(Names.DEFAULT_NAME_SUGGESTIONS);
            return Text.filter(Text.unique(out), typed);
        }
        // Action position. Root keywords take no further args.
        if (args.length == 2) {
            String first = args[0].toLowerCase(Locale.ROOT);
            if (first.equals("purge") || first.equals("removeall") || first.equals("killall")
                    || first.equals("list") || first.equals("help")) {
                return Collections.emptyList();
            }
            return Text.filter(PLAYER_ACTION_SUGGEST, args[1]);
        }
        // Skin position for spawn/skin only.
        if (args.length == 3) {
            String action = args[1].toLowerCase(Locale.ROOT);
            if (action.equals("spawn") || action.equals("skin")) {
                return Text.filter(Text.unique(plugin.registry().suggestableNames()), args[2]);
            }
        }
        return Collections.emptyList();
    }
}
