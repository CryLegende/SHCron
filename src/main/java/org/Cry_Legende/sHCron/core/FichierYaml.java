package org.Cry_Legende.sHCron.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

/**
 * Tient un fichier YAML du dossier du plugin à jour avec celui du jar, sur Paper comme sur Velocity.
 * <p>
 * Chaque option présente dans le fichier du jar mais absente du fichier du serveur y est ajoutée telle qu'elle est
 * écrite dans le jar, avec ses commentaires, à côté des options voisines. Rien d'autre n'est touché. Les sections de
 * contenu ({@code contenus}, un segment {@code *} vaut n'importe quelle clé) ne reçoivent jamais les exemples du jar.
 * Le travail sur le texte est fait par {@link FusionYaml}.
 */
final class FichierYaml {

    private FichierYaml() {
    }

    /**
     * Ajoute à {@code texte} (contenu lisible de {@code fichier}) les options nouvelles du jar et l'écrit.
     *
     * @return le texte à lire : complété, ou tel quel si rien n'est à ajouter ou si l'ajout est refusé
     */
    static String completer(Platform platform, Path fichier, String nom, String texte, String... contenus) {
        String jar = lireJar(platform, nom);
        if (jar == null) {
            return texte;
        }
        if (!texte.isEmpty() && texte.charAt(0) == '﻿') {
            texte = texte.substring(1);
        }
        FusionYaml.Resultat fusion = FusionYaml.completer(texte, jar, Arrays.asList(contenus));
        if (fusion.erreur != null) {
            platform.warn(nom + " : options nouvelles non ajoutees (" + fusion.erreur
                + "), leurs valeurs par defaut s'appliquent.");
            return texte;
        }
        if (fusion.ajouts.isEmpty()) {
            return texte;
        }
        try {
            Files.writeString(fichier, fusion.texte, StandardCharsets.UTF_8,
                StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
            platform.info(nom + " : " + fusion.ajouts.size() + " option(s) ajoutee(s) : "
                + String.join(", ", fusion.ajouts));
        } catch (IOException e) {
            platform.warn(nom + " : ecriture impossible (" + e.getMessage()
                + "), les valeurs du jar s'appliquent aux options nouvelles.");
        }
        return fusion.texte;
    }

    private static String lireJar(Platform platform, String nom) {
        try (InputStream in = FichierYaml.class.getClassLoader().getResourceAsStream(nom)) {
            return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            platform.warn(nom + " du jar illisible : " + e);
            return null;
        }
    }
}
