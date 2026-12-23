package org.Cry_Legende.sHCron.core;

import java.nio.file.Path;

/**
 * Tout ce dont le moteur a besoin de la plateforme hote.
 * Une implementation pour Paper/Purpur, une pour Velocity.
 */
public interface Platform {

    Path dataFolder();

    void info(String message);

    void warn(String message);

    void error(String message, Throwable throwable);

    /**
     * Execute une commande en tant que console.
     * L'implementation est responsable du bon thread (thread principal sur Bukkit).
     */
    void dispatchConsole(String command);

    /**
     * Comme {@link #dispatchConsole}, et dit si la commande existait : faux, personne ne la connaît sur ce serveur.
     */
    default java.util.concurrent.CompletableFuture<Boolean> dispatch(String command) {
        dispatchConsole(command);
        return java.util.concurrent.CompletableFuture.completedFuture(true);
    }

    /** Vrai si une commande de ce nom (sans « / », en minuscules) est enregistrée en ce moment. */
    default boolean commandExists(String label) {
        return true;
    }

    /**
     * Resout les placeholders d'un texte, hors commande (directive "until").
     * Sans systeme de placeholders sur la plateforme, le texte revient tel quel.
     */
    default java.util.concurrent.CompletableFuture<String> resolve(String text) {
        return java.util.concurrent.CompletableFuture.completedFuture(text);
    }

    /**
     * Appelle {@code tick} une fois par seconde.
     */
    void startTicking(Runnable tick);

    void stopTicking();

    /**
     * "Paper" ou "Velocity", pour les logs.
     */
    String name();
}
