package com.disaster;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;

/** 场地数据单独存 plugins/Disaster/arenas.yml，config.yml 只放全局规则。 */
public final class ArenaStore {

    private final DisasterPlugin plugin;
    private final File file;

    public ArenaStore(DisasterPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "arenas.yml");
    }

    public File file() {
        return file;
    }

    public YamlConfiguration load() {
        if (!file.isFile()) {
            return new YamlConfiguration();
        }
        return YamlConfiguration.loadConfiguration(file);
    }

    public void save(YamlConfiguration yml) throws IOException {
        File dir = file.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("无法创建目录 " + dir.getPath());
        }
        yml.save(file);
    }

    /** 把旧版 config.yml 里的 arenas 段搬到 arenas.yml；返回迁移的场地数。 */
    public int migrateFromConfig() {
        if (file.isFile()) {
            return 0;
        }
        ConfigurationSection legacy = plugin.getConfig().getConfigurationSection("arenas");
        if (legacy == null || legacy.getKeys(false).isEmpty()) {
            return 0;
        }
        YamlConfiguration yml = new YamlConfiguration();
        for (String name : legacy.getKeys(false)) {
            ConfigurationSection sec = legacy.getConfigurationSection(name);
            if (sec == null) {
                continue;
            }
            copySection(sec, yml.createSection(name));
        }
        try {
            save(yml);
        } catch (IOException ex) {
            plugin.getLogger().warning("迁移 arenas 到 arenas.yml 失败：" + ex.getMessage());
            return 0;
        }
        plugin.getConfig().set("arenas", null);
        plugin.saveConfig();
        return yml.getKeys(false).size();
    }

    static void copySection(ConfigurationSection from, ConfigurationSection to) {
        for (String key : from.getKeys(false)) {
            Object value = from.get(key);
            if (value instanceof ConfigurationSection child) {
                copySection(child, to.createSection(key));
            } else {
                to.set(key, value);
            }
        }
    }
}
