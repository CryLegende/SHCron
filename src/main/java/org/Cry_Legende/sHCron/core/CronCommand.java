package org.Cry_Legende.sHCron.core;

import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** /shcron list|reload|run, commun à Paper et à Velocity. */
public final class CronCommand {

    /** Destinataire d'une réponse et ses droits, adaptés par chaque plateforme. */
    public interface Sender {
        /** Envoie un texte en codes &. */
        void send(String legacyText);

        boolean has(String permission);

        /** Le même envoi avec un texte au survol (en codes &) ; la console ne montre que le texte. */
        default void send(String legacyText, String hover) {
            send(legacyText);
        }
    }

    private static final String ADMIN = "shcron.admin";
    private static final List<String> SUBCOMMANDS = List.of("list", "reload", "run");

    private final CronEngine engine;

    public CronCommand(CronEngine engine) {
        this.engine = engine;
    }

    private static boolean can(Sender sender, String sub) {
        return sender.has(ADMIN + "." + sub) || sender.has(ADMIN);
    }

    private static List<String> allowed(Sender sender) {
        return SUBCOMMANDS.stream().filter(sub -> can(sender, sub)).toList();
    }

    /** Vrai si l'expéditeur a au moins un droit sur /shcron (sinon la commande n'a pas à lui apparaître). */
    public static boolean canUse(Sender sender) {
        return !allowed(sender).isEmpty();
    }

    public void execute(Sender sender, String[] args) {
        CronMessages messages = engine.messages();
        List<String> allowed = allowed(sender);
        if (allowed.isEmpty()) {
            sender.send(messages.get("no-permission"));
            return;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (!allowed.contains(sub)) {
            sender.send(SUBCOMMANDS.contains(sub) ? messages.get("no-permission")
                : messages.get("usage", "%subcommands%", String.join("|", allowed)));
            return;
        }
        switch (sub) {
            case "list" -> list(sender);
            case "reload" -> reload(sender);
            default -> run(sender, args);
        }
    }

    private void list(Sender sender) {
        CronMessages messages = engine.messages();
        CronConfig config = engine.config();
        sender.send(messages.get("list-header", "%zone%", String.valueOf(config.zone())));
        if (config.jobs().isEmpty()) {
            sender.send(messages.get("list-empty"));
        }
        ZonedDateTime now = ZonedDateTime.now(config.zone());
        Map<CronJob, ZonedDateTime> next = new HashMap<>();
        for (CronJob job : config.jobs()) {
            if (job.enabled() && !job.manual()) {
                next.put(job, job.schedule().next(now));
            }
        }
        // Par prochaine exécution, puis les tâches sans horaire, puis les tâches éteintes
        List<CronJob> jobs = new ArrayList<>(config.jobs());
        jobs.sort(Comparator.<CronJob>comparingInt(job -> !job.enabled() ? 2 : next.get(job) == null ? 1 : 0)
            .thenComparing(job -> next.get(job) == null ? 0L : next.get(job).toEpochSecond()));
        for (CronJob job : jobs) {
            String when = !job.enabled() ? messages.get("schedule-off")
                : job.manual() ? messages.get("schedule-manual") : when(messages, now, next.get(job));
            sender.send(messages.get("list-entry", "%state%", messages.get(job.enabled() ? "state-on" : "state-off"),
                "%name%", job.name(), "%schedule%", when, "%commands%", String.valueOf(job.commands().size())),
                messages.get("list-hover", "%cron%", job.scheduleText()));
            if (!job.enabled()) {
                continue;
            }
            job.commands().stream().map(line -> CronEngine.label(line, config.maxWaitSeconds()))
                .filter(label -> label != null && !engine.commandExists(label)).distinct()
                .forEach(label -> sender.send(messages.get("list-unknown", "%command%", label)));
        }
    }

    /** « demain à 5 h 55 », « lundi 28 à 20 h » ; les formes sont dans messages.yml. */
    static String when(CronMessages messages, ZonedDateTime now, ZonedDateTime next) {
        if (next == null) {
            return messages.get("next-never");
        }
        String time = messages.get(next.getMinute() == 0 ? "time-round" : "time-full", "%hour%",
            String.valueOf(next.getHour()), "%minute%", String.format("%02d", next.getMinute()));
        long days = ChronoUnit.DAYS.between(now.toLocalDate(), next.toLocalDate());
        String key = days == 0 ? "next-today" : days == 1 ? "next-tomorrow" : days < 28 ? "next-day"
            : next.getYear() == now.getYear() ? "next-month" : "next-year";
        return messages.get(key, "%time%", time,
            "%weekday%", next.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.FRANCE),
            "%day%", next.getDayOfMonth() == 1 ? "1er" : String.valueOf(next.getDayOfMonth()),
            "%month%", next.getMonth().getDisplayName(TextStyle.FULL, Locale.FRANCE),
            "%year%", String.valueOf(next.getYear()));
    }

    private void reload(Sender sender) {
        List<String> errors = engine.reload();
        CronMessages messages = engine.messages();
        if (!errors.isEmpty()) {
            for (String error : errors) {
                int split = error.indexOf('\n');
                sender.send(messages.get("reload-error", "%file%", error.substring(0, split), "%error%", error.substring(split + 1)));
            }
            return;
        }
        CronConfig config = engine.config();
        long active = config.jobs().stream().filter(CronJob::enabled).count();
        sender.send(messages.get("reload-ok", "%active%", String.valueOf(active), "%total%", String.valueOf(config.jobs().size())));
        for (String warning : config.warnings()) {
            sender.send(messages.get("reload-warning", "%detail%", warning));
        }
    }

    private void run(Sender sender, String[] args) {
        CronMessages messages = engine.messages();
        if (args.length < 2) {
            sender.send(messages.get("run-usage"));
            return;
        }
        sender.send(engine.runNow(args[1]) ? messages.get("run-ok", "%name%", args[1]) : messages.get("run-missing", "%name%", args[1]));
    }

    /** Propositions pour le dernier argument saisi (args n'est jamais vide). */
    public List<String> suggest(Sender sender, String[] args) {
        List<String> allowed = allowed(sender);
        List<String> suggestions = new ArrayList<>();
        if (args.length == 1) {
            suggestions.addAll(allowed);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("run") && allowed.contains("run")) {
            engine.config().jobs().forEach(job -> suggestions.add(job.name()));
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return suggestions.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}
