package ma.ensi.messagerie.serveur.reseau;

import ma.ensi.messagerie.commun.protocole.ValidateurProtocole;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

public final class GestionnaireCodesSms {

    public static final long DUREE_VALIDITE_MS_PAR_DEFAUT = 300_000L;
    public static final long DELAI_ENTRE_DEMANDES_MS_PAR_DEFAUT = 30_000L;
    public static final int TENTATIVES_MAX_PAR_DEFAUT = 5;
    public static final int DEMANDES_MAX_PAR_FENETRE_PAR_DEFAUT = 5;
    public static final long FENETRE_LIMITATION_MS_PAR_DEFAUT = 900_000L;

    private final Map<String, CodeActif> codes = new HashMap<>();
    private final Map<String, Deque<Long>> demandes = new HashMap<>();
    private final SecureRandom aleatoire = new SecureRandom();
    private final long dureeValiditeMs;
    private final long delaiEntreDemandesMs;
    private final int tentativesMax;
    private final int demandesMaxParFenetre;
    private final long fenetreLimitationMs;

    public GestionnaireCodesSms() {
        this(DUREE_VALIDITE_MS_PAR_DEFAUT, DELAI_ENTRE_DEMANDES_MS_PAR_DEFAUT, TENTATIVES_MAX_PAR_DEFAUT,
                DEMANDES_MAX_PAR_FENETRE_PAR_DEFAUT, FENETRE_LIMITATION_MS_PAR_DEFAUT);
    }

    public GestionnaireCodesSms(long dureeValiditeMs, long delaiEntreDemandesMs, int tentativesMax,
                                int demandesMaxParFenetre, long fenetreLimitationMs) {
        if (dureeValiditeMs < 1 || delaiEntreDemandesMs < 0 || tentativesMax < 1 || demandesMaxParFenetre < 1
                || fenetreLimitationMs < 1) {
            throw new IllegalArgumentException("Parametres de codes SMS invalides");
        }
        this.dureeValiditeMs = dureeValiditeMs;
        this.delaiEntreDemandesMs = delaiEntreDemandesMs;
        this.tentativesMax = tentativesMax;
        this.demandesMaxParFenetre = demandesMaxParFenetre;
        this.fenetreLimitationMs = fenetreLimitationMs;
    }

    public void demander(String numeroTelephone, ServiceSms service) throws SmsException, TropDeDemandesException {
        Objects.requireNonNull(service, "service");
        String telephone = ValidateurProtocole.normaliserTelephone(numeroTelephone);
        String code;
        synchronized (this) {
            long maintenant = System.currentTimeMillis();
            Deque<Long> historique = demandes.computeIfAbsent(telephone, cle -> new ArrayDeque<>());
            while (!historique.isEmpty() && maintenant - historique.peekFirst() >= fenetreLimitationMs) {
                historique.pollFirst();
            }
            Long derniere = historique.peekLast();
            if (derniere != null && maintenant - derniere < delaiEntreDemandesMs) {
                throw new TropDeDemandesException("Veuillez patienter avant de demander un nouveau code SMS");
            }
            if (historique.size() >= demandesMaxParFenetre) {
                throw new TropDeDemandesException("Trop de demandes de code SMS pour ce numero");
            }
            code = genererCode();
        }
        service.envoyerCode(telephone, code);
        synchronized (this) {
            long maintenant = System.currentTimeMillis();
            Deque<Long> historique = demandes.computeIfAbsent(telephone, cle -> new ArrayDeque<>());
            historique.addLast(maintenant);
            codes.put(telephone, new CodeActif(hacher(code), maintenant + dureeValiditeMs, 0));
        }
    }

    public boolean verifier(String numeroTelephone, String code) {
        final String telephone;
        try {
            telephone = ValidateurProtocole.normaliserTelephone(numeroTelephone);
            ValidateurProtocole.validerCodeSms(code);
        } catch (IllegalArgumentException e) {
            return false;
        }
        byte[] candidat = hachage(code);
        synchronized (this) {
            CodeActif actif = codes.get(telephone);
            if (actif == null) {
                return false;
            }
            long maintenant = System.currentTimeMillis();
            if (maintenant > actif.expirationMs() || actif.tentatives() >= tentativesMax) {
                codes.remove(telephone);
                return false;
            }
            if (MessageDigest.isEqual(candidat, actif.empreinte())) {
                codes.remove(telephone);
                return true;
            }
            int tentatives = actif.tentatives() + 1;
            if (tentatives >= tentativesMax) {
                codes.remove(telephone);
            } else {
                codes.put(telephone, new CodeActif(actif.empreinte(), actif.expirationMs(), tentatives));
            }
            return false;
        }
    }

    public synchronized void invalider(String numeroTelephone) {
        try {
            codes.remove(ValidateurProtocole.normaliserTelephone(numeroTelephone));
        } catch (IllegalArgumentException ignored) {
        }
    }

    public synchronized int nombreCodesActifs() {
        long maintenant = System.currentTimeMillis();
        codes.entrySet().removeIf(entree -> maintenant > entree.getValue().expirationMs());
        return codes.size();
    }

    private String genererCode() {
        return String.format("%06d", aleatoire.nextInt(1_000_000));
    }

    private static byte[] hacher(String code) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponible", e);
        }
    }

    private static byte[] hachage(String code) {
        return hacher(code);
    }

    public static final class TropDeDemandesException extends Exception {

        public TropDeDemandesException(String message) {
            super(message);
        }
    }

    private record CodeActif(byte[] empreinte, long expirationMs, int tentatives) {
    }
}
