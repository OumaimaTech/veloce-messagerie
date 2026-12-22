package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.protocole.ConstantesProtocole;

public record ConfigurationClient(
        boolean reconnexionAutomatique,
        int tentativesReconnexion,
        long delaiInitialReconnexionMs,
        long delaiMaxReconnexionMs,
        long delaiReponseMs,
        long intervallePingMs
) {

    public ConfigurationClient {
        if (tentativesReconnexion < 0) {
            throw new IllegalArgumentException("Le nombre de tentatives de reconnexion ne peut pas etre negatif");
        }
        if (delaiInitialReconnexionMs <= 0 || delaiMaxReconnexionMs <= 0 || delaiReponseMs <= 0
                || intervallePingMs <= 0) {
            throw new IllegalArgumentException("Les delais doivent etre strictement positifs");
        }
        if (delaiMaxReconnexionMs < delaiInitialReconnexionMs) {
            throw new IllegalArgumentException("Le delai maximal de reconnexion doit etre superieur ou egal au delai initial");
        }
    }

    public static ConfigurationClient parDefaut() {
        return new ConfigurationClient(true, ConstantesProtocole.RECONNEXION_TENTATIVES_MAX,
                ConstantesProtocole.RECONNEXION_DELAI_INITIAL_MS, ConstantesProtocole.RECONNEXION_DELAI_MAX_MS,
                ConstantesProtocole.DELAI_REPONSE_MS, ConstantesProtocole.INTERVALLE_PING_MS);
    }

    public static ConfigurationClient sansReconnexion() {
        ConfigurationClient defaut = parDefaut();
        return new ConfigurationClient(false, defaut.tentativesReconnexion(), defaut.delaiInitialReconnexionMs(),
                defaut.delaiMaxReconnexionMs(), defaut.delaiReponseMs(), defaut.intervallePingMs());
    }
}
