package com.dawsoncodes.rug.command;

import com.dawsoncodes.rug.Rug;
import com.dawsoncodes.rug.rules.RuleManager;
import com.dawsoncodes.rug.util.Text;
import org.bukkit.command.CommandSender;

/** All /rug help output in one place. */
public final class HelpText {

    private static final char C = Text.COLOR;

    private HelpText() {
    }

    public static void main(CommandSender sender) {
        sender.sendMessage(C + "6Rug " + C + "8- " + C + "7" + Rug.VERSION + C + "8 - " + C + "7main hub");
        sender.sendMessage(C + "e/rug " + C + "8- " + C + "7open the control GUI");
        sender.sendMessage(C + "e/rug player <name> spawn [skin] " + C + "8- " + C + "7spawn a fake player");
        sender.sendMessage(C + "e/rug player <name> ... " + C + "8- " + C + "7kill, remove, tp, hand, status, inventory, skin");
        sender.sendMessage(C + "e/rug players " + C + "8- " + C + "7list tracked fake players");
        sender.sendMessage(C + "e/rug rules " + C + "8| " + C + "e/rug rule <name> [value] " + C + "8- " + C + "7view/edit rules");
        sender.sendMessage(C + "e/rug skincheck <name> " + C + "8- " + C + "7test a skin lookup");
        sender.sendMessage(C + "e/rug purge " + C + "8- " + C + "7force-remove stuck fake players");
        sender.sendMessage(C + "8Tip: " + C + "7/rug player help " + C + "8shows the full fake-player command list.");
    }

    public static void player(CommandSender sender) {
        sender.sendMessage(C + "6Rug Fake Players " + C + "8- " + C + "7commands");
        sender.sendMessage(C + "e/rug player <name> spawn [skin] " + C + "8- " + C + "7spawn (or teleport an existing) fake player");
        sender.sendMessage(C + "e/rug player <name> kill " + C + "8- " + C + "7vanilla-style death, drops, full cleanup");
        sender.sendMessage(C + "e/rug player <name> remove " + C + "8- " + C + "7quietly remove it");
        sender.sendMessage(C + "e/rug player <name> tp " + C + "8- " + C + "7teleport it to you");
        sender.sendMessage(C + "e/rug player <name> hand " + C + "8- " + C + "7refresh held item / equipment");
        sender.sendMessage(C + "e/rug player <name> status " + C + "8- " + C + "7backend / skin / tracking info");
        sender.sendMessage(C + "e/rug player <name> inventory " + C + "8- " + C + "7edit inventory, armor, off-hand");
        sender.sendMessage(C + "e/rug player <name> skin <skinName> " + C + "8- " + C + "7re-spawn with a new skin");
        sender.sendMessage(C + "e/rug player purge " + C + "8| " + C + "e removeall " + C + "8- " + C + "7clean up stuck / all bots");
    }

    public static void rules(CommandSender sender, RuleManager rules) {
        sender.sendMessage(C + "6Rug Rules " + C + "8- " + C + "7use " + C + "e/rug rule <name> <value>");
        for (String rule : RuleManager.RULES) {
            String desc = RuleManager.DESCRIPTIONS.get(rule);
            String line = C + "e" + rule + C + "7 = " + C + "f" + rules.raw(rule);
            if (desc != null) {
                line = line + C + "8 - " + C + "7" + desc;
            }
            sender.sendMessage(line);
        }
    }
}
