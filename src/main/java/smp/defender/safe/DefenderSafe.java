package smp.defender.safe;

import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import smp.defender.common.*;

/** Safes with a PIN, and the drill that breaks them open. */
public final class DefenderSafe extends JavaPlugin {
    private Screens screens;
    private Safes safes;
    private Recipes recipes;

    @Override public void onEnable() {
        if (!OldData.start(this)) return;
        screens = new Screens(this);
        recipes = new Recipes(this);
        safes = new Safes(this, screens);
        getServer().getPluginManager().registerEvents(safes, this);
    }

    @Override public void onDisable() {
        if (safes != null) safes.close();
        if (screens != null) screens.close();
    }

    @Override public boolean onCommand(CommandSender s, Command cmd, String label, String[] args) {
        if (cmd.getName().equals("safe")) return safes.command(s, args);
        if (s instanceof Player p) recipes.open(p, 0);
        return true;
    }
}
