package ma.ensi.messagerie.serveur.reseau;

import ma.ensi.messagerie.commun.protocole.Ports;

public record ConfigurationServeur(
        int port,
        int portAudio,
        int maxClients,
        int maxRequetesParSeconde,
        long delaiInactiviteMs,
        int iterationsPbkdf2
) {

    public static final int MAX_CLIENTS_PAR_DEFAUT = 100;
    public static final int MAX_REQUETES_PAR_SECONDE_PAR_DEFAUT = 100;
    public static final long DELAI_INACTIVITE_MS_PAR_DEFAUT = 300_000L;
    public static final int ITERATIONS_PBKDF2_PAR_DEFAUT = 120_000;
    public static final int ITERATIONS_PBKDF2_MIN = 1_000;

    public ConfigurationServeur {
        if (port < 0 || port > 65_535) {
            throw new IllegalArgumentException("Le port doit etre compris entre 0 et 65535");
        }
        if (portAudio < 0 || portAudio > 65_535) {
            throw new IllegalArgumentException("Le port audio doit etre compris entre 0 et 65535");
        }
        if (port > 0 && portAudio > 0 && portAudio == port) {
            throw new IllegalArgumentException("Le port audio doit etre different du port de controle");
        }
        if (maxClients < 1) {
            throw new IllegalArgumentException("Le nombre maximal de clients doit etre superieur a zero");
        }
        if (maxRequetesParSeconde < 1) {
            throw new IllegalArgumentException("Le nombre maximal de requetes par seconde doit etre superieur a zero");
        }
        if (delaiInactiviteMs < 1_000L) {
            throw new IllegalArgumentException("Le delai d'inactivite doit etre au moins egal a 1000 ms");
        }
        if (iterationsPbkdf2 < ITERATIONS_PBKDF2_MIN) {
            throw new IllegalArgumentException("Le nombre d'iterations PBKDF2 doit etre au moins egal a 1000");
        }
    }

    public ConfigurationServeur(int port, int maxClients, int maxRequetesParSeconde, long delaiInactiviteMs,
                                int iterationsPbkdf2) {
        this(port, portAudioParDefaut(port), maxClients, maxRequetesParSeconde, delaiInactiviteMs, iterationsPbkdf2);
    }

    private static int portAudioParDefaut(int portControle) {
        if (portControle == Ports.CONTROLE) {
            return Ports.AUDIO;
        }
        if (portControle == 0) {
            return 0;
        }
        return portControle < 65_535 ? portControle + 1 : 0;
    }

    public static ConfigurationServeur parDefaut() {
        return new ConfigurationServeur(Ports.CONTROLE, Ports.AUDIO, MAX_CLIENTS_PAR_DEFAUT,
                MAX_REQUETES_PAR_SECONDE_PAR_DEFAUT, DELAI_INACTIVITE_MS_PAR_DEFAUT, ITERATIONS_PBKDF2_PAR_DEFAUT);
    }

    public ConfigurationServeur avecPort(int nouveauPort) {
        return new ConfigurationServeur(nouveauPort, portAudioParDefaut(nouveauPort), maxClients,
                maxRequetesParSeconde, delaiInactiviteMs, iterationsPbkdf2);
    }

    public ConfigurationServeur avecPortAudio(int nouveauPortAudio) {
        return new ConfigurationServeur(port, nouveauPortAudio, maxClients, maxRequetesParSeconde, delaiInactiviteMs,
                iterationsPbkdf2);
    }

    public ConfigurationServeur avecMaxClients(int nouveauMaxClients) {
        return new ConfigurationServeur(port, portAudio, nouveauMaxClients, maxRequetesParSeconde, delaiInactiviteMs,
                iterationsPbkdf2);
    }

    public ConfigurationServeur avecMaxRequetesParSeconde(int nouveauMaxRequetes) {
        return new ConfigurationServeur(port, portAudio, maxClients, nouveauMaxRequetes, delaiInactiviteMs,
                iterationsPbkdf2);
    }

    public ConfigurationServeur avecDelaiInactiviteMs(long nouveauDelai) {
        return new ConfigurationServeur(port, portAudio, maxClients, maxRequetesParSeconde, nouveauDelai,
                iterationsPbkdf2);
    }

    public ConfigurationServeur avecIterationsPbkdf2(int nouvellesIterations) {
        return new ConfigurationServeur(port, portAudio, maxClients, maxRequetesParSeconde, delaiInactiviteMs,
                nouvellesIterations);
    }
}
