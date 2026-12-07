package com.disaster;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;

/** 灾难参数与死亡文案单独存 plugins/Disaster/disasters.yml。 */
public final class DisasterStore {

    private final DisasterPlugin plugin;
    private final File file;

    public DisasterStore(DisasterPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "disasters.yml");
    }

    public File file() {
        return file;
    }

    public YamlConfiguration load() {
        if (!file.isFile() && migrateFromConfig() == 0) {
            plugin.saveResource("disasters.yml", false);
        }
        return YamlConfiguration.loadConfiguration(file);
    }

    /** 旧版 config.yml 里的 disasters / death-messages 段搬到 disasters.yml。 */
    private int migrateFromConfig() {
        ConfigurationSection disasters = plugin.getConfig().getConfigurationSection("disasters");
        ConfigurationSection messages = plugin.getConfig().getConfigurationSection("death-messages");
        boolean hasDisasters = disasters != null && !disasters.getKeys(false).isEmpty();
        boolean hasMessages = messages != null && !messages.getKeys(false).isEmpty();
        if (!hasDisasters && !hasMessages) {
            return 0;
        }
        YamlConfiguration yml = new YamlConfiguration();
        if (hasDisasters) {
            ArenaStore.copySection(disasters, yml.createSection("disasters"));
        }
        if (hasMessages) {
            ArenaStore.copySection(messages, yml.createSection("death-messages"));
        }
        try {
            yml.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("迁移 disasters 到 disasters.yml 失败：" + ex.getMessage());
            return 0;
        }
        plugin.getConfig().set("disasters", null);
        plugin.getConfig().set("death-messages", null);
        plugin.saveConfig();
        return 1;
    }
}
