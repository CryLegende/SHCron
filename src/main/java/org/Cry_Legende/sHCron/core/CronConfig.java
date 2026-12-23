package org.Cry_Legende.sHCron.core;

import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Lecture de config.yml.
 */
public final class CronConfig {

    /** Sections dont les entrées sont celles de l'utilisateur : les exemples du jar n'y sont jamais ajoutés. */
    private static final String[] CONTENT = {"jobs", "startup.commands"};

    /** Plafond d'une pause, d'un décalage ou d'une attente sans "max-wait-seconds", en secondes (une heure). */
    private static final long DEFAULT_MAX_WAIT_SECONDS = 3600;

    private final ZoneId zone;
    private final boolean logExecutions;
    private final long maxWaitSeconds;
    private final boolean startupEnabled;
    private final int startupDelaySeconds;
    private final List<String> startupCommands;
    private final List<CronJob> jobs;
    private final List<String> warnings;

    private CronConfig(ZoneId zone, boolean logExecutions, long maxWaitSeconds, boolean startupEnabled,
                       int startupDelaySeconds, List<String> startupCommands, List<CronJob> jobs, List<String> warnings) {
        this.zone = zone;
        this.logExecutions = logExecutions;
        this.maxWaitSeconds = maxWaitSeconds;
        this.startupEnabled = startupEnabled;
        this.startupDelaySeconds = startupDelaySeconds;
        this.startupCommands = List.copyOf(startupCommands);
        this.jobs = List.copyOf(jobs);
        this.warnings = List.copyOf(warnings);
    }

    /** Lecture au démarrage : un fichier illisible est signalé en console et ne planifie aucune tâche. */
    public static CronConfig load(Platform platform) {
        try {
            return read(platform);
        } catch (ConfigError e) {
            platform.error("config.yml illisible, aucune tache ne sera planifiee", e);
            return new CronConfig(ZoneId.systemDefault(), true, DEFAULT_MAX_WAIT_SECONDS, false, 0, List.of(), List.of(), List.of());
        }
    }

    /**
     * Lit config.yml (créé à partir du jar s'il manque) sans rien appliquer.
     *
     * @throws ConfigError si le fichier est illisible : l'appelant garde alors sa configuration précédente
     */
    @SuppressWarnings("unchecked")
    public static CronConfig read(Platform platform) throws ConfigError {
        Path folder = platform.dataFolder();
        Path file = folder.resolve("config.yml");
        try {
            Files.createDirectories(folder);
            if (!Files.exists(file)) {
                try (InputStream in = CronConfig.class.getClassLoader().getResourceAsStream("config.yml")) {
                    if (in != null) {
                        Files.copy(in, file);
                        platform.info("config.yml cree avec les valeurs par defaut.");
                    }
                }
            }
        } catch (Exception e) {
            platform.error("Impossible de preparer config.yml", e);
        }

        List<String> warnings = new ArrayList<>();
        Map<String, Object> root = Map.of();
        String text;
        try {
            text = Files.readString(file, StandardCharsets.UTF_8);
            new Yaml().load(FusionYaml.lecteur(text));
        } catch (Exception e) {
            throw new ConfigError("config.yml", e);
        }
        text = FichierYaml.completer(platform, file, "config.yml", text, CONTENT);
        try {
            Object loaded = new Yaml().load(FusionYaml.lecteur(text));
            if (loaded instanceof Map<?, ?> m) {
                root = (Map<String, Object>) m;
            }
        } catch (Exception e) {
            throw new ConfigError("config.yml", e);
        }

        ZoneId zone;
        Object tz = root.get("timezone");
        if (tz == null || String.valueOf(tz).isBlank()) {
            zone = ZoneId.systemDefault();
        } else {
            try {
                zone = ZoneId.of(String.valueOf(tz));
            } catch (Exception e) {
                warn(platform, warnings, "Fuseau horaire inconnu \"" + tz + "\", utilisation de " + ZoneId.systemDefault());
                zone = ZoneId.systemDefault();
            }
        }

        boolean logExec = bool(root, "log-executions", true);
        Object maxWait = root.get("max-wait-seconds");
        long maxWaitSeconds = maxWait instanceof Number n && n.longValue() > 0 ? n.longValue() : DEFAULT_MAX_WAIT_SECONDS;

        Map<String, Object> startup = section(root, "startup");
        boolean startupEnabled = bool(startup, "enabled", false);
        int startupDelay = integer(startup, "delay-seconds", 10);
        List<String> startupCommands = strings(startup.get("commands"));

        List<CronJob> jobs = new ArrayList<>();
        Map<String, Object> jobsSection = section(root, "jobs");
        for (Map.Entry<String, Object> entry : jobsSection.entrySet()) {
            String name = entry.getKey();
            if (!(entry.getValue() instanceof Map<?, ?> raw)) {
                warn(platform, warnings, "Tache \"" + name + "\" ignoree : bloc invalide.");
                continue;
            }
            Map<String, Object> job = (Map<String, Object>) raw;
            boolean enabled = bool(job, "enabled", true);
            Object cron = job.get("cron");
            if (cron == null) {
                warn(platform, warnings, "Tache \"" + name + "\" ignoree : cle \"cron\" absente.");
                continue;
            }
            List<String> commands = strings(job.get("commands"));
            if (commands.isEmpty()) {
                warn(platform, warnings, "Tache \"" + name + "\" ignoree : aucune commande.");
                continue;
            }
            String expression = String.valueOf(cron).trim();
            if (expression.equalsIgnoreCase("manual") || expression.equalsIgnoreCase("manuel")) {
                jobs.add(new CronJob(name, enabled, null, commands));
                continue;
            }
            try {
                jobs.add(new CronJob(name, enabled, CronExpression.parse(expression), commands));
            } catch (IllegalArgumentException e) {
                warn(platform, warnings, "Tache \"" + name + "\" ignoree : " + e.getMessage());
            }
        }

        return new CronConfig(zone, logExec, maxWaitSeconds, startupEnabled, startupDelay, startupCommands, jobs, warnings);
    }

    private static void warn(Platform platform, List<String> warnings, String text) {
        platform.warn(text);
        warnings.add(text);
    }

    /** Avertissements de la lecture (tâches ignorées, fuseau inconnu...). */
    public List<String> warnings() {
        return warnings;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> section(Map<String, Object> root, String key) {
        Object v = root.get(key);
        return (v instanceof Map<?, ?> m) ? (Map<String, Object>) m : Map.of();
    }

    private static boolean bool(Map<String, Object> map, String key, boolean def) {
        Object v = map.get(key);
        return (v instanceof Boolean b) ? b : def;
    }

    private static int integer(Map<String, Object> map, String key, int def) {
        Object v = map.get(key);
        return (v instanceof Number n) ? n.intValue() : def;
    }

    private static List<String> strings(Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        List<String> out = new ArrayList<>(list.size());
        for (Object o : list) {
            if (o != null) {
                String s = String.valueOf(o).trim();
                // on tolere que l'utilisateur ecrive "/end" comme dans le jeu
                if (s.startsWith("/")) {
                    s = s.substring(1);
                }
                if (!s.isEmpty()) {
                    out.add(s);
                }
            }
        }
        return out;
    }

    public ZoneId zone() {
        return zone;
    }

    public boolean logExecutions() {
        return logExecutions;
    }

    /** Plafond d'une pause "wait:", d'un décalage "+N" ou d'une attente "until", en secondes. */
    public long maxWaitSeconds() {
        return maxWaitSeconds;
    }

    public boolean startupEnabled() {
        return startupEnabled;
    }

    public int startupDelaySeconds() {
        return startupDelaySeconds;
    }

    public List<String> startupCommands() {
        return startupCommands;
    }

    public List<CronJob> jobs() {
        return jobs;
    }
}
